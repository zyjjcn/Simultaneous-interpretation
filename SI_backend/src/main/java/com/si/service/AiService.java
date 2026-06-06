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

@Service
@Slf4j
public class AiService {

    @Value("${spring.ai.openai.api-key}")
    private String apiKey;

    private final ChatClient chatClient;
    private final TranslationRecordMapper recordMapper;

    private final ConcurrentHashMap<String, Recognition> asrSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Session> wsSessions = new ConcurrentHashMap<>();

    @Autowired
    public AiService(ChatClient.Builder chatClientBuilder, TranslationRecordMapper recordMapper) {
        this.chatClient = chatClientBuilder.build();
        this.recordMapper = recordMapper;
    }

    public void startAsrSession(String sessionId, Session wsSession) {
        try {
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
                        if (isSentenceEnd && text != null && !text.isEmpty()) {
                            handleFinalAsrResult(sessionId, text, wsSessions.get(sessionId));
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
                }
            };
            
            recognizer.call(param, callback);
            asrSessions.put(sessionId, recognizer);
            wsSessions.put(sessionId, wsSession);
        } catch (Exception e) {
            log.error("Failed to start ASR session", e);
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

        // Save to DB
        TranslationRecord record = new TranslationRecord();
        record.setTaskId(1L); // Mock Task ID
        record.setOriginalText(asrText);
        record.setTranslatedText(translatedText);
        record.setStartTime(System.currentTimeMillis());
        record.setEndTime(System.currentTimeMillis());
        record.setCreatedAt(LocalDateTime.now());
        recordMapper.insert(record);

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
