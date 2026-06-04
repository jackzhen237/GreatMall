package org.example.mall_tiny01.mbg.model;

import lombok.Data;
import java.io.Serializable;
import java.util.Date;

@Data
public class UmsRider implements Serializable {

    private Long id;

    private String riderName;

    private String riderPhone;

    private String idCard;

    private Integer riderType;

    private Double latitude;

    private Double longitude;

    private Integer isIdle;

    private Integer currentOrderCount;

    private Integer todayCompletedOrders;

    private Double avgDeliveryMinutes;

    private Double rating;

    private Integer totalDeliveries;

    private Date joinDate;

    private Integer status;

    private Date createTime;

    private Date updateTime;

    private static final long serialVersionUID = 1L;
}
