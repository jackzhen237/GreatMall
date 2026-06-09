package org.example.mall_tiny01.consumer;

import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.dto.RiderDispatchMessage;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMapper;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.service.OrderMessageService;
import org.example.mall_tiny01.websocket.RiderSessionManager;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 骑手派单通知消费者 —— 五层防丢失
 *
 * ① 本地消息表（DispatchServiceImpl 已写）
 * ② Publisher Confirm（RabbitTemplate 全局配置）
 * ③ 持久队列 + DLX（RabbitMQConfig 已配置）
 * ④ 手动逻辑确认 + 幂等（本消费者实现）
 * ⑤ 补偿调度器重试（MessageCompensationScheduler）
 *
 * 流程：
 *   收到派单消息 → 幂等校验 → WebSocket 推送给骑手 App
 *   推送成功 → 标记消息已完成
 *   推送失败（骑手离线）→ 消息留在队列（不抛异常，让MQ自动重试/进DLX）
 */
@Slf4j
@Component
public class RiderDispatchConsumer {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private RiderSessionManager sessionManager;

    @Autowired
    private OrderMessageService orderMessageService;

    @Autowired
    private OmsOrderMapper orderMapper;

    private static final String PROCESSED_KEY_PREFIX = "rider:dispatch:processed:";
    private static final String ASSIGNED_KEY_PREFIX = "rider:dispatch:assigned:";

    @RabbitListener(queues = RabbitMQConfig.RIDER_DISPATCH_QUEUE)
    public void handleRiderDispatch(String message) {
        log.info("收到骑手派单消息: {}", message);

        RiderDispatchMessage msg;
        try {
            msg = JSON.parseObject(message, RiderDispatchMessage.class);
        } catch (Exception e) {
            log.error("骑手派单消息格式错误，丢弃: {}", message, e);
            return;
        }

        Long orderId = msg.getOrderId();
        Long riderId = msg.getRiderId();
        Long messageId = msg.getMessageId();

        // ===== 第4层：幂等性校验 =====
        String processedKey = PROCESSED_KEY_PREFIX + orderId + ":" + riderId;
        Boolean isProcessed = stringRedisTemplate.hasKey(processedKey);
        if (Boolean.TRUE.equals(isProcessed)) {
            log.info("骑手派单通知已处理过 - orderId: {}, riderId: {}", orderId, riderId);
            if (messageId != null) {
                orderMessageService.updateToCompleted(messageId);
            }
            return;
        }

        try {
            // ===== 校验订单当前状态（防脏读） =====
            OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
            if (order == null || !riderId.equals(order.getRiderId())) {
                // 订单已被其他骑手抢走，本消息作废
                log.info("订单 {} 骑手已变更，当前riderId={}，消息riderId={}，标记完成",
                        orderId, order != null ? order.getRiderId() : null, riderId);
                stringRedisTemplate.opsForValue().set(processedKey, "stale", 24, TimeUnit.HOURS);
                if (messageId != null) {
                    orderMessageService.updateToCompleted(messageId);
                }
                return;
            }

            // ===== 推送到骑手 App =====
            Map<String, Object> payload = buildPayload(msg);
            String pushJson = JSON.toJSONString(payload);

            boolean pushed = sessionManager.sendToRider(riderId, pushJson);

            if (pushed) {
                // 推送成功 → 标记已处理 + 记录接单超时
                stringRedisTemplate.opsForValue().set(processedKey, "1", 24, TimeUnit.HOURS);
                // 记录派单分配（用于超时释放）
                int expireSec = msg.getExpireSeconds() != null ? msg.getExpireSeconds() : 30;
                stringRedisTemplate.opsForValue().set(
                        ASSIGNED_KEY_PREFIX + orderId, riderId.toString(), expireSec, TimeUnit.SECONDS);

                if (messageId != null) {
                    orderMessageService.updateToCompleted(messageId);
                }
                log.info("骑手派单推送成功 - orderId: {}, riderId: {}", orderId, riderId);
            } else {
                // WebSocket推送失败（骑手未连接WS），ACK消息不重试，前端轮询会发现
                log.info("骑手 {} WebSocket未连接，派单已生效待轮询发现 - orderId: {}", riderId, orderId);
                stringRedisTemplate.opsForValue().set(processedKey, "ws_off", 24, TimeUnit.HOURS);
                int expireSec = msg.getExpireSeconds() != null ? msg.getExpireSeconds() : 30;
                stringRedisTemplate.opsForValue().set(
                        ASSIGNED_KEY_PREFIX + orderId, riderId.toString(), expireSec, TimeUnit.SECONDS);
                if (messageId != null) {
                    orderMessageService.updateToCompleted(messageId);
                }
            }

        } catch (Exception e) {
            log.error("骑手派单处理异常 - orderId: {}, riderId: {}", orderId, riderId, e);
            // 更新消息表重试次数
            if (messageId != null) {
                orderMessageService.updateRetryInfo(messageId, 1);
            }
            throw e; // 抛异常触发 RabbitMQ re-queue 或 DLX
        }
    }

    private Map<String, Object> buildPayload(RiderDispatchMessage msg) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "dispatch");
        payload.put("orderId", msg.getOrderId());
        payload.put("orderSn", msg.getOrderSn());
        payload.put("pickupAddress", msg.getPickupAddress());
        payload.put("dropAddress", msg.getDropAddress());
        payload.put("estimatedIncome", msg.getEstimatedIncome());
        payload.put("expireSeconds", msg.getExpireSeconds());
        payload.put("dispatchLevel", msg.getDispatchLevel());
        return payload;
    }
}
