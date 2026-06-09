package org.example.mallai.controller;

import org.example.mallai.agent.ChatResponse;
import org.example.mallai.agent.MallAgent;
import org.example.mallai.agent.MallAgentImpl;
import org.example.mallai.chat.ChatSession;
import org.example.mallai.chat.OrderChatService;
import org.example.mallai.rag.KnowledgeBaseInitializer;
import org.example.mallai.rag.ProductVectorSyncService;
import org.example.mallai.rag.RagService;
import org.example.mall_tiny01.component.UserContext;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.mbg.model.PmsProduct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 智能体 REST API 控制器
 *
 * 提供 HTTP 接口供外部系统调用 AI Agent，支持会话管理功能。
 * 用户身份通过 UserContext 自动获取（基于 JWT Token），无需前端传递。
 *
 * 所有接口使用项目统一的 Result<T> 返回格式: {code: 200, message: "...", data: ...}
 */
@RestController
@RequestMapping("/api/agent")
public class AgentController {

    @Autowired
    private MallAgent mallAgent;

    @Autowired
    private MallAgentImpl mallAgentImpl;

    @Autowired
    private RagService ragService;

    @Autowired
    private PmsFeignClient pmsFeignClient;

    // ==================== 对话接口 ====================

    @GetMapping("/chat")
    public Result<Map<String, Object>> chat(@RequestParam String message) {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        ChatResponse result = mallAgentImpl.chatWithSession(message, username, null);

        Map<String, Object> data = new HashMap<>();
        data.put("message", message);
        data.put("response", result.content());
        data.put("sessionId", result.sessionId());
        data.put("username", username);
        return Result.success(data);
    }

    @PostMapping("/chat")
    public Result<Map<String, Object>> chatPost(@RequestBody Map<String, String> request) {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        String message = request.get("message");
        ChatResponse result = mallAgentImpl.chatWithSession(message, username, null);

        Map<String, Object> data = new HashMap<>();
        data.put("message", message);
        data.put("response", result.content());
        data.put("sessionId", result.sessionId());
        data.put("username", username);
        return Result.success(data);
    }

    /** 流式对话（SSE） */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody Map<String, String> request) {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            SseEmitter emitter = new SseEmitter();
            emitter.completeWithError(new RuntimeException("用户未登录"));
            return emitter;
        }
        String message = request.get("message");
        String sessionId = request.get("sessionId");
        return mallAgentImpl.chatStream(message, username,
            (sessionId != null && !sessionId.isEmpty()) ? sessionId : null);
    }

    @PostMapping("/chat/{sessionId}")
    public Result<Map<String, Object>> chatWithSession(
            @PathVariable String sessionId,
            @RequestBody Map<String, String> request) {

        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        String message = request.get("message");
        ChatResponse result = mallAgentImpl.chatWithSession(message, username, sessionId);

        Map<String, Object> data = new HashMap<>();
        data.put("message", message);
        data.put("response", result.content());
        data.put("sessionId", result.sessionId());
        data.put("username", username);
        return Result.success(data);
    }

    // ==================== 会话管理接口 ====================

    @GetMapping("/sessions")
    public Result<Map<String, Object>> listSessions() {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        List<ChatSession> sessions = mallAgentImpl.listSessions(username);

        Map<String, Object> data = new HashMap<>();
        data.put("total", sessions.size());
        data.put("sessions", sessions);
        data.put("username", username);
        return Result.success(data);
    }

    @GetMapping("/sessions/{sessionId}")
    public Result<Map<String, Object>> getSession(@PathVariable String sessionId) {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        ChatSession session = mallAgentImpl.getSession(sessionId, username);

        if (session == null) {
            return Result.error("会话不存在或不属于该用户");
        }

        Map<String, Object> data = new HashMap<>();
        data.put("session", session);
        data.put("username", username);
        return Result.success(data);
    }

    @PostMapping("/sessions")
    public Result<Map<String, Object>> createSession(@RequestBody Map<String, String> request) {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        String firstMessage = request.get("firstMessage");
        if (firstMessage == null || firstMessage.isEmpty()) {
            firstMessage = "新会话";
        }

        String sessionId = mallAgentImpl.createSession(username, firstMessage);
        ChatSession session = mallAgentImpl.getSession(sessionId, username);

        Map<String, Object> data = new HashMap<>();
        data.put("sessionId", sessionId);
        data.put("session", session);
        data.put("username", username);
        return Result.success(data);
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Result<Map<String, Object>> deleteSession(@PathVariable String sessionId) {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        boolean deleted = mallAgentImpl.deleteSession(sessionId, username);

        Map<String, Object> data = new HashMap<>();
        data.put("username", username);
        if (deleted) {
            return Result.success(data);
        }
        return Result.error("会话不存在或不属于该用户");
    }

    @GetMapping("/stats")
    public Result<Map<String, Object>> getStats() {
        String username = UserContext.getUsername();
        if (username == null || username.isEmpty()) {
            return Result.error("用户未登录");
        }

        Map<String, Object> data = new HashMap<>();
        data.put("sessionCount", mallAgentImpl.getSessionCount(username));
        data.put("username", username);
        return Result.success(data);
    }

    private static final Logger logger = LoggerFactory.getLogger(AgentController.class);

    @Autowired
    private ProductVectorSyncService syncService;

    @Autowired
    private KnowledgeBaseInitializer initializer;

    @Autowired
    private OrderChatService orderChatService;

    // ==================== 订单AI客服接口 ====================

    @GetMapping("/order/{orderId}/chat")
    public Result<List<Map<String, Object>>> getOrderChatHistory(@PathVariable Long orderId) {
        return Result.success(orderChatService.getHistory(orderId));
    }

    @PostMapping("/order/{orderId}/chat")
    public Result<Map<String, Object>> sendOrderChat(
            @PathVariable Long orderId,
            @RequestBody Map<String, String> request) {
        String role = request.getOrDefault("role", "customer");
        String message = request.get("message");
        String sessionId = request.get("sessionId");
        if (message == null || message.isEmpty()) {
            return Result.error("消息不能为空");
        }
        Map<String, Object> result = orderChatService.handleUserMessage(orderId, role, message, sessionId);
        return Result.success(result);
    }

    @PostMapping("/order/{orderId}/quick-reply")
    public Result<Map<String, Object>> sendQuickReply(
            @PathVariable Long orderId,
            @RequestBody Map<String, String> request) {
        String role = request.getOrDefault("role", "rider");
        String quickKey = request.get("quickKey");
        String sessionId = request.get("sessionId");
        if (quickKey == null || quickKey.isEmpty()) {
            return Result.error("快捷回复key不能为空");
        }
        Map<String, Object> result = orderChatService.handleQuickReply(orderId, role, quickKey, sessionId);
        return Result.success(result);
    }

    @GetMapping("/order/quick-replies")
    public Result<List<Map<String, String>>> getQuickReplies() {
        return Result.success(orderChatService.getQuickReplies());
    }

    // ==================== 知识库管理接口 ====================

    /** 查看知识库状态 */
    @GetMapping("/knowledge/status")
    public Result<Map<String, Object>> knowledgeStatus() {
        long count = ragService.getProductCount();
        Map<String, Object> data = new HashMap<>();
        data.put("productCount", count);
        data.put("hasData", count > 0);
        return Result.success(data);
    }

    /** 全量重建知识库（从 PMS 重新拉取，无需登录） */
    @PostMapping("/knowledge/rebuild")
    public Result<Map<String, Object>> rebuildKnowledge() {
        logger.info("收到知识库重建请求");
        List<PmsProduct> all = initializer.fetchAll();
        if (all.isEmpty()) {
            Map<String, Object> err = new HashMap<>();
            err.put("message", "未获取到商品数据，请检查 Nacos 和 mall-pms 是否正常运行");
            err.put("productCount", 0);
            return Result.success(err);
        }
        syncService.syncAll(all);
        Map<String, Object> data = new HashMap<>();
        data.put("productCount", all.size());
        data.put("message", "知识库重建完成（pgvector 语义 + FTS 精准），共 " + all.size() + " 个商品");
        return Result.success(data);
    }

    /** 同步单个商品到向量库（PMS 新增/修改商品后调用） */
    @PostMapping("/knowledge/sync/{productId}")
    public Result<Map<String, Object>> syncProduct(@PathVariable Long productId) {
        org.example.mall_tiny01.dto.Result<PmsProduct> r = pmsFeignClient.getProduct(productId);
        if (r == null || r.getCode() != 200 || r.getData() == null) {
            return Result.error("无法从 PMS 获取商品 " + productId);
        }
        syncService.syncProduct(r.getData());
        Map<String, Object> data = new HashMap<>();
        data.put("productId", productId);
        data.put("message", "商品 " + productId + " 已同步到向量库");
        return Result.success(data);
    }

    /** 从向量库删除单个商品（PMS 删除商品后调用） */
    @DeleteMapping("/knowledge/sync/{productId}")
    public Result<Map<String, Object>> deleteProduct(@PathVariable Long productId) {
        syncService.deleteProduct(productId);
        Map<String, Object> data = new HashMap<>();
        data.put("productId", productId);
        data.put("message", "商品 " + productId + " 已从向量库删除");
        return Result.success(data);
    }
}
