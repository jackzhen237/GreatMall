package org.example.mall_tiny01.service.impl;

import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.RiderDispatchMessage;
import org.example.mall_tiny01.dto.RiderInfo;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMapper;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.service.DispatchService;
import org.example.mall_tiny01.service.FulfillmentService;
import org.example.mall_tiny01.service.OrderMessageService;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * AI三级递进调度实现
 *
 * Redis 结构:
 *   dispatch:ctx:{orderId} = Hash {
 *     level, radius, attempted, rejected, createdAt, levelStartedAt
 *   }
 */
@Slf4j
@Service
public class DispatchServiceImpl implements DispatchService {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private OmsOrderMapper orderMapper;

    @Autowired
    private FulfillmentService fulfillmentService;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private OrderMessageService orderMessageService;

    private static final String CTX_PREFIX = "dispatch:ctx:";
    private static final int LEVEL1_TIMEOUT = 30;  // 秒
    private static final int LEVEL2_TIMEOUT = 60;  // 从 level1 开始累计
    private static final int LEVEL3_TIMEOUT = 360; // 6分钟
    private static final double LEVEL1_RADIUS = 3.0;
    private static final double LEVEL2_RADIUS = 5.0;
    private static final double LEVEL3_RADIUS = 10.0;

    @Override
    public void startDispatch(Long orderId, double userLat, double userLng) {
        String key = CTX_PREFIX + orderId;
        redisTemplate.opsForHash().put(key, "level", "1");
        redisTemplate.opsForHash().put(key, "radius", String.valueOf(LEVEL1_RADIUS));
        redisTemplate.opsForHash().put(key, "attempted", "");
        redisTemplate.opsForHash().put(key, "rejected", "");
        redisTemplate.opsForHash().put(key, "createdAt", String.valueOf(System.currentTimeMillis()));
        redisTemplate.opsForHash().put(key, "levelStartedAt", String.valueOf(System.currentTimeMillis()));
        redisTemplate.opsForHash().put(key, "userLat", String.valueOf(userLat));
        redisTemplate.opsForHash().put(key, "userLng", String.valueOf(userLng));
        redisTemplate.expire(key, 1, TimeUnit.HOURS);
        log.info("调度启动 - orderId: {}, level: 1, radius: {}km, 用户坐标: lat={}, lng={}",
                orderId, LEVEL1_RADIUS, userLat, userLng);
    }

    @Override
    public void recordReject(Long orderId, Long riderId) {
        String key = CTX_PREFIX + orderId;
        appendToList(key, "rejected", riderId);
    }

    @Override
    public void recordAccept(Long orderId, Long riderId) {
        String key = CTX_PREFIX + orderId;
        redisTemplate.opsForHash().put(key, "acceptedBy", riderId.toString());
        log.info("订单 {} 已被骑手 {} 接受，调度结束", orderId, riderId);
    }

    @Override
    public Map<Object, Object> getDispatchContext(Long orderId) {
        return redisTemplate.opsForHash().entries(CTX_PREFIX + orderId);
    }

    @Override
    public void tick() {
        // 扫描所有调度中的订单（查找 schedule 相关的 key）
        Set<String> keys = redisTemplate.keys(CTX_PREFIX + "*");
        if (keys == null || keys.isEmpty()) return;

        for (String key : keys) {
            Long orderId = Long.parseLong(key.replace(CTX_PREFIX, ""));
            try {
                processTick(orderId);
            } catch (Exception e) {
                log.error("调度tick失败 - orderId: {}", orderId, e);
            }
        }
    }

    // ========== 核心调度逻辑 ==========

    private void processTick(Long orderId) {
        Map<Object, Object> raw = redisTemplate.opsForHash().entries(CTX_PREFIX + orderId);
        if (raw.isEmpty()) return;

        int level = Integer.parseInt(raw.getOrDefault("level", "1").toString());
        String acceptedBy = raw.getOrDefault("acceptedBy", "").toString();
        if (!acceptedBy.isEmpty()) return; // 已被接受

        long now = System.currentTimeMillis();
        long levelStarted = Long.parseLong(raw.getOrDefault("levelStartedAt", "0").toString());

        switch (level) {
            case 1:
                processLevel1(orderId, raw, now, levelStarted);
                break;
            case 2:
                processLevel2(orderId, raw, now, levelStarted);
                break;
            case 3:
                processLevel3(orderId, raw, now, levelStarted);
                break;
        }
    }

    private void processLevel1(Long orderId, Map<Object, Object> ctx, long now, long levelStarted) {
        // 检查是否超时升级
        long elapsed = (now - levelStarted) / 1000;
        if (elapsed > LEVEL1_TIMEOUT) {
            advanceToLevel2(orderId, ctx);
            return;
        }

        // 如果还没有尝试过，执行首次派单
        String attempted = ctx.getOrDefault("attempted", "").toString();
        if (attempted.isEmpty()) {
            dispatchTop1(orderId, LEVEL1_RADIUS);
        }
    }

    private void processLevel2(Long orderId, Map<Object, Object> ctx, long now, long levelStarted) {
        long elapsed = (now - levelStarted) / 1000;
        if (elapsed > (LEVEL2_TIMEOUT - LEVEL1_TIMEOUT)) {
            advanceToLevel3(orderId, ctx);
            return;
        }

        // Level 2: 推给 Top3（排除已拒绝的）
        String attempted = ctx.getOrDefault("attempted", "").toString();
        String[] parts = attempted.split(",");
        if (parts.length < 3) {
            dispatchTop3(orderId, LEVEL2_RADIUS);
        }
    }

    private void processLevel3(Long orderId, Map<Object, Object> ctx, long now, long levelStarted) {
        long elapsed = (now - levelStarted) / 1000;
        if (elapsed > (LEVEL3_TIMEOUT - LEVEL2_TIMEOUT)) {
            log.warn("订单 {} 调度超时，需人工介入", orderId);
            redisTemplate.opsForHash().put(CTX_PREFIX + orderId, "needHuman", "1");
        }
        // Level 3 不做主动派单，抢单大厅可见即可
    }

    // ========== 派单执行 ==========

    private void dispatchTop1(Long orderId, double radius) {
        List<RiderInfo> riders = findRiders(orderId, radius, 1);
        if (riders.isEmpty()) {
            log.info("Level1 无可用骑手，直接升级 Level2 - orderId: {}", orderId);
            advanceToLevel2(orderId, Collections.emptyMap());
            return;
        }
        assignRider(orderId, riders.get(0));
    }

    private void dispatchTop3(Long orderId, double radius) {
        List<RiderInfo> riders = findRiders(orderId, radius, 3);
        if (riders.isEmpty()) {
            log.info("Level2 无可用骑手，直接升级 Level3 - orderId: {}", orderId);
            advanceToLevel3(orderId, Collections.emptyMap());
            return;
        }
        for (RiderInfo rider : riders) {
            assignRider(orderId, rider);
        }
    }

    private List<RiderInfo> findRiders(Long orderId, double radius, int count) {
        OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
        if (order == null) return Collections.emptyList();

        List<Long> blocked = getBlockedRiderIds(orderId);

        // 从调度上下文读取真实的配送坐标（startDispatch 写入）
        double userLat = 31.2304, userLng = 121.4737;
        Map<Object, Object> ctx = redisTemplate.opsForHash().entries(CTX_PREFIX + orderId);
        if (ctx.containsKey("userLat") && ctx.containsKey("userLng")) {
            userLat = Double.parseDouble(ctx.get("userLat").toString());
            userLng = Double.parseDouble(ctx.get("userLng").toString());
            log.info("订单 {} 使用用户坐标: lat={}, lng={}", orderId, userLat, userLng);
        } else {
            log.warn("订单 {} 调度上下文无用户坐标，回退至默认坐标: lat={}, lng={}", orderId, userLat, userLng);
        }

        FulfillmentParam param = new FulfillmentParam();
        param.setOrderId(orderId);
        param.setUserLatitude(userLat);
        param.setUserLongitude(userLng);
        param.setRadius(radius);

        List<RiderInfo> candidates = fulfillmentService.smartDispatch(param);
        // 过滤掉已尝试/已拒绝的骑手
        candidates = candidates.stream()
                .filter(r -> !blocked.contains(r.getRiderId()))
                .limit(count)
                .collect(Collectors.toList());

        return candidates;
    }

    private void assignRider(Long orderId, RiderInfo rider) {
        Long riderId = rider.getRiderId();
        int rows = orderMapper.grabOrder(orderId, riderId);
        if (rows > 0) {
            recordAccept(orderId, riderId); // 停止调度器继续推进
            appendToList(CTX_PREFIX + orderId, "attempted", riderId);
            log.info("AI派单成功 - orderId: {}, riderId: {}", orderId, riderId);

            // ① 本地消息表（与后续动作解耦，防丢失）
            RiderDispatchMessage msg = buildDispatchMessage(orderId, rider);
            String msgJson = JSON.toJSONString(msg);
            Long messageId = orderMessageService.createMessage(orderId, "RIDER_DISPATCH", msgJson);
            msg.setMessageId(messageId);

            // ② 发送 RabbitMQ 通知骑手
            try {
                rabbitTemplate.convertAndSend(
                        RabbitMQConfig.ORDER_EXCHANGE,
                        RabbitMQConfig.RIDER_DISPATCH_ROUTING_KEY,
                        JSON.toJSONString(msg));
                orderMessageService.updateToSent(messageId);
                log.info("骑手派单消息已发送 - orderId: {}, riderId: {}, messageId: {}",
                        orderId, riderId, messageId);
            } catch (Exception e) {
                // MQ发送失败 → 不抛异常，补偿调度器会重试本地消息表中状态为待发送的记录
                log.error("骑手派单消息发送失败 - orderId: {}, messageId: {}", orderId, messageId, e);
            }
        } else {
            log.info("派单失败(订单已被抢) - orderId: {}, riderId: {}", orderId, riderId);
        }
    }

    private RiderDispatchMessage buildDispatchMessage(Long orderId, RiderInfo rider) {
        OmsOrder order = orderMapper.selectByPrimaryKey(orderId);
        Map<Object, Object> ctx = getDispatchContext(orderId);

        RiderDispatchMessage msg = new RiderDispatchMessage();
        msg.setOrderId(orderId);
        msg.setOrderSn(order != null ? order.getOrderSn() : "");
        msg.setRiderId(rider.getRiderId());
        msg.setPickupAddress(order != null ? order.getReceiverProvince() + order.getReceiverCity() : "");
        msg.setDropAddress(order != null ? order.getReceiverDetailAddress() : "");
        msg.setEstimatedIncome(order != null ? order.getPayAmount() : null);
        msg.setExpireSeconds(30);
        msg.setDispatchLevel(ctx.containsKey("level")
                ? Integer.parseInt(ctx.get("level").toString()) : 1);
        return msg;
    }

    // ========== 辅助方法 ==========

    private void advanceToLevel2(Long orderId, Map<Object, Object> ctx) {
        String key = CTX_PREFIX + orderId;
        redisTemplate.opsForHash().put(key, "level", "2");
        redisTemplate.opsForHash().put(key, "radius", String.valueOf(LEVEL2_RADIUS));
        redisTemplate.opsForHash().put(key, "levelStartedAt", String.valueOf(System.currentTimeMillis()));
        log.info("调度升级 → Level 2 (扩半径至{}km) - orderId: {}", LEVEL2_RADIUS, orderId);
    }

    private void advanceToLevel3(Long orderId, Map<Object, Object> ctx) {
        String key = CTX_PREFIX + orderId;
        redisTemplate.opsForHash().put(key, "level", "3");
        redisTemplate.opsForHash().put(key, "radius", String.valueOf(LEVEL3_RADIUS));
        redisTemplate.opsForHash().put(key, "levelStartedAt", String.valueOf(System.currentTimeMillis()));
        log.info("调度降级 → Level 3 (抢单大厅) - orderId: {}", LEVEL3_RADIUS, orderId);
    }

    private List<Long> getBlockedRiderIds(Long orderId) {
        String key = CTX_PREFIX + orderId;
        Object attemptedObj = redisTemplate.opsForHash().get(key, "attempted");
        Object rejectedObj = redisTemplate.opsForHash().get(key, "rejected");
        Set<Long> blocked = new HashSet<>();
        if (attemptedObj != null) {
            for (String s : attemptedObj.toString().split(",")) {
                if (!s.isEmpty()) blocked.add(Long.parseLong(s.trim()));
            }
        }
        if (rejectedObj != null) {
            for (String s : rejectedObj.toString().split(",")) {
                if (!s.isEmpty()) blocked.add(Long.parseLong(s.trim()));
            }
        }
        return new ArrayList<>(blocked);
    }

    private void appendToList(String key, String field, Long value) {
        Object existing = redisTemplate.opsForHash().get(key, field);
        String newValue = (existing != null && !existing.toString().isEmpty())
                ? existing + "," + value
                : value.toString();
        redisTemplate.opsForHash().put(key, field, newValue);
    }
}
