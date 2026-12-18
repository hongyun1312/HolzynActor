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
  <!-- Expanded sidebar: header, session selector, messages and composer -->
  <div class="assistant-sidebar" :style="{ width: width + 'px' }" data-testid="assistant-sidebar">
    <div
      class="assistant-resize-handle"
      :title="t('assistant.header.resize')"
      @mousedown="emit('resize-start', $event)"
    ></div>
    <div class="assistant-head">
      <div class="assistant-head-title">
        <span class="assistant-head-dot" :class="{ 'is-running': worldRunning }"></span>
        <span>{{ t('assistant.header.title') }}</span>
      </div>
      <div class="assistant-head-actions">
        <button class="assistant-icon-btn" :title="t('assistant.header.newSession')" @click="emit('new-session')">
          ＋
        </button>
        <button class="assistant-icon-btn" :title="t('assistant.header.collapse')" @click="emit('close')">✕</button>
      </div>
    </div>

    <!-- Session selection -->
    <div class="assistant-session-bar">
      <select v-model="sessionIdModel" class="assistant-session-select">
        <option v-for="s in sessions" :key="s.id" :value="s.id">
          {{ s.title || t('assistant.session.new')
          }}{{ s.defaultMode === 'fact' ? t('assistant.session.factSuffix') : '' }}
        </option>
      </select>
      <span
        class="assistant-mode-badge"
        :title="
          t('assistant.session.defaultModeTitle', {
            mode: defaultMode === 'fact' ? t('assistant.session.modeFact') : t('assistant.session.modeNarrative')
          })
        "
      >
        {{ defaultMode === 'fact' ? t('assistant.session.fact') : t('assistant.session.narrative') }}
      </span>
      <select
        v-model="confirmModeModel"
        class="assistant-confirm-select"
        :title="t('assistant.session.confirmGranularity')"
      >
        <option value="standard">{{ t('assistant.session.standard') }}</option>
        <option value="strict">{{ t('assistant.session.strict') }}</option>
        <option value="trust">{{ t('assistant.session.trust') }}</option>
      </select>
    </div>

    <!-- Messages -->
    <AssistantMessageList
      ref="listRef"
      :messages="messages"
      :last-error="lastError"
      @follow="emit('follow', $event)"
      @confirm="emit('confirm', $event)"
      @revise="emit('revise', $event)"
      @cancel="emit('cancel', $event)"
    />

    <!-- Composer -->
    <div class="assistant-input">
      <textarea
        v-model="draftModel"
        class="assistant-textarea"
        rows="2"
        :placeholder="t('assistant.panel.placeholder')"
        :disabled="streaming"
        @keydown.enter.exact.prevent="emit('send')"
      ></textarea>
      <button v-if="streaming" class="assistant-send" @click="emit('stop')">{{ t('assistant.panel.stop') }}</button>
      <button v-else class="assistant-send" :disabled="!draft.trim()" @click="emit('send')">
        {{ t('assistant.panel.send') }}
      </button>
    </div>
  </div>
</template>

<script setup>
/**
 * Assistant sidebar container. It lays out the header, session selector, messages and
 * composer and emits actions; the parent handles requests and streaming.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import AssistantMessageList from './AssistantMessageList.vue'

const { t } = useI18n()

const props = defineProps({
  /** Panel width in pixels; held by the store. */
  width: { type: Number, required: true },
  /** Whether the world is running. */
  worldRunning: { type: Boolean, default: false },
  /** Conversations ordered by update time. */
  sessions: { type: Array, default: () => [] },
  /** Active conversation id. */
  activeSessionId: { type: [Number, String], default: null },
  /** Default answer mode for the active conversation. */
  defaultMode: { type: String, default: 'narrative' },
  /** Confirmation level for the active conversation. */
  confirmMode: { type: String, default: 'standard' },
  /** Messages, including streaming placeholders. */
  messages: { type: Array, default: () => [] },
  /** Latest error. */
  lastError: { type: String, default: '' },
  /** Whether an answer is streaming. */
  streaming: { type: Boolean, default: false },
  /** Draft input text. */
  draft: { type: String, default: '' }
})
const emit = defineEmits([
  'update:draft',
  'send',
  'new-session',
  'close',
  'session-change',
  'confirm-mode-change',
  'resize-start',
  'follow',
  'confirm',
  'revise',
  'cancel',
  'stop'
])

const listRef = ref(null)

/** Emit session changes; the parent writes the active session. */
const sessionIdModel = computed({
  get: () => props.activeSessionId,
  set: (v) => emit('session-change', v)
})

/** Emit confirmation-level changes; the parent persists them. */
const confirmModeModel = computed({
  get: () => props.confirmMode || 'standard',
  set: (v) => emit('confirm-mode-change', v)
})

/** Emit draft changes; Vue handles IME composition. */
const draftModel = computed({
  get: () => props.draft,
  set: (v) => emit('update:draft', v)
})

defineExpose({
  /** Forward scrolling to the message list. */
  scrollToBottom: () => {
    if (listRef.value) listRef.value.scrollToBottom()
  }
})
</script>

<style scoped>
/* Sidebar */
.assistant-sidebar {
  position: absolute;
  /* Start below the top bar so header buttons stay clickable. */
  top: var(--shell-topbar-h, 52px);
  right: 0;
  bottom: 0;
  display: flex;
  flex-direction: column;
  /* Overlay glass tokens keep text readable over the animated background. */
  background: var(--glass-overlay-bg, rgba(255, 255, 255, 0.92));
  -webkit-backdrop-filter: blur(22px) saturate(1.4);
  backdrop-filter: blur(22px) saturate(1.4);
  border-left: 1px solid var(--glass-overlay-border, var(--border-l1, #eef1f6));
  box-shadow: var(--glass-overlay-shadow, var(--shadow-lv3, 0 12px 32px rgba(31, 42, 68, 0.16)));
  /* The parent root ignores pointer events; restore them here. */
  pointer-events: auto;
}
.assistant-resize-handle {
  position: absolute;
  left: -3px;
  top: 0;
  bottom: 0;
  width: 6px;
  cursor: col-resize;
}
.assistant-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  border-bottom: 1px solid var(--border-l1, #eef1f6);
}
.assistant-head-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  font-size: var(--fs-body);
  color: var(--text-strong, #1f2a44);
}
.assistant-head-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  background: var(--text-dim, #8a94a8);
}
.assistant-head-dot.is-running {
  background: var(--color-success, #34c77b);
  box-shadow: 0 0 6px var(--color-success, #34c77b);
}
.assistant-head-actions {
  display: flex;
  gap: 4px;
}
.assistant-icon-btn {
  width: 26px;
  height: 26px;
  border: none;
  border-radius: var(--radius-xs);
  background: transparent;
  color: var(--text-dim, #8a94a8);
  cursor: pointer;
  font-size: var(--fs-body);
  line-height: 1;
}
.assistant-icon-btn:hover {
  background: var(--bg-hover, #eef1f6);
  color: var(--text-main, #3a4660);
}

.assistant-session-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  border-bottom: 1px solid var(--border-l1, #eef1f6);
}
.assistant-session-select {
  flex: 1;
  min-width: 0;
  padding: 5px 8px;
  border: 1px solid var(--border-l2, #e5e9f2);
  border-radius: var(--radius-sm);
  background: var(--bg-input, #fff);
  color: var(--text-main, #3a4660);
  font-size: var(--fs-body-sm);
}
.assistant-mode-badge {
  font-size: var(--fs-body-sm);
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background: color-mix(in srgb, var(--color-primary, #4f6ef7) 12%, transparent);
  color: var(--color-primary, #4f6ef7);
  white-space: nowrap;
}
.assistant-confirm-select {
  font-size: var(--fs-body-sm);
  padding: 2px 6px;
  border: 1px solid var(--border-l2, #e5e9f2);
  border-radius: var(--radius-pill);
  background: var(--bg-input, #fff);
  color: var(--color-warning, #f0a020);
  white-space: nowrap;
  cursor: pointer;
}

.assistant-input {
  display: flex;
  gap: 8px;
  padding: 10px 14px;
  border-top: 1px solid var(--border-l1, #eef1f6);
}
.assistant-textarea {
  flex: 1;
  resize: none;
  border: 1px solid var(--border-l2, #e5e9f2);
  border-radius: var(--radius-md);
  padding: 8px 10px;
  font-size: var(--fs-body-sm);
  line-height: 1.5;
  color: var(--text-main, #3a4660);
  background: var(--bg-input, #fff);
}
.assistant-textarea:focus {
  outline: none;
  border-color: var(--color-primary, #4f6ef7);
}
/* Keep a visible focus ring for keyboard focus (WCAG 2.4.7). */
.assistant-textarea:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: -2px;
}
.assistant-send {
  align-self: flex-end;
  padding: 8px 16px;
  border: none;
  border-radius: var(--radius-md);
  background: var(--color-primary, #4f6ef7);
  color: #fff;
  font-size: var(--fs-body-sm);
  cursor: pointer;
}
.assistant-send:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
</style>
