package com.si.websocket;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.si.service.AiService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.websocket.*;
import jakarta.websocket.server.ServerEndpoint;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.ConcurrentHashMap;

@ServerEndpoint("/ws/audio")
@Component
@Slf4j
public class AudioWebSocketServer {

    // ========== 常量 ==========
    /** 最大并发连接数 */
    private static final int MAX_CONNECTIONS = 100;
    /** 最大文本消息长度 (10KB) */
    private static final int MAX_TEXT_MESSAGE_SIZE = 10 * 1024;
    /** 最大二进制消息长度 (64KB) */
    private static final int MAX_BINARY_MESSAGE_SIZE = 64 * 1024;
    /** 心跳超时时间 (ms) */
    private static final long HEARTBEAT_TIMEOUT_MS = 60_000;

    private static final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> lastHeartbeat = new ConcurrentHashMap<>();

    private static AiService aiService;

    @Autowired
    public void setAiService(AiService aiService) {
        AudioWebSocketServer.aiService = aiService;
    }

    @OnOpen
    public void onOpen(Session session) {
        // 连接数限制
        if (sessions.size() >= MAX_CONNECTIONS) {
            log.warn("Max connections ({}) reached, rejecting session: {}", MAX_CONNECTIONS, session.getId());
            try {
                session.close(new CloseReason(CloseReason.CloseCodes.TRY_AGAIN_LATER, "服务器繁忙，请稍后重试"));
            } catch (IOException e) {
                log.error("Failed to close rejected session", e);
            }
            return;
        }

        // 设置消息大小限制
        session.setMaxTextMessageBufferSize(MAX_TEXT_MESSAGE_SIZE);
        session.setMaxBinaryMessageBufferSize(MAX_BINARY_MESSAGE_SIZE);

        sessions.put(session.getId(), session);
        lastHeartbeat.put(session.getId(), System.currentTimeMillis());
        log.info("New WebSocket connection: {} (total: {})", session.getId(), sessions.size());

        aiService.startAsrSession(session.getId(), session);
    }

    @OnMessage
    public void onMessage(byte[] audioData, Session session) {
        if (audioData == null || audioData.length == 0) {
            return;
        }
        if (audioData.length > MAX_BINARY_MESSAGE_SIZE) {
            log.warn("Audio data too large ({} bytes) from session {}", audioData.length, session.getId());
            return;
        }
        aiService.processAudio(session.getId(), audioData);
    }

    @OnMessage
    public void onMessage(String message, Session session) {
        if (message == null || message.isBlank()) {
            return;
        }

        // 消息长度校验
        if (message.length() > MAX_TEXT_MESSAGE_SIZE) {
            log.warn("Text message too large ({} bytes) from session {}", message.length(), session.getId());
            return;
        }

        log.debug("Received message from session {}: {}", session.getId(), message);

        // 心跳处理
        if ("ping".equals(message)) {
            lastHeartbeat.put(session.getId(), System.currentTimeMillis());
            try {
                session.getBasicRemote().sendText("pong");
            } catch (IOException e) {
                log.error("Error sending pong to session {}", session.getId(), e);
            }
            return;
        }

        // JSON 控制消息处理
        try {
            JSONObject json = JSON.parseObject(message);
            if (json == null) {
                log.warn("Received null JSON from session {}", session.getId());
                return;
            }

            String type = json.getString("type");
            if (type == null || type.isBlank()) {
                log.warn("Control message missing 'type' field from session {}", session.getId());
                return;
            }

            switch (type) {
                case "tts_toggle" -> {
                    boolean enabled = json.getBooleanValue("enabled");
                    aiService.setTtsEnabled(session.getId(), enabled);
                    log.info("TTS toggle for session {}: {}", session.getId(), enabled);
                }
                default -> log.debug("Unknown control message type '{}' from session {}", type, session.getId());
            }
        } catch (Exception e) {
            log.warn("Failed to parse control message from session {}: {}", session.getId(), e.getMessage());
        }
    }

    @OnClose
    public void onClose(Session session) {
        cleanupSession(session);
        log.info("WebSocket connection closed: {} (total: {})", session.getId(), sessions.size());
    }

    @OnError
    public void onError(Session session, Throwable error) {
        log.error("WebSocket error for session: {}", session.getId(), error);
        cleanupSession(session);
    }

    /**
     * 统一清理会话资源
     */
    private void cleanupSession(Session session) {
        String sessionId = session.getId();
        sessions.remove(sessionId);
        lastHeartbeat.remove(sessionId);
        aiService.endAsrSession(sessionId);
    }
}