package org.example.mall_tiny01.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 骑手 WebSocket 会话管理器
 *
 * 骑手 App 建立 WebSocket 连接后注册到本管理器，
 * RabbitMQ 消费者通过 riderId 查找对应 session 进行消息推送。
 */
@Slf4j
@Component
public class RiderSessionManager {

    /** riderId → WebSocketSession */
    private final ConcurrentHashMap<Long, WebSocketSession> sessions = new ConcurrentHashMap<>();

    public void register(Long riderId, WebSocketSession session) {
        WebSocketSession old = sessions.put(riderId, session);
        if (old != null && old.isOpen()) {
            try { old.close(); } catch (Exception ignored) {}
        }
        log.info("骑手 {} WebSocket 已注册，当前在线: {}", riderId, sessions.size());
    }

    public void remove(Long riderId) {
        sessions.remove(riderId);
        log.info("骑手 {} WebSocket 已移除，当前在线: {}", riderId, sessions.size());
    }

    public WebSocketSession get(Long riderId) {
        return sessions.get(riderId);
    }

    public int onlineCount() {
        return sessions.size();
    }

    /**
     * 向指定骑手推送消息
     */
    public boolean sendToRider(Long riderId, String message) {
        WebSocketSession session = sessions.get(riderId);
        if (session != null && session.isOpen()) {
            try {
                synchronized (session) {
                    session.sendMessage(new TextMessage(message));
                }
                return true;
            } catch (IOException e) {
                log.error("骑手 {} 消息推送失败", riderId, e);
                remove(riderId);
                return false;
            }
        }
        return false;
    }
}
