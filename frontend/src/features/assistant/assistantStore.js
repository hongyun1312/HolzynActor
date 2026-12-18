/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

// Project-level assistant state, a module singleton that survives route changes.
// Persistent: panel open state and width. In memory: active session, messages and streaming.
import { reactive, readonly } from 'vue'

const STORAGE_KEY = 'holzyn.ui.assistant.v1'

const ASSISTANT_WIDTH_DEFAULT = 400
const ASSISTANT_WIDTH_MIN = 320
const ASSISTANT_WIDTH_MAX = 640

/** Read persisted preferences, falling back silently when storage is corrupt. */
function loadPrefs() {
  const fallback = { sidebarOpen: false, width: ASSISTANT_WIDTH_DEFAULT }
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return fallback
    const p = JSON.parse(raw)
    return {
      sidebarOpen: !!p.sidebarOpen,
      width: clamp(Number(p.width) || ASSISTANT_WIDTH_DEFAULT)
    }
  } catch (_) {
    return fallback
  }
}

function clamp(w) {
  return Math.min(ASSISTANT_WIDTH_MAX, Math.max(ASSISTANT_WIDTH_MIN, w))
}

/** Module-level reactive state. */
export const assistantState = reactive({
  ...loadPrefs(),
  /** Current project id from the route; null hides the launcher. */
  projectId: null,
  /** Sessions ordered by update time descending. */
  sessions: [],
  /** Active session id. */
  activeSessionId: null,
  /** Default mode of the active session. */
  defaultMode: 'narrative',
  /** Intervention confirmation granularity: strict, standard or trust. */
  confirmMode: 'standard',
  /** User and assistant messages. */
  messages: [],
  /** Whether a reply is streaming. */
  streaming: false,
  /** Last error shown in the panel. */
  lastError: null,
  /** Panel loading state. */
  loading: false,
  /** Questions queued by external entry points, sent once a session is ready. */
  pendingAsks: []
})

/** Read-only view; mutations go through actions. */
export const assistant = readonly(assistantState)

/** Persist the open state and width. */
function persist() {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({
      sidebarOpen: assistantState.sidebarOpen,
      width: assistantState.width
    }))
  } catch (_) {
    // Ignore unavailable localStorage, for example in private mode.
  }
}

export const ASSISTANT_WIDTH_RANGE = { min: ASSISTANT_WIDTH_MIN, max: ASSISTANT_WIDTH_MAX }

/** Open the panel. */
export function openAssistant() {
  assistantState.sidebarOpen = true
  persist()
}

/** Close the panel while keeping the session and messages. */
export function closeAssistant() {
  assistantState.sidebarOpen = false
  assistantState.streaming = false
  persist()
}

/** Toggle the panel. */
export function toggleAssistant() {
  if (assistantState.sidebarOpen) closeAssistant()
  else openAssistant()
}

/** Set the panel width. */
export function setAssistantWidth(w) {
  assistantState.width = clamp(w)
  persist()
}

/** Enter a project and reset its session state when the project changes. */
export function enterProject(projectId) {
  if (assistantState.projectId !== projectId) {
    assistantState.projectId = projectId
    assistantState.sessions = []
    assistantState.activeSessionId = null
    assistantState.defaultMode = 'narrative'
    assistantState.confirmMode = 'standard'
    assistantState.messages = []
    assistantState.lastError = null
    assistantState.pendingAsks = []
  }
}

/** Open the panel and queue a question for an external entry point. */
export function askAssistant(question) {
  if (!question || !question.trim()) return
  openAssistant()
  assistantState.pendingAsks.push(question.trim())
}

/** Set the intervention confirmation granularity. */
export function setConfirmMode(mode) {
  assistantState.confirmMode = mode
}
