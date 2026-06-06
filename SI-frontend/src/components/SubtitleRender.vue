<template>
  <div class="subtitle-container">
    <h3>Subtitles</h3>
    <div class="subtitle-list" ref="subtitleListRef">
      <!-- 历史字幕列表 -->
      <div
        v-for="(subtitle, index) in subtitles"
        :key="index"
        class="subtitle-line"
        :class="{ corrected: subtitle.corrected }"
      >
        <span class="original">{{ subtitle.original }}</span>
        <span class="translated">{{ subtitle.translated }}</span>
        <span v-if="subtitle.corrected" class="correction-badge" title="Auto-corrected">✓</span>
      </div>
      <!-- 功能1: 流式翻译 - 当前正在翻译的字幕（逐 token 追加） -->
      <div v-if="streamingSubtitle" class="subtitle-line streaming">
        <span class="original">{{ streamingSubtitle.original }}</span>
        <span class="translated streaming-text">
          {{ streamingSubtitle.translated }}<span class="cursor">|</span>
        </span>
      </div>
      <!-- 中间识别结果 -->
      <div v-if="intermediateText" class="subtitle-line intermediate">
        <span class="original intermediate-text">{{ intermediateText }}</span>
        <span class="translated">...</span>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, nextTick, watch } from 'vue';

interface Subtitle {
  original: string;
  translated: string;
  corrected?: boolean;
}

interface StreamingSubtitle {
  original: string;
  translated: string;
}

const subtitles = ref<Subtitle[]>([]);
const streamingSubtitle = ref<StreamingSubtitle | null>(null);
const intermediateText = ref('');
const subtitleListRef = ref<HTMLElement | null>(null);

const scrollToBottom = () => {
  nextTick(() => {
    if (subtitleListRef.value) {
      subtitleListRef.value.scrollTop = subtitleListRef.value.scrollHeight;
    }
  });
};

/**
 * 功能1: 处理流式翻译消息
 * - isFinal=false: 逐 token 追加到当前流式字幕
 * - isFinal=true: 流式翻译完成，将完整字幕移入历史列表
 */
const handleTranslation = (data: any) => {
  if (data.isFinal) {
    // 流式翻译完成，将当前流式字幕移入历史列表
    if (streamingSubtitle.value && streamingSubtitle.value.translated) {
      subtitles.value.push({
        original: streamingSubtitle.value.original,
        translated: streamingSubtitle.value.translated,
        corrected: false
      });
    }
    streamingSubtitle.value = null;
  } else {
    // 逐 token 追加
    if (!streamingSubtitle.value || streamingSubtitle.value.original !== data.original) {
      // 新句子的第一个 token
      streamingSubtitle.value = {
        original: data.original,
        translated: data.token || ''
      };
    } else {
      // 追加 token
      streamingSubtitle.value = {
        ...streamingSubtitle.value,
        translated: streamingSubtitle.value.translated + (data.token || '')
      };
    }
  }
  scrollToBottom();
};

/**
 * 功能2: 处理修正消息
 * 匹配历史字幕中的原文，更新翻译内容并标记为已修正
 */
const handleCorrection = (data: any) => {
  const { oldOriginal, oldTranslated, newTranslated } = data;
  for (let i = subtitles.value.length - 1; i >= 0; i--) {
    const sub = subtitles.value[i];
    if (sub.original === oldOriginal && sub.translated === oldTranslated) {
      subtitles.value[i] = {
        ...sub,
        translated: newTranslated,
        corrected: true
      };
      break;
    }
  }
  scrollToBottom();
};

const handleIntermediate = (data: any) => {
  intermediateText.value = data.original || '';
  scrollToBottom();
};

const clearAll = () => {
  subtitles.value = [];
  streamingSubtitle.value = null;
  intermediateText.value = '';
};

defineExpose({
  handleTranslation,
  handleCorrection,
  handleIntermediate,
  clearAll
});
</script>

<style scoped>
.subtitle-container {
  padding: 20px;
  background-color: #1a1a2e;
  border-radius: 8px;
  color: #e0e0e0;
}
h3 {
  margin-top: 0;
  color: #ffffff;
}
.subtitle-list {
  max-height: 400px;
  overflow-y: auto;
  padding: 10px;
  background-color: #16213e;
  border-radius: 4px;
}
.subtitle-line {
  display: flex;
  justify-content: space-between;
  padding: 8px 12px;
  margin-bottom: 4px;
  border-radius: 4px;
  background-color: #0f3460;
}
.subtitle-line.corrected {
  border-left: 3px solid #ffc107;
  background-color: #1a3a1a;
}
.subtitle-line.streaming {
  border-left: 3px solid #4CAF50;
  background-color: #1a3a1a;
}
.subtitle-line.intermediate {
  opacity: 0.6;
  font-style: italic;
}
.original {
  flex: 1;
  color: #a0a0a0;
  font-size: 0.9em;
  padding-right: 15px;
}
.translated {
  flex: 1;
  color: #ffffff;
  font-weight: 500;
  text-align: right;
}
.streaming-text {
  color: #4CAF50;
}
.cursor {
  animation: blink 0.7s infinite;
  color: #4CAF50;
}
@keyframes blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0; }
}
.intermediate-text {
  color: #888;
}
.correction-badge {
  color: #ffc107;
  font-size: 0.8em;
  margin-left: 5px;
}
</style>
