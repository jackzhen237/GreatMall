package org.example.mall_tiny01.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class CalcAmount {
    /** 商品总价 */
    private BigDecimal totalAmount;
    /** 配送费 */
    private BigDecimal freightAmount;
    /** 促销优惠金额 */
    private BigDecimal promotionAmount;
    /** 实际应付 */
    private BigDecimal payAmount;

    // ===== 配送费明细（供前端 /checkout 展示） =====
    /** 基础配送费 */
    private BigDecimal baseFee;
    /** 距离加价 */
    private BigDecimal distanceFee;
    /** 重量加价 */
    private BigDecimal weightFee;
    /** 天气系数 */
    private BigDecimal weatherMultiplier;
    /** 时段系数 */
    private BigDecimal timeMultiplier;
    /** 是否免运费 */
    private boolean freeShipping;
    /** 免运费原因 */
    private String freeReason;
}