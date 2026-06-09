package org.example.mall_tiny01.service;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.DeliveryContext;
import org.example.mall_tiny01.config.DeliveryWeightConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalTime;

/**
 * 配送费计算服务 —— 多因子动态定价
 *
 * 公式：
 *   deliveryFee = (baseFee + distanceFee + weightFee)
 *               × weatherMultiplier（Agent 写入 delivery:context）
 *               × timeMultiplier（服务端 LocalTime 判断）
 *               × holidayMultiplier（Agent 写入 delivery:context）
 *
 *   如果 orderAmount >= freeThreshold → deliveryFee = 0
 *
 * 距离：调用方通过 Redis GEORADIUS 获取（store:geo → 用户地址）
 * 重量：调用方通过 PmsProduct.weight 汇总
 */
@Slf4j
@Service
public class DeliveryFeeService {

    @Autowired
    private DeliveryWeightConfig cfg;

    @Autowired
    private DeliveryContext ctx;

    @Data
    public static class DeliveryFeeResult {
        private BigDecimal baseFee;
        private BigDecimal distanceFee;
        private BigDecimal weightFee;
        private BigDecimal weatherMultiplier;
        private BigDecimal timeMultiplier;
        private BigDecimal totalFee;
        private boolean freeShipping;
        private String freeReason;
    }

    /**
     * @param orderAmount  订单商品总价
     * @param distanceKm   配送距离（公里），由调用方通过 Redis GEODIST/GEORADIUS 计算
     * @param weightKg     商品总重量（公斤），由调用方从 PmsProduct.weight 汇总
     */
    public DeliveryFeeResult calculate(BigDecimal orderAmount, double distanceKm, double weightKg) {
        DeliveryFeeResult r = new DeliveryFeeResult();

        // 1. 免运费
        if (orderAmount.compareTo(cfg.getFreeThreshold()) >= 0) {
            r.setFreeShipping(true);
            r.setFreeReason("订单满 ¥" + cfg.getFreeThreshold() + " 免运费");
            r.setTotalFee(BigDecimal.ZERO);
            return r;
        }

        // 2. 基础费
        r.setBaseFee(cfg.getBaseFee());

        // 3. 距离加价（每公里 × distancePerKm）
        BigDecimal distFee = BigDecimal.valueOf(Math.max(distanceKm, 0.5))
                .multiply(cfg.getDistancePerKm()).setScale(2, RoundingMode.HALF_UP);
        r.setDistanceFee(distFee);

        // 4. 重量加价（超 2kg 起算）
        BigDecimal wFee = BigDecimal.ZERO;
        if (weightKg > 2.0) {
            wFee = BigDecimal.valueOf(weightKg - 2.0)
                    .multiply(cfg.getWeightPerKg()).setScale(2, RoundingMode.HALF_UP);
        }
        r.setWeightFee(wFee);

        // 5. 天气系数（Agent 写入 delivery:context）
        String weather = ctx.getWeather();
        BigDecimal weatherMul;
        switch (weather) {
            case "rain":    weatherMul = cfg.getWeatherRain();    break;
            case "storm":   weatherMul = cfg.getWeatherStorm();   break;
            case "extreme": weatherMul = cfg.getWeatherExtreme(); break;
            default:        weatherMul = cfg.getWeatherClear();
        }
        r.setWeatherMultiplier(weatherMul);

        // 6. 时段系数（服务端判断，无需 Agent）
        BigDecimal timeMul = getTimeMultiplier();
        r.setTimeMultiplier(timeMul);

        // 7. 节假日系数（Agent 写入 delivery:context）
        BigDecimal holidayMul = ctx.isHoliday() ? cfg.getHolidayMultiplier() : BigDecimal.ONE;

        // 8. 最终 = (base + dist + weight) × weather × time × holiday
        BigDecimal subtotal = r.getBaseFee().add(distFee).add(wFee);
        BigDecimal total = subtotal.multiply(weatherMul).multiply(timeMul).multiply(holidayMul)
                .setScale(2, RoundingMode.HALF_UP);

        // 封顶 ¥50
        if (total.compareTo(new BigDecimal("50")) > 0) {
            total = new BigDecimal("50.00");
        }

        r.setTotalFee(total);
        return r;
    }

    private BigDecimal getTimeMultiplier() {
        LocalTime now = LocalTime.now();
        if (now.isAfter(LocalTime.of(22, 0)) || now.isBefore(LocalTime.of(6, 0))) {
            return cfg.getTimeNight();
        }
        if (now.isAfter(LocalTime.of(11, 0)) && now.isBefore(LocalTime.of(13, 0))) {
            return cfg.getTimePeak();
        }
        if (now.isAfter(LocalTime.of(17, 0)) && now.isBefore(LocalTime.of(19, 0))) {
            return cfg.getTimePeak();
        }
        return cfg.getTimeNormal();
    }
}
