package org.example.mall_tiny01.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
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
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 门店管理服务实现（即时零售）
 * <p>
 * 坐标存储策略：Cache Aside
 *   MySQL pms_store 只存地址文本，坐标由 Redis Hash + GEO 管理。
 *   创建/更新门店时，通过 Nominatim 地理编码获取坐标，写入 Redis；
 *   查询时从 Redis Hash 回填坐标到 StoreInfo DTO。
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

    private static final String STORE_GEO_KEY = "store:geo";
    private static final String STORE_INFO_KEY_PREFIX = "store:info:";
    private static final String STORE_TEXT_PREFIX = "store:text:";

    private final RestTemplate rest = new RestTemplate();

    // ==================== 基础 CRUD ====================

    @Override
    public Long createStore(StoreInfo storeInfo) {
        log.info("创建门店 - storeName: {}, address: {}", storeInfo.getStoreName(), storeInfo.getAddress());

        // 1. 保存门店到数据库（不含坐标）
        PmsStore store = convertToPmsStore(storeInfo);
        storeMapper.insertSelective(store);
        Long storeId = store.getId();

        // 2. 地理编码 → 写入 Redis Hash + GEO
        geocodeAndStore(storeId, storeInfo.getAddress());

        // 3. 写入多级缓存（StoreInfo 从 Redis 回填坐标后）
        storeInfo.setStoreId(storeId);
        enrichCoordinates(storeId, storeInfo);
        cacheService.putHot(STORE_INFO_KEY_PREFIX + storeId, storeInfo);

        log.info("门店创建成功 - storeId: {}", storeId);
        return storeId;
    }

    @Override
    public String updateStore(StoreInfo storeInfo) {
        Long storeId = storeInfo.getStoreId();
        log.info("更新门店 - storeId: {}", storeId);

        // 1. 查旧地址（判断是否需要重新地理编码）
        StoreInfo old = getStoreDetail(storeId);
        String oldAddress = old != null ? old.getAddress() : null;

        // 2. 更新数据库
        PmsStore store = convertToPmsStore(storeInfo);
        storeMapper.updateByPrimaryKeySelective(store);

        // 3. 地址变了 → 重新地理编码，更新 Redis
        String newAddress = storeInfo.getAddress();
        if (newAddress != null && !newAddress.equals(oldAddress)) {
            // 删除旧 GEO 成员
            redisTemplate.opsForGeo().remove(STORE_GEO_KEY, storeId.toString());
            redisTemplate.delete(STORE_TEXT_PREFIX + normalize(oldAddress != null ? oldAddress : ""));
            // 重新地理编码
            geocodeAndStore(storeId, newAddress);
        }

        // 4. 刷新多级缓存
        cacheService.invalidate(STORE_INFO_KEY_PREFIX + storeId);
        enrichCoordinates(storeId, storeInfo);
        cacheService.putHot(STORE_INFO_KEY_PREFIX + storeId, storeInfo);

        log.info("门店更新成功 - storeId: {}", storeId);
        return "门店更新成功";
    }

    @Override
    public String deleteStore(Long storeId) {
        log.info("删除门店 - storeId: {}", storeId);

        // 1. 软删数据库
        storeMapper.deleteByPrimaryKey(storeId);

        // 2. 清理 Redis GEO
        redisTemplate.opsForGeo().remove(STORE_GEO_KEY, storeId.toString());

        // 3. 清理 Redis Hash（尝试读旧地址归一化后删）
        PmsStore store = storeMapper.selectByPrimaryKey(storeId);
        if (store != null && store.getAddress() != null) {
            redisTemplate.delete(STORE_TEXT_PREFIX + normalize(store.getAddress()));
        }

        // 4. 清除多级缓存
        cacheService.invalidate(STORE_INFO_KEY_PREFIX + storeId);

        log.info("门店删除成功 - storeId: {}", storeId);
        return "门店删除成功";
    }

    @Override
    public StoreInfo getStoreDetail(Long storeId) {
        log.info("查询门店详情 - storeId: {}", storeId);

        return cacheService.queryHot(
                STORE_INFO_KEY_PREFIX + storeId,
                StoreInfo.class,
                () -> {
                    PmsStore store = storeMapper.selectByPrimaryKey(storeId);
                    if (store == null) {
                        return null;
                    }
                    StoreInfo info = convertToStoreInfo(store);
                    // 从 Redis 回填坐标
                    enrichCoordinates(storeId, info);
                    return info;
                }
        );
    }

    // ==================== LBS 附近门店查询 ====================

    @Override
    public List<Map<String, Object>> queryNearbyStores(Double userLatitude, Double userLongitude, Double radius) {
        log.info("查询附近门店 - userLat: {}, userLon: {}, radius: {}km",
                userLatitude, userLongitude, radius);

        Circle circle = new Circle(
                new Point(userLongitude, userLatitude),
                new Distance(radius, Metrics.KILOMETERS)
        );
        GeoResults geoResults = redisTemplate.opsForGeo().radius(STORE_GEO_KEY, circle);

        if (geoResults == null || geoResults.getContent().isEmpty()) {
            return new ArrayList<>();
        }

        List<Map<String, Object>> resultList = new ArrayList<>();
        for (Object content : geoResults.getContent()) {
            @SuppressWarnings("unchecked")
            GeoResult<RedisGeoCommands.GeoLocation<String>> geoResult =
                    (GeoResult<RedisGeoCommands.GeoLocation<String>>) content;
            String storeIdStr = geoResult.getContent().getName().toString();
            Long storeId = Long.parseLong(storeIdStr);
            double distance = geoResult.getDistance().getValue();

            StoreInfo storeInfo = getStoreDetail(storeId);
            if (storeInfo != null && storeInfo.getStatus() == 1) {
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

        resultList.sort(Comparator.comparingDouble(m -> (Double) m.get("distance")));
        log.info("查询到 {} 家附近门店", resultList.size());
        return resultList;
    }

    @Override
    public void initStoreGeoIndex() {
        // 坐标由 enrichCoordinates 逐店懒加载
    }

    @Override
    public void geocodeStoresByProductIds(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) return;
        List<Map<String, Object>> stores = storeMapper.selectStoresByProductIds(productIds);
        for (Map<String, Object> store : stores) {
            Long storeId = Long.valueOf(store.get("storeId").toString());
            String address = (String) store.get("address");
            if (address != null && !address.isEmpty()) {
                geocodeAndStore(storeId, address);
            }
        }
    }

    @Override
    public List<Map<String, Object>> getStoreAddressesByProductIds(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        return storeMapper.selectStoresByProductIds(productIds);
    }

    @Override
    public List<StoreInfo> listAllStores() {
        log.info("获取所有门店列表");

        List<PmsStore> stores = storeMapper.selectAll();
        List<StoreInfo> storeInfos = new ArrayList<>();
        if (stores != null) {
            for (PmsStore store : stores) {
                StoreInfo info = convertToStoreInfo(store);
                enrichCoordinates(store.getId(), info);
                storeInfos.add(info);
            }
        }
        return storeInfos;
    }

    // ==================== 地理编码（Cache Aside 写路径） ====================

    /**
     * 对地址文本进行地理编码，写入 Redis Hash + GEO。
     * 复用已有缓存：如果 store:text:{norm} 已存在则直接复用。
     */
    private void geocodeAndStore(Long storeId, String address) {
        if (address == null || address.isEmpty()) {
            return;
        }

        String norm = normalize(address);

        // 1. 尝试从 store:text:{norm} 复用（同地址共享坐标）
        Object lngObj = redisTemplate.opsForHash().get(STORE_TEXT_PREFIX + norm, "lng");
        Object latObj = redisTemplate.opsForHash().get(STORE_TEXT_PREFIX + norm, "lat");
        if (lngObj != null && latObj != null) {
            double lng = Double.parseDouble(lngObj.toString());
            double lat = Double.parseDouble(latObj.toString());
            redisTemplate.opsForGeo().add(STORE_GEO_KEY, new Point(lng, lat), storeId.toString());
            log.info("门店 {} 复用缓存坐标: lng={}, lat={}", storeId, lng, lat);
            return;
        }

        // 2. 调 Nominatim API
        double[] coords = fetchCoordinates(norm);
        if (coords == null) {
            // Nominatim 不可用，用 fallback
            coords = fallbackCoordinate(norm);
        }

        double lng = coords[0];
        double lat = coords[1];

        // 3. 写入 Redis Hash
        Map<String, String> hash = new HashMap<>();
        hash.put("storeId", String.valueOf(storeId));
        hash.put("lng", String.valueOf(lng));
        hash.put("lat", String.valueOf(lat));
        redisTemplate.opsForHash().putAll(STORE_TEXT_PREFIX + norm, hash);
        redisTemplate.expire(STORE_TEXT_PREFIX + norm, 30, TimeUnit.DAYS);

        // 4. 写入 Redis GEO
        redisTemplate.opsForGeo().add(STORE_GEO_KEY, new Point(lng, lat), storeId.toString());

        log.info("门店 {} 地理编码完成 - norm: {}, lng: {}, lat: {}", storeId, norm, lng, lat);
    }

    /**
     * 从 Redis Hash 回填坐标到 StoreInfo DTO。若未命中则地理编码单店并写入 Redis。
     */
    private void enrichCoordinates(Long storeId, StoreInfo info) {
        if (info.getAddress() == null) {
            PmsStore store = storeMapper.selectByPrimaryKey(storeId);
            if (store == null || store.getAddress() == null) return;
            info.setAddress(store.getAddress());
        }
        String norm = normalize(info.getAddress());
        Object lngObj = redisTemplate.opsForHash().get(STORE_TEXT_PREFIX + norm, "lng");
        Object latObj = redisTemplate.opsForHash().get(STORE_TEXT_PREFIX + norm, "lat");
        if (lngObj == null || latObj == null) {
            // 该门店坐标未缓存，单店地理编码
            geocodeAndStore(storeId, info.getAddress());
            lngObj = redisTemplate.opsForHash().get(STORE_TEXT_PREFIX + norm, "lng");
            latObj = redisTemplate.opsForHash().get(STORE_TEXT_PREFIX + norm, "lat");
        }
        if (lngObj != null && latObj != null) {
            info.setLongitude(Double.parseDouble(lngObj.toString()));
            info.setLatitude(Double.parseDouble(latObj.toString()));
        }
    }

    // ==================== Nominatim + Fallback ====================

    /**
     * 调用 Nominatim API 获取坐标，失败返回 null。
     */
    private double[] fetchCoordinates(String norm) {
        try {
            String url = "https://nominatim.openstreetmap.org/search?q="
                    + URLEncoder.encode(norm, StandardCharsets.UTF_8) + "&format=json&limit=1";
            String resp = rest.getForObject(url, String.class);
            JSONArray arr = JSON.parseArray(resp);
            if (arr != null && !arr.isEmpty()) {
                JSONObject first = arr.getJSONObject(0);
                return new double[]{first.getDoubleValue("lon"), first.getDoubleValue("lat")};
            }
        } catch (Exception e) {
            log.warn("Nominatim 不可用，使用 fallback 坐标 - norm: {}", norm);
        }
        return null;
    }

    /**
     * Nominatim 不可用时的 fallback：用地址哈希生成模拟坐标。
     * 同一地址文本始终得到相同坐标。
     */
    private double[] fallbackCoordinate(String norm) {
        int hash = norm.hashCode();
        double lng = 100.0 + Math.abs((hash * 31L) % 2200) / 100.0;
        double lat = 22.0 + Math.abs((hash * 17L) % 2000) / 100.0;
        return new double[]{lng, lat};
    }

    private String normalize(String text) {
        return text.replaceAll("\\s+", "")
                .replaceAll("[#＃]|楼层.*|门牌号.*", "")
                .trim();
    }

    // ==================== 门店库存 ====================

    @Override
    public Integer getStoreProductStock(Long storeId, Long productId) {
        String cacheKey = "store:stock:" + storeId + ":" + productId;

        return cacheService.queryHot(cacheKey, Integer.class, () -> {
            List<PmsSkuStock> skuList = pmsSkuStockMapper.list(productId, null);
            if (skuList == null || skuList.isEmpty()) {
                return 0;
            }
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
        String cacheKey = "store:stock:" + storeId + ":" + productId;

        List<PmsSkuStock> skuList = pmsSkuStockMapper.list(productId, null);
        if (skuList == null || skuList.isEmpty()) {
            return "商品不存在或无库存";
        }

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
            int result = pmsSkuStockMapper.updateStock(sku.getId(), deduct);
            if (result > 0) {
                remaining -= deduct;
            }
        }

        if (remaining > 0) {
            return "库存不足，缺少 " + remaining + " 件";
        }

        cacheService.invalidate(cacheKey);
        return "库存扣减成功";
    }

    // ==================== 工具方法 ====================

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
        store.setPhone(storeInfo.getPhone());
        store.setBusinessHours(storeInfo.getBusinessHours());
        store.setDeliveryRadius(storeInfo.getDeliveryRadius());
        store.setAvgDeliveryMinutes(storeInfo.getAvgDeliveryMinutes());
        store.setStatus(storeInfo.getStatus());
        store.setRating(storeInfo.getRating());
        store.setMonthlySales(storeInfo.getMonthlySales());
        return store;
    }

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
        info.setPhone(store.getPhone());
        info.setBusinessHours(store.getBusinessHours());
        info.setDeliveryRadius(store.getDeliveryRadius());
        info.setAvgDeliveryMinutes(store.getAvgDeliveryMinutes());
        info.setStatus(store.getStatus());
        info.setRating(store.getRating());
        info.setMonthlySales(store.getMonthlySales());
        // 坐标不从 MySQL 读取，由调用方通过 enrichCoordinates() 回填
        return info;
    }
}
