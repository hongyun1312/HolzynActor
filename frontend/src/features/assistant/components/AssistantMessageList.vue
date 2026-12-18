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
  <!-- Message list: mode chips, tool calls and streaming content -->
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
            m.mode === 'fact' ? t('assistant.session.fact') : t('assistant.session.narrative')
          }}</span>
        </div>
        <div
          v-if="m.role === 'assistant'"
          class="assistant-msg-content markdown-body"
          :class="{ 'is-error': m.error }"
          v-html="renderMarkdown(displayContent(m.content || (m.streaming ? t('assistant.message.thinking') : '')))"
        ></div>
        <div v-else class="assistant-msg-content" :class="{ 'is-error': m.error }">
          {{ m.content || (m.streaming ? t('assistant.message.thinking') : '') }}
        </div>
        <div v-if="m.streaming" class="assistant-typing"></div>
        <div v-if="m.quickFollows && m.quickFollows.length" class="assistant-follows">
          <button v-for="(q, i) in m.quickFollows" :key="i" class="assistant-follow" @click="emit('follow', q)">
            {{ q }}
          </button>
        </div>
        <details v-if="m.sources && m.sources.length" class="assistant-sources">
          <summary>{{ t('assistant.message.sources', { count: m.sources.length }) }}</summary>
          <div v-for="(s, i) in m.sources" :key="i" class="assistant-source">
            <span class="assistant-source-icon">{{ sourceIcon(s.source) }}</span>
            <span class="assistant-source-name">{{ s.source }}</span>
            <span v-if="s.detail" class="assistant-source-detail">{{ s.detail }}</span>
          </div>
        </details>
      </div>
    </template>
    <div v-else class="assistant-empty">
      {{ t('assistant.message.emptyIntro') }}
      <br />{{ t('assistant.message.example1') }} <br />{{ t('assistant.message.example2') }} <br />{{ t('assistant.message.example3') }}
      <br />{{ t('assistant.message.example4') }} <br />{{ t('assistant.message.example5') }}
    </div>
    <div v-if="lastError" class="assistant-error">{{ lastError }}</div>
  </div>
</template>

<script setup>
/**
 * Assistant message list. Presentational: mode chips, tool calls and content come from
 * props, and this component owns and exposes its scroll container.
 */
import { nextTick, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import AssistantCard from './AssistantCard.vue'
import AssistantConfirmCard from './AssistantConfirmCard.vue'
import { renderMarkdown } from '@/shared/markdown'

const { t } = useI18n()

defineProps({
  /** Assistant messages, including streaming placeholders. */
  messages: { type: Array, default: () => [] },
  /** Latest error shown below the list. */
  lastError: { type: String, default: '' }
})
const emit = defineEmits(['follow', 'confirm', 'revise', 'cancel'])

const listEl = ref(null)

/** Scroll to the bottom. */
function scrollToBottom() {
  nextTick(() => {
    if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight
  })
}

defineExpose({ scrollToBottom })

/** Insert line breaks after sentence punctuation when the model returns one long line. */
function displayContent(src) {
  const s = src || ''
  if (!s || s.includes('\n')) return s
  return s.replace(/([。！？；!?;])\s*(?=\S)/g, '$1\n')
}

/** Source type icon based on the source label. */
function sourceIcon(source) {
  const s = source || ''
  if (s.includes('世界知识库') || s.includes('人物知识卡') || /knowledge/i.test(s)) return '🔍'
  if (s.includes('docs') || s.includes('项目文档')) return '📄'
  if (s.includes('决策链路') || s.includes('actor_ai_call_log') || s.includes('统计') || /decision|statistic/i.test(s)) {
    return '⏱'
  }
  if (s.includes('沙盘干预') || /sandbox|intervention/i.test(s)) return '🛠'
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
  font-size: var(--fs-body-sm);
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
  border-radius: var(--radius-md);
  font-size: var(--fs-body-sm);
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
  font-size: var(--fs-meta);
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
  font-size: var(--fs-meta);
  padding: 1px 8px;
  border-radius: var(--radius-pill);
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
  animation: assistant-typing var(--anim-quick) linear infinite;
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
  font-size: var(--fs-body-sm);
  color: var(--text-dim, #8a94a8);
  background: var(--bg-hover, #eef1f6);
  padding: 2px 8px;
  border-radius: var(--radius-pill);
}
.assistant-follows {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.assistant-follow {
  font-size: var(--fs-meta);
  border: 1px dashed var(--border-l2, #e5e9f2);
  background: transparent;
  color: var(--color-primary, #4f6ef7);
  border-radius: var(--radius-pill);
  padding: 2px 10px;
  cursor: pointer;
}
.assistant-follow:hover {
  background: color-mix(in srgb, var(--color-primary, #4f6ef7) 8%, transparent);
}
.assistant-sources {
  font-size: var(--fs-body-sm);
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
  font-size: var(--fs-meta);
}
</style>
