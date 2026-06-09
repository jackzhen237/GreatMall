package org.example.mall_tiny01.service;

import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.SkuStockReduceDto;

import java.util.List;

/**
 * 库存服务接口（高并发场景）
 *
 * 核心功能：
 * 1. Redis Lua 原子预扣减库存（防超卖）
 * 2. 数据库乐观锁更新
 * 3. 失败补偿机制
 */
public interface InventoryService {

    /**
     * 预扣减库存（Redis 原子操作）
     */
    Long deductStock(Long skuId, Integer quantity);

    /**
     * 批量预扣减库存（Redis Lua 原子脚本，一条 Lua 完成判断+扣减）
     *
     * @param reduceList 要扣减的 SKU 列表
     * @return 全部成功返回 true，任一不足返回 false
     */
    boolean batchDeductStock(List<SkuStockReduceDto> reduceList);

    /**
     * 批量回滚库存（订单取消/超时时调用）
     */
    void batchRollbackStock(List<SkuStockReduceDto> reduceList);

    /**
     * 回滚库存（订单创建失败时调用）
     */
    void rollbackStock(Long skuId, Integer quantity);

    /**
     * 数据库最终扣减（MQ 消费者调用，乐观锁）
     */
    Result<Boolean> finalDeductStock(Long skuId, Integer quantity);

    /**
     * 初始化商品库存到 Redis
     */
    void initStockToRedis(Long skuId);

    /**
     * 查询实时库存（优先从 Redis 读取）
     */
    Integer getStock(Long skuId);
}
