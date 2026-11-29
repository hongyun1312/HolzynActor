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
  <!-- 消息列表：meta（模式）/ tool（工具调用）/ token（流式正文）三类事件的展示，纯 props 渲染 -->
  <div ref="listEl" class="assistant-list" data-testid="assistant-list">
    <template v-if="messages.length">
      <div v-for="m in messages" :key="m.key" class="assistant-msg" :class="`is-${m.role}`">
        <div v-if="m.toolCalls && m.toolCalls.length" class="assistant-tools">
          <span v-for="(t, i) in m.toolCalls" :key="i" class="assistant-tool-chip">🔍 {{ t.summary || t.name }}</span>
        </div>
        <AssistantCard
          v-if="m.card && m.card.fields && m.card.fields.length && !m.confirmPlan"
          :card="m.card"
          class="assistant-card-slot"
        />
        <AssistantConfirmCard
          v-if="m.confirmPlan"
          :plan="m.confirmPlan"
          :busy="m.confirmBusy"
          :done="m.confirmDone"
          :result-text="m.confirmResult"
          class="assistant-card-slot"
          @confirm="emit('confirm', m)"
          @revise="emit('revise', m)"
          @cancel="emit('cancel', m)"
        />
        <div class="assistant-msg-meta" v-if="m.role === 'assistant' && !m.streaming">
          <span v-if="m.mode" class="assistant-mode-chip" :class="`is-${m.mode}`">{{
            m.mode === 'fact' ? '事实' : '叙事'
          }}</span>
        </div>
        <div
          v-if="m.role === 'assistant'"
          class="assistant-msg-content markdown-body"
          :class="{ 'is-error': m.error }"
          v-html="renderMarkdown(displayContent(m.content || (m.streaming ? '正在思考…' : '')))"
        ></div>
        <div v-else class="assistant-msg-content" :class="{ 'is-error': m.error }">
          {{ m.content || (m.streaming ? '正在思考…' : '') }}
        </div>
        <div v-if="m.streaming" class="assistant-typing"></div>
        <div v-if="m.quickFollows && m.quickFollows.length" class="assistant-follows">
          <button v-for="(q, i) in m.quickFollows" :key="i" class="assistant-follow" @click="emit('follow', q)">
            {{ q }}
          </button>
        </div>
        <details v-if="m.sources && m.sources.length" class="assistant-sources">
          <summary>来源（{{ m.sources.length }}）</summary>
          <div v-for="(s, i) in m.sources" :key="i" class="assistant-source">
            <span class="assistant-source-icon">{{ sourceIcon(s.source) }}</span>
            <span class="assistant-source-name">{{ s.source }}</span>
            <span v-if="s.detail" class="assistant-source-detail">{{ s.detail }}</span>
          </div>
        </details>
      </div>
    </template>
    <div v-else class="assistant-empty">
      我是你的世界讲解助手：可以问我——
      <br />「沈守拙现在在做什么？」 <br />「青屿镇最近发生了什么？」 <br />「介绍一下这个世界 / 这个项目怎么用？」
      <br />「为什么沈守拙做了这个决定？」（运行观测） <br />「把天气切成雨天」（干预，需确认）
    </div>
    <div v-if="lastError" class="assistant-error">{{ lastError }}</div>
  </div>
</template>

<script setup>
/**
 * 助手消息列表（从 AssistantWidget.vue 纯提取）。
 *
 * <p>只做渲染与事件上抛：meta（模式 chip）/ tool（工具调用 chip）/ token（流式正文）
 * 三类事件的展示都在这里；数据全部来自 props，不发请求、不建 SSE。</p>
 *
 * <p>滚动容器由本组件持有并 expose scrollToBottom()，父级（AssistantPanel → Widget）
 * 在消息追加后转发调用，保持拆分前「nextTick 后滚到底部」的时序。</p>
 */
import { nextTick, ref } from 'vue'
import AssistantCard from './AssistantCard.vue'
import AssistantConfirmCard from './AssistantConfirmCard.vue'
import { renderMarkdown } from '@/shared/markdown'

defineProps({
  /** 当前项目的助手消息（user/assistant，含流式中的临时消息） */
  messages: { type: Array, default: () => [] },
  /** 最近一次错误（列表底部提示） */
  lastError: { type: String, default: '' }
})
const emit = defineEmits(['follow', 'confirm', 'revise', 'cancel'])

const listEl = ref(null)

/** 滚到底部（父级在消息追加 / 会话切换后经 AssistantPanel 转发调用）。 */
function scrollToBottom() {
  nextTick(() => {
    if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight
  })
}

defineExpose({ scrollToBottom })

/** 回答显示预处理：模型输出常为无换行的连续长句（如「…一件事：1. 讲解项目：…2. 播报世界：…」全在一行）→
 *  在句末标点后补换行以分句显示；内容本身已有换行（含代码块/列表）则原样交给 markdown-it（breaks:true 生效）。 */
function displayContent(src) {
  const s = src || ''
  if (!s || s.includes('\n')) return s
  return s.replace(/([。！？；!?;])\s*(?=\S)/g, '$1\n')
}

/** 来源类型图标（M5 来源标注强化：按数据源前缀归类，让来源更可读）。 */
function sourceIcon(source) {
  const s = source || ''
  if (s.includes('世界知识库') || s.includes('人物知识卡')) return '🔍'
  if (s.includes('docs') || s.includes('项目文档')) return '📄'
  if (s.includes('决策链路') || s.includes('actor_ai_call_log') || s.includes('统计')) return '⏱'
  if (s.includes('沙盘干预')) return '🛠'
  if (s.includes('WorldGraphQueryService')) return '🗺'
  if (s.includes('NpcStateService') || s.includes('actor_state')) return '👤'
  if (s.includes('actor_event')) return '📜'
  return '📊'
}
</script>

<style scoped>
.assistant-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.assistant-empty {
  color: var(--text-dim, #8a94a8);
  font-size: 12.5px;
  line-height: 1.9;
  text-align: center;
  margin-top: 24px;
}
.assistant-msg {
  max-width: 92%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.assistant-msg.is-user {
  align-self: flex-end;
  align-items: flex-end;
}
.assistant-msg.is-assistant {
  align-self: flex-start;
  align-items: flex-start;
}
.assistant-msg-content {
  padding: 9px 12px;
  border-radius: 12px;
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--text-main, #3a4660);
}
.assistant-msg-content.markdown-body {
  white-space: normal;
  line-height: 1.7;
}
.assistant-msg-content.markdown-body > *:first-child {
  margin-top: 0;
}
.assistant-msg-content.markdown-body > *:last-child {
  margin-bottom: 0;
}
.assistant-msg-content.markdown-body p {
  margin: 0 0 10px;
}
.assistant-msg-content.markdown-body ul,
.assistant-msg-content.markdown-body ol {
  margin: 0 0 10px;
  padding-left: 20px;
}
.assistant-msg-content.markdown-body code {
  font-size: 12px;
}
.assistant-msg-content.markdown-body pre {
  max-width: 100%;
  overflow-x: auto;
}
.assistant-msg.is-user .assistant-msg-content {
  background: var(--color-primary, #4f6ef7);
  color: #fff;
  border-bottom-right-radius: 4px;
}
.assistant-msg.is-assistant .assistant-msg-content {
  background: var(--bg-elev, #fff);
  border: 1px solid var(--border-l1, #eef1f6);
  border-bottom-left-radius: 4px;
}
.assistant-msg-content.is-error {
  color: var(--color-danger, #e5484d);
}
.assistant-msg-meta {
  display: flex;
  align-items: center;
  gap: 6px;
}
.assistant-mode-chip {
  font-size: 12px;
  padding: 1px 8px;
  border-radius: 999px;
  color: var(--text-dim, #8a94a8);
  background: var(--bg-hover, #eef1f6);
}
.assistant-mode-chip.is-fact {
  color: var(--color-success, #34c77b);
  background: color-mix(in srgb, var(--color-success, #34c77b) 12%, transparent);
}
.assistant-typing {
  width: 22px;
  height: 10px;
  background: radial-gradient(circle, var(--text-dim, #8a94a8) 3px, transparent 4px) 0 0 / 8px 10px;
  animation: assistant-typing 0.9s linear infinite;
}
@keyframes assistant-typing {
  to {
    background-position: 16px 0;
  }
}
.assistant-card-slot {
  width: 100%;
}

.assistant-tools {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.assistant-tool-chip {
  font-size: 12.5px;
  color: var(--text-dim, #8a94a8);
  background: var(--bg-hover, #eef1f6);
  padding: 2px 8px;
  border-radius: 999px;
}
.assistant-follows {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.assistant-follow {
  font-size: 12px;
  border: 1px dashed var(--border-l2, #e5e9f2);
  background: transparent;
  color: var(--color-primary, #4f6ef7);
  border-radius: 999px;
  padding: 2px 10px;
  cursor: pointer;
}
.assistant-follow:hover {
  background: color-mix(in srgb, var(--color-primary, #4f6ef7) 8%, transparent);
}
.assistant-sources {
  font-size: 13px;
  color: var(--text-dim, #8a94a8);
}
.assistant-sources summary {
  cursor: pointer;
  user-select: none;
}
.assistant-source {
  padding: 2px 0;
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.assistant-source-icon {
  flex: 0 0 auto;
}
.assistant-source-name {
  color: var(--text-main, #3a4660);
}
.assistant-source-detail {
  color: var(--text-dim, #8a94a8);
}
.assistant-error {
  color: var(--color-danger, #e5484d);
  font-size: 12px;
}
</style>
