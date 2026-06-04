package org.example.mall_tiny01.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * 骑手信息 DTO
 */
@Data
public class RiderInfo implements Serializable {

    @ApiModelProperty("骑手ID")
    private Long riderId;

    @ApiModelProperty("骑手姓名")
    private String riderName;

    @ApiModelProperty("骑手手机号")
    private String riderPhone;

    @ApiModelProperty("当前纬度")
    private Double latitude;

    @ApiModelProperty("当前经度")
    private Double longitude;

    @ApiModelProperty("是否空闲：0-忙碌，1-空闲")
    private Integer isIdle;

    @ApiModelProperty("当前订单数")
    private Integer currentOrderCount;

    @ApiModelProperty("今日完成订单数")
    private Integer todayCompletedOrders;

    @ApiModelProperty("平均配送时长（分钟）")
    private Double avgDeliveryMinutes;

    @ApiModelProperty("评分（1-5分）")
    private Double rating;

    @ApiModelProperty("距离用户距离（公里）")
    private Double distanceToUser;

    private static final long serialVersionUID = 1L;
}
