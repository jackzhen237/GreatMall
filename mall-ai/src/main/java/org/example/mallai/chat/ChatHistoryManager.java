package org.example.mallai.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.redisson.api.RList;
import org.redisson.api.RSet;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 会话历史管理器（Redis 持久化，48 小时 TTL）
 *
 * Redis 数据结构（独立 DB 1）：
 *
 *   chat:session:{sessionId}         → Hash  会话元数据（sessionId, username, title, createTime, lastActiveTime）
 *   chat:session:{sessionId}:msgs    → List  消息列表（JSON，按时间升序）
 *   chat:user:{username}:sessions    → Set   该用户的所有 sessionId
 *
 * TTL：所有 key 统一 48 小时，每次写入自动续期。
 * 内存缓存 ConcurrentHashMap 保证热点会话的高性能读取。
 */
@Component
public class ChatHistoryManager {

    private static final Logger logger = LoggerFactory.getLogger(ChatHistoryManager.class);

    private static final Duration TTL = Duration.ofHours(48);

    private static final String KEY_SESSION = "chat:session:%s";
    private static final String KEY_MESSAGES = "chat:session:%s:msgs";
    private static final String KEY_USER_SESSIONS = "chat:user:%s:sessions";

    private final RedissonClient redis;
    private final ObjectMapper objectMapper;

    /** 内存缓存：sessionId → ChatSession */
    private final Map<String, ChatSession> sessionCache = new ConcurrentHashMap<>();

    public ChatHistoryManager(RedissonClient redissonClient) {
        this.redis = redissonClient;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    @PostConstruct
    public void init() {
        logger.info("会话历史管理器初始化完成（Redis DB 1，TTL=48h，内存缓存）");
    }

    // ==================== 创建 ====================

    public ChatSession createSession(String username, String firstMessage) {
        if (username == null || username.isEmpty()) {
            throw new IllegalArgumentException("username 不能为空");
        }

        String title = firstMessage != null && !firstMessage.isEmpty()
                ? firstMessage.substring(0, Math.min(20, firstMessage.length()))
                : "新会话";

        ChatSession session = new ChatSession(username, title);
        String sessionId = session.getSessionId();

        // 写入 Redis Hash
        String sessionKey = String.format(KEY_SESSION, sessionId);
        Map<String, String> hash = sessionToHash(session);
        redis.getMap(sessionKey).putAll(hash);
        redis.getMap(sessionKey).expire(TTL);

        // 用户会话索引
        String userKey = String.format(KEY_USER_SESSIONS, username);
        RSet<String> userSessions = redis.getSet(userKey);
        userSessions.add(sessionId);
        userSessions.expire(TTL);

        // 内存缓存
        sessionCache.put(sessionId, session);

        logger.info("创建新会话: {}, 用户: {}", sessionId, username);
        return session;
    }

    // ==================== 查询 ====================

    public ChatSession getSession(String sessionId) {
        return sessionCache.computeIfAbsent(sessionId, this::loadFromRedis);
    }

    public ChatSession getSessionForUser(String sessionId, String username) {
        ChatSession session = getSession(sessionId);
        if (session == null) return null;
        if (!session.getUsername().equals(username)) {
            logger.warn("用户 {} 尝试访问不属于他的会话 {}", username, sessionId);
            return null;
        }
        return session;
    }

    // ==================== 保存 ====================

    public void saveSession(ChatSession session) {
        String sessionId = session.getSessionId();

        // 更新 Redis Hash
        String sessionKey = String.format(KEY_SESSION, sessionId);
        Map<String, String> hash = sessionToHash(session);
        redis.getMap(sessionKey).putAll(hash);
        redis.getMap(sessionKey).expire(TTL);

        // 更新消息列表
        String msgKey = String.format(KEY_MESSAGES, sessionId);
        RList<String> msgList = redis.getList(msgKey);
        msgList.delete();
        for (ChatMessage msg : session.getMessages()) {
            msgList.add(serialize(msg));
        }
        msgList.expire(TTL);

        // 更新用户索引
        String userKey = String.format(KEY_USER_SESSIONS, session.getUsername());
        RSet<String> userSessions = redis.getSet(userKey);
        userSessions.add(sessionId);
        userSessions.expire(TTL);

        // 更新内存缓存
        sessionCache.put(sessionId, session);

        logger.debug("会话已保存: {}", sessionId);
    }

    // ==================== 删除 ====================

    public boolean deleteSession(String sessionId, String username) {
        ChatSession session = getSession(sessionId);
        if (session == null) return false;
        if (!session.getUsername().equals(username)) {
            logger.warn("用户 {} 尝试删除不属于他的会话 {}", username, sessionId);
            return false;
        }

        // 删除 Redis 数据
        redis.getKeys().delete(String.format(KEY_SESSION, sessionId));
        redis.getKeys().delete(String.format(KEY_MESSAGES, sessionId));

        String userKey = String.format(KEY_USER_SESSIONS, username);
        RSet<String> userSessions = redis.getSet(userKey);
        userSessions.remove(sessionId);

        // 删除内存缓存
        sessionCache.remove(sessionId);

        logger.info("删除会话: {}, 用户: {}", sessionId, username);
        return true;
    }

    // ==================== 列表 ====================

    public List<ChatSession> listSessions() {
        return sessionCache.values().stream()
                .sorted((a, b) -> b.getLastActiveTime().compareTo(a.getLastActiveTime()))
                .collect(Collectors.toList());
    }

    public List<ChatSession> listSessionsForUser(String username) {
        String userKey = String.format(KEY_USER_SESSIONS, username);
        RSet<String> userSessions = redis.getSet(userKey);
        return userSessions.stream()
                .map(this::getSession)
                .filter(Objects::nonNull)
                .sorted((a, b) -> b.getLastActiveTime().compareTo(a.getLastActiveTime()))
                .collect(Collectors.toList());
    }

    public int getSessionCount() {
        return sessionCache.size();
    }

    // ==================== 清空 ====================

    public void clearAllSessions() {
        sessionCache.keySet().forEach(sid -> {
            redis.getKeys().delete(String.format(KEY_SESSION, sid));
            redis.getKeys().delete(String.format(KEY_MESSAGES, sid));
        });
        sessionCache.clear();
        logger.warn("已清空所有会话");
    }

    // ==================== 私有方法 ====================

    private ChatSession loadFromRedis(String sessionId) {
        String sessionKey = String.format(KEY_SESSION, sessionId);
        Map<Object, Object> raw = redis.getMap(sessionKey).readAllMap();
        if (raw == null || raw.isEmpty()) return null;
        Map<String, String> hash = new LinkedHashMap<>();
        raw.forEach((k, v) -> hash.put(String.valueOf(k), String.valueOf(v)));

        ChatSession session = hashToSession(hash);

        // 加载消息
        String msgKey = String.format(KEY_MESSAGES, sessionId);
        RList<String> msgList = redis.getList(msgKey);
        List<ChatMessage> messages = new ArrayList<>();
        for (String json : msgList) {
            try {
                messages.add(objectMapper.readValue(json, ChatMessage.class));
            } catch (Exception e) {
                logger.warn("消息反序列化失败: {}", json);
            }
        }
        session.setMessages(messages);
        return session;
    }

    private Map<String, String> sessionToHash(ChatSession s) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("sessionId", s.getSessionId());
        map.put("username", s.getUsername());
        map.put("title", s.getTitle());
        map.put("createTime", s.getCreateTime().toString());
        map.put("lastActiveTime", s.getLastActiveTime().toString());
        return map;
    }

    private ChatSession hashToSession(Map<String, String> hash) {
        ChatSession session = new ChatSession();
        session.setSessionId(hash.get("sessionId"));
        session.setUsername(hash.get("username"));
        session.setTitle(hash.get("title"));
        session.setCreateTime(LocalDateTime.parse(hash.get("createTime")));
        session.setLastActiveTime(LocalDateTime.parse(hash.get("lastActiveTime")));
        return session;
    }

    private String serialize(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            logger.error("序列化失败", e);
            return "{}";
        }
    }
}
