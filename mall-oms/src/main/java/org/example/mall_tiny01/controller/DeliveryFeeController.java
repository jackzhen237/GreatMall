package org.example.mall_tiny01.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.DeliveryContext;
import org.example.mall_tiny01.config.DeliveryWeightConfig;
import org.example.mall_tiny01.service.DeliveryFeeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 配送费接口 —— AI Agent 调权重 + 写上下文 + 预览计算
 */
@Slf4j
@Api(tags = "配送费管理")
@RestController
@RequestMapping("/delivery")
public class DeliveryFeeController {

    @Autowired
    private DeliveryWeightConfig weightConfig;

    @Autowired
    private DeliveryContext deliveryContext;

    @Autowired
    private DeliveryFeeService deliveryFeeService;

    // ===== 权重（Agent 调参） =====

    @GetMapping("/weights")
    @ApiOperation("查看当前配送费权重")
    public Map<String, String> getWeights() {
        return weightConfig.getAllWeights();
    }

    @PostMapping("/weights")
    @ApiOperation("AI Agent 动态更新配送费权重")
    public String updateWeights(@RequestBody Map<String, String> updates) {
        weightConfig.updateWeights(updates);
        log.info("Agent 更新了配送费权重");
        return "ok";
    }

    // ===== 上下文（Agent 写入天气/节假日） =====

    @GetMapping("/context")
    @ApiOperation("查看当前配送上下文（天气/节假日）")
    public Map<String, String> getContext() {
        return deliveryContext.getAll();
    }

    @PostMapping("/context")
    @ApiOperation("AI Agent 更新配送上下文（天气、节假日）")
    public String updateContext(@RequestBody Map<String, String> params) {
        deliveryContext.update(params);
        log.info("Agent 更新了配送上下文: {}", params);
        return "ok";
    }

    // ===== 预览 =====

    @GetMapping("/preview")
    @ApiOperation("预览配送费（天气/时段从上下文和服务端读取）")
    public DeliveryFeeService.DeliveryFeeResult preview(
            @RequestParam(defaultValue = "0") BigDecimal orderAmount,
            @RequestParam(defaultValue = "3.0") double distanceKm,
            @RequestParam(defaultValue = "0.5") double weightKg) {
        return deliveryFeeService.calculate(orderAmount, distanceKm, weightKg);
    }
}
