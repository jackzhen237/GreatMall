package org.example.mall_tiny01.service;

import org.example.mall_tiny01.dto.Result;

/**
 * 库存服务接口（高并发场景）
 * 
 * 核心功能：
 * 1. Redis 预扣减库存（防超卖）
 * 2. 数据库乐观锁更新
 * 3. 失败补偿机制
 */
public interface InventoryService {

    /**
     * 预扣减库存（Redis 原子操作）
     * 
     * @param skuId SKU ID
     * @param quantity 扣减数量
     * @return 剩余库存，-1 表示库存不足
     */
    Long deductStock(Long skuId, Integer quantity);

    /**
     * 回滚库存（订单创建失败时调用）
     * 
     * @param skuId SKU ID
     * @param quantity 回滚数量
     */
    void rollbackStock(Long skuId, Integer quantity);

    /**
     * 数据库最终扣减（MQ 消费者调用）
     * 
     * @param skuId SKU ID
     * @param quantity 扣减数量
     * @return 是否成功
     */
    Result<Boolean> finalDeductStock(Long skuId, Integer quantity);

    /**
     * 初始化商品库存到 Redis
     * 
     * @param skuId SKU ID
     */
    void initStockToRedis(Long skuId);

    /**
     * 查询实时库存（优先从 Redis 读取）
     * 
     * @param skuId SKU ID
     * @return 库存数量
     */
    Integer getStock(Long skuId);
}
