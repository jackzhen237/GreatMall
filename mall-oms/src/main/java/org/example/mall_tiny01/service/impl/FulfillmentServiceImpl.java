package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.RiderInfo;
import org.example.mall_tiny01.dto.StoreInfo;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMapper;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.service.FulfillmentService;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 即时零售履约服务实现
 * 
 * ⚠️ 注意：这个类的核心方法需要你亲自实现！
 * 这是你的项目亮点，面试时要能讲清楚实现细节。
 * 
 * 你需要实现的核心功能：
 * 1. LBS 附近门店查询（Redis GeoHash）
 * 2. 智能派单算法（多维度评分）
 * 3. 实时位置追踪
 * 4. ETA 计算与更新
 */
@Slf4j
@Service
public class FulfillmentServiceImpl implements FulfillmentService {

    @Autowired
    private OmsOrderMapper orderMapper;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private PmsFeignClient pmsFeignClient;

    @Autowired
    private RedissonClient redissonClient;

    // Redis Key 前缀
    private static final String STORE_GEO_KEY = "store:geo";
    private static final String RIDER_LOCATION_KEY = "rider:location:";
    private static final String ORDER_FULFILLMENT_KEY = "order:fulfillment:";
    private static final String RIDER_INFO_KEY = "rider:info:";

    /**
     * 更新订单预计送达时间（ETA）
     * 
     * 功能说明：
     * 当配送过程中出现异常情况（堵车、天气、商家出餐慢等），
     * 需要动态调整订单的预计送达时间，并通知用户
     * 
     * 实现步骤：
     * 1. 查询订单是否存在
     * 2. 计算新的预计送达时间 = 当前时间 + estimatedMinutes
     * 3. 更新订单的 estimated_delivery_time 字段
     * 4. 记录日志（实际项目中应发送短信/推送通知用户）
     * 
     * @param param 包含 orderId 和 estimatedMinutes
     * @return 操作结果消息
     */
    @Override
    public String updateEstimatedDeliveryTime(FulfillmentParam param) {
        log.info("========== 开始更新订单预计送达时间 ==========");
        log.info("订单ID: {}, 预计配送时长: {} 分钟", 
                param.getOrderId(), param.getEstimatedMinutes());
        
        try {
            // 步骤 1: 参数校验
            if (param.getOrderId() == null) {
                log.error("❌ 订单ID不能为空");
                return "订单ID不能为空";
            }
            
            if (param.getEstimatedMinutes() == null || param.getEstimatedMinutes() <= 0) {
                log.error("❌ 预计配送时长必须大于0");
                return "预计配送时长无效";
            }
            
            // 步骤 2: 查询订单
            log.info("步骤 1: 查询订单信息...");
            OmsOrder order = orderMapper.selectByPrimaryKey(param.getOrderId());
            
            if (order == null) {
                log.error("❌ 订单不存在 - orderId: {}", param.getOrderId());
                return "订单不存在";
            }
            
            // 步骤 3: 计算新的预计送达时间
            log.info("步骤 2: 计算新的预计送达时间...");
            Date currentTime = new Date();
            long deliveryTimeMillis = currentTime.getTime() + (param.getEstimatedMinutes() * 60 * 1000L);
            Date newEstimatedDeliveryTime = new Date(deliveryTimeMillis);
            
            log.info("  当前时间: {}", currentTime);
            log.info("  预计配送时长: {} 分钟", param.getEstimatedMinutes());
            log.info("  新的预计送达时间: {}", newEstimatedDeliveryTime);
            
            // 步骤 4: 更新订单的预计送达时间
            log.info("步骤 3: 更新订单预计送达时间...");
            order.setEstimatedDeliveryTime(newEstimatedDeliveryTime);
            
            int updateCount = orderMapper.updateByPrimaryKeySelective(order);
            
            if (updateCount <= 0) {
                log.error("❌ 更新订单失败 - orderId: {}", param.getOrderId());
                return "更新订单预计送达时间失败";
            }
            
            // 步骤 5: 记录操作日志
            log.info("========== 订单预计送达时间更新成功 ==========");
            log.info("✓ 订单ID: {}", param.getOrderId());
            log.info("✓ 订单号: {}", order.getOrderSn());
            log.info("✓ 原预计送达时间: {}", order.getEstimatedDeliveryTime());
            log.info("✓ 新预计送达时间: {}", newEstimatedDeliveryTime);
            log.info("✓ 时间变化: {} 分钟", param.getEstimatedMinutes());
            
            // TODO: 实际项目中应该在这里发送通知
            // - 短信通知用户
            // - APP推送通知
            // - WebSocket实时推送
            
            log.info("💡 提示: 实际项目中应在此处发送短信/推送通知用户");
            
            return String.format("预计送达时间已更新为 %s（%d分钟后）", 
                    newEstimatedDeliveryTime, param.getEstimatedMinutes());
            
        } catch (Exception e) {
            log.error("❌ 更新订单预计送达时间失败 - orderId: {}", param.getOrderId(), e);
            throw new RuntimeException("更新预计送达时间失败", e);
        }
    }

    @Override
    public String assignRider(FulfillmentParam param) {
        Long orderId = param.getOrderId();
        Long riderId = param.getRiderId();
        log.info("开始分配骑手 - orderId: {}, riderId: {}", orderId, riderId);

        // 分布式锁：防止同一订单被多个骑手同时抢到
        // Key 基于订单 ID，同一时刻只有一个骑手能拿到这个订单的锁
        RLock lock = redissonClient.getLock("order:assign:lock:" + orderId);

        try {
            // tryLock(等待3秒, 锁自动释放10秒, 时间单位)
            boolean locked = lock.tryLock(3, 10, TimeUnit.SECONDS);
            if (!locked) {
                log.warn("订单 {} 正在被分配中，骑手 {} 获取锁失败", orderId, riderId);
                return "订单正在被其他骑手抢单，请稍后重试";
            }

            // 双重检查：拿到锁后再次确认订单状态
            OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
            if (order == null) {
                log.error("订单 {} 不存在", orderId);
                return "订单不存在";
            }
            // 只有待发货(1)的订单才能分配骑手
            if (order.getStatus() != 1) {
                log.warn("订单 {} 当前状态为 {}，不允许分配骑手", orderId, order.getStatus());
                return "订单状态不支持分配骑手";
            }

            // 更新订单配送信息
            order.setDeliveryStatus(1); // 配送状态：1-已分配骑手
            int rows = orderMapper.updateByPrimaryKeySelective(order);
            if (rows <= 0) {
                log.error("更新订单 {} 配送状态失败", orderId);
                return "分配骑手失败";
            }

            log.info("骑手 {} 成功抢到订单 {}", riderId, orderId);
            return String.format("骑手 %d 已成功接收订单 %d", riderId, orderId);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("获取分布式锁被中断 - orderId: {}", orderId, e);
            return "系统繁忙，请稍后重试";
        } finally {
            // 只释放自己持有的锁
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    @Override
    public String updateDeliveryStatus(Long orderId, Integer deliveryStatus) {
        log.info("更新配送状态 - orderId: {}, status: {}", orderId, deliveryStatus);
        OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
        if (order == null) return "订单不存在";
        order.setDeliveryStatus(deliveryStatus);
        if (deliveryStatus == 2) {
            order.setDeliveryTime(new Date());
            order.setStatus(3);
        }
        orderMapper.updateByPrimaryKeySelective(order);
        return "配送状态更新成功";
    }

    @Override
    public List<RiderInfo> queryIdleRiders(Double userLatitude, Double userLongitude, Double radius) {
        log.info("查询空闲骑手 - userLat: {}, userLon: {}, radius: {}", 
                userLatitude, userLongitude, radius);
        
        List<RiderInfo> idleRiders = new ArrayList<>();
        
        try {
            // 1. 使用 Redis GEO 查询范围内的骑手
            Distance distance = new Distance(radius, Metrics.KILOMETERS);
            Circle circle = new Circle(new Point(userLongitude, userLatitude), distance);
            
            GeoResults<RedisGeoCommands.GeoLocation<Object>> geoResults = 
                redisTemplate.opsForGeo().radius(RIDER_LOCATION_KEY, circle);
            
            if (geoResults == null || geoResults.getContent().isEmpty()) {
                log.info("范围内未找到骑手");
                return idleRiders;
            }
            
            // 2. 解析结果，过滤出空闲骑手
            for (GeoResult<RedisGeoCommands.GeoLocation<Object>> geoResult : geoResults.getContent()) {
                Object content = geoResult.getContent().getName();
                String riderIdStr = content.toString();
                double dist = geoResult.getDistance().getValue();
                
                try {
                    Long riderId = Long.parseLong(riderIdStr);
                    
                    // 3. 从 Redis 获取骑手详细信息
                    String riderInfoKey = RIDER_INFO_KEY + riderId;
                    RiderInfo riderInfo = (RiderInfo) redisTemplate.opsForValue().get(riderInfoKey);
                    
                    // 4. 过滤出空闲骑手（is_idle = 1）
                    if (riderInfo != null && riderInfo.getIsIdle() != null && riderInfo.getIsIdle() == 1) {
                        riderInfo.setDistanceToUser(dist);
                        idleRiders.add(riderInfo);
                        log.debug("找到空闲骑手 - riderId: {}, distance: {}km", riderId, dist);
                    } else {
                        log.debug("骑手忙碌或信息不存在 - riderId: {}", riderId);
                    }
                    
                } catch (NumberFormatException e) {
                    log.warn("无效的骑手ID: {}", riderIdStr);
                }
            }
            
            // 5. 按距离排序（从近到远）
            idleRiders.sort(Comparator.comparingDouble(RiderInfo::getDistanceToUser));
            
            log.info("查询完成，找到 {} 个空闲骑手", idleRiders.size());
            
        } catch (Exception e) {
            log.error("查询空闲骑手失败", e);
        }
        
        return idleRiders;
    }

    @Override
    public List<RiderInfo> smartDispatch(FulfillmentParam param) {
        log.info("智能派单 - orderId: {}", param.getOrderId());
        
        List<RiderInfo> recommendedRiders = new ArrayList<>();
        
        try {
            // 1. 查询附近的空闲骑手（radius = 5km）
            Double userLatitude = param.getUserLatitude();
            Double userLongitude = param.getUserLongitude();
            Double radius = 5.0; // 默认5公里范围
            
            List<RiderInfo> idleRiders = queryIdleRiders(userLatitude, userLongitude, radius);
            
            if (idleRiders.isEmpty()) {
                log.warn("附近没有空闲骑手");
                return recommendedRiders;
            }
            
            // 2. 对每个骑手计算综合评分
            double maxDistance = radius;
            int maxOrders = 10; // 最大订单数阈值
            
            for (RiderInfo rider : idleRiders) {
                // 距离得分（40%）：距离越近得分越高
                double distanceScore = (1 - rider.getDistanceToUser() / maxDistance) * 100;
                distanceScore = Math.max(0, distanceScore); // 确保不为负数
                
                // 负载得分（30%）：当前订单越少得分越高
                Integer currentOrders = rider.getCurrentOrderCount() != null ? rider.getCurrentOrderCount() : 0;
                double loadScore = (1 - (double) currentOrders / maxOrders) * 100;
                loadScore = Math.max(0, loadScore);
                
                // 评分得分（20%）：评分越高得分越高
                Double rating = rider.getRating() != null ? rider.getRating() : 0.0;
                double ratingScore = rating * 20; // 评分1-5分，转换为0-100分
                
                // 经验得分（10%）：今日完成订单越多得分越高
                Integer todayCompleted = rider.getTodayCompletedOrders() != null ? rider.getTodayCompletedOrders() : 0;
                double expScore = Math.min(todayCompleted, 10) * 10; // 最多100分
                
                // 综合评分
                double totalScore = distanceScore * 0.4 + loadScore * 0.3 + ratingScore * 0.2 + expScore * 0.1;
                
                log.debug("骑手评分 - riderId: {}, 距离:{:.2f}km, 距离分:{:.2f}, 负载分:{:.2f}, 评分分:{:.2f}, 经验分:{:.2f}, 总分:{:.2f}",
                        rider.getRiderId(), rider.getDistanceToUser(), distanceScore, loadScore, ratingScore, expScore, totalScore);
                
                // 将评分存入 RiderInfo（可以添加一个 score 字段，或者用临时 Map）
                rider.setDistanceToUser(rider.getDistanceToUser()); // 保持距离信息
                recommendedRiders.add(rider);
            }
            
            // 3. 按总评分排序（从高到低），返回 Top 3
            recommendedRiders.sort((r1, r2) -> {
                // 重新计算评分用于排序
                double score1 = calculateRiderScore(r1, maxDistance, maxOrders);
                double score2 = calculateRiderScore(r2, maxDistance, maxOrders);
                return Double.compare(score2, score1); // 降序
            });
            
            // 取前3名
            if (recommendedRiders.size() > 3) {
                recommendedRiders = recommendedRiders.subList(0, 3);
            }
            
            log.info("智能派单完成，推荐 {} 个骑手", recommendedRiders.size());
            
        } catch (Exception e) {
            log.error("智能派单失败", e);
        }
        
        return recommendedRiders;
    }
    
    /**
     * 计算骑手综合评分
     */
    private double calculateRiderScore(RiderInfo rider, double maxDistance, int maxOrders) {
        double distanceScore = (1 - rider.getDistanceToUser() / maxDistance) * 100;
        distanceScore = Math.max(0, distanceScore);
        
        Integer currentOrders = rider.getCurrentOrderCount() != null ? rider.getCurrentOrderCount() : 0;
        double loadScore = (1 - (double) currentOrders / maxOrders) * 100;
        loadScore = Math.max(0, loadScore);
        
        Double rating = rider.getRating() != null ? rider.getRating() : 0.0;
        double ratingScore = rating * 20;
        
        Integer todayCompleted = rider.getTodayCompletedOrders() != null ? rider.getTodayCompletedOrders() : 0;
        double expScore = Math.min(todayCompleted, 10) * 10;
        
        return distanceScore * 0.4 + loadScore * 0.3 + ratingScore * 0.2 + expScore * 0.1;
    }

    @Override
    public String reportException(FulfillmentParam param) {
        Long orderId = param.getOrderId();
        String reason = param.getExceptionReason();
        log.info("异常上报 - orderId: {}, reason: {}", orderId, reason);
        OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
        if (order == null) return "订单不存在";
        if (reason != null && reason.contains("延迟")) {
            order.setEstimatedDeliveryTime(new Date(System.currentTimeMillis() + 20 * 60 * 1000L));
        }
        if (reason != null && (reason.contains("取消") || reason.contains("无法配送"))) {
            order.setStatus(4);
        }
        orderMapper.updateByPrimaryKeySelective(order);
        return "异常已上报，系统已自动处置";
    }

    @Override
    public Double calculateDistance(Double lat1, Double lon1, Double lat2, Double lon2) {
        if (lat1 == null || lon1 == null || lat2 == null || lon2 == null) {
            return 0.0;
        }
        
        // 地球半径（公里）
        final double R = 6371.0;
        
        // 将角度转换为弧度
        double lat1Rad = Math.toRadians(lat1);
        double lat2Rad = Math.toRadians(lat2);
        double deltaLatRad = Math.toRadians(lat2 - lat1);
        double deltaLonRad = Math.toRadians(lon2 - lon1);
        
        // Haversine 公式
        double a = Math.sin(deltaLatRad / 2) * Math.sin(deltaLatRad / 2) +
                   Math.cos(lat1Rad) * Math.cos(lat2Rad) *
                   Math.sin(deltaLonRad / 2) * Math.sin(deltaLonRad / 2);
        
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        
        // 计算距离
        double distance = R * c;
        
        log.debug("计算距离: ({}, {}) -> ({}, {}) = {:.2f}km", 
                lat1, lon1, lat2, lon2, distance);
        
        return distance;
    }

    @Override
    public List<Map<String, Object>> queryNearbyStores(Double userLatitude, Double userLongitude, Double radius) {
        log.info("LBS 附近门店查询 - 用户坐标: ({}, {}), 半径: {}km", userLatitude, userLongitude, radius);

        List<Map<String, Object>> resultList = new ArrayList<>();

        try {
            // 1. Redis GEORADIUS 查询范围内的门店，直接返回距离
            Circle circle = new Circle(
                    new Point(userLongitude, userLatitude),
                    new Distance(radius, Metrics.KILOMETERS));
            GeoResults<RedisGeoCommands.GeoLocation<Object>> geoResults =
                    redisTemplate.opsForGeo().radius(STORE_GEO_KEY, circle);

            if (geoResults == null || geoResults.getContent().isEmpty()) {
                log.info("附近 {}km 内没有门店", radius);
                return resultList;
            }

            // 收集门店 ID 列表
            List<Long> storeIds = new ArrayList<>();
            Map<Long, Double> storeDistanceMap = new HashMap<>();

            for (GeoResult<RedisGeoCommands.GeoLocation<Object>> geoResult : geoResults.getContent()) {
                String storeIdStr = geoResult.getContent().getName().toString();
                Long storeId = Long.parseLong(storeIdStr);
                double distance = geoResult.getDistance().getValue();

                storeIds.add(storeId);
                storeDistanceMap.put(storeId, distance);
            }

            // 2. 通过 Feign 批量获取门店详细信息（回调给 PMS 服务）
            log.info("GEO 命中 {} 个门店，正在获取详情...", storeIds.size());
            Result<List<StoreInfo>> storeResult = pmsFeignClient.listAllStores();
            List<StoreInfo> allStores = storeResult != null ? storeResult.getData() : new ArrayList<>();

            if (allStores == null || allStores.isEmpty()) {
                log.warn("未获取到门店详情");
                return resultList;
            }

            // 3. 组装结果：只保留 GEO 命中 + 营业中的门店
            for (StoreInfo store : allStores) {
                Long storeId = store.getStoreId();
                if (!storeDistanceMap.containsKey(storeId)) continue;
                if (store.getStatus() != null && store.getStatus() != 1) continue; // 只返回营业中

                Double distance = storeDistanceMap.get(storeId);
                Map<String, Object> storeMap = new HashMap<>();
                storeMap.put("storeId", storeId);
                storeMap.put("storeName", store.getStoreName());
                storeMap.put("address", store.getAddress());
                storeMap.put("distance", distance);
                storeMap.put("distanceText", String.format("%.1fkm", distance));
                storeMap.put("latitude", store.getLatitude());
                storeMap.put("longitude", store.getLongitude());
                storeMap.put("avgDeliveryMinutes", store.getAvgDeliveryMinutes());
                storeMap.put("rating", store.getRating());
                storeMap.put("monthlySales", store.getMonthlySales());
                resultList.add(storeMap);
            }

            // 4. 按距离排序
            resultList.sort(Comparator.comparingDouble(m -> (Double) m.get("distance")));

            log.info("附近门店查询完成，返回 {} 家", resultList.size());

        } catch (Exception e) {
            log.error("附近门店查询失败", e);
        }

        return resultList;
    }

    /**
     * 初始化门店 GeoHash 索引
     * 
     * 功能说明：
     * 系统启动时，将所有门店的经纬度坐标批量加载到 Redis GEO 中，
     * 用于后续 LBS 附近门店查询（毫秒级响应）
     * 
     * 实现步骤：
     * 1. 通过 Feign 调用 mall-pms 服务获取所有门店数据
     * 2. 遍历门店列表，将有效坐标（经纬度不为空）加入 Redis GEO
     * 3. 使用 GEOADD 命令存储，Key: store:geo, Member: storeId, Score: GeoHash
     * 4. 记录加载成功数量
     * 
     * 技术要点：
     * - Redis GEO 基于 GeoHash 算法，支持高效的空间范围查询
     * - Point 构造函数参数顺序：经度(longitude), 纬度(latitude)
     * - 门店坐标相对固定，一次性加载后无需频繁更新
     * 
     * 面试讲解要点：
     * - 为什么用 Redis GEO：比 MySQL 空间查询快几十倍
     * - 适用场景：美团/饿了吗首页附近商家、打车软件附近司机
     * - GeoHash 原理：将二维坐标编码为一维字符串，相邻区域编码相似
     */
    @Override
    public void initStoreGeoIndex() {
        log.info("========== 开始初始化门店 GeoHash 索引 ==========");
        
        try {
            // 步骤 1: 通过 Feign 远程调用 mall-pms 服务获取所有门店数据
            log.info("步骤 1: 调用 mall-pms 服务获取门店列表...");
            Result<List<StoreInfo>> result = pmsFeignClient.listAllStores();
            
            // 步骤 2: 校验返回结果
            if (result == null || result.getData() == null || result.getData().isEmpty()) {
                log.warn("⚠️ 未查询到门店数据，跳过初始化");
                return;
            }
            
            List<StoreInfo> stores = result.getData();
            log.info("步骤 2: 获取到 {} 个门店数据", stores.size());
            
            // 步骤 3: 遍历门店，将坐标加入 Redis GEO
            log.info("步骤 3: 开始将门店坐标写入 Redis GEO...");
            int successCount = 0;
            int skipCount = 0;
            
            for (StoreInfo store : stores) {
                // 过滤无效坐标
                if (store.getLatitude() == null || store.getLongitude() == null) {
                    skipCount++;
                    log.debug("跳过门店 {} - 坐标为空 (lat: {}, lon: {})", 
                            store.getStoreName(), store.getLatitude(), store.getLongitude());
                    continue;
                }
                
                try {
                    // 构造 Point 对象（注意：参数顺序是经度, 纬度）
                    Point point = new Point(store.getLongitude(), store.getLatitude());
                    
                    // 执行 GEOADD 命令
                    // Key: store:geo
                    // Member: storeId (字符串类型)
                    // Score: Redis 自动计算的 GeoHash 值
                    redisTemplate.opsForGeo().add(STORE_GEO_KEY, point, store.getStoreId().toString());
                    
                    successCount++;
                    
                    log.debug("✓ 门店 {} (ID: {}) 坐标已加入 GEO - 经度: {}, 纬度: {}", 
                            store.getStoreName(), store.getStoreId(), 
                            store.getLongitude(), store.getLatitude());
                    
                } catch (Exception e) {
                    log.error(" 门店 {} (ID: {}) 加入 GEO 失败", 
                            store.getStoreName(), store.getStoreId(), e);
                }
            }
            
            // 步骤 4: 输出初始化结果
            log.info("========== 门店 GeoHash 索引初始化完成 ==========");
            log.info("✓ 成功加载: {} 个门店", successCount);
            log.info("⚠️ 跳过数量: {} 个（坐标为空）", skipCount);
            log.info("📊 Redis Key: {}", STORE_GEO_KEY);
            log.info("💡 后续可通过 GEORADIUS 命令查询附近门店");
            
        } catch (Exception e) {
            log.error("❌ 初始化门店 GeoHash 索引失败", e);
            throw new RuntimeException("门店 GeoHash 索引初始化失败", e);
        }
    }

}
