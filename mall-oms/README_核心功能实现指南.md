# 即时零售履约系统 - 核心功能实现指南

## 📋 一、已完成的 CRUD 改造

### 1. 数据库层面
✅ **OmsOrder 实体类扩展**
- 新增 14 个履约相关字段（骑手信息、门店坐标、配送状态等）
- 位置：`mall-mbg/src/main/java/org/example/mall_tiny01/mbg/model/OmsOrder.java`

✅ **数据库迁移脚本**
- SQL 文件：`sql/migration_add_fulfillment_fields.sql`
- 包含字段添加 + 索引优化

### 2. DTO 层
✅ **FulfillmentParam** - 履约参数封装
- 位置：`mall-mbg/src/main/java/org/example/mall_tiny01/dto/FulfillmentParam.java`

✅ **RiderInfo** - 骑手信息 DTO
- 位置：`mall-mbg/src/main/java/org/example/mall_tiny01/dto/RiderInfo.java`

### 3. Feign Client
✅ **OmsFeignClient** - OMS 服务接口定义
- 位置：`mall-api/src/main/java/org/example/mall_tiny01/feign/OmsFeignClient.java`
- 包含 9 个履约相关接口

### 4. Service 层
✅ **FulfillmentService 接口**
- 位置：`mall-oms/src/main/java/org/example/mall_tiny01/service/FulfillmentService.java`

✅ **FulfillmentServiceImpl 框架**
- 位置：`mall-oms/src/main/java/org/example/mall_tiny01/service/impl/FulfillmentServiceImpl.java`
- ⚠️ 核心方法留空，需要你亲自实现

### 5. Controller 层
✅ **FulfillmentController**
- 位置：`mall-oms/src/main/java/org/example/mall_tiny01/controller/FulfillmentController.java`
- 暴露 9 个 REST API 接口

---

## 🎯 二、需要你实现的核心功能（项目亮点）

### 功能 1：LBS 附近门店查询（Redis GeoHash）

**涉及方法**：
- `FulfillmentServiceImpl.queryNearbyStores()`
- `FulfillmentServiceImpl.initStoreGeoIndex()`

**实现步骤**：

```java
// 1. 初始化门店 GeoHash 索引
@Override
public void initStoreGeoIndex() {
    // 从数据库查询所有门店
    List<Store> stores = storeMapper.selectAll();
    
    // 将门店坐标加入 Redis GEO
    for (Store store : stores) {
        Point point = new Point(store.getLongitude(), store.getLatitude());
        redisTemplate.opsForGeo().add(STORE_GEO_KEY, point, store.getId());
    }
}

// 2. 查询附近门店
@Override
public List<Map<String, Object>> queryNearbyStores(Double userLat, Double userLon, Double radius) {
    // 使用 GEORADIUS 命令
    Circle circle = new Circle(new Point(userLon, userLat), new Distance(radius, Metrics.KILOMETERS));
    GeoResults geoResults = redisTemplate.opsForGeo().georadius(STORE_GEO_KEY, circle);
    
    // 解析结果
    List<Map<String, Object>> result = new ArrayList<>();
    for (GeoResult geoResult : geoResults) {
        Map<String, Object> store = new HashMap<>();
        store.put("storeId", geoResult.getContentAsString());
        store.put("distance", geoResult.getDistance().getValue());
        store.put("point", geoResult.getContent());
        result.add(store);
    }
    return result;
}
```

**面试要点**：
- Redis GEO 底层使用 GeoHash 编码
- 支持 5 种命令：GEOADD、GEODIST、GEOPOS、GEORADIUS、GEOHASH
- 时间复杂度：O(N + log M)，N 是范围内的元素数，M 是集合大小

---

### 功能 2：智能派单算法（多维度评分）

**涉及方法**：
- `FulfillmentServiceImpl.smartDispatch()`

**算法思路**：

```java
@Override
public List<RiderInfo> smartDispatch(FulfillmentParam param) {
    // 1. 查询附近 5km 内的空闲骑手
    List<RiderInfo> idleRiders = queryIdleRiders(
        param.getUserLatitude(), 
        param.getUserLongitude(), 
        5.0
    );
    
    // 2. 对每个骑手计算综合评分
    for (RiderInfo rider : idleRiders) {
        // 距离得分（40%）：越近得分越高
        double distanceScore = (1 - rider.getDistanceToUser() / 5.0) * 100;
        
        // 负载得分（30%）：当前订单越少得分越高
        double loadScore = (1 - rider.getCurrentOrderCount() / 5.0) * 100;
        
        // 评分得分（20%）：用户评分越高得分越高
        double ratingScore = rider.getRating() * 20;
        
        // 经验得分（10%）：今日完成订单越多得分越高
        double expScore = Math.min(rider.getTodayCompletedOrders(), 10) * 10;
        
        // 综合评分
        double totalScore = distanceScore * 0.4 + loadScore * 0.3 
                          + ratingScore * 0.2 + expScore * 0.1;
        
        rider.setScore(totalScore);
    }
    
    // 3. 按总评分排序，返回 Top 3
    return idleRiders.stream()
        .sorted((r1, r2) -> Double.compare(r2.getScore(), r1.getScore()))
        .limit(3)
        .collect(Collectors.toList());
}
```

**面试要点**：
- 为什么用多维度评分？避免单一维度导致的派单不合理
- 权重如何确定？可以通过 A/B 测试调整
- 如何保证性能？先过滤再评分，减少计算量

---

### 功能 3：Haversine 距离计算

**涉及方法**：
- `FulfillmentServiceImpl.calculateDistance()`

**实现代码**：

```java
@Override
public Double calculateDistance(Double lat1, Double lon1, Double lat2, Double lon2) {
    final int R = 6371; // 地球半径（公里）
    
    double latDistance = Math.toRadians(lat2 - lat1);
    double lonDistance = Math.toRadians(lon2 - lon1);
    
    double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
             + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
             * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
    
    double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    
    return R * c; // 返回距离（公里）
}
```

**面试要点**：
- 为什么不用欧几里得距离？地球是球体，经纬度不是平面坐标
- Haversine 公式的适用场景？短距离精度高，长距离也准确
- 有没有更高效的方案？可以用预计算的查找表

---

### 功能 4：修改 ETA（预计送达时间）

**涉及方法**：
- `FulfillmentServiceImpl.updateEstimatedDeliveryTime()`

**实现思路**：

```java
@Override
public String updateEstimatedDeliveryTime(FulfillmentParam param) {
    // 1. 查询订单
    OmsOrder order = orderMapper.selectByPrimaryKey(param.getOrderId());
    if (order == null) {
        throw new RuntimeException("订单不存在");
    }
    
    // 2. 计算新的预计送达时间
    Date newETA = new Date(System.currentTimeMillis() + param.getEstimatedMinutes() * 60 * 1000);
    
    // 3. 更新数据库
    order.setEstimatedDeliveryTime(newETA);
    order.setExceptionReason(param.getExceptionReason());
    orderMapper.updateByPrimaryKeySelective(order);
    
    // 4. 通知用户（短信/推送）
    sendNotification(order.getMemberId(), "您的订单预计送达时间已更新为：" + newETA);
    
    return "ETA 修改成功";
}
```

---

### 功能 5：异常上报与自动处置

**涉及方法**：
- `FulfillmentServiceImpl.reportException()`

**实现思路**：

```java
@Override
public String reportException(FulfillmentParam param) {
    // 1. 更新订单异常原因
    OmsOrder order = new OmsOrder();
    order.setId(param.getOrderId());
    order.setExceptionReason(param.getExceptionReason());
    orderMapper.updateByPrimaryKeySelective(order);
    
    // 2. 根据异常类型自动处置
    String reason = param.getExceptionReason();
    if (reason.contains("延迟")) {
        // 重新计算 ETA，通知用户
        updateEstimatedDeliveryTime(param);
    } else if (reason.contains("取消")) {
        // 触发退款流程
        triggerRefund(param.getOrderId());
    } else {
        // 转人工处理
        escalateToHuman(param.getOrderId());
    }
    
    // 3. 调用 AI Agent 辅助决策（可选）
    // String agentSuggestion = mallAgent.analyzeException(param);
    
    return "异常上报成功";
}
```

---

## 🚀 三、实现顺序建议

### 第 1 步：执行数据库迁移
```bash
mysql -u root -p < sql/migration_add_fulfillment_fields.sql
```

### 第 2 步：实现 Haversine 距离计算（最简单）
- 文件：`FulfillmentServiceImpl.calculateDistance()`
- 预计耗时：10 分钟

### 第 3 步：实现 LBS 附近门店查询（Redis GEO）
- 文件：`FulfillmentServiceImpl.queryNearbyStores()` + `initStoreGeoIndex()`
- 预计耗时：1 小时
- 需要先准备门店数据

### 第 4 步：实现智能派单算法（核心亮点）
- 文件：`FulfillmentServiceImpl.smartDispatch()`
- 预计耗时：2 小时
- 需要模拟骑手数据

### 第 5 步：实现其他 CRUD 方法
- 修改 ETA、分配骑手、更新状态等
- 预计耗时：1 小时

### 第 6 步：编写单元测试
- 测试派单算法、距离计算等
- 预计耗时：1 小时

---

## 💡 四、面试话术模板

### 问题 1：你的项目和普通电商有什么区别？

**回答**：
> "我的项目不是传统电商，而是类似美团闪购的即时零售履约系统。
> 
> 核心差异点在于：
> 1. **LBS 空间匹配**：基于 Redis GeoHash 实现附近门店查询和骑手调度
> 2. **智能派单算法**：多维度评分（距离 40% + 负载 30% + 评分 20% + 经验 10%）
> 3. **实时履约追踪**：骑手位置实时更新，动态 ETA 计算
> 4. **AI 异常处置**：Agent 自主调用工具处理延迟、取消等异常
> 
> 技术栈上除了微服务、分布式事务，还增加了 Redis GEO、RabbitMQ 延迟队列、LangChain4j Agent 等技术。"

---

### 问题 2：智能派单算法是怎么设计的？

**回答**：
> "我设计了一个多维度评分算法，主要考虑 4 个维度：
> 
> 1. **距离权重（40%）**：骑手距离用户越近，得分越高
> 2. **负载权重（30%）**：骑手当前订单越少，得分越高
> 3. **评分权重（20%）**：用户评价越高的骑手，得分越高
> 4. **经验权重（10%）**：今日完成订单越多的骑手，得分越高
> 
> 具体实现时，先通过 Redis GEO 过滤出 5km 内的空闲骑手，然后对每个骑手计算综合评分，最后按评分排序返回 Top 3 推荐骑手。
> 
> 这样设计的好处是避免了单一维度导致的派单不合理，比如只按距离派单会导致某些骑手累死，某些骑手闲死。"

---

### 问题 3：Redis GEO 的底层原理是什么？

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

## 📚 五、参考资料

1. Redis GEO 命令文档：https://redis.io/commands/georadius
2. Haversine 公式详解：https://en.wikipedia.org/wiki/Haversine_formula
3. LangChain4j Function Calling：https://docs.langchain4j.dev/tutorials/tools
4. RabbitMQ 延迟队列：https://www.rabbitmq.com/blog/2015/04/16/scheduling-messages-with-rabbitmq

---

## ✅ 六、检查清单

实现完成后，确保你能回答以下问题：

- [ ] 能手写 Haversine 距离计算公式
- [ ] 能说清楚 Redis GEO 的底层原理
- [ ] 能解释智能派单算法的权重设计
- [ ] 能画出订单履约的状态流转图
- [ ] 能演示如何通过 Swagger 测试接口
- [ ] 能说出至少 3 个性能优化点
- [ ] 能讲清楚 AI Agent 在履约中的作用

---

**祝你实现顺利！有任何问题随时问我。** 🚀
