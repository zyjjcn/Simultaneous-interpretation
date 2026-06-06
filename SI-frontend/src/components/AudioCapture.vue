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
      Status: <span :class="{'recording': isRecording}">{{ isRecording ? 'Recording' : 'Stopped' }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onUnmounted } from 'vue';

const isRecording = ref(false);
const captureSystemAudio = ref(false);
let ws: WebSocket | null = null;
let audioContext: AudioContext | null = null;
let mediaStream: MediaStream | null = null;
let scriptProcessor: ScriptProcessorNode | null = null;
let sourceNode: MediaStreamAudioSourceNode | null = null;

const emit = defineEmits<{
  (e: 'translation', data: any): void;
  (e: 'correction', data: any): void;
}>();

const initWebSocket = () => {
  ws = new WebSocket(`ws://${window.location.host}/ws/audio`);
  ws.binaryType = 'arraybuffer';
  
  ws.onopen = () => {
    console.log('WebSocket connected');
  };
  
  ws.onmessage = (event) => {
    if (typeof event.data === 'string') {
      try {
        const data = JSON.parse(event.data);
        if (data.type === 'translation') {
          emit('translation', data);
        } else if (data.type === 'correction') {
          emit('correction', data);
        }
      } catch (e) {
        console.error('Failed to parse WS message', e);
      }
    }
  };
  
  ws.onclose = () => {
    console.log('WebSocket disconnected');
  };
};

const startCapture = async () => {
  try {
    if (!ws || ws.readyState !== WebSocket.OPEN) {
      initWebSocket();
    }
    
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
  } catch (error) {
    console.error('Failed to start audio capture:', error);
    alert('Failed to access microphone or system audio.');
  }
};

const stopCapture = () => {
  isRecording.value = false;
  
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
</style>
