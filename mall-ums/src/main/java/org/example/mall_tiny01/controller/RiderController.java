package org.example.mall_tiny01.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.RiderDTO;
import org.example.mall_tiny01.service.RiderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 骑手管理控制器（即时零售）
 */
@Api(tags = "RiderController", description = "骑手管理")
@RestController
@RequestMapping("/rider")
public class RiderController {

    @Autowired
    private RiderService riderService;

    @ApiOperation("注册骑手")
    @PostMapping("/register")
    public Result<Long> registerRider(@RequestBody RiderDTO riderDTO) {
        Long riderId = riderService.registerRider(riderDTO);
        return Result.success(riderId);
    }

    @ApiOperation("更新骑手信息")
    @PostMapping("/update")
    public Result<String> updateRider(@RequestBody RiderDTO riderDTO) {
        String result = riderService.updateRider(riderDTO);
        return Result.success(result);
    }

    @ApiOperation("查询骑手详情")
    @GetMapping("/detail/{riderId}")
    public Result<RiderDTO> getRiderDetail(@PathVariable Long riderId) {
        RiderDTO riderDTO = riderService.getRiderDetail(riderId);
        return Result.success(riderDTO);
    }

    @ApiOperation("更新骑手位置（实时追踪）")
    @PostMapping("/updateLocation")
    public Result<String> updateRiderLocation(
            @RequestParam Long riderId,
            @RequestParam Double latitude,
            @RequestParam Double longitude) {
        String result = riderService.updateRiderLocation(riderId, latitude, longitude);
        return Result.success(result);
    }

    @ApiOperation("查询附近空闲骑手")
    @GetMapping("/queryNearbyIdleRiders")
    public Result<List<Map<String, Object>>> queryNearbyIdleRiders(
            @RequestParam Double userLatitude,
            @RequestParam Double userLongitude,
            @RequestParam(defaultValue = "5.0") Double radius) {
        List<Map<String, Object>> riders = riderService.queryNearbyIdleRiders(userLatitude, userLongitude, radius);
        return Result.success(riders);
    }

    @ApiOperation("更新骑手状态")
    @PostMapping("/updateStatus")
    public Result<String> updateRiderStatus(
            @RequestParam Long riderId,
            @RequestParam Integer isIdle) {
        String result = riderService.updateRiderStatus(riderId, isIdle);
        return Result.success(result);
    }

    @ApiOperation("更新骑手订单数")
    @PostMapping("/updateOrderCount")
    public Result<String> updateRiderOrderCount(
            @RequestParam Long riderId,
            @RequestParam Integer orderCount) {
        String result = riderService.updateRiderOrderCount(riderId, orderCount);
        return Result.success(result);
    }

    @ApiOperation("完成订单")
    @PostMapping("/completeOrder")
    public Result<String> completeOrder(
            @RequestParam Long riderId,
            @RequestParam Double deliveryMinutes) {
        String result = riderService.completeOrder(riderId, deliveryMinutes);
        return Result.success(result);
    }

    @ApiOperation("初始化骑手位置索引")
    @PostMapping("/initRiderLocationIndex")
    public Result<String> initRiderLocationIndex() {
        riderService.initRiderLocationIndex();
        return Result.success("骑手位置索引初始化成功");
    }

    @GetMapping("/joinPool")
    @ApiOperation("骑手上线加入空闲骑手池")
    public Result riderJoinPool(@RequestParam Long riderId) {
        riderService.joinPool(riderId);
        return Result.success();
    }

    @GetMapping("/heartbeat")
    @ApiOperation("骑手心跳保活（每30秒调用一次）")
    public Result riderHeartbeat(@RequestParam Long riderId) {
        riderService.heartbeat(riderId);
        return Result.success();
    }
}
