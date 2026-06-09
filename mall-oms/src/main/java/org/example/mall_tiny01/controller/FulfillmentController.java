package org.example.mall_tiny01.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.example.mall_tiny01.config.RabbitMQConfig;
import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.RiderInfo;
import org.example.mall_tiny01.mbg.mapper.OmsOrderMapper;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.service.DispatchService;
import org.example.mall_tiny01.service.OmsOrderService;
import org.example.mall_tiny01.service.FulfillmentService;
import org.example.mall_tiny01.service.OrderMessageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 即时零售履约控制器
 */
@Api(tags = "FulfillmentController", description = "即时零售履约管理")
@RestController
@RequestMapping("/fulfillment")
public class FulfillmentController {

    @Autowired
    private FulfillmentService fulfillmentService;

    @Autowired
    private OrderMessageService orderMessageService;

    @Autowired
    private OmsOrderService omsOrderService;

    @Autowired
    private OmsOrderMapper omsOrderMapper;

    @Autowired
    private DispatchService dispatchService;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private static final Logger logger = LoggerFactory.getLogger(FulfillmentController.class);

    @ApiOperation("修改预计送达时间（ETA）")
    @PostMapping("/updateETA")
    public Result<String> updateEstimatedDeliveryTime(@RequestBody FulfillmentParam param) {
        String result = fulfillmentService.updateEstimatedDeliveryTime(param);
        return Result.success(result);
    }

    @ApiOperation("分配骑手")
    @PostMapping("/assignRider")
    public Result<String> assignRider(@RequestBody FulfillmentParam param) {
        String result = fulfillmentService.assignRider(param);
        return Result.success(result);
    }

    @ApiOperation("更新配送状态")
    @PostMapping("/updateDeliveryStatus")
    public Result<String> updateDeliveryStatus(
            @RequestParam Long orderId,
            @RequestParam Integer deliveryStatus) {
        String result = fulfillmentService.updateDeliveryStatus(orderId, deliveryStatus);
        return Result.success(result);
    }

    @ApiOperation("查询空闲骑手列表")
    @GetMapping("/queryIdleRiders")
    public Result<List<RiderInfo>> queryIdleRiders(
            @RequestParam Double userLatitude,
            @RequestParam Double userLongitude,
            @RequestParam(defaultValue = "5.0") Double radius) {
        List<RiderInfo> riders = fulfillmentService.queryIdleRiders(userLatitude, userLongitude, radius);
        return Result.success(riders);
    }

    @ApiOperation("智能派单推荐")
    @PostMapping("/smartDispatch")
    public Result<List<RiderInfo>> smartDispatch(@RequestBody FulfillmentParam param) {
        List<RiderInfo> riders = fulfillmentService.smartDispatch(param);
        return Result.success(riders);
    }

    @ApiOperation("上报异常")
    @PostMapping("/reportException")
    public Result<String> reportException(@RequestBody FulfillmentParam param) {
        String result = fulfillmentService.reportException(param);
        return Result.success(result);
    }

    @ApiOperation("计算两点间距离（Haversine 公式）")
    @GetMapping("/calculateDistance")
    public Result<Double> calculateDistance(
            @RequestParam Double lat1,
            @RequestParam Double lon1,
            @RequestParam Double lat2,
            @RequestParam Double lon2) {
        Double distance = fulfillmentService.calculateDistance(lat1, lon1, lat2, lon2);
        return Result.success(distance);
    }

    @ApiOperation("查询附近门店（基于 Redis GeoHash）")
    @GetMapping("/queryNearbyStores")
    public Result<List<Map<String, Object>>> queryNearbyStores(
            @RequestParam Double userLatitude,
            @RequestParam Double userLongitude,
            @RequestParam(defaultValue = "10.0") Double radius) {
        List<Map<String, Object>> stores = fulfillmentService.queryNearbyStores(userLatitude, userLongitude, radius);
        return Result.success(stores);
    }

    @ApiOperation("初始化门店 GeoHash 索引")
    @PostMapping("/initStoreGeoIndex")
    public Result<String> initStoreGeoIndex() {
        fulfillmentService.initStoreGeoIndex();
        return Result.success("门店 GeoHash 索引初始化成功");
    }

    @ApiOperation("发送送达通知给用户（写入订单消息表）")
    @PostMapping("/deliveryNotification")
    public Result<Long> deliveryNotification(
            @RequestParam Long orderId,
            @RequestParam String message) {
        Long messageId = orderMessageService.createMessage(orderId, "DELIVERY_COMPLETED", message);
        logger.info("订单 {} 的送达通知已存入消息表, messageId={}", orderId, messageId);
        return Result.success(messageId);
    }

    @ApiOperation("查询订单的送达通知消息（用户端调用）")
    @GetMapping("/orderMessage/{orderId}")
    public Result<String> getOrderMessage(@PathVariable Long orderId) {
        org.example.mall_tiny01.mbg.model.OmsOrderMessage msg = orderMessageService.getByOrderId(orderId);
        if (msg != null && msg.getMessageContent() != null) {
            return Result.success(msg.getMessageContent());
        }
        return Result.success(null);
    }

    @ApiOperation("发布配送完成事件（异步处理骑手统计+AI通知）")
    @PostMapping("/publishDeliveryEvent")
    public Result<Long> publishDeliveryEvent(
            @RequestParam Long orderId,
            @RequestParam Long riderId,
            @RequestParam Double deliveryMinutes) {

        try {
            // 1. 构建事件负载（包含 messageId，补偿重试时消费者也需要此字段）
            Map<String, Object> payload = new HashMap<>();
            Long messageId = orderMessageService.createMessage(orderId, "DELIVERY_COMPLETED", null);
            payload.put("messageId", messageId);
            payload.put("orderId", orderId);
            payload.put("riderId", riderId);
            payload.put("deliveryMinutes", deliveryMinutes);
            String messageJson = objectMapper.writeValueAsString(payload);

            // 2. 回写消息内容到本地消息表
            orderMessageService.updateMessageContent(messageId, messageJson);

            // 3. 发送到 RabbitMQ
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.ORDER_EXCHANGE,
                    "delivery.completed",
                    messageJson);

            logger.info("配送完成事件已发布 - orderId: {}, riderId: {}, messageId: {}", orderId, riderId, messageId);
            return Result.success(messageId);

        } catch (Exception e) {
            logger.error("发布配送完成事件失败 - orderId: {}, riderId: {}", orderId, riderId, e);
            return Result.error("事件发布失败: " + e.getMessage());
        }
    }

    // ==================== 抢单大厅接口 ====================

    @ApiOperation("查询可抢订单列表（待发货 + 未分配骑手）")
    @GetMapping("/grabableOrders")
    public Result<List<OmsOrder>> grabableOrders(@RequestParam(defaultValue = "20") int limit) {
        List<OmsOrder> orders = omsOrderService.getGrabableOrders(limit);
        return Result.success(orders);
    }

    @ApiOperation("骑手抢单（原子操作，先到先得）")
    @PostMapping("/grab/{orderId}")
    public Result<String> grabOrder(@PathVariable Long orderId, @RequestParam Long riderId) {
        boolean success = omsOrderService.grabOrder(orderId, riderId);
        if (success) {
            dispatchService.recordAccept(orderId, riderId);
            logger.info("骑手 {} 抢单成功 - orderId: {}", riderId, orderId);
            return Result.success("抢单成功");
        }
        return Result.error("该订单已被其他骑手抢先一步，请刷新重试");
    }

    @ApiOperation("骑手接受派单")
    @PostMapping("/accept/{orderId}")
    public Result<String> acceptOrder(@PathVariable Long orderId, @RequestParam Long riderId) {
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);
        if (order == null) return Result.error("订单不存在");

        // 派单系统已自动分配，直接记录接受
        if (order.getRiderId() != null && order.getRiderId().equals(riderId)) {
            // 确保订单状态正确过渡到配送中（兼容旧数据status可能仍为1的情况）
            if (order.getStatus() == 1) {
                order.setStatus(2);
                order.setDeliveryStatus(1);
                omsOrderMapper.updateByPrimaryKeySelective(order);
            }
            dispatchService.recordAccept(orderId, riderId);
            stringRedisTemplate.opsForSet().remove("rider:idle:pool", riderId.toString());
            logger.info("骑手 {} 接受派单 - orderId: {}", riderId, orderId);
            return Result.success("已接受订单");
        }

        // 抢单大厅来的，尝试抢单
        boolean success = omsOrderService.grabOrder(orderId, riderId);
        if (success) {
            dispatchService.recordAccept(orderId, riderId);
            stringRedisTemplate.opsForSet().remove("rider:idle:pool", riderId.toString());
            logger.info("骑手 {} 抢单成功 - orderId: {}", riderId, orderId);
            return Result.success("已接受订单");
        }
        return Result.error("订单已被分配或已过期");
    }

    @ApiOperation("骑手拒绝派单（释放订单，记录拒绝，不再重复派单）")
    @PostMapping("/reject/{orderId}")
    public Result<String> rejectOrder(@PathVariable Long orderId, @RequestParam Long riderId) {
        dispatchService.recordReject(orderId, riderId);
        OmsOrder order = omsOrderMapper.selectByPrimaryKey(orderId);
        if (order != null) {
            order.setRiderId(null);
            order.setDeliveryStatus(0);
            order.setStatus(1);
            omsOrderMapper.updateByPrimaryKeySelective(order);
        }
        logger.info("骑手 {} 拒绝订单 {}，已加入过滤列表", riderId, orderId);
        return Result.success("已拒绝，订单重新分配（不会再次派单给您）");
    }

    @ApiOperation("查询骑手已分配的订单")
    @GetMapping("/riderOrders/{riderId}")
    public Result<List<OmsOrder>> riderOrders(
            @PathVariable Long riderId,
            @RequestParam(required = false) Integer status) {
        List<OmsOrder> orders = omsOrderService.getRiderOrders(riderId, status);
        return Result.success(orders);
    }

    @ApiOperation("查询订单调度上下文（Level/已尝试骑手/剩余时间）")
    @GetMapping("/dispatch/context/{orderId}")
    public Result<Map<Object, Object>> dispatchContext(@PathVariable Long orderId) {
        Map<Object, Object> ctx = dispatchService.getDispatchContext(orderId);
        if (ctx.isEmpty()) return Result.success(null);
        return Result.success(ctx);
    }
}
