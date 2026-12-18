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

// Project assistant chat orchestration: sessions, message accumulation, intervention
// confirmation and the pending-question queue. Scrolling is delegated through onScroll.
import { watch } from 'vue'
import { t } from '@/i18n'
import {
  cancelAssistantIntervention,
  chatAssistant,
  confirmAssistantIntervention,
  createAssistantSession,
  findActiveAssistantTurn,
  listAssistantMessages,
  listAssistantSessions,
  reviseAssistantIntervention,
  subscribeAssistantTask,
  updateAssistantSessionConfirmMode
} from '@/shared/api/assistant'
import { assistantState, enterProject } from '../assistantStore'

/**
 * options.projectId is the current project id or null; onScroll scrolls the message list.
 */
export function useAssistantChat({ projectId, onScroll }) {
  let msgSeq = 0
  /** Current SSE handle with a cancel method. */
  let activeStream = null

  function scrollBottom() {
    if (typeof onScroll === 'function') onScroll()
  }

  // Sessions and messages

  function pushMsg(msg) {
    msgSeq += 1
    assistantState.messages.push({ key: `m${msgSeq}`, ...msg })
    scrollBottom()
    // Return the reactive proxy so streaming callbacks mutate tracked state.
    return assistantState.messages[assistantState.messages.length - 1]
  }

  async function loadSessions() {
    if (!projectId.value) return
    enterProject(projectId.value)
    assistantState.loading = true
    try {
      const list = await listAssistantSessions(projectId.value)
      assistantState.sessions = list || []
      if (!list || !list.length) {
        await newSession()
      } else {
        const last = list[0]
        await selectSession(last.id)
      }
    } catch (e) {
      assistantState.lastError = e?.message || t('assistant.messages.sessionLoadFailed')
    } finally {
      assistantState.loading = false
    }
  }

  async function newSession() {
    if (!projectId.value) return
    try {
      const s = await createAssistantSession(projectId.value, {})
      assistantState.sessions.unshift(s)
      await selectSession(s.id)
    } catch (e) {
      assistantState.lastError = e?.message || t('assistant.messages.newSessionFailed')
    }
  }

  async function selectSession(id) {
    if (!projectId.value) return
    detachStream()
    assistantState.activeSessionId = id
    assistantState.messages = []
    try {
      const s = assistantState.sessions.find((x) => x.id === id)
      assistantState.defaultMode = s?.defaultMode || 'narrative'
      assistantState.confirmMode = s?.confirmMode || 'standard'
      const list = await listAssistantMessages(projectId.value, id)
      assistantState.messages = (list || []).map((m) => {
        const cp = confirmPlanOf(safeJson(m.cardJson))
        return {
          key: `h${m.id}`,
          role: m.role,
          content: m.content || '',
          mode: m.mode,
          card: safeJson(m.cardJson),
          sources: safeJson(m.sourcesJson),
          quickFollows: safeJson(m.quickFollowsJson),
          toolCalls: safeJson(m.toolCallsJson),
          confirmPlan: cp,
          confirmDone: !!cp,
          confirmResult: cp ? t('assistant.history.handled') : ''
        }
      })
      scrollBottom()
      await attachActiveTurn()
      drainPendingAsks()
    } catch (e) {
      assistantState.lastError = e?.message || t('assistant.messages.messageLoadFailed')
    }
  }

  /** Reconstruct a confirm plan from a historical confirmation card. */
  function confirmPlanOf(card) {
    if (!card || card.type !== 'confirm') return null
    const field = (labels) => {
      const hit = (card.fields || []).find((f) => f && labels.includes(f.label))
      return hit ? hit.value : null
    }
    const titlePrefix = /^(?:干预确认|Intervention confirmation)\s*·\s*/i
    const riskValue = field([t('assistant.history.fieldRisk'), '风险等级'])
    const highRisk = riskValue === t('assistant.history.riskHigh') || riskValue === '高' || riskValue === 'High'
    return {
      operation: null,
      operationLabel: card.title ? card.title.replace(titlePrefix, '') : t('assistant.history.worldIntervention'),
      detail: field([t('assistant.history.fieldDetail'), '操作详情']),
      impact: field([t('assistant.history.fieldImpact'), '影响范围']),
      risk: highRisk ? 'high' : 'low',
      riskLabel: highRisk ? t('assistant.confirm.riskHigh') : t('assistant.confirm.riskLow'),
      status: 'resolved'
    }
  }

  /** Send a question directly. */
  function sendQuestion(question) {
    if (!question || !projectId.value || !assistantState.activeSessionId || assistantState.streaming) return
    assistantState.lastError = null
    pushMsg({ role: 'user', content: question })
    // answer must be the reactive element returned by pushMsg.
    const answer = pushMsg({ role: 'assistant', content: '', streaming: true, toolCalls: [] })
    assistantState.streaming = true
    activeStream = chatAssistant(
      projectId.value,
      assistantState.activeSessionId,
      question,
      undefined,
      turnHandlers(answer)
    )
  }

  /** Event handlers shared by a fresh turn and a resumed subscription. */
  function turnHandlers(answer) {
    return {
      onMeta: (data) => {
        if (data?.mode) assistantState.defaultMode = data.mode
      },
      onTool: (data) => {
        if (data) answer.toolCalls.push({ name: data.name, summary: data.summary })
      },
      onConfirm: (data) => {
        if (data && data.planId) {
          answer.confirmPlan = { ...data, status: 'pending' }
          scrollBottom()
        }
      },
      onToken: (data) => {
        if (data && data.delta) {
          answer.content += data.delta
          scrollBottom()
        }
      },
      onDone: (data) => {
        if (data) {
          answer.content = data.content || answer.content
          answer.card = data.card || null
          answer.sources = data.sources || []
          answer.quickFollows = data.quickFollows || []
          if (data.toolCalls && data.toolCalls.length) answer.toolCalls = data.toolCalls
          if (data.awaitingConfirm && data.confirm && data.confirm.planId) {
            answer.confirmPlan = { ...data.confirm, status: 'pending' }
          }
        }
        answer.streaming = false
        assistantState.streaming = false
        activeStream = null
        refreshSessionsQuietly()
        drainPendingAsks()
        scrollBottom()
      },
      onError: (err) => {
        answer.content = (answer.content || '') + (err?.message || t('assistant.messages.answerFailed'))
        answer.error = true
        answer.streaming = false
        assistantState.streaming = false
        activeStream = null
        scrollBottom()
      }
    }
  }

  /** Reconnect to a backend-owned turn after returning to the session. */
  async function attachActiveTurn() {
    const sessionId = assistantState.activeSessionId
    if (!projectId.value || !sessionId || assistantState.streaming) return
    let task
    try {
      task = await findActiveAssistantTurn(sessionId)
    } catch (_) {
      return
    }
    if (!task || assistantState.activeSessionId !== sessionId || assistantState.streaming) return
    const answer = pushMsg({ role: 'assistant', content: '', streaming: true, toolCalls: [] })
    assistantState.streaming = true
    activeStream = subscribeAssistantTask(
      task.taskId,
      turnHandlers(answer),
      () => activeStream !== null && assistantState.activeSessionId === sessionId,
      () => {
        activeStream = null
      }
    )
  }

  /** Leave the current view without cancelling the backend-owned turn. */
  function detachStream() {
    if (activeStream && typeof activeStream.detach === 'function') activeStream.detach()
    const row = [...assistantState.messages].reverse().find((m) => m.streaming)
    if (row) row.streaming = false
    assistantState.streaming = false
    activeStream = null
  }

  /** Cancel the current streaming answer. */
  function cancelStream() {
    if (activeStream && typeof activeStream.cancel === 'function') activeStream.cancel()
    const row = [...assistantState.messages].reverse().find((m) => m.streaming)
    if (row) {
      row.streaming = false
      if (!row.content) assistantState.messages = assistantState.messages.filter((m) => m !== row)
    }
    assistantState.streaming = false
    activeStream = null
  }

  /** Update the active session's confirmation level. */
  async function onConfirmModeChange(mode) {
    // Update state before the request.
    assistantState.confirmMode = mode
    if (!projectId.value || !assistantState.activeSessionId) return
    try {
      const s = await updateAssistantSessionConfirmMode(projectId.value, assistantState.activeSessionId, mode)
      if (s) assistantState.confirmMode = s.confirmMode || mode
    } catch (e) {
      assistantState.lastError = e?.message || t('assistant.messages.confirmModeFailed')
      assistantState.confirmMode = 'standard'
    }
  }

  /** Confirm an intervention. */
  async function onInterventionConfirm(m) {
    const plan = m.confirmPlan
    if (!plan || !plan.planId || !projectId.value || !assistantState.activeSessionId) return
    m.confirmBusy = true
    assistantState.lastError = null
    try {
      const r = await confirmAssistantIntervention(projectId.value, assistantState.activeSessionId, plan.planId)
      m.confirmDone = true
      m.confirmResult = r?.resultText || t('assistant.messages.executed')
      if (r?.detail) m.content = r.detail
      refreshSessionsQuietly()
    } catch (e) {
      assistantState.lastError = e?.message || t('assistant.messages.interventionFailed')
      m.confirmResult = ''
      m.confirmDone = false
    } finally {
      m.confirmBusy = false
    }
  }

  /** Cancel an intervention. */
  async function onInterventionCancel(m) {
    const plan = m.confirmPlan
    if (!plan || !plan.planId || !projectId.value || !assistantState.activeSessionId) return
    m.confirmBusy = true
    assistantState.lastError = null
    try {
      const r = await cancelAssistantIntervention(projectId.value, assistantState.activeSessionId, plan.planId)
      m.confirmDone = true
      m.confirmResult = r?.resultText || t('assistant.messages.canceled')
      refreshSessionsQuietly()
    } catch (e) {
      assistantState.lastError = e?.message || t('assistant.messages.cancelFailed')
      m.confirmDone = false
    } finally {
      m.confirmBusy = false
    }
  }

  /** Revise plan params and execute. */
  async function onInterventionRevise(m, payload) {
    const plan = m.confirmPlan || (payload && payload.plan)
    if (!plan || !plan.planId || !projectId.value || !assistantState.activeSessionId) return
    const params = (payload && payload.params) || {}
    m.confirmBusy = true
    assistantState.lastError = null
    try {
      const r = await reviseAssistantIntervention(projectId.value, assistantState.activeSessionId, plan.planId, params)
      if (r?.status === 'failed') {
        // Invalid revisions keep the plan pending.
        assistantState.lastError = r.resultText || t('assistant.messages.reviseInvalidParams')
        m.confirmDone = false
        return
      }
      m.confirmDone = true
      m.confirmResult = r?.resultText || t('assistant.messages.executed')
      if (r?.detail) m.content = r.detail
      refreshSessionsQuietly()
    } catch (e) {
      assistantState.lastError = e?.message || t('assistant.messages.reviseFailed')
      m.confirmDone = false
    } finally {
      m.confirmBusy = false
    }
  }

  /** Send queued questions once a session is ready. */
  function drainPendingAsks() {
    if (!assistantState.activeSessionId) return
    while (assistantState.pendingAsks.length && !assistantState.streaming) {
      const q = assistantState.pendingAsks.shift()
      if (q) sendQuestion(q)
    }
  }

  /** Refresh sessions without surfacing errors. */
  async function refreshSessionsQuietly() {
    try {
      assistantState.sessions = (await listAssistantSessions(projectId.value)) || []
    } catch (_) {
      /* Stay silent. */
    }
  }

  /** Parse a backend JSON string, returning null on corrupt input. */
  function safeJson(s) {
    if (!s) return null
    try {
      return JSON.parse(s)
    } catch (_) {
      return null
    }
  }

  // Drain questions queued before the session became ready.
  watch(
    () => assistantState.activeSessionId,
    (id) => {
      if (id) drainPendingAsks()
    }
  )

  return {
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
  }
}
