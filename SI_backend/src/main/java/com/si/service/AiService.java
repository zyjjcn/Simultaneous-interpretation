package com.si.service;

import com.alibaba.dashscope.audio.asr.recognition.Recognition;
import com.alibaba.dashscope.audio.asr.recognition.RecognitionParam;
import com.alibaba.dashscope.audio.asr.recognition.RecognitionResult;
import com.alibaba.dashscope.audio.ttsv2.SpeechSynthesisAudioFormat;
import com.alibaba.dashscope.audio.ttsv2.SpeechSynthesisParam;
import com.alibaba.dashscope.audio.ttsv2.SpeechSynthesizer;
import com.alibaba.dashscope.common.ResultCallback;
import com.alibaba.fastjson2.JSON;
import com.si.entity.CorrectionLog;
import com.si.entity.TranslationRecord;
import com.si.mapper.CorrectionLogMapper;
import com.si.mapper.TranslationRecordMapper;
import jakarta.websocket.Session;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.ByteBuffer;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

@Service
@Slf4j
public class AiService {

    @Value("${spring.ai.openai.api-key}")
    private String apiKey;

    private final ChatClient chatClient;
    private final TranslationRecordMapper recordMapper;
    private final CorrectionLogMapper correctionLogMapper;

    private final ConcurrentHashMap<String, Recognition> asrSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Session> wsSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> currentRecordIds = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> lastOriginalTexts = new ConcurrentHashMap<>();
    // 功能3: TTS 开关状态跟踪
    private final ConcurrentHashMap<String, Boolean> ttsEnabledMap = new ConcurrentHashMap<>();
    private final ExecutorService executorService = Executors.newCachedThreadPool();

    @Autowired
    public AiService(ChatClient.Builder chatClientBuilder, TranslationRecordMapper recordMapper, CorrectionLogMapper correctionLogMapper) {
        this.chatClient = chatClientBuilder.build();
        this.recordMapper = recordMapper;
        this.correctionLogMapper = correctionLogMapper;
    }

    // ========== ASR 会话管理 ==========

    public void startAsrSession(String sessionId, Session wsSession) {
        try {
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
        currentRecordIds.remove(sessionId);
        lastOriginalTexts.remove(sessionId);
        ttsEnabledMap.remove(sessionId);
    }

    // ========== 功能3: TTS 开关 ==========

    public void setTtsEnabled(String sessionId, boolean enabled) {
        ttsEnabledMap.put(sessionId, enabled);
        log.info("TTS {} for session: {}", enabled ? "enabled" : "disabled", sessionId);
    }

    // ========== 功能1: 流式翻译 ==========

    public void handleFinalAsrResult(String sessionId, String asrText, Session wsSession) {
        if (wsSession == null || !wsSession.isOpen()) return;

        lastOriginalTexts.put(sessionId, asrText);

        // 先创建 DB 记录
        AtomicLong recordIdHolder = new AtomicLong(-1);
        try {
            TranslationRecord record = new TranslationRecord();
            record.setTaskId(1L);
            record.setOriginalText(asrText);
            record.setTranslatedText("");
            record.setStartTime(System.currentTimeMillis());
            record.setEndTime(System.currentTimeMillis());
            record.setCreatedAt(LocalDateTime.now());
            recordMapper.insert(record);
            recordIdHolder.set(record.getId());
            currentRecordIds.put(sessionId, record.getId());
        } catch (Exception e) {
            log.error("Failed to create translation record in DB", e);
        }

        // 流式翻译：逐 token 推送
        StringBuilder fullTranslation = new StringBuilder();
        try {
            chatClient.prompt()
                    .system("You are an expert simultaneous interpreter. Translate the following English text to Chinese. Return ONLY the translated text without any explanations.")
                    .user(asrText)
                    .stream()
                    .content()
                    .subscribe(token -> {
                        fullTranslation.append(token);
                        sendStreamToken(wsSession, asrText, token, false);
                    }, error -> {
                        log.error("Stream translation failed", error);
                        sendStreamToken(wsSession, asrText, "翻译错误", true);
                        updateRecordTranslation(recordIdHolder.get(), fullTranslation.toString());
                    }, () -> {
                        // 流式翻译完成
                        sendStreamToken(wsSession, asrText, "", true);
                        String finalTranslation = fullTranslation.toString();
                        updateRecordTranslation(recordIdHolder.get(), finalTranslation);

                        // 功能3: TTS 语音合成（翻译完成后立即调用，不等待修正）
                        if (ttsEnabledMap.getOrDefault(sessionId, false) && !finalTranslation.isEmpty()) {
                            textToSpeech(sessionId, finalTranslation);
                        }

                        // 功能2: 翻译完成后自动触发修正检查
                        checkAndCorrectTranslation(sessionId, asrText, finalTranslation, recordIdHolder.get(), wsSession);
                    });
        } catch (Exception e) {
            log.error("Failed to start stream translation", e);
            String translatedText = translateBlocking(asrText);
            sendStreamToken(wsSession, asrText, translatedText, true);
            updateRecordTranslation(recordIdHolder.get(), translatedText);

            // TTS
            if (ttsEnabledMap.getOrDefault(sessionId, false) && !translatedText.isEmpty()) {
                textToSpeech(sessionId, translatedText);
            }
        }
    }

    private void sendStreamToken(Session wsSession, String original, String token, boolean isFinal) {
        if (wsSession == null || !wsSession.isOpen()) return;
        try {
            Map<String, Object> response = new HashMap<>();
            response.put("type", "translation");
            response.put("original", original);
            response.put("token", token);
            response.put("isFinal", isFinal);
            wsSession.getBasicRemote().sendText(JSON.toJSONString(response));
        } catch (Exception e) {
            log.error("Failed to send stream token", e);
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

    private void updateRecordTranslation(long recordId, String translatedText) {
        if (recordId <= 0) return;
        try {
            TranslationRecord record = recordMapper.selectById(recordId);
            if (record != null) {
                record.setTranslatedText(translatedText);
                record.setEndTime(System.currentTimeMillis());
                recordMapper.updateById(record);
            }
        } catch (Exception e) {
            log.error("Failed to update translation record", e);
        }
    }

    private String translateBlocking(String text) {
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

    // ========== 功能2: 历史字幕自动修正 ==========

    private void checkAndCorrectTranslation(String sessionId, String originalText, String translatedText, long recordId, Session wsSession) {
        if (wsSession == null || !wsSession.isOpen()) return;
        if (originalText == null || originalText.trim().isEmpty()) return;
        if (translatedText == null || translatedText.trim().isEmpty()) return;

        try {
            String correctionPrompt = String.format(
                    "You are a translation quality checker. Compare the original English text and its Chinese translation. " +
                    "If the translation is accurate, respond with ONLY 'OK'. " +
                    "If there is a significant error, respond with the corrected translation ONLY (no explanation).\n\n" +
                    "Original: %s\nTranslation: %s",
                    originalText, translatedText
            );

            String correctionResult = chatClient.prompt()
                    .user(correctionPrompt)
                    .call()
                    .content();

            if (correctionResult != null && !"OK".equalsIgnoreCase(correctionResult.trim())
                    && !correctionResult.trim().equals(translatedText.trim())) {

                String correctedText = correctionResult.trim();

                // 推送修正指令给前端
                Map<String, Object> response = new HashMap<>();
                response.put("type", "correction");
                response.put("oldOriginal", originalText);
                response.put("oldTranslated", translatedText);
                response.put("newTranslated", correctedText);
                wsSession.getBasicRemote().sendText(JSON.toJSONString(response));

                // 更新 DB 记录
                if (recordId > 0) {
                    updateRecordTranslation(recordId, correctedText);
                }

                // 记录修正日志
                try {
                    CorrectionLog correctionLog = new CorrectionLog();
                    correctionLog.setRecordId(recordId);
                    correctionLog.setOldTranslatedText(translatedText);
                    correctionLog.setNewTranslatedText(correctedText);
                    correctionLog.setCorrectionReason("Auto quality check correction");
                    correctionLog.setCreatedAt(LocalDateTime.now());
                    correctionLogMapper.insert(correctionLog);
                } catch (Exception e) {
                    log.error("Failed to save correction log", e);
                }

                log.info("Translation corrected for session {}: [{}] -> [{}]", sessionId, translatedText, correctedText);
            }
        } catch (Exception e) {
            log.error("Translation correction check failed", e);
        }
    }

    // ========== 功能3: TTS 语音合成 (CosyVoice) ==========

    /**
     * 使用阿里云 DashScope CosyVoice 进行语音合成
     * 将翻译文本转为 MP3 音频，通过 WebSocket 以 Base64 编码推送给前端播放
     */
    public void textToSpeech(String sessionId, String text) {
        Session wsSession = wsSessions.get(sessionId);
        if (wsSession == null || !wsSession.isOpen()) return;
        if (text == null || text.trim().isEmpty()) return;

        log.info(">>> TTS called for session [{}], text length: {}", sessionId, text.length());

        executorService.submit(() -> {
            SpeechSynthesizer synthesizer = null;
            try {
                SpeechSynthesisParam param = SpeechSynthesisParam.builder()
                        .model("cosyvoice-v1")
                        .voice("longxiaochun")
                        .apiKey(apiKey)
                        .format(SpeechSynthesisAudioFormat.MP3_22050HZ_MONO_256KBPS)
                        .build();

                synthesizer = new SpeechSynthesizer(param, null);
                ByteBuffer audioBuffer = synthesizer.call(text);

                if (audioBuffer != null && audioBuffer.hasRemaining()) {
                    byte[] audioData = new byte[audioBuffer.remaining()];
                    audioBuffer.get(audioData);
                    String base64Audio = Base64.getEncoder().encodeToString(audioData);

                    Map<String, Object> response = new HashMap<>();
                    response.put("type", "tts");
                    response.put("text", text);
                    response.put("audio", base64Audio);
                    wsSession.getBasicRemote().sendText(JSON.toJSONString(response));

                    log.info("TTS audio sent for session: {}, text length: {}, audio size: {} bytes",
                            sessionId, text.length(), audioData.length);
                }
            } catch (Exception e) {
                log.error("TTS failed for session: {}", sessionId, e);
                sendErrorToClient(sessionId, "语音合成失败: " + e.getMessage());
            } finally {
                if (synthesizer != null) {
                    try {
                        synthesizer.getDuplexApi().close(1000, "bye");
                    } catch (Exception e) {
                        log.error("Failed to close TTS synthesizer", e);
                    }
                }
            }
        });
    }
}
