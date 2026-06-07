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
import jakarta.annotation.PreDestroy;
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
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

@Service
@Slf4j
public class AiService {

    // ========== 常量 ==========
    private static final int MAX_TEXT_LENGTH = 2000;
    private static final int MAX_AUDIO_FRAME_SIZE = 64 * 1024; // 64KB
    private static final int ASR_THREAD_POOL_SIZE = 10;
    private static final int TTS_THREAD_POOL_SIZE = 4;
    private static final int ASR_CALL_TIMEOUT_SECONDS = 300;
    private static final int STREAM_TRANSLATE_TIMEOUT_SECONDS = 30;
    private static final int TTS_TIMEOUT_SECONDS = 30;

    // ========== 配置 ==========
    @Value("${spring.ai.openai.api-key}")
    private String apiKey;

    private final ChatClient chatClient;
    private final TranslationRecordMapper recordMapper;
    private final CorrectionLogMapper correctionLogMapper;

    // ========== 会话存储 ==========
    private final ConcurrentHashMap<String, Recognition> asrSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Session> wsSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> currentRecordIds = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> lastOriginalTexts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> ttsEnabledMap = new ConcurrentHashMap<>();

    // ========== 线程池（带名称前缀，便于日志定位） ==========
    private final ExecutorService asrExecutor = Executors.newFixedThreadPool(ASR_THREAD_POOL_SIZE,
            r -> new Thread(r, "asr-worker"));
    private final ExecutorService ttsExecutor = Executors.newFixedThreadPool(TTS_THREAD_POOL_SIZE,
            r -> new Thread(r, "tts-worker"));

    @Autowired
    public AiService(ChatClient.Builder chatClientBuilder,
                     TranslationRecordMapper recordMapper,
                     CorrectionLogMapper correctionLogMapper) {
        this.chatClient = chatClientBuilder.build();
        this.recordMapper = recordMapper;
        this.correctionLogMapper = correctionLogMapper;
    }

    /**
     * 应用关闭时优雅释放线程池
     */
    @PreDestroy
    public void shutdown() {
        log.info("Shutting down executor services...");
        shutdownExecutor(asrExecutor, "ASR");
        shutdownExecutor(ttsExecutor, "TTS");
    }

    private void shutdownExecutor(ExecutorService executor, String name) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                log.warn("{} executor did not terminate gracefully, forced shutdown", name);
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
            log.warn("{} executor shutdown interrupted", name);
        }
    }

    // ========== ASR 会话管理 ==========

    public void startAsrSession(String sessionId, Session wsSession) {
        // 输入校验
        if (sessionId == null || sessionId.isBlank()) {
            log.error("startAsrSession: sessionId is null or blank");
            return;
        }
        if (wsSession == null) {
            log.error("startAsrSession: wsSession is null for sessionId={}", sessionId);
            return;
        }

        wsSessions.put(sessionId, wsSession);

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
                    if (result == null) return;
                    if (result.getSentence() != null) {
                        String text = result.getSentence().getText();
                        boolean isSentenceEnd = result.isSentenceEnd();
                        if (text != null && !text.isBlank()) {
                            // 文本长度校验
                            if (text.length() > MAX_TEXT_LENGTH) {
                                log.warn("ASR text too long ({} chars), truncating for session: {}", text.length(), sessionId);
                                text = text.substring(0, MAX_TEXT_LENGTH);
                            }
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
            asrExecutor.submit(() -> {
                try {
                    recognizer.call(param, callback);
                } catch (Exception e) {
                    log.error("ASR call failed for session: {}", sessionId, e);
                    sendErrorToClient(sessionId, "ASR启动失败: " + e.getMessage());
                }
            });
        } catch (Exception e) {
            log.error("Failed to start ASR session for sessionId={}", sessionId, e);
            sendErrorToClient(sessionId, "ASR会话创建失败: " + e.getMessage());
            wsSessions.remove(sessionId);
        }
    }

    public void processAudio(String sessionId, byte[] audioData) {
        // 输入校验
        if (sessionId == null || sessionId.isBlank()) {
            log.warn("processAudio: sessionId is null or blank");
            return;
        }
        if (audioData == null || audioData.length == 0) {
            return;
        }
        if (audioData.length > MAX_AUDIO_FRAME_SIZE) {
            log.warn("processAudio: audio frame too large ({} bytes) for session={}", audioData.length, sessionId);
            return;
        }

        Recognition recognizer = asrSessions.get(sessionId);
        if (recognizer == null) {
            log.warn("No ASR session found for sessionId: {}", sessionId);
            return;
        }

        try {
            recognizer.sendAudioFrame(ByteBuffer.wrap(audioData));
        } catch (Exception e) {
            log.error("Failed to send audio frame for sessionId={}", sessionId, e);
        }
    }

    public void endAsrSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }

        Recognition recognizer = asrSessions.remove(sessionId);
        if (recognizer != null) {
            try {
                recognizer.stop();
            } catch (Exception e) {
                log.error("Failed to stop ASR session for sessionId={}", sessionId, e);
            }
        }
        wsSessions.remove(sessionId);
        currentRecordIds.remove(sessionId);
        lastOriginalTexts.remove(sessionId);
        ttsEnabledMap.remove(sessionId);
    }

    // ========== TTS 开关 ==========

    public void setTtsEnabled(String sessionId, boolean enabled) {
        if (sessionId == null || sessionId.isBlank()) {
            log.warn("setTtsEnabled: sessionId is null or blank");
            return;
        }
        ttsEnabledMap.put(sessionId, enabled);
        log.info("TTS {} for session: {}", enabled ? "enabled" : "disabled", sessionId);
    }

    // ========== 流式翻译 ==========

    public void handleFinalAsrResult(String sessionId, String asrText, Session wsSession) {
        if (sessionId == null || sessionId.isBlank()) {
            log.warn("handleFinalAsrResult: sessionId is null or blank");
            return;
        }
        if (asrText == null || asrText.isBlank()) {
            log.debug("handleFinalAsrResult: empty ASR text for session={}", sessionId);
            return;
        }
        if (wsSession == null || !wsSession.isOpen()) {
            log.warn("handleFinalAsrResult: wsSession is null or closed for session={}", sessionId);
            return;
        }
        // 文本长度限制 — 使用 final 副本确保 lambda 中可用
        final String finalAsrText;
        if (asrText.length() > MAX_TEXT_LENGTH) {
            log.warn("ASR text truncated for session={}: {} chars", sessionId, asrText.length());
            finalAsrText = asrText.substring(0, MAX_TEXT_LENGTH);
        } else {
            finalAsrText = asrText;
        }

        lastOriginalTexts.put(sessionId, finalAsrText);

        // 创建 DB 记录
        AtomicLong recordIdHolder = new AtomicLong(-1);
        try {
            TranslationRecord record = new TranslationRecord();
            record.setTaskId(1L);
            record.setOriginalText(finalAsrText);
            record.setTranslatedText("");
            record.setStartTime(System.currentTimeMillis());
            record.setEndTime(System.currentTimeMillis());
            record.setCreatedAt(LocalDateTime.now());
            recordMapper.insert(record);
            recordIdHolder.set(record.getId());
            currentRecordIds.put(sessionId, record.getId());
        } catch (Exception e) {
            log.error("Failed to create translation record in DB for session={}", sessionId, e);
        }

        // 流式翻译：逐 token 推送
        StringBuilder fullTranslation = new StringBuilder();
        try {
            chatClient.prompt()
                    .system("You are an expert simultaneous interpreter. Translate the following English text to Chinese. Return ONLY the translated text without any explanations.")
                    .user(finalAsrText)
                    .stream()
                    .content()
                    .subscribe(token -> {
                        fullTranslation.append(token);
                        sendStreamToken(wsSession, finalAsrText, token, false);
                    }, error -> {
                        log.error("Stream translation failed for session={}", sessionId, error);
                        sendStreamToken(wsSession, finalAsrText, "翻译错误", true);
                        updateRecordTranslation(recordIdHolder.get(), "翻译错误");
                    }, () -> {
                        // 流式翻译完成
                        sendStreamToken(wsSession, finalAsrText, "", true);
                        String finalTranslation = fullTranslation.toString();
                        if (finalTranslation.isBlank()) {
                            finalTranslation = "翻译无结果";
                        }
                        updateRecordTranslation(recordIdHolder.get(), finalTranslation);

                        // TTS 语音合成
                        if (ttsEnabledMap.getOrDefault(sessionId, false) && !finalTranslation.isEmpty()) {
                            textToSpeech(sessionId, finalTranslation);
                        }

                        // 翻译完成后自动触发修正检查
                        checkAndCorrectTranslation(sessionId, finalAsrText, finalTranslation, recordIdHolder.get(), wsSession);
                    });
        } catch (Exception e) {
            log.error("Failed to start stream translation for session={}", sessionId, e);
            String translatedText = translateBlocking(asrText);
            sendStreamToken(wsSession, asrText, translatedText, true);
            updateRecordTranslation(recordIdHolder.get(), translatedText);

            if (ttsEnabledMap.getOrDefault(sessionId, false) && !translatedText.isEmpty()) {
                textToSpeech(sessionId, translatedText);
            }
        }
    }

    private void sendStreamToken(Session wsSession, String original, String token, boolean isFinal) {
        if (wsSession == null || !wsSession.isOpen()) return;
        try {
            // 校验 token 不为 null
            String safeToken = token == null ? "" : token;
            Map<String, Object> response = new HashMap<>();
            response.put("type", "translation");
            response.put("original", original);
            response.put("token", safeToken);
            response.put("isFinal", isFinal);
            wsSession.getBasicRemote().sendText(JSON.toJSONString(response));
        } catch (Exception e) {
            log.error("Failed to send stream token", e);
        }
    }

    private void sendIntermediateResult(Session wsSession, String text) {
        if (wsSession == null || !wsSession.isOpen()) return;
        if (text == null || text.isBlank()) return;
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
        if (sessionId == null || sessionId.isBlank()) return;
        Session session = wsSessions.get(sessionId);
        if (session == null || !session.isOpen()) return;
        try {
            Map<String, Object> response = new HashMap<>();
            response.put("type", "error");
            response.put("message", errorMessage != null ? errorMessage : "未知错误");
            session.getBasicRemote().sendText(JSON.toJSONString(response));
        } catch (Exception e) {
            log.error("Failed to send error to client for sessionId={}", sessionId, e);
        }
    }

    private void updateRecordTranslation(long recordId, String translatedText) {
        if (recordId <= 0) return;
        try {
            TranslationRecord record = recordMapper.selectById(recordId);
            if (record != null) {
                record.setTranslatedText(translatedText != null ? translatedText : "翻译失败");
                record.setEndTime(System.currentTimeMillis());
                recordMapper.updateById(record);
            }
        } catch (Exception e) {
            log.error("Failed to update translation record id={}", recordId, e);
        }
    }

    private String translateBlocking(String text) {
        if (text == null || text.isBlank()) return "无输入文本";
        try {
            return chatClient.prompt()
                    .system("You are an expert simultaneous interpreter. Translate the following English text to Chinese. Return ONLY the translated text without any explanations.")
                    .user(text)
                    .call()
                    .content();
        } catch (Exception e) {
            log.error("Blocking translation failed for text length={}", text.length(), e);
            return "翻译错误";
        }
    }

    // ========== 历史字幕自动修正 ==========

    private void checkAndCorrectTranslation(String sessionId, String originalText,
                                            String translatedText, long recordId, Session wsSession) {
        if (wsSession == null || !wsSession.isOpen()) {
            log.debug("checkAndCorrectTranslation: wsSession not available for session={}", sessionId);
            return;
        }
        if (originalText == null || originalText.isBlank()) return;
        if (translatedText == null || translatedText.isBlank()) return;
        // 文本太短跳过修正检查
        if (originalText.length() < 3) return;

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

            if (correctionResult == null) return;

            String trimmed = correctionResult.trim();
            if ("OK".equalsIgnoreCase(trimmed) || trimmed.equals(translatedText.trim())) {
                return; // 翻译正确，无需修正
            }

            String correctedText = trimmed;
            // 修正文本长度限制
            if (correctedText.length() > MAX_TEXT_LENGTH) {
                correctedText = correctedText.substring(0, MAX_TEXT_LENGTH);
            }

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
                log.error("Failed to save correction log for recordId={}", recordId, e);
            }

            log.info("Translation corrected for session {}: [{}] -> [{}]",
                    sessionId, translatedText, correctedText);
        } catch (Exception e) {
            log.error("Translation correction check failed for session={}", sessionId, e);
        }
    }

    // ========== TTS 语音合成 (CosyVoice) ==========

    /**
     * 使用阿里云 DashScope CosyVoice 进行语音合成
     * 将翻译文本转为 MP3 音频，通过 WebSocket 以 Base64 编码推送给前端播放
     */
    public void textToSpeech(String sessionId, String text) {
        if (sessionId == null || sessionId.isBlank()) {
            log.warn("textToSpeech: sessionId is null or blank");
            return;
        }
        if (text == null || text.isBlank()) {
            log.debug("textToSpeech: empty text for session={}", sessionId);
            return;
        }
        // 文本长度限制
        if (text.length() > MAX_TEXT_LENGTH) {
            log.warn("textToSpeech: text too long ({} chars), truncating for session={}", text.length(), sessionId);
            text = text.substring(0, MAX_TEXT_LENGTH);
        }

        Session wsSession = wsSessions.get(sessionId);
        if (wsSession == null || !wsSession.isOpen()) {
            log.warn("textToSpeech: wsSession not available for session={}", sessionId);
            return;
        }

        log.info(">>> TTS called for session [{}], text length: {}", sessionId, text.length());

        final String ttsText = text;
        ttsExecutor.submit(() -> {
            SpeechSynthesizer synthesizer = null;
            try {
                SpeechSynthesisParam param = SpeechSynthesisParam.builder()
                        .model("cosyvoice-v1")
                        .voice("longxiaochun")
                        .apiKey(apiKey)
                        .format(SpeechSynthesisAudioFormat.MP3_22050HZ_MONO_256KBPS)
                        .build();

                synthesizer = new SpeechSynthesizer(param, null);
                ByteBuffer audioBuffer = synthesizer.call(ttsText);

                if (audioBuffer == null || !audioBuffer.hasRemaining()) {
                    log.warn("TTS returned empty audio for session={}", sessionId);
                    return;
                }

                byte[] audioData = new byte[audioBuffer.remaining()];
                audioBuffer.get(audioData);
                String base64Audio = Base64.getEncoder().encodeToString(audioData);

                // 检查 WebSocket 会话是否仍然有效
                Session currentSession = wsSessions.get(sessionId);
                if (currentSession == null || !currentSession.isOpen()) {
                    log.debug("TTS: wsSession closed before sending for session={}", sessionId);
                    return;
                }

                Map<String, Object> response = new HashMap<>();
                response.put("type", "tts");
                response.put("text", ttsText);
                response.put("audio", base64Audio);
                currentSession.getBasicRemote().sendText(JSON.toJSONString(response));

                log.info("TTS audio sent for session: {}, text length: {}, audio size: {} bytes",
                        sessionId, ttsText.length(), audioData.length);
            } catch (Exception e) {
                log.error("TTS failed for session: {}", sessionId, e);
                sendErrorToClient(sessionId, "语音合成失败: " + e.getMessage());
            } finally {
                if (synthesizer != null) {
                    try {
                        synthesizer.getDuplexApi().close(1000, "bye");
                    } catch (Exception e) {
                        log.error("Failed to close TTS synthesizer for session={}", sessionId, e);
                    }
                }
            }
        });
    }
}