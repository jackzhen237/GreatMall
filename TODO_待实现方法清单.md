# 项目待实现方法清单

本文档汇总了 mall_tiny01 项目中所有待实现（TODO）的方法，按模块分类整理。

---

## 一、mall-oms（订单管理服务）

### 1.1 FulfillmentService（履约服务）

| 序号 | 方法 | 文件路径 | 状态 | 说明 |
|:---:|------|----------|:---:|------|
| 1 | 发送通知 | `mall-oms/src/main/java/org/example/mall_tiny01/service/impl/FulfillmentServiceImpl.java:123` | TODO | 订单创建成功后发送通知给用户 |
| 2 | 分配骑手逻辑 | `mall-oms/src/main/java/org/example/mall_tiny01/service/impl/FulfillmentServiceImpl.java:141` | TODO | 根据订单信息分配骑手 |
| 3 | 更新配送状态逻辑 | `mall-oms/src/main/java/org/example/mall_tiny01/service/impl/FulfillmentServiceImpl.java:155` | TODO | 更新订单配送状态 |
| 4 | 异常上报逻辑 | `mall-oms/src/main/java/org/example/mall_tiny01/service/impl/FulfillmentServiceImpl.java:321` | TODO | 处理配送异常情况 |
| 5 | 附近门店查询 | `mall-oms/src/main/java/org/example/mall_tiny01/service/impl/FulfillmentServiceImpl.java:368` | TODO | 使用 Redis GEO 实现附近门店查询 |
| 6 | 多维度评分算法 | `mall-oms/src/main/java/org/example/mall_tiny01/service/FulfillmentService.java:57` | TODO | 骑手/门店评分算法 |
| 7 | Haversine 距离计算 | `mall-oms/src/main/java/org/example/mall_tiny01/service/FulfillmentService.java:78` | TODO | 计算两点间距离 |
| 8 | Redis GEO 附近门店 | `mall-oms/src/main/java/org/example/mall_tiny01/service/FulfillmentService.java:90` | TODO | GEO 命令实现 |
| 9 | 初始化门店 GEO 索引 | `mall-oms/src/main/java/org/example/mall_tiny01/service/FulfillmentService.java:103` | TODO | 系统启动时初始化 |

---

## 二、mall-pms（商品管理服务）

### 2.1 StoreService（门店服务）

| 序号 | 方法 | 文件路径 | 状态 | 说明 |
|:---:|------|----------|:---:|------|
| 1 | 附近门店查询 | `mall-pms/src/main/java/org/example/mall_tiny01/service/StoreService.java:52` | TODO | 使用 Redis GEO 命令实现 |
| 2 | 初始化门店 GEO 索引 | `mall-pms/src/main/java/org/example/mall_tiny01/service/StoreService.java:63` | TODO | 系统启动时调用 |
| 3 | 门店库存查询 | `mall-pms/src/main/java/org/example/mall_tiny01/service/StoreService.java:76` | TODO | 查询门店维度商品库存 |
| 4 | 门店库存扣减 | `mall-pms/src/main/java/org/example/mall_tiny01/service/StoreService.java:86` | TODO | 扣减门店维度商品库存 |

### 2.2 StoreServiceImpl（门店服务实现）

| 序号 | 方法 | 文件路径 | 状态 | 说明 |
|:---:|------|----------|:---:|------|
| 1 | getStoreProductStock | `mall-pms/src/main/java/org/example/mall_tiny01/service/impl/StoreServiceImpl.java:233` | TODO | 查询门店商品库存 |
| 2 | reduceStoreProductStock | `mall-pms/src/main/java/org/example/mall_tiny01/service/impl/StoreServiceImpl.java:240` | TODO | 扣减门店商品库存 |

---

## 三、mall-ums（用户管理服务）

### 3.1 RiderService（骑手服务）

| 序号 | 方法 | 文件路径 | 状态 | 说明 |
|:---:|------|----------|:---:|------|
| 1 | Redis GEO 更新骑手坐标 | `mall-ums/src/main/java/org/example/mall_tiny01/service/RiderService.java:44` | TODO | 实时更新骑手位置 |
| 2 | Redis GEO 查询空闲骑手 | `mall-ums/src/main/java/org/example/mall_tiny01/service/RiderService.java:55` | TODO | 查询范围内空闲骑手 |
| 3 | 更新骑手统计信息 | `mall-ums/src/main/java/org/example/mall_tiny01/service/RiderService.java:84` | TODO | 更新订单数、配送时长等 |
| 4 | 初始化骑手 GEO 索引 | `mall-ums/src/main/java/org/example/mall_tiny01/service/RiderService.java:94` | TODO | 系统启动时调用 |

### 3.2 RiderServiceImpl（骑手服务实现）

| 序号 | 方法 | 文件路径 | 状态 | 说明 |
|:---:|------|----------|:---:|------|
| 1 | 注册骑手 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:41` | TODO | 骑手注册逻辑 |
| 2 | 更新骑手 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:54` | TODO | 更新骑手信息 |
| 3 | 查询骑手详情 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:65` | TODO | 查询骑手详情 |
| 4 | 更新骑手位置 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:77` | TODO | Redis GEO 实时更新 |
| 5 | 查询附近空闲骑手 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:97` | TODO | Redis GEO 查询 |
| 6 | 更新骑手状态 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:122` | TODO | 在线/离线状态 |
| 7 | 更新骑手订单数 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:133` | TODO | 更新今日完成订单数 |
| 8 | 完成订单 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:144` | TODO | 骑手完成配送 |
| 9 | 初始化骑手位置索引 | `mall-ums/src/main/java/org/example/mall_tiny01/service/impl/RiderServiceImpl.java:158` | TODO | 系统启动时调用 |

---

## 四、mall-ai（AI 服务）

### 4.1 MCPTools（MCP 工具类）

| 序号 | 方法 | 文件路径 | 状态 | 说明 |
|:---:|------|----------|:---:|------|
| 1 | 发送安抚短信 | `mall-ai/src/main/java/org/example/mallai/tools/MCPTools.java:269` | TODO | 调用短信服务发送安抚短信 |

---

## 五、待实现功能分类汇总

### 5.1 Redis GEO 相关（核心亮点）

| 功能 | 所属模块 | 优先级 |
|------|----------|:---:|
| 骑手位置实时更新 | mall-ums | 高 |
| 附近空闲骑手查询 | mall-ums | 高 |
| 骑手位置索引初始化 | mall-ums | 中 |
| 附近门店查询 | mall-pms/mall-oms | 高 |
| 门店位置索引初始化 | mall-pms/mall-oms | 中 |

### 5.2 门店库存管理

| 功能 | 所属模块 | 优先级 |
|------|----------|:---:|
| 门店库存查询 | mall-pms | 高 |
| 门店库存扣减 | mall-pms | 高 |

### 5.3 骑手管理

| 功能 | 所属模块 | 优先级 |
|------|----------|:---:|
| 骑手注册/更新/查询 | mall-ums | 高 |
| 骑手状态管理 | mall-ums | 中 |
| 骑手订单统计 | mall-ums | 中 |

### 5.4 履约服务

| 功能 | 所属模块 | 优先级 |
|------|----------|:---:|
| 骑手分配 | mall-oms | 高 |
| 配送状态更新 | mall-oms | 高 |
| 异常上报 | mall-oms | 中 |
| 通知服务 | mall-oms | 中 |

---

## 六、实现建议

### 6.1 技术选型

| 功能 | 推荐技术 | 说明 |
|------|----------|------|
| 地理位置查询 | Redis GEO | GEORADIUS/GEOPOS 命令 |
| 库存扣减 | Redis + MySQL | Redis 预扣减 + MySQL 最终一致性 |
| 骑手位置更新 | Redis GEO | GEOADD 实时更新 |
| 通知服务 | RabbitMQ | 异步通知解耦 |

### 6.2 实现顺序建议

1. **第一阶段**：核心功能（Redis GEO、库存管理）
2. **第二阶段**：骑手管理（注册、状态、统计）
3. **第三阶段**：履约服务（分配、通知、异常处理）
4. **第四阶段**：AI 集成（智能调度、异常处理）