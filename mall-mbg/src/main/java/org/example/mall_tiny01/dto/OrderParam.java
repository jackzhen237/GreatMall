package org.example.mall_tiny01.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class OrderParam implements Serializable {

    @ApiModelProperty("购物车商品ID列表")
    private List<Long> cartIds;

    @ApiModelProperty("优惠券ID，可不选")
    private Long couponId;

    @ApiModelProperty("收货地址ID")
    private Long memberReceiveAddressId;

    @ApiModelProperty("支付方式：0->支付宝，1->微信")
    private Integer payType;

    @ApiModelProperty("使用积分数量")
    private Integer useIntegration;

    @ApiModelProperty("前端生成的幂等性UUID")
    private String orderUuid;

    private static final long serialVersionUID = 1L;
}
