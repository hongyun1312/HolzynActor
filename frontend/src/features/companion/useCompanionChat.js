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

// 陪伴会话的状态机（加载 / 发送 / 排队 / 重说）。
//
// 为什么单独成 composable：这些状态彼此咬合——「正在发送」「她正在输入」「排队的下一句」
// 三者任一处理错，症状都是"发出去没反应"或"回了两遍"。把它们收在一个地方，
// 视图只负责画，不再各自维护一份 sending/typing 标志。
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getCompanion,
  getCompanionMessages,
  getCompanionStatus,
  markCompanionRead,
  newCompanionThread,
  regenerateCompanion,
  sendCompanionMessage
} from '@/shared/api/companion'

/**
 * 创建陪伴会话控制器。
 *
 * @param {number} companionId 角色 ID
 * @returns {object} 会话状态与动作
 */
export function useCompanionChat(companionId) {
  const detail = ref(null)
  const status = ref(null)
  const messages = ref([])
  const typing = ref(false)
  const sending = ref(false)
  const loading = ref(true)
  const error = ref('')

  /** 她说话期间收到的下一条消息（这一轮结束后发出去）。 */
  let queued = ''
  /** 后端下发的合并窗口（毫秒），第一轮开始前用默认值兜底。 */
  let mergeWindowMs = 1200
  let stream = null
  /** 本轮回复的气泡（连续段落共享一个 messageId）。 */
  let live = null
  let readMarked = new Set()

  async function load() {
    loading.value = true
    error.value = ''
    try {
      const [loadedDetail, history] = await Promise.all([
        getCompanion(companionId),
        getCompanionMessages(companionId, { limit: 60 })
      ])
      detail.value = loadedDetail
      status.value = loadedDetail?.status || null
      messages.value = (history || []).map(toViewModel)
    } catch (e) {
      error.value = e?.message || '加载失败'
    } finally {
      loading.value = false
    }
  }

  /**
   * 发一句。她正在说话时先排队，等这一轮结束再发。
   *
   * @param {string} content 用户输入
   */
  function send(content) {
    const text = String(content || '').trim()
    if (!text) return
    if (sending.value) {
      queued = text
      return
    }
    start(text)
  }

  /**
   * 重说：把她最后一条回复撤掉重新生成（不排队、不按字数等待）。
   */
  function regenerate() {
    if (sending.value) return
    const last = [...messages.value].reverse().find(m => m.role !== 'user')
    if (!last) {
      ElMessage.info('还没有可以重说的话')
      return
    }
    // 本地先撤掉，等服务端重生成后由 segment 事件重新长出来
    messages.value = messages.value.filter(m => m !== last)
    streamTurn({ url: regenerateCompanion })
  }

  /**
   * 换一个新会话（今天再开一段）。
   */
  async function changeThread() {
    if (sending.value) return
    try {
      await newCompanionThread(companionId)
      await load()
    } catch (e) {
      ElMessage.error('换会话失败：' + (e?.message || '请稍后重试'))
    }
  }

  /** 断开当前流（离开页面时调用）。 */
  function dispose() {
    if (stream) {
      try { stream.cancel() } catch (_) { /* 已经结束 */ }
      stream = null
    }
  }

  function start(text) {
    messages.value.push({
      messageId: null,
      role: 'user',
      content: text,
      segments: [],
      atEpochMilli: Date.now()
    })
    streamTurn({ send: text })
  }

  /**
   * 发起一条流并接上事件。
   *
   * @param {{send?: string, url?: Function}} turn 本轮是「发一句」还是「重说」
   */
  function streamTurn(turn) {
    sending.value = true
    typing.value = true
    live = null
    // 一轮只能收尾一次：done 事件与流的自然结束都会到达这里，重复收尾会把排队的
    // 下一句发两遍，也会让状态条多刷一次（症状是「说了两遍」与「未读数跳两下」）。
    let settled = false
    const settle = () => {
      if (settled) return
      settled = true
      finishTurn()
    }
    const handlers = {
      onEvent: (name, data) => {
        handleEvent(name, data)
        if (name === 'done') settle()
      },
      onError: (e) => {
        typing.value = false
        sending.value = false
        live = null
        ElMessage.error(e?.message || '她没回上来，稍后再试')
        settle()
      },
      onDone: () => settle()
    }
    try {
      stream = turn.send != null
        ? sendCompanionMessage(companionId, turn.send, handlers)
        : turn.url(companionId, handlers)
    } catch (e) {
      typing.value = false
      sending.value = false
      ElMessage.error('发送失败：' + (e?.message || '请稍后重试'))
    }
  }

  /**
   * 处理一个 SSE 事件。
   *
   * @param {string} name 事件名（ack/read/typing/segment/done）
   * @param {object} data 载荷
   */
  function handleEvent(name, data) {
    if (name === 'typing') {
      if (data?.mergeWindowMs) mergeWindowMs = data.mergeWindowMs
      typing.value = true
      return
    }
    if (name === 'segment') {
      typing.value = false
      appendSegment(data)
      return
    }
    if (name === 'read' && data?.messageId) {
      // 用户这句话她看到了：界面无需动作，但这里保留分支以便排查"已读没亮"的问题
      return
    }
    if (name === 'done') {
      typing.value = false
      if (data?.messageId && !readMarked.has(data.messageId)) {
        readMarked.add(data.messageId)
        markCompanionRead(companionId, data.messageId).then((result) => {
          if (status.value && result) status.value.unreadCount = result.unread
        }).catch(() => { /* 已读回执失败不影响对话 */ })
      }
    }
  }

  /** 往本轮气泡里追加一段（同一 messageId 共享一个气泡组）。 */
  function appendSegment(data) {
    if (!data) return
    const messageId = data.messageId || null
    if (!live || (messageId && live.messageId !== messageId)) {
      live = {
        messageId,
        role: 'companion',
        content: '',
        segments: [],
        atEpochMilli: data.atEpochMilli || Date.now()
      }
      messages.value.push(live)
    }
    live.segments.push({ text: data.content, atEpochMilli: data.atEpochMilli })
    live.content = live.segments.map(s => s.text).join('\n')
  }

  /** 一轮结束：刷新状态、放行排队的下一句。 */
  function finishTurn() {
    sending.value = false
    typing.value = false
    live = null
    const next = queued
    queued = ''
    refreshStatus()
    if (next) {
      // 等一个合并窗口再发：她刚说完，马上再丢一句会像连珠炮
      setTimeout(() => start(next), Math.max(0, mergeWindowMs))
    }
  }

  async function refreshStatus() {
    try {
      status.value = await getCompanionStatus(companionId)
    } catch (_) {
      /* 状态条读不到不影响对话 */
    }
  }

  return { detail, status, messages, typing, sending, loading, error, load, send, regenerate, changeThread, dispose }
}

/** 后端消息 → 界面模型。 */
function toViewModel(message) {
  const segments = Array.isArray(message?.segments) && message.segments.length
    ? message.segments
    : [{ text: message?.content || '', atEpochMilli: message?.createdAtEpochMilli }]
  return {
    messageId: message?.messageId || null,
    role: message?.role === 'user' ? 'user' : 'companion',
    content: message?.content || '',
    segments,
    atEpochMilli: message?.createdAtEpochMilli || 0
  }
}
