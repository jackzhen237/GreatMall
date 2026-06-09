package org.example.mall_tiny01.feign;

import org.example.mall_tiny01.dto.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "mall-oms")
public interface OmsFeignClient {

    @PostMapping("/order/payCallback")
    Result payCallback(@RequestParam("outTradeNo") String outTradeNo,
                       @RequestParam("tradeNo") String tradeNo);
}
