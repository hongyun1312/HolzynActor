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

// 项目级 AI 助手对话编排（从 AssistantWidget.vue 纯提取，逻辑逐行照搬）。
//
// 职责：会话 CRUD（列表 / 新建 / 切换）、消息累加（SSE meta/tool/token/done）、
// 干预确认（确认 / 取消 / 修改后执行）、待发送问题队列消费。
// 不持有 DOM：滚动交给宿主传入的 onScroll（列表 DOM 归 AssistantMessageList）。
//
// SSE 生命周期归本 composable：chatAssistant 返回的 { cancel } 句柄保留在 activeStream，
// 由 cancelStream() 释放。拆分前该句柄被直接丢弃、也没有「中断 / 重试」入口，
// 因此 cancelStream 目前无 UI 调用（只保留能力，不改变任何交互）。
import { watch } from 'vue'
import {
  cancelAssistantIntervention,
  chatAssistant,
  confirmAssistantIntervention,
  createAssistantSession,
  listAssistantMessages,
  listAssistantSessions,
  reviseAssistantIntervention,
  updateAssistantSessionConfirmMode
} from '@/shared/api/assistant'
import { assistantState, enterProject } from '../assistantStore'

/**
 * @param {object} options
 * @param {import('vue').ComputedRef<number|null>} options.projectId 当前项目 ID（非项目页为 null）
 * @param {() => void} [options.onScroll] 消息追加 / 切换后滚到底部（宿主转发到消息列表）
 */
export function useAssistantChat({ projectId, onScroll }) {
  let msgSeq = 0
  /** 当前 SSE 句柄（{ cancel }）；拆分前被丢弃，这里仅保留以便后续「停止生成」接线。 */
  let activeStream = null

  function scrollBottom() {
    if (typeof onScroll === 'function') onScroll()
  }

  // ==================== 会话与消息 ====================

  function pushMsg(msg) {
    msgSeq += 1
    assistantState.messages.push({ key: `m${msgSeq}`, ...msg })
    scrollBottom()
    // 关键：返回「响应式代理包裹后的元素」——流式回调（content/card/sources/confirmPlan/streaming）
    // 对返回对象的原地变更才会被模板追踪。直接持有 push 前的原始对象变更不会触发更新
    // （第 61 轮冒烟抓修：此前返回 void，answer 的变更全部丢失，卡片/确认卡/流式内容均不渲染）。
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
      assistantState.lastError = e?.message || '会话加载失败'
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
      assistantState.lastError = e?.message || '新建会话失败'
    }
  }

  async function selectSession(id) {
    if (!projectId.value) return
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
          confirmResult: cp ? '该干预已处理（历史消息）' : ''
        }
      })
      scrollBottom()
      drainPendingAsks()
    } catch (e) {
      assistantState.lastError = e?.message || '消息加载失败'
    }
  }

  /** 历史消息里的确认卡片 → 还原为 confirm 计划载荷（展示执行/取消态）。 */
  function confirmPlanOf(card) {
    if (!card || card.type !== 'confirm') return null
    const field = (label) => {
      const hit = (card.fields || []).find((f) => f && f.label === label)
      return hit ? hit.value : null
    }
    // 历史消息无 planId（已处理），标记为已处理态不可再操作
    return {
      operation: null,
      operationLabel: card.title ? card.title.replace(/^干预确认\s*·\s*/, '') : '世界干预',
      detail: field('操作详情'),
      impact: field('影响范围'),
      risk: field('风险等级') === '高' ? 'high' : 'low',
      riskLabel: field('风险等级') || '低',
      status: 'resolved'
    }
  }

  /** 直接以给定问题发起一轮对话（内部入口共用）。 */
  function sendQuestion(question) {
    if (!question || !projectId.value || !assistantState.activeSessionId || assistantState.streaming) return
    assistantState.lastError = null
    pushMsg({ role: 'user', content: question })
    // answer 必须是 pushMsg 返回的响应式元素，流式回调对其原地变更才能驱动模板更新
    const answer = pushMsg({ role: 'assistant', content: '', streaming: true, toolCalls: [] })
    assistantState.streaming = true
    activeStream = chatAssistant(projectId.value, assistantState.activeSessionId, question, undefined, {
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
        answer.content = (answer.content || '') + (err?.message || '回答生成失败')
        answer.error = true
        answer.streaming = false
        assistantState.streaming = false
        activeStream = null
        scrollBottom()
      }
    })
  }

  /** 中断当前流式回答（当前无 UI 入口；拆分前同样没有，保留给后续「停止生成」按钮）。 */
  function cancelStream() {
    if (activeStream && typeof activeStream.cancel === 'function') activeStream.cancel()
    activeStream = null
  }

  /** 更新当前会话干预确认粒度（strict/standard/trust）。 */
  async function onConfirmModeChange(mode) {
    // 拆分前由选择器的 v-model setter 写入（setConfirmMode 也只是同一赋值），此处等价前置
    assistantState.confirmMode = mode
    if (!projectId.value || !assistantState.activeSessionId) return
    try {
      const s = await updateAssistantSessionConfirmMode(projectId.value, assistantState.activeSessionId, mode)
      if (s) assistantState.confirmMode = s.confirmMode || mode
    } catch (e) {
      assistantState.lastError = e?.message || '确认粒度更新失败'
      assistantState.confirmMode = 'standard'
    }
  }

  /** 确认执行干预。 */
  async function onInterventionConfirm(m) {
    const plan = m.confirmPlan
    if (!plan || !plan.planId || !projectId.value || !assistantState.activeSessionId) return
    m.confirmBusy = true
    assistantState.lastError = null
    try {
      const r = await confirmAssistantIntervention(projectId.value, assistantState.activeSessionId, plan.planId)
      m.confirmDone = true
      m.confirmResult = r?.resultText || '已执行'
      if (r?.detail) m.content = r.detail
      refreshSessionsQuietly()
    } catch (e) {
      assistantState.lastError = e?.message || '干预执行失败'
      m.confirmResult = ''
      m.confirmDone = false
    } finally {
      m.confirmBusy = false
    }
  }

  /** 取消干预。 */
  async function onInterventionCancel(m) {
    const plan = m.confirmPlan
    if (!plan || !plan.planId || !projectId.value || !assistantState.activeSessionId) return
    m.confirmBusy = true
    assistantState.lastError = null
    try {
      const r = await cancelAssistantIntervention(projectId.value, assistantState.activeSessionId, plan.planId)
      m.confirmDone = true
      m.confirmResult = r?.resultText || '已取消'
      refreshSessionsQuietly()
    } catch (e) {
      assistantState.lastError = e?.message || '取消失败'
      m.confirmDone = false
    } finally {
      m.confirmBusy = false
    }
  }

  /** 修改后执行（M5）：用户修改计划参数后直接执行。 */
  async function onInterventionRevise(m, payload) {
    const plan = m.confirmPlan || (payload && payload.plan)
    if (!plan || !plan.planId || !projectId.value || !assistantState.activeSessionId) return
    const params = (payload && payload.params) || {}
    m.confirmBusy = true
    assistantState.lastError = null
    try {
      const r = await reviseAssistantIntervention(projectId.value, assistantState.activeSessionId, plan.planId, params)
      if (r?.status === 'failed') {
        // 修改不合法：计划保持 pending，提示后用户可继续修改重试
        assistantState.lastError = r.resultText || '修改后执行失败（参数不合法）'
        m.confirmDone = false
        return
      }
      m.confirmDone = true
      m.confirmResult = r?.resultText || '已执行'
      if (r?.detail) m.content = r.detail
      refreshSessionsQuietly()
    } catch (e) {
      assistantState.lastError = e?.message || '修改后执行失败'
      m.confirmDone = false
    } finally {
      m.confirmBusy = false
    }
  }

  /** 消费待发送问题队列（会话就绪后逐条发送）。 */
  function drainPendingAsks() {
    if (!assistantState.activeSessionId) return
    while (assistantState.pendingAsks.length && !assistantState.streaming) {
      const q = assistantState.pendingAsks.shift()
      if (q) sendQuestion(q)
    }
  }

  /** 静默刷新会话列表（更新时间/标题变化）。 */
  async function refreshSessionsQuietly() {
    try {
      assistantState.sessions = (await listAssistantSessions(projectId.value)) || []
    } catch (_) {
      // 静默
    }
  }

  /** 后端 JSON 字符串 → 对象（损坏返回 null）。 */
  function safeJson(s) {
    if (!s) return null
    try {
      return JSON.parse(s)
    } catch (_) {
      return null
    }
  }

  // 会话就绪后消费待发送问题队列（「问问助手」可能先于会话加载完成触发）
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
    cancelStream
  }
}
