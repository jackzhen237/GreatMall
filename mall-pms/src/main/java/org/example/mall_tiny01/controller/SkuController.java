package org.example.mall_tiny01.controller;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.SkuStockReduceDto;
import org.example.mall_tiny01.mbg.mapper.PmsSkuStockMapper;
import org.example.mall_tiny01.mbg.model.PmsSkuStock;
import org.example.mall_tiny01.service.InventoryService;
import org.example.mall_tiny01.service.SkuService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/sku")
public class SkuController {
    @Autowired
    private SkuService skuService;

    @Autowired
    private PmsSkuStockMapper skuStockMapper;

    @Autowired
    private InventoryService inventoryService;

    @PostMapping("/update/{pid}")
    @ApiOperation("根据商品ID批量更新sku库存信息")
    public Result updateStock(@PathVariable Long pid, @RequestBody List<PmsSkuStock> skuStockList) {
        skuService.updateStock(pid, skuStockList);
        return Result.success();
    }

    @GetMapping("/{pid}")
    @ApiOperation("根据商品ID及sku编码模糊搜索sku库存")
    public Result<List<PmsSkuStock>> list(
            @PathVariable Long pid,
            @RequestParam(value = "keyword", required = false) String keyword) {
        List<PmsSkuStock> list = skuService.list(pid, keyword);
        return Result.success(list);
    }

    @PostMapping("/stock/deduct")
    @ApiOperation("扣减单个SKU库存（防超卖），供OMS下单时远程调用")
    public Result<Integer> deductStock(@RequestParam Long skuId,
                                       @RequestParam Integer quantity) {
        int count = skuStockMapper.updateStock(skuId, quantity);
        return Result.success(count);
    }

    @PostMapping("/stock/batchReduce")
    @ApiOperation("批量扣减多个SKU库存（CASE WHEN 一条SQL完成，乐观锁防超卖），供OMS下单时远程调用")
    public Result<Integer> batchReduceStock(@RequestBody List<SkuStockReduceDto> reduceList) {
        int count = skuStockMapper.batchUpdateSkuStock(reduceList);
        return Result.success(count);
    }

    @PostMapping("/stock/batchRedisDeduct")
    @ApiOperation("批量Redis Lua预扣库存（下单前原子操作），供OMS下单时远程调用")
    public Result<Boolean> batchRedisDeductStock(@RequestBody List<SkuStockReduceDto> reduceList) {
        boolean success = inventoryService.batchDeductStock(reduceList);
        if (!success) {
            return Result.error("库存不足");
        }
        return Result.success(true);
    }

    @PostMapping("/stock/batchRedisRollback")
    @ApiOperation("批量回滚Redis预扣库存（订单取消/超时），供OMS远程调用")
    public Result batchRedisRollbackStock(@RequestBody List<SkuStockReduceDto> reduceList) {
        inventoryService.batchRollbackStock(reduceList);
        return Result.success();
    }

    @PostMapping("/stock/initToRedis/{skuId}")
    @ApiOperation("将指定SKU库存同步到Redis缓存")
    public Result initStockToRedis(@PathVariable Long skuId) {
        inventoryService.initStockToRedis(skuId);
        return Result.success();
    }
}