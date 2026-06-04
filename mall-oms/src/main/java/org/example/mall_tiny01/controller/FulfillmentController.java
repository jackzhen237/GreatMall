package org.example.mall_tiny01.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.RiderInfo;
import org.example.mall_tiny01.service.FulfillmentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 即时零售履约控制器
 */
@Api(tags = "FulfillmentController", description = "即时零售履约管理")
@RestController
@RequestMapping("/fulfillment")
public class FulfillmentController {

    @Autowired
    private FulfillmentService fulfillmentService;

    @ApiOperation("修改预计送达时间（ETA）")
    @PostMapping("/updateETA")
    public Result<String> updateEstimatedDeliveryTime(@RequestBody FulfillmentParam param) {
        String result = fulfillmentService.updateEstimatedDeliveryTime(param);
        return Result.success(result);
    }

    @ApiOperation("分配骑手")
    @PostMapping("/assignRider")
    public Result<String> assignRider(@RequestBody FulfillmentParam param) {
        String result = fulfillmentService.assignRider(param);
        return Result.success(result);
    }

    @ApiOperation("更新配送状态")
    @PostMapping("/updateDeliveryStatus")
    public Result<String> updateDeliveryStatus(
            @RequestParam Long orderId,
            @RequestParam Integer deliveryStatus) {
        String result = fulfillmentService.updateDeliveryStatus(orderId, deliveryStatus);
        return Result.success(result);
    }

    @ApiOperation("查询空闲骑手列表")
    @GetMapping("/queryIdleRiders")
    public Result<List<RiderInfo>> queryIdleRiders(
            @RequestParam Double userLatitude,
            @RequestParam Double userLongitude,
            @RequestParam(defaultValue = "5.0") Double radius) {
        List<RiderInfo> riders = fulfillmentService.queryIdleRiders(userLatitude, userLongitude, radius);
        return Result.success(riders);
    }

    @ApiOperation("智能派单推荐")
    @PostMapping("/smartDispatch")
    public Result<List<RiderInfo>> smartDispatch(@RequestBody FulfillmentParam param) {
        List<RiderInfo> riders = fulfillmentService.smartDispatch(param);
        return Result.success(riders);
    }

    @ApiOperation("上报异常")
    @PostMapping("/reportException")
    public Result<String> reportException(@RequestBody FulfillmentParam param) {
        String result = fulfillmentService.reportException(param);
        return Result.success(result);
    }

    @ApiOperation("计算两点间距离（Haversine 公式）")
    @GetMapping("/calculateDistance")
    public Result<Double> calculateDistance(
            @RequestParam Double lat1,
            @RequestParam Double lon1,
            @RequestParam Double lat2,
            @RequestParam Double lon2) {
        Double distance = fulfillmentService.calculateDistance(lat1, lon1, lat2, lon2);
        return Result.success(distance);
    }

    @ApiOperation("查询附近门店（基于 Redis GeoHash）")
    @GetMapping("/queryNearbyStores")
    public Result<List<Map<String, Object>>> queryNearbyStores(
            @RequestParam Double userLatitude,
            @RequestParam Double userLongitude,
            @RequestParam(defaultValue = "10.0") Double radius) {
        List<Map<String, Object>> stores = fulfillmentService.queryNearbyStores(userLatitude, userLongitude, radius);
        return Result.success(stores);
    }

    @ApiOperation("初始化门店 GeoHash 索引")
    @PostMapping("/initStoreGeoIndex")
    public Result<String> initStoreGeoIndex() {
        fulfillmentService.initStoreGeoIndex();
        return Result.success("门店 GeoHash 索引初始化成功");
    }
}
