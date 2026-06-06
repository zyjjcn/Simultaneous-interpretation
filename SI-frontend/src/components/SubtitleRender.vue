<template>
  <div class="subtitle-container">
    <h3>Subtitles</h3>
    <div class="subtitles" ref="subtitleBox">
      <div v-for="(sub, index) in subtitles" :key="index" class="subtitle-line">
        <span class="original">{{ sub.original }}</span>
        <span class="translated">{{ sub.translated }}</span>
      </div>
      <div v-if="intermediateText" class="subtitle-line intermediate">
        <span class="original">{{ intermediateText }}</span>
        <span class="translating">Translating...</span>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, nextTick } from 'vue';

export interface Subtitle {
  id: string;
  original: string;
  translated: string;
}

const props = defineProps<{
  subtitles: Subtitle[]
  intermediateText?: string
}>();

const subtitleBox = ref<HTMLElement | null>(null);

// Auto scroll to bottom
watch(() => [props.subtitles, props.intermediateText], async () => {
  await nextTick();
  if (subtitleBox.value) {
    subtitleBox.value.scrollTop = subtitleBox.value.scrollHeight;
  }
}, { deep: true });

</script>

<style scoped>
.subtitle-container {
  border: 1px solid #ddd;
  border-radius: 8px;
  padding: 15px;
  background-color: #1e1e1e;
  color: #fff;
  height: 400px;
  display: flex;
  flex-direction: column;
}
.subtitles {
  flex-grow: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.subtitle-line {
  display: flex;
  flex-direction: column;
  padding: 10px;
  background-color: rgba(255, 255, 255, 0.1);
  border-radius: 6px;
}
.subtitle-line.intermediate {
  opacity: 0.6;
}
.original {
  font-size: 0.9em;
  color: #aaa;
  margin-bottom: 5px;
}
.translated {
  font-size: 1.2em;
  font-weight: bold;
  color: #4CAF50;
}
.translating {
  font-size: 1.2em;
  font-weight: bold;
  color: #FFC107;
  font-style: italic;
}
</style>
