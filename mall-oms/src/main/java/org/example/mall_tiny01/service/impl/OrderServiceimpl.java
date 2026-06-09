package org.example.mall_tiny01.service.impl;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.example.mall_tiny01.dto.*;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.feign.UmsFeignClient;
import org.example.mall_tiny01.mbg.mapper.OmsCartItemMapper;
import org.example.mall_tiny01.mbg.mapper.OmsOrderItemMapper;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMapper;
import org.example.mall_tiny01.mbg.model.*;
import com.alibaba.fastjson.JSON;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMessageMapper;
import org.example.mall_tiny01.service.CartItemService;
import org.example.mall_tiny01.service.DeliveryFeeService;
import org.example.mall_tiny01.service.DispatchService;
import org.example.mall_tiny01.service.OrderMessageService;
import org.example.mall_tiny01.service.OrderService;
import io.seata.spring.annotation.GlobalTransactional;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.example.mall_tiny01.config.CacheQueryService;
import org.example.mall_tiny01.config.ElasticsearchUtil;
import org.example.mall_tiny01.config.SnowflakeIdWorker;
import org.example.mall_tiny01.service.impl.MetricsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class OrderServiceimpl implements OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceimpl.class);

    @Autowired
    private OmsOrderMapper omsOrderMapper;

    @Autowired
    private OmsOrderItemMapper omsOrderItemMapper;

    @Autowired
    private CartItemService cartItemService;

    @Autowired
    private UmsFeignClient umsFeignClient;

    @Autowired
    private OmsCartItemMapper omsCartItemMapper;

    @Autowired
    private PmsFeignClient pmsFeignClient;

    @Autowired
    private CacheQueryService cacheService;

    @Autowired
    private ElasticsearchUtil esUtil;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private RedissonClient redissonClient; // 注入 Redisson 分布式锁客户端

    @Autowired
    private SnowflakeIdWorker snowflakeIdWorker;

    @Autowired
    private DispatchService dispatchService;

    @Autowired
    private DeliveryFeeService deliveryFeeService;

    @Autowired
    private MetricsService metricsService; // 注入监控埋点服务，用于记录下单耗时和成功率

    @Autowired
    private OrderMessageService orderMessageService; // 本地消息表服务

    @Autowired
    private RabbitTemplate rabbitTemplate; // RabbitMQ 模板，用于发送即时消息

    @Override
    public void cancelOrder(Long orderId) {
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);
        // 只有待付款(0)的订单可以被系统取消
        if (order != null && order.getStatus() == 0) {
            order.setStatus(4); // 4 表示已关闭
            order.setModifyTime(new Date());
            omsOrderMapper.updateByPrimaryKeySelective(order);
        }
    }

    @Override
    @Scheduled(cron = "0 * * * * ?")
    public void cancelTimeOutOrder() {
        log.info("开始执行定时任务：取消超时订单");

        List<OmsOrder> timeOutOrders = omsOrderMapper.selectTimeOutOrders(30);
        if (timeOutOrders != null && !timeOutOrders.isEmpty()) {
            List<Long> orderIds = new ArrayList<>();
            for (OmsOrder order : timeOutOrders) {
                orderIds.add(order.getId());
            }
            int count = omsOrderMapper.closeByIds(orderIds, "订单超时未支付，系统自动取消");
            log.info("定时任务执行完毕，共取消 {} 个超时订单", count);
        } else {
            log.info("没有超时订单需要处理");
        }
    }

    @Override
    public void cancelUserOrder(Long memberId, Long orderId) {
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);
        if (order != null && order.getMemberId().equals(memberId)) {
            // 只有待付款(0)和待发货(1)的订单可以被用户取消
            if (order.getStatus() == 0 || order.getStatus() == 1) {
                boolean wasUnpaid = order.getStatus() == 0;
                order.setStatus(4); // 4 表示已关闭
                order.setModifyTime(new Date());
                omsOrderMapper.updateByPrimaryKeySelective(order);

                // 如果是待付款订单，回滚 Redis 预扣库存
                if (wasUnpaid) {
                    rollbackRedisStockByOrder(orderId);
                }
                // 清理订单→购物车映射 Key
                stringRedisTemplate.delete("order:cart:" + orderId);
            } else {
                throw new RuntimeException("该订单状态无法取消");
            }
        } else {
            throw new RuntimeException("订单不存在或无权限");
        }
    }

    /**
     * 回滚订单对应的 Redis 预扣库存
     */
    private void rollbackRedisStockByOrder(Long orderId) {
        try {
            List<OmsOrderItem> items = omsOrderItemMapper.listByOrderId(orderId);
            if (items != null && !items.isEmpty()) {
                List<SkuStockReduceDto> reduceList = items.stream()
                        .map(item -> new SkuStockReduceDto(item.getProductSkuId(), item.getProductQuantity()))
                        .collect(Collectors.toList());
                pmsFeignClient.batchRedisRollbackStock(reduceList);
                log.info("订单 {} 取消，Redis库存已回滚，共 {} 个SKU", orderId, reduceList.size());
            }
        } catch (Exception e) {
            log.error("订单 {} Redis库存回滚失败", orderId, e);
        }
    }

    @Override
    public void confirmReceiveOrder(Long memberId, Long orderId) {
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);
        if (order != null && order.getMemberId().equals(memberId)) {
            // 只有已发货(2)的订单才能确认收货
            if (order.getStatus() == 2) {
                order.setStatus(3); // 3 表示已完成
                order.setReceiveTime(new Date());
                order.setModifyTime(new Date());
                omsOrderMapper.updateByPrimaryKeySelective(order);
            } else {
                throw new RuntimeException("该订单状态无法确认收货");
            }
        } else {
            throw new RuntimeException("订单不存在或无权限");
        }
    }

    @Override
    public void deleteOrder(Long memberId, Long orderId) {
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);
        if (order != null && order.getMemberId().equals(memberId)) {
            // 只有已完成(3)或已关闭(4)的订单才能被删除
            if (order.getStatus() == 3 || order.getStatus() == 4) {
                order.setDeleteStatus(1); // 1 表示已删除
                omsOrderMapper.updateByPrimaryKeySelective(order);
            } else {
                throw new RuntimeException("该订单状态无法删除");
            }
        } else {
            throw new RuntimeException("订单不存在或无权限");
        }
    }

    @Override
    public OmsOrderDetail getOrderDetail(Long memberId, Long orderId) {
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);
        
        if (order == null) {
            throw new RuntimeException("订单不存在");
        }
        
        if (!order.getMemberId().equals(memberId)) {
            throw new RuntimeException("无权限查看该订单");
        }
        
        OmsOrderDetail detail = new OmsOrderDetail();
        BeanUtils.copyProperties(order, detail);
        
        List<OmsOrderItem> orderItemList = omsOrderItemMapper.listByOrderId(orderId);
        detail.setOrderItemList(orderItemList);
        
        return detail;
    }

    @Override
    public ConfirmOrderResult generateConfirmOrder(Long memberId, List<Long> cartIds, Long addressId) {
        ConfirmOrderResult result = new ConfirmOrderResult();

        List<CartPromotionItem> cartPromotionItemList = cartItemService.listPromotion(memberId, cartIds);
        log.info("购物车商品数量: {}, 会员ID: {}", cartPromotionItemList != null ? cartPromotionItemList.size() : 0, memberId);
        if (cartPromotionItemList != null) {
            for (CartPromotionItem item : cartPromotionItemList) {
                log.info("商品ID: {}, 价格: {}, 数量: {}", item.getProductId(), item.getPrice(), item.getQuantity());
            }
        }
        result.setCartPromotionItemList(cartPromotionItemList);

        List<UmsMemberReceiveAddress> addressList = umsFeignClient.listAddress(memberId).getData();
        result.setMemberReceiveAddressList(addressList);

        UmsMember member = umsFeignClient.getMemberById(memberId).getData();
        if (member != null) {
            result.setMemberId(memberId);
            result.setMemberNickname(member.getNickname());
            result.setMemberIntegration(member.getIntegration() == null ? 0 : member.getIntegration());
        }

        UmsIntegrationConsumeSetting integrationConsumeSetting = umsFeignClient.getIntegrationConsumeSetting(1L).getData();
        result.setIntegrationConsumeSetting(integrationConsumeSetting);

        // 有地址就用真实地址算运费，没地址运费为 0
        UmsMemberReceiveAddress selectedAddress = null;
        if (addressId != null) {
            for (UmsMemberReceiveAddress addr : addressList) {
                if (addr.getId().equals(addressId)) {
                    selectedAddress = addr;
                    break;
                }
            }
        }
        CalcAmount calcAmount = calc(cartPromotionItemList, selectedAddress);
        result.setCalcAmount(calcAmount);

        return result;
    }
    
    private CalcAmount calc(List<CartPromotionItem> cartPromotionItemList, UmsMemberReceiveAddress address) {
        CalcAmount calcAmount = new CalcAmount();

        BigDecimal totalAmount = BigDecimal.ZERO;
        BigDecimal promotionAmount = BigDecimal.ZERO;
        double totalWeightKg = 0.0;
        boolean addressMissing = (address == null || address.getId() == null);

        // 逐商品算配送距离然后求和（总路费）
        double totalDistanceKm = 0;
        for (CartPromotionItem item : cartPromotionItemList) {
            // 配送距离不依赖价格，price 为 null 也要算
            if (!addressMissing) {
                totalDistanceKm += calcDistance(address, item.getProductId());
            }

            if (item.getPrice() == null || item.getQuantity() == null) {
                log.warn("购物车商品 {} 价格或数量为空，跳过金额计算", item.getId());
                continue;
            }
            BigDecimal itemPrice = item.getPrice().multiply(new BigDecimal(item.getQuantity()));
            totalAmount = totalAmount.add(itemPrice);

            if (item.getReduceAmount() != null) {
                promotionAmount = promotionAmount.add(item.getReduceAmount());
            }

            double weight = fetchProductWeight(item.getProductId()) * item.getQuantity();
            totalWeightKg += weight;
        }

        DeliveryFeeService.DeliveryFeeResult feeResult =
                deliveryFeeService.calculate(totalAmount, totalDistanceKm, totalWeightKg);

        BigDecimal freightAmount = addressMissing ? BigDecimal.ZERO : feeResult.getTotalFee();
        BigDecimal payAmount = totalAmount.subtract(promotionAmount).add(freightAmount);

        // 打印运费明细
        log.info("========== 运费明细 ==========");
        log.info("商品合计: ¥{}", totalAmount);
        log.info("促销优惠: -¥{}", promotionAmount);
        log.info("总配送距离: {}km, 商品总重: {}kg", String.format("%.2f", totalDistanceKm), String.format("%.2f", totalWeightKg));
        if (!addressMissing) {
            log.info("基础费: ¥{}, 距离费: ¥{}, 重量费: ¥{} → 小计: ¥{}",
                    feeResult.getBaseFee(), feeResult.getDistanceFee(), feeResult.getWeightFee(),
                    feeResult.getBaseFee().add(feeResult.getDistanceFee()).add(feeResult.getWeightFee()));
            log.info("天气系数: {} × 时段系数: {} → 配送费: ¥{}",
                    feeResult.getWeatherMultiplier(), feeResult.getTimeMultiplier(), freightAmount);
            if (feeResult.isFreeShipping()) {
                log.info("免运费: {}", feeResult.getFreeReason());
            }
        } else {
            log.info("未选地址，运费暂不计算");
        }
        log.info("应付总额: ¥{}", payAmount);
        log.info("=============================");

        calcAmount.setTotalAmount(totalAmount);
        calcAmount.setFreightAmount(freightAmount);
        calcAmount.setPromotionAmount(promotionAmount);
        calcAmount.setPayAmount(payAmount);

        calcAmount.setBaseFee(addressMissing ? BigDecimal.ZERO : feeResult.getBaseFee());
        calcAmount.setDistanceFee(addressMissing ? BigDecimal.ZERO : feeResult.getDistanceFee());
        calcAmount.setWeightFee(addressMissing ? BigDecimal.ZERO : feeResult.getWeightFee());
        calcAmount.setWeatherMultiplier(addressMissing ? BigDecimal.ONE : feeResult.getWeatherMultiplier());
        calcAmount.setTimeMultiplier(addressMissing ? BigDecimal.ONE : feeResult.getTimeMultiplier());
        calcAmount.setFreeShipping(!addressMissing && feeResult.isFreeShipping());
        calcAmount.setFreeReason(addressMissing ? "请选择收货地址后计算运费" : feeResult.getFreeReason());

        return calcAmount;
    }

    /**
     * 单商品配送距离计算。
     * 策略：GEORADIUS store:geo → 空则调 PMS 查该商品对应门店并逐店地理编码 → 重试。
     */
    private double calcDistance(UmsMemberReceiveAddress address, Long productId) {
        if (address == null || address.getId() == null) return 0;
        log.info(">>> calcDistance 被调用 - addressId: {}, productId: {}", address.getId(), productId);
        try {
            // 1. 确保地址坐标
            List<Point> points =
                    stringRedisTemplate.opsForGeo().position("addr:geo", String.valueOf(address.getId()));
            if (points == null || points.isEmpty() || points.get(0) == null) {
                log.info(">>> addr:geo 未找到 addressId={}，执行编码...", address.getId());
                geocodeAndStore(address);
                points = stringRedisTemplate.opsForGeo().position("addr:geo", String.valueOf(address.getId()));
                if (points == null || points.isEmpty() || points.get(0) == null) {
                    log.warn(">>> 编码后仍无坐标，addressId: {}", address.getId());
                    return 0;
                }
            }
            double lng = points.get(0).getX();
            double lat = points.get(0).getY();

            // 2. GEORADIUS 找该商品对应门店
            Circle circle = new Circle(new Point(lng, lat), new Distance(50, Metrics.KILOMETERS));
            GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                    stringRedisTemplate.opsForGeo().radius("store:geo", circle);
            if (results != null && !results.getContent().isEmpty()) {
                return minDistanceKm(results);
            }

            // 3. 未命中 → 调 PMS 查该商品对应门店并逐店地理编码
            log.info(">>> store:geo 未命中 productId={}，触发 PMS 逐店编码...", productId);
            pmsFeignClient.geocodeStoresByProductIds(List.of(productId));

            // 4. 重试
            results = stringRedisTemplate.opsForGeo().radius("store:geo", circle);
            if (results != null && !results.getContent().isEmpty()) {
                return minDistanceKm(results);
            }
            log.warn(">>> 编码后仍未找到门店 productId={}, addressId={}", productId, address.getId());
        } catch (Exception e) {
            log.warn(">>> 计算配送距离异常", e);
        }
        return 0;
    }

    private double minDistanceKm(GeoResults<RedisGeoCommands.GeoLocation<String>> results) {
        double km = results.getContent().stream()
                .mapToDouble(g -> g.getDistance().getValue())
                .min().orElse(0) / 1000.0;
        log.info(">>> 最近门店距离: {}km", String.format("%.2f", km));
        return km;
    }

    /** 地址编码 + 存储到 Redis addr:geo（调用高德 API，与 AddrGeocodeConsumer 一致） */
    private void geocodeAndStore(UmsMemberReceiveAddress address) {
        String text = nvl(address.getProvince()) + nvl(address.getCity())
                + nvl(address.getRegion()) + nvl(address.getDetailAddress());
        String norm = text.replaceAll("\\s+", "").trim();
        log.info(">>> geocodeAndStore 被调用 - addressId: {}, norm: {}", address.getId(), norm);
        if (norm.isEmpty()) return;
        try {
            String url = "https://restapi.amap.com/v3/geocode/geo?key=d681f73afcd8e5d895869469a54e098e"
                    + "&address=" + java.net.URLEncoder.encode(norm, java.nio.charset.StandardCharsets.UTF_8);
            RestTemplate rest = new RestTemplate();
            String resp = rest.getForObject(url, String.class);
            com.alibaba.fastjson.JSONObject root = com.alibaba.fastjson.JSON.parseObject(resp);
            if ("1".equals(root.getString("status"))) {
                com.alibaba.fastjson.JSONArray geocodes = root.getJSONArray("geocodes");
                if (geocodes != null && !geocodes.isEmpty()) {
                    String loc = geocodes.getJSONObject(0).getString("location");
                    String[] parts = loc.split(",");
                    double lng = Double.parseDouble(parts[0]);
                    double lat = Double.parseDouble(parts[1]);
                    stringRedisTemplate.opsForGeo().add("addr:geo", new Point(lng, lat), String.valueOf(address.getId()));
                    log.info("地址编码(高德) - addressId: {}, addr: {}, lng: {}, lat: {}", address.getId(), norm, lng, lat);
                    return;
                }
            }
            log.warn("高德API地址编码失败,使用fallback - addressId: {}, resp: {}", address.getId(), resp);
        } catch (Exception e) {
            log.warn("地址编码异常,使用fallback - addressId: {}, error: {}", address.getId(), e.getMessage());
        }
        // fallback：Amap失败时用武汉南湖坐标（三个大学都在附近）
        double lng = 114.38 + (Math.random() - 0.5) * 0.02;
        double lat = 30.48 + (Math.random() - 0.5) * 0.02;
        stringRedisTemplate.opsForGeo().add("addr:geo", new Point(lng, lat), String.valueOf(address.getId()));
        log.info("地址编码(fallback) - addressId: {}, lng: {}, lat: {}", address.getId(), lng, lat);
    }

    private static String nvl(String s) { return s == null ? "" : s; }

    /** 从 PmsProduct 获取单件重量（kg），失败返回 0.3 默认值 */
    private double fetchProductWeight(Long productId) {
        try {
            Result<PmsProduct> result = pmsFeignClient.getProduct(productId);
            if (result != null && result.getData() != null && result.getData().getWeight() != null) {
                return result.getData().getWeight().doubleValue();
            }
        } catch (Exception e) { /* ignore */ }
        return 0.3;
    }

    @Override
    @GlobalTransactional(rollbackFor = Exception.class)  // 开启 Seata 全局事务
    public OrderResult generateOrder(Long memberId, List<Long> cartIds, Long couponId, Long memberReceiveAddressId, Integer payType, Integer useIntegration, String orderUuid) {
        long startTime = System.currentTimeMillis(); // 记录开始时间，用于计算下单耗时

        // ==================== 步骤 0：幂等性校验（防重复提交） ====================
        // 0.1 per-user 分布式锁：同一用户串行下单，防止多 tab 并发导致购物车重复下单
        String userLockKey = "order:lock:" + memberId;
        RLock userLock = redissonClient.getLock(userLockKey);
        try {
            if (!userLock.tryLock(3, 10, TimeUnit.SECONDS)) {
                log.warn("用户下单过于频繁，memberId: {}", memberId);
                metricsService.recordOrderFailed("user_locked", System.currentTimeMillis() - startTime);
                throw new RuntimeException("您有正在处理的订单，请稍后再试");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("系统繁忙，请稍后再试");
        }

        try {
            // 0.2 UUID 级幂等性：利用 SETNX 尝试设置 Key，5 分钟过期
            String idempotentKey = "order:idempotent:" + orderUuid;
            Boolean isFirstSubmit = stringRedisTemplate.opsForValue().setIfAbsent(idempotentKey, String.valueOf(memberId), 5, TimeUnit.MINUTES);

            if (Boolean.FALSE.equals(isFirstSubmit)) {
                // 如果 Key 已存在，说明是重复请求
                log.warn("检测到重复下单请求，orderUuid: {}, memberId: {}", orderUuid, memberId);
                metricsService.recordOrderFailed("idempotent", System.currentTimeMillis() - startTime);
                throw new RuntimeException("请勿重复提交订单");
            }

            List<SkuStockReduceDto> reduceList = null;
            try {
            // ==================== 步骤 1：校验基础数据 ====================
            
            // 1.1 校验用户是否存在
            UmsMember member = umsFeignClient.getMemberById(memberId).getData();
            if (member == null) {
                throw new RuntimeException("用户不存在");
            }

            // 1.2 获取购物车商品列表（包含促销信息）
            List<CartPromotionItem> cartPromotionItemList = cartItemService.listPromotion(memberId, cartIds);
            if (cartPromotionItemList == null || cartPromotionItemList.isEmpty()) {
                throw new RuntimeException("购物车为空");
            }

            // 1.3 校验收货地址是否存在
            UmsMemberReceiveAddress address = umsFeignClient.getAddressById(memberReceiveAddressId).getData();
            if (address == null) {
                throw new RuntimeException("收货地址不存在");
            }
            
            // 1.4 计算订单金额（商品总价、运费、优惠金额等）
            CalcAmount calcAmount = calc(cartPromotionItemList, address);

            // 1.5 Redis Lua 原子预扣库存（防超卖，替代原步骤6的MySQL同步扣减）
            reduceList = new ArrayList<>();
            for (CartPromotionItem item : cartPromotionItemList) {
                Long skuId = item.getProductSkuId();
                // 兜底：如果购物车缺失 SKU ID，通过 Feign 查询产品详情获取第一个 SKU
                if (skuId == null) {
                    try {
                        var detailResult = pmsFeignClient.getProductDetail(item.getProductId());
                        if (detailResult != null && detailResult.getData() != null) {
                            var skuList = detailResult.getData().getSkuStockList();
                            if (skuList != null && !skuList.isEmpty()) {
                                skuId = skuList.get(0).getId();
                            }
                        }
                    } catch (Exception e) {
                        log.error("获取产品SKU失败，productId={}", item.getProductId(), e);
                    }
                }
                if (skuId == null) {
                    throw new RuntimeException("商品「" + item.getProductName() + "」缺少SKU信息，请重新加入购物车");
                }
                reduceList.add(new SkuStockReduceDto(skuId, item.getQuantity()));
            }
            Result<Boolean> redisResult = pmsFeignClient.batchRedisDeductStock(reduceList);
            if (redisResult == null || redisResult.getCode() != 200 || !Boolean.TRUE.equals(redisResult.getData())) {
                throw new RuntimeException("库存不足，下单失败");
            }

            // ==================== 步骤 2：组装订单主表数据 ====================
            
            OmsOrder order = new OmsOrder();
            order.setMemberId(memberId);
            order.setMemberUsername(member.getUsername());
            
            // 生成订单号（雪花算法，全局唯一且递增有序）
            String orderSn = String.valueOf(snowflakeIdWorker.nextId());
            order.setOrderSn(orderSn);
            
            order.setCreateTime(new Date());
            order.setStatus(0);          // 订单状态：0->待付款
            order.setOrderType(0);       // 订单类型：0->正常订单
            order.setSourceType(1);      // 订单来源：1->APP 订单
            order.setPayType(payType);   // 支付方式：0->支付宝，1->微信
            order.setUseIntegration(useIntegration == null ? 0 : useIntegration);  // 使用积分数量
            
            // ==================== 步骤 3：计算积分抵扣金额 ====================
            
            BigDecimal integrationAmount = BigDecimal.ZERO;
            if (useIntegration != null && useIntegration > 0) {
                // 获取积分抵扣规则（如：100 积分抵扣 1 元）
                UmsIntegrationConsumeSetting setting = umsFeignClient.getIntegrationConsumeSetting(1L).getData();
                if (setting != null && setting.getCouponStatus() == 1) {
                    // 计算可抵扣金额
                    BigDecimal perAmount = new BigDecimal(setting.getDeductionPerAmount());
                    integrationAmount = new BigDecimal(useIntegration).divide(perAmount, 2, BigDecimal.ROUND_DOWN);
                    // 抵扣金额不能超过应付金额
                    if (integrationAmount.compareTo(calcAmount.getPayAmount()) > 0) {
                        integrationAmount = calcAmount.getPayAmount();
                    }
                }
            }
            
            // 设置金额相关字段
            order.setTotalAmount(calcAmount.getTotalAmount());                  // 商品总价
            order.setPayAmount(calcAmount.getPayAmount().subtract(integrationAmount));  // 实际应付金额（减去积分抵扣）
            order.setFreightAmount(calcAmount.getFreightAmount());              // 运费
            order.setPromotionAmount(calcAmount.getPromotionAmount());          // 促销优惠金额
            order.setIntegrationAmount(integrationAmount);                      // 积分抵扣金额
            order.setCouponAmount(BigDecimal.ZERO);                             // 优惠券抵扣金额
            order.setDiscountAmount(BigDecimal.ZERO);                           // 折扣金额
            
            // 设置收货人信息
            order.setReceiverName(address.getName());
            order.setReceiverPhone(address.getPhoneNumber());
            order.setReceiverPostCode(address.getPostCode());
            order.setReceiverProvince(address.getProvince());
            order.setReceiverCity(address.getCity());
            order.setReceiverRegion(address.getRegion());
            order.setReceiverDetailAddress(address.getDetailAddress());
            
            // 设置其他默认字段
            order.setAutoConfirmDay(7);   // 7 天后自动确认收货
            order.setBillType(0);         // 票据类型：0->不开发票
            order.setConfirmStatus(0);    // 确认收货状态
            order.setDeleteStatus(0);     // 删除状态：0->未删除
            
            // ==================== 步骤 4：写入订单主表 ====================
            
            int count = omsOrderMapper.insertSelective(order);
            if (count <= 0) {
                throw new RuntimeException("订单创建失败");
            }
            
            // ==================== 步骤 5：写入订单明细表（每个商品一条记录） ====================
            
            for (CartPromotionItem cartItem : cartPromotionItemList) {
                OmsOrderItem orderItem = new OmsOrderItem();
                orderItem.setOrderId(order.getId());
                orderItem.setOrderSn(order.getOrderSn());
                
                // 商品基本信息
                orderItem.setProductId(cartItem.getProductId());
                orderItem.setProductPic(cartItem.getProductPic());
                orderItem.setProductName(cartItem.getProductName());
                orderItem.setProductBrand(cartItem.getProductBrand());
                orderItem.setProductSn(cartItem.getProductSn());
                orderItem.setProductPrice(cartItem.getPrice());
                orderItem.setProductQuantity(cartItem.getQuantity());
                
                // SKU 信息
                orderItem.setProductSkuId(cartItem.getProductSkuId());
                orderItem.setProductSkuCode(cartItem.getProductSkuCode());
                orderItem.setProductCategoryId(cartItem.getProductCategoryId());
                
                // 金额信息
                orderItem.setPromotionAmount(cartItem.getReduceAmount() != null ? cartItem.getReduceAmount() : BigDecimal.ZERO);
                orderItem.setCouponAmount(BigDecimal.ZERO);
                orderItem.setIntegrationAmount(BigDecimal.ZERO);
                // 实际支付金额 = 单价 × 数量 - 促销优惠
                BigDecimal itemPrice = cartItem.getPrice() != null ? cartItem.getPrice() : BigDecimal.ZERO;
                Integer itemQty = cartItem.getQuantity() != null ? cartItem.getQuantity() : 0;
                orderItem.setRealAmount(itemPrice.multiply(new BigDecimal(itemQty)).subtract(orderItem.getPromotionAmount()));
                
                // 赠送积分和成长值
                orderItem.setGiftIntegration(cartItem.getIntegration() != null ? cartItem.getIntegration() : 0);
                orderItem.setGiftGrowth(cartItem.getGrowth() != null ? cartItem.getGrowth() : 0);
                orderItem.setProductAttr(cartItem.getProductAttr());
                
                // 插入订单明细
                omsOrderItemMapper.insertSelective(orderItem);
            }
            
            // ==================== 步骤 6：缓存订单→购物车映射 + 配送地址ID（支付成功后用） ====================
            if (cartIds != null && !cartIds.isEmpty()) {
                String cartKey = "order:cart:" + order.getId();
                stringRedisTemplate.opsForList().rightPushAll(cartKey,
                        cartIds.stream().map(String::valueOf).collect(Collectors.toList()));
                stringRedisTemplate.expire(cartKey, 2, TimeUnit.HOURS);
            }
            // 缓存 addressId → 支付后 GEOPOS addr:geo 取坐标用
            stringRedisTemplate.opsForValue().set(
                    "order:addr:" + order.getId(), String.valueOf(memberReceiveAddressId), 2, TimeUnit.HOURS);

            // ==================== 步骤 8：组装返回结果 ====================
            // ES同步 + MQ消息 已移至支付成功后 completeOrderAfterPayment
            // 返回订单 ID、订单号、应付金额，前端用于跳转支付宝支付
            metricsService.recordOrderSuccess(System.currentTimeMillis() - startTime);

            OrderResult orderResult = new OrderResult();
            orderResult.setOrderId(order.getId());
            orderResult.setOrderSn(order.getOrderSn());
            orderResult.setPayAmount(order.getPayAmount());
            orderResult.setSubject("商城订单-" + order.getOrderSn());
            return orderResult;

            } catch (RuntimeException e) {
                // 回滚 Redis 预扣库存（Seata 回滚 MySQL，但 Redis 不受 Seata 管理）
                if (reduceList != null) {
                    try { pmsFeignClient.batchRedisRollbackStock(reduceList); } catch (Exception ignored) {}
                }
                metricsService.recordOrderFailed("stock_insufficient", System.currentTimeMillis() - startTime);
                stringRedisTemplate.delete(idempotentKey);
                throw e;
            } catch (Exception e) {
                if (reduceList != null) {
                    try { pmsFeignClient.batchRedisRollbackStock(reduceList); } catch (Exception ignored) {}
                }
                metricsService.recordOrderFailed("unknown", System.currentTimeMillis() - startTime);
                stringRedisTemplate.delete(idempotentKey);
                log.error("下单过程发生未知异常", e);
                throw new RuntimeException("下单失败，请稍后重试");
            }
        } finally {
            // 释放 per-user 分布式锁
            if (userLock.isHeldByCurrentThread()) {
                userLock.unlock();
            }
        }
    }
    
    /**
     * 同步商品数据到 ES（订单成功后更新销量）
     */
    private void syncProductToEs(Long productId) {
        try {
            // 通过 Feign 获取商品最新信息（包含更新后的销量）
            Result<PmsProduct> productResult = pmsFeignClient.getProduct(productId);
            
            if (productResult != null && productResult.getData() != null) {
                PmsProduct product = productResult.getData();
                
                // 将商品同步到 ES 索引
                // 索引名: pms_product，文档 ID: 商品 ID
                esUtil.save("pms_product", String.valueOf(productId), product);
                
                log.info("商品 {} 已同步到 ES，销量: {}", productId, product.getSale());
            } else {
                log.warn("同步商品 {} 到 ES 失败：商品不存在", productId);
            }
        } catch (Exception e) {
            log.warn("同步商品 {} 到 ES 异常(非致命): {}", productId, e.getMessage());
        }
    }

    @Override
    public PageResult<OmsOrderDetail> list(Long memberId, Integer status, Integer pageNum, Integer pageSize) {
        PageHelper.startPage(pageNum, pageSize);

        List<OmsOrder> orderList = omsOrderMapper.list(null, status, null, null, memberId, null, null);

        List<OmsOrderDetail> detailList = new ArrayList<>();
        for (OmsOrder order : orderList) {
            OmsOrderDetail detail = new OmsOrderDetail();
            BeanUtils.copyProperties(order, detail);
            
            List<OmsOrderItem> orderItemList = omsOrderItemMapper.listByOrderId(order.getId());
            detail.setOrderItemList(orderItemList);
            
            detailList.add(detail);
        }
        
        PageInfo<OmsOrder> pageInfo = new PageInfo<>(orderList);
        
        PageResult<OmsOrderDetail> pageResult = new PageResult<>();
        pageResult.setList(detailList);
        pageResult.setPageNum(pageInfo.getPageNum());
        pageResult.setPageSize(pageInfo.getPageSize());
        pageResult.setTotal(pageInfo.getTotal());
        pageResult.setTotalPage(pageInfo.getPages());
        
        return pageResult;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void paySuccess(Long orderId, Integer payType) {
        log.info("===== 收到支付成功请求: orderId={}, payType={} =====", orderId, payType);
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);

        if (order == null) {
            throw new RuntimeException("订单不存在");
        }

        if (order.getStatus() != 0) {
            throw new RuntimeException("订单状态不正确");
        }

        order.setStatus(1); // 1->待发货
        order.setPayType(payType);
        order.setPaymentTime(new Date());
        order.setModifyTime(new Date());
        omsOrderMapper.updateByPrimaryKeySelective(order);

        // 支付确认后的核心处理：删购物车 + 消息表 + 最终扣库存
        completeOrderAfterPayment(order);

        // 启动AI三级递进调度（传入用户配送坐标）
        double[] coords = resolveDeliveryCoords(orderId);
        dispatchService.startDispatch(orderId, coords[0], coords[1]);
        log.info("===== 支付流程完成: orderId={}, lat={}, lng={} =====", orderId, coords[0], coords[1]);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void paySuccessBySn(String outTradeNo, String tradeNo) {
        OmsOrder order = omsOrderMapper.selectByOrderSn(outTradeNo);

        if (order == null) {
            throw new RuntimeException("订单不存在：" + outTradeNo);
        }

        if (order.getStatus() != 0) {
            // 已支付，幂等返回（防止支付宝重复通知）
            return;
        }

        order.setStatus(1); // 1->待发货
        order.setPayType(1); // 支付宝
        order.setPaymentTime(new Date());
        order.setModifyTime(new Date());
        omsOrderMapper.updateByPrimaryKeySelective(order);

        // 支付确认后的核心处理：删购物车 + 消息表 + 最终扣库存
        completeOrderAfterPayment(order);

        // 启动AI三级递进调度（传入用户配送坐标）
        double[] coords = resolveDeliveryCoords(order.getId());
        dispatchService.startDispatch(order.getId(), coords[0], coords[1]);
    }

    /**
     * 支付成功后的核心处理（与订单状态更新在同一事务中）
     *
     * 1. 删除购物车（支付成功才清，失败保留）
     * 2. 写本地消息表（ORDER_CREATE，库存最终扣减由MQ消费者处理）
     * 3. 事务提交后发MQ（失败由补偿调度器重试）
     */
    private void completeOrderAfterPayment(OmsOrder order) {
        Long orderId = order.getId();
        Long memberId = order.getMemberId();

        // 1. 删除本次订单对应的购物车商品（MySQL 部分，受 @Transactional 保护）
        String cartKey = "order:cart:" + orderId;
        List<String> cartIdStrs = stringRedisTemplate.opsForList().range(cartKey, 0, -1);
        if (cartIdStrs != null && !cartIdStrs.isEmpty()) {
            List<Long> cartIds = cartIdStrs.stream().map(Long::parseLong).collect(Collectors.toList());
            omsCartItemMapper.deleteBatch(cartIds);
            log.info("订单 {} 支付成功，已删除购物车 {} 件商品", orderId, cartIds.size());
        }

        // 2. 构造库存扣减消息体（ORDER_CREATE → 消费者做MySQL最终扣减）
        List<OmsOrderItem> orderItems = omsOrderItemMapper.listByOrderId(orderId);
        List<SkuStockReduceDto> skuList = orderItems.stream()
                .map(item -> new SkuStockReduceDto(item.getProductSkuId(), item.getProductQuantity()))
                .collect(Collectors.toList());

        OrderCreateMessage mqMsg = new OrderCreateMessage();
        mqMsg.setOrderId(orderId);
        mqMsg.setMemberId(memberId);
        mqMsg.setUseIntegration(order.getUseIntegration());
        mqMsg.setSkuList(skuList);

        // 3. 写本地消息表（与订单状态更新在同一事务，原子）
        String msgJson = JSON.toJSONString(mqMsg);
        Long messageId = orderMessageService.createMessage(orderId, "ORDER_CREATE", msgJson);
        mqMsg.setMessageId(messageId);

        // 4. 事务提交后异步执行：清Redis cartKey + 发MQ + 同步ES（都是非MySQL操作，不参与TX回滚）
        List<Long> productIds = orderItems.stream()
                .map(OmsOrderItem::getProductId).distinct().collect(Collectors.toList());

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    // 4a. 清理 Redis 购物车映射
                    stringRedisTemplate.delete(cartKey);

                    // 4b. 获取地址坐标并存入调度上下文（GEOPOS addr:geo）
                    String addrIdStr = stringRedisTemplate.opsForValue().get("order:addr:" + orderId);
                    if (addrIdStr != null) {
                        try {
                            Long addressId = Long.parseLong(addrIdStr);
                            List<Point> points =
                                    stringRedisTemplate.opsForGeo().position("addr:geo", String.valueOf(addressId));
                            if (points != null && !points.isEmpty() && points.get(0) != null) {
                                double lng = points.get(0).getX();
                                double lat = points.get(0).getY();
                                // 写入调度上下文供 DispatchServiceImpl 使用
                                redisTemplate.opsForHash().put(
                                        "dispatch:ctx:" + orderId, "userLng", String.valueOf(lng));
                                redisTemplate.opsForHash().put(
                                        "dispatch:ctx:" + orderId, "userLat", String.valueOf(lat));
                                log.info("订单 {} 配送坐标已获取: lng={}, lat={}", orderId, lng, lat);
                            } else {
                                log.warn("订单 {} 地址 {} 暂无坐标缓存，等待Agent编码", orderId, addressId);
                            }
                        } catch (Exception e) {
                            log.warn("订单 {} 获取配送坐标失败", orderId, e);
                        }
                    }

                    // 4c. 发送 ORDER_CREATE MQ（库存最终扣减由消费者处理）
                    try {
                        rabbitTemplate.convertAndSend(
                                RabbitMQConfig.ORDER_EXCHANGE,
                                RabbitMQConfig.ORDER_CREATE_ROUTING_KEY,
                                JSON.toJSONString(mqMsg));
                        orderMessageService.updateToSent(messageId);
                        log.info("支付后ORDER_CREATE消息已发送 - orderId: {}", orderId);
                    } catch (Exception e) {
                        log.error("支付后MQ发送失败，补偿将重试 - orderId: {}, messageId: {}", orderId, messageId, e);
                    }

                    // 4c. ES 商品数据同步（支付成功后更新销量等）
                    for (Long productId : productIds) {
                        try {
                            cacheService.invalidate("pms:product:" + productId);
                            syncProductToEs(productId);
                        } catch (Exception e) {
                            log.error("订单 {} 商品 {} ES同步失败", orderId, productId, e);
                        }
                    }
                }
            });
        }
    }

    /**
     * 从 Redis GEO 解析用户收货地址坐标
     * @return [lat, lng]，若无坐标缓存则返回默认上海坐标
     */
    private double[] resolveDeliveryCoords(Long orderId) {
        double lat = 31.2304, lng = 121.4737;
        try {
            String addrIdStr = stringRedisTemplate.opsForValue().get("order:addr:" + orderId);
            if (addrIdStr != null) {
                Long addressId = Long.parseLong(addrIdStr);
                List<Point> points = stringRedisTemplate.opsForGeo().position("addr:geo", String.valueOf(addressId));
                if (points != null && !points.isEmpty() && points.get(0) != null) {
                    lng = points.get(0).getX();
                    lat = points.get(0).getY();
                    log.info("订单 {} 配送坐标已解析: lat={}, lng={}", orderId, lat, lng);
                } else {
                    log.warn("订单 {} 地址 {} 暂无 GEO 坐标缓存，使用默认坐标: lat={}, lng={}",
                            orderId, addressId, lat, lng);
                }
            } else {
                log.warn("订单 {} 无 addressId 缓存，使用默认坐标: lat={}, lng={}", orderId, lat, lng);
            }
        } catch (Exception e) {
            log.warn("订单 {} 解析配送坐标失败，使用默认坐标: lat={}, lng={}", orderId, lat, lng, e);
        }
        return new double[]{lat, lng};
    }
}