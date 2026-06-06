<script setup lang="ts">
import { ref } from 'vue'
import AudioCapture from './components/AudioCapture.vue'
import SubtitleRender from './components/SubtitleRender.vue'

const subtitleRef = ref<InstanceType<typeof SubtitleRender> | null>(null)

const handleTranslation = (data: any) => {
  subtitleRef.value?.handleTranslation(data)
}

const handleCorrection = (data: any) => {
  subtitleRef.value?.handleCorrection(data)
}

const handleIntermediate = (data: any) => {
  subtitleRef.value?.handleIntermediate(data)
}

const handleError = (data: any) => {
  console.error('Backend error:', data.message)
}

const handleTts = (data: any) => {
  console.log('TTS event:', data.text ? `playing: ${data.text.substring(0, 20)}...` : data)
}
</script>

<template>
  <main class="app-container">
    <AudioCapture 
      @translation="handleTranslation"
      @correction="handleCorrection"
      @intermediate="handleIntermediate"
      @error="handleError"
      @tts="handleTts"
    />
    <SubtitleRender ref="subtitleRef" />
  </main>
</template>

<style>
body {
  font-family: Arial, sans-serif;
  margin: 0;
  padding: 0;
  background-color: #fafafa;
}
.app-container {
  max-width: 800px;
  margin: 40px auto;
  padding: 0 20px;
}
</style>
