package org.example.mall_tiny01.consumer;

import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.dto.OrderCreateMessage;
import org.example.mall_tiny01.dto.SkuStockReduceDto;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.feign.UmsFeignClient;
import org.example.mall_tiny01.service.OrderMessageService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 订单创建消息消费者
 * 
 * 处理流程：
 * 1. 幂等性校验
 * 2. MySQL库存扣减
 * 3. 扣减用户积分
 * 4. 发送订单通知
 * 5. 更新消息状态为已完成
 */
@Slf4j
@Component
public class OrderCreateConsumer {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private PmsFeignClient pmsFeignClient;

    @Autowired
    private UmsFeignClient umsFeignClient;

    @Autowired
    private OrderMessageService orderMessageService;

    // Redis Key 前缀
    private static final String PROCESSED_KEY_PREFIX = "order:processed:";

    /**
     * 消费订单创建消息
     */
    @RabbitListener(queues = RabbitMQConfig.ORDER_CREATE_QUEUE)
    public void handleOrderCreate(String message) {
        log.info("收到订单创建消息: {}", message);

        try {
            // 解析消息（发送端用的 Fastjson，这里保持一致）
            OrderCreateMessage dto = JSON.parseObject(message, OrderCreateMessage.class);
            Long orderId = dto.getOrderId();
            Long memberId = dto.getMemberId();

            // 1. 幂等性校验
            String processedKey = PROCESSED_KEY_PREFIX + orderId;
            Boolean isProcessed = stringRedisTemplate.hasKey(processedKey);
            if (Boolean.TRUE.equals(isProcessed)) {
                log.info("订单已处理过，跳过 - orderId: {}", orderId);
                return;
            }

            try {
                // 2. MySQL库存扣减（唯一入口——同步代码已不再直接扣MySQL）
                boolean stockSuccess = deductMysqlStock(dto.getSkuList());
                if (!stockSuccess) {
                    log.error("MySQL库存扣减失败 - orderId: {}", orderId);
                    throw new RuntimeException("库存扣减失败");
                }

                // 3. 扣减用户积分（如果使用了积分）
                if (dto.getUseIntegration() != null && dto.getUseIntegration() > 0) {
                    deductIntegration(memberId, dto.getUseIntegration());
                }

                // 4. 发送订单通知（短信/推送）
                sendOrderNotification(orderId, memberId);

                // 5. 标记处理完成
                stringRedisTemplate.opsForValue().set(processedKey, "1", 24, TimeUnit.HOURS);

                // 6. 更新消息表状态为已完成
                orderMessageService.updateToCompleted(dto.getMessageId());

                log.info("订单消息处理完成 - orderId: {}", orderId);

            } catch (Exception e) {
                // 处理失败，记录日志，由定时任务重试
                log.error("订单消息处理失败 - orderId: {}", orderId, e);
                // 不抛异常，让消息被ACK，由补偿调度器重试
            }

        } catch (Exception e) {
            // 旧版本补偿调度器错投了非JSON消息(如送达通知文案), 直接ACK丢弃
            log.warn("订单消息格式错误已丢弃: {}", message);
        }
    }

    /**
     * MySQL库存扣减
     */
    private boolean deductMysqlStock(List<SkuStockReduceDto> skuList) {
        try {
            org.example.mall_tiny01.dto.Result<Integer> result = pmsFeignClient.batchUpdateSkuStock(skuList);
            Integer updateCount = result.getData();
            return updateCount != null && updateCount == skuList.size();
        } catch (Exception e) {
            log.error("MySQL库存扣减异常", e);
            return false;
        }
    }

    /**
     * 扣减用户积分
     */
    private void deductIntegration(Long memberId, Integer integration) {
        try {
            umsFeignClient.decreaseIntegration(memberId, integration);
            log.info("扣减用户积分成功 - memberId: {}, integration: {}", memberId, integration);
        } catch (Exception e) {
            log.error("扣减用户积分失败 - memberId: {}", memberId, e);
            // 积分扣减失败不影响订单流程
        }
    }

    /**
     * 发送订单通知
     */
    private void sendOrderNotification(Long orderId, Long memberId) {
        try {
            // 调用短信服务发送通知
            log.info("发送订单通知 - orderId: {}, memberId: {}", orderId, memberId);
            // 实际项目中这里会调用短信网关或推送服务
        } catch (Exception e) {
            log.error("发送订单通知失败 - orderId: {}", orderId, e);
            // 通知失败不影响订单流程
        }
    }

}