<template>
  <div class="subtitle-container">
    <!-- 标题栏 -->
    <div class="subtitle-header">
      <svg class="header-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
        <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>
      </svg>
      <span class="header-title">字幕</span>
      <span class="header-count" v-if="subtitles.length > 0">{{ subtitles.length }}</span>
    </div>

    <!-- 字幕列表 -->
    <div class="subtitle-list" ref="subtitleListRef">
      <!-- 空状态 -->
      <div v-if="subtitles.length === 0 && !streamingSubtitle && !intermediateText" class="empty-state">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1" width="48" height="48">
          <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>
        </svg>
        <p>等待语音输入...</p>
        <span>开始录音后，翻译字幕将在此显示</span>
      </div>

      <!-- 历史字幕 -->
      <div
        v-for="(subtitle, index) in subtitles"
        :key="index"
        class="subtitle-item"
        :class="{ corrected: subtitle.corrected }"
      >
        <div class="subtitle-row">
          <span class="label-en">EN</span>
          <span class="text-original">{{ subtitle.original }}</span>
        </div>
        <div class="subtitle-row">
          <span class="label-zh">中</span>
          <span class="text-translated">{{ subtitle.translated }}</span>
          <span v-if="subtitle.corrected" class="corrected-tag">已修正</span>
        </div>
      </div>

      <!-- 流式翻译中 -->
      <div v-if="streamingSubtitle" class="subtitle-item streaming">
        <div class="subtitle-row">
          <span class="label-en">EN</span>
          <span class="text-original">{{ streamingSubtitle.original }}</span>
        </div>
        <div class="subtitle-row">
          <span class="label-zh">中</span>
          <span class="text-translated streaming-text">
            {{ streamingSubtitle.translated }}<span class="cursor">|</span>
          </span>
        </div>
      </div>

      <!-- 中间识别结果 -->
      <div v-if="intermediateText && !streamingSubtitle" class="subtitle-item intermediate">
        <div class="subtitle-row">
          <span class="label-en">EN</span>
          <span class="text-original intermediate-text">{{ intermediateText }}</span>
        </div>
        <div class="subtitle-row">
          <span class="label-zh">中</span>
          <span class="text-translated intermediate-text">识别中...</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, nextTick } from 'vue';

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

const handleTranslation = (data: any) => {
  if (data.isFinal) {
    if (streamingSubtitle.value && streamingSubtitle.value.translated) {
      subtitles.value.push({
        original: streamingSubtitle.value.original,
        translated: streamingSubtitle.value.translated,
        corrected: false
      });
    }
    streamingSubtitle.value = null;
  } else {
    if (!streamingSubtitle.value || streamingSubtitle.value.original !== data.original) {
      streamingSubtitle.value = {
        original: data.original,
        translated: data.token || ''
      };
    } else {
      streamingSubtitle.value = {
        ...streamingSubtitle.value,
        translated: streamingSubtitle.value.translated + (data.token || '')
      };
    }
  }
  scrollToBottom();
};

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
  background: #fff;
  border-radius: 8px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  height: 100%;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}

/* ===== 标题栏 ===== */
.subtitle-header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 20px;
  border-bottom: 1px solid #f0f0f0;
  background: #fafafa;
}

.header-icon {
  width: 18px;
  height: 18px;
  color: #07C160;
  flex-shrink: 0;
}

.header-title {
  font-size: 13px;
  font-weight: 600;
  color: #333;
  letter-spacing: 0.3px;
}

.header-count {
  margin-left: auto;
  padding: 1px 8px;
  background: #f0f0f0;
  border-radius: 10px;
  font-size: 11px;
  color: #999;
  font-weight: 500;
}

/* ===== 字幕列表 ===== */
.subtitle-list {
  flex: 1;
  overflow-y: auto;
  padding: 12px 16px;
  scroll-behavior: smooth;
}

/* 自定义滚动条 */
.subtitle-list::-webkit-scrollbar {
  width: 5px;
}

.subtitle-list::-webkit-scrollbar-track {
  background: transparent;
}

.subtitle-list::-webkit-scrollbar-thumb {
  background: #d9d9d9;
  border-radius: 3px;
}

.subtitle-list::-webkit-scrollbar-thumb:hover {
  background: #bfbfbf;
}

/* ===== 空状态 ===== */
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  color: #ccc;
  gap: 12px;
  padding: 40px 20px;
}

.empty-state svg {
  opacity: 0.4;
}

.empty-state p {
  font-size: 15px;
  color: #999;
  margin: 0;
}

.empty-state span {
  font-size: 12px;
  color: #bbb;
}

/* ===== 字幕条目 ===== */
.subtitle-item {
  padding: 12px 14px;
  margin-bottom: 8px;
  border-radius: 8px;
  background: #fafafa;
  border-left: 3px solid transparent;
  transition: all 0.2s ease;
}

.subtitle-item:hover {
  background: #f5f5f5;
}

/* 修正标记 */
.subtitle-item.corrected {
  border-left-color: #faad14;
  background: #fffbe6;
}

/* 流式翻译中 */
.subtitle-item.streaming {
  border-left-color: #07C160;
  background: #f6ffed;
}

/* 中间识别结果 */
.subtitle-item.intermediate {
  opacity: 0.55;
}

/* ===== 字幕行 ===== */
.subtitle-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  line-height: 1.6;
}

.subtitle-row + .subtitle-row {
  margin-top: 4px;
}

/* 语言标签 */
.label-en,
.label-zh {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 26px;
  height: 18px;
  padding: 0 5px;
  border-radius: 3px;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.5px;
  flex-shrink: 0;
  margin-top: 3px;
}

.label-en {
  background: #e6f7ff;
  color: #1890ff;
}

.label-zh {
  background: #f6ffed;
  color: #52c41a;
}

/* 文本 */
.text-original {
  font-size: 14px;
  color: #666;
  word-break: break-word;
}

.text-translated {
  font-size: 15px;
  color: #333;
  font-weight: 500;
  word-break: break-word;
}

.streaming-text {
  color: #07C160;
}

.intermediate-text {
  color: #bbb;
  font-style: italic;
}

/* 光标闪烁 */
.cursor {
  display: inline;
  animation: blink 0.7s infinite;
  color: #07C160;
  font-weight: 300;
}

@keyframes blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0; }
}

/* 修正标签 */
.corrected-tag {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  background: #fff7e6;
  color: #faad14;
  border-radius: 3px;
  font-size: 10px;
  font-weight: 500;
  flex-shrink: 0;
  margin-top: 2px;
  border: 1px solid #ffe58f;
}

/* ===== 响应式 ===== */
@media (max-width: 900px) {
  .subtitle-list {
    max-height: 50vh;
  }
}
</style>
