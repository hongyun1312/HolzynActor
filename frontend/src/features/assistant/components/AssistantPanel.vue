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
  <!-- 展开态侧栏容器：头部 + 会话选择 + 消息区 + 输入区（滑入/滑出 transition 仍由父级提供，DOM 结构不变） -->
  <div class="assistant-sidebar" :style="{ width: width + 'px' }" data-testid="assistant-sidebar">
    <div class="assistant-resize-handle" title="拖拽调宽" @mousedown="emit('resize-start', $event)"></div>
    <div class="assistant-head">
      <div class="assistant-head-title">
        <span class="assistant-head-dot" :class="{ 'is-running': worldRunning }"></span>
        <span>项目级 AI 助手</span>
      </div>
      <div class="assistant-head-actions">
        <button class="assistant-icon-btn" title="新建会话" @click="emit('new-session')">＋</button>
        <button class="assistant-icon-btn" title="收起（Esc）" @click="emit('close')">✕</button>
      </div>
    </div>

    <!-- 会话选择 -->
    <div class="assistant-session-bar">
      <select v-model="sessionIdModel" class="assistant-session-select">
        <option v-for="s in sessions" :key="s.id" :value="s.id">
          {{ s.title || '新会话' }}{{ s.defaultMode === 'fact' ? ' · 事实' : '' }}
        </option>
      </select>
      <span class="assistant-mode-badge" :title="'默认模式：' + (defaultMode === 'fact' ? '严格事实' : '叙事')">
        {{ defaultMode === 'fact' ? '事实' : '叙事' }}
      </span>
      <select v-model="confirmModeModel" class="assistant-confirm-select" title="干预确认粒度">
        <option value="standard">标准确认</option>
        <option value="strict">严格确认</option>
        <option value="trust">信任执行</option>
      </select>
    </div>

    <!-- 消息列表 -->
    <AssistantMessageList
      ref="listRef"
      :messages="messages"
      :last-error="lastError"
      @follow="emit('follow', $event)"
      @confirm="emit('confirm', $event)"
      @revise="emit('revise', $event)"
      @cancel="emit('cancel', $event)"
    />

    <!-- 输入区 -->
    <div class="assistant-input">
      <textarea
        v-model="draftModel"
        class="assistant-textarea"
        rows="2"
        placeholder="问世界、问角色、问项目…（Enter 发送，Shift+Enter 换行）"
        :disabled="streaming"
        @keydown.enter.exact.prevent="emit('send')"
      ></textarea>
      <button class="assistant-send" :disabled="streaming || !draft.trim()" @click="emit('send')">发送</button>
    </div>
  </div>
</template>

<script setup>
/**
 * 助手侧边栏容器（从 AssistantWidget.vue 纯提取）。
 *
 * <p>只负责布局与交互上抛：头部（状态点 / 新建 / 收起）、会话选择、消息区、输入区。
 * 不发请求、不建 SSE：会话与消息来自 props，用户动作一律走 emits，
 * 干预确认 / 快速追问 / 发送等由父级交给 useAssistantChat 处理。</p>
 */
import { computed, ref } from 'vue'
import AssistantMessageList from './AssistantMessageList.vue'

const props = defineProps({
  /** 面板宽度（px，记忆态，由 store 持有） */
  width: { type: Number, required: true },
  /** 世界运行中（头部状态点亮） */
  worldRunning: { type: Boolean, default: false },
  /** 会话列表（按更新时间倒序） */
  sessions: { type: Array, default: () => [] },
  /** 当前会话 ID */
  activeSessionId: { type: [Number, String], default: null },
  /** 当前会话默认回答模式（narrative / fact） */
  defaultMode: { type: String, default: 'narrative' },
  /** 当前会话干预确认粒度（strict / standard / trust） */
  confirmMode: { type: String, default: 'standard' },
  /** 消息列表（user/assistant，含流式中的临时消息） */
  messages: { type: Array, default: () => [] },
  /** 最近一次错误 */
  lastError: { type: String, default: '' },
  /** 是否正在流式回答 */
  streaming: { type: Boolean, default: false },
  /** 输入草稿（v-model:draft 透传） */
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
  'cancel'
])

const listRef = ref(null)

/** 会话选择：变化即上抛，activeSessionId 的写回由父级 selectSession 负责（拆分前由 v-model 写 store）。 */
const sessionIdModel = computed({
  get: () => props.activeSessionId,
  set: (v) => emit('session-change', v)
})

/** 干预确认粒度：变化即上抛，落库由父级 onConfirmModeChange 负责（拆分前由 v-model setter 写 store）。 */
const confirmModeModel = computed({
  get: () => props.confirmMode || 'standard',
  set: (v) => emit('confirm-mode-change', v)
})

/** 输入草稿：透传给父级，IME 组合输入仍由 Vue 的 vModelText 处理（与拆分前一致）。 */
const draftModel = computed({
  get: () => props.draft,
  set: (v) => emit('update:draft', v)
})

defineExpose({
  /** 转发到消息列表的滚动容器（父级在消息追加 / 会话切换后调用）。 */
  scrollToBottom: () => {
    if (listRef.value) listRef.value.scrollToBottom()
  }
})
</script>

<style scoped>
/* ===== 侧边栏 ===== */
.assistant-sidebar {
  position: absolute;
  /* 顶栏 z-index(50) 高于助手抽屉(40)：侧边栏从顶栏下方开始，避免头部按钮（新建会话等）被顶栏遮挡 */
  top: var(--shell-topbar-h, 52px);
  right: 0;
  bottom: 0;
  display: flex;
  flex-direction: column;
  /* 液态玻璃浮层：高不透明底 + 背景模糊——云间列车全站化后 --bg-panel（--bg-layer-1）被换成
     半透明玻璃值且无 backdrop-filter，动态背景会透过面板干扰文字阅读；
     改用 body.holzyn-glass 的浮层玻璃令牌（浅色=白玻璃 / 深色=夜空玻璃，均 ~86% 不透明 + 模糊），
     背景与内容完全不影响可读性，同时保留玻璃质感。 */
  background: var(--glass-overlay-bg, rgba(255, 255, 255, 0.92));
  -webkit-backdrop-filter: blur(22px) saturate(1.4);
  backdrop-filter: blur(22px) saturate(1.4);
  border-left: 1px solid var(--glass-overlay-border, var(--border-l1, #eef1f6));
  box-shadow: var(--glass-overlay-shadow, var(--shadow-lv3, 0 12px 32px rgba(31, 42, 68, 0.16)));
  /* 父级 .assistant-root 为 pointer-events:none（仅 .assistant-root > * 可点）；
     拆分后子组件根节点已随 scoped 继承可命中，这里显式声明以保证生效结果不依赖继承细节 */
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
  font-size: 14px;
  color: var(--text-strong, #1f2a44);
}
.assistant-head-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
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
  border-radius: 6px;
  background: transparent;
  color: var(--text-dim, #8a94a8);
  cursor: pointer;
  font-size: 14px;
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
  border-radius: 8px;
  background: var(--bg-input, #fff);
  color: var(--text-main, #3a4660);
  font-size: 12.5px;
}
.assistant-mode-badge {
  font-size: 12.5px;
  padding: 2px 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-primary, #4f6ef7) 12%, transparent);
  color: var(--color-primary, #4f6ef7);
  white-space: nowrap;
}
.assistant-confirm-select {
  font-size: 12.5px;
  padding: 2px 6px;
  border: 1px solid var(--border-l2, #e5e9f2);
  border-radius: 999px;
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
  border-radius: 10px;
  padding: 8px 10px;
  font-size: 13px;
  line-height: 1.5;
  color: var(--text-main, #3a4660);
  background: var(--bg-input, #fff);
}
.assistant-textarea:focus {
  outline: none;
  border-color: var(--color-primary, #4f6ef7);
}
/* V2.0 a11y：:focus 上的 outline:none 会连键盘焦点一起吃掉（WCAG 2.4.7）。
   鼠标聚焦仍走上面的边框变色；键盘聚焦补一圈实心焦点环。 */
.assistant-textarea:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: -2px;
}
.assistant-send {
  align-self: flex-end;
  padding: 8px 16px;
  border: none;
  border-radius: 10px;
  background: var(--color-primary, #4f6ef7);
  color: #fff;
  font-size: 13px;
  cursor: pointer;
}
.assistant-send:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
</style>
