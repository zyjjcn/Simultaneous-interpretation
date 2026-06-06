package com.si.service;

import com.alibaba.dashscope.audio.asr.recognition.Recognition;
import com.alibaba.dashscope.audio.asr.recognition.RecognitionParam;
import com.alibaba.dashscope.audio.asr.recognition.RecognitionResult;
import com.alibaba.dashscope.common.ResultCallback;
import com.alibaba.fastjson2.JSON;
import com.si.entity.TranslationRecord;
import com.si.mapper.TranslationRecordMapper;
import jakarta.websocket.Session;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.ByteBuffer;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
@Slf4j
public class AiService {

    @Value("${spring.ai.openai.api-key}")
    private String apiKey;

    private final ChatClient chatClient;
    private final TranslationRecordMapper recordMapper;

    private final ConcurrentHashMap<String, Recognition> asrSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Session> wsSessions = new ConcurrentHashMap<>();
    private final ExecutorService executorService = Executors.newCachedThreadPool();

    @Autowired
    public AiService(ChatClient.Builder chatClientBuilder, TranslationRecordMapper recordMapper) {
        this.chatClient = chatClientBuilder.build();
        this.recordMapper = recordMapper;
    }

    public void startAsrSession(String sessionId, Session wsSession) {
        try {
            // 先注册 session，确保回调中能找到
            wsSessions.put(sessionId, wsSession);

            Recognition recognizer = new Recognition();
            RecognitionParam param = RecognitionParam.builder()
                    .model("paraformer-realtime-v2")
                    .apiKey(apiKey)
                    .format("pcm")
                    .sampleRate(16000)
                    .build();

            ResultCallback<RecognitionResult> callback = new ResultCallback<RecognitionResult>() {
                @Override
                public void onEvent(RecognitionResult result) {
                    if (result != null && result.getSentence() != null) {
                        String text = result.getSentence().getText();
                        boolean isSentenceEnd = result.isSentenceEnd();
                        if (text != null && !text.isEmpty()) {
                            Session session = wsSessions.get(sessionId);
                            if (isSentenceEnd) {
                                handleFinalAsrResult(sessionId, text, session);
                            } else {
                                // 中间结果也推送给前端，提供实时反馈
                                sendIntermediateResult(session, text);
                            }
                        }
                    }
                }

                @Override
                public void onComplete() {
                    log.info("ASR Session complete: {}", sessionId);
                }

                @Override
                public void onError(Exception e) {
                    log.error("ASR Session error: {}", sessionId, e);
                    sendErrorToClient(sessionId, "ASR识别错误: " + e.getMessage());
                }
            };

            // recognizer.call() 是阻塞方法，在独立线程中执行
            asrSessions.put(sessionId, recognizer);
            executorService.submit(() -> {
                try {
                    recognizer.call(param, callback);
                } catch (Exception e) {
                    log.error("ASR call failed for session: {}", sessionId, e);
                    sendErrorToClient(sessionId, "ASR启动失败: " + e.getMessage());
                }
            });
        } catch (Exception e) {
            log.error("Failed to start ASR session", e);
            sendErrorToClient(sessionId, "ASR会话创建失败: " + e.getMessage());
        }
    }

    private void sendIntermediateResult(Session wsSession, String text) {
        if (wsSession == null || !wsSession.isOpen()) return;
        try {
            Map<String, Object> response = new HashMap<>();
            response.put("type", "intermediate");
            response.put("original", text);
            response.put("isFinal", false);
            wsSession.getBasicRemote().sendText(JSON.toJSONString(response));
        } catch (Exception e) {
            log.error("Failed to send intermediate result", e);
        }
    }

    private void sendErrorToClient(String sessionId, String errorMessage) {
        Session session = wsSessions.get(sessionId);
        if (session == null || !session.isOpen()) return;
        try {
            Map<String, Object> response = new HashMap<>();
            response.put("type", "error");
            response.put("message", errorMessage);
            session.getBasicRemote().sendText(JSON.toJSONString(response));
        } catch (Exception e) {
            log.error("Failed to send error to client", e);
        }
    }

    public void processAudio(String sessionId, byte[] audioData) {
        Recognition recognizer = asrSessions.get(sessionId);
        if (recognizer != null) {
            try {
                recognizer.sendAudioFrame(ByteBuffer.wrap(audioData));
            } catch (Exception e) {
                log.error("Failed to send audio frame", e);
            }
        } else {
            log.warn("No ASR session found for sessionId: {}", sessionId);
        }
    }

    public void endAsrSession(String sessionId) {
        Recognition recognizer = asrSessions.remove(sessionId);
        if (recognizer != null) {
            try {
                recognizer.stop();
            } catch (Exception e) {
                log.error("Failed to stop ASR session", e);
            }
        }
        wsSessions.remove(sessionId);
    }

    public void handleFinalAsrResult(String sessionId, String asrText, Session wsSession) {
        if (wsSession == null || !wsSession.isOpen()) return;

        // Call LLM for translation
        String translatedText = translate(asrText);

        // Save to DB (try-catch 包裹，DB 失败不影响前端推送)
        try {
            TranslationRecord record = new TranslationRecord();
            record.setTaskId(1L); // Mock Task ID
            record.setOriginalText(asrText);
            record.setTranslatedText(translatedText);
            record.setStartTime(System.currentTimeMillis());
            record.setEndTime(System.currentTimeMillis());
            record.setCreatedAt(LocalDateTime.now());
            recordMapper.insert(record);
        } catch (Exception e) {
            log.error("Failed to save translation record to DB", e);
        }

        // Send to frontend
        Map<String, Object> response = new HashMap<>();
        response.put("type", "translation");
        response.put("original", asrText);
        response.put("translated", translatedText);
        response.put("isFinal", true);

        try {
            wsSession.getBasicRemote().sendText(JSON.toJSONString(response));
        } catch (Exception e) {
            log.error("Failed to send message to frontend", e);
        }
    }

    private String translate(String text) {
        try {
            return chatClient.prompt()
                    .system("You are an expert simultaneous interpreter. Translate the following English text to Chinese. Return ONLY the translated text without any explanations.")
                    .user(text)
                    .call()
                    .content();
        } catch (Exception e) {
            log.error("Translation failed", e);
            return "翻译错误";
        }
    }
}
