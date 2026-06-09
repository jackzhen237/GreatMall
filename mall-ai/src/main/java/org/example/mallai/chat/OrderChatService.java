package org.example.mallai.chat;

import com.alibaba.fastjson.JSON;
import dev.langchain4j.model.ollama.OllamaChatModel;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.feign.OmsFeignClient;
import org.example.mall_tiny01.dto.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 订单智能客服 —— 单订单一个聊天窗口。
 *
 * 历史消息格式:
 *   {type: RIDER/CUSTOMER/AI, content: "...", time: "..."}
 *
 * 骑手发言 → AI另存一条用户通知到历史 + 返回骑手确认语
 * 用户发言 → AI基于完整历史回答
 * 用户/骑手打开聊天 → 看到所有历史消息
 */
@Service
public class OrderChatService {

    private static final Logger log = LoggerFactory.getLogger(OrderChatService.class);

    private static final String CHAT_KEY_PREFIX = "order:chat:";
    private static final int CHAT_TTL_HOURS = 1;
    private static final int MAX_HISTORY = 100;

    @Autowired private StringRedisTemplate redis;
    @Autowired private OllamaChatModel chatModel;
    @Autowired private OmsFeignClient omsFeignClient;

    /** 获取订单聊天历史 */
    public List<Map<String, Object>> getHistory(Long orderId) {
        String key = CHAT_KEY_PREFIX + orderId;
        Long size = redis.opsForList().size(key);
        if (size == null || size == 0) return List.of();
        List<String> raw = redis.opsForList().range(key, 0, Math.min(size - 1, MAX_HISTORY - 1));
        if (raw == null) return List.of();
        return raw.stream().map(s -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = JSON.parseObject(s, Map.class);
            return map;
        }).toList();
    }

    private void saveMsg(Long orderId, String type, String content) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("type", type);
        msg.put("content", content);
        msg.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
        String key = CHAT_KEY_PREFIX + orderId;
        redis.opsForList().rightPush(key, JSON.toJSONString(msg));
        redis.expire(key, CHAT_TTL_HOURS, TimeUnit.HOURS);
    }

    // ==================== 用户/骑手发消息 ====================

    /**
     * role=rider  → 骑手发言 → AI转通知给用户 + 返回骑手确认语
     * role=customer → 用户提问 → AI基于完整历史回答
     */
    public Map<String, Object> handleUserMessage(Long orderId, String role, String message, String sessionId) {
        log.info("===== AI客服 收到消息 orderId={} role={} =====\n{}", orderId, role, message);

        if ("rider".equals(role)) {
            return handleRiderMessage(orderId, message, sessionId);
        } else {
            return handleCustomerMessage(orderId, message, sessionId);
        }
    }

    /** 骑手发言：存骑手消息 → AI生成用户通知并存历史 → 返回骑手确认 */
    private Map<String, Object> handleRiderMessage(Long orderId, String message, String sessionId) {
        // 1. 存骑手消息
        saveMsg(orderId, "RIDER", message);

        Map<String, String> orderCtx = buildOrderContext(orderId);
        List<Map<String, Object>> history = getHistory(orderId);

        // 2. AI生成用户通知（传入历史，避免重复通知）
        String notifyPrompt = buildNotifyPrompt(message, orderCtx, history);
        log.info("--- 通知Prompt ---\n{}", notifyPrompt);
        String userNotify = chatModel.generate(notifyPrompt).trim();
        log.info("--- 用户通知 ---\n{}", userNotify);
        saveMsg(orderId, "AI", userNotify);

        // 3. AI生成骑手确认
        String confirmPrompt = "你刚刚收到骑手的消息: " + message
                + "\n你已生成发给用户的通知: " + userNotify.substring(0, Math.min(60, userNotify.length())) + "..."
                + "\n请用一句简短的话告诉骑手消息已转达。回复:";
        log.info("--- 确认Prompt ---\n{}", confirmPrompt);
        String confirm = chatModel.generate(confirmPrompt).trim();
        log.info("--- 骑手确认 ---\n{}", confirm);
        log.info("===== AI客服 处理完成 =====\n");

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("senderView", confirm);
        resp.put("userNotify", userNotify);
        resp.put("sessionId", sessionId != null ? sessionId : UUID.randomUUID().toString());
        return resp;
    }

    /** 用户提问：存用户消息 → AI基于完整历史回答 */
    private Map<String, Object> handleCustomerMessage(Long orderId, String message, String sessionId) {
        saveMsg(orderId, "CUSTOMER", message);

        Map<String, String> orderCtx = buildOrderContext(orderId);
        List<Map<String, Object>> history = getHistory(orderId);

        String prompt = buildCustomerPrompt(message, orderCtx, history);
        log.info("--- 客服Prompt ---\n{}", prompt);
        String reply = chatModel.generate(prompt).trim();
        log.info("--- 客服回复 ---\n{}", reply);
        log.info("===== AI客服 处理完成 =====\n");

        saveMsg(orderId, "AI", reply);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("senderView", reply);
        resp.put("content", reply);
        resp.put("sessionId", sessionId != null ? sessionId : UUID.randomUUID().toString());
        return resp;
    }

    // ==================== 快捷回复 ====================

    public Map<String, Object> handleQuickReply(Long orderId, String role, String quickKey, String sessionId) {
        String riderMsg = resolveQuickKey(quickKey);
        log.info("===== AI客服 快捷回复 orderId={} key={} =====\n{}", orderId, quickKey, riderMsg);

        return handleRiderMessage(orderId, riderMsg, sessionId);
    }

    public List<Map<String, String>> getQuickReplies() {
        return List.of(
            Map.of("key", "delay_restaurant", "label", "商家还没出餐，预计延迟20分钟"),
            Map.of("key", "delay_traffic",    "label", "路上堵车，晚到约15分钟"),
            Map.of("key", "delay_weather",    "label", "天气不好，配送可能慢些"),
            Map.of("key", "delay_multi",      "label", "手头多个订单，请稍等"),
            Map.of("key", "arrived",          "label", "我已到达，请开门"),
            Map.of("key", "contact",          "label", "联系不上您，请回复"),
            Map.of("key", "complete",         "label", "已完成配送，请确认收货"),
            Map.of("key", "bad_weather",      "label", "当前天气恶劣，请注意安全")
        );
    }

    // ==================== 上下文 ====================

    private Map<String, String> buildOrderContext(Long orderId) {
        Map<String, String> ctx = new LinkedHashMap<>();
        try {
            Result<OmsOrder> result = omsFeignClient.getOrderDetail(orderId);
            if (result != null && result.getData() != null) {
                OmsOrder order = result.getData();
                ctx.put("订单状态", statusText(order.getStatus()));
                ctx.put("骑手", order.getRiderName() != null ? order.getRiderName() : "未分配");
                ctx.put("收货地址", nvl(order.getReceiverProvince()) + nvl(order.getReceiverCity()) + nvl(order.getReceiverDetailAddress()));
                if (order.getEstimatedDeliveryTime() != null) {
                    ctx.put("预计送达", new SimpleDateFormat("HH:mm").format(order.getEstimatedDeliveryTime()));
                }
            }
        } catch (Exception e) {
            log.warn("获取订单 {} 详情失败", orderId, e);
        }
        ctx.put("当前时间", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
        return ctx;
    }

    private String statusText(Integer s) {
        return s == null ? "未知" : switch (s) {
            case 0 -> "待付款"; case 1 -> "待发货"; case 2 -> "配送中"; case 3 -> "已完成"; default -> "已关闭";
        };
    }

    /** 历史消息格式化，附带相对时间标记（用于AI推算剩余时间） */
    private String buildTimeline(List<Map<String, Object>> history) {
        if (history.isEmpty()) return "（暂无历史消息）\n";
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss");
        long now = System.currentTimeMillis();
        for (Map<String, Object> m : history) {
            String type = String.valueOf(m.getOrDefault("type", ""));
            String content = String.valueOf(m.getOrDefault("content", ""));
            long msgTime = parseEpoch(m.get("time"));
            String timeStr = formatTime(m.get("time"), fmt);
            String relative = "";
            if (msgTime > 0) {
                long agoMin = (now - msgTime) / 60000;
                if (agoMin > 0) {
                    relative = "（" + agoMin + "分钟前）";
                }
            }
            String prefix;
            switch (type) {
                case "RIDER":   prefix = "骑手"; break;
                case "CUSTOMER": prefix = "用户"; break;
                case "AI":      prefix = "助手"; break;
                case "NOTIFY":  prefix = "系统通知"; break;
                default:        prefix = type; break;
            }
            sb.append("[").append(timeStr).append(relative).append("] ")
              .append(prefix).append(": ").append(content).append("\n");
        }
        return sb.toString();
    }

    private long parseEpoch(Object timeObj) {
        if (timeObj == null) return 0;
        if (timeObj instanceof String s) {
            // 尝试纯数字 epoch
            try { return Long.parseLong(s); } catch (NumberFormatException ignored) {}
            // 尝试 "yyyy-MM-dd HH:mm:ss" 格式
            try { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(s).getTime(); } catch (Exception ignored) {}
            // 尝试 "HH:mm:ss" 格式（用当天日期补全）
            try {
                String today = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
                return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(today + " " + s).getTime();
            } catch (Exception ignored) {}
            return 0;
        }
        if (timeObj instanceof Long l) return l;
        if (timeObj instanceof Number n) return n.longValue();
        return 0;
    }

    private String formatTime(Object timeObj, SimpleDateFormat fmt) {
        if (timeObj == null) return "--:--:--";
        if (timeObj instanceof String s) return s.length() >= 19 ? s.substring(11, 19) : s;
        try {
            long epoch = Long.parseLong(String.valueOf(timeObj));
            return fmt.format(new Date(epoch));
        } catch (NumberFormatException e) {
            return String.valueOf(timeObj);
        }
    }

    // ==================== Prompt模板 ====================

    /** 用户提问 → AI客服 */
    private String buildCustomerPrompt(String userMsg, Map<String, String> ctx, List<Map<String, Object>> history) {
        String computed = extractRemainingTime(history);
        String rule;
        if (!computed.isEmpty()) {
            rule = "【时间推算结果】" + computed + "。请据此告知用户还需等待的大致时间。";
        } else {
            rule = "【时间推算结果】未找到骑手的延迟消息，说明订单正按原计划配送，无需推迟。请告知用户配送正常。";
        }
        return "你是即时零售平台的智能履约助手。\n\n"
            + rule + "\n\n"
            + "【回复要求】\n"
            + "1. 语气温暖真诚，先安抚用户情绪\n"
            + "2. 如需要推迟，说明原因（如商家备货、交通等）并告知还需大约多久\n"
            + "3. 如无需推迟，告知用户配送正常进行\n"
            + "4. 纯文本，不要编造数据\n\n"
            + "【订单信息】\n" + fmtCtx(ctx) + "\n"
            + "【历史消息】\n" + buildTimeline(history) + "\n"
            + "【用户问题】\n" + userMsg + "\n\n"
            + "请回复（纯文本）：";
    }

    /**
     * 从历史消息中自动推算剩余时间。
     * 找最后一条含时间预估的骑手/AI消息，计算 原预估分钟 - 已过分钟 = 剩余分钟。
     */
    private String extractRemainingTime(List<Map<String, Object>> history) {
        if (history.isEmpty()) return "";
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("(\\d+)\\s*分钟");
        long now = System.currentTimeMillis();

        // 倒序找最后一条RIDER消息中含时间预估的
        for (int i = history.size() - 1; i >= 0; i--) {
            Map<String, Object> m = history.get(i);
            String type = String.valueOf(m.getOrDefault("type", ""));
            if (!"RIDER".equals(type)) continue;

            String content = String.valueOf(m.getOrDefault("content", ""));
            java.util.regex.Matcher matcher = p.matcher(content);
            if (!matcher.find()) continue;
            int minutes = Integer.parseInt(matcher.group(1));

            long msgTime = parseEpoch(m.get("time"));
            if (msgTime <= 0) continue;
            long elapsed = (now - msgTime) / 60000;
            int remain = minutes - (int) elapsed;

            if (remain > 0) {
                return String.format("骑手%d分钟前说还需%d分钟，推算现在大约还有%d分钟",
                        elapsed, minutes, remain);
            } else {
                return String.format("骑手%d分钟前说还需%d分钟，现已超时约%d分钟",
                        elapsed, minutes, -remain);
            }
        }
        return "";
    }

    /** 骑手发言 → AI通知用户 */
    private String buildNotifyPrompt(String riderMsg, Map<String, String> ctx, List<Map<String, Object>> history) {
        return "你是即时零售平台的智能履约助手。骑手刚刚发来一条消息，请将其转成给用户的送货进度通知。\n\n"
            + "【骑手消息】\n" + riderMsg + "\n\n"
            + "【订单信息】\n" + fmtCtx(ctx) + "\n"
            + "【历史消息（避免通知重复内容）】\n" + buildTimeline(history) + "\n"
            + "【要求】\n"
            + "1. 以平台口吻通知用户，带上歉意和安抚\n"
            + "2. 如果骑手提到延迟时间，明确告诉用户\n"
            + "3. 开头类似「不好意思，刚才骑手来消息了，」\n"
            + "4. 语气温暖真诚\n"
            + "5. 如果历史消息中已经通知过类似内容，就不要再重复通知了\n"
            + "6. 纯文本，不需markdown\n\n"
            + "你的通知：";
    }

    private String fmtCtx(Map<String, String> ctx) {
        StringBuilder sb = new StringBuilder();
        ctx.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append("\n"));
        return sb.toString();
    }

    private String resolveQuickKey(String key) {
        return switch (key != null ? key : "") {
            case "delay_restaurant" -> "商家还没出餐，预计还要等20分钟";
            case "delay_traffic"    -> "路上堵车，预计晚到15分钟";
            case "delay_weather"    -> "天气不好，配送可能会慢一些";
            case "delay_multi"      -> "我手上还有几个订单要送，稍等一下";
            case "arrived"          -> "我已到达您楼下，请开门取餐";
            case "contact"          -> "我联系不上您，请给我回个消息";
            case "complete"         -> "订单已配送完成，请确认收货";
            case "bad_weather"      -> "今天天气很不好，路上会慢一些，请注意安全";
            default -> key;
        };
    }

    private String nvl(String s) { return s == null ? "" : s; }
}
