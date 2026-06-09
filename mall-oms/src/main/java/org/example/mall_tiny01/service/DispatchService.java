package org.example.mall_tiny01.service;

import java.util.Map;

/**
 * AI三级递进调度服务
 *
 * Level 1 (0~30s):  AI智能派单 Top1，3km半径
 * Level 2 (30~60s): AI扩半径派单 Top3，5km半径，排除已拒绝骑手
 * Level 3 (60s+):    抢单大厅广播，10km半径，所有在线骑手可抢，5min无人抢→人工介入
 */
public interface DispatchService {

    /** 启动订单调度（订单支付成功/进入待发货时调用） */
    void startDispatch(Long orderId, double userLat, double userLng);

    /** 记录骑手拒绝（下次不派同单） */
    void recordReject(Long orderId, Long riderId);

    /** 记录骑手接受 */
    void recordAccept(Long orderId, Long riderId);

    /** 获取调度上下文 */
    Map<Object, Object> getDispatchContext(Long orderId);

    /** 定时任务：推进所有调度中的订单 */
    void tick();
}
