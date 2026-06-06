<template>
  <div class="audio-capture">
    <h2>Real-time Simultaneous Interpretation</h2>
    <div class="controls">
      <button @click="startCapture" :disabled="isRecording">Start Recording</button>
      <button @click="stopCapture" :disabled="!isRecording">Stop Recording</button>
      <label>
        <input type="checkbox" v-model="captureSystemAudio" :disabled="isRecording">
        Capture System Audio (Screen Share)
      </label>
      <label>
        <input type="checkbox" v-model="ttsEnabled" :disabled="isRecording" @change="onTtsToggle">
        TTS Voice Playback
      </label>
    </div>
    <div class="status">
      Status: <span :class="{'recording': isRecording}">{{ statusText }}</span>
      <span v-if="ttsPlaying" class="tts-indicator">🔊 TTS Playing...</span>
    </div>
    <div v-if="errorMessage" class="error">{{ errorMessage }}</div>
  </div>
</template>

<script setup lang="ts">
import { ref, onUnmounted } from 'vue';

const isRecording = ref(false);
const captureSystemAudio = ref(false);
const ttsEnabled = ref(false);
const ttsPlaying = ref(false);
const statusText = ref('Stopped');
const errorMessage = ref('');
let ws: WebSocket | null = null;
let captureAudioContext: AudioContext | null = null;
let ttsAudioContext: AudioContext | null = null;
let mediaStream: MediaStream | null = null;
let scriptProcessor: ScriptProcessorNode | null = null;
let sourceNode: MediaStreamAudioSourceNode | null = null;
// TTS 音频播放队列
let ttsAudioQueue: { buffer: AudioBuffer; text: string }[] = [];
let isPlayingTts = false;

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
      errorMessage.value = 'WebSocket connection failed';
      reject(new Error('WebSocket connection failed'));
    };

    ws.onclose = () => {
      console.log('WebSocket disconnected');
      if (isRecording.value) {
        statusText.value = 'Disconnected';
      }
    };
  });
};

/** 发送 TTS 开关状态给后端 */
const sendTtsToggle = (enabled: boolean) => {
  if (ws && ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify({ type: 'tts_toggle', enabled }));
    console.log('TTS toggle sent:', enabled);
  }
};

const onTtsToggle = () => {
  sendTtsToggle(ttsEnabled.value);
};

/**
 * TTS 语音播放处理（使用 AudioContext 避免浏览器自动播放限制）
 * 接收后端推送的 Base64 编码 MP3 音频，解码后通过 AudioContext 播放
 */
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
    // 确保 AudioContext 已创建且处于 resumed 状态
    if (!ttsAudioContext) {
      ttsAudioContext = new (window.AudioContext || (window as any).webkitAudioContext)();
    }
    if (ttsAudioContext.state === 'suspended') {
      await ttsAudioContext.resume();
    }

    // 将 Base64 MP3 解码为 ArrayBuffer
    const binaryStr = atob(data.audio);
    const len = binaryStr.length;
    const bytes = new Uint8Array(len);
    for (let i = 0; i < len; i++) {
      bytes[i] = binaryStr.charCodeAt(i);
    }

    // 解码为 AudioBuffer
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
    statusText.value = 'Connecting...';

    if (!ws || ws.readyState !== WebSocket.OPEN) {
      await initWebSocket();
    }

    statusText.value = 'Requesting microphone...';

    // 同时初始化 TTS 专用的 AudioContext（用户手势触发，可绕过自动播放限制）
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
    statusText.value = 'Recording';
  } catch (error) {
    console.error('Failed to start audio capture:', error);
    errorMessage.value = 'Failed to access microphone or system audio.';
    statusText.value = 'Error';
    isRecording.value = false;
  }
};

const stopCapture = () => {
  isRecording.value = false;
  statusText.value = 'Stopped';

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

  // 清理 TTS 队列
  ttsAudioQueue = [];
  isPlayingTts = false;
  ttsPlaying.value = false;

  // 不关闭 ttsAudioContext，保持状态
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
  padding: 20px;
  background-color: #f5f5f5;
  border-radius: 8px;
  margin-bottom: 20px;
}
.controls {
  display: flex;
  gap: 15px;
  margin-bottom: 15px;
  align-items: center;
  flex-wrap: wrap;
}
button {
  padding: 8px 16px;
  border: none;
  border-radius: 4px;
  background-color: #4CAF50;
  color: white;
  cursor: pointer;
}
button:disabled {
  background-color: #cccccc;
  cursor: not-allowed;
}
.status .recording {
  color: red;
  font-weight: bold;
}
.tts-indicator {
  margin-left: 12px;
  color: #2196F3;
  font-weight: bold;
  animation: pulse 1s infinite;
}
@keyframes pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.5; }
}
.error {
  margin-top: 10px;
  padding: 8px 12px;
  background-color: #ffebee;
  color: #c62828;
  border-radius: 4px;
  font-size: 0.9em;
}
label {
  display: flex;
  align-items: center;
  gap: 5px;
  cursor: pointer;
  font-size: 0.9em;
}
</style>