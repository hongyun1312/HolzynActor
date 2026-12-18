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
 * Chat sessions and streaming state: conversation list, active conversation, history,
 * NPC group watching, generation streams, the live world clock and shared location choices.
 * Scrolling stays in ChatMessageStream. This module owns the subscriptions and timers.
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { t } from '@/i18n'
import {
  fetchConversations,
  fetchMessages,
  sendMessage,
  stopGeneration as stopGenerationApi,
  fetchCharacters,
  conversationLiveStreamUrl,
  findActiveConversationTurn,
  runConversationTurn,
  subscribeConversationTask,
  fetchOrdinaryNpcs,
  fetchWorldClock,
  fetchWorldSetting,
  fetchWorldLocations
} from '@/shared/api'
import { createSubscription, SSE_EVENTS } from '@/shared/sse/sseClient'

/** Whether a conversation is a group chat. */
export function isGroup(c) {
  return c && c.mode === 'group'
}

/** Whether a conversation is an NPC inner group. */
export function isNpcGroup(c) {
  return c && c.conversationType === 'npc_group'
}

/** NPC group location: the conversation location, or the title without its suffix. */
export function npcGroupLocation(c) {
  if (!c) return ''
  if (c.location) return c.location
  const t = c.title || ''
  return t.replace(/\s*·\s*(NPC 内群|NPC inner group)\s*$/i, '').trim() || ''
}

/** Whether an NPC group has been archived. */
export function isArchived(c) {
  return c && c.status === 'archived'
}

/** Whether the player has joined an NPC group. */
export function isPlayerParticipated(c) {
  return c && !!c.playerParticipatedAt
}

/** Format a conversation timestamp. */
export function convTime(t) {
  if (!t) return ''
  return String(t).slice(0, 16).replace('T', ' ')
}

/**
 * Chat sessions and streaming state for a project.
 * scrollToBottom and the generation callbacks are supplied by the page.
 */
export function useChatStream(projectId, options = {}) {
  const { scrollToBottom = () => {}, onConversationOpened = () => {}, onGenerationSettled = () => {} } = options

  const conversations = ref([])
  const currentConv = ref(null)
  const messages = ref([])
  const characters = ref([])
  // Ordinary NPCs can be used as chat members
  const npcs = ref([])
  const input = ref('')
  const streaming = ref(false)
  // Generation stream client plus the NPC group watching subscription
  let genClient = null
  let liveSub = null
  const liveWatching = ref(false)
  const liveConnected = ref(false)
  // Generation timer
  let streamStartAt = null
  const elapsedSec = ref(0)
  let streamTimer = null
  // Forced speaker; empty means AI scheduling
  const forceSpeaker = ref(null)
  // Local placeholder for one-on-one streaming
  let aiMsg = null
  // Polling timer for resuming a turn still generating on the server
  let pendingPollTimer = null
  // World clock for the current project
  const worldClock = ref(null)
  // Prefer live world time; fall back to the conversation snapshot
  const liveGameTimeText = computed(() => worldClock.value?.gameTimeText || currentConv.value?.gameTimeText || '')
  // World clock poll timer
  let clockTimer = null
  // Location choices shared by the creation and edit dialogs
  const locationOptions = ref([])

  /** Resolve the speaker name for a message from current members, then characters. */
  function memberNameOfMsg(cid) {
    if (cid == null) return null
    const ms = (currentConv.value && currentConv.value.members) || []
    const m = ms.find((x) => x.characterId === cid)
    if (m && m.memberName) return m.memberName
    return charName(cid)
  }

  /** Character name by id. */
  function charName(cid) {
    const ch = characters.value.find((x) => x.id === cid)
    return ch ? ch.name : null
  }

  /** Load conversations, characters and ordinary NPCs. */
  async function loadAll() {
    try {
      conversations.value = await fetchConversations(projectId)
      characters.value = await fetchCharacters(projectId)
      try {
        const npcPage = await fetchOrdinaryNpcs(projectId, { page: 1, size: 200 })
        npcs.value = npcPage.list || []
      } catch (_) {
        npcs.value = []
      }
      // Open the most recently updated conversation on load.
      if (!currentConv.value && conversations.value.length) {
        await switchConv(conversations.value[0])
      }
    } catch (e) {
      ElMessage.error(e.message || t('chat.errors.loadFailed'))
    }
  }

  /** Reload only the conversation list. */
  async function reloadConversations() {
    conversations.value = await fetchConversations(projectId)
  }

  /** Load the current conversation's history. */
  async function loadMessages() {
    if (!currentConv.value) {
      messages.value = []
      return
    }
    try {
      const list = await fetchMessages(currentConv.value.id)
      messages.value = list.map((m) => ({
        ...m,
        characterName: m.characterId ? memberNameOfMsg(m.characterId) : null,
        _key: `h${m.id}`
      }))
      await resumePendingTurn()
    } catch (e) {
      ElMessage.error(e.message || t('chat.errors.loadMessagesFailed'))
    }
  }

  /** Resume a turn whose history row is still streaming. */
  async function resumePendingTurn() {
    stopPendingPoll()
    const pending = [...messages.value].reverse().find((m) => m.role === 'assistant' && m.status === 'streaming')
    if (!pending) {
      return false
    }
    aiMsg = pending
    streaming.value = true
    startStreamTimer()
    scrollToBottom()
    const convId = currentConv.value.id
    let task
    try {
      task = await findActiveConversationTurn(convId)
    } catch (_) {
      return true
    }
    if (!currentConv.value || currentConv.value.id !== convId || !streaming.value) return true
    if (task) {
      openTaskStream(task.taskId)
      return true
    }
    openLiveStream()
    startPendingPoll()
    return true
  }

  /** Fallback poll while a resumed turn finishes. */
  function startPendingPoll() {
    stopPendingPoll()
    pendingPollTimer = setInterval(async () => {
      const convId = currentConv.value && currentConv.value.id
      if (!convId) {
        stopPendingPoll()
        return
      }
      try {
        const list = await fetchMessages(convId)
        const stillStreaming = list.some((m) => m.role === 'assistant' && m.status === 'streaming')
        if (!stillStreaming) {
          await settlePendingTurn()
        }
      } catch (_) {
        /* Ignore a failed poll; the next tick retries. */
      }
    }, 3000)
  }

  /** Stop the fallback poll. */
  function stopPendingPoll() {
    if (pendingPollTimer) {
      clearInterval(pendingPollTimer)
      pendingPollTimer = null
    }
  }

  /** Finish a resumed turn, reload messages and refresh memory. */
  async function settlePendingTurn() {
    if (!streaming.value) {
      return
    }
    const convId = currentConv.value && currentConv.value.id
    stopPendingPoll()
    if (!isNpcGroup(currentConv.value)) {
      closeLiveStream()
    }
    streaming.value = false
    stopStreamTimer()
    aiMsg = null
    if (convId) {
      try {
        const list = await fetchMessages(convId)
        messages.value = list.map((m) => ({
          ...m,
          characterName: m.characterId ? memberNameOfMsg(m.characterId) : null,
          _key: `h${m.id}`
        }))
        scrollToBottom()
      } catch (_) {
        /* Ignore refresh failures. */
      }
    }
    setTimeout(() => {
      onGenerationSettled()
    }, 3000)
  }

  /** Switch conversations and load history; NPC groups keep a live subscription. */
  async function switchConv(c) {
    closeStream()
    closeLiveStream()
    forceSpeaker.value = null
    currentConv.value = c
    await loadMessages()
    onConversationOpened(c)
    scrollToBottom()
    if (isNpcGroup(c)) openLiveStream()
  }

  /**
   * Opens the live subscription of the current conversation (15s heartbeat, auto reconnect with backoff).
   *
   * The backend broadcasts headless group rounds and auto-play beats onto the same conversation channel,
   * with a self-describing payload (message-start / token / done / system, see handleLiveEvent), so a page
   * only needs this one subscription to watch either of them.
   */
  function watchLive() {
    closeLiveStream()
    const conv = currentConv.value
    if (!conv) return
    liveWatching.value = true
    liveSub = createSubscription({
      url: conversationLiveStreamUrl(conv.id),
      events: [SSE_EVENTS.ERROR, SSE_EVENTS.CONNECTED],
      heartbeatTimeoutMs: 45000, // Three 15s heartbeats before reconnecting.
      onConnected: () => {
        liveConnected.value = true
      },
      onPing: () => {
        liveConnected.value = true
      },
      onReconnect: () => {
        liveConnected.value = false
      },
      onGiveUp: () => {
        liveConnected.value = false
      },
      onEvent: (name, d) => handleLiveEvent(name, d)
    })
  }

  // Default watch mode of an NPC inner group: subscribe as soon as the conversation opens. Auto play is
  // triggered by the page instead, so it subscribes on start rather than here. A normal conversation also
  // subscribes while a turn is still generating, so a page that comes back mid-turn can pick the reply up.
  function openLiveStream() {
    const pending = messages.value.some((m) => m.role === 'assistant' && m.status === 'streaming')
    if (!isNpcGroup(currentConv.value) && !pending) return
    watchLive()
  }

  /** Close the watching subscription. */
  function closeLiveStream() {
    if (liveSub) {
      liveSub.close()
      liveSub = null
    }
    liveWatching.value = false
    liveConnected.value = false
  }

  /**
   * Dispatch conversation live events. Payload shape identifies the event type:
   * new message, token delta, completed message or system note.
   */
  function handleLiveEvent(name, d) {
    if (!d || typeof d !== 'object') return
    // System notes, deduplicated by message id
    if (d.role === 'system') {
      if (d.content) {
        if (!messages.value.some((m) => m._liveMsgId === d.messageId)) {
          messages.value.push({
            id: `live-sys-${d.messageId}`,
            _liveMsgId: d.messageId,
            role: 'system',
            type: d.type || 'text',
            content: d.content,
            streaming: false,
            _key: `live-sys-${d.messageId}`
          })
          scrollToBottom()
        }
      }
      return
    }
    // One-on-one completion payload uses messageId
    if (d.messageId != null && d.role === 'assistant') {
      if (streaming.value) {
        settlePendingTurn()
        return
      }
      const row = messages.value.find((m) => m.id === d.messageId)
      if (row) {
        if (d.content) row.content = d.content
        row.status = 'done'
        row.streaming = false
        scrollToBottom()
      }
      return
    }
    // Token delta
    if (typeof d.delta === 'string') {
      const row = [...messages.value].reverse().find((m) => m.streaming && m.characterId === d.characterId)
      if (row) {
        row.content += d.delta
        scrollToBottom()
      }
      return
    }
    // New message start
    if (d.assistantMessageId != null && d.content == null) {
      messages.value.push({
        id: d.assistantMessageId,
        characterId: d.characterId,
        characterName: d.characterName || memberNameOfMsg(d.characterId),
        role: 'assistant',
        type: 'text',
        content: '',
        streaming: true,
        _key: `live-s${d.assistantMessageId}`
      })
      scrollToBottom()
      return
    }
    // Message completion
    if (d.assistantMessageId != null) {
      const row = messages.value.find((m) => m.id === d.assistantMessageId)
      if (row) {
        row.streaming = false
        row.content = d.content || row.content
      } else if (d.content) {
        // Subscribed after the start frame (page reopened mid-beat): deltas were dropped,
        // recover the finished line from done instead of losing it.
        messages.value.push({
          id: d.assistantMessageId,
          characterId: d.characterId,
          characterName: d.characterName || memberNameOfMsg(d.characterId),
          role: 'assistant',
          type: 'text',
          content: d.content,
          streaming: false,
          _key: `live-d${d.assistantMessageId}`
        })
      }
      scrollToBottom()
      return
    }
    // Ignore unknown payloads.
  }

  /** Start the generation timer. */
  function startStreamTimer() {
    stopStreamTimer()
    streamStartAt = Date.now()
    elapsedSec.value = 0
    streamTimer = setInterval(() => {
      elapsedSec.value = Math.floor((Date.now() - streamStartAt) / 1000)
    }, 1000)
  }

  /** Stop the generation timer. */
  function stopStreamTimer() {
    if (streamTimer) {
      clearInterval(streamTimer)
      streamTimer = null
    }
    streamStartAt = null
    elapsedSec.value = 0
  }

  /** Send a message; group chats create character messages from SSE. */
  async function send() {
    const content = input.value.trim()
    if (!content || !currentConv.value || streaming.value) return
    input.value = ''
    streaming.value = true

    // Append the player message locally
    const userMsg = {
      id: `u${Date.now()}`,
      role: 'user',
      type: 'text',
      content,
      streaming: false,
      _key: `u${Date.now()}`
    }
    messages.value.push(userMsg)
    scrollToBottom()

    try {
      const data = await sendMessage(currentConv.value.id, {
        content,
        forceCharacterId: isGroup(currentConv.value) ? forceSpeaker.value || undefined : undefined
      })
      if (isGroup(currentConv.value)) {
        // Group chats create placeholders from SSE message-start.
        await openStream(data.forceCharacterId || undefined)
      } else {
        aiMsg = {
          id: data.assistantMessageId,
          role: 'assistant',
          type: 'text',
          content: '',
          streaming: true,
          _key: 'ai'
        }
        messages.value.push(aiMsg)
        scrollToBottom()
        await openStream()
      }
    } catch (e) {
      streaming.value = false
      stopStreamTimer()
      ElMessage.error(e.message || t('chat.errors.sendFailed'))
    }
  }

  /**
   * Stops the turn that is generating right now.
   *
   * The local stream is closed first: the server cuts the turn at the next token, and a client that stayed
   * subscribed would receive a terminal frame for a bubble it has already labelled stopped. The fragment
   * produced so far is kept - a stop is not a failure, so nothing is deleted.
   */
  async function stopGeneration() {
    const convId = currentConv.value && currentConv.value.id
    if (!convId || !streaming.value) return
    // The live row is the one carrying the streaming flag; aiMsg is only a fallback for a turn that never
    // reached the message list (it can be a leftover object after a conversation switch)
    const row = [...messages.value].reverse().find((m) => m.role === 'assistant' && m.streaming) || aiMsg
    if (genClient && typeof genClient.cancel === 'function') genClient.cancel()
    closeStream()
    stopPendingPoll()
    if (row) {
      row.streaming = false
      row.status = 'stopped'
    }
    aiMsg = null
    streaming.value = false
    try {
      await stopGenerationApi(convId)
    } catch (e) {
      ElMessage.error(e.message || t('chat.errors.stopFailed'))
    }
    // The server may hold one more token than the page saw, and a group round ends at the current speaker:
    // adopt its version rather than keep a locally guessed fragment.
    setTimeout(() => {
      if (currentConv.value && currentConv.value.id === convId) loadMessages()
    }, 700)
  }

  /** Open the SSE generation stream shared by both chat modes. */
  async function openStream(forceCharacterId) {
    closeStream()
    const convId = currentConv.value && currentConv.value.id
    if (!convId) {
      // Stop early when no conversation is ready.
      streaming.value = false
      ElMessage.warning(t('chat.errors.sessionNotReady'))
      return
    }
    streaming.value = true
    startStreamTimer()
    genClient = runConversationTurn(convId, forceCharacterId, {
      onEvent: (name, d) => handleGenEvent(name, d),
      onResult: (finalData) => handleGenDone(finalData),
      onError: (err) => handleGenError(err)
    })
  }

  /** Attach to a live backend turn and replay its buffered events into the current bubbles. */
  function openTaskStream(taskId) {
    genClient = subscribeConversationTask(taskId, {
      onEvent: (name, d) => handleGenEvent(name, d),
      onResult: (finalData) => handleGenDone(finalData),
      onError: (err) => handleGenError(err)
    })
  }

  /** Dispatch message-start, token and done events. */
  function handleGenEvent(name, d) {
    if (!d || typeof d !== 'object') return
    if (name === SSE_EVENTS.MESSAGE_START) {
      // Create new character messages in group chats.
      if (d.assistantMessageId != null && messages.value.some((m) => m.id === d.assistantMessageId)) {
        const existing = messages.value.find((m) => m.id === d.assistantMessageId)
        existing.streaming = true
        scrollToBottom()
        return
      }
      messages.value.push({
        id: d.assistantMessageId,
        characterId: d.characterId,
        characterName: d.characterName || charName(d.characterId),
        role: 'assistant',
        type: 'text',
        content: '',
        streaming: true,
        _key: `s${d.assistantMessageId}`
      })
      scrollToBottom()
    } else if (name === SSE_EVENTS.TOKEN) {
      const row = isGroup(currentConv.value)
        ? [...messages.value].reverse().find((m) => m.streaming && m.characterId === d.characterId)
        : aiMsg
      if (row) {
        row.content += d.delta
        scrollToBottom()
      }
    } else if (name === SSE_EVENTS.DONE) {
      if (isGroup(currentConv.value)) {
        // Fill in final content for one completed character reply.
        if (!d.group && d.characterId) {
          const row = messages.value.find((m) => m.id === d.assistantMessageId)
          if (row) {
            row.streaming = false
            row.content = d.content || row.content
          }
          scrollToBottom()
        }
      } else if (aiMsg) {
        aiMsg.streaming = false
        aiMsg.content = d.content || aiMsg.content
      }
    }
  }

  /** Finish a generation, reload messages and refresh memory. */
  async function handleGenDone(finalData) {
    const convId = currentConv.value && currentConv.value.id
    try {
      if (!isGroup(currentConv.value) && aiMsg) {
        aiMsg.streaming = false
        if (finalData && finalData.content) aiMsg.content = finalData.content
        try {
          const fresh = await fetchMessages(convId)
          const last = fresh[fresh.length - 1]
          if (last) {
            aiMsg.content = last.content || aiMsg.content
            aiMsg.id = last.id
          }
        } catch (_) {
          /* Ignore refresh failures. */
        }
        scrollToBottom()
      } else {
        await loadMessages()
      }
      // Memory extraction runs asynchronously after the turn; refresh later.
      setTimeout(() => {
        onGenerationSettled()
      }, 3000)
    } finally {
      // Reset streaming when the terminal frame arrives.
      closeStream()
    }
  }

  /** Classify generation failures; no automatic reconnect to avoid duplicates. */
  function handleGenError(err) {
    // A dropped connection is not a failed turn: the server keeps generating and stores the whole reply, so the
    // page switches to the resume path (live subscription + polling) instead of writing an error into the bubble.
    if (err && err.kind === 'connection' && aiMsg) {
      closeStream()
      streaming.value = true
      startStreamTimer()
      openLiveStream()
      startPendingPoll()
      ElMessage.warning(t('chat.errors.connectionLost'))
      scrollToBottom()
      return
    }
    let msg = t('chat.errors.generateFailed')
    if (err && err.kind === 'event' && err.data && err.data.message) {
      msg = err.data.message
    } else if (err && err.kind === 'connection') {
      msg = t('chat.errors.streamInterrupted')
    } else if (err && err.kind === 'timeout') {
      msg = t('chat.errors.timeout')
    } else if (err && err.message) {
      msg = err.message
    }
    if (!isGroup(currentConv.value) && aiMsg) {
      aiMsg.streaming = false
      aiMsg.content = aiMsg.content || msg
    }
    closeStream()
    ElMessage.error(msg)
    scrollToBottom()
  }

  /** Close the current generation stream. */
  function closeStream() {
    if (genClient) {
      genClient.close()
      genClient = null
    }
    streaming.value = false
    stopStreamTimer()
  }

  // World clock

  /** Load the project world clock and update the header time. */
  async function loadWorldClock() {
    try {
      worldClock.value = await fetchWorldClock(projectId)
    } catch (_) {
      /* Stay silent when the clock is unavailable. */
    }
    return worldClock.value
  }

  /** Start the world clock poll while the chat page is mounted. */
  function startClockPolling() {
    stopClockPolling()
    clockTimer = setInterval(loadWorldClock, 30000)
  }

  /** Stop the world clock poll. */
  function stopClockPolling() {
    if (clockTimer) {
      clearInterval(clockTimer)
      clockTimer = null
    }
  }

  // Scene location choices

  /** Heuristically extract location candidates from worldview geography text. */
  function parseLocationOptions(geography) {
    if (!geography) return []
    const set = new Set()
    String(geography)
      .split(/[\n\r、，,；;。.]+/)
      .forEach((s) => {
        const t = (s || '').trim()
        if (t.length >= 2 && t.length <= 24) set.add(t)
      })
    return [...set].slice(0, 30)
  }

  /** Load location choices from the place table, falling back to geography text. */
  async function loadLocationOptions() {
    try {
      const locs = await fetchWorldLocations(projectId)
      const names = (locs || []).map((l) => l && l.name).filter(Boolean)
      if (names.length) {
        locationOptions.value = names
        return
      }
    } catch (_) {
      /* Fall back when the place table is unavailable. */
    }
    try {
      const w = await fetchWorldSetting(projectId)
      locationOptions.value = parseLocationOptions(w?.geography)
    } catch (_) {
      locationOptions.value = []
    }
  }

  // Lifecycle: load conversations and start polling; clean everything up on unmount
  onMounted(() => {
    loadAll()
    loadWorldClock()
    startClockPolling()
  })
  onBeforeUnmount(() => {
    // Closing the local stream frees the connection; the turn itself keeps running on the server and is stored
    // whole, so coming back to this conversation resumes it instead of finding half a sentence.
    closeStream()
    closeLiveStream()
    stopPendingPoll()
    stopClockPolling()
  })

  return {
    conversations,
    currentConv,
    messages,
    characters,
    npcs,
    input,
    streaming,
    liveWatching,
    liveConnected,
    elapsedSec,
    forceSpeaker,
    liveGameTimeText,
    locationOptions,
    charName,
    loadWorldClock,
    loadLocationOptions,
    loadAll,
    reloadConversations,
    loadMessages,
    switchConv,
    send,
    stopGeneration,
    openStream,
    closeStream,
    watchLive,
    openLiveStream,
    closeLiveStream
  }
}
