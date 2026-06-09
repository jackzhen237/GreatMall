package org.example.mall_tiny01.service;

import org.example.mall_tiny01.dto.StoreInfo;

import java.util.List;
import java.util.Map;

/**
 * 门店管理服务接口（即时零售）
 * 
 * TODO: 需要你实现的核心业务逻辑
 * 1. 门店 CRUD
 * 2. 附近门店查询（Redis GeoHash）
 * 3. 门店库存实时查询
 */
public interface StoreService {

    /**
     * 创建门店
     * 
     * @param storeInfo 门店信息
     * @return 门店ID
     */
    Long createStore(StoreInfo storeInfo);

    /**
     * 更新门店信息
     * 
     * @param storeInfo 门店信息
     * @return 操作结果
     */
    String updateStore(StoreInfo storeInfo);

    /**
     * 删除门店
     * 
     * @param storeId 门店ID
     * @return 操作结果
     */
    String deleteStore(Long storeId);

    /**
     * 查询门店详情
     * 
     * @param storeId 门店ID
     * @return 门店信息
     */
    StoreInfo getStoreDetail(Long storeId);

    /**
     * 查询附近门店（基于 Redis GeoHash）
     * TODO: 使用 Redis GEO 命令实现
     * 
     * @param userLatitude 用户纬度
     * @param userLongitude 用户经度
     * @param radius 搜索半径（公里）
     * @return 门店列表（按距离排序，包含距离信息）
     */
    List<Map<String, Object>> queryNearbyStores(Double userLatitude, Double userLongitude, Double radius);

    /**
     * 初始化门店 GeoHash 索引
     */
    void initStoreGeoIndex();

    /**
     * 根据商品ID列表查对应门店ID+地址文本。
     */
    List<Map<String, Object>> getStoreAddressesByProductIds(List<Long> productIds);

    /**
     * 根据商品ID列表查门店并逐店地理编码存入 Redis GEO（供 OMS calcDistance 调用）。
     */
    void geocodeStoresByProductIds(List<Long> productIds);

    /**
     * 获取所有门店列表
     * 
     * @return 门店列表
     */
    List<StoreInfo> listAllStores();

    /**
     * 查询门店商品库存
     * TODO: 实现门店维度的库存查询
     * 
     * @param storeId 门店ID
     * @param productId 商品ID
     * @return 库存数量
     */
    Integer getStoreProductStock(Long storeId, Long productId);

    /**
     * 更新门店商品库存
     * TODO: 实现门店维度的库存扣减
     * 
     * @param storeId 门店ID
     * @param productId 商品ID
     * @param quantity 扣减数量
     * @return 操作结果
     */
    String reduceStoreProductStock(Long storeId, Long productId, Integer quantity);
}
