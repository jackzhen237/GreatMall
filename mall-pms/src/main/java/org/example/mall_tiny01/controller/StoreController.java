package org.example.mall_tiny01.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.StoreInfo;
import org.example.mall_tiny01.service.StoreService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 门店管理控制器（即时零售）
 */
@Api(tags = "StoreController", description = "门店管理")
@RestController
@RequestMapping("/store")
public class StoreController {

    @Autowired
    private StoreService storeService;

    @ApiOperation("创建门店")
    @PostMapping("/create")
    public Result<Long> createStore(@RequestBody StoreInfo storeInfo) {
        Long storeId = storeService.createStore(storeInfo);
        return Result.success(storeId);
    }

    @ApiOperation("更新门店信息")
    @PostMapping("/update")
    public Result<String> updateStore(@RequestBody StoreInfo storeInfo) {
        String result = storeService.updateStore(storeInfo);
        return Result.success(result);
    }

    @ApiOperation("删除门店")
    @PostMapping("/delete/{storeId}")
    public Result<String> deleteStore(@PathVariable Long storeId) {
        String result = storeService.deleteStore(storeId);
        return Result.success(result);
    }

    @ApiOperation("查询门店详情")
    @GetMapping("/detail/{storeId}")
    public Result<StoreInfo> getStoreDetail(@PathVariable Long storeId) {
        StoreInfo storeInfo = storeService.getStoreDetail(storeId);
        return Result.success(storeInfo);
    }

    @ApiOperation("查询附近门店（基于 Redis GeoHash）")
    @GetMapping("/queryNearbyStores")
    public Result<List<Map<String, Object>>> queryNearbyStores(
            @RequestParam Double userLatitude,
            @RequestParam Double userLongitude,
            @RequestParam(defaultValue = "10.0") Double radius) {
        List<Map<String, Object>> stores = storeService.queryNearbyStores(userLatitude, userLongitude, radius);
        return Result.success(stores);
    }

    @ApiOperation("根据商品ID列表查对应门店地址")
    @PostMapping("/getStoreAddressByProductIds")
    public Result<List<Map<String, Object>>> getStoreAddressesByProductIds(@RequestBody List<Long> productIds) {
        List<Map<String, Object>> stores = storeService.getStoreAddressesByProductIds(productIds);
        return Result.success(stores);
    }

    @ApiOperation("根据商品ID查门店并逐店地理编码存入 Redis GEO")
    @PostMapping("/geocodeByProductIds")
    public Result<String> geocodeStoresByProductIds(@RequestBody List<Long> productIds) {
        storeService.geocodeStoresByProductIds(productIds);
        return Result.success("已逐店编码完成");
    }

    @ApiOperation("初始化门店 GeoHash 索引")
    @PostMapping("/initStoreGeoIndex")
    public Result<String> initStoreGeoIndex() {
        storeService.initStoreGeoIndex();
        return Result.success("门店 GeoHash 索引初始化成功");
    }

    @ApiOperation("获取所有门店列表")
    @GetMapping("/listAll")
    public Result<List<StoreInfo>> listAllStores() {
        List<StoreInfo> stores = storeService.listAllStores();
        return Result.success(stores);
    }

    @ApiOperation("查询门店商品库存")
    @GetMapping("/productStock")
    public Result<Integer> getStoreProductStock(
            @RequestParam Long storeId,
            @RequestParam Long productId) {
        Integer stock = storeService.getStoreProductStock(storeId, productId);
        return Result.success(stock);
    }

    @ApiOperation("扣减门店商品库存")
    @PostMapping("/reduceProductStock")
    public Result<String> reduceStoreProductStock(
            @RequestParam Long storeId,
            @RequestParam Long productId,
            @RequestParam Integer quantity) {
        String result = storeService.reduceStoreProductStock(storeId, productId, quantity);
        return Result.success(result);
    }
}
