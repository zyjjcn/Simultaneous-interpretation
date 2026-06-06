好的，我来根据项目内容为你生成一份中英双语的 README 文档。

```markdown e:\fullstackWorksation\SI\README.md
# SI - Real-time Simultaneous Interpretation System

<p align="center">
  <b>实时同声传译系统</b> | Real-time Simultaneous Interpretation System
</p>

---

## 🌐 中文说明

### 📖 项目简介

SI 是一个基于 AI 的实时同声传译系统，支持语音实时采集、自动语音识别（ASR）、大模型翻译和字幕实时渲染，适用于会议、讲座等场景的实时翻译需求。

### ✨ 核心功能

- 🎙️ **实时语音采集** — 支持麦克风输入和系统音频捕获（屏幕共享）
- 🗣️ **实时语音识别** — 基于阿里云 Paraformer 实时 ASR 引擎
- 🌍 **AI 同传翻译** — 基于通义千问大模型的实时翻译
- 📝 **字幕实时渲染** — 翻译结果以字幕形式实时展示
- 🔧 **纠错日志** — 支持翻译结果的修正与记录

### 🏗️ 技术架构

| 层级 | 技术栈 |
|------|--------|
| 前端 | Vue 3 + TypeScript + Vite + Pinia |
| 后端 | Spring Boot 3.2 + Java 17 + WebSocket |
| 数据库 | MySQL 8 + Redis |
| ORM | MyBatis-Plus |
| 语音识别 | 阿里云 DashScope Paraformer (paraformer-realtime-v2) |
| 翻译模型 | 通义千问 (qwen-plus) via Spring AI |

### 📁 项目结构

```
SI/
├── SI-frontend/                # 前端项目
│   ├── src/
│   │   ├── components/
│   │   │   ├── AudioCapture.vue    # 语音采集组件
│   │   │   └── SubtitleRender.vue  # 字幕渲染组件
│   │   ├── router/
│   │   ├── stores/
│   │   ├── App.vue
│   │   └── main.ts
│   ├── vite.config.ts
│   └── package.json
│
├── SI_backend/                 # 后端项目
│   ├── db/
│   │   └── init.sql            # 数据库初始化脚本
│   ├── src/main/
│   │   ├── java/com/si/
│   │   │   ├── config/         # WebSocket 配置
│   │   │   ├── entity/         # 实体类
│   │   │   ├── mapper/         # MyBatis-Plus Mapper
│   │   │   ├── service/        # AI 服务（ASR + 翻译）
│   │   │   └── websocket/      # WebSocket 服务端
│   │   └── resources/
│   │       └── application.yaml
│   └── pom.xml
│
└── README.md
```

### 🚀 快速开始

#### 环境要求

- Node.js >= 20.19.0
- Java 17
- MySQL 8.0+
- Redis

#### 1. 配置环境变量

在后端启动前，需要设置以下环境变量：

```bash
# 必填
export OPENAI_API_KEY=your_dashscope_api_key

# 可选（有默认值）
export DB_HOST=localhost
export DB_PORT=3306
export DB_NAME=si_db
export DB_USERNAME=root
export DB_PASSWORD=your_db_password
export REDIS_HOST=localhost
export REDIS_PORT=6379
export REDIS_PASSWORD=your_redis_password
```

Windows (PowerShell):

```powershell
$env:OPENAI_API_KEY="your_dashscope_api_key"
$env:DB_PASSWORD="your_db_password"
$env:REDIS_PASSWORD="your_redis_password"
```

#### 2. 初始化数据库

```bash
mysql -u root -p < SI_backend/db/init.sql
```

#### 3. 启动后端

```bash
cd SI_backend
./mvnw spring-boot:run
```

后端服务将在 `http://localhost:8080` 启动。

#### 4. 启动前端

```bash
cd SI-frontend
npm install
npm run dev
```

前端开发服务器将在 `http://localhost:3000` 启动。

### 🔌 通信协议

前端与后端通过 WebSocket (`/ws/audio`) 通信：

- **上行**：前端发送 PCM 音频数据（16kHz, 16bit, 单声道）
- **下行**：后端返回 JSON 格式的翻译结果

```json
{
  "type": "translation",
  "original": "Hello, welcome to the conference.",
  "translated": "你好，欢迎参加本次会议。",
  "isFinal": true
}
```

### 📄 License

MIT License

---

## 🌐 English Documentation

### 📖 About

SI is an AI-powered real-time simultaneous interpretation system that supports live audio capture, automatic speech recognition (ASR), LLM-based translation, and real-time subtitle rendering. It is designed for conferences, lectures, and other scenarios requiring real-time translation.

### ✨ Key Features

- 🎙️ **Real-time Audio Capture** — Microphone input and system audio capture (screen sharing)
- 🗣️ **Real-time ASR** — Powered by Alibaba Cloud Paraformer real-time ASR engine
- 🌍 **AI Simultaneous Translation** — Real-time translation via Qwen LLM
- 📝 **Live Subtitle Rendering** — Translation results displayed as real-time subtitles
- 🔧 **Correction Logging** — Supports translation correction and record keeping

### 🏗️ Tech Stack

| Layer | Technology |
|-------|------------|
| Frontend | Vue 3 + TypeScript + Vite + Pinia |
| Backend | Spring Boot 3.2 + Java 17 + WebSocket |
| Database | MySQL 8 + Redis |
| ORM | MyBatis-Plus |
| Speech Recognition | Alibaba Cloud DashScope Paraformer (paraformer-realtime-v2) |
| Translation Model | Qwen (qwen-plus) via Spring AI |

### 📁 Project Structure

```
SI/
├── SI-frontend/                # Frontend project
│   ├── src/
│   │   ├── components/
│   │   │   ├── AudioCapture.vue    # Audio capture component
│   │   │   └── SubtitleRender.vue  # Subtitle rendering component
│   │   ├── router/
│   │   ├── stores/
│   │   ├── App.vue
│   │   └── main.ts
│   ├── vite.config.ts
│   └── package.json
│
├── SI_backend/                 # Backend project
│   ├── db/
│   │   └── init.sql            # Database initialization script
│   ├── src/main/
│   │   ├── java/com/si/
│   │   │   ├── config/         # WebSocket configuration
│   │   │   ├── entity/         # Entity classes
│   │   │   ├── mapper/         # MyBatis-Plus Mappers
│   │   │   ├── service/        # AI service (ASR + Translation)
│   │   │   └── websocket/      # WebSocket server
│   │   └── resources/
│   │       └── application.yaml
│   └── pom.xml
│
└── README.md
```

### 🚀 Quick Start

#### Prerequisites

- Node.js >= 20.19.0
- Java 17
- MySQL 8.0+
- Redis

#### 1. Configure Environment Variables

Before starting the backend, set the following environment variables:

```bash
# Required
export OPENAI_API_KEY=your_dashscope_api_key

# Optional (with defaults)
export DB_HOST=localhost
export DB_PORT=3306
export DB_NAME=si_db
export DB_USERNAME=root
export DB_PASSWORD=your_db_password
export REDIS_HOST=localhost
export REDIS_PORT=6379
export REDIS_PASSWORD=your_redis_password
```

Windows (PowerShell):

```powershell
$env:OPENAI_API_KEY="your_dashscope_api_key"
$env:DB_PASSWORD="your_db_password"
$env:REDIS_PASSWORD="your_redis_password"
```

#### 2. Initialize Database

```bash
mysql -u root -p < SI_backend/db/init.sql
```

#### 3. Start Backend

```bash
cd SI_backend
./mvnw spring-boot:run
```

The backend server will start at `http://localhost:8080`.

#### 4. Start Frontend

```bash
cd SI-frontend
npm install
npm run dev
```

The frontend dev server will start at `http://localhost:3000`.

### 🔌 Communication Protocol

The frontend communicates with the backend via WebSocket (`/ws/audio`):

- **Upstream**: Frontend sends PCM audio data (16kHz, 16bit, mono)
- **Downstream**: Backend returns JSON-formatted translation results

```json
{
  "type": "translation",
  "original": "Hello, welcome to the conference.",
  "translated": "你好，欢迎参加本次会议。",
  "isFinal": true
}
```

### 📄 License

MIT License
```

---
