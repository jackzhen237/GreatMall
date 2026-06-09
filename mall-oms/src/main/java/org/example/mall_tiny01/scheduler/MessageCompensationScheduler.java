package org.example.mall_tiny01.scheduler;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.mbg.model.OmsOrderMessage;
import org.example.mall_tiny01.service.OrderMessageService;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 消息补偿定时任务
 * 
 * 扫描本地消息表中"待发送"或"已发送"状态的消息，进行重试发送
 * 如果超过最大重试次数，则标记为失败并转入死信队列
 */
@Slf4j
@Component
public class MessageCompensationScheduler {

    @Autowired
    private OrderMessageService orderMessageService;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 每30秒扫描一次待处理消息
     */
    @Scheduled(fixedRate = 30000)
    public void processPendingMessages() {
        log.info("开始执行消息补偿定时任务");

        try {
            // 查询待处理的消息
            List<OmsOrderMessage> pendingMessages = orderMessageService.getPendingMessages();

            if (pendingMessages == null || pendingMessages.isEmpty()) {
                log.info("没有待处理的消息");
                return;
            }

            log.info("发现 {} 条待处理消息", pendingMessages.size());

            for (OmsOrderMessage message : pendingMessages) {
                processMessage(message);
            }

        } catch (Exception e) {
            log.error("消息补偿定时任务执行异常", e);
        }
    }

    /**
     * 处理单条消息
     */
    private void processMessage(OmsOrderMessage message) {
        Long messageId = message.getId();
        Long orderId = message.getOrderId();
        Integer retryCount = message.getRetryCount();
        Integer maxRetry = message.getMaxRetry();

        try {
            // 检查是否超过最大重试次数
            if (retryCount >= maxRetry) {
                // 超过最大重试次数，标记为失败
                orderMessageService.updateToFailed(messageId, "超过最大重试次数");
                log.warn("消息超过最大重试次数，标记为失败 - messageId: {}, orderId: {}", messageId, orderId);
                return;
            }

            // 重试发送消息
            boolean sendSuccess = sendMessage(message);

            if (sendSuccess) {
                // 发送成功，更新状态为已发送
                orderMessageService.updateToSent(messageId);
                // 更新重试次数
                orderMessageService.updateRetryInfo(messageId, retryCount + 1);
                log.info("消息重试发送成功 - messageId: {}, orderId: {}, retryCount: {}", 
                        messageId, orderId, retryCount + 1);
            } else {
                // 发送失败，更新重试次数和下次重试时间
                orderMessageService.updateRetryInfo(messageId, retryCount + 1);
                log.warn("消息重试发送失败 - messageId: {}, orderId: {}, retryCount: {}", 
                        messageId, orderId, retryCount + 1);
            }

        } catch (Exception e) {
            log.error("处理消息失败 - messageId: {}, orderId: {}", messageId, orderId, e);
            // 更新重试次数
            try {
                orderMessageService.updateRetryInfo(messageId, retryCount + 1);
            } catch (Exception ex) {
                log.error("更新重试信息失败", ex);
            }
        }
    }

    /**
     * 发送消息到MQ（根据业务类型选择路由键）
     */
    private boolean sendMessage(OmsOrderMessage message) {
        try {
            String content = message.getMessageContent();
            if (content == null || content.isEmpty()) {
                log.warn("消息内容为空，标记为失败 - messageId: {}, orderId: {}", message.getId(), message.getOrderId());
                orderMessageService.updateToFailed(message.getId(), "消息内容为空");
                return false;
            }
            String routingKey;
            String businessType = message.getBusinessType();
            if ("RIDER_DISPATCH".equals(businessType)) {
                routingKey = RabbitMQConfig.RIDER_DISPATCH_ROUTING_KEY;
            } else if ("DELIVERY_COMPLETED".equals(businessType)) {
                routingKey = RabbitMQConfig.DELIVERY_COMPLETED_ROUTING_KEY;
            } else if ("DELIVERY_COMPLETED_NOTIFY".equals(businessType)) {
                // 送达通知消息不需要重试发送，直接标记完成
                orderMessageService.updateToCompleted(message.getId());
                return true;
            } else {
                routingKey = RabbitMQConfig.ORDER_CREATE_ROUTING_KEY;
            }
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.ORDER_EXCHANGE,
                    routingKey,
                    content
            );
            return true;
        } catch (Exception e) {
            log.error("发送消息到MQ失败", e);
            return false;
        }
    }
}