package org.example.mall_tiny01.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 配送费实时上下文（Agent 写入，DeliveryFeeService 读取）。
 *
 * Redis Key: delivery:context
 */
@Slf4j
@Component
public class DeliveryContext {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private static final String KEY = "delivery:context";

    /** 天气: clear / rain / storm / extreme */
    public String getWeather() {
        String v = (String) stringRedisTemplate.opsForHash().get(KEY, "weather");
        return v != null ? v : "clear";
    }

    /** 是否节假日 */
    public boolean isHoliday() {
        return "true".equals(stringRedisTemplate.opsForHash().get(KEY, "holiday"));
    }

    public Map<String, String> getAll() {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(KEY);
        Map<String, String> result = new HashMap<>();
        if (entries != null) entries.forEach((k, v) -> result.put(k.toString(), v.toString()));
        return result;
    }

    /** Agent 调用：更新上下文 */
    public void update(Map<String, String> params) {
        if (params == null || params.isEmpty()) return;
        params.forEach((k, v) -> stringRedisTemplate.opsForHash().put(KEY, k, v));
        log.info("配送上下文已更新: {}", params);
    }
}
