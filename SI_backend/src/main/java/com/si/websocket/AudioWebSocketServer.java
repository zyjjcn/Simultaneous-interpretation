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

    private static final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    
    private static AiService aiService;

    @Autowired
    public void setAiService(AiService aiService) {
        AudioWebSocketServer.aiService = aiService;
    }

    @OnOpen
    public void onOpen(Session session) {
        sessions.put(session.getId(), session);
        log.info("New WebSocket connection: {}", session.getId());
        aiService.startAsrSession(session.getId(), session);
    }

    @OnMessage
    public void onMessage(byte[] audioData, Session session) {
        // Feed PCM audio data to ASR
        aiService.processAudio(session.getId(), audioData);
    }

    @OnMessage
    public void onMessage(String message, Session session) {
        log.info("Received message: {}", message);

        // Handle heartbeat
        if ("ping".equals(message)) {
            try {
                session.getBasicRemote().sendText("pong");
            } catch (IOException e) {
                log.error("Error sending pong", e);
            }
            return;
        }

        // Handle control messages (JSON format)
        try {
            JSONObject json = JSON.parseObject(message);
            String type = json.getString("type");

            if ("tts_toggle".equals(type)) {
                // 功能3: TTS 开关控制
                boolean enabled = json.getBooleanValue("enabled");
                aiService.setTtsEnabled(session.getId(), enabled);
                log.info("TTS toggle for session {}: {}", session.getId(), enabled);
            }
        } catch (Exception e) {
            log.warn("Failed to parse control message: {}", message, e);
        }
    }

    @OnClose
    public void onClose(Session session) {
        sessions.remove(session.getId());
        log.info("WebSocket connection closed: {}", session.getId());
        aiService.endAsrSession(session.getId());
    }

    @OnError
    public void onError(Session session, Throwable error) {
        log.error("WebSocket error for session: {}", session.getId(), error);
        sessions.remove(session.getId());
        aiService.endAsrSession(session.getId());
    }
}
