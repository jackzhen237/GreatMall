package org.example.mallai.agent;

/**
 * AI 对话结果，包含回复内容和会话 ID
 */
public record ChatResponse(String content, String sessionId) {}
