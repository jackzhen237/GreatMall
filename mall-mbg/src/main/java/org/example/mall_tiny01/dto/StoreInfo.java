package org.example.mall_tiny01.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * 门店信息 DTO（即时零售）
 */
@Data
public class StoreInfo implements Serializable {

    @ApiModelProperty("门店ID")
    private Long storeId;

    @ApiModelProperty("门店名称")
    private String storeName;

    @ApiModelProperty("门店编码")
    private String storeCode;

    @ApiModelProperty("门店类型：1-旗舰店，2-专卖店，3-便利店")
    private Integer storeType;

    @ApiModelProperty("省份")
    private String province;

    @ApiModelProperty("城市")
    private String city;

    @ApiModelProperty("区县")
    private String district;

    @ApiModelProperty("详细地址")
    private String address;

    @ApiModelProperty("纬度")
    private Double latitude;

    @ApiModelProperty("经度")
    private Double longitude;

    @ApiModelProperty("联系电话")
    private String phone;

    @ApiModelProperty("营业时间（格式：09:00-22:00）")
    private String businessHours;

    @ApiModelProperty("配送范围（公里）")
    private Double deliveryRadius;

    @ApiModelProperty("平均配送时长（分钟）")
    private Integer avgDeliveryMinutes;

    @ApiModelProperty("门店状态：0-停业，1-营业中")
    private Integer status;

    @ApiModelProperty("评分（1-5分）")
    private Double rating;

    @ApiModelProperty("月销量")
    private Integer monthlySales;

    private static final long serialVersionUID = 1L;
}
