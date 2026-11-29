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

// 项目级 AI 助手 API（会话 CRUD / 消息 / SSE 流式对话 / 工具与 docs 索引调试）
// 传输层为生成客户端（R6-A3）；SSE 流式列入例外清单，走 shared/sse/sseClient.streamFetch
// （fetch + ReadableStream，事件：meta/tool/token/done/error），只把 URL 换成 /api/v1。
import { streamFetch } from '@/shared/sse/sseClient'
import { configuration, unwrap } from './client'
import { AssistantApi } from './generated/api/assistant-api'

const assistantApi = new AssistantApi(configuration)

/** SSE 例外路径前缀（生成客户端不参与流式读取） */
const streamBase = (projectId) => `/api/v1/assistant/worlds/${projectId}`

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

/** 修改后执行（M5）：修改待确认计划参数后直接执行。 */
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
  const { onMeta, onTool, onToken, onDone, onError } = handlers
  return streamFetch({
    url: `${streamBase(projectId)}/sessions/${sessionId}/chat`,
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ question, mode: mode || undefined }),
    onEvent: (name, data) => {
      if (name === 'meta') onMeta && onMeta(data)
      else if (name === 'tool') onTool && onTool(data)
      else if (name === 'token') onToken && onToken(data)
      else if (name === 'done') onDone && onDone(data)
    },
    onError: (err) => onError && onError(err)
    // 注意：不注册 streamFetch 的 onDone——终止事件(done)已由 onEvent 分发，
    // 若再注册 onDone 会在流结束后重复回调（M5 收尾抓修：onDone 双触发）。
  })
}

/** 工具清单（调试）。 */
export const listAssistantTools = () => unwrap(assistantApi.assistantTools())

/** docs 索引状态。 */
export const getAssistantDocsIndexStatus = () => unwrap(assistantApi.assistantDocsIndexStatus())

/** docs 索引手动重建。 */
export const rebuildAssistantDocsIndex = (projectId) => unwrap(assistantApi.assistantDocsIndexRebuild({ projectId }))
