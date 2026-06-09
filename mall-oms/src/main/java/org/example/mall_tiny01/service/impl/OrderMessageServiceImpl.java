package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMessageMapper;
import org.example.mall_tiny01.mbg.model.OmsOrderMessage;
import org.example.mall_tiny01.service.OrderMessageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * 订单消息服务实现
 */
@Slf4j
@Service
public class OrderMessageServiceImpl implements OrderMessageService {

    @Autowired
    private OmsOrderMessageMapper orderMessageMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createMessage(Long orderId, String businessType, String messageContent) {
        OmsOrderMessage message = new OmsOrderMessage(orderId, businessType, messageContent);
        int count = orderMessageMapper.insert(message);
        if (count > 0) {
            log.info("创建订单消息成功 - orderId: {}, messageId: {}", orderId, message.getId());
            return message.getId();
        }
        log.error("创建订单消息失败 - orderId: {}", orderId);
        throw new RuntimeException("创建消息失败");
    }

    @Override
    public OmsOrderMessage getByOrderId(Long orderId) {
        return orderMessageMapper.selectByOrderId(orderId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateToSent(Long id) {
        int count = orderMessageMapper.updateToSent(id);
        if (count > 0) {
            log.info("更新消息状态为已发送 - messageId: {}", id);
            return true;
        }
        return false;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateToCompleted(Long id) {
        int count = orderMessageMapper.updateToCompleted(id);
        if (count > 0) {
            log.info("更新消息状态为已完成 - messageId: {}", id);
            return true;
        }
        return false;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateToFailed(Long id, String errorMessage) {
        int count = orderMessageMapper.updateToFailed(id, errorMessage);
        if (count > 0) {
            log.warn("更新消息状态为失败 - messageId: {}, error: {}", id, errorMessage);
            return true;
        }
        return false;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateRetryInfo(Long id, Integer retryCount) {
        // 指数退避策略：10s, 30s, 60s
        long delaySeconds = (long) Math.pow(3, retryCount) * 10;
        Date nextRetryTime = new Date(System.currentTimeMillis() + delaySeconds * 1000);
        
        int count = orderMessageMapper.updateRetryInfo(id, retryCount, nextRetryTime);
        if (count > 0) {
            log.info("更新消息重试信息 - messageId: {}, retryCount: {}, nextRetryTime: {}", 
                    id, retryCount, nextRetryTime);
            return true;
        }
        return false;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateMessageContent(Long id, String messageContent) {
        int count = orderMessageMapper.updateMessageContent(id, messageContent);
        if (count > 0) {
            log.info("更新消息内容 - messageId: {}", id);
            return true;
        }
        return false;
    }

    @Override
    public List<OmsOrderMessage> getPendingMessages() {
        // 查询待发送(0)和已发送(1)状态的消息
        List<Integer> statusList = Arrays.asList(OmsOrderMessage.STATUS_PENDING, 
                                                 OmsOrderMessage.STATUS_SENT);
        return orderMessageMapper.selectPendingMessages(statusList, new Date());
    }
}