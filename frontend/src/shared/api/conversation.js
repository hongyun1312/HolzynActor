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

// 对话功能域 API：单聊/群聊会话 / 消息（SSE 流式）/ 世界事件注入 / 群聊配置
// 传输层为生成客户端；两条 SSE 通道列入例外清单，只把 URL 换成 /api/v1。
import { configuration, unwrap } from './client'
import { ConversationApi } from './generated/api/conversation-api'
import { ConversationCrudApi } from './generated/api/conversation-crud-api'
import { GroupChatConfigApi } from './generated/api/group-chat-config-api'
import http from './http'
import { cancelTask, listActiveTasks, subscribeTask } from './tasks'
import { runUnaryTask } from './unaryTasks'

const conversationApi = new ConversationApi(configuration)
const conversationCrudApi = new ConversationCrudApi(configuration)
const groupChatConfigApi = new GroupChatConfigApi(configuration)

// ==================== 对话 ====================
export const createConversation = (projectId, data) =>
  unwrap(conversationCrudApi.conversationcrudCreate(projectId, data))
export const fetchConversations = (projectId) => unwrap(conversationCrudApi.conversationcrudList(projectId))
export const fetchConversationDetail = (id) => unwrap(conversationCrudApi.conversationcrudDetail(id))
export const fetchMessages = (conversationId) => unwrap(conversationCrudApi.conversationcrudMessages(conversationId))
export const sendMessage = (conversationId, data) =>
  unwrap(conversationApi.conversationSendMessage(conversationId, data))
// 删除会话（连同消息一并删除）
export const deleteConversation = (id) => unwrap(conversationCrudApi.conversationcrudDelete(id))
// Stop the turn generating now: the server keeps the fragment it already produced and stores it as
// interrupted, so the bubble reads "stopped" instead of "failed". Idempotent.
export const stopGeneration = (conversationId) => http.post(`/api/v1/conversations/${conversationId}/stop`)
// SSE 流式通道 URL（EventSource 消费；不经过 axios 解包）
export const conversationStreamUrl = (conversationId, forceCharacterId) => {
  const q = forceCharacterId ? `?forceCharacterId=${forceCharacterId}` : ''
  return `/api/v1/conversations/${conversationId}/stream${q}`
}
// ：会话实时消息订阅 URL（NPC 内群围观：订阅型长连接，被动推送已落库消息；
// 事件：connected/ping/message-start/token/done/message[系统]；断线由统一客户端自动重连）
export const conversationLiveStreamUrl = (conversationId) => `/api/v1/conversations/${conversationId}/live-stream`

// ==================== 对话场景（所在地 + 世界时间） ====================
// 会话「对话场景」：{location?, gameTimeText?}（location 空串=清空为远程通讯）
export const updateConversationScene = (conversationId, data) =>
  unwrap(conversationCrudApi.conversationcrudUpdateScene(conversationId, data))
// AI 生成对话专属标题（创建弹窗「AI 重写」）：{characterId?, location?, gameTimeText?} → { title }
export const generateConversationTitle = (projectId, data) =>
  runUnaryTask(`/api/v1/worlds/${projectId}/conversations/generate-title/runs`, data)

// ==================== 世界事件 + 无玩家轮次 ====================
// 世界事件：手填文本或 AI 生成（generate:true），返回后前端打开 SSE 触发在场角色回应
export const injectWorldEvent = (conversationId, data) =>
  unwrap(conversationApi.conversationWorldEvent(conversationId, data))
// 「无玩家轮次」自主推进
export const advanceConversation = (conversationId) => unwrap(conversationApi.conversationAdvance(conversationId))

const TURN_EVENTS = ['message-start', 'token', 'done']

/**
 * Starts or joins the backend-owned player turn for a conversation.
 * Closing the view detaches only; explicit cancellation stops the backend task.
 */
export function runConversationTurn(conversationId, forceCharacterId, handlers = {}) {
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
  handle.close = handle.detach
  void (async () => {
    try {
      const task = await http.post(
        `/api/v1/conversations/${conversationId}/runs`,
        { forceCharacterId: forceCharacterId || undefined },
        { timeout: 0 }
      )
      taskId = task.taskId
      if (stopped) {
        void cancelTask(taskId).catch(() => {})
        return
      }
      if (detached) return
      subscription = subscribeConversationTask(taskId, handlers, () => !stopped && !detached, closeView)
      if (stopped || detached) closeView()
    } catch (e) {
      if (!stopped && !detached) handlers.onError?.({ message: e?.message || '' })
    }
  })()
  return handle
}

/** Subscribes to a live conversation turn without owning or cancelling it. */
export function subscribeConversationTask(taskId, handlers = {}, active = () => true, onClosed = () => {}) {
  return subscribeTask(
    taskId,
    {
      events: TURN_EVENTS,
      onEvent: (name, data) => {
        if (active()) handlers.onEvent?.(name, data)
      },
      onTerminal: (name, data) => {
        const stillActive = active()
        onClosed()
        if (!stillActive) return
        if (name === 'result') handlers.onResult?.(data || {})
        else if (name === 'error' || name === 'cancelled') {
          handlers.onError?.({ kind: 'event', data: data || {} })
        }
      }
    },
    0
  )
}

/** Returns the active backend turn for a conversation, if one exists. */
export async function findActiveConversationTurn(conversationId) {
  const tasks = await listActiveTasks({ scope: `conversation:${conversationId}`, kind: 'conversation-turn' })
  return (tasks || []).find((task) => task && task.taskId) || null
}

// ==================== 群聊配置（用户级） ====================
// 每轮回复上限：GET 读取 / PUT 修改（1~20，持久化）
export const fetchGroupChatConfig = () => unwrap(groupChatConfigApi.groupchatconfigGet())
export const saveGroupChatConfig = (data) => unwrap(groupChatConfigApi.groupchatconfigPut(data))

// ==================== Auto play (single chat: hand over a scenario, the character keeps going) ====================
// Start: the scenario is stored as a scene message, then the server loop generates beat by beat, so closing
// the page does not stop the performance.
export const startAutoPlay = (conversationId, scenario) =>
  http.post(`/api/v1/conversations/${conversationId}/auto-play`, { scenario: scenario || undefined })
// Stop: the running beat is aborted and stored content is kept; silent=true means the player is speaking,
// so the server writes no closing note.
export const stopAutoPlay = (conversationId, silent) =>
  http.post(`/api/v1/conversations/${conversationId}/auto-play/stop`, silent ? { silent: true } : {})
// Status: restores the running badge and its subscription after a reload or a conversation switch.
export const fetchAutoPlayStatus = (conversationId) => http.get(`/api/v1/conversations/${conversationId}/auto-play`)

// ==================== 候选回复（输入框上方三选一） ====================
// 读取最近一批已存候选（零 AI）→ { messageId, options:[{tone,text}] }
export const fetchConversationSuggestions = (conversationId) =>
  http.get(`/api/v1/conversations/${conversationId}/suggestions`)
// 生成（或换一批）并覆盖落库；AI 生成走 20s 超时，比列表请求宽、比正文流式窄
export const generateConversationSuggestions = (conversationId) =>
  runUnaryTask(`/api/v1/conversations/${conversationId}/suggestions/runs`)
