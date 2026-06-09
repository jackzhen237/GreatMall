package org.example.mall_tiny01.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 骑手派单通知消息（RabbitMQ rider.dispatch 队列）
 */
@Data
public class RiderDispatchMessage implements Serializable {

    /** 本地消息表ID，用于消费者回写状态 */
    private Long messageId;

    /** 订单ID */
    private Long orderId;

    /** 订单号 */
    private String orderSn;

    /** 分配的骑手ID */
    private Long riderId;

    /** 取货地址 */
    private String pickupAddress;

    /** 送达地址 */
    private String dropAddress;

    /** 预计收入 */
    private BigDecimal estimatedIncome;

    /** 接单超时秒数（超时自动释放） */
    private Integer expireSeconds;

    /** 派单级别（1/2/3） */
    private Integer dispatchLevel;

    private static final long serialVersionUID = 1L;
}
