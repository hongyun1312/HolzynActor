<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <div class="chat-body" ref="bodyRef">
    <!-- Hero 空态：未选择会话 -->
    <div v-if="!currentConv" class="chat-hero">
      <h2 class="hero-title">与你的角色对话</h2>
      <p class="hero-sub">选择一个会话，或从下方角色快捷开始</p>
      <div v-if="characters.length" class="hero-chars">
        <button v-for="ch in characters.slice(0, 6)" :key="ch.id" class="hero-char" @click="$emit('quick-chat', ch)">
          <el-avatar :size="26" class="hero-char-avatar">{{ ch.name?.charAt(0) }}</el-avatar>
          <span>{{ ch.name }}</span>
        </button>
      </div>
      <el-button type="primary" round @click="$emit('create-conversation')">新建会话</el-button>
    </div>
    <!-- Hero 空态：有会话无消息 -->
    <div v-else-if="messages.length === 0" class="chat-hero compact">
      <p class="hero-sub">开始和 {{ currentRole?.name || '角色' }} 对话吧</p>
      <div v-if="currentConv" class="hero-scene">
        <span>📍 {{ currentConv.location || '远程通讯' }}</span>
        <span v-if="liveGameTimeText">🕐 {{ liveGameTimeText }}</span>
        <el-button size="small" text type="primary" @click="$emit('edit-scene')">编辑场景</el-button>
      </div>
    </div>
    <!-- 消息流（居中 748px 列） -->
    <div v-else class="chat-flow">
      <template v-for="m in messages" :key="m.id || m._key">
        <!-- 世界事件卡片：居中特殊样式 -->
        <div v-if="m.type === 'event'" class="event-row">
          <div class="event-card">
            <div class="event-label">📣 世界事件</div>
            <div class="event-content">{{ m.content }}</div>
          </div>
        </div>
        <!-- 系统消息（NPC 内群退场/收尾叙述）：居中弱化 -->
        <div v-else-if="m.role === 'system'" class="system-row">
          <div class="system-note">{{ m.content }}</div>
        </div>
        <!-- 普通消息：用户右气泡 / AI 左气泡（Markdown） -->
        <div v-else :class="['msg-row', m.role]">
          <div class="msg-bubble" :class="m.role">
            <div v-if="m.role === 'assistant' && m.characterName" class="msg-name">{{ m.characterName }}</div>
            <div v-if="m.role === 'assistant'" class="markdown-body" v-html="renderMarkdown(m.content)"></div>
            <span v-else class="msg-text">{{ m.content }}</span>
            <span v-if="m.streaming" class="cursor">▍</span>
          </div>
        </div>
      </template>
      <!-- 生成中状态（DSH TurnStatus：流光 + 15s 后计时） -->
      <div v-if="streaming" class="turn-status" role="status" aria-live="polite">
        <span class="ts-shimmer">正在回应…</span>
        <span v-if="elapsedSec >= 15" class="ts-clock">{{ fmtElapsed() }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 对话页消息流（R6-A4 施工图 §4.4.2，从 ChatView.vue 纯提取）。
 * <p>职责：消息流容器（滚动宿主）+ 三种渲染分支——世界事件卡（m.type === 'event'，居中）、
 * 系统消息（m.role === 'system'，居中弱化）、普通消息（用户右气泡 / AI 左气泡 Markdown），
 * 以及两种 Hero 空态与生成中状态（DSH TurnStatus）。分支条件与 class 名逐字保留。</p>
 * <p>滚动归属：模板 ref bodyRef + scrollTop/scrollHeight 全在本组件，父组件/useChatStream
 * 通过 defineExpose 的 scrollToBottom() 触发（nextTick 也在本组件内），不再持有 DOM ref。</p>
 */
import { nextTick, ref } from 'vue'
import { renderMarkdown } from '@/shared/markdown'

const props = defineProps({
  /** 当前会话（空 = 未选会话 Hero） */
  currentConv: { type: Object, default: null },
  /** 消息列表（含世界事件卡/系统消息/普通消息） */
  messages: { type: Array, default: () => [] },
  /** 项目角色列表（未选会话空态的快捷入口） */
  characters: { type: Array, default: () => [] },
  /** 当前查看角色（有会话无消息空态用） */
  currentRole: { type: Object, default: null },
  /** 实时世界时间文本（空态场景胶囊） */
  liveGameTimeText: { type: String, default: '' },
  /** 生成中（TurnStatus） */
  streaming: { type: Boolean, default: false },
  /** 生成已耗时秒数（15s 后显示计时） */
  elapsedSec: { type: Number, default: 0 }
})
defineEmits(['quick-chat', 'create-conversation', 'edit-scene'])

const bodyRef = ref(null)

/** 滚动到底部 */
function scrollToBottom() {
  nextTick(() => {
    bodyRef.value?.scrollTo({ top: bodyRef.value.scrollHeight })
  })
}

/** 生成耗时格式化 mm:ss */
function fmtElapsed() {
  const s = Math.max(0, props.elapsedSec)
  const mm = String(Math.floor(s / 60)).padStart(2, '0')
  const ss = String(s % 60).padStart(2, '0')
  return `${mm}:${ss}`
}

defineExpose({ scrollToBottom })
</script>

<style scoped>
.chat-body {
  flex: 1;
  overflow-y: auto;
  min-height: 0;
}
/* DSH 居中内容列 */
.chat-flow {
  max-width: var(--chat-content-width);
  margin: 0 auto;
  padding: 20px 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* --- 消息：用户右气泡 / AI 左气泡 --- */
.msg-row {
  display: flex;
  min-width: 0;
}
.msg-row.user {
  justify-content: flex-end;
}
.msg-row.assistant {
  justify-content: flex-start;
}
.msg-bubble {
  max-width: min(525px, 82%);
  border-radius: 22px;
  padding: 10px 16px;
  font-size: 16px;
  line-height: 24px;
  word-break: break-word;
  white-space: pre-wrap;
}
.msg-bubble.user {
  background: var(--accent);
  color: var(--accent-contrast);
  border-bottom-right-radius: 6px;
}
.msg-bubble.assistant {
  background: var(--bg-layer-3);
  color: var(--text-primary);
  border: 1px solid var(--border-l1);
  border-bottom-left-radius: 6px;
}
.msg-bubble.assistant :deep(.markdown-body) {
  white-space: normal;
}
.msg-text {
  white-space: pre-wrap;
}
.msg-name {
  font-size: 12px;
  color: var(--text-tertiary);
  margin-bottom: 3px;
  font-weight: 500;
}
.cursor {
  animation: blink 1s infinite;
  color: var(--accent);
}
@keyframes blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0;
  }
}

/* --- 世界事件卡片（居中） --- */
.event-row {
  display: flex;
  justify-content: center;
}
.event-card {
  background: var(--accent-softer);
  border: 1px solid var(--accent-border);
  border-radius: 14px;
  padding: 10px 16px;
  max-width: min(560px, 90%);
}
.event-label {
  font-size: 12px;
  color: var(--accent-text);
  font-weight: 600;
  margin-bottom: 4px;
}
.event-content {
  font-size: 14px;
  color: var(--text-secondary);
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
}

/* --- 系统消息（退场/收尾叙述，居中弱化） --- */
.system-row {
  display: flex;
  justify-content: center;
}
.system-note {
  font-size: 0.78rem;
  color: var(--text-tertiary);
  line-height: 1.6;
  background: var(--bg-layer-2);
  border-left: 3px solid var(--border-l2);
  border-radius: 8px;
  padding: 6px 14px;
  max-width: min(520px, 88%);
  white-space: pre-wrap;
  word-break: break-word;
  text-align: center;
}

/* --- 生成中状态（DSH TurnStatus：流光文字 + 计时） --- */
.turn-status {
  height: 26px;
  font-size: 14px;
  font-weight: 500;
  line-height: 24px;
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  flex: none;
}
.ts-shimmer {
  background: linear-gradient(
    90deg,
    var(--accent) 0%,
    var(--accent) 40%,
    color-mix(in srgb, var(--accent) 60%, var(--text-primary)) 50%,
    var(--accent) 60%,
    var(--accent) 100%
  );
  color: transparent;
  -webkit-background-clip: text;
  background-clip: text;
  background-position: 100% 0;
  background-size: 250% 100%;
  animation: ts-shimmer 1.8s linear infinite;
  white-space: nowrap;
}
@keyframes ts-shimmer {
  to {
    background-position: 0 0;
  }
}
.ts-clock {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--text-tertiary);
  margin-left: 8px;
  font-weight: 400;
}
@media (prefers-reduced-motion: reduce) {
  .ts-shimmer {
    animation: none;
    background: var(--text-tertiary);
    -webkit-text-fill-color: var(--text-tertiary);
  }
}

/* --- Hero 空态（DSH 风格） --- */
.chat-hero {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  padding: 0 24px;
  text-align: center;
}
.chat-hero.compact {
  height: 100%;
}
.hero-title {
  font-size: 26px;
  font-weight: 500;
  line-height: 32px;
  color: var(--text-primary);
}
.hero-sub {
  font-size: 14px;
  color: var(--text-tertiary);
}
/* 空态场景胶囊：所在地 + 世界时间 + 编辑入口 */
.hero-scene {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: center;
  font-size: 0.85rem;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: 14px;
  padding: 8px 16px;
}
.hero-chars {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: center;
  max-width: 480px;
  margin: 6px 0 4px;
}
.hero-char {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  color: var(--text-secondary);
  border-radius: 999px;
  padding: 4px 12px 4px 4px;
  cursor: pointer;
  font-size: 13px;
  transition: all 0.15s var(--dsw-ease);
}
.hero-char:hover {
  border-color: var(--accent-border);
  color: var(--text-primary);
  background: var(--accent-soft);
}
.hero-char-avatar {
  flex-shrink: 0;
  background: var(--accent);
}
</style>
