package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.mbg.mapper.PmsSkuStockMapper;
import org.example.mall_tiny01.mbg.model.PmsSkuStock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 库存 Redis 预热 —— 应用启动后自动将缺失的 SKU 库存同步到 Redis。
 *
 * 用 SETNX 避免重启时覆盖已递减的库存值。
 */
@Slf4j
@Component
public class StockPreloader {

    private static final String STOCK_KEY_PREFIX = "stock:sku:";

    @Autowired
    private PmsSkuStockMapper skuStockMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @EventListener(ApplicationReadyEvent.class)
    public void preloadAllStock() {
        log.info("开始预热 SKU 库存到 Redis（SETNX，已存在的 Key 不会覆盖）...");
        try {
            List<PmsSkuStock> allStocks = skuStockMapper.selectAll();
            if (allStocks == null || allStocks.isEmpty()) {
                log.warn("没有找到任何 SKU 库存记录");
                return;
            }
            int inserted = 0, skipped = 0, failed = 0;
            for (PmsSkuStock stock : allStocks) {
                try {
                    String key = STOCK_KEY_PREFIX + stock.getId();
                    Boolean ok = stringRedisTemplate.opsForValue()
                            .setIfAbsent(key, String.valueOf(stock.getStock()), 7, TimeUnit.DAYS);
                    if (Boolean.TRUE.equals(ok)) {
                        inserted++;
                    } else {
                        skipped++;
                    }
                } catch (Exception e) {
                    failed++;
                }
            }
            log.info("库存预热完成：新增 {}，已存在跳过 {}，失败 {}", inserted, skipped, failed);
        } catch (Exception e) {
            log.error("库存预热异常", e);
        }
    }
}
