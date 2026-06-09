package org.example.mall_tiny01.consumer;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 地址编码消费者 —— 高德地图 API
 *
 * 流程：
 *   1. 标准化地址文本（去空格/统一格式）
 *   2. HGET addr:text:{text} → 命中跳过
 *   3. 未命中 → 高德地理编码 API → HSET addr:text:{text} → GEOADD addr:geo
 */
@Slf4j
@Component
public class AddrGeocodeConsumer {

    @Autowired
    private StringRedisTemplate redis;

    private final RestTemplate rest = new RestTemplate();

    private static final String AMAP_KEY = "d681f73afcd8e5d895869469a54e098e";
    private static final String AMAP_GEO_URL = "https://restapi.amap.com/v3/geocode/geo";

    @RabbitListener(queues = RabbitMQConfig.ADDR_GEOCODE_QUEUE, containerFactory = "textListenerContainerFactory")
    public void handle(String message) {
        Map<String, Object> msg = JSON.parseObject(message, Map.class);
        Long addressId = Long.valueOf(msg.get("addressId").toString());
        String text = (String) msg.get("text");
        if (text == null || text.isEmpty()) return;

        try {
            // 1. 标准化文本
            String norm = normalize(text);

            // 2. 查 addr:text 缓存
            Boolean exists = redis.opsForHash().hasKey("addr:text:" + norm, "addressId");
            if (Boolean.TRUE.equals(exists)) {
                String lng = (String) redis.opsForHash().get("addr:text:" + norm, "lng");
                String lat = (String) redis.opsForHash().get("addr:text:" + norm, "lat");
                if (lng != null && lat != null) {
                    redis.opsForGeo().add("addr:geo",
                            new org.springframework.data.geo.Point(Double.parseDouble(lng), Double.parseDouble(lat)),
                            String.valueOf(addressId));
                    log.info("地址 {} 复用缓存坐标: lng={}, lat={}", addressId, lng, lat);
                }
                return;
            }

            // 3. 调高德地理编码 API
            String url = AMAP_GEO_URL + "?key=" + AMAP_KEY
                    + "&address=" + URLEncoder.encode(norm, StandardCharsets.UTF_8);
            String resp = rest.getForObject(url, String.class);
            log.info("高德API响应 - addressId: {}, url: {}", addressId, url);

            JSONObject root = JSON.parseObject(resp);
            if (!"1".equals(root.getString("status"))) {
                log.warn("高德API返回非成功状态 - addressId: {}, status: {}, info: {}",
                        addressId, root.getString("status"), root.getString("info"));
                return;
            }

            JSONArray geocodes = root.getJSONArray("geocodes");
            if (geocodes == null || geocodes.isEmpty()) {
                log.warn("高德API未找到地址: {}", norm);
                return;
            }

            JSONObject first = geocodes.getJSONObject(0);
            String location = first.getString("location"); // 格式: "lng,lat"
            String[] parts = location.split(",");
            double lng = Double.parseDouble(parts[0]);
            double lat = Double.parseDouble(parts[1]);

            log.info("地址编码完成 - addressId: {}, address: {}, lng: {}, lat: {}",
                    addressId, first.getString("formatted_address"), lng, lat);

            // 4. 写入 addr:text 缓存
            redis.opsForHash().put("addr:text:" + norm, "addressId", String.valueOf(addressId));
            redis.opsForHash().put("addr:text:" + norm, "lng", String.valueOf(lng));
            redis.opsForHash().put("addr:text:" + norm, "lat", String.valueOf(lat));
            redis.expire("addr:text:" + norm, 30, TimeUnit.DAYS);

            // 5. GEOADD addr:geo
            redis.opsForGeo().add("addr:geo",
                    new org.springframework.data.geo.Point(lng, lat), String.valueOf(addressId));

        } catch (Exception e) {
            log.error("地址编码失败 - addressId: {}", addressId, e);
        }
    }

    /** 标准化：去空格、去特殊字符 */
    private String normalize(String text) {
        return text.replaceAll("\\s+", "")
                .replaceAll("[#＃]|楼层.*|门牌号.*", "")
                .trim();
    }
}
