package org.example.mall_tiny01.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 即时零售履约参数
 */
@Data
public class FulfillmentParam implements Serializable {

    @ApiModelProperty("订单ID")
    private Long orderId;

    @ApiModelProperty("骑手ID")
    private Long riderId;

    @ApiModelProperty("骑手姓名")
    private String riderName;

    @ApiModelProperty("骑手手机号")
    private String riderPhone;

    @ApiModelProperty("门店ID")
    private Long storeId;

    @ApiModelProperty("门店名称")
    private String storeName;

    @ApiModelProperty("门店纬度")
    private Double storeLatitude;

    @ApiModelProperty("门店经度")
    private Double storeLongitude;

    @ApiModelProperty("用户纬度")
    private Double userLatitude;

    @ApiModelProperty("用户经度")
    private Double userLongitude;

    @ApiModelProperty("预计送达时间（分钟）")
    private Integer estimatedMinutes;

    @ApiModelProperty("配送距离（公里）")
    private Double deliveryDistance;

    @ApiModelProperty("搜索半径（公里）")
    private Double radius;

    @ApiModelProperty("是否智能派单：0-否，1-是")
    private Integer useSmartDispatch;

    @ApiModelProperty("异常原因")
    private String exceptionReason;

    private static final long serialVersionUID = 1L;
}
