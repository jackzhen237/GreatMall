package org.example.mall_tiny01.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * ORDER_CREATE 队列消息体（发送端与消费端共用）
 */
@Data
public class OrderCreateMessage implements Serializable {

    /** 本地消息表ID */
    private Long messageId;

    /** 订单ID */
    private Long orderId;

    /** 会员ID */
    private Long memberId;

    /** 使用积分数量 */
    private Integer useIntegration;

    /** 需要扣减的SKU列表 */
    private List<SkuStockReduceDto> skuList;

    private static final long serialVersionUID = 1L;
}
