package org.example.mall_tiny01.config;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 配送费动态权重配置（Redis Hash，Agent 可在线调整）。
 *
 * Redis Key: delivery:weights
 * Agent 调用 /delivery/weights 接口修改后即时生效，
 * 无需重启服务。
 */
@Slf4j
@Component
public class DeliveryWeightConfig {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private static final String KEY = "delivery:weights";

    // ==================== 默认值 ====================

    /** 基础配送费 */
    public BigDecimal getBaseFee()              { return getDecimal("baseFee", "5.00"); }

    /** 每公里加价 */
    public BigDecimal getDistancePerKm()        { return getDecimal("distancePerKm", "2.00"); }

    /** 每公斤加价（超过 2kg 起算） */
    public BigDecimal getWeightPerKg()          { return getDecimal("weightPerKg", "1.00"); }

    /** 免运费订单金额阈值 */
    public BigDecimal getFreeThreshold()        { return getDecimal("freeThreshold", "99.00"); }

    /** 晴天权重 */
    public BigDecimal getWeatherClear()         { return getDecimal("weather.clear", "1.00"); }

    /** 雨天权重 */
    public BigDecimal getWeatherRain()          { return getDecimal("weather.rain", "1.30"); }

    /** 暴雨权重 */
    public BigDecimal getWeatherStorm()         { return getDecimal("weather.storm", "1.50"); }

    /** 极端天气权重 */
    public BigDecimal getWeatherExtreme()       { return getDecimal("weather.extreme", "2.00"); }

    /** 平常时段权重 */
    public BigDecimal getTimeNormal()           { return getDecimal("time.normal", "1.00"); }

    /** 高峰期权重（11:00-13:00, 17:00-19:00） */
    public BigDecimal getTimePeak()             { return getDecimal("time.peak", "1.20"); }

    /** 深夜权重（22:00-06:00） */
    public BigDecimal getTimeNight()            { return getDecimal("time.night", "1.50"); }

    /** 节假日权重 */
    public BigDecimal getHolidayMultiplier()    { return getDecimal("holiday", "1.50"); }

    // ==================== 读写方法 ====================

    private BigDecimal getDecimal(String field, String def) {
        String val = (String) stringRedisTemplate.opsForHash().get(KEY, field);
        if (val == null) {
            // 首次读取自动初始化
            stringRedisTemplate.opsForHash().put(KEY, field, def);
            return new BigDecimal(def);
        }
        return new BigDecimal(val);
    }

    /**
     * 获取所有权重（供前端 / Agent 查看）
     */
    public Map<String, String> getAllWeights() {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(KEY);
        Map<String, String> result = new HashMap<>();
        if (entries != null) {
            entries.forEach((k, v) -> result.put(k.toString(), v.toString()));
        }
        return result;
    }

    /**
     * 批量更新权重（供 Agent 调用）
     */
    public void updateWeights(Map<String, String> updates) {
        if (updates == null || updates.isEmpty()) return;
        Map<String, String> flat = new HashMap<>();
        updates.forEach((k, v) -> flat.put(k, v));
        stringRedisTemplate.opsForHash().putAll(KEY, flat);
        log.info("配送费权重已更新: {}", JSON.toJSONString(updates));
    }
}
