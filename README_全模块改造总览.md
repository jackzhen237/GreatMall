# 即时零售履约系统 - 全模块改造总览

## 📊 改造进度

| 模块 | 状态 | 核心功能 | 实现指南 |
|------|------|---------|---------|
| **OMS（订单服务）** | ✅ 已完成 | 履约管理、智能派单、ETA 修改 | `mall-oms/README_核心功能实现指南.md` |
| **PMS（商品服务）** | ✅ 已完成 | 门店管理、LBS 查询、门店库存 | `mall-pms/README_核心功能实现指南.md` |
| **UMS（用户服务）** | 🔄 进行中 | 骑手管理、地址簿（带经纬度） | 待创建 |
| **SMS（营销服务）** | ⏳ 待开始 | 配送券、限时达活动 | 待创建 |
| **AI 模块** | ⏳ 待开始 | 履约 Agent Function Calling | 待创建 |

---

## 🎯 各模块核心功能清单

### 1. OMS（订单服务）- 已完成 ✅

**新增文件**：
- DTO: `FulfillmentParam.java`, `RiderInfo.java`
- Service: `FulfillmentService.java`, `FulfillmentServiceImpl.java`
- Controller: `FulfillmentController.java`
- Feign: `OmsFeignClient.java`
- SQL: `sql/migration_add_fulfillment_fields.sql`

**核心功能**（需你实现）：
1. ⭐⭐⭐ LBS 附近门店查询（Redis GeoHash）
2. ⭐⭐⭐ 智能派单算法（多维度评分）
3. ⭐⭐ Haversine 距离计算
4. ⭐⭐ 修改 ETA（预计送达时间）
5. ⭐⭐ 异常上报与自动处置

**面试亮点**：
- Redis GEO 底层原理
- 智能派单算法设计
- 分布式事务保证数据一致性

---

### 2. PMS（商品服务）- 已完成 ✅

**新增文件**：
- DTO: `StoreInfo.java`
- Service: `StoreService.java`, `StoreServiceImpl.java`
- Controller: `StoreController.java`
- SQL: `sql/migration_pms_store.sql`

**核心功能**（需你实现）：
1. ⭐⭐⭐ LBS 附近门店查询（Redis GeoHash）
2. ⭐⭐⭐ 门店维度库存管理
3. ⭐⭐ 门店 CRUD

**面试亮点**：
- 门店库存 vs 传统电商库存的区别
- Redis GEO 性能优化
- 分布式锁防止超卖

---

### 3. UMS（用户服务）- 进行中 🔄

**需要新增的文件**：
- DTO: `RiderDTO.java` ✅ 已创建
- Service: `RiderService.java`, `RiderServiceImpl.java`
- Controller: `RiderController.java`
- SQL: `sql/migration_ums_rider.sql`

**核心功能**（需你实现）：
1. ⭐⭐⭐ 骑手位置实时追踪（Redis GEO）
2. ⭐⭐ 骑手状态管理（空闲/忙碌）
3. ⭐⭐ 骑手绩效统计
4. ⭐ 用户地址簿（带经纬度）

**实现思路**：
```java
// 骑手位置实时更新
public void updateRiderLocation(Long riderId, Double latitude, Double longitude) {
    Point point = new Point(longitude, latitude);
    redisTemplate.opsForGeo().add(RIDER_LOCATION_KEY, point, riderId.toString());
    
    // 同时更新骑手状态为"忙碌"
    riderMapper.updateStatus(riderId, 0); // 0-忙碌
}

// 查询空闲骑手
public List<RiderInfo> queryIdleRiders(Double userLat, Double userLon, Double radius) {
    Circle circle = new Circle(new Point(userLon, userLat), new Distance(radius, Metrics.KILOMETERS));
    GeoResults geoResults = redisTemplate.opsForGeo().georadius(RIDER_LOCATION_KEY, circle);
    
    // 过滤出空闲骑手，按距离排序
    // ...
}
```

**数据库表设计**：
```sql
CREATE TABLE ums_rider (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    rider_name VARCHAR(64) NOT NULL COMMENT '骑手姓名',
    rider_phone VARCHAR(20) NOT NULL UNIQUE COMMENT '手机号',
    id_card VARCHAR(18) COMMENT '身份证号',
    rider_type INT DEFAULT 1 COMMENT '骑手类型：1-专职，2-兼职',
    
    -- 位置信息
    latitude DOUBLE COMMENT '当前纬度',
    longitude DOUBLE COMMENT '当前经度',
    
    -- 状态信息
    is_idle INT DEFAULT 1 COMMENT '是否空闲：0-忙碌，1-空闲',
    current_order_count INT DEFAULT 0 COMMENT '当前订单数',
    today_completed_orders INT DEFAULT 0 COMMENT '今日完成订单数',
    
    -- 绩效统计
    avg_delivery_minutes DOUBLE COMMENT '平均配送时长（分钟）',
    rating DOUBLE DEFAULT 5.0 COMMENT '评分（1-5分）',
    total_deliveries INT DEFAULT 0 COMMENT '累计配送单数',
    
    status INT DEFAULT 1 COMMENT '骑手状态：0-离职，1-在职，2-暂停接单',
    join_date DATE COMMENT '入职时间',
    
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    
    INDEX idx_phone (rider_phone),
    INDEX idx_status (status),
    INDEX idx_idle (is_idle)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='骑手信息表';
```

---

### 4. SMS（营销服务）- 待开始 ⏳

**需要新增的功能**：
1. ⭐⭐ 配送券管理（满减券、折扣券）
2. ⭐⭐ 限时达活动（30分钟送达承诺）
3. ⭐ 会员等级体系（影响配送费）

**数据库表设计**：
```sql
-- 配送券表
CREATE TABLE sms_delivery_coupon (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    coupon_name VARCHAR(128) NOT NULL COMMENT '券名称',
    coupon_type INT DEFAULT 1 COMMENT '券类型：1-满减券，2-折扣券',
    
    -- 优惠规则
    min_amount DECIMAL(10,2) COMMENT '满多少元可用',
    discount_amount DECIMAL(10,2) COMMENT '减免金额',
    discount_rate DECIMAL(3,2) COMMENT '折扣率（0.8=8折）',
    
    -- 使用范围
    min_distance DOUBLE DEFAULT 0 COMMENT '最小配送距离（公里）',
    max_distance DOUBLE DEFAULT 10.0 COMMENT '最大配送距离（公里）',
    
    -- 有效期
    valid_start DATETIME COMMENT '生效时间',
    valid_end DATETIME COMMENT '失效时间',
    
    stock INT DEFAULT 0 COMMENT '库存数量',
    used_count INT DEFAULT 0 COMMENT '已使用数量',
    
    status INT DEFAULT 1 COMMENT '状态：0-停用，1-启用',
    
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    
    INDEX idx_status (status),
    INDEX idx_valid_time (valid_start, valid_end)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配送券表';

-- 限时达活动表
CREATE TABLE sms_express_delivery_activity (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    activity_name VARCHAR(128) NOT NULL COMMENT '活动名称',
    
    -- 承诺时效
    promised_minutes INT DEFAULT 30 COMMENT '承诺送达时间（分钟）',
    
    -- 奖励规则
    timeout_compensation DECIMAL(10,2) COMMENT '超时赔付金额',
    timeout_coupon_id BIGINT COMMENT '超时补偿券ID',
    
    -- 适用范围
    store_ids VARCHAR(512) COMMENT '适用门店ID列表（逗号分隔）',
    
    -- 活动时间
    start_time DATETIME COMMENT '活动开始时间',
    end_time DATETIME COMMENT '活动结束时间',
    
    status INT DEFAULT 1 COMMENT '状态：0-停用，1-启用',
    
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    
    INDEX idx_status (status),
    INDEX idx_time (start_time, end_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='限时达活动表';
```

---

### 5. AI 模块 - 待开始 ⏳

**需要改造的功能**：
1. ⭐⭐⭐ 履约 Agent Function Calling
2. ⭐⭐ 异常场景自动处置
3. ⭐⭐ 智能派单辅助决策

**改造方案**：

在 `mall-ai/src/main/java/org/example/mallai/tools/MCPTools.java` 中增加履约相关工具：

```java
@Tool("查询订单状态")
public String queryOrderStatus(Long orderId) {
    Result<OmsOrder> result = omsFeignClient.getOrderDetail(orderId);
    if (result != null && result.getCode() == 200) {
        OmsOrder order = result.getData();
        return String.format("订单ID:%d, 状态:%d, 骑手:%s, 预计送达:%s",
            order.getId(),
            order.getStatus(),
            order.getRiderName(),
            order.getEstimatedDeliveryTime()
        );
    }
    return "查询失败:" + (result != null ? result.getMessage() : "未知错误");
}

@Tool("修改预计送达时间")
public String updateETA(Long orderId, int delayMinutes) {
    FulfillmentParam param = new FulfillmentParam();
    param.setOrderId(orderId);
    param.setEstimatedMinutes(delayMinutes);
    param.setExceptionReason("骑手上报延迟");
    
    Result<String> result = omsFeignClient.updateEstimatedDeliveryTime(param);
    return result != null && result.getCode() == 200 
        ? "ETA 修改成功" 
        : "修改失败:" + (result != null ? result.getMessage() : "未知错误");
}

@Tool("查询空闲骑手")
public String queryIdleRiders(double userLatitude, double userLongitude) {
    Result<List<RiderInfo>> result = omsFeignClient.queryIdleRiders(
        userLatitude, userLongitude, 5.0
    );
    
    if (result != null && result.getCode() == 200 && result.getData() != null) {
        List<RiderInfo> riders = result.getData();
        StringBuilder sb = new StringBuilder();
        sb.append("找到 ").append(riders.size()).append(" 名空闲骑手:\n");
        for (RiderInfo rider : riders) {
            sb.append(String.format("- 骑手:%s, 距离:%.2fkm, 评分:%.1f\n",
                rider.getRiderName(),
                rider.getDistanceToUser(),
                rider.getRating()
            ));
        }
        return sb.toString();
    }
    return "未找到空闲骑手";
}

@Tool("发送安抚短信")
public String sendSms(Long orderId, String message) {
    // TODO: 调用短信服务发送安抚短信
    log.info("发送安抚短信 - orderId: {}, message: {}", orderId, message);
    return "短信发送成功";
}
```

**Agent 场景示例**：

```
场景 1：骑手上报延迟

用户输入："骑手说还要晚 20 分钟才能送到"

Agent 自主决策流程：
1. 调用 queryOrderStatus(orderId) 查询订单状态
2. 判断延迟原因（天气、交通等）
3. 调用 updateETA(orderId, 20) 修改预计送达时间
4. 调用 sendSms(orderId, "抱歉您的订单将延迟...") 发送安抚短信
5. 返回处理结果给用户

场景 2：智能派单推荐

用户输入："订单 #12345 应该派给哪个骑手？"

Agent 自主决策流程：
1. 调用 queryOrderStatus(orderId) 获取订单位置
2. 调用 queryIdleRiders(lat, lon) 查询附近空闲骑手
3. 分析骑手负载、评分、经验等因素
4. 推荐 Top 3 骑手及理由
5. 返回派单建议
```

---

## 🚀 实现顺序建议

### 阶段 1：基础 CRUD（1-2 天）
1. ✅ OMS 订单履约字段扩展
2. ✅ PMS 门店管理 CRUD
3. 🔄 UMS 骑手管理 CRUD
4. ⏳ SMS 配送券管理 CRUD

### 阶段 2：核心亮点（3-5 天）
1. ⭐⭐⭐ LBS 附近门店查询（Redis GEO）- OMS + PMS
2. ⭐⭐⭐ 智能派单算法（多维度评分）- OMS
3. ⭐⭐⭐ 骑手位置实时追踪（Redis GEO）- UMS
4. ⭐⭐ 门店维度库存管理 - PMS

### 阶段 3：AI 增强（2-3 天）
1. ⭐⭐⭐ 履约 Agent Function Calling - AI 模块
2. ⭐⭐ 异常场景自动处置 - AI 模块
3. ⭐⭐ 智能派单辅助决策 - AI 模块

### 阶段 4：压测优化（1-2 天）
1. JMeter 压测 LBS 查询接口
2. 优化 Redis GEO 性能
3. 添加缓存策略
4. 编写压测报告

---

## 💡 面试核心竞争力

### 技术深度
- ✅ Redis GEO 底层原理（GeoHash 编码）
- ✅ 智能派单算法设计（多维度评分）
- ✅ 分布式锁 + 乐观锁防超卖
- ✅ Agent Function Calling 自主决策

### 业务理解
- ✅ 即时零售 vs 传统电商的差异
- ✅ LBS 空间匹配的业务价值
- ✅ 门店维度库存管理的必要性
- ✅ 智能派单对效率的提升

### 工程能力
- ✅ 微服务架构设计
- ✅ 分布式事务保证一致性
- ✅ 多级缓存优化性能
- ✅ 压测报告和优化过程

---

## 📝 下一步行动

1. **立即执行**：
   ```bash
   # 1. 执行数据库迁移
   mysql -u root -p < sql/migration_add_fulfillment_fields.sql
   mysql -u root -p < sql/migration_pms_store.sql
   
   # 2. 启动服务测试
   cd mall-oms && mvn spring-boot:run
   cd mall-pms && mvn spring-boot:run
   ```

2. **今天完成**：
   - [ ] 实现 OMS 的 Haversine 距离计算
   - [ ] 实现 PMS 的门店 CRUD
   - [ ] 创建 UMS 骑手表和 Service 框架

3. **本周完成**：
   - [ ] 实现 LBS 附近门店查询
   - [ ] 实现智能派单算法
   - [ ] 实现骑手位置追踪
   - [ ] 改造 AI Agent Function Calling

4. **下周完成**：
   - [ ] JMeter 压测
   - [ ] 性能优化
   - [ ] 编写技术博客
   - [ ] 准备面试话术

---

**加油！你的项目会从"烂大街的商城"变成"有竞争力的即时零售履约系统"！** 🚀
