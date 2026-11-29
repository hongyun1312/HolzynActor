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

/**
 * 对谈流式状态机（R6-A4 从 DialogueView 原样抽出，纯搬迁、零行为变更）。
 *
 * <p>职责：发送 / 重写 / 停止、POST SSE（{@code streamFetch}）接线、单聊与群聊事件路由、
 * 生成秒表、流式占位气泡的增删、完成/失败后的后端对齐。</p>
 *
 * <p><b>时序约定（勿改）</b>：
 * <ul>
 *   <li>发送先本地插入用户消息（单聊再插入 assistant 占位），随后 {@code scrollBottom()}，
 *       最后 {@code openStream()}——与拆分前的调用顺序一致；</li>
 *   <li>{@code openStream()} 内部先 {@code closeStream()}（保证同一时刻只有一个流）；</li>
 *   <li>SSE 订阅只有 {@code openStream()} 一处；卸载清理也只有这里注册的
 *       {@code onBeforeUnmount → closeStream()} 一处（拆分前是 DialogueView.onBeforeUnmount）。</li>
 * </ul></p>
 *
 * <p>状态仍只有一份：{@code messages} / 当前会话 / 输入框都是父组件传入的同一批 ref，
 * 本 composable 不复制、不深拷贝。</p>
 */

import { onBeforeUnmount, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  dialogueChatUrl, dialogueRegenerateUrl, dialogueGroupChatUrl
} from '@/shared/api'
import { streamFetch, SSE_EVENTS } from '@/shared/sse/sseClient'

/**
 * @param {Object} options 接线参数（全部来自父组件，保持同一批响应式引用）
 * @param {number} options.projectId 当前项目 id
 * @param {import('vue').Ref<Object|null>} options.session 当前会话
 * @param {import('vue').Ref<Array>} options.messages 已归一化的消息列表
 * @param {import('vue').Ref<string>} options.input 输入框文本
 * @param {() => void} options.scrollBottom 滚动到底（父组件在 nextTick 后转给 DialogueStream）
 * @param {() => Promise<void>} options.syncMessages 重新拉取消息并对齐
 * @param {() => Promise<void>} options.loadSessions 重新拉取会话列表
 * @param {() => void} options.autoResize 输入框自适应高度（转给 DialogueComposer）
 * @returns {{ streamMode: import('vue').Ref<string>, streaming: import('vue').Ref<boolean>,
 *   elapsedSec: import('vue').Ref<number>, send: () => void, rewriteMsg: (msg: Object) => void,
 *   stop: () => void, closeStream: () => void }}
 */
export function useDialogueStream(options) {
  const { projectId, session, messages, input, scrollBottom, syncMessages, loadSessions, autoResize } = options

  /** 当前流式模式：single 单聊 / group 群聊（事件路由分叉） */
  const streamMode = ref('single')
  const streaming = ref(false)
  const streamClient = ref(null)

  let startTs = 0
  const elapsedSec = ref(0)
  let timer = null

  // ==================== 发送 / 重写 / 停止 ====================
  function send() {
    const content = input.value.trim()
    if (!content || !session.value || streaming.value) return
    input.value = ''
    autoResize()
    messages.value.push({
      id: `u${Date.now()}`, sessionId: session.value.id, role: 'user',
      characterRef: null, characterName: null, content, metaJson: null,
      seq: null, streaming: false, swipes: [], kind: null, _key: `u${Date.now()}`
    })
    if (session.value.type === 'group') {
      // 群聊：逐角色串行流式（group-member 事件按成员创建气泡）
      streamMode.value = 'group'
      scrollBottom()
      openStream(dialogueGroupChatUrl(projectId, session.value.id), { content })
      return
    }
    streamMode.value = 'single'
    messages.value.push({
      id: `a${Date.now()}`, sessionId: session.value.id, role: 'assistant',
      characterRef: session.value.characterRef, characterName: session.value.characterName,
      content: '', metaJson: null, seq: null, streaming: true, swipes: [], kind: null, _key: `a${Date.now()}`
    })
    scrollBottom()
    openStream(dialogueChatUrl(projectId, session.value.id), { content })
  }

  function rewriteMsg(msg) {
    if (!session.value || streaming.value || typeof msg.id !== 'number') return
    if (session.value.type === 'group') return // 群聊重写暂不支持（M5 边界）
    // 本地截断：目标及其后作废（对齐后端语义），随后流式占位
    const idx = messages.value.findIndex(m => m.id === msg.id)
    if (idx < 0) return
    messages.value.splice(idx)
    messages.value.push({
      id: `a${Date.now()}`, sessionId: session.value.id, role: 'assistant',
      characterRef: session.value.characterRef, characterName: session.value.characterName,
      content: '', metaJson: null, seq: null, streaming: true, swipes: [], kind: null, _key: `a${Date.now()}`
    })
    scrollBottom()
    openStream(dialogueRegenerateUrl(projectId, session.value.id), { messageId: msg.id })
  }

  function stop() {
    // 取消流：后端断流不落库；本地移除占位后重拉对齐
    if (streamClient.value) {
      try { streamClient.value.cancel() } catch (_) { /* 忽略 */ }
    }
    const idx = messages.value.findIndex(m => m.streaming)
    if (idx >= 0) messages.value.splice(idx, 1)
    endStreaming()
    syncMessages()
  }

  // ==================== 流式客户端（streamFetch：POST SSE） ====================
  function openStream(url, body) {
    closeStream()
    streaming.value = true
    startTs = Date.now()
    timer = setInterval(() => { elapsedSec.value = Math.floor((Date.now() - startTs) / 1000) }, 1000)
    try {
      streamClient.value = streamFetch({
        url,
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        onEvent: handleStreamEvent,
        onError: handleStreamError,
        onDone: () => {
          endStreaming()
          // 完成后对齐后端（真实 id/seq/计数）
          syncMessages()
          loadSessions()
        }
      })
    } catch (e) {
      handleStreamError({ message: e.message })
    }
  }

  function handleStreamEvent(name, d) {
    if (!d || typeof d !== 'object') return
    if (streamMode.value === 'group') {
      handleGroupStreamEvent(name, d)
      return
    }
    if (name === SSE_EVENTS.TOKEN) {
      const row = [...messages.value].reverse().find(m => m.streaming)
      if (row) {
        row.content += d.delta || ''
        scrollBottom()
      }
    } else if (name === SSE_EVENTS.DONE) {
      const row = [...messages.value].reverse().find(m => m.streaming)
      if (row) {
        row.streaming = false
        if (d.messageId) row.id = d.messageId
        if (d.content) row.content = d.content
        if (d.seq != null) row.seq = d.seq
      }
    }
  }

  /** 群聊流式事件：group-member（新角色气泡）→ token（当前气泡）→ group-member-done（定稿）→ done（整轮结束）。 */
  function handleGroupStreamEvent(name, d) {
    if (name === 'group-member') {
      messages.value.push({
        id: `g${Date.now()}`, sessionId: session.value.id, role: 'group',
        characterRef: d.characterRef, characterName: d.characterName,
        content: '', metaJson: null, seq: null, streaming: true, swipes: [], kind: null,
        _key: `g${Date.now()}-${d.characterRef}`
      })
      scrollBottom()
    } else if (name === SSE_EVENTS.TOKEN) {
      const row = [...messages.value].reverse().find(m => m.streaming)
      if (row) {
        row.content += d.delta || ''
        scrollBottom()
      }
    } else if (name === 'group-member-done') {
      const row = [...messages.value].reverse().find(m => m.streaming)
      if (row) {
        row.streaming = false
        if (d.messageId) row.id = d.messageId
        if (d.content) row.content = d.content
        if (d.seq != null) row.seq = d.seq
      }
    } else if (name === 'group-member-replace') {
      // V1.3 修 D13：后端剪掉了照抄他人的片段 → 用清洗后的文本替换气泡内容（避免回声上屏）
      const row = [...messages.value].reverse().find(m => m.streaming && m.characterRef === d.characterRef)
      if (row && d.content) row.content = d.content
    } else if (name === SSE_EVENTS.ERROR) {
      // 单成员生成失败：移除该成员的空/半截气泡，整轮继续（其余角色照常说话）
      const idx = messages.value.findIndex(m => m.streaming)
      if (idx >= 0) messages.value.splice(idx, 1)
    } else if (name === SSE_EVENTS.DONE) {
      // 整轮结束 → 结束后台对齐（真实 id/seq/计数）
      endStreaming()
      syncMessages()
      loadSessions()
    }
  }

  function handleStreamError(err) {
    // 移除流式占位（error 时后端未落库回复）
    const idx = messages.value.findIndex(m => m.streaming)
    if (idx >= 0) messages.value.splice(idx, 1)
    endStreaming()
    let msg = '生成失败，请重试'
    if (err && err.kind === 'event' && err.data && err.data.message) msg = err.data.message
    else if (err && err.message) msg = err.message
    ElMessage.error(msg)
    // 重写失败/截断回滚：重拉后端对齐（后端可能未变更）
    syncMessages()
    scrollBottom()
  }

  function endStreaming() {
    streaming.value = false
    if (timer) { clearInterval(timer); timer = null }
    elapsedSec.value = 0
    streamClient.value = null
  }

  function closeStream() {
    if (streamClient.value) {
      try { streamClient.value.cancel() } catch (_) { /* 忽略 */ }
    }
    endStreaming()
  }

  // 卸载时断流（拆分前为 DialogueView.onBeforeUnmount(() => closeStream())，全页仅此一处）
  onBeforeUnmount(() => {
    closeStream()
  })

  return { streamMode, streaming, elapsedSec, send, rewriteMsg, stop, closeStream }
}
