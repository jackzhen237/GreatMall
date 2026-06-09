package org.example.mall_tiny01.consumer;

import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.dto.SkuStockReduceDto;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.mbg.mapper.OmsOrderItemMapper;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMapper;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.mbg.model.OmsOrderItem;
import org.example.mall_tiny01.mbg.model.OmsOrderMessage;
import org.example.mall_tiny01.service.OrderMessageService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 订单超时取消消费者 —— 监听延迟 20 分钟后的超时消息。
 *
 * 流程：
 * 1. 下单时发送延迟消息到 ORDER_TIMEOUT_DELAY_QUEUE（TTL=20分钟）
 * 2. 20 分钟后消息过期 → 转入 ORDER_TIMEOUT_QUEUE
 * 3. 本消费者检查订单状态：未支付(0) → 取消(4)，已支付 → 忽略
 *
 * 可靠性保障：
 * - 幂等性：检查订单当前状态防止重复取消
 * - 消息确认(AUTO_ACK)：消费成功自动确认，失败自动 re-queue
 * - 死信：消费失败 3 次后进入 DLX，记本地消息表
 */
@Slf4j
@Component
public class OrderTimeoutConsumer {

    // 最大重试次数（消费失败进入 DLX 前）
    private static final int MAX_RETRY_COUNT = 3;

    @Autowired
    private OmsOrderMapper orderMapper;

    @Autowired
    private OmsOrderItemMapper orderItemMapper;

    @Autowired
    private PmsFeignClient pmsFeignClient;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private OrderMessageService orderMessageService;

    /**
     * 监听到达死信队列的超时消息，执行订单取消
     */
    @RabbitListener(queues = RabbitMQConfig.ORDER_TIMEOUT_QUEUE)
    public void handleOrderTimeout(String message) {
        log.info("收到订单超时消息: {}", message);

        OmsOrderMessage orderMsg;
        try {
            orderMsg = JSON.parseObject(message, OmsOrderMessage.class);
        } catch (Exception e) {
            log.error("消息格式错误，丢弃: {}", message, e);
            return; // 丢弃无法解析的消息（ACK 后不会 re-queue）
        }

        Long orderId = orderMsg.getOrderId();
        String idempotentKey = "order:timeout:processed:" + orderId;

        // ========== 幂等性检查 ==========
        // 检查本地消息表，如果该订单已被处理过，则跳过
        OmsOrderMessage existing = orderMessageService.getByOrderId(orderId);
        if (existing != null && existing.getStatus() == OmsOrderMessage.STATUS_COMPLETED) {
            log.info("订单 {} 超时取消已处理，跳过重复消息", orderId);
            return;
        }

        try {
            // ========== 查询当前订单状态 ==========
            OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
            if (order == null) {
                log.warn("订单 {} 不存在，忽略超时消息", orderId);
                orderMessageService.updateToCompleted(orderMsg.getId());
                return;
            }

            // ========== 只有待付款(0)的订单才取消 ==========
            if (order.getStatus() != 0) {
                log.info("订单 {} 当前状态为 {}，不是待付款状态，跳过取消", orderId, order.getStatus());
                orderMessageService.updateToCompleted(orderMsg.getId());
                return;
            }

            // ========== 执行取消：状态 → 4（已关闭）==========
            order.setStatus(4);
            order.setModifyTime(new java.util.Date());
            int rows = orderMapper.updateByPrimaryKeySelective(order);

            if (rows > 0) {
                // 回滚 Redis 预扣库存
                rollbackRedisStock(orderId);
                // 清理订单→购物车映射 Key
                stringRedisTemplate.delete("order:cart:" + orderId);
                log.info("订单 {} 超时未支付，已自动取消，库存已回滚", orderId);
                orderMessageService.updateToCompleted(orderMsg.getId());
            } else {
                log.error("订单 {} 取消失败，数据库更新返回 0", orderId);
                throw new RuntimeException("订单取消更新失败");
            }

        } catch (Exception e) {
            log.error("处理订单 {} 超时取消异常", orderId, e);
            // 更新消息为重试状态，由补偿任务处理
            orderMessageService.updateRetryInfo(
                    orderMsg.getId(),
                    orderMsg.getRetryCount() != null ? orderMsg.getRetryCount() + 1 : 1);
            throw e; // 抛异常触发 RabbitMQ re-queue
        }
    }

    /**
     * 回滚 Redis 预扣库存
     */
    private void rollbackRedisStock(Long orderId) {
        try {
            List<OmsOrderItem> items = orderItemMapper.listByOrderId(orderId);
            if (items == null || items.isEmpty()) return;

            List<SkuStockReduceDto> reduceList = items.stream()
                    .map(item -> new SkuStockReduceDto(item.getProductSkuId(), item.getProductQuantity()))
                    .collect(Collectors.toList());

            pmsFeignClient.batchRedisRollbackStock(reduceList);
            log.info("订单 {} 的Redis库存已回滚，共 {} 个SKU", orderId, reduceList.size());
        } catch (Exception e) {
            log.error("订单 {} 的Redis库存回滚失败", orderId, e);
        }
    }
}
