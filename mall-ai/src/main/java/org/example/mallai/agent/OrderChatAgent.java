package org.example.mallai.agent;

import dev.langchain4j.model.chat.ChatLanguageModel;
import org.example.mallai.chat.ChatHistoryManager;
import org.example.mallai.chat.ChatMessage;
import org.example.mallai.chat.ChatSession;
import org.example.mallai.config.OllamaConfig;
import org.example.mallai.tools.MCPTools;
import org.example.mall_tiny01.feign.OmsFeignClient;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 订单智能履约沟通 Agent
 *
 * 设计理念：
 * - 骑手和顾客不直接对话，AI 居中协调
 * - AI 识别骑手意图（堵车/到达/放置等），自动生成用户通知
 * - AI 回答顾客常见问题（到哪了/多久到等），减少骑手被打扰
 * - 繁琐话术全部由 AI 处理（安抚用户、致歉、更新 ETA）
 */
@Component
public class OrderChatAgent {

    private static final Logger logger = LoggerFactory.getLogger(OrderChatAgent.class);

    private final ChatLanguageModel chatLanguageModel;
    private final ChatHistoryManager chatHistoryManager;
    private final MCPTools mcpTools;
    private final OmsFeignClient omsFeignClient;

    // 快捷回复模板
    private static final Map<String, QuickReplyTemplate> QUICK_REPLIES = new LinkedHashMap<>();
    static {
        QUICK_REPLIES.put("delay", new QuickReplyTemplate("🚗 堵车延迟", "delay",
                "路上堵车了，可能要晚到一会儿", "DELAY"));
        QUICK_REPLIES.put("arrived", new QuickReplyTemplate("📍 已到达", "arrived",
                "我已经到楼下了，请来取一下", "ARRIVED"));
        QUICK_REPLIES.put("placed", new QuickReplyTemplate("📦 已放置", "placed",
                "东西放在门口/快递柜了", "PLACED"));
        QUICK_REPLIES.put("nocontact", new QuickReplyTemplate("📞 联系不上", "nocontact",
                "打电话没人接，联系不上用户", "NO_CONTACT"));
        QUICK_REPLIES.put("arriving", new QuickReplyTemplate("🔜 快到了", "arriving",
                "快到了，大概还有3分钟", "ARRIVING"));
        QUICK_REPLIES.put("issue", new QuickReplyTemplate("⚠️ 商品异常", "issue",
                "商品包装破损，需要用户确认", "ISSUE"));
    }

    public OrderChatAgent(OllamaConfig ollamaConfig, ChatHistoryManager chatHistoryManager,
                          MCPTools mcpTools, OmsFeignClient omsFeignClient) {
        this.chatLanguageModel = ollamaConfig.ollamaChatModel();
        this.chatHistoryManager = chatHistoryManager;
        this.mcpTools = mcpTools;
        this.omsFeignClient = omsFeignClient;
    }

    /**
     * 获取快捷回复列表
     */
    public List<Map<String, String>> getQuickReplies() {
        List<Map<String, String>> list = new ArrayList<>();
        for (QuickReplyTemplate t : QUICK_REPLIES.values()) {
            Map<String, String> item = new HashMap<>();
            item.put("key", t.key);
            item.put("label", t.label);
            list.add(item);
        }
        return list;
    }

    /**
     * 处理订单对话消息
     *
     * @param orderId   订单ID
     * @param role      角色：rider 或 customer
     * @param message   消息内容
     * @param sessionId 会话ID（null则创建新会话）
     * @return 对话响应
     */
    public OrderChatResponse handleMessage(Long orderId, String role, String message, String sessionId) {
        String username = orderId + "_" + role; // 用 orderId+角色 做会话归属
        ChatSession session = getOrCreateSession(username, sessionId, message);

        // 1. 获取订单上下文
        OrderContext ctx = fetchOrderContext(orderId);

        // 2. 保存发送者消息
        ChatMessage.MessageType msgType = "rider".equals(role)
                ? ChatMessage.MessageType.RIDER : ChatMessage.MessageType.CUSTOMER;
        session.addMessage(new ChatMessage(msgType, message));

        // 3. AI 处理
        String aiResponse = processWithAI(message, role, ctx, session);

        // 4. 保存 AI 回复
        session.addAiMessage(aiResponse);
        chatHistoryManager.saveSession(session);

        // 5. 生成双视图
        String senderView = aiResponse; // 发送者看到完整 AI 回复
        String receiverView = extractReceiverView(aiResponse, role); // 接收方看到经过润色的通知

        // 6. 自动执行副作用（更新ETA、发通知等）
        executeSideEffects(message, role, ctx, aiResponse);

        return new OrderChatResponse(session.getSessionId(), senderView, receiverView);
    }

    /**
     * 执行快捷回复
     */
    public OrderChatResponse handleQuickReply(Long orderId, String role, String quickKey, String sessionId) {
        QuickReplyTemplate template = QUICK_REPLIES.get(quickKey);
        if (template == null) {
            return handleMessage(orderId, role, "已完成操作", sessionId);
        }
        return handleMessage(orderId, role, template.message, sessionId);
    }

    /**
     * 获取对话历史（合并骑手+顾客视图）
     */
    public List<Map<String, Object>> getChatHistory(Long orderId) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (String role : new String[]{"rider", "customer"}) {
            String username = orderId + "_" + role;
            List<ChatSession> sessions = chatHistoryManager.listSessionsForUser(username);
            if (!sessions.isEmpty()) {
                ChatSession session = sessions.get(0);
                for (ChatMessage msg : session.getMessages()) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("type", msg.getType().name());
                    m.put("content", msg.getContent());
                    m.put("time", msg.getTimestamp() != null ? msg.getTimestamp().toString() : "");
                    m.put("role", role);
                    result.add(m);
                }
            }
        }
        result.sort(Comparator.comparing(m -> (String) m.get("time")));
        return result;
    }

    // ==================== 私有方法 ====================

    private ChatSession getOrCreateSession(String username, String sessionId, String firstMessage) {
        if (sessionId != null && !sessionId.isEmpty()) {
            ChatSession existing = chatHistoryManager.getSessionForUser(sessionId, username);
            if (existing != null) return existing;
        }
        return chatHistoryManager.createSession(username, firstMessage);
    }

    private OrderContext fetchOrderContext(Long orderId) {
        try {
            org.example.mall_tiny01.dto.Result<OmsOrder> result = omsFeignClient.getOrderDetail(orderId);
            if (result != null && result.getCode() == 200 && result.getData() != null) {
                OmsOrder order = result.getData();
                String address = buildAddress(order);
                return new OrderContext(
                        order.getId(),
                        order.getStatus(),
                        order.getRiderName(),
                        order.getReceiverName(),
                        address,
                        order.getReceiverPhone(),
                        order.getEstimatedDeliveryTime(),
                        order.getDeliveryDistance()
                );
            }
        } catch (Exception e) {
            logger.warn("获取订单上下文失败: {}", e.getMessage());
        }
        return new OrderContext(orderId, null, "骑手", "用户", "未知地址", "-", null, null);
    }

    private String buildAddress(OmsOrder order) {
        StringBuilder addr = new StringBuilder();
        if (order.getReceiverProvince() != null) addr.append(order.getReceiverProvince());
        if (order.getReceiverCity() != null) addr.append(order.getReceiverCity());
        if (order.getReceiverRegion() != null) addr.append(order.getReceiverRegion());
        if (order.getReceiverDetailAddress() != null) addr.append(order.getReceiverDetailAddress());
        return addr.length() > 0 ? addr.toString() : "未知地址";
    }

    private String processWithAI(String userMessage, String role, OrderContext ctx, ChatSession session) {
        String prompt = buildPrompt(userMessage, role, ctx, session);
        try {
            return chatLanguageModel.generate(prompt);
        } catch (Exception e) {
            logger.error("AI 处理失败: {}", e.getMessage());
            return generateFallbackResponse(userMessage, role, ctx);
        }
    }

    private String buildPrompt(String userMessage, String role, OrderContext ctx, ChatSession session) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是即时零售平台的智能履约助手，负责在骑手和顾客之间居中协调沟通。\n\n");

        sb.append("【核心规则】\n");
        sb.append("1. 你不能让骑手看到顾客的原话，也不能让顾客看到骑手的原话——你要做信息翻译官\n");
        sb.append("2. 骑手的消息通常简短粗暴，你要把它们润色成温暖专业的顾客通知\n");
        sb.append("3. 顾客的问题你要基于实时数据回答，无法回答的引导联系客服\n");
        sb.append("4. 回复要简洁自然，控制在80字以内，不要用Markdown格式\n\n");

        sb.append("【当前订单信息】\n");
        sb.append("订单编号: #").append(ctx.orderId).append("\n");
        sb.append("订单状态: ").append(ctx.getStatusText()).append("\n");
        sb.append("骑手: ").append(ctx.riderName).append("\n");
        sb.append("收货人: ").append(ctx.receiverName).append("\n");
        sb.append("收货地址: ").append(ctx.receiverAddress).append("\n");
        if (ctx.estimatedDelivery != null) {
            sb.append("预计送达: ").append(ctx.estimatedDelivery).append("\n");
        }
        if (ctx.distance != null) {
            sb.append(String.format("配送距离: %.1fkm\n", ctx.distance));
        }
        sb.append("\n");

        sb.append("【当前说话的是】").append("rider".equals(role) ? "骑手" : "顾客").append("\n");
        sb.append("【说话内容】").append(userMessage).append("\n\n");

        sb.append("请生成回复。注意：如果说话的是骑手，你的回复既包含给骑手的确认，也包含要展示给顾客的通知文案——");
        sb.append("用【骑手视图】和【顾客视图】分隔两部分。如果说话的是顾客，只回答顾客的问题，同时用【骑手摘要】简要告诉骑手发生了什么事。\n");

        // 添加历史
        if (session.getMessageCount() > 0) {
            sb.append("\n【对话历史】\n");
            for (ChatMessage msg : session.getMessages()) {
                sb.append("[").append(msg.getType().name()).append("] ").append(msg.getContent()).append("\n");
            }
        }

        return sb.toString();
    }

    private String extractReceiverView(String aiResponse, String senderRole) {
        if ("rider".equals(senderRole)) {
            // 提取【顾客视图】部分
            int start = aiResponse.indexOf("【顾客视图】");
            if (start >= 0) {
                return aiResponse.substring(start + 6).trim().replaceAll("【.*?】", "").trim();
            }
            // 降级：自己生成一个简短的
            return "配送状态已更新，请查看订单详情";
        } else {
            // 提取【骑手摘要】部分
            int start = aiResponse.indexOf("【骑手摘要】");
            if (start >= 0) {
                return aiResponse.substring(start + 6).trim().replaceAll("【.*?】", "").trim();
            }
            return "收到顾客消息，请查看详情";
        }
    }

    private void executeSideEffects(String message, String role, OrderContext ctx, String aiResponse) {
        if (!"rider".equals(role)) return;
        String lower = message.toLowerCase();
        try {
            if (lower.contains("堵") || lower.contains("晚") || lower.contains("慢") || lower.contains("delay")) {
                mcpTools.updateETA(ctx.orderId, 10); // 默认延迟10分钟
                logger.info("自动更新ETA: orderId={}, delay=10min", ctx.orderId);
            }
        } catch (Exception e) {
            logger.warn("自动更新ETA失败: {}", e.getMessage());
        }
    }

    private String generateFallbackResponse(String message, String role, OrderContext ctx) {
        if ("rider".equals(role)) {
            return "【骑手视图】已收到您的消息，系统已记录。\n【顾客视图】您的订单状态已更新，骑手正在积极配送中，感谢您的耐心等待。";
        }
        return "感谢您的咨询，骑手正在配送中，预计很快送达。如有紧急问题请联系客服。";
    }

    // ==================== 内部类 ====================

    public static class OrderChatResponse {
        private String sessionId;
        private String senderView;
        private String receiverView;

        public OrderChatResponse(String sessionId, String senderView, String receiverView) {
            this.sessionId = sessionId;
            this.senderView = senderView;
            this.receiverView = receiverView;
        }

        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }
        public String getSenderView() { return senderView; }
        public void setSenderView(String senderView) { this.senderView = senderView; }
        public String getReceiverView() { return receiverView; }
        public void setReceiverView(String receiverView) { this.receiverView = receiverView; }
    }

    private static class OrderContext {
        Long orderId;
        Integer status;
        String riderName;
        String receiverName;
        String receiverAddress;
        String receiverPhone;
        Object estimatedDelivery;
        Double distance;

        OrderContext(Long orderId, Integer status, String riderName, String receiverName, String receiverAddress,
                     String receiverPhone, Object estimatedDelivery, Double distance) {
            this.orderId = orderId;
            this.status = status;
            this.riderName = riderName;
            this.receiverName = receiverName;
            this.receiverAddress = receiverAddress;
            this.receiverPhone = receiverPhone;
            this.estimatedDelivery = estimatedDelivery;
            this.distance = distance;
        }

        String getStatusText() {
            if (status == null) return "未知";
            switch (status) {
                case 0: return "待付款";
                case 1: return "待发货";
                case 2: return "配送中";
                case 3: return "已完成";
                case 4: return "已取消";
                default: return "状态" + status;
            }
        }
    }

    private static class QuickReplyTemplate {
        String label;
        String key;
        String message;
        String intent;

        QuickReplyTemplate(String label, String key, String message, String intent) {
            this.label = label;
            this.key = key;
            this.message = message;
            this.intent = intent;
        }
    }
}
