package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.dto.RiderDTO;
import org.example.mall_tiny01.mbg.mapper.UmsRiderMapper;
import org.example.mall_tiny01.mbg.model.UmsRider;
import org.example.mall_tiny01.service.RiderService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class RiderServiceImpl implements RiderService {

    @Autowired
    private UmsRiderMapper riderMapper;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    private static final String RIDER_LOCATION_KEY = "rider:location";
    private static final String RIDER_INFO_KEY = "rider:info:";
    private static final String RIDER_IDLE_POOL_KEY = "rider:idle:pool";
    private static final String RIDER_HEARTBEAT_KEY = "rider:heartbeat:";

    @Override
    public Long registerRider(RiderDTO riderDTO) {
        UmsRider rider = new UmsRider();
        BeanUtils.copyProperties(riderDTO, rider, "riderId");
        riderMapper.insertSelective(rider);
        Long riderId = rider.getId();

        // 缓存到 Redis
        cacheRiderInfo(riderId, riderDTO);

        // 如果有初始坐标，加入 GEO
        if (riderDTO.getLatitude() != null && riderDTO.getLongitude() != null) {
            Point point = new Point(riderDTO.getLongitude(), riderDTO.getLatitude());
            redisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, riderId.toString());
        }

        log.info("骑手注册成功 - riderId: {}, name: {}", riderId, riderDTO.getRiderName());
        return riderId;
    }

    @Override
    public String updateRider(RiderDTO riderDTO) {
        Long riderId = riderDTO.getRiderId();
        UmsRider rider = new UmsRider();
        BeanUtils.copyProperties(riderDTO, rider);
        rider.setId(riderId);
        riderMapper.updateByPrimaryKeySelective(rider);

        // 删除缓存，下次查询回填
        redisTemplate.delete(RIDER_INFO_KEY + riderId);
        log.info("骑手信息更新 - riderId: {}", riderId);
        return "骑手信息更新成功";
    }

    @Override
    public RiderDTO getRiderDetail(Long riderId) {
        // 1. 查 Redis 缓存
        String cacheKey = RIDER_INFO_KEY + riderId;
        RiderDTO cached = (RiderDTO) redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) return cached;

        // 2. 查数据库
        UmsRider rider = riderMapper.selectByPrimaryKey(riderId);
        if (rider == null) return null;

        RiderDTO dto = toDTO(rider);
        redisTemplate.opsForValue().set(cacheKey, dto, 30, TimeUnit.MINUTES);
        return dto;
    }

    @Override
    public String updateRiderLocation(Long riderId, Double latitude, Double longitude) {
        Point point = new Point(longitude, latitude);
        redisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, riderId.toString());

        // 更新 DB（最后位置）
        UmsRider rider = new UmsRider();
        rider.setId(riderId);
        rider.setLatitude(latitude);
        rider.setLongitude(longitude);
        riderMapper.updateByPrimaryKeySelective(rider);

        return "位置更新成功";
    }

    @Override
    public List<Map<String, Object>> queryNearbyIdleRiders(Double userLatitude, Double userLongitude, Double radius) {
        List<Map<String, Object>> result = new ArrayList<>();
        Circle circle = new Circle(new Point(userLongitude, userLatitude), new Distance(radius, Metrics.KILOMETERS));
        GeoResults<RedisGeoCommands.GeoLocation<Object>> geoResults =
                redisTemplate.opsForGeo().radius(RIDER_LOCATION_KEY, circle);

        if (geoResults == null || geoResults.getContent().isEmpty()) return result;

        for (GeoResult<RedisGeoCommands.GeoLocation<Object>> geo : geoResults.getContent()) {
            Long riderId = Long.parseLong(geo.getContent().getName().toString());
            double dist = geo.getDistance().getValue();

            RiderDTO rider = getRiderDetail(riderId);
            if (rider == null || rider.getIsIdle() == null || rider.getIsIdle() != 1) continue;

            Map<String, Object> map = new HashMap<>();
            map.put("riderId", riderId);
            map.put("riderName", rider.getRiderName());
            map.put("distance", dist);
            map.put("rating", rider.getRating());
            map.put("currentOrders", rider.getCurrentOrderCount());
            result.add(map);
        }

        result.sort(Comparator.comparingDouble(m -> (Double) m.get("distance")));
        log.info("查询到 {} 名空闲骑手", result.size());
        return result;
    }

    @Override
    public String updateRiderStatus(Long riderId, Integer isIdle) {
        UmsRider rider = new UmsRider();
        rider.setId(riderId);
        rider.setIsIdle(isIdle);
        riderMapper.updateByPrimaryKeySelective(rider);

        redisTemplate.delete(RIDER_INFO_KEY + riderId);

        // 空闲则加入池，忙碌则移除
        if (isIdle == 1) {
            redisTemplate.opsForSet().add(RIDER_IDLE_POOL_KEY, riderId.toString());
        } else {
            redisTemplate.opsForSet().remove(RIDER_IDLE_POOL_KEY, riderId.toString());
        }

        return "状态更新成功";
    }

    @Override
    public String updateRiderOrderCount(Long riderId, Integer orderCount) {
        UmsRider rider = new UmsRider();
        rider.setId(riderId);
        rider.setCurrentOrderCount(orderCount);
        if (orderCount <= 0) rider.setIsIdle(1);
        riderMapper.updateByPrimaryKeySelective(rider);

        redisTemplate.delete(RIDER_INFO_KEY + riderId);

        if (orderCount <= 0) {
            redisTemplate.opsForSet().add(RIDER_IDLE_POOL_KEY, riderId.toString());
        } else {
            redisTemplate.opsForSet().remove(RIDER_IDLE_POOL_KEY, riderId.toString());
        }

        return "订单数更新成功";
    }

    @Override
    public String completeOrder(Long riderId, Double deliveryMinutes) {
        RiderDTO rider = getRiderDetail(riderId);
        if (rider == null) return "骑手不存在";

        UmsRider update = new UmsRider();
        update.setId(riderId);
        update.setTodayCompletedOrders((rider.getTodayCompletedOrders() != null ? rider.getTodayCompletedOrders() : 0) + 1);
        update.setTotalDeliveries((rider.getTotalDeliveries() != null ? rider.getTotalDeliveries() : 0) + 1);

        // 加权平均配送时长
        if (rider.getAvgDeliveryMinutes() != null && rider.getTotalDeliveries() != null && rider.getTotalDeliveries() > 0) {
            double oldAvg = rider.getAvgDeliveryMinutes();
            int total = rider.getTotalDeliveries();
            update.setAvgDeliveryMinutes((oldAvg * total + deliveryMinutes) / (total + 1));
        } else {
            update.setAvgDeliveryMinutes(deliveryMinutes);
        }

        int newCount = Math.max(0, (rider.getCurrentOrderCount() != null ? rider.getCurrentOrderCount() : 1) - 1);
        update.setCurrentOrderCount(newCount);
        if (newCount <= 0) update.setIsIdle(1);

        riderMapper.updateByPrimaryKeySelective(update);
        redisTemplate.delete(RIDER_INFO_KEY + riderId);

        if (newCount <= 0) {
            redisTemplate.opsForSet().add(RIDER_IDLE_POOL_KEY, riderId.toString());
        }

        log.info("骑手 {} 完成订单, 新平均配送时长={}", riderId, update.getAvgDeliveryMinutes());
        return "订单完成";
    }

    @Override
    public void initRiderLocationIndex() {
        List<UmsRider> riders = riderMapper.selectAllActive();
        if (riders == null || riders.isEmpty()) return;

        int count = 0;
        for (UmsRider rider : riders) {
            if (rider.getLatitude() != null && rider.getLongitude() != null) {
                Point point = new Point(rider.getLongitude(), rider.getLatitude());
                redisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, rider.getId().toString());
                count++;
            }
        }
        log.info("骑手位置索引初始化完成，加载 {} 名骑手", count);
    }

    @Override
    public void joinPool(Long riderId) {
        redisTemplate.opsForSet().add(RIDER_IDLE_POOL_KEY, riderId.toString());
        redisTemplate.opsForValue().set(RIDER_HEARTBEAT_KEY + riderId, "1", 60, TimeUnit.SECONDS);
        log.info("骑手 {} 上线", riderId);
    }

    @Override
    public void heartbeat(Long riderId) {
        redisTemplate.opsForValue().set(RIDER_HEARTBEAT_KEY + riderId, "1", 60, TimeUnit.SECONDS);
    }

    private void cacheRiderInfo(Long riderId, RiderDTO dto) {
        redisTemplate.opsForValue().set(RIDER_INFO_KEY + riderId, dto, 30, TimeUnit.MINUTES);
    }

    private RiderDTO toDTO(UmsRider rider) {
        RiderDTO dto = new RiderDTO();
        dto.setRiderId(rider.getId());
        dto.setRiderName(rider.getRiderName());
        dto.setRiderPhone(rider.getRiderPhone());
        dto.setIdCard(rider.getIdCard());
        dto.setRiderType(rider.getRiderType());
        dto.setLatitude(rider.getLatitude());
        dto.setLongitude(rider.getLongitude());
        dto.setIsIdle(rider.getIsIdle());
        dto.setCurrentOrderCount(rider.getCurrentOrderCount());
        dto.setTodayCompletedOrders(rider.getTodayCompletedOrders());
        dto.setAvgDeliveryMinutes(rider.getAvgDeliveryMinutes());
        dto.setRating(rider.getRating());
        dto.setTotalDeliveries(rider.getTotalDeliveries());
        dto.setJoinDate(rider.getJoinDate());
        dto.setStatus(rider.getStatus());
        return dto;
    }
}
