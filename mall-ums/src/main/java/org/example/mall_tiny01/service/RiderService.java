package org.example.mall_tiny01.service;

import org.example.mall_tiny01.dto.RiderDTO;

import java.util.List;
import java.util.Map;

/**
 * 骑手管理服务接口（即时零售）
 * 
 * TODO: 需要你实现的核心业务逻辑
 * 1. 骑手 CRUD
 * 2. 骑手位置实时追踪（Redis GeoHash）
 * 3. 骑手状态管理（空闲/忙碌）
 */
public interface RiderService {

    /**
     * 注册骑手
     * 
     * @param riderDTO 骑手信息
     * @return 骑手ID
     */
    Long registerRider(RiderDTO riderDTO);

    /**
     * 更新骑手信息
     * 
     * @param riderDTO 骑手信息
     * @return 操作结果
     */
    String updateRider(RiderDTO riderDTO);

    /**
     * 查询骑手详情
     * 
     * @param riderId 骑手ID
     * @return 骑手信息
     */
    RiderDTO getRiderDetail(Long riderId);

    /**
     * 更新骑手位置（实时追踪）
     * TODO: 使用 Redis GEO 实时更新骑手坐标
     * 
     * @param riderId 骑手ID
     * @param latitude 纬度
     * @param longitude 经度
     * @return 操作结果
     */
    String updateRiderLocation(Long riderId, Double latitude, Double longitude);

    /**
     * 查询附近空闲骑手
     * TODO: 使用 Redis GEO 查询范围内的空闲骑手
     * 
     * @param userLatitude 用户纬度
     * @param userLongitude 用户经度
     * @param radius 搜索半径（公里）
     * @return 骑手列表（按距离排序，包含距离信息）
     */
    List<Map<String, Object>> queryNearbyIdleRiders(Double userLatitude, Double userLongitude, Double radius);

    /**
     * 更新骑手状态
     * 
     * @param riderId 骑手ID
     * @param isIdle 是否空闲：0-忙碌，1-空闲
     * @return 操作结果
     */
    String updateRiderStatus(Long riderId, Integer isIdle);

    /**
     * 更新骑手订单数
     * 
     * @param riderId 骑手ID
     * @param orderCount 当前订单数
     * @return 操作结果
     */
    String updateRiderOrderCount(Long riderId, Integer orderCount);

    /**
     * 完成订单（更新统计数据）
     * TODO: 更新骑手的今日完成订单数、平均配送时长等
     * 
     * @param riderId 骑手ID
     * @param deliveryMinutes 本次配送时长（分钟）
     * @return 操作结果
     */
    String completeOrder(Long riderId, Double deliveryMinutes);

    /**
     * 初始化骑手位置索引
     * TODO: 系统启动时调用，将所有在职骑手的坐标加入 Redis GEO
     */
    void initRiderLocationIndex();

    /** 骑手上线：加入空闲骑手池，同时写入GEO位置索引 */
    void joinPool(Long riderId, Double latitude, Double longitude);

    /** 骑手下线：移出空闲骑手池 */
    void leavePool(Long riderId);

    /** 心跳保活：刷新 Redis key TTL */
    void heartbeat(Long riderId);
}
