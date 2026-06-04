package org.example.mall_tiny01.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 骑手信息 DTO（即时零售）
 */
@Data
public class RiderDTO implements Serializable {

    @ApiModelProperty("骑手ID")
    private Long riderId;

    @ApiModelProperty("骑手姓名")
    private String riderName;

    @ApiModelProperty("骑手手机号")
    private String riderPhone;

    @ApiModelProperty("身份证号")
    private String idCard;

    @ApiModelProperty("骑手类型：1-专职，2-兼职")
    private Integer riderType;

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

    @ApiModelProperty("累计配送单数")
    private Integer totalDeliveries;

    @ApiModelProperty("入职时间")
    private Date joinDate;

    @ApiModelProperty("骑手状态：0-离职，1-在职，2-暂停接单")
    private Integer status;

    private static final long serialVersionUID = 1L;
}
