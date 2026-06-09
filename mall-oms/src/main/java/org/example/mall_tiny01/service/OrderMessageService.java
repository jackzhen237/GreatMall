package org.example.mall_tiny01.service;

import org.example.mall_tiny01.mbg.model.OmsOrderMessage;

import java.util.List;

/**
 * 订单消息服务接口
 */
public interface OrderMessageService {

    /**
     * 创建消息记录
     */
    Long createMessage(Long orderId, String businessType, String messageContent);

    /**
     * 根据订单ID查询消息
     */
    OmsOrderMessage getByOrderId(Long orderId);

    /**
     * 更新消息为已发送状态
     */
    boolean updateToSent(Long id);

    /**
     * 更新消息为已完成状态
     */
    boolean updateToCompleted(Long id);

    /**
     * 更新消息为失败状态
     */
    boolean updateToFailed(Long id, String errorMessage);

    /**
     * 更新重试信息
     */
    boolean updateRetryInfo(Long id, Integer retryCount);

    /**
     * 更新消息内容
     */
    boolean updateMessageContent(Long id, String messageContent);

    /**
     * 查询待处理的消息
     */
    List<OmsOrderMessage> getPendingMessages();
}