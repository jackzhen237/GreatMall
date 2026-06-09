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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 骑手管理服务实现类
 * 
 * 这个类负责管理所有骑手相关的业务逻辑，包括：
 * 1. 骑手注册和信息管理
 * 2. 骑手位置实时更新（用Redis GEO存储）
 * 3. 查询附近的空闲骑手（用于派单）
 * 4. 骑手状态管理（空闲/忙碌）
 * 5. 骑手池管理（用Redis Set存储空闲骑手ID）
 * 
 * 核心技术：
 * - Redis GEO：存储骑手位置，支持按距离查询
 * - Redis Set：存储空闲骑手池，方便快速获取空闲骑手
 * - 缓存策略：骑手信息缓存30分钟，减少数据库查询
 */
@Slf4j
@Service
public class RiderServiceImpl implements RiderService {

    @Autowired
    private UmsRiderMapper riderMapper;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    // ==================== Redis Key 常量定义 ====================
    
    /** 骑手位置集合的Key（Redis GEO类型） */
    private static final String RIDER_LOCATION_KEY = "rider:location";
    
    /** 骑手详细信息的Key前缀（完整Key = "rider:info:" + riderId） */
    private static final String RIDER_INFO_KEY = "rider:info:";
    
    /** 空闲骑手池的Key（Redis Set类型，只存空闲骑手的ID） */
    private static final String RIDER_IDLE_POOL_KEY = "rider:idle:pool";
    
    /** 骑手心跳Key前缀（用于检测骑手是否在线） */
    private static final String RIDER_HEARTBEAT_KEY = "rider:heartbeat:";

    /**
     * 注册新骑手
     * 
     * 这个方法用于骑手第一次加入平台时注册信息。
     * 
     * 做了三件事：
     * 1. 把骑手信息存到数据库（ums_rider表）
     * 2. 把骑手信息缓存到Redis（方便后续快速查询）
     * 3. 如果骑手有初始位置，加入Redis GEO（用于按距离查询）
     * 
     * @param riderDTO 骑手信息（姓名、手机号、身份证等）
     * @return 新骑手的ID
     */
    @Override
    public Long registerRider(RiderDTO riderDTO) {
        UmsRider rider = new UmsRider();
        BeanUtils.copyProperties(riderDTO, rider, "riderId");
        riderMapper.insertSelective(rider);
        Long riderId = rider.getId();

        // 缓存到 Redis（方便后续快速查询，不用每次都查数据库）
        cacheRiderInfo(riderId, riderDTO);

        // 如果有初始坐标，加入 GEO（用于按距离查询附近骑手）
        if (riderDTO.getLatitude() != null && riderDTO.getLongitude() != null) {
            Point point = new Point(riderDTO.getLongitude(), riderDTO.getLatitude());
            stringRedisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, riderId.toString());
        }

        log.info("骑手注册成功 - riderId: {}, name: {}", riderId, riderDTO.getRiderName());
        return riderId;
    }

    /**
     * 更新骑手信息
     * 
     * 当骑手修改个人信息（如手机号、姓名）时调用。
     * 
     * 做了两件事：
     * 1. 更新数据库中的骑手信息
     * 2. 删除Redis缓存（下次查询时会重新从数据库加载最新数据）
     * 
     * @param riderDTO 骑手新信息（必须包含riderId）
     * @return 操作结果消息
     */
    @Override
    public String updateRider(RiderDTO riderDTO) {
        Long riderId = riderDTO.getRiderId();
        UmsRider rider = new UmsRider();
        BeanUtils.copyProperties(riderDTO, rider);
        rider.setId(riderId);
        riderMapper.updateByPrimaryKeySelective(rider);

        // 删除缓存，下次查询回填（缓存失效策略）
        redisTemplate.delete(RIDER_INFO_KEY + riderId);
        log.info("骑手信息更新 - riderId: {}", riderId);
        return "骑手信息更新成功";
    }

    /**
     * 获取骑手详细信息
     * 
     * 查询骑手的完整信息（姓名、手机号、评分、当前订单数等）。
     * 
     * 查询策略（缓存优先）：
     * 1. 先查Redis缓存（速度快）
     * 2. 如果缓存没有，再查数据库
     * 3. 查到后写入缓存（缓存30分钟）
     * 
     * 这样可以减少数据库查询次数，提高性能。
     * 
     * @param riderId 骑手ID
     * @return 骑手详细信息，如果不存在返回null
     */
    @Override
    public RiderDTO getRiderDetail(Long riderId) {
        // 1. 查 Redis 缓存（缓存命中直接返回，速度快）
        String cacheKey = RIDER_INFO_KEY + riderId;
        RiderDTO cached = (RiderDTO) redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) return cached;

        // 2. 查数据库（缓存未命中时查数据库）
        UmsRider rider = riderMapper.selectByPrimaryKey(riderId);
        if (rider == null) return null;

        // 3. 写入缓存（缓存30分钟，下次查询就不用查数据库了）
        RiderDTO dto = toDTO(rider);
        redisTemplate.opsForValue().set(cacheKey, dto, 30, TimeUnit.MINUTES);
        return dto;
    }

    /**
     * 更新骑手位置
     * 
     * 骑手在APP上每5秒上报一次当前位置，这个方法负责更新位置信息。
     * 
     * 做了两件事：
     * 1. 更新Redis GEO（用于按距离查询附近骑手）
     * 2. 更新数据库（保存骑手的最后位置，用于历史记录）
     * 
     * Redis GEO是什么？
     * - Redis的一种特殊数据类型，专门存储地理位置
     * - 可以快速查询"某个点周围3公里内的所有骑手"
     * - 查询速度非常快，适合实时派单场景
     * 
     * @param riderId 骑手ID
     * @param latitude 纬度（如：39.9042）
     * @param longitude 经度（如：116.4074）
     * @return 操作结果消息
     */
    @Override
    public String updateRiderLocation(Long riderId, Double latitude, Double longitude) {
        log.info("[骑手GPS] riderId={}, lat={}, lng={}", riderId, latitude, longitude);
        Point point = new Point(longitude, latitude);
        // 更新Redis GEO（骑手的新位置）
        stringRedisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, riderId.toString());

        // 更新数据库（保存骑手的最后位置，用于历史记录和数据分析）
        UmsRider rider = new UmsRider();
        rider.setId(riderId);
        rider.setLatitude(latitude);
        rider.setLongitude(longitude);
        riderMapper.updateByPrimaryKeySelective(rider);

        return "位置更新成功";
    }

    /**
     * 查询附近的空闲骑手
     * 
     * 这是派单的核心方法！当用户下单后，需要找到附近的空闲骑手来配送。
     * 
     * 查询流程：
     * 1. 用Redis GEO查询指定范围内的所有骑手（比如3公里内）
     * 2. 过滤出空闲状态的骑手（is_idle = 1）
     * 3. 按距离排序（从近到远）
     * 
     * 为什么用Redis GEO？
     * - 传统方式：在数据库里用SQL计算距离，很慢
     * - Redis GEO：专门优化了地理位置查询，速度极快
     * 
     * @param userLatitude 用户位置的纬度
     * @param userLongitude 用户位置的经度
     * @param radius 查询半径（单位：公里）
     * @return 附近的空闲骑手列表（包含骑手ID、姓名、距离、评分等信息）
     */
    @Override
    public List<Map<String, Object>> queryNearbyIdleRiders(Double userLatitude, Double userLongitude, Double radius) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        // 1. 用Redis GEO查询范围内的骑手（核心查询）
        Circle circle = new Circle(new Point(userLongitude, userLatitude), new Distance(radius, Metrics.KILOMETERS));
        GeoResults<RedisGeoCommands.GeoLocation<Object>> geoResults =
                redisTemplate.opsForGeo().radius(RIDER_LOCATION_KEY, circle);

        if (geoResults == null || geoResults.getContent().isEmpty()) return result;

        // 2. 遍历查询结果，过滤出空闲骑手
        for (GeoResult<RedisGeoCommands.GeoLocation<Object>> geo : geoResults.getContent()) {
            Long riderId = Long.parseLong(geo.getContent().getName().toString());
            double dist = geo.getDistance().getValue();  // 骑手距离用户的距离（公里）

            // 查询骑手详细信息
            RiderDTO rider = getRiderDetail(riderId);
            
            // 只保留空闲骑手（is_idle = 1）
            if (rider == null || rider.getIsIdle() == null || rider.getIsIdle() != 1) continue;

            // 组装返回数据
            Map<String, Object> map = new HashMap<>();
            map.put("riderId", riderId);
            map.put("riderName", rider.getRiderName());
            map.put("distance", dist);  // 距离（公里）
            map.put("rating", rider.getRating());  // 评分（1-5分）
            map.put("currentOrders", rider.getCurrentOrderCount());  // 当前订单数
            result.add(map);
        }

        // 3. 按距离排序（从近到远）
        result.sort(Comparator.comparingDouble(m -> (Double) m.get("distance")));
        log.info("查询到 {} 名空闲骑手", result.size());
        return result;
    }

    /**
     * 更新骑手状态（空闲/忙碌）
     * 
     * 当骑手接单或完成订单时，需要更新状态。
     * 
     * 做了三件事：
     * 1. 更新数据库中的骑手状态
     * 2. 删除Redis缓存（下次查询时重新加载）
     * 3. 更新空闲骑手池（空闲时加入池，忙碌时移出池）
     * 
     * 空闲骑手池是什么？
     * - Redis的一个Set集合，只存空闲骑手的ID
     * - 派单时直接从这个池里取空闲骑手，不用遍历所有骑手
     * - 提高派单效率
     * 
     * @param riderId 骑手ID
     * @param isIdle 状态：1=空闲，0=忙碌
     * @return 操作结果消息
     */
    @Override
    public String updateRiderStatus(Long riderId, Integer isIdle) {
        UmsRider rider = new UmsRider();
        rider.setId(riderId);
        rider.setIsIdle(isIdle);
        riderMapper.updateByPrimaryKeySelective(rider);

        // 删除缓存（下次查询时重新加载最新状态）
        redisTemplate.delete(RIDER_INFO_KEY + riderId);

        // 更新空闲骑手池（核心逻辑）
        if (isIdle == 1) {
            // 骑手变空闲，加入池（可以被派单）
            redisTemplate.opsForSet().add(RIDER_IDLE_POOL_KEY, riderId.toString());
        } else {
            // 骑手变忙碌，移出池（不能被派单）
            redisTemplate.opsForSet().remove(RIDER_IDLE_POOL_KEY, riderId.toString());
        }

        return "状态更新成功";
    }

    /**
     * 更新骑手当前订单数
     * 
     * 当骑手接单或完成订单时，需要更新当前订单数。
     * 
     * 做了三件事：
     * 1. 更新数据库中的订单数
     * 2. 如果订单数变为0，自动设置骑手为空闲状态
     * 3. 更新空闲骑手池（订单数为0时加入池）
     * 
     * 为什么订单数为0就变空闲？
     * - 骑手完成所有订单后，可以接新订单
     * - 自动管理骑手状态，不需要手动调用updateRiderStatus
     * 
     * @param riderId 骑手ID
     * @param orderCount 新的订单数
     * @return 操作结果消息
     */
    @Override
    public String updateRiderOrderCount(Long riderId, Integer orderCount) {
        UmsRider rider = new UmsRider();
        rider.setId(riderId);
        rider.setCurrentOrderCount(orderCount);
        
        // 如果订单数变为0，自动设置骑手为空闲状态
        if (orderCount <= 0) rider.setIsIdle(1);
        
        riderMapper.updateByPrimaryKeySelective(rider);

        // 删除缓存（下次查询时重新加载）
        redisTemplate.delete(RIDER_INFO_KEY + riderId);

        // 更新空闲骑手池
        if (orderCount <= 0) {
            // 订单数为0，骑手变空闲，加入池
            redisTemplate.opsForSet().add(RIDER_IDLE_POOL_KEY, riderId.toString());
        } else {
            // 订单数>0，骑手忙碌，移出池
            redisTemplate.opsForSet().remove(RIDER_IDLE_POOL_KEY, riderId.toString());
        }

        return "订单数更新成功";
    }

    /**
     * 骑手完成订单
     * 
     * 当骑手完成一个订单的配送时调用。
     * 
     * 做了以下事情：
     * 1. 增加今日完成订单数和总完成订单数
     * 2. 更新平均配送时长（加权平均）
     * 3. 减少当前订单数
     * 4. 如果当前订单数变为0，自动设置骑手为空闲
     * 
     * 平均配送时长怎么计算？
     * - 不是简单平均，而是加权平均
     * - 公式：新平均 = (旧平均 × 总订单数 + 本次时长) / (总订单数 + 1)
     * - 这样可以更准确地反映骑手的配送效率
     * 
     * @param riderId 骑手ID
     * @param deliveryMinutes 本次配送时长（分钟）
     * @return 操作结果消息
     */
    @Override
    public String completeOrder(Long riderId, Double deliveryMinutes) {
        RiderDTO rider = getRiderDetail(riderId);
        if (rider == null) return "骑手不存在";

        UmsRider update = new UmsRider();
        update.setId(riderId);
        
        // 1. 增加今日完成订单数和总完成订单数
        update.setTodayCompletedOrders((rider.getTodayCompletedOrders() != null ? rider.getTodayCompletedOrders() : 0) + 1);
        update.setTotalDeliveries((rider.getTotalDeliveries() != null ? rider.getTotalDeliveries() : 0) + 1);

        // 2. 更新平均配送时长（加权平均）
        if (rider.getAvgDeliveryMinutes() != null && rider.getTotalDeliveries() != null && rider.getTotalDeliveries() > 0) {
            double oldAvg = rider.getAvgDeliveryMinutes();
            int total = rider.getTotalDeliveries();
            // 加权平均公式：新平均 = (旧平均 × 总订单数 + 本次时长) / (总订单数 + 1)
            update.setAvgDeliveryMinutes((oldAvg * total + deliveryMinutes) / (total + 1));
        } else {
            // 第一次配送，直接设置为本次时长
            update.setAvgDeliveryMinutes(deliveryMinutes);
        }

        // 3. 减少当前订单数（至少为0）
        int newCount = Math.max(0, (rider.getCurrentOrderCount() != null ? rider.getCurrentOrderCount() : 1) - 1);
        update.setCurrentOrderCount(newCount);
        
        // 4. 如果当前订单数变为0，自动设置骑手为空闲
        if (newCount <= 0) update.setIsIdle(1);

        riderMapper.updateByPrimaryKeySelective(update);

        // 写穿：MySQL 更新后同步更新 Redis 缓存
        rider.setTodayCompletedOrders(update.getTodayCompletedOrders());
        rider.setTotalDeliveries(update.getTotalDeliveries());
        rider.setAvgDeliveryMinutes(update.getAvgDeliveryMinutes());
        rider.setCurrentOrderCount(newCount);
        if (newCount <= 0) rider.setIsIdle(1);
        cacheRiderInfo(riderId, rider);

        // 如果骑手变空闲，加入空闲骑手池
        if (newCount <= 0) {
            redisTemplate.opsForSet().add(RIDER_IDLE_POOL_KEY, riderId.toString());
        }

        log.info("骑手 {} 完成订单, 新平均配送时长={}", riderId, update.getAvgDeliveryMinutes());
        return "订单完成";
    }

    /**
     * 初始化骑手位置索引
     * 
     * 系统启动时调用，把数据库中所有活跃骑手的位置加载到Redis GEO。
     * 
     * 为什么需要初始化？
     * - Redis GEO的数据在内存中，重启后会丢失
     * - 系统启动时需要从数据库重新加载骑手位置
     * - 这样才能正常进行派单查询
     * 
     * 使用场景：
     * - 系统启动时自动调用
     * - 或者手动调用（比如Redis数据丢失后恢复）
     */
    @Override
    public void initRiderLocationIndex() {
        List<UmsRider> riders = riderMapper.selectAllActive();
        if (riders == null || riders.isEmpty()) return;

        int count = 0;
        for (UmsRider rider : riders) {
            // 只加载有位置信息的骑手
            if (rider.getLatitude() != null && rider.getLongitude() != null) {
                Point point = new Point(rider.getLongitude(), rider.getLatitude());
                // 加入Redis GEO（Key: rider:location）
                stringRedisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, rider.getId().toString());
                count++;
            }
        }
        log.info("骑手位置索引初始化完成，加载 {} 名骑手", count);
    }

    /**
     * 骑手上线（加入空闲骑手池）
     * 
     * 当骑手打开APP开始工作时调用。
     * 
     * 做了两件事：
     * 1. 加入空闲骑手池（可以被派单）
     * 2. 设置心跳标记（用于检测骑手是否在线）
     * 
     * 心跳是什么？
     * - 骑手每隔一段时间（比如30秒）发送一次心跳
     * - 如果超过60秒没有心跳，系统认为骑手离线
     * - 自动从空闲骑手池移除
     * 
     * @param riderId 骑手ID
     */
    @Override
    public void joinPool(Long riderId, Double latitude, Double longitude) {
        // 1. 更新数据库状态为idle=1，同时自动加入空闲池SET
        updateRiderStatus(riderId, 1);

        // 2. 立即写入GEO位置索引（派单queryIdleRiders依赖此索引查找附近骑手）
        if (latitude != null && longitude != null) {
            Point point = new Point(longitude, latitude);
            stringRedisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, riderId.toString());
            log.info("骑手 {} 位置已写入GEO: lat={}, lng={}", riderId, latitude, longitude);
        }

        // 3. 刷新缓存（确保queryIdleRiders能查到isIdle=1）
        getRiderDetail(riderId);

        // 4. 设置心跳标记（60秒过期）
        redisTemplate.opsForValue().set(RIDER_HEARTBEAT_KEY + riderId, "1", 60, TimeUnit.SECONDS);

        log.info("骑手 {} 上线，状态已置为空闲，可供AI派单检索", riderId);
    }

    /**
     * 骑手心跳（保持在线状态）
     * 
     * 骑手在APP上每隔一段时间（比如30秒）调用一次。
     * 
     * 做了一件事：
     * - 更新心跳标记（延长过期时间到60秒）
     * 
     * 为什么需要心跳？
     * - 防止骑手异常离线（比如手机没电、网络断开）
     * - 如果超过60秒没有心跳，系统自动认为骑手离线
     * - 空闲骑手池会自动移除该骑手
     * 
     * @param riderId 骑手ID
     */
    @Override
    public void leavePool(Long riderId) {
        // 更新DB状态为忙碌
        UmsRider rider = new UmsRider();
        rider.setId(riderId);
        rider.setIsIdle(0);
        riderMapper.updateByPrimaryKeySelective(rider);

        // 从空闲池SET移除
        redisTemplate.opsForSet().remove(RIDER_IDLE_POOL_KEY, riderId.toString());

        // 从位置GEO移除（queryIdleRiders不再看到此骑手）
        stringRedisTemplate.opsForGeo().remove(RIDER_LOCATION_KEY, riderId.toString());

        // 删除缓存（下次查询不会命中isIdle=1的旧缓存）
        redisTemplate.delete(RIDER_INFO_KEY + riderId);

        // 删除心跳
        redisTemplate.delete(RIDER_HEARTBEAT_KEY + riderId);

        log.info("骑手 {} 下线，已从空闲池和位置索引中完全移除", riderId);
    }

    @Override
    public void heartbeat(Long riderId) {
        // 更新心跳标记（延长过期时间到60秒）
        redisTemplate.opsForValue().set(RIDER_HEARTBEAT_KEY + riderId, "1", 60, TimeUnit.SECONDS);
    }

    // ==================== 私有辅助方法 ====================

    /**
     * 缓存骑手信息到Redis
     * 
     * @param riderId 骑手ID
     * @param dto 骑手信息
     */
    private void cacheRiderInfo(Long riderId, RiderDTO dto) {
        redisTemplate.opsForValue().set(RIDER_INFO_KEY + riderId, dto, 30, TimeUnit.MINUTES);
    }

    /**
     * 把数据库实体转换为DTO对象
     * 
     * @param rider 数据库实体
     * @return DTO对象（用于返回给前端）
     */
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
