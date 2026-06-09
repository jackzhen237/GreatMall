package org.example.mall_tiny01.scheduler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;

import java.util.Set;

/**
 * 骑手心跳检测定时器 —— 每30秒扫描，踢出离线骑手。
 *
 * 策略：
 *   rider:heartbeat:{riderId} 的 TTL = 60秒，
 *   前端每30秒续约一次。TTL 过期 → key 自动消失 → 判定离线。
 *
 * 踢出操作（等同于 leavePool）：
 *   1. 从 rider:idle:pool 移除
 *   2. 从 rider:location GEO 移除
 *   3. 删除 rider:info:{riderId} 缓存
 *   4. 删除心跳 key 残留
 */
@Slf4j
@Component
public class RiderHeartbeatScheduler {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private static final String RIDER_IDLE_POOL_KEY = "rider:idle:pool";
    private static final String RIDER_LOCATION_KEY = "rider:location";
    private static final String RIDER_INFO_KEY = "rider:info:";
    private static final String RIDER_HEARTBEAT_KEY = "rider:heartbeat:";

    @Scheduled(fixedRate = 30000)
    public void cleanOfflineRiders() {
        int removed = 0;
        try {
            // ① 扫描空闲池，踢出无心跳的骑手
            Set<Object> idleRiderIds = redisTemplate.opsForSet().members(RIDER_IDLE_POOL_KEY);
            if (idleRiderIds != null) {
                for (Object obj : idleRiderIds) {
                    String riderIdStr = obj.toString();
                    if (kickIfNoHeartbeat(riderIdStr)) removed++;
                }
            }
            // ② 扫描 GEO 位置索引，清理所有无心跳的残留骑手数据
            try {
                GeoResults<RedisGeoCommands.GeoLocation<String>> geoAll =
                        stringRedisTemplate.opsForGeo().radius(RIDER_LOCATION_KEY,
                                new Circle(new Point(0, 0),
                                        new Distance(20000, Metrics.KILOMETERS)));
                if (geoAll != null) {
                    for (var geo : geoAll.getContent()) {
                        String riderIdStr = geo.getContent().getName();
                        // 已从空闲池踢过，跳过
                        if (idleRiderIds != null && idleRiderIds.contains(riderIdStr)) continue;
                        if (kickIfNoHeartbeat(riderIdStr)) removed++;
                    }
                }
            } catch (Exception e) {
                log.debug("GEO全量扫描跳过(可能key为空): {}", e.getMessage());
            }
        } catch (Exception e) {
            log.error("心跳检测异常", e);
        }
        if (removed > 0) {
            log.info("心跳检测完成，踢出 {} 个离线骑手", removed);
        }
    }

    private boolean kickIfNoHeartbeat(String riderIdStr) {
        String heartbeatKey = RIDER_HEARTBEAT_KEY + riderIdStr;
        if (Boolean.FALSE.equals(redisTemplate.hasKey(heartbeatKey))) {
            log.info("骑手 {} 心跳过期，清理所有数据", riderIdStr);
            redisTemplate.opsForSet().remove(RIDER_IDLE_POOL_KEY, riderIdStr);
            stringRedisTemplate.opsForGeo().remove(RIDER_LOCATION_KEY, riderIdStr);
            redisTemplate.delete(RIDER_INFO_KEY + riderIdStr);
            return true;
        }
        return false;
    }
}
