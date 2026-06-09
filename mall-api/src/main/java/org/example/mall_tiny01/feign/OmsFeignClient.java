package org.example.mall_tiny01.feign;

import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.RiderInfo;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * OMS 服务 Feign 客户端
 */
@FeignClient(name = "mall-oms")
public interface OmsFeignClient {

    /**
     * 查询订单详情
     */
    @GetMapping("/order/detail/{orderId}")
    Result<OmsOrder> getOrderDetail(@PathVariable("orderId") Long orderId);

    /**
     * 修改预计送达时间（ETA）
     */
    @PostMapping("/fulfillment/updateETA")
    Result<String> updateEstimatedDeliveryTime(@RequestBody FulfillmentParam param);

    /**
     * 分配骑手
     */
    @PostMapping("/fulfillment/assignRider")
    Result<String> assignRider(@RequestBody FulfillmentParam param);

    /**
     * 更新配送状态
     */
    @PostMapping("/fulfillment/updateDeliveryStatus")
    Result<String> updateDeliveryStatus(
            @RequestParam("orderId") Long orderId,
            @RequestParam("deliveryStatus") Integer deliveryStatus
    );

    /**
     * 查询空闲骑手列表
     */
    @GetMapping("/fulfillment/queryIdleRiders")
    Result<List<RiderInfo>> queryIdleRiders(
            @RequestParam("userLatitude") Double userLatitude,
            @RequestParam("userLongitude") Double userLongitude,
            @RequestParam(value = "radius", defaultValue = "5.0") Double radius
    );

    /**
     * 智能派单推荐
     */
    @PostMapping("/fulfillment/smartDispatch")
    Result<List<RiderInfo>> smartDispatch(@RequestBody FulfillmentParam param);

    /**
     * 上报异常
     */
    @PostMapping("/fulfillment/reportException")
    Result<String> reportException(@RequestBody FulfillmentParam param);

    /**
     * 计算两点间距离（Haversine 公式）
     */
    @GetMapping("/fulfillment/calculateDistance")
    Result<Double> calculateDistance(
            @RequestParam("lat1") Double lat1,
            @RequestParam("lon1") Double lon1,
            @RequestParam("lat2") Double lat2,
            @RequestParam("lon2") Double lon2
    );

    /**
     * 查询附近门店（基于 Redis GeoHash）
     */
    @GetMapping("/fulfillment/queryNearbyStores")
    Result<List<Map<String, Object>>> queryNearbyStores(
            @RequestParam("userLatitude") Double userLatitude,
            @RequestParam("userLongitude") Double userLongitude,
            @RequestParam(value = "radius", defaultValue = "10.0") Double radius
    );

    /**
     * 发送送达通知（写入订单消息表，供用户查看）
     */
    @PostMapping("/fulfillment/deliveryNotification")
    Result<Long> deliveryNotification(
            @RequestParam("orderId") Long orderId,
            @RequestParam("message") String message
    );

    /**
     * 发布配送完成事件（创建本地消息 + 发送MQ，异步处理骑手统计和AI通知）
     */
    @PostMapping("/fulfillment/publishDeliveryEvent")
    Result<Long> publishDeliveryEvent(
            @RequestParam("orderId") Long orderId,
            @RequestParam("riderId") Long riderId,
            @RequestParam("deliveryMinutes") Double deliveryMinutes
    );
}
