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

// Project assistant API: session CRUD, messages, task-backed replies and debug helpers.
import { configuration, unwrap } from './client'
import { AssistantApi } from './generated/api/assistant-api'
import http from './http'
import { cancelTask, listActiveTasks, subscribeTask } from './tasks'

const assistantApi = new AssistantApi(configuration)

const TURN_EVENTS = ['meta', 'tool', 'confirm', 'token', 'done']

/**
 * 项目会话列表（按更新时间倒序）。
 * @param {number|string} projectId 项目 ID
 */
export const listAssistantSessions = (projectId) => unwrap(assistantApi.assistantSessions(projectId))

/**
 * 新建会话。
 * @param {number|string} projectId 项目 ID
 * @param {object} [body] { title?, defaultMode? }
 */
export const createAssistantSession = (projectId, body = {}) => unwrap(assistantApi.assistantCreate(projectId, body))

/** 单会话。 */
export const getAssistantSession = (projectId, sessionId) => unwrap(assistantApi.assistantOne(projectId, sessionId))

/** 删除会话（级联消息）。 */
export const deleteAssistantSession = (projectId, sessionId) =>
  unwrap(assistantApi.assistantDelete(projectId, sessionId))

/** 更新会话默认回答模式（narrative/fact）。 */
export const updateAssistantSessionMode = (projectId, sessionId, mode) =>
  unwrap(assistantApi.assistantUpdateMode(projectId, sessionId, { mode }))

/** 更新会话干预确认粒度（strict 严格 / standard 标准 / trust 信任）。 */
export const updateAssistantSessionConfirmMode = (projectId, sessionId, mode) =>
  unwrap(assistantApi.assistantUpdateConfirmMode(projectId, sessionId, { mode }))

/** 确认并执行待确认干预计划。 */
export const confirmAssistantIntervention = (projectId, sessionId, planId) =>
  unwrap(assistantApi.assistantConfirmIntervention(projectId, sessionId, planId))

/** 取消待确认干预计划。 */
export const cancelAssistantIntervention = (projectId, sessionId, planId) =>
  unwrap(assistantApi.assistantCancelIntervention(projectId, sessionId, planId))

/** 修改后执行：修改待确认计划参数后直接执行。 */
export const reviseAssistantIntervention = (projectId, sessionId, planId, params) =>
  unwrap(assistantApi.assistantReviseIntervention(projectId, sessionId, planId, { params }))

/** 会话消息列表（时间正序）。 */
export const listAssistantMessages = (projectId, sessionId) =>
  unwrap(assistantApi.assistantMessages(projectId, sessionId))

/**
 * 一轮对话（SSE 流式）。
 * @param {number|string} projectId 项目 ID
 * @param {number|string} sessionId 会话 ID
 * @param {string} question 用户问题
 * @param {string} [mode] 逐轮模式覆盖（narrative/fact）
 * @param {object} handlers { onMeta, onTool, onToken, onDone, onError }
 * @returns {{ cancel: () => void }}
 */
export function chatAssistant(projectId, sessionId, question, mode, handlers = {}) {
  let taskId = null
  let subscription = null
  let stopped = false
  let detached = false

  const closeView = () => {
    if (subscription) {
      subscription.close()
      subscription = null
    }
  }

  const handle = {
    cancel() {
      if (stopped) return
      stopped = true
      closeView()
      if (taskId) void cancelTask(taskId).catch(() => {})
    },
    detach() {
      detached = true
      closeView()
    }
  }

  void (async () => {
    try {
      const task = await http.post(
        `/api/v1/assistant/worlds/${projectId}/sessions/${sessionId}/chat/runs`,
        { question, mode: mode || undefined },
        { timeout: 0 }
      )
      taskId = task.taskId
      if (stopped) {
        void cancelTask(taskId).catch(() => {})
        return
      }
      if (detached) return
      subscription = subscribeAssistantTask(taskId, handlers, () => !stopped && !detached, closeView)
      if (stopped || detached) closeView()
    } catch (e) {
      if (!stopped && !detached) handlers.onError?.({ message: e?.message || '' })
    }
  })()
  return handle
}

/**
 * Subscribes to a live assistant task so a reloaded or revisited panel can rebuild the reply.
 * Closing this view never cancels the task.
 */
export function subscribeAssistantTask(taskId, handlers = {}, active = () => true, onClosed = () => {}) {
  return subscribeTask(
    taskId,
    {
      events: TURN_EVENTS,
      onEvent: (name, data) => {
        if (!active()) return
        if (name === 'meta') handlers.onMeta?.(data)
        else if (name === 'tool') handlers.onTool?.(data)
        else if (name === 'confirm') handlers.onConfirm?.(data)
        else if (name === 'token') handlers.onToken?.(data)
      },
      onTerminal: (name, data) => {
        const stillActive = active()
        onClosed()
        if (!stillActive) return
        if (name === 'result') handlers.onDone?.(data || {})
        else if (name === 'error' || name === 'cancelled') handlers.onError?.({ message: data?.message || '' })
      }
    },
    0
  )
}

/** Returns the active assistant turn for a session, if the backend still owns one. */
export async function findActiveAssistantTurn(sessionId) {
  const tasks = await listActiveTasks({ scope: `assistant-session:${sessionId}`, kind: 'assistant-chat' })
  return (tasks || []).find((task) => task && task.taskId) || null
}

/** 工具清单（调试）。 */
export const listAssistantTools = () => unwrap(assistantApi.assistantTools())

/** docs 索引状态。 */
export const getAssistantDocsIndexStatus = () => unwrap(assistantApi.assistantDocsIndexStatus())

/** docs 索引手动重建。 */
export const rebuildAssistantDocsIndex = (projectId) => unwrap(assistantApi.assistantDocsIndexRebuild({ projectId }))
