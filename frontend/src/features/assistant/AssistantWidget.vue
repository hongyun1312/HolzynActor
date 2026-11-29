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
  <!-- 全局助手：浮窗按钮 + 右侧滑入侧边栏（跨页面保持；仅项目页可用） -->
  <div v-if="projectId" class="assistant-root">
    <!-- 默认态：右下角浮窗按钮（可拖拽 + 呼吸光效随世界运行亮灭；开/关带缩放淡入动画，避免生硬消失） -->
    <AssistantLauncher :visible="!assistantState.sidebarOpen" :world-running="worldRunning" @open="openAssistant" />

    <!-- 展开态：右侧侧边栏（滑入/滑出动画） -->
    <transition name="assistant-slide">
      <AssistantPanel
        v-if="assistantState.sidebarOpen"
        ref="panelRef"
        v-model:draft="draft"
        :width="assistantState.width"
        :world-running="worldRunning"
        :sessions="assistantState.sessions"
        :active-session-id="assistantState.activeSessionId"
        :default-mode="assistantState.defaultMode"
        :confirm-mode="assistantState.confirmMode"
        :messages="assistantState.messages"
        :last-error="assistantState.lastError"
        :streaming="assistantState.streaming"
        @new-session="newSession"
        @close="closeAssistant"
        @session-change="selectSession"
        @confirm-mode-change="onConfirmModeChange"
        @resize-start="startWidthDrag"
        @send="send"
        @follow="askFollow"
        @confirm="onInterventionConfirm"
        @revise="onInterventionRevise"
        @cancel="onInterventionCancel"
      />
    </transition>
  </div>
</template>

<script setup>
/**
 * 项目级 AI 助手全局组件（M1+M2）——拆分后的编排层。
 *
 * <p>职责：路由 projectId 绑定、Ctrl+Shift+A / Esc 快捷键、世界运行状态轮询、
 * 面板宽度拖拽、ask 查询参数消费；其余按职责拆给子组件：
 * AssistantLauncher（浮窗）、AssistantPanel（侧栏容器）、AssistantMessageList（消息渲染）、
 * useAssistantChat（SSE 订阅 / 消息累加 / 会话与干预）。</p>
 *
 * <p>状态纪律：面板宽度与展开态=记忆态（落盘保持）；当前会话与消息=会话态（刷新回空）。
 * 本项目页才展示（projectId 由路由推导），跨路由保持不关闭。</p>
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AssistantLauncher from './components/AssistantLauncher.vue'
import AssistantPanel from './components/AssistantPanel.vue'
import { useAssistantChat } from './components/useAssistantChat'
import {
  assistantState,
  askAssistant,
  closeAssistant,
  enterProject,
  openAssistant,
  setAssistantWidth,
  ASSISTANT_WIDTH_RANGE
} from './assistantStore'
import http from '@/shared/api/http'

const route = useRoute()
const router = useRouter()

/** 当前项目 ID（仅项目页可用） */
const projectId = computed(() => {
  const id = route.params?.id
  return id ? Number(id) : null
})

/** 侧栏容器（滚动转发到消息列表；面板关闭时为 null，滚动静默跳过） */
const panelRef = ref(null)
const draft = ref('')

/** 滚动到底部（消息列表 DOM 在 AssistantPanel → AssistantMessageList 内部）。 */
function scrollBottom() {
  if (panelRef.value) panelRef.value.scrollToBottom()
}

const {
  loadSessions,
  newSession,
  selectSession,
  sendQuestion,
  onConfirmModeChange,
  onInterventionConfirm,
  onInterventionCancel,
  onInterventionRevise
} = useAssistantChat({ projectId, onScroll: scrollBottom })

/** 已消费的 ask 参数（防路由回环重复处理） */
let lastAskHandled = null

/** 发送消息（SSE 流式）。 */
async function send() {
  const question = (draft.value || '').trim()
  if (!question || !projectId.value || !assistantState.activeSessionId || assistantState.streaming) return
  draft.value = ''
  sendQuestion(question)
}

/** 点击快速追问（直接作为新问题发送）。 */
function askFollow(q) {
  draft.value = q
  send()
}

/** 世界是否运行（浮窗光效 + 侧栏头部状态点；每 20s 轮询一次时钟） */
const worldRunning = ref(false)
let clockTimer = null

/** 世界运行状态轮询（浮窗呼吸光效）。 */
async function pollWorldRunning() {
  if (!projectId.value) return
  try {
    const vo = await http.get(`/api/worlds/${projectId.value}/world-clock`)
    worldRunning.value = vo && (vo.worldRunning === 1 || vo.worldRunning === true)
  } catch (_) {
    // 静默：时钟不可用时光效按静止处理
  }
}

// ==================== 宽度拖拽 ====================

let widthDragging = false

function startWidthDrag(ev) {
  if (ev.button !== 0) return
  widthDragging = true
  const startX = ev.clientX
  const startWidth = assistantState.width
  const move = (e) => {
    if (!widthDragging) return
    const next = startWidth - (e.clientX - startX)
    const { min, max } = ASSISTANT_WIDTH_RANGE
    setAssistantWidth(Math.min(max, Math.max(min, next)))
  }
  const up = () => {
    widthDragging = false
    window.removeEventListener('mousemove', move)
    window.removeEventListener('mouseup', up)
    document.body.style.cursor = ''
  }
  document.body.style.cursor = 'col-resize'
  window.addEventListener('mousemove', move)
  window.addEventListener('mouseup', up)
}

// ==================== 快捷键 / 生命周期 ====================

function onKeydown(ev) {
  const ctrl = ev.ctrlKey || ev.metaKey
  if (ctrl && ev.shiftKey && !ev.altKey && (ev.key === 'A' || ev.key === 'a')) {
    ev.preventDefault()
    if (projectId.value) {
      if (assistantState.sidebarOpen) closeAssistant()
      else openAssistant()
    }
    return
  }
  // Esc 收起侧边栏（输入框内不拦截）
  if (ev.key === 'Escape' && assistantState.sidebarOpen) {
    const tag = ev.target?.tagName?.toLowerCase()
    const editable = tag === 'input' || tag === 'textarea' || tag === 'select' || ev.target?.isContentEditable
    if (!editable) closeAssistant()
  }
}

/** 处理路由 ask 参数（调试页「解释这次决策」跳转入口）。 */
function handleRouteAsk() {
  const ask = route.query.ask
  if (!ask || typeof ask !== 'string' || !ask.trim()) return
  if (lastAskHandled === ask) return
  lastAskHandled = ask
  if (projectId.value) {
    askAssistant(ask.trim())
    router.replace({ query: { ...route.query, ask: undefined } }).catch(() => {})
  }
}

watch(projectId, (pid, oldPid) => {
  if (pid && pid !== oldPid) {
    enterProject(pid)
    loadSessions()
    pollWorldRunning()
    handleRouteAsk()
  }
})

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  if (projectId.value) {
    enterProject(projectId.value)
    loadSessions()
    pollWorldRunning()
    handleRouteAsk()
  }
  clockTimer = setInterval(pollWorldRunning, 20000)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  if (clockTimer) clearInterval(clockTimer)
})
</script>

<style scoped>
.assistant-root {
  position: fixed;
  inset: 0;
  pointer-events: none;
  z-index: var(--z-drawer, 40);
}
.assistant-root > * { pointer-events: auto; }

/* ===== 侧边栏滑入/滑出动画 ===== */
.assistant-slide-enter-active,
.assistant-slide-leave-active {
  transition: transform 0.24s ease, opacity 0.24s ease;
}
.assistant-slide-enter-from,
.assistant-slide-leave-to {
  transform: translateX(32px);
  opacity: 0;
}
</style>
