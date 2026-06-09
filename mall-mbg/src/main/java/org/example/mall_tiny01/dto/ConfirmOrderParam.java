package org.example.mall_tiny01.dto;

import lombok.Data;
import java.util.List;

@Data
public class ConfirmOrderParam {
    private List<Long> cartIds;
    private Long couponId;
    private Long addressId;
}
