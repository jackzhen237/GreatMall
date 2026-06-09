package org.example.mall_tiny01.config;

import org.example.mall_tiny01.websocket.RiderWebSocketHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket 配置 —— 骑手端实时推送通道
 *
 * 前端连接示例：
 *   const ws = new WebSocket('ws://localhost:8085/ws/rider?riderId=123')
 *   ws.onmessage = (e) => { const msg = JSON.parse(e.data); /* 处理派单推送 */

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    @Autowired
    private RiderWebSocketHandler riderWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(riderWebSocketHandler, "/ws/rider")
                .setAllowedOrigins("*");
    }
}
