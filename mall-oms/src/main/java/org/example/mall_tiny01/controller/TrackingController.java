package org.example.mall_tiny01.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.dto.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 骑手位置实时追踪 Controller（即时零售核心模块）
 *
 * 业务流程：
 * - 骑手 App 每 5 秒调用 /reportLocation 上报位置
 * - 用户 App 每 3 秒调用 /riderLocation?orderId=xxx 查询骑手位置
 * - 定时任务每攒够 100 条位置记录，批量写入 MySQL
 */
@Api(tags = "TrackingController", description = "骑手位置实时追踪")
@RestController
@RequestMapping("/order/track")
public class TrackingController {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    // Redis Key 前缀
    private static final String RIDER_LOCATION_KEY = "order:track:rider:";  // 骑手当前位置
    private static final String ORDER_RIDER_KEY = "order:track:order:";     // 订单对应骑手
    private static final String LOCATION_LOG_KEY = "order:track:log:batch"; // 批量落库日志

    /**
     * 骑手上报位置（每 5 秒调用）
     *
     * @param orderId   订单 ID
     * @param riderId   骑手 ID
     * @param latitude  纬度
     * @param longitude 经度
     */
    @PostMapping("/reportLocation")
    @ApiOperation("骑手上报当前位置（每5秒调用一次）")
    public Result reportLocation(@RequestParam Long orderId,
                                  @RequestParam Long riderId,
                                  @RequestParam Double latitude,
                                  @RequestParam Double longitude) {
        // 1. 更新 Redis 中的骑手当前位置（TTL 30 秒——超时说明骑手掉线）
        Map<String, Object> loc = new HashMap<>();
        loc.put("riderId", riderId);
        loc.put("latitude", latitude);
        loc.put("longitude", longitude);
        loc.put("timestamp", System.currentTimeMillis());
        redisTemplate.opsForValue().set(RIDER_LOCATION_KEY + riderId, loc, 30, TimeUnit.SECONDS);

        // 2. 绑定订单 → 骑手关系
        redisTemplate.opsForValue().set(ORDER_RIDER_KEY + orderId, riderId.toString(), 30, TimeUnit.SECONDS);

        // 3. 位置记录追加到批量落库队列
        redisTemplate.opsForList().rightPush(LOCATION_LOG_KEY,
                riderId + "," + orderId + "," + latitude + "," + longitude + "," + System.currentTimeMillis());

        return Result.success();
    }

    /**
     * 用户查询骑手位置（每 3 秒轮询，替代 WebSocket）
     *
     * @param orderId 订单 ID
     * @return 骑手当前位置 + 距离（如果有用户坐标）
     */
    @GetMapping("/riderLocation")
    @ApiOperation("用户查询骑手实时位置（每3秒轮询一次）")
    public Result<Map<String, Object>> getRiderLocation(
            @RequestParam Long orderId,
            @RequestParam(required = false) Double userLat,
            @RequestParam(required = false) Double userLon) {

        // 1. 查订单对应的骑手
        Object riderObj = redisTemplate.opsForValue().get(ORDER_RIDER_KEY + orderId);
        if (riderObj == null) {
            return Result.error("骑手位置暂无数据");
        }

        Long riderId = Long.parseLong(riderObj.toString());

        // 2. 查骑手当前位置
        @SuppressWarnings("unchecked")
        Map<String, Object> loc = (Map<String, Object>) redisTemplate.opsForValue().get(RIDER_LOCATION_KEY + riderId);
        if (loc == null) {
            return Result.error("骑手位置暂无数据");
        }

        Map<String, Object> result = new HashMap<>(loc);

        // 3. 如果有用户坐标，计算距离
        if (userLat != null && userLon != null) {
            Double lat = toDouble(loc.get("latitude"));
            Double lon = toDouble(loc.get("longitude"));
            if (lat != null && lon != null) {
                double dist = calculateDistance(userLat, userLon, lat, lon);
                result.put("distance", dist);
                result.put("distanceText", String.format("%.1fkm", dist));
            }
        }

        return Result.success(result);
    }

    private Double toDouble(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Double) return (Double) obj;
        return Double.parseDouble(obj.toString());
    }

    /** Haversine 距离计算 */
    private double calculateDistance(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
