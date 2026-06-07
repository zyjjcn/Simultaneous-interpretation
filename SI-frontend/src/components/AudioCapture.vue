<template>
  <div class="audio-capture">
    <!-- 录音控制区 -->
    <div class="section">
      <div class="section-header">
        <svg class="section-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
          <path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"/>
          <path d="M19 10v2a7 7 0 0 1-14 0v-2"/>
          <line x1="12" y1="19" x2="12" y2="23"/>
          <line x1="8" y1="23" x2="16" y2="23"/>
        </svg>
        <span class="section-title">语音采集</span>
      </div>

      <div class="btn-group">
        <button class="btn btn-start" @click="startCapture" :disabled="isRecording">
          <svg viewBox="0 0 24 24" fill="currentColor" width="16" height="16">
            <circle cx="12" cy="12" r="8"/>
          </svg>
          {{ isRecording ? '录音中...' : '开始录音' }}
        </button>
        <button class="btn btn-stop" @click="stopCapture" :disabled="!isRecording">
          <svg viewBox="0 0 24 24" fill="currentColor" width="16" height="16">
            <rect x="6" y="6" width="12" height="12" rx="2"/>
          </svg>
          停止录音
        </button>
      </div>
    </div>

    <!-- 音源选择 -->
    <div class="section">
      <div class="section-header">
        <svg class="section-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
          <path d="M3 18v-6a9 9 0 0 1 18 0v6"/>
          <path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/>
        </svg>
        <span class="section-title">音源设置</span>
      </div>

      <div class="option-list">
        <label class="option-item" :class="{ disabled: isRecording }">
          <span class="option-label">系统内录（屏幕共享）</span>
          <div class="toggle-switch">
            <input type="checkbox" v-model="captureSystemAudio" :disabled="isRecording">
            <span class="toggle-slider"></span>
          </div>
        </label>
        <label class="option-item" :class="{ disabled: isRecording }">
          <span class="option-label">TTS 语音播报</span>
          <div class="toggle-switch">
            <input type="checkbox" v-model="ttsEnabled" :disabled="isRecording" @change="onTtsToggle">
            <span class="toggle-slider"></span>
          </div>
        </label>
      </div>
    </div>

    <!-- 状态栏 -->
    <div class="status-bar">
      <div class="status-dot" :class="statusDotClass"></div>
      <span class="status-text" :class="{ 'status-recording': isRecording }">{{ statusText }}</span>
      <span v-if="ttsPlaying" class="tts-badge">
        <svg viewBox="0 0 24 24" fill="currentColor" width="14" height="14">
          <path d="M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z"/>
        </svg>
        播放中
      </span>
    </div>

    <!-- 错误提示 -->
    <transition name="fade">
      <div v-if="errorMessage" class="error-toast">
        <svg viewBox="0 0 24 24" fill="currentColor" width="16" height="16">
          <path d="M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z"/>
        </svg>
        <span>{{ errorMessage }}</span>
      </div>
    </transition>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onUnmounted } from 'vue';

const isRecording = ref(false);
const captureSystemAudio = ref(false);
const ttsEnabled = ref(false);
const ttsPlaying = ref(false);
const statusText = ref('未连接');
const errorMessage = ref('');
let ws: WebSocket | null = null;
let captureAudioContext: AudioContext | null = null;
let ttsAudioContext: AudioContext | null = null;
let mediaStream: MediaStream | null = null;
let scriptProcessor: ScriptProcessorNode | null = null;
let sourceNode: MediaStreamAudioSourceNode | null = null;
let ttsAudioQueue: { buffer: AudioBuffer; text: string }[] = [];
let isPlayingTts = false;

const statusDotClass = computed(() => {
  if (isRecording.value) return 'dot-recording';
  if (statusText.value === '未连接') return 'dot-idle';
  return 'dot-connecting';
});

const emit = defineEmits<{
  (e: 'translation', data: any): void;
  (e: 'correction', data: any): void;
  (e: 'intermediate', data: any): void;
  (e: 'error', data: any): void;
  (e: 'tts', data: any): void;
}>();

const initWebSocket = (): Promise<void> => {
  return new Promise((resolve, reject) => {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    ws = new WebSocket(`${protocol}//${window.location.host}/ws/audio`);
    ws.binaryType = 'arraybuffer';

    ws.onopen = () => {
      console.log('WebSocket connected');
      errorMessage.value = '';
      sendTtsToggle(ttsEnabled.value);
      resolve();
    };

    ws.onmessage = (event) => {
      if (typeof event.data === 'string') {
        try {
          const data = JSON.parse(event.data);
          if (data.type === 'translation') {
            emit('translation', data);
          } else if (data.type === 'correction') {
            emit('correction', data);
          } else if (data.type === 'intermediate') {
            emit('intermediate', data);
          } else if (data.type === 'error') {
            errorMessage.value = data.message;
            emit('error', data);
          } else if (data.type === 'tts') {
            handleTtsMessage(data);
          }
        } catch (e) {
          console.error('Failed to parse WS message', e);
        }
      }
    };

    ws.onerror = () => {
      errorMessage.value = 'WebSocket 连接失败';
      reject(new Error('WebSocket connection failed'));
    };

    ws.onclose = () => {
      console.log('WebSocket disconnected');
      if (isRecording.value) {
        statusText.value = '连接断开';
      }
    };
  });
};

const sendTtsToggle = (enabled: boolean) => {
  if (ws && ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify({ type: 'tts_toggle', enabled }));
    console.log('TTS toggle sent:', enabled);
  }
};

const onTtsToggle = () => {
  sendTtsToggle(ttsEnabled.value);
};

const handleTtsMessage = async (data: any) => {
  console.log('TTS data received, text:', data.text?.substring(0, 30));
  emit('tts', data);

  if (!ttsEnabled.value) {
    console.log('TTS disabled, skipping playback');
    return;
  }

  if (!data.audio) {
    console.warn('TTS data has no audio field');
    return;
  }

  try {
    if (!ttsAudioContext) {
      ttsAudioContext = new (window.AudioContext || (window as any).webkitAudioContext)();
    }
    if (ttsAudioContext.state === 'suspended') {
      await ttsAudioContext.resume();
    }

    const binaryStr = atob(data.audio);
    const len = binaryStr.length;
    const bytes = new Uint8Array(len);
    for (let i = 0; i < len; i++) {
      bytes[i] = binaryStr.charCodeAt(i);
    }

    const audioBuffer = await ttsAudioContext.decodeAudioData(bytes.buffer);
    ttsAudioQueue.push({ buffer: audioBuffer, text: data.text });
    playNextTts();
  } catch (err) {
    console.error('TTS playback error:', err);
    errorMessage.value = '语音播放失败: ' + (err as Error).message;
  }
};

const playNextTts = () => {
  if (isPlayingTts || ttsAudioQueue.length === 0 || !ttsAudioContext) return;
  isPlayingTts = true;
  ttsPlaying.value = true;

  const item = ttsAudioQueue.shift()!;
  const source = ttsAudioContext.createBufferSource();
  source.buffer = item.buffer;
  source.connect(ttsAudioContext.destination);

  source.onended = () => {
    isPlayingTts = false;
    ttsPlaying.value = false;
    playNextTts();
  };

  source.start(0);
  console.log('TTS playing:', item.text?.substring(0, 30));
};

const startCapture = async () => {
  try {
    errorMessage.value = '';
    statusText.value = '连接中...';

    if (!ws || ws.readyState !== WebSocket.OPEN) {
      await initWebSocket();
    }

    statusText.value = '请求麦克风...';

    if (!ttsAudioContext) {
      ttsAudioContext = new (window.AudioContext || (window as any).webkitAudioContext)();
    }
    if (ttsAudioContext.state === 'suspended') {
      await ttsAudioContext.resume();
    }

    if (captureSystemAudio.value) {
      mediaStream = await navigator.mediaDevices.getDisplayMedia({
        video: true,
        audio: true
      });
    } else {
      mediaStream = await navigator.mediaDevices.getUserMedia({
        audio: true
      });
    }

    captureAudioContext = new (window.AudioContext || (window as any).webkitAudioContext)({
      sampleRate: 16000
    });

    sourceNode = captureAudioContext.createMediaStreamSource(mediaStream);
    scriptProcessor = captureAudioContext.createScriptProcessor(4096, 1, 1);

    scriptProcessor.onaudioprocess = (e) => {
      if (!isRecording.value) return;

      const inputData = e.inputBuffer.getChannelData(0);
      const pcmData = new Int16Array(inputData.length);

      for (let i = 0; i < inputData.length; i++) {
        const s = Math.max(-1, Math.min(1, inputData[i]));
        pcmData[i] = s < 0 ? s * 0x8000 : s * 0x7FFF;
      }

      if (ws && ws.readyState === WebSocket.OPEN) {
        ws.send(pcmData.buffer);
      }
    };

    sourceNode.connect(scriptProcessor);
    scriptProcessor.connect(captureAudioContext.destination);

    isRecording.value = true;
    statusText.value = '录音中';
  } catch (error) {
    console.error('Failed to start audio capture:', error);
    errorMessage.value = '无法访问麦克风或系统音频';
    statusText.value = '错误';
    isRecording.value = false;
  }
};

const stopCapture = () => {
  isRecording.value = false;
  statusText.value = '已停止';

  if (scriptProcessor && captureAudioContext) {
    scriptProcessor.disconnect();
    sourceNode?.disconnect();
  }

  if (mediaStream) {
    mediaStream.getTracks().forEach(track => track.stop());
  }

  if (captureAudioContext) {
    captureAudioContext.close();
    captureAudioContext = null;
  }

  if (ws) {
    ws.close();
    ws = null;
  }

  ttsAudioQueue = [];
  isPlayingTts = false;
  ttsPlaying.value = false;
};

onUnmounted(() => {
  stopCapture();
  if (ttsAudioContext) {
    ttsAudioContext.close();
    ttsAudioContext = null;
  }
});
</script>

<style scoped>
.audio-capture {
  background: #fff;
  border-radius: 8px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  height: 100%;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}

/* ===== 分区样式 ===== */
.section {
  padding: 16px 20px;
  border-bottom: 1px solid #f0f0f0;
}

.section:last-of-type {
  border-bottom: none;
}

.section-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
}

.section-icon {
  width: 18px;
  height: 18px;
  color: #07C160;
  flex-shrink: 0;
}

.section-title {
  font-size: 13px;
  font-weight: 600;
  color: #333;
  letter-spacing: 0.3px;
}

/* ===== 按钮组 ===== */
.btn-group {
  display: flex;
  gap: 10px;
}

.btn {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 10px 16px;
  border: none;
  border-radius: 6px;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.2s ease;
  font-family: inherit;
  letter-spacing: 0.3px;
}

.btn svg {
  flex-shrink: 0;
}

.btn-start {
  background: #07C160;
  color: #fff;
}

.btn-start:hover:not(:disabled) {
  background: #06ad56;
}

.btn-start:disabled {
  background: #e0e0e0;
  color: #999;
  cursor: not-allowed;
}

.btn-stop {
  background: #f5f5f5;
  color: #666;
  border: 1px solid #e0e0e0;
}

.btn-stop:hover:not(:disabled) {
  background: #ededed;
  color: #333;
}

.btn-stop:disabled {
  background: #f5f5f5;
  color: #ccc;
  border-color: #f0f0f0;
  cursor: not-allowed;
}

/* ===== 选项列表 ===== */
.option-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.option-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s ease;
}

.option-item:hover:not(.disabled) {
  background: #f5f5f5;
}

.option-item.disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.option-label {
  font-size: 13px;
  color: #333;
}

/* ===== 开关组件 ===== */
.toggle-switch {
  position: relative;
  width: 40px;
  height: 22px;
  flex-shrink: 0;
}

.toggle-switch input {
  opacity: 0;
  width: 0;
  height: 0;
  position: absolute;
}

.toggle-slider {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: #ccc;
  border-radius: 22px;
  transition: all 0.25s ease;
  cursor: pointer;
}

.toggle-slider::before {
  content: '';
  position: absolute;
  width: 18px;
  height: 18px;
  left: 2px;
  bottom: 2px;
  background: #fff;
  border-radius: 50%;
  transition: all 0.25s ease;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.15);
}

.toggle-switch input:checked + .toggle-slider {
  background: #07C160;
}

.toggle-switch input:checked + .toggle-slider::before {
  transform: translateX(18px);
}

.toggle-switch input:disabled + .toggle-slider {
  cursor: not-allowed;
  opacity: 0.6;
}

/* ===== 状态栏 ===== */
.status-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 20px;
  background: #fafafa;
  border-top: 1px solid #f0f0f0;
  margin-top: auto;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.dot-idle {
  background: #ccc;
}

.dot-connecting {
  background: #faad14;
  animation: pulse-dot 1.2s infinite;
}

.dot-recording {
  background: #ff4d4f;
  animation: pulse-dot 1s infinite;
}

@keyframes pulse-dot {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.6; transform: scale(0.85); }
}

.status-text {
  font-size: 12px;
  color: #999;
}

.status-recording {
  color: #ff4d4f;
  font-weight: 500;
}

.tts-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-left: auto;
  padding: 2px 8px;
  background: #e6f7ff;
  color: #1890ff;
  border-radius: 10px;
  font-size: 11px;
  font-weight: 500;
  animation: pulse-dot 1.5s infinite;
}

/* ===== 错误提示 ===== */
.error-toast {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  background: #fff2f0;
  color: #ff4d4f;
  font-size: 12px;
  border-top: 1px solid #ffccc7;
}

.error-toast svg {
  flex-shrink: 0;
}

/* ===== 过渡动画 ===== */
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.25s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
