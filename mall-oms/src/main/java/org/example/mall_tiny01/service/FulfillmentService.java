package org.example.mall_tiny01.service;

import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.RiderInfo;

import java.util.List;
import java.util.Map;

/**
 * 即时零售履约服务接口
 * 
 * TODO: 需要你实现的核心业务逻辑
 * 1. LBS 附近门店查询（Redis GeoHash）
 * 2. 智能派单算法（多维度评分）
 * 3. 实时位置追踪
 * 4. ETA 计算与更新
 */
public interface FulfillmentService {

    /**
     * 修改预计送达时间（ETA）
     * 
     * @param param 履约参数
     * @return 操作结果
     */
    String updateEstimatedDeliveryTime(FulfillmentParam param);

    /**
     * 分配骑手
     * 
     * @param param 履约参数
     * @return 操作结果
     */
    String assignRider(FulfillmentParam param);

    /**
     * 更新配送状态
     * 
     * @param orderId 订单ID
     * @param deliveryStatus 配送状态：0-未分配骑手，1-已分配骑手，2-骑手已取货，3-配送中，4-已送达
     * @return 操作结果
     */
    String updateDeliveryStatus(Long orderId, Integer deliveryStatus);

    /**
     * 查询空闲骑手列表
     * 
     * @param userLatitude 用户纬度
     * @param userLongitude 用户经度
     * @param radius 搜索半径（公里）
     * @return 骑手列表（按距离排序）
     */
    List<RiderInfo> queryIdleRiders(Double userLatitude, Double userLongitude, Double radius);

    /**
     * 智能派单推荐
     * TODO: 实现多维度评分算法
     * - 距离权重（40%）
     * - 负载权重（30%）
     * - 评分权重（20%）
     * - 经验权重（10%）
     * 
     * @param param 履约参数
     * @return 推荐骑手列表（按综合评分排序）
     */
    List<RiderInfo> smartDispatch(FulfillmentParam param);

    /**
     * 上报异常
     * 
     * @param param 履约参数（包含异常原因）
     * @return 操作结果
     */
    String reportException(FulfillmentParam param);

    /**
     * 计算两点间距离（Haversine 公式）
     * TODO: 实现 Haversine 距离计算
     * 
     * @param lat1 起点纬度
     * @param lon1 起点经度
     * @param lat2 终点纬度
     * @param lon2 终点经度
     * @return 距离（公里）
     */
    Double calculateDistance(Double lat1, Double lon1, Double lat2, Double lon2);

    /**
     * 查询附近门店（基于 Redis GeoHash）
     * TODO: 使用 Redis GEO 命令实现
     * - GEOADD 添加门店坐标
     * - GEORADIUS 查询附近门店
     * 
     * @param userLatitude 用户纬度
     * @param userLongitude 用户经度
     * @param radius 搜索半径（公里）
     * @return 门店列表（包含距离信息）
     */
    List<Map<String, Object>> queryNearbyStores(Double userLatitude, Double userLongitude, Double radius);

    /**
     * 初始化门店 GeoHash 索引
     * TODO: 系统启动时调用，将所有门店坐标加入 Redis GEO
     */
    void initStoreGeoIndex();
}
