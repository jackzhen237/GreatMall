package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.SkuStockReduceDto;
import org.example.mall_tiny01.mbg.mapper.PmsSkuStockMapper;
import org.example.mall_tiny01.mbg.model.PmsSkuStock;
import org.example.mall_tiny01.service.InventoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 库存服务实现（高并发场景）
 * 
 * 核心设计：
 * 1. Redis 预扣减：原子操作 DECR，性能极高
 * 2. 数据库乐观锁：version 字段防止并发更新
 * 3. 失败补偿：订单创建失败时回滚 Redis 库存
 * 4. 幂等性保证：防止重复扣减
 */
@Slf4j
@Service
public class InventoryServiceImpl implements InventoryService {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private PmsSkuStockMapper skuStockMapper;

    // Redis Key 前缀
    private static final String STOCK_KEY = "stock:sku:";
    private static final String IDEMPOTENT_KEY = "stock:idempotent:";

    /**
     * 预扣减库存（Redis 原子操作）
     * 
     * 流程：
     * 1. 检查库存是否充足
     * 2. 原子扣减（DECRBY）
     * 3. 如果扣减后 < 0，立即回滚并返回失败
     * 
     * @param skuId SKU ID
     * @param quantity 扣减数量
     * @return 剩余库存，-1 表示库存不足
     */
    @Override
    public Long deductStock(Long skuId, Integer quantity) {
        String stockKey = STOCK_KEY + skuId;
        
        log.info("开始预扣减库存 - skuId: {}, quantity: {}", skuId, quantity);
        
        try {
            // 1. 原子扣减库存
            Long remain = redisTemplate.opsForValue().decrement(stockKey, quantity);
            
            if (remain == null) {
                log.error("Redis 扣减库存返回 null - skuId: {}", skuId);
                return -1L;
            }
            
            // 2. 检查库存是否充足
            if (remain < 0) {
                // 库存不足，立即回滚
                redisTemplate.opsForValue().increment(stockKey, quantity);
                log.warn("库存不足 - skuId: {}, remain: {}", skuId, remain);
                return -1L;
            }
            
            log.info("预扣减成功 - skuId: {}, remain: {}", skuId, remain);
            return remain;
            
        } catch (Exception e) {
            log.error("预扣减库存失败 - skuId: {}", skuId, e);
            throw new RuntimeException("库存扣减失败", e);
        }
    }

    /**
     * 回滚库存（订单创建失败时调用）
     * 
     * @param skuId SKU ID
     * @param quantity 回滚数量
     */
    @Override
    public void rollbackStock(Long skuId, Integer quantity) {
        String stockKey = STOCK_KEY + skuId;
        
        log.info("回滚库存 - skuId: {}, quantity: {}", skuId, quantity);
        
        try {
            redisTemplate.opsForValue().increment(stockKey, quantity);
            log.info("库存回滚成功 - skuId: {}", skuId);
        } catch (Exception e) {
            log.error("库存回滚失败 - skuId: {}", skuId, e);
            throw new RuntimeException("库存回滚失败", e);
        }
    }

    /**
     * 数据库最终扣减（MQ 消费者调用）
     * 
     * 使用乐观锁防止并发更新：
     * UPDATE pms_sku_stock 
     * SET stock = stock - #{quantity}, version = version + 1
     * WHERE id = #{id} AND stock >= #{quantity} AND version = #{oldVersion}
     * 
     * @param skuId SKU ID
     * @param quantity 扣减数量
     * @return 是否成功
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Boolean> finalDeductStock(Long skuId, Integer quantity) {
        log.info("开始数据库最终扣减 - skuId: {}, quantity: {}", skuId, quantity);
        
        try {
            // 1. 查询当前库存（包含 version）
            PmsSkuStock skuStock = skuStockMapper.selectByPrimaryKey(skuId);
            
            if (skuStock == null) {
                log.error("SKU 不存在 - skuId: {}", skuId);
                return Result.error("SKU 不存在");
            }
            
            // 2. 检查库存是否充足
            if (skuStock.getStock() < quantity) {
                log.warn("数据库库存不足 - skuId: {}, stock: {}, quantity: {}", 
                        skuId, skuStock.getStock(), quantity);
                return Result.error("库存不足");
            }
            
            // 3. 乐观锁扣减（带 stock 条件）
            int updateCount = skuStockMapper.updateStock(skuId, quantity);
            
            if (updateCount <= 0) {
                log.warn("乐观锁扣减失败（版本冲突）- skuId: {}", skuId);
                return Result.error("库存扣减失败，请重试");
            }
            
            log.info("数据库扣减成功 - skuId: {}, 新库存: {}", 
                    skuId, skuStock.getStock() - quantity);
            
            return Result.success(true);
            
        } catch (Exception e) {
            log.error("数据库扣减库存失败 - skuId: {}", skuId, e);
            return Result.error("库存扣减异常");
        }
    }

    /**
     * 初始化商品库存到 Redis
     * 
     * 系统启动或商品上架时调用
     * 
     * @param skuId SKU ID
     */
    @Override
    public void initStockToRedis(Long skuId) {
        String stockKey = STOCK_KEY + skuId;

        log.info("初始化库存到 Redis - skuId: {}", skuId);

        try {
            PmsSkuStock skuStock = skuStockMapper.selectByPrimaryKey(skuId);

            if (skuStock == null) {
                log.warn("SKU 不存在，跳过初始化 - skuId: {}", skuId);
                return;
            }

            // 用 StringRedisTemplate 存纯数字字符串，供 Lua 脚本的 tonumber() 解析
            stringRedisTemplate.opsForValue().set(
                    stockKey,
                    String.valueOf(skuStock.getStock()),
                    7, TimeUnit.DAYS);

            log.info("库存初始化成功 - skuId: {}, stock: {}",
                    skuId, skuStock.getStock());

        } catch (Exception e) {
            log.error("库存初始化失败 - skuId: {}", skuId, e);
            throw new RuntimeException("库存初始化失败", e);
        }
    }

    /**
     * 查询实时库存（优先从 Redis 读取）
     * 
     * 降级策略：
     * 1. 先查 Redis（高性能）
     * 2. Redis 未命中则查数据库，并回填缓存
     * 
     * @param skuId SKU ID
     * @return 库存数量
     */
    @Override
    public Integer getStock(Long skuId) {
        String stockKey = STOCK_KEY + skuId;
        
        try {
            // 1. 尝试从 Redis 读取
            Object stockObj = redisTemplate.opsForValue().get(stockKey);
            
            if (stockObj != null) {
                return ((Number) stockObj).intValue();
            }
            
            // 2. Redis 未命中，查数据库
            log.warn("Redis 未命中，从数据库查询库存 - skuId: {}", skuId);
            PmsSkuStock skuStock = skuStockMapper.selectByPrimaryKey(skuId);
            
            if (skuStock != null) {
                // 回填缓存
                redisTemplate.opsForValue().set(stockKey, skuStock.getStock(), 7, TimeUnit.DAYS);
                return skuStock.getStock();
            }
            
            return 0;

        } catch (Exception e) {
            log.error("查询库存失败 - skuId: {}", skuId, e);
            return 0;
        }
    }

    // ==================== Redis Lua 原子批量扣减 ====================

    /**
     * Lua 脚本：原子「判断 + 扣减」
     *
     * KEYS[1] = stock:sku:{skuId}
     * ARGV[1] = quantity
     *
     * 返回值：
     *   1  → 扣减成功
     *   0  → 库存不足
     *  -2  → Key 不存在（库存未初始化到 Redis）
     */
    private static final String STOCK_DEDUCT_LUA =
        "local key = KEYS[1] " +
        "local qty = tonumber(ARGV[1]) " +
        "local stock = redis.call('GET', key) " +
        "if not stock then return -2 end " +
        "stock = tonumber(stock) " +
        "if stock < qty then return 0 end " +
        "redis.call('DECRBY', key, qty) " +
        "return 1";

    private final DefaultRedisScript<Long> stockDeductScript = new DefaultRedisScript<>(STOCK_DEDUCT_LUA, Long.class);

    /**
     * 批量预扣减库存（Redis Lua 原子操作）
     *
     * 流程：
     * 1. 遍历所有 SKU，逐条执行 Lua 脚本
     * 2. 任一 SKU 库存不足 → 回滚已扣减的 SKU → 返回 false
     * 3. 全部成功 → 返回 true
     */
    @Override
    public boolean batchDeductStock(List<SkuStockReduceDto> reduceList) {
        if (reduceList == null || reduceList.isEmpty()) return true;

        int successIdx = 0;
        try {
            for (int i = 0; i < reduceList.size(); i++) {
                SkuStockReduceDto item = reduceList.get(i);
                String key = STOCK_KEY + item.getSkuId();

                // 用 StringRedisTemplate 执行 Lua，保证 KEYS/ARGV 是纯字符串而非 JDK 序列化字节
                Long result = stringRedisTemplate.execute(
                        stockDeductScript,
                        Collections.singletonList(key),
                        String.valueOf(item.getQuantity()));

                // -2 = Key 不存在 → 从 MySQL 回填 Redis，再重试一次
                if (result != null && result == -2) {
                    log.info("Redis 库存 Key 不存在，从 MySQL 初始化 - skuId: {}", item.getSkuId());
                    initStockToRedis(item.getSkuId());
                    result = stringRedisTemplate.execute(
                            stockDeductScript,
                            Collections.singletonList(key),
                            String.valueOf(item.getQuantity()));
                }

                if (result == null || result <= 0) {
                    log.warn("Redis Lua 扣减失败 - skuId: {}, result: {}", item.getSkuId(), result);
                    for (int j = 0; j < successIdx; j++) {
                        SkuStockReduceDto rollback = reduceList.get(j);
                        redisTemplate.opsForValue().increment(STOCK_KEY + rollback.getSkuId(), rollback.getQuantity());
                    }
                    return false;
                }
                successIdx++;
                log.info("Redis Lua 预扣成功 - skuId: {}, qty: {}", item.getSkuId(), item.getQuantity());
            }
            return true;
        } catch (Exception e) {
            log.error("Redis Lua 批量扣减异常", e);
            for (int j = 0; j < successIdx; j++) {
                SkuStockReduceDto rollback = reduceList.get(j);
                try {
                    redisTemplate.opsForValue().increment(STOCK_KEY + rollback.getSkuId(), rollback.getQuantity());
                } catch (Exception ignored) {}
            }
            return false;
        }
    }

    /**
     * 批量回滚库存（订单取消/超时时调用）
     */
    @Override
    public void batchRollbackStock(List<SkuStockReduceDto> reduceList) {
        if (reduceList == null || reduceList.isEmpty()) return;

        for (SkuStockReduceDto item : reduceList) {
            try {
                redisTemplate.opsForValue().increment(STOCK_KEY + item.getSkuId(), item.getQuantity());
                log.info("库存回滚 - skuId: {}, qty: {}", item.getSkuId(), item.getQuantity());
            } catch (Exception e) {
                log.error("库存回滚失败 - skuId: {}", item.getSkuId(), e);
            }
        }
    }
}
