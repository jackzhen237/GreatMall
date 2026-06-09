package org.example.mall_tiny01.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.feign.AiFeignClient;
import org.example.mall_tiny01.feign.UmsFeignClient;
import org.example.mall_tiny01.service.OrderMessageService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 配送完成事件消费者
 *
 * 异步处理：
 * 1. 幂等性校验（Redis标记）
 * 2. 更新骑手统计数据
 * 3. AI生成送达通知文案
 * 4. 写入用户订单消息表
 * 5. 标记原消息为已完成
 *
 * 失败自动进入重试（30秒一次，最多3次），超过则进死信队列
 */
@Slf4j
@Component
public class DeliveryCompletedConsumer {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private UmsFeignClient umsFeignClient;

    @Autowired
    private AiFeignClient aiFeignClient;

    @Autowired
    private OrderMessageService orderMessageService;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String PROCESSED_KEY_PREFIX = "delivery:completed:";

    @RabbitListener(queues = RabbitMQConfig.DELIVERY_COMPLETED_QUEUE)
    public void handleDeliveryCompleted(String message) {
        log.info("收到配送完成事件: {}", message);

        Map<String, Object> payload;
        Long messageId;
        Long orderId;
        Long riderId;
        Double deliveryMinutes;

        try {
            payload = objectMapper.readValue(message, Map.class);
            Object midObj = payload.get("messageId");
            messageId = (midObj != null) ? Long.valueOf(midObj.toString()) : null;
            orderId = Long.valueOf(payload.get("orderId").toString());
            riderId = Long.valueOf(payload.get("riderId").toString());
            deliveryMinutes = Double.valueOf(payload.get("deliveryMinutes").toString());
        } catch (Exception e) {
            log.error("解析配送完成事件失败: {}", message, e);
            return;
        }

        // 1. 幂等性校验
        String processedKey = PROCESSED_KEY_PREFIX + orderId;
        Boolean isProcessed = stringRedisTemplate.hasKey(processedKey);
        if (Boolean.TRUE.equals(isProcessed)) {
            log.info("配送完成事件已处理过 - orderId: {}", orderId);
            if (messageId != null) orderMessageService.updateToCompleted(messageId);
            return;
        }

        try {
            // 2. 更新骑手统计数据
            boolean riderUpdated = updateRiderStats(riderId, deliveryMinutes);
            if (!riderUpdated) {
                log.warn("骑手统计更新失败，将重试 - riderId: {}, orderId: {}", riderId, orderId);
                throw new RuntimeException("骑手统计更新失败");
            }

            // 3. AI生成送达通知
            String notifyMsg = generateDeliveryNotification(orderId, riderId);

            // 4. 写入用户订单消息表
            orderMessageService.createMessage(orderId, "DELIVERY_COMPLETED_NOTIFY", notifyMsg);
            log.info("用户送达通知已写入 - orderId: {}, message: {}", orderId, notifyMsg);

            // 5. 标记已处理（24小时防重）
            stringRedisTemplate.opsForValue().set(processedKey, "1", 24, TimeUnit.HOURS);

            // 6. 标记原消息为已完成
            if (messageId != null) orderMessageService.updateToCompleted(messageId);

            log.info("配送完成事件处理成功 - orderId: {}, riderId: {}", orderId, riderId);

        } catch (Exception e) {
            log.error("配送完成事件处理失败 - orderId: {}, riderId: {}", orderId, riderId, e);
            // 不抛异常，让消息被ACK，由MessageCompensationScheduler重试
        }
    }

    private boolean updateRiderStats(Long riderId, Double deliveryMinutes) {
        try {
            Result<String> result = umsFeignClient.completeOrder(riderId, deliveryMinutes);
            return result != null && result.getCode() == 200;
        } catch (Exception e) {
            log.error("调用骑手统计更新失败 - riderId: {}", riderId, e);
            return false;
        }
    }

    private String generateDeliveryNotification(Long orderId, Long riderId) {
        try {
            Map<String, Object> req = new HashMap<>();
            req.put("orderId", orderId);
            req.put("riderName", "骑手#" + riderId);

            Result<Map<String, Object>> aiRes = aiFeignClient.deliveryNotification(req);
            if (aiRes != null && aiRes.getCode() == 200 && aiRes.getData() != null) {
                Object msg = aiRes.getData().get("message");
                if (msg != null) return msg.toString();
            }
        } catch (Exception e) {
            log.warn("AI通知生成失败,使用默认文案 - orderId: {}, error: {}", orderId, e.getMessage());
        }
        return "亲，您的订单 #" + orderId + " 已送达，感谢您的耐心等待！如有疑问请联系客服。";
    }
}
