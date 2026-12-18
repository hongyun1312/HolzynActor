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
 * Dialogue streaming state machine.
 *
 * Owns send, rewrite and stop, the POST SSE wiring, single and group event routing, the generation
 * stopwatch, the streaming placeholder bubbles, and the resync that follows a finished or failed run.
 *
 * Ordering matters. A send inserts the local user message first (plus an assistant placeholder in
 * single chat), then scrolls, then opens the stream. Opening a stream closes any previous one first,
 * and this is the only SSE subscription point: the unmount cleanup registered here is the only one
 * too.
 *
 * There is still exactly one copy of the state. Messages, the current session and the input are the
 * refs handed in by the parent; nothing here clones or deep-copies them.
 */

import { onBeforeUnmount, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { SSE_EVENTS } from '@/shared/sse/sseClient'
import { runDialogueTurn } from '@/shared/api/dialogueRuns'

/**
 * Wires the dialogue stream to the parent's refs.
 *
 * Every option is a reactive reference owned by the caller, so the returned functions mutate the
 * same state the template renders; `scrollBottom` and `autoResize` are callbacks that reach into the
 * child components owning those DOM nodes.
 */
export function useDialogueStream(options) {
  const { projectId, session, messages, input, scrollBottom, syncMessages, loadSessions, autoResize } = options
  const { t } = useI18n()

  /** Stream mode: single or group; it decides how incoming events are routed. */
  const streamMode = ref('single')
  const streaming = ref(false)
  const streamClient = ref(null)

  let startTs = 0
  const elapsedSec = ref(0)
  let timer = null

  // ==================== send / rewrite / stop ====================
  function send() {
    const content = input.value.trim()
    if (!content || !session.value || streaming.value) return
    input.value = ''
    autoResize()
    messages.value.push({
      id: `u${Date.now()}`,
      sessionId: session.value.id,
      role: 'user',
      characterRef: null,
      characterName: null,
      content,
      metaJson: null,
      seq: null,
      streaming: false,
      swipes: [],
      kind: null,
      _key: `u${Date.now()}`
    })
    if (session.value.type === 'group') {
      // Group chat streams member by member; a bubble is created per group-member event.
      streamMode.value = 'group'
      scrollBottom()
      openStream('groupChat', { content })
      return
    }
    streamMode.value = 'single'
    messages.value.push({
      id: `a${Date.now()}`,
      sessionId: session.value.id,
      role: 'assistant',
      characterRef: session.value.characterRef,
      characterName: session.value.characterName,
      content: '',
      metaJson: null,
      seq: null,
      streaming: true,
      swipes: [],
      kind: null,
      _key: `a${Date.now()}`
    })
    scrollBottom()
    openStream('chat', { content })
  }

  function rewriteMsg(msg) {
    if (!session.value || streaming.value || typeof msg.id !== 'number') return
    if (session.value.type === 'group') return // group rewrite is out of scope for now
    // Truncate locally first: the target and everything after it are dropped, matching the backend.
    const idx = messages.value.findIndex((m) => m.id === msg.id)
    if (idx < 0) return
    messages.value.splice(idx)
    messages.value.push({
      id: `a${Date.now()}`,
      sessionId: session.value.id,
      role: 'assistant',
      characterRef: session.value.characterRef,
      characterName: session.value.characterName,
      content: '',
      metaJson: null,
      seq: null,
      streaming: true,
      swipes: [],
      kind: null,
      _key: `a${Date.now()}`
    })
    scrollBottom()
    openStream('regenerate', { messageId: msg.id })
  }

  function stop() {
    // Cancelling the stream makes the backend drop the round; the placeholder goes, then resync.
    if (streamClient.value) {
      try {
        streamClient.value.cancel()
      } catch (_) {
        /* already closed */
      }
    }
    const idx = messages.value.findIndex((m) => m.streaming)
    if (idx >= 0) messages.value.splice(idx, 1)
    endStreaming()
    syncMessages()
  }

  // ==================== stream client (streamFetch: POST SSE) ====================
  function openStream(action, body) {
    closeStream()
    streaming.value = true
    startTs = Date.now()
    timer = setInterval(() => {
      elapsedSec.value = Math.floor((Date.now() - startTs) / 1000)
    }, 1000)
    try {
      streamClient.value = runDialogueTurn(projectId, session.value.id, action, body, {
        onEvent: handleStreamEvent,
        onTerminal: () => {
          if (!streaming.value) return
          endStreaming()
          // Reconcile with the backend once the turn ends: real ids, seq and counters.
          syncMessages()
          loadSessions()
        },
        onCancelled: () => {
          if (!streaming.value) return
          endStreaming()
          syncMessages()
        },
        onError: handleStreamError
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
      const row = [...messages.value].reverse().find((m) => m.streaming)
      if (row) {
        row.content += d.delta || ''
        scrollBottom()
      }
    } else if (name === SSE_EVENTS.DONE) {
      const row = [...messages.value].reverse().find((m) => m.streaming)
      if (row) {
        row.streaming = false
        if (d.messageId) row.id = d.messageId
        if (d.content) row.content = d.content
        if (d.seq != null) row.seq = d.seq
      }
    }
  }

  /** Group events: group-member opens a bubble, token fills it, group-member-done finalizes, done ends the round. */
  function handleGroupStreamEvent(name, d) {
    if (name === 'group-member') {
      messages.value.push({
        id: `g${Date.now()}`,
        sessionId: session.value.id,
        role: 'group',
        characterRef: d.characterRef,
        characterName: d.characterName,
        content: '',
        metaJson: null,
        seq: null,
        streaming: true,
        swipes: [],
        kind: null,
        _key: `g${Date.now()}-${d.characterRef}`
      })
      scrollBottom()
    } else if (name === SSE_EVENTS.TOKEN) {
      const row = [...messages.value].reverse().find((m) => m.streaming)
      if (row) {
        row.content += d.delta || ''
        scrollBottom()
      }
    } else if (name === 'group-member-done') {
      const row = [...messages.value].reverse().find((m) => m.streaming)
      if (row) {
        row.streaming = false
        if (d.messageId) row.id = d.messageId
        if (d.content) row.content = d.content
        if (d.seq != null) row.seq = d.seq
      }
    } else if (name === 'group-member-replace') {
      // Echoed clauses were cut server side; replace the bubble text so the echo never stays on screen.
      const row = [...messages.value].reverse().find((m) => m.streaming && m.characterRef === d.characterRef)
      if (row && d.content) row.content = d.content
    } else if (name === 'group-member-error') {
      // One member failed; drop its partial bubble and let the remaining members speak.
      const idx = messages.value.findIndex((m) => m.streaming)
      if (idx >= 0) messages.value.splice(idx, 1)
    } else if (name === SSE_EVENTS.ERROR) {
      // Fatal round error; streamFetch normally intercepts it before onEvent, kept as a safety net.
      const idx = messages.value.findIndex((m) => m.streaming)
      if (idx >= 0) messages.value.splice(idx, 1)
    } else if (name === SSE_EVENTS.DONE) {
      // Round finished: reconcile ids/seq and tell the user when nobody replied.
      const replied = Number(d.replied || 0)
      const failed = Number(d.failed || 0)
      endStreaming()
      syncMessages()
      loadSessions()
      if (replied === 0 && failed > 0 && !d.aborted) {
        ElMessage.warning(t('dialogue.stream.noResponse'))
      }
    }
  }

  function handleStreamError(err) {
    // Drop the streaming placeholder: on an error the backend stored nothing for it.
    const idx = messages.value.findIndex((m) => m.streaming)
    if (idx >= 0) messages.value.splice(idx, 1)
    endStreaming()
    let msg = t('dialogue.stream.generateFailed')
    if (err && err.kind === 'event' && err.data && err.data.message) msg = err.data.message
    else if (err && err.message) msg = err.message
    ElMessage.error(msg)
    // A failed or truncated rewrite may have changed nothing, so pull the truth back from the server.
    syncMessages()
    scrollBottom()
  }

  function endStreaming() {
    streaming.value = false
    if (timer) {
      clearInterval(timer)
      timer = null
    }
    elapsedSec.value = 0
    streamClient.value = null
  }

  function closeStream() {
    if (streamClient.value) {
      try {
        if (typeof streamClient.value.detach === 'function') streamClient.value.detach()
        else streamClient.value.cancel()
      } catch (_) {
        /* already closed */
      }
    }
    endStreaming()
  }

  // Unmount closes the stream; this is the only teardown registration on the page.
  onBeforeUnmount(() => {
    closeStream()
  })

  return { streamMode, streaming, elapsedSec, send, rewriteMsg, stop, closeStream }
}
