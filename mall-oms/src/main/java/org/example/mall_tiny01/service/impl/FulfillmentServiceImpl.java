package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.RiderDTO;
import org.example.mall_tiny01.dto.RiderInfo;
import org.example.mall_tiny01.dto.StoreInfo;
import org.example.mall_tiny01.feign.AiFeignClient;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMapper;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.service.FulfillmentService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;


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
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private PmsFeignClient pmsFeignClient;

    @Autowired
    private AiFeignClient aiFeignClient;


    // Redis Key 前缀
    private static final String STORE_GEO_KEY = "store:geo";
    private static final String RIDER_LOCATION_KEY = "rider:location";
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

        // 使用 grabOrder 原子操作：同时设置 riderId、deliveryStatus=1、status=2
        // 条件：status=1 且 rider_id 为空 — 天生防并发抢单
        int rows = orderMapper.grabOrder(orderId, riderId);
        if (rows > 0) {
            log.info("骑手 {} 成功抢到订单 {}", riderId, orderId);
            return String.format("骑手 %d 已成功接收订单 %d", riderId, orderId);
        }

        // grabOrder 返回 0，说明订单已被抢或状态已变更
        OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
        if (order == null) {
            log.error("订单 {} 不存在", orderId);
            return "订单不存在";
        }
        if (order.getStatus() != 1) {
            log.warn("订单 {} 当前状态为 {}，不允许分配骑手", orderId, order.getStatus());
            return "订单状态不支持分配骑手";
        }
        log.warn("订单 {} 已被其他骑手抢走", orderId);
        return "该订单已被其他骑手抢先一步，请刷新重试";
    }

    @Override
    public String updateDeliveryStatus(Long orderId, Integer deliveryStatus) {
        log.info("更新配送状态 - orderId: {}, deliveryStatus: {}", orderId, deliveryStatus);
        OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
        if (order == null) return "订单不存在";
        order.setDeliveryStatus(deliveryStatus);
        if (deliveryStatus == 2) {
            // 配送中
            order.setDeliveryTime(new Date());
            order.setStatus(3);
        } else if (deliveryStatus == 3) {
            // 已送达：同步更新订单主状态
            order.setStatus(3);
            order.setConfirmStatus(1);
            // 清理调度上下文，停止调度器的超时日志
            stringRedisTemplate.delete("dispatch:ctx:" + orderId);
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

            GeoResults<RedisGeoCommands.GeoLocation<String>> geoResults =
                stringRedisTemplate.opsForGeo().radius(RIDER_LOCATION_KEY, circle);

            if (geoResults == null || geoResults.getContent().isEmpty()) {
                log.info("范围内未找到骑手 - 搜索中心: lat={}, lng={}, radius={}km",
                        userLatitude, userLongitude, radius);
                // 打印所有骑手坐标帮助排查
                logAllRiders(userLatitude, userLongitude);
                return idleRiders;
            }

            log.info("GEO搜索命中 {} 个骑手位置", geoResults.getContent().size());

            // 2. 解析结果，过滤出空闲骑手
            for (GeoResult<RedisGeoCommands.GeoLocation<String>> geoResult : geoResults.getContent()) {
                Object content = geoResult.getContent().getName();
                String riderIdStr = content.toString();
                double dist = geoResult.getDistance().getValue();
                log.info("[派单排查] 找到附近骑手: riderId={}, distance={:.2f}km", riderIdStr, dist);

                try {
                    Long riderId = Long.parseLong(riderIdStr);

                    // 3. 从 Redis 获取骑手详细信息（mall-ums存入的是RiderDTO，强转兼容）
                    String riderInfoKey = RIDER_INFO_KEY + riderId;
                    Object cached = redisTemplate.opsForValue().get(riderInfoKey);
                    Integer isIdle = null;
                    Integer orderCount = null;
                    Integer todayCompleted = null;
                    Double rating = null;
                    if (cached instanceof RiderInfo) {
                        RiderInfo ri = (RiderInfo) cached;
                        isIdle = ri.getIsIdle();
                        orderCount = ri.getCurrentOrderCount();
                        todayCompleted = ri.getTodayCompletedOrders();
                        rating = ri.getRating();
                    } else if (cached instanceof RiderDTO) {
                        RiderDTO rd = (RiderDTO) cached;
                        isIdle = rd.getIsIdle();
                        orderCount = rd.getCurrentOrderCount();
                        todayCompleted = rd.getTodayCompletedOrders();
                        rating = rd.getRating();
                    }
                    log.info("[派单排查] 骑手{} 详情: isIdle={}, orderCount={}", riderId, isIdle, orderCount);

                    // 4. 过滤：空闲 + 心跳存活
                    if (isIdle != null && isIdle == 1) {
                        // 检查心跳是否存活（离线骑手心跳 key 已过期）
                        String hbKey = "rider:heartbeat:" + riderIdStr;
                        boolean hasHeartbeat = Boolean.TRUE.equals(redisTemplate.hasKey(hbKey));
                        log.info("[派单排查] 骑手{} 心跳检查: hasKey={}", riderId, hasHeartbeat);
                        if (!hasHeartbeat) {
                            log.info("[派单排查] 骑手 {} 心跳过期，跳过", riderIdStr);
                            continue;
                        }
                        RiderInfo riderInfo = new RiderInfo();
                        riderInfo.setRiderId(riderId);
                        riderInfo.setIsIdle(isIdle);
                        riderInfo.setCurrentOrderCount(orderCount);
                        riderInfo.setTodayCompletedOrders(todayCompleted);
                        riderInfo.setRating(rating);
                        riderInfo.setDistanceToUser(dist);
                        idleRiders.add(riderInfo);
                        log.info("[派单排查] ✓ 骑手{} 符合条件，距离={:.2f}km", riderId, dist);
                    } else {
                        log.info("[派单排查] 骑手{} 不空闲或无信息，跳过", riderId);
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
        log.info("AI智能派单 - orderId: {}", param.getOrderId());

        List<RiderInfo> recommendedRiders = new ArrayList<>();

        try {
            // 1. 查询附近的空闲骑手
            Double userLatitude = param.getUserLatitude();
            Double userLongitude = param.getUserLongitude();
            Double radius = param.getRadius() != null ? param.getRadius() : 5.0;

            List<RiderInfo> idleRiders = queryIdleRiders(userLatitude, userLongitude, radius);

            if (idleRiders.isEmpty()) {
                log.warn("附近没有空闲骑手 - radius: {}km", radius);
                return recommendedRiders;
            }

            // 2. AI 动态调整权重（根据天气和系统负载）
            double dw = 0.4, lw = 0.3, rw = 0.2, ew = 0.1; // 默认权重
            try {
                double loadRate = idleRiders.stream()
                        .mapToInt(r -> r.getCurrentOrderCount() != null ? r.getCurrentOrderCount() : 0)
                        .average().orElse(0) / 10.0;
                org.example.mall_tiny01.dto.Result<Map<String, Object>> aiWeights =
                        aiFeignClient.getDispatchWeights(loadRate);
                if (aiWeights != null && aiWeights.getCode() == 200 && aiWeights.getData() != null) {
                    Map<String, Object> w = aiWeights.getData();
                    dw = toDouble(w.get("distanceWeight"), 0.4);
                    lw = toDouble(w.get("loadWeight"), 0.3);
                    rw = toDouble(w.get("ratingWeight"), 0.2);
                    ew = toDouble(w.get("expWeight"), 0.1);
                    log.info("AI动态权重: d={}, l={}, r={}, e={}, 天气={}", dw, lw, rw, ew, w.get("weather"));
                }
            } catch (Exception e) {
                log.warn("AI权重获取失败，使用默认权重: {}", e.getMessage());
            }

            // 3. 对每个骑手计算综合评分（用AI权重）
            double maxDistance = radius;
            int maxOrders = 10;

            for (RiderInfo rider : idleRiders) {
                double distanceScore = Math.max(0, (1 - rider.getDistanceToUser() / maxDistance) * 100);
                Integer currentOrders = rider.getCurrentOrderCount() != null ? rider.getCurrentOrderCount() : 0;
                double loadScore = Math.max(0, (1 - (double) currentOrders / maxOrders) * 100);
                Double rating = rider.getRating() != null ? rider.getRating() : 0.0;
                double ratingScore = rating * 20;
                Integer todayCompleted = rider.getTodayCompletedOrders() != null ? rider.getTodayCompletedOrders() : 0;
                double expScore = Math.min(todayCompleted, 10) * 10;

                double totalScore = distanceScore * dw + loadScore * lw + ratingScore * rw + expScore * ew;
                rider.setDistanceToUser(totalScore); // 临时存总分，排序用
                recommendedRiders.add(rider);
            }

            // 4. 按总分排序，Top 3
            recommendedRiders.sort((r1, r2) -> Double.compare(r2.getDistanceToUser(), r1.getDistanceToUser()));
            if (recommendedRiders.size() > 3) {
                recommendedRiders = recommendedRiders.subList(0, 3);
            }

            log.info("AI智能派单完成，推荐 {} 个骑手", recommendedRiders.size());

        } catch (Exception e) {
            log.error("AI智能派单失败", e);
        }

        return recommendedRiders;
    }

    private double toDouble(Object val, double defaultVal) {
        if (val == null) return defaultVal;
        try { return Double.parseDouble(val.toString()); } catch (NumberFormatException e) { return defaultVal; }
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
            GeoResults<RedisGeoCommands.GeoLocation<String>> geoResults =
                    stringRedisTemplate.opsForGeo().radius(STORE_GEO_KEY, circle);

            if (geoResults == null || geoResults.getContent().isEmpty()) {
                log.info("附近 {}km 内没有门店", radius);
                return resultList;
            }

            // 收集门店 ID 列表
            List<Long> storeIds = new ArrayList<>();
            Map<Long, Double> storeDistanceMap = new HashMap<>();

            for (GeoResult<RedisGeoCommands.GeoLocation<String>> geoResult : geoResults.getContent()) {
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
     * 打印所有骑手坐标（用于排查派单失败问题）
     */
    private void logAllRiders(double userLat, double userLng) {
        try {
            // 用 GEORADIUS 从用户坐标超大半径搜出所有骑手
            Circle huge = new Circle(new Point(userLng, userLat), new Distance(10000, Metrics.KILOMETERS));
            GeoResults<RedisGeoCommands.GeoLocation<String>> all =
                    stringRedisTemplate.opsForGeo().radius(RIDER_LOCATION_KEY, huge);
            if (all == null || all.getContent().isEmpty()) {
                log.warn("===== 骑手排查: GEO '{}' 中没有任何骑手！=====", RIDER_LOCATION_KEY);
                return;
            }
            log.info("===== 骑手排查: 共 {} 个骑手在 GEO 中 =====", all.getContent().size());
            for (GeoResult<RedisGeoCommands.GeoLocation<String>> g : all.getContent()) {
                String id = g.getContent().getName().toString();
                double distKm = g.getDistance().getValue();
                // 查骑手详细坐标
                List<Point> pts = stringRedisTemplate.opsForGeo().position(RIDER_LOCATION_KEY, id);
                if (pts != null && !pts.isEmpty() && pts.get(0) != null) {
                    log.info("  骑手#{}: lat={}, lng={}, 距用户={}km", id, pts.get(0).getY(), pts.get(0).getX(), String.format("%.2f", distKm));
                }
            }
            log.info("===== 骑手排查结束 =====");
        } catch (Exception e) {
            log.error("打印骑手坐标失败", e);
        }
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
                    stringRedisTemplate.opsForGeo().add(STORE_GEO_KEY, point, store.getStoreId().toString());
                    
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
