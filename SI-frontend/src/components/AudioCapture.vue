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
    </div>
    <div class="status">
      Status: <span :class="{'recording': isRecording}">{{ statusText }}</span>
    </div>
    <div v-if="errorMessage" class="error">{{ errorMessage }}</div>
  </div>
</template>

<script setup lang="ts">
import { ref, onUnmounted } from 'vue';

const isRecording = ref(false);
const captureSystemAudio = ref(false);
const statusText = ref('Stopped');
const errorMessage = ref('');
let ws: WebSocket | null = null;
let audioContext: AudioContext | null = null;
let mediaStream: MediaStream | null = null;
let scriptProcessor: ScriptProcessorNode | null = null;
let sourceNode: MediaStreamAudioSourceNode | null = null;

const emit = defineEmits<{
  (e: 'translation', data: any): void;
  (e: 'correction', data: any): void;
  (e: 'intermediate', data: any): void;
  (e: 'error', data: any): void;
}>();

const initWebSocket = (): Promise<void> => {
  return new Promise((resolve, reject) => {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    ws = new WebSocket(`${protocol}//${window.location.host}/ws/audio`);
    ws.binaryType = 'arraybuffer';

    ws.onopen = () => {
      console.log('WebSocket connected');
      errorMessage.value = '';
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

const startCapture = async () => {
  try {
    errorMessage.value = '';
    statusText.value = 'Connecting...';

    // 确保 WebSocket 连接建立后再开始采集
    if (!ws || ws.readyState !== WebSocket.OPEN) {
      await initWebSocket();
    }

    statusText.value = 'Requesting microphone...';

    // Get audio stream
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

    audioContext = new (window.AudioContext || (window as any).webkitAudioContext)({
      sampleRate: 16000 // Paraformer requires 16kHz
    });

    sourceNode = audioContext.createMediaStreamSource(mediaStream);

    // Use ScriptProcessorNode to capture raw PCM data
    scriptProcessor = audioContext.createScriptProcessor(4096, 1, 1);

    scriptProcessor.onaudioprocess = (e) => {
      if (!isRecording.value) return;

      const inputData = e.inputBuffer.getChannelData(0);
      const pcmData = new Int16Array(inputData.length);

      // Convert float32 to int16
      for (let i = 0; i < inputData.length; i++) {
        const s = Math.max(-1, Math.min(1, inputData[i]));
        pcmData[i] = s < 0 ? s * 0x8000 : s * 0x7FFF;
      }

      // Send over WebSocket
      if (ws && ws.readyState === WebSocket.OPEN) {
        ws.send(pcmData.buffer);
      }
    };

    sourceNode.connect(scriptProcessor);
    scriptProcessor.connect(audioContext.destination);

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

  if (scriptProcessor && audioContext) {
    scriptProcessor.disconnect();
    sourceNode?.disconnect();
  }

  if (mediaStream) {
    mediaStream.getTracks().forEach(track => track.stop());
  }

  if (ws) {
    ws.close();
    ws = null;
  }
};

onUnmounted(() => {
  stopCapture();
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
.error {
  margin-top: 10px;
  padding: 8px 12px;
  background-color: #ffebee;
  color: #c62828;
  border-radius: 4px;
  font-size: 0.9em;
}
</style>
