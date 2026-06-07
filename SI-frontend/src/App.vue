<script setup lang="ts">
import { ref } from 'vue'
import AudioCapture from './components/AudioCapture.vue'
import SubtitleRender from './components/SubtitleRender.vue'

const subtitleRef = ref<InstanceType<typeof SubtitleRender> | null>(null)
const activeNav = ref('interpret')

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
  <div class="app-shell">
    <!-- 左侧导航栏 -->
    <aside class="sidebar">
      <div class="sidebar-top">
        <div class="avatar">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
            <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2z"/>
            <path d="M12 6c-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4-1.79-4-4-4z"/>
            <path d="M4 20c0-3.31 3.58-6 8-6s8 2.69 8 6"/>
          </svg>
        </div>
        <nav class="nav-icons">
          <div
            class="nav-item"
            :class="{ active: activeNav === 'interpret' }"
            @click="activeNav = 'interpret'"
            title="同声传译"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
              <path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"/>
              <path d="M19 10v2a7 7 0 0 1-14 0v-2"/>
              <line x1="12" y1="19" x2="12" y2="23"/>
              <line x1="8" y1="23" x2="16" y2="23"/>
            </svg>
          </div>
          <div class="nav-item" title="设置">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
              <circle cx="12" cy="12" r="3"/>
              <path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/>
            </svg>
          </div>
        </nav>
      </div>
      <div class="sidebar-bottom">
        <div class="nav-item" title="版本信息">
          <span class="version">v1.0</span>
        </div>
      </div>
    </aside>

    <!-- 主内容区 -->
    <div class="main-area">
      <!-- 顶部标题栏 -->
      <header class="top-bar">
        <h1 class="app-title">实时同声传译</h1>
        <span class="app-subtitle">Simultaneous Interpretation</span>
      </header>

      <!-- 内容区：左控制面板 + 右字幕区 -->
      <div class="content-area">
        <div class="left-panel">
          <AudioCapture
            @translation="handleTranslation"
            @correction="handleCorrection"
            @intermediate="handleIntermediate"
            @error="handleError"
            @tts="handleTts"
          />
        </div>
        <div class="right-panel">
          <SubtitleRender ref="subtitleRef" />
        </div>
      </div>
    </div>
  </div>
</template>

<style>
/* ===== 全局重置与基础样式 ===== */
*,
*::before,
*::after {
  box-sizing: border-box;
  margin: 0;
  padding: 0;
}

html, body {
  height: 100%;
  overflow: hidden;
}

body {
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC",
    "Hiragino Sans GB", "Microsoft YaHei", "Helvetica Neue", Helvetica, Arial,
    sans-serif;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
  background-color: #f0f0f0;
  color: #333;
  font-size: 14px;
  line-height: 1.5;
}

#app {
  height: 100%;
}

/* ===== 应用外壳 - 微信风格三栏布局 ===== */
.app-shell {
  display: flex;
  height: 100vh;
  overflow: hidden;
}

/* ===== 左侧导航栏 ===== */
.sidebar {
  width: 64px;
  min-width: 64px;
  background-color: #2e2e2e;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  align-items: center;
  padding: 16px 0;
  user-select: none;
}

.sidebar-top {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.avatar {
  width: 40px;
  height: 40px;
  border-radius: 6px;
  background: #07C160;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 16px;
  color: #fff;
}

.avatar svg {
  width: 24px;
  height: 24px;
}

.nav-icons {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-item {
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  cursor: pointer;
  color: #999;
  transition: all 0.2s ease;
}

.nav-item:hover {
  background: rgba(255, 255, 255, 0.08);
  color: #ccc;
}

.nav-item.active {
  background: rgba(7, 193, 96, 0.15);
  color: #07C160;
}

.nav-item svg {
  width: 22px;
  height: 22px;
}

.sidebar-bottom {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.version {
  font-size: 11px;
  color: #666;
}

/* ===== 主内容区 ===== */
.main-area {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #f5f5f5;
}

/* ===== 顶部标题栏 ===== */
.top-bar {
  height: 56px;
  min-height: 56px;
  background: #fff;
  border-bottom: 1px solid #e0e0e0;
  display: flex;
  align-items: center;
  padding: 0 24px;
  gap: 12px;
  -webkit-app-region: drag;
}

.app-title {
  font-size: 16px;
  font-weight: 600;
  color: #333;
  letter-spacing: 0.5px;
}

.app-subtitle {
  font-size: 12px;
  color: #999;
  font-weight: 400;
}

/* ===== 内容区 ===== */
.content-area {
  flex: 1;
  display: flex;
  overflow: hidden;
  padding: 16px;
  gap: 16px;
}

.left-panel {
  width: 320px;
  min-width: 280px;
  flex-shrink: 0;
}

.right-panel {
  flex: 1;
  min-width: 0;
}

/* ===== 响应式 ===== */
@media (max-width: 900px) {
  .content-area {
    flex-direction: column;
  }
  .left-panel {
    width: 100%;
    min-width: unset;
  }
  .right-panel {
    flex: 1;
    min-height: 300px;
  }
}

@media (max-width: 600px) {
  .sidebar {
    width: 48px;
    min-width: 48px;
  }
  .nav-item {
    width: 36px;
    height: 36px;
  }
  .avatar {
    width: 32px;
    height: 32px;
  }
  .content-area {
    padding: 8px;
    gap: 8px;
  }
  .top-bar {
    padding: 0 12px;
  }
}
</style>
