package org.example.mall_tiny01.mbg.model;

import java.io.Serializable;
import java.util.Date;

/**
 * 本地消息表实体
 * 用于实现分布式事务的最终一致性
 */
public class OmsOrderMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    private Long id;

    /**
     * 关联订单ID
     */
    private Long orderId;

    /**
     * 业务类型：ORDER_CREATE
     */
    private String businessType;

    /**
     * 消息体（JSON格式）
     */
    private String messageContent;

    /**
     * 状态：0=待发送，1=已发送，2=已完成，3=失败
     */
    private Integer status;

    /**
     * 已重试次数
     */
    private Integer retryCount;

    /**
     * 最大重试次数（默认3）
     */
    private Integer maxRetry;

    /**
     * 下次重试时间
     */
    private Date nextRetryTime;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 错误信息
     */
    private String errorMessage;

    // 状态常量
    public static final Integer STATUS_PENDING = 0;      // 待发送
    public static final Integer STATUS_SENT = 1;         // 已发送
    public static final Integer STATUS_COMPLETED = 2;    // 已完成
    public static final Integer STATUS_FAILED = 3;       // 失败

    public OmsOrderMessage() {
    }

    public OmsOrderMessage(Long orderId, String businessType, String messageContent) {
        this.orderId = orderId;
        this.businessType = businessType;
        this.messageContent = messageContent;
        this.status = STATUS_PENDING;
        this.retryCount = 0;
        this.maxRetry = 3;
        this.createTime = new Date();
        this.updateTime = new Date();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getBusinessType() {
        return businessType;
    }

    public void setBusinessType(String businessType) {
        this.businessType = businessType;
    }

    public String getMessageContent() {
        return messageContent;
    }

    public void setMessageContent(String messageContent) {
        this.messageContent = messageContent;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(Integer retryCount) {
        this.retryCount = retryCount;
    }

    public Integer getMaxRetry() {
        return maxRetry;
    }

    public void setMaxRetry(Integer maxRetry) {
        this.maxRetry = maxRetry;
    }

    public Date getNextRetryTime() {
        return nextRetryTime;
    }

    public void setNextRetryTime(Date nextRetryTime) {
        this.nextRetryTime = nextRetryTime;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Date getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}