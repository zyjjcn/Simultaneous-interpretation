<script setup lang="ts">
import { ref } from 'vue'
import AudioCapture from './components/AudioCapture.vue'
import SubtitleRender, { type Subtitle } from './components/SubtitleRender.vue'

const subtitles = ref<Subtitle[]>([])
const intermediateText = ref('')

const handleTranslation = (data: any) => {
  if (data.isFinal) {
    intermediateText.value = ''
    subtitles.value.push({
      id: Date.now().toString(),
      original: data.original,
      translated: data.translated
    })
  }
}

const handleIntermediate = (data: any) => {
  intermediateText.value = data.original || ''
}

const handleCorrection = (data: any) => {
  // Find the subtitle to correct and update it
  const index = subtitles.value.findIndex(sub => sub.original === data.oldOriginal)
  if (index !== -1) {
    subtitles.value[index].translated = data.newTranslated
  }
}

const handleError = (data: any) => {
  console.error('Backend error:', data.message)
}
</script>

<template>
  <main class="app-container">
    <AudioCapture 
      @translation="handleTranslation"
      @correction="handleCorrection"
      @intermediate="handleIntermediate"
      @error="handleError"
    />
    <SubtitleRender :subtitles="subtitles" :intermediate-text="intermediateText" />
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
