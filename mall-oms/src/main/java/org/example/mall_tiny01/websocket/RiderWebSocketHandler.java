package org.example.mall_tiny01.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;

/**
 * 骑手 WebSocket 处理器
 *
 * 连接路径：ws://host/ws/rider?riderId=123
 *
 * 生命周期：
 *   连接建立 → 注册到 RiderSessionManager
 *   收到心跳(ping) → 回复 pong
 *   连接关闭 → 从 Manager 移除
 */
@Slf4j
@Component
public class RiderWebSocketHandler extends TextWebSocketHandler {

    @Autowired
    private RiderSessionManager sessionManager;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long riderId = extractRiderId(session);
        if (riderId == null) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        sessionManager.register(riderId, session);
        session.sendMessage(new TextMessage("{\"type\":\"connected\",\"riderId\":" + riderId + "}"));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        String payload = message.getPayload();
        if ("ping".equalsIgnoreCase(payload) || "\"ping\"".equals(payload)) {
            session.sendMessage(new TextMessage("pong"));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        Long riderId = extractRiderId(session);
        if (riderId != null) {
            sessionManager.remove(riderId);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        Long riderId = extractRiderId(session);
        if (riderId != null) {
            sessionManager.remove(riderId);
        }
        session.close();
    }

    private Long extractRiderId(WebSocketSession session) {
        URI uri = session.getUri();
        if (uri == null) return null;
        String query = uri.getQuery();
        if (query == null) return null;
        for (String param : query.split("&")) {
            String[] pair = param.split("=");
            if (pair.length == 2 && "riderId".equals(pair[0])) {
                try { return Long.parseLong(pair[1]); } catch (NumberFormatException e) { return null; }
            }
        }
        return null;
    }
}
