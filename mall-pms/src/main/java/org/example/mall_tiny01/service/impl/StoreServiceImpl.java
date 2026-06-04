package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.CacheQueryService;
import org.example.mall_tiny01.dto.StoreInfo;
import org.example.mall_tiny01.mbg.mapper.PmsSkuStockMapper;
import org.example.mall_tiny01.mbg.mapper.PmsStoreMapper;
import org.example.mall_tiny01.mbg.model.PmsSkuStock;
import org.example.mall_tiny01.mbg.model.PmsStore;
import org.example.mall_tiny01.service.StoreService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 门店管理服务实现（即时零售）
 * <p>
 * 使用多级缓存链：Caffeine（本地）→ Redis → MySQL
 * GEO 索引单独放 Redis（地理位置查询专用）
 */
@Slf4j
@Service
public class StoreServiceImpl implements StoreService {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private PmsStoreMapper storeMapper;

    @Autowired
    private PmsSkuStockMapper pmsSkuStockMapper;

    @Autowired
    private CacheQueryService cacheService;

    // Redis Key 前缀
    private static final String STORE_GEO_KEY = "store:geo";
    private static final String STORE_INFO_KEY_PREFIX = "store:info:";

    // ==================== 基础 CRUD ====================

    @Override
    public Long createStore(StoreInfo storeInfo) {
        log.info("创建门店 - storeName: {}, lat: {}, lon: {}",
                storeInfo.getStoreName(), storeInfo.getLatitude(), storeInfo.getLongitude());

        // 1. 保存门店信息到数据库
        PmsStore store = convertToPmsStore(storeInfo);
        storeMapper.insertSelective(store);
        Long storeId = store.getId();

        // 2. 将门店坐标加入 Redis GEO
        if (store.getLatitude() != null && store.getLongitude() != null) {
            Point point = new Point(store.getLongitude(), store.getLatitude());
            redisTemplate.opsForGeo().add(STORE_GEO_KEY, point, storeId.toString());
        }

        // 3. 写入多级缓存（Caffeine + Redis）
        storeInfo.setStoreId(storeId);
        cacheService.putHot(STORE_INFO_KEY_PREFIX + storeId, storeInfo);

        log.info("门店创建成功 - storeId: {}", storeId);
        return storeId;
    }

    @Override
    public String updateStore(StoreInfo storeInfo) {
        Long storeId = storeInfo.getStoreId();
        log.info("更新门店 - storeId: {}", storeId);

        // 1. 更新数据库
        PmsStore store = convertToPmsStore(storeInfo);
        storeMapper.updateByPrimaryKeySelective(store);

        // 2. 如果坐标变化，更新 GEO 索引
        if (store.getLatitude() != null && store.getLongitude() != null) {
            // 先删除旧坐标
            redisTemplate.opsForGeo().remove(STORE_GEO_KEY, storeId.toString());
            // 再添加新坐标
            Point point = new Point(store.getLongitude(), store.getLatitude());
            redisTemplate.opsForGeo().add(STORE_GEO_KEY, point, storeId.toString());
        }

        // 3. 更新多级缓存
        cacheService.invalidate(STORE_INFO_KEY_PREFIX + storeId);
        cacheService.putHot(STORE_INFO_KEY_PREFIX + storeId, storeInfo);

        log.info("门店更新成功 - storeId: {}", storeId);
        return "门店更新成功";
    }

    @Override
    public String deleteStore(Long storeId) {
        log.info("删除门店 - storeId: {}", storeId);

        // 1. 从数据库删除
        storeMapper.deleteByPrimaryKey(storeId);

        // 2. 从 Redis GEO 删除
        redisTemplate.opsForGeo().remove(STORE_GEO_KEY, storeId.toString());

        // 3. 清除多级缓存
        cacheService.invalidate(STORE_INFO_KEY_PREFIX + storeId);

        log.info("门店删除成功 - storeId: {}", storeId);
        return "门店删除成功";
    }

    @Override
    public StoreInfo getStoreDetail(Long storeId) {
        log.info("查询门店详情 - storeId: {}", storeId);

        // 使用多级缓存链查询：Caffeine → Redis → MySQL
        return cacheService.queryHot(
                STORE_INFO_KEY_PREFIX + storeId,
                StoreInfo.class,
                () -> {
                    PmsStore store = storeMapper.selectByPrimaryKey(storeId);
                    if (store == null) {
                        return null;
                    }
                    return convertToStoreInfo(store);
                }
        );
    }

    // ==================== LBS 附近门店查询 ====================

    @Override
    public List<Map<String, Object>> queryNearbyStores(Double userLatitude, Double userLongitude, Double radius) {
        log.info("查询附近门店 - userLat: {}, userLon: {}, radius: {}km",
                userLatitude, userLongitude, radius);

        // 1. 使用 GEORADIUS 命令查询范围内的门店
        Circle circle = new Circle(
                new Point(userLongitude, userLatitude),
                new Distance(radius, Metrics.KILOMETERS)
        );
        GeoResults geoResults = redisTemplate.opsForGeo().radius(STORE_GEO_KEY, circle);

        if (geoResults == null || geoResults.getContent().isEmpty()) {
            return new ArrayList<>();
        }

        // 2. 解析结果，提取门店ID、名称、距离
        List<Map<String, Object>> resultList = new ArrayList<>();
        for (Object content : geoResults.getContent()) {
            @SuppressWarnings("unchecked")
            GeoResult<RedisGeoCommands.GeoLocation<String>> geoResult = (GeoResult<RedisGeoCommands.GeoLocation<String>>) content;
            String storeIdStr = geoResult.getContent().getName().toString();
            Long storeId = Long.parseLong(storeIdStr);
            double distance = geoResult.getDistance().getValue();

            // 查询门店详细信息（走多级缓存）
            StoreInfo storeInfo = getStoreDetail(storeId);
            if (storeInfo != null && storeInfo.getStatus() == 1) {
                // 只返回营业中的门店
                Map<String, Object> storeMap = new HashMap<>();
                storeMap.put("storeId", storeId);
                storeMap.put("storeName", storeInfo.getStoreName());
                storeMap.put("address", storeInfo.getAddress());
                storeMap.put("distance", distance);
                storeMap.put("distanceText", String.format("%.1fkm", distance));
                storeMap.put("latitude", storeInfo.getLatitude());
                storeMap.put("longitude", storeInfo.getLongitude());
                storeMap.put("avgDeliveryMinutes", storeInfo.getAvgDeliveryMinutes());
                storeMap.put("rating", storeInfo.getRating());
                storeMap.put("monthlySales", storeInfo.getMonthlySales());
                resultList.add(storeMap);
            }
        }

        // 3. 按距离排序
        resultList.sort(Comparator.comparingDouble(m -> (Double) m.get("distance")));

        log.info("查询到 {} 家附近门店", resultList.size());
        return resultList;
    }

    @Override
    public void initStoreGeoIndex() {
        log.info("开始初始化门店 GeoHash 索引");

        try {
            // 从数据库查询所有门店
            List<PmsStore> stores = storeMapper.selectAll();

            if (stores != null && !stores.isEmpty()) {
                int count = 0;
                for (PmsStore store : stores) {
                    if (store.getLatitude() != null && store.getLongitude() != null) {
                        Point point = new Point(store.getLongitude(), store.getLatitude());
                        redisTemplate.opsForGeo().add(STORE_GEO_KEY, point, store.getId().toString());
                        count++;
                    }
                }
                log.info("门店 GeoHash 索引初始化完成，共加载 {} 个门店", count);
            } else {
                log.warn("未查询到门店数据");
            }

        } catch (Exception e) {
            log.error("初始化门店 GeoHash 索引失败", e);
        }
    }

    @Override
    public List<StoreInfo> listAllStores() {
        log.info("获取所有门店列表");

        // 从数据库查询所有门店
        List<PmsStore> stores = storeMapper.selectAll();

        // 转换为 StoreInfo
        List<StoreInfo> storeInfos = new ArrayList<>();
        if (stores != null) {
            for (PmsStore store : stores) {
                storeInfos.add(convertToStoreInfo(store));
            }
        }

        return storeInfos;
    }

    // ==================== 门店库存 ====================

    @Override
    public Integer getStoreProductStock(Long storeId, Long productId) {
        // Cache Aside 读链路：Caffeine → Redis → MySQL
        // 缓存 Key 包含门店+商品维度，因为同一商品在不同门店库存不同
        String cacheKey = "store:stock:" + storeId + ":" + productId;

        return cacheService.queryHot(cacheKey, Integer.class, () -> {
            // 按 productId 查 SKU 库存，取所有 SKU 的 stock 总和
            List<PmsSkuStock> skuList = pmsSkuStockMapper.list(productId, null);
            if (skuList == null || skuList.isEmpty()) {
                return 0;
            }
            // 汇总该商品下所有 SKU 的库存
            int totalStock = 0;
            for (PmsSkuStock sku : skuList) {
                if (sku.getStock() != null) {
                    totalStock += sku.getStock();
                }
            }
            return totalStock;
        });
    }

    @Override
    public String reduceStoreProductStock(Long storeId, Long productId, Integer quantity) {
        // Cache Aside 写链路：MySQL 扣库存 → 删 Redis → Caffeine 靠 TTL 自动过期
        String cacheKey = "store:stock:" + storeId + ":" + productId;

        // 1. 查该商品下所有 SKU
        List<PmsSkuStock> skuList = pmsSkuStockMapper.list(productId, null);
        if (skuList == null || skuList.isEmpty()) {
            return "商品不存在或无库存";
        }

        // 2. 按库存量降序排列，优先扣存量最多的 SKU（减少碎片）
        skuList.sort((a, b) -> {
            int sa = a.getStock() != null ? a.getStock() : 0;
            int sb = b.getStock() != null ? b.getStock() : 0;
            return Integer.compare(sb, sa);
        });

        int remaining = quantity;
        for (PmsSkuStock sku : skuList) {
            if (remaining <= 0) break;
            int stock = sku.getStock() != null ? sku.getStock() : 0;
            if (stock <= 0) continue;
            int deduct = Math.min(stock, remaining);
            // 原子扣减，带乐观锁（WHERE stock >= #{quantity}）
            int result = pmsSkuStockMapper.updateStock(sku.getId(), deduct);
            if (result > 0) {
                remaining -= deduct;
            }
        }

        if (remaining > 0) {
            return "库存不足，缺少 " + remaining + " 件";
        }

        // 3. 删除 Redis 缓存，等下次查询时回填
        cacheService.invalidate(cacheKey);
        return "库存扣减成功";
    }

    // ==================== 工具方法 ====================

    /**
     * StoreInfo 转 PmsStore
     */
    private PmsStore convertToPmsStore(StoreInfo storeInfo) {
        PmsStore store = new PmsStore();
        store.setId(storeInfo.getStoreId());
        store.setStoreName(storeInfo.getStoreName());
        store.setStoreCode(storeInfo.getStoreCode());
        store.setStoreType(storeInfo.getStoreType());
        store.setProvince(storeInfo.getProvince());
        store.setCity(storeInfo.getCity());
        store.setDistrict(storeInfo.getDistrict());
        store.setAddress(storeInfo.getAddress());
        store.setLatitude(storeInfo.getLatitude());
        store.setLongitude(storeInfo.getLongitude());
        store.setPhone(storeInfo.getPhone());
        store.setBusinessHours(storeInfo.getBusinessHours());
        store.setDeliveryRadius(storeInfo.getDeliveryRadius());
        store.setAvgDeliveryMinutes(storeInfo.getAvgDeliveryMinutes());
        store.setStatus(storeInfo.getStatus());
        store.setRating(storeInfo.getRating());
        store.setMonthlySales(storeInfo.getMonthlySales());
        return store;
    }

    /**
     * PmsStore 转 StoreInfo
     */
    private StoreInfo convertToStoreInfo(PmsStore store) {
        if (store == null) {
            return null;
        }
        StoreInfo info = new StoreInfo();
        info.setStoreId(store.getId());
        info.setStoreName(store.getStoreName());
        info.setStoreCode(store.getStoreCode());
        info.setStoreType(store.getStoreType());
        info.setProvince(store.getProvince());
        info.setCity(store.getCity());
        info.setDistrict(store.getDistrict());
        info.setAddress(store.getAddress());
        info.setLatitude(store.getLatitude());
        info.setLongitude(store.getLongitude());
        info.setPhone(store.getPhone());
        info.setBusinessHours(store.getBusinessHours());
        info.setDeliveryRadius(store.getDeliveryRadius());
        info.setAvgDeliveryMinutes(store.getAvgDeliveryMinutes());
        info.setStatus(store.getStatus());
        info.setRating(store.getRating());
        info.setMonthlySales(store.getMonthlySales());
        return info;
    }
}