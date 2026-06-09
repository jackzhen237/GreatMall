package org.example.mallai.agent;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.service.spring.AiService;
import org.example.mallai.chat.ChatHistoryManager;
import org.example.mallai.chat.ChatMessage;
import org.example.mallai.chat.ChatSession;
import org.example.mallai.config.OllamaConfig;
import org.example.mallai.rag.RagService;
import org.example.mallai.tools.MCPTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;

/**
 * ╔══════════════════════════════════════════════════════════════════════════════════╗
 *                              商场 AI 智能体实现类
 * ╚══════════════════════════════════════════════════════════════════════════════════╝
 *
 * 【说明】
 * 这个类实现了 MallAgent 接口，提供完整的 AI 对话能力：
 * - RAG 知识检索：从向量数据库检索相关知识
 * - 会话管理：维护对话历史
 * - Prompt 构建：构建完整的上下文 Prompt
 *
 *
 * 【Agent 的工作流程】
 *
 *   ┌─────────────────────────────────────────────────────────────────────────┐
 *   │                           用户提问                                      │
 *   │                    "推荐一款性价比高的华为手机"                          │
 *   └─────────────────────────────────────────────────────────────────────────┘
 *                                    │
 *                                    ▼
 *   ┌─────────────────────────────────────────────────────────────────────────┐
 *   │                        1. RAG 知识检索                                  │
 *   │  调用 RagService.buildContext() 从向量数据库检索相关信息                  │
 *   │  → 找到华为品牌介绍、华为手机商品列表、价格等信息                         │
 *   └─────────────────────────────────────────────────────────────────────────┘
 *                                    │
 *                                    ▼
 *   ┌─────────────────────────────────────────────────────────────────────────┐
 *   │                        2. 组装 Prompt                                  │
 *   │  将用户问题 + RAG检索结果 + 历史对话 组合成完整的 Prompt                 │
 *   └─────────────────────────────────────────────────────────────────────────┘
 *                                    │
 *                                    ▼
 *   ┌─────────────────────────────────────────────────────────────────────────┐
 *   │                        3. 调用 LLM                                     │
 *   │  将组装好的 Prompt 发送给 Ollama 的 qwen2.5 模型                         │
 *   └─────────────────────────────────────────────────────────────────────────┘
 *                                    │
 *                                    ▼
 *   ┌─────────────────────────────────────────────────────────────────────────┐
 *   │                        4. 返回回答                                      │
 *   │  "根据您的需求，我推荐华为Mate60..."                                    │
 *   └─────────────────────────────────────────────────────────────────────────┘
 *                                    │
 *                                    ▼
 *   ┌─────────────────────────────────────────────────────────────────────────┐
 *   │                        5. 保存对话历史                                  │
 *   │  将用户消息和AI回答保存到 ChatHistoryManager                            │
 *   └─────────────────────────────────────────────────────────────────────────┘
 *
 *
 * 【核心组件依赖】
 * - ChatLanguageModel   : 与 Ollama LLM 通信
 * - RagService         : RAG 知识检索
 * - MCPTools           : MCP 工具调用
 * - ChatHistoryManager : 对话历史管理
 *
 *
 * 【为什么需要 RAG？】
 * - 如果没有 RAG：AI 可能编造虚假信息
 * - 有了 RAG：AI 基于真实的商品、品牌数据生成回答
 *
 *
 * 【为什么需要对话历史？】
 * - 如果没有对话历史：每次对话都是独立的，无法理解上下文
 * - 有了对话历史：AI 可以记住之前的对话内容
 *
 *   示例：
 *   用户: "推荐一款华为手机"
 *   AI: "推荐华为Mate60..."
 *   用户: "多少钱？"          ← 如果没有历史，AI不知道在问什么
 *   AI: "6999元"             ← 有了历史，AI知道在问Mate60的价格
 *
 */
@Component
public class MallAgentImpl implements MallAgent {

    private static final Logger logger = LoggerFactory.getLogger(MallAgentImpl.class);

    /**
     * 聊天语言模型
     * 用于与 Ollama LLM 通信
     */
    private final ChatLanguageModel chatLanguageModel;

    private final OllamaStreamingChatModel streamingModel;

    /**
     * RAG 检索服务
     * 用于从向量数据库检索相关知识
     */
    private final RagService ragService;

    /**
     * MCP 工具集
     * 提供各种工具能力（查商品、查订单等）
     */
    private final MCPTools mcpTools;

    /**
     * 对话历史管理器
     * 负责会话的持久化和加载
     */
    private final ChatHistoryManager chatHistoryManager;

    /**
     * 构造函数
     * 通过依赖注入获取所有组件
     */
    public MallAgentImpl(
            OllamaConfig ollamaConfig,
            OllamaStreamingChatModel streamingModel,
            RagService ragService,
            MCPTools mcpTools,
            ChatHistoryManager chatHistoryManager) {
        this.chatLanguageModel = ollamaConfig.ollamaChatModel();
        this.streamingModel = streamingModel;
        this.ragService = ragService;
        this.mcpTools = mcpTools;
        this.chatHistoryManager = chatHistoryManager;
    }

    /**
     * 处理用户消息（简单模式 - 无会话，已废弃，使用会话模式）
     *
     * 【说明】
     * 此方法仅为兼容接口保留，实际内部会创建新会话
     * 建议使用 chatWithSession() 方法明确指定会话
     *
     * @param userMessage 用户输入的消息
     * @return AI 生成的回复
     */
    @Override
    public String chat(String userMessage) {
        // 简单模式实际会创建临时会话，但这里无法获取 username
        // 暂时返回友好提示，建议使用会话模式
        throw new UnsupportedOperationException("请使用会话模式：chatWithSession(message, username, sessionId)");
    }

    /**
     * 处理用户消息（会话模式 - 带历史和用户绑定）
     *
     * @param userMessage 用户输入的消息
     * @param username   用户名（用于绑定会话归属）
     * @param sessionId  会话ID，null 表示新会话
     * @return AI 生成的回复
     */
    public ChatResponse chatWithSession(String userMessage, String username, String sessionId) {
        logger.info("收到用户消息: {}, 用户名: {}, 会话ID: {}", userMessage, username, sessionId);

        // Step 1: 获取或创建会话（绑定用户）
        ChatSession session = getOrCreateSession(username, sessionId, userMessage);

        try {
            // Step 2: 先将当前用户消息添加到会话
            session.addUserMessage(userMessage);

            // Step 3: 查询改写（有历史时，把追问转为独立搜索词）
            String searchQuery = userMessage;
            if (session.getMessageCount() > 2) {
                searchQuery = rewriteQuery(userMessage, session);
                logger.info("查询改写: '{}' → '{}'", userMessage, searchQuery);
            }

            // Step 4: 用改写后的查询词做 RAG 检索
            String ragContext = ragService.buildContext(searchQuery, 3);
            logger.debug("RAG 检索结果: {}", ragContext);

            // Step 5: 构建 Prompt
            String prompt = buildPrompt(userMessage, session, ragContext);

            // Step 6: 调用 LLM 生成回答
            String aiResponse = chatLanguageModel.generate(prompt);
            logger.info("AI 回复: {}", aiResponse);

            // Step 7: 保存 AI 回复到对话历史
            session.addAiMessage(aiResponse);
            chatHistoryManager.saveSession(session);

            return new ChatResponse(aiResponse, session.getSessionId());

        } catch (Exception e) {
            logger.error("处理消息失败", e);
            return new ChatResponse("抱歉，我遇到了一些问题：" + e.getMessage(), session.getSessionId());
        }
    }

    /**
     * 流式对话（SSE）
     */
    public SseEmitter chatStream(String userMessage, String username, String sessionId) {
        SseEmitter emitter = new SseEmitter(120000L); // 2分钟超时
        ChatSession session = getOrCreateSession(username, sessionId, userMessage);

        new Thread(() -> {
            try {
                session.addUserMessage(userMessage);

                // 查询改写
                String searchQuery = userMessage;
                if (session.getMessageCount() > 2) {
                    searchQuery = rewriteQuery(userMessage, session);
                }

                // RAG 检索
                String ragContext = ragService.buildContext(searchQuery, 3);

                // 构建 Prompt
                String prompt = buildPrompt(userMessage, session, ragContext);

                // 流式生成
                StringBuilder fullResponse = new StringBuilder();
                streamingModel.generate(prompt, new dev.langchain4j.model.StreamingResponseHandler<dev.langchain4j.data.message.AiMessage>() {
                    @Override
                    public void onNext(String token) {
                        try {
                            fullResponse.append(token);
                            emitter.send(SseEmitter.event().data(token));
                        } catch (IOException e) {
                            // client disconnected
                        }
                    }

                    @Override
                    public void onComplete(dev.langchain4j.model.output.Response<dev.langchain4j.data.message.AiMessage> response) {
                        String aiResponse = fullResponse.toString();
                        session.addAiMessage(aiResponse);
                        chatHistoryManager.saveSession(session);
                        emitter.complete();
                        logger.info("流式 AI 回复完成: {}", aiResponse.substring(0, Math.min(100, aiResponse.length())));
                    }

                    @Override
                    public void onError(Throwable error) {
                        logger.error("流式生成失败", error);
                        emitter.completeWithError(error);
                    }
                });

            } catch (Exception e) {
                logger.error("流式对话失败", e);
                emitter.completeWithError(e);
            }
        }).start();

        return emitter;
    }

    /**
     * 获取或创建会话（带用户绑定）
     *
     * @param username      用户名
     * @param sessionId    会话ID
     * @param firstMessage 第一条消息（用于创建新会话时生成标题）
     * @return 会话对象
     */
    private ChatSession getOrCreateSession(String username, String sessionId, String firstMessage) {
        if (sessionId != null && !sessionId.isEmpty()) {
            // 尝试获取会话并验证用户归属
            ChatSession existingSession = chatHistoryManager.getSessionForUser(sessionId, username);
            if (existingSession != null) {
                return existingSession;
            }
            logger.warn("会话不存在或不属于该用户: {}，创建新会话", sessionId);
        }

        // 创建新会话（必须绑定 username）
        if (username == null || username.isEmpty()) {
            throw new IllegalArgumentException("username 不能为空");
        }
        return chatHistoryManager.createSession(username, firstMessage);
    }

    /**
     * 构建完整的 Prompt
     *
     * 【Prompt 结构】
     * 1. System Message: 定义 AI 的角色和能力
     * 2. RAG Context: 从知识库检索到的相关信息
     * 3. Chat History: 对话历史
     * 4. User Message: 当前用户的问题
     *
     * @param userMessage 用户消息
     * @param session 会话对象
     * @param ragContext RAG 检索到的上下文
     * @return 完整的 Prompt
     */
    private String buildPrompt(String userMessage, ChatSession session, String ragContext) {
        StringBuilder prompt = new StringBuilder();

        // 1. System Message
        prompt.append("你是商城的 AI 智能导购助手，专门帮助用户查找和了解商城中的商品。\n\n");

        prompt.append("【你的职责】\n");
        prompt.append("1. 根据知识库中的真实商品信息回答用户问题\n");
        prompt.append("2. 帮助用户比较商品、了解商品详情、价格、库存等信息\n");
        prompt.append("3. 根据用户需求推荐合适的商品\n\n");

        prompt.append("【核心规则 - 必须严格遵守】\n");
        prompt.append("1. 只能基于【知识库信息】中列出的真实商品来回答，这是商城中实际存在的商品\n");
        prompt.append("2. 如果知识库中没有匹配用户需求的商品，必须明确告知用户「抱歉，商城中暂时没有找到匹配的商品，建议您尝试其他关键词搜索或联系客服」\n");
        prompt.append("3. 严禁编造、猜测、虚构任何商品名称、价格、品牌等信息\n");
        prompt.append("4. 不要在回复中使用 Markdown 格式（如 ** 加粗、- 列表等），使用纯文本即可\n");
        prompt.append("5. 回复要简洁实用，直接给出商品名称、价格、特点等关键信息\n\n");

        // 2. RAG Context
        if (ragContext != null && !ragContext.isEmpty()) {
            prompt.append("【知识库信息 - 以下是商城中的真实商品，请基于此回答】\n");
            prompt.append(ragContext);
            prompt.append("\n");
        } else {
            prompt.append("【知识库信息】\n");
            prompt.append("当前知识库中未检索到与用户问题相关的商品信息。\n");
            prompt.append("请直接告知用户未找到匹配商品，不要尝试凭常识回答或编造信息。\n\n");
        }

        // 3. Chat History（对话历史）
        if (session.getMessageCount() > 0) {
            prompt.append("【对话历史】\n");
            for (ChatMessage msg : session.getMessages()) {
                if (msg.getType() == ChatMessage.MessageType.USER) {
                    prompt.append("用户: ").append(msg.getContent()).append("\n");
                } else if (msg.getType() == ChatMessage.MessageType.AI) {
                    prompt.append("助手: ").append(msg.getContent()).append("\n");
                }
            }
            prompt.append("\n");
        }

        // 4. Current User Message
        prompt.append("【当前问题】\n");
        prompt.append("用户: ").append(userMessage).append("\n\n");
        prompt.append("助手: ");

        return prompt.toString();
    }

    /**
     * 查询改写：将依赖上下文的追问转为独立搜索词
     *
     * 例如 "第一款多少钱" → "小米电视4A 65英寸 价格"
     */
    private String rewriteQuery(String userMessage, ChatSession session) {
        StringBuilder history = new StringBuilder();
        // 取最近 6 条消息作为上下文
        List<ChatMessage> msgs = session.getMessages();
        int start = Math.max(0, msgs.size() - 7); // 包含当前消息，往前取 6 条历史
        for (int i = start; i < msgs.size() - 1; i++) { // 不包含最后一条（当前消息）
            ChatMessage msg = msgs.get(i);
            String role = msg.getType() == ChatMessage.MessageType.USER ? "用户" : "助手";
            history.append(role).append(": ").append(msg.getContent()).append("\n");
        }

        String rewritePrompt = String.format("""
            根据对话历史，将用户的最新问题改写为一个独立、完整、适合商品搜索的查询词。
            提取问题中提到的具体商品名、品牌、属性等关键词。只输出改写后的查询词，不要输出其他内容。

            对话历史：
            %s
            用户最新问题：%s

            改写后的查询词：""", history.toString(), userMessage);

        try {
            String rewritten = chatLanguageModel.generate(rewritePrompt).trim();
            return rewritten.isEmpty() ? userMessage : rewritten;
        } catch (Exception e) {
            logger.warn("查询改写失败，使用原始查询: {}", e.getMessage());
            return userMessage;
        }
    }

    // ==================== 会话管理方法 ====================

    /**
     * 创建新会话（绑定用户）
     *
     * @param username      用户名（必填，用于绑定会话归属）
     * @param firstMessage 第一条消息（用于生成会话标题）
     * @return 新会话的 ID
     */
    public String createSession(String username, String firstMessage) {
        ChatSession session = chatHistoryManager.createSession(username, firstMessage);
        return session.getSessionId();
    }

    /**
     * 获取会话（验证用户归属）
     *
     * @param sessionId 会话ID
     * @param username 用户名（用于验证会话归属）
     * @return 会话对象，不存在或不属于该用户返回 null
     */
    public ChatSession getSession(String sessionId, String username) {
        return chatHistoryManager.getSessionForUser(sessionId, username);
    }

    /**
     * 获取用户的所有会话列表
     *
     * @param username 用户名
     * @return 该用户的会话列表
     */
    public java.util.List<ChatSession> listSessions(String username) {
        return chatHistoryManager.listSessionsForUser(username);
    }

    /**
     * 删除会话（验证用户归属）
     *
     * @param sessionId 会话ID
     * @param username 用户名（用于验证会话归属）
     * @return true 删除成功，false 会话不存在或不属于该用户
     */
    public boolean deleteSession(String sessionId, String username) {
        return chatHistoryManager.deleteSession(sessionId, username);
    }

    /**
     * 获取用户的会话数量
     *
     * @param username 用户名
     */
    public int getSessionCount(String username) {
        return chatHistoryManager.listSessionsForUser(username).size();
    }
}