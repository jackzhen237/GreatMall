package org.example.mall_tiny01.feign;

import org.example.mall_tiny01.dto.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@FeignClient(name = "mall-ai")
public interface AiFeignClient {

    @PostMapping("/api/agent/fulfillment/notify")
    Result<Map<String, Object>> deliveryNotification(@RequestBody Map<String, Object> request);

    /** AI动态调整派单权重 */
    @GetMapping("/api/agent/dispatch/weights")
    Result<Map<String, Object>> getDispatchWeights(@RequestParam("loadRate") Double loadRate);

    /** AI生成个性化派单通知 */
    @PostMapping("/api/agent/dispatch/notification")
    Result<Map<String, Object>> generateDispatchNotification(@RequestBody Map<String, Object> request);
}
