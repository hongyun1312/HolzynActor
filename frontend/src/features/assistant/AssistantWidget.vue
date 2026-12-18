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
  <!-- Global assistant: floating launcher plus a right-hand slide-in panel, only on project pages. -->
  <div v-if="projectId" class="assistant-root">
    <!-- Collapsed state: draggable launcher whose glow follows the world running state. -->
    <AssistantLauncher :visible="!assistantState.sidebarOpen" :world-running="worldRunning" @open="openAssistant" />

    <!-- Expanded state: the slide-in side panel. -->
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
        @stop="cancelStream"
      />
    </transition>
  </div>
</template>

<script setup>
/**
 * Project-level AI assistant shell.
 *
 * Owns the project binding, keyboard shortcuts, world-running polling, width dragging and the
 * ask query parameter; rendering and streaming live in the child components. Panel width and
 * open state persist, while the active session and messages reset on reload.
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

/** Current project id; null outside project pages. */
const projectId = computed(() => {
  const id = route.params?.id
  return id ? Number(id) : null
})

/** Side panel ref used to scroll the message list; null while the panel is closed. */
const panelRef = ref(null)
const draft = ref('')

/** Scroll the message list to the bottom. */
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
  onInterventionRevise,
  cancelStream,
  detachStream
} = useAssistantChat({ projectId, onScroll: scrollBottom })

/** Last handled ask query value, preventing repeated handling on route loops. */
let lastAskHandled = null

/** Send the draft as a message over SSE. */
async function send() {
  const question = (draft.value || '').trim()
  if (!question || !projectId.value || !assistantState.activeSessionId || assistantState.streaming) return
  draft.value = ''
  sendQuestion(question)
}

/** Follow-up chip: send the suggestion as a new question. */
function askFollow(q) {
  draft.value = q
  send()
}

/** Whether the world is running; polled every 20 seconds for the launcher and header state. */
const worldRunning = ref(false)
let clockTimer = null

/** Poll the world running state. */
async function pollWorldRunning() {
  if (!projectId.value) return
  try {
    const vo = await http.get(`/api/worlds/${projectId.value}/world-clock`)
    worldRunning.value = vo && (vo.worldRunning === 1 || vo.worldRunning === true)
  } catch (_) {
    // Stay silent; treat an unavailable clock as stopped.
  }
}

// Width dragging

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

// Shortcuts and lifecycle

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
  // Esc closes the panel unless focus is in an editable element.
  if (ev.key === 'Escape' && assistantState.sidebarOpen) {
    const tag = ev.target?.tagName?.toLowerCase()
    const editable = tag === 'input' || tag === 'textarea' || tag === 'select' || ev.target?.isContentEditable
    if (!editable) closeAssistant()
  }
}

/** Consume the ask query parameter used by "Explain this decision" links. */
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
    detachStream()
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
  detachStream()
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
.assistant-root > * {
  pointer-events: auto;
}

/* Side panel slide animation */
.assistant-slide-enter-active,
.assistant-slide-leave-active {
  transition:
    transform var(--duration-panel) var(--ease-standard),
    opacity var(--duration-panel) var(--ease-standard);
}
.assistant-slide-enter-from,
.assistant-slide-leave-to {
  transform: translateX(32px);
  opacity: 0;
}
</style>
