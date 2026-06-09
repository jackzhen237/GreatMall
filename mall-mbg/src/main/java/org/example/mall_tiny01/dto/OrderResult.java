package org.example.mall_tiny01.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

@Data
public class OrderResult implements Serializable {

    private Long orderId;
    private String orderSn;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "0.00")
    private BigDecimal payAmount;

    private String subject;

    private static final long serialVersionUID = 1L;
}
