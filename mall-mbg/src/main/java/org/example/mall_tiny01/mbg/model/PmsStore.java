package org.example.mall_tiny01.mbg.model;

import lombok.Data;
import java.io.Serializable;
import java.util.Date;

@Data
public class PmsStore implements Serializable {

    private Long id;

    private String storeName;

    private String storeCode;

    private Integer storeType;

    private String province;

    private String city;

    private String district;

    private String address;

    private Double latitude;

    private Double longitude;

    private String phone;

    private String businessHours;

    private Double deliveryRadius;

    private Integer avgDeliveryMinutes;

    private Integer status;

    private Double rating;

    private Integer monthlySales;

    private Date createTime;

    private Date updateTime;

    private Integer deleteStatus;

    private static final long serialVersionUID = 1L;
}
