# PMS（商品服务）- 门店管理核心功能实现指南

## 📋 一、已完成的 CRUD 改造

### 1. 数据库层面
✅ **门店表设计**
- SQL 文件：`sql/migration_pms_store.sql`
- `pms_store` - 门店信息表（包含坐标、配送范围等）
- `pms_store_product` - 门店商品库存表（门店维度库存）
- 包含索引优化 + 示例数据

### 2. DTO 层
✅ **StoreInfo** - 门店信息 DTO
- 位置：`mall-mbg/src/main/java/org/example/mall_tiny01/dto/StoreInfo.java`
- 包含坐标、配送范围、评分等字段

### 3. Service 层
✅ **StoreService 接口**
- 位置：`mall-pms/src/main/java/org/example/mall_tiny01/service/StoreService.java`

✅ **StoreServiceImpl 框架**
- 位置：`mall-pms/src/main/java/org/example/mall_tiny01/service/impl/StoreServiceImpl.java`
- ⚠️ 核心方法留空，需要你亲自实现

### 4. Controller 层
✅ **StoreController**
- 位置：`mall-pms/src/main/java/org/example/mall_tiny01/controller/StoreController.java`
- 暴露 9 个 REST API 接口

---

## 🎯 二、需要你实现的核心功能（项目亮点）

### 功能 1：LBS 附近门店查询（Redis GeoHash）⭐⭐⭐

**涉及方法**：
- `StoreServiceImpl.queryNearbyStores()`
- `StoreServiceImpl.initStoreGeoIndex()`

**为什么是亮点？**
- 即时零售的核心能力：用户下单时需要找到"附近 3-5km 的门店"
- 传统电商没有空间匹配概念，这是和美团/饿了么对齐的能力

**实现步骤**：

```java
// Step 1: 初始化门店 GeoHash 索引（系统启动时调用）
@Override
public void initStoreGeoIndex() {
    // 从数据库查询所有营业中的门店
    List<Store> stores = storeMapper.selectByStatus(1); // 1-营业中
    
    // 将门店坐标加入 Redis GEO
    for (Store store : stores) {
        Point point = new Point(store.getLongitude(), store.getLatitude());
        redisTemplate.opsForGeo().add(STORE_GEO_KEY, point, store.getId().toString());
    }
    
    log.info("门店 GeoHash 索引初始化完成，共 {} 家门店", stores.size());
}

// Step 2: 查询附近门店
@Override
public List<Map<String, Object>> queryNearbyStores(Double userLat, Double userLon, Double radius) {
    // 使用 GEORADIUS 命令查询范围内的门店
    Circle circle = new Circle(
        new Point(userLon, userLat), 
        new Distance(radius, Metrics.KILOMETERS)
    );
    
    RedisGeoCommands.GeoRadiusCommandArgs args = RedisGeoCommands.GeoRadiusCommandArgs
        .newGeoRadiusArgs()
        .includeDistance()
        .includeCoordinates()
        .sortAscending();
    
    GeoResults<RedisGeoCommands.GeoLocation<Object>> geoResults = 
        redisTemplate.opsForGeo().georadius(STORE_GEO_KEY, circle, args);
    
    // 解析结果
    List<Map<String, Object>> result = new ArrayList<>();
    for (GeoResult<RedisGeoCommands.GeoLocation<Object>> geoResult : geoResults) {
        String storeId = geoResult.getContentAsString();
        double distance = geoResult.getDistance().getValue();
        
        // 查询门店详细信息
        StoreInfo storeInfo = getStoreDetail(Long.parseLong(storeId));
        
        // 过滤：只返回营业中的门店
        if (storeInfo.getStatus() == 1) {
            Map<String, Object> item = new HashMap<>();
            item.put("storeId", storeId);
            item.put("storeName", storeInfo.getStoreName());
            item.put("distance", String.format("%.2f", distance));
            item.put("avgDeliveryMinutes", storeInfo.getAvgDeliveryMinutes());
            item.put("rating", storeInfo.getRating());
            result.add(item);
        }
    }
    
    return result;
}
```

**面试要点**：
- Redis GEO 底层使用 GeoHash 编码，将二维经纬度映射为一维整数
- 支持 5 种命令：GEOADD、GEODIST、GEOPOS、GEORADIUS、GEOHASH
- 时间复杂度：O(N + log M)，N 是范围内的元素数，M 是集合大小
- 相比 MySQL 的空间索引，Redis GEO 性能高 10-100 倍

**常见问题**：
- Q: 如果门店数量很大（10万+），GEORADIUS 会不会慢？
- A: 可以用 GEOSEARCH + WITHDIST 优化，或者分城市存储（key = store:geo:{cityCode}）

---

### 功能 2：门店维度库存管理 ⭐⭐

**涉及方法**：
- `StoreServiceImpl.getStoreProductStock()`
- `StoreServiceImpl.reduceStoreProductStock()`

**为什么需要门店维度库存？**
- 传统电商：一个商品只有一个总库存
- 即时零售：不同门店的库存独立，用户下单时需要扣减"发货门店"的库存

**实现思路**：

```java
@Override
public Integer getStoreProductStock(Long storeId, Long productId) {
    // 方案 1：从 Redis 缓存查询（推荐）
    String key = STORE_STOCK_KEY + storeId;
    Object stock = redisTemplate.opsForHash().get(key, productId.toString());
    
    if (stock != null) {
        return (Integer) stock;
    }
    
    // 方案 2：从数据库查询
    StoreProduct storeProduct = storeProductMapper.selectByStoreAndProduct(storeId, productId);
    if (storeProduct != null) {
        // 回填缓存
        redisTemplate.opsForHash().put(key, productId.toString(), storeProduct.getStock());
        return storeProduct.getStock();
    }
    
    return 0;
}

@Override
public String reduceStoreProductStock(Long storeId, Long productId, Integer quantity) {
    // 使用分布式锁防止超卖
    String lockKey = "lock:store:stock:" + storeId + ":" + productId;
    RLock lock = redissonClient.getLock(lockKey);
    
    try {
        // 获取锁（最多等待 3 秒，锁定 10 秒自动释放）
        if (lock.tryLock(3, 10, TimeUnit.SECONDS)) {
            // 1. 查询当前库存
            Integer stock = getStoreProductStock(storeId, productId);
            
            if (stock < quantity) {
                throw new RuntimeException("库存不足");
            }
            
            // 2. 扣减库存（数据库）
            int rows = storeProductMapper.reduceStock(storeId, productId, quantity);
            if (rows == 0) {
                throw new RuntimeException("库存扣减失败");
            }
            
            // 3. 更新 Redis 缓存
            String key = STORE_STOCK_KEY + storeId;
            redisTemplate.opsForHash().increment(key, productId.toString(), -quantity);
            
            return "库存扣减成功";
        } else {
            throw new RuntimeException("系统繁忙，请稍后重试");
        }
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new RuntimeException("系统异常");
    } finally {
        lock.unlock();
    }
}
```

**数据库 SQL**：
```sql
-- 扣减库存（乐观锁）
UPDATE pms_store_product 
SET stock = stock - #{quantity}, 
    locked_stock = locked_stock + #{quantity}
WHERE store_id = #{storeId} 
  AND product_id = #{productId}
  AND (stock - locked_stock) >= #{quantity};
```

**面试要点**：
- 为什么要用分布式锁？防止并发扣减导致超卖
- 为什么还要用乐观锁？双重保障，防止锁失效
- 缓存如何保证一致性？先更新数据库，再删除缓存（Cache Aside Pattern）

---

### 功能 3：门店 CRUD（基础）

**涉及方法**：
- `StoreServiceImpl.createStore()`
- `StoreServiceImpl.updateStore()`
- `StoreServiceImpl.deleteStore()`
- `StoreServiceImpl.getStoreDetail()`

**实现思路**：

```java
@Override
public Long createStore(StoreInfo storeInfo) {
    // 1. 保存门店信息到数据库
    Store store = new Store();
    BeanUtils.copyProperties(storeInfo, store);
    storeMapper.insertSelective(store);
    
    // 2. 将门店坐标加入 Redis GEO
    Point point = new Point(store.getLongitude(), store.getLatitude());
    redisTemplate.opsForGeo().add(STORE_GEO_KEY, point, store.getId().toString());
    
    // 3. 缓存门店信息到 Redis
    String cacheKey = STORE_INFO_KEY + store.getId();
    redisTemplate.opsForValue().set(cacheKey, storeInfo, 7, TimeUnit.DAYS);
    
    return store.getId();
}

@Override
public StoreInfo getStoreDetail(Long storeId) {
    // 1. 先从 Redis 缓存查询
    String cacheKey = STORE_INFO_KEY + storeId;
    StoreInfo storeInfo = (StoreInfo) redisTemplate.opsForValue().get(cacheKey);
    
    if (storeInfo != null) {
        return storeInfo;
    }
    
    // 2. 缓存未命中则查数据库
    Store store = storeMapper.selectByPrimaryKey(storeId);
    if (store == null) {
        throw new RuntimeException("门店不存在");
    }
    
    storeInfo = new StoreInfo();
    BeanUtils.copyProperties(store, storeInfo);
    
    // 3. 回填缓存（7 天过期）
    redisTemplate.opsForValue().set(cacheKey, storeInfo, 7, TimeUnit.DAYS);
    
    return storeInfo;
}
```

---

## 🚀 三、实现顺序建议

### 第 1 步：执行数据库迁移
```bash
mysql -u root -p < sql/migration_pms_store.sql
```

### 第 2 步：实现门店 CRUD（最简单，1 小时）
- 文件：`StoreServiceImpl.createStore()` / `getStoreDetail()` / `updateStore()` / `deleteStore()`
- 测试：通过 Swagger 创建几家门店

### 第 3 步：实现 LBS 附近门店查询（核心亮点，2 小时）
- 文件：`StoreServiceImpl.queryNearbyStores()` + `initStoreGeoIndex()`
- 测试：调用接口查询"附近 5km 的门店"

### 第 4 步：实现门店库存管理（1 小时）
- 文件：`StoreServiceImpl.getStoreProductStock()` + `reduceStoreProductStock()`
- 测试：模拟并发扣减库存

---

## 💡 四、面试话术模板

### 问题 1：你的项目和传统电商有什么区别？

**回答**：
> "我的项目不是传统电商，而是类似美团闪购的即时零售履约系统。
> 
> 在 PMS 模块，我做了两个重要改造：
> 
> 1. **门店管理**：传统电商只有仓库，而即时零售需要管理多家门店，每家门店有独立的库存。我设计了 `pms_store` 表和 `pms_store_product` 表，实现了门店维度的库存管理。
> 
> 2. **LBS 空间匹配**：用户下单时，需要找到'附近 3-5km 的门店'。我用 Redis GEO 实现了基于 GeoHash 的附近门店查询，时间复杂度 O(N + log M)，比 MySQL 空间索引快 10-100 倍。
> 
> 这些都是传统电商没有的能力，是和美团/饿了么对齐的技术。"

---

### 问题 2：Redis GEO 的底层原理是什么？

**回答**：
> "Redis GEO 底层使用 GeoHash 编码，将二维的经纬度映射为一维的整数。
> 
> 具体步骤：
> 1. 将经纬度转换为 52 位的二进制串（交错排列）
> 2. 将二进制串转换为 Base32 编码
> 3. 使用 Sorted Set 存储，member 是地点名称，score 是 GeoHash 值
> 
> 查询时使用 GEORADIUS 命令，底层会：
> 1. 计算出目标区域的 GeoHash 范围
> 2. 使用 ZRANGEBYSCORE 快速检索
> 3. 对结果进行过滤和排序
> 
> 时间复杂度是 O(N + log M)，性能非常高，适合大规模地理位置查询。"

---

### 问题 3：门店库存和传统电商库存有什么区别？

**回答**：
> "传统电商只有一个总库存，而即时零售需要区分不同门店的库存。
> 
> 我设计了 `pms_store_product` 表，每个门店的库存独立管理：
> - store_id + product_id 组成联合唯一键
> - 有 stock（总库存）、locked_stock（锁定库存）、available_stock（可用库存）三个字段
> 
> 扣减库存时，需要：
> 1. 使用分布式锁（Redisson）防止并发超卖
> 2. 使用乐观锁（SQL WHERE 条件）双重保障
> 3. 先更新数据库，再删除缓存（Cache Aside Pattern）
> 
> 这样既保证了数据一致性，又保证了高性能。"

---

## 📚 五、参考资料

1. Redis GEO 命令文档：https://redis.io/commands/georadius
2. GeoHash 算法详解：https://en.wikipedia.org/wiki/Geohash
3. 分布式锁最佳实践：https://redis.io/docs/manual/patterns/distributed-locks
4. 缓存一致性模式：https://www.redis.com/blog/cache-aside-pattern/

---

## ✅ 六、检查清单

实现完成后，确保你能回答以下问题：

- [ ] 能手写 Redis GEO 的 5 种命令
- [ ] 能解释 GeoHash 的编码原理
- [ ] 能画出门店库存扣减的流程图
- [ ] 能说清楚分布式锁的实现细节
- [ ] 能演示如何通过 Swagger 测试接口
- [ ] 能说出至少 3 个性能优化点

---

**祝你实现顺利！有任何问题随时问我。** 🚀
