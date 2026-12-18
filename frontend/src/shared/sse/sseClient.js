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

//
// Shared frontend SSE client.
// - createSubscription: long-lived subscriptions with reconnect and heartbeat checks.
// - createGeneration: one-shot generation streams that never reconnect after a drop.
// - streamFetch: POST form/JSON streams parsed from ReadableStream.
// Event names mirror the backend SseLifecycle constants; ping is delivered separately; every
// error is an SseError with kind, message and payload.
//
import { t } from '@/i18n'

// Event names aligned with the backend SseLifecycle constants
export const SSE_EVENTS = {
  /** Connection established */
  CONNECTED: 'connected',
  /** Heartbeat sent every 15 seconds */
  PING: 'ping',
  /** Streaming token delta */
  TOKEN: 'token',
  /** A new group chat speaker starts */
  MESSAGE_START: 'message-start',
  /** One message or step completed */
  DONE: 'done',
  /** Whole flow completed */
  RESULT: 'result',
  /** System message */
  SYSTEM: 'system',
  /** Progress update */
  PROGRESS: 'progress',
  /** Workflow stage advanced */
  STAGE: 'stage',
  /** Log line */
  LOG: 'log',
  /** Evolution schedule event */
  SCHEDULE: 'schedule',
  /** Flow finished */
  FINISHED: 'finished',
  /** Error payload {message} */
  ERROR: 'error',
  // Business stream events
  /** Observer system message with role/type/content/gameTimeText */
  MESSAGE: 'message',
  /** World event broadcast */
  WORLD_EVENT: 'world-event',
  /** Action broadcast */
  ACTION: 'action',
  /** Crowd or location generation started */
  START: 'start',
  /** One generated crowd draft */
  NPC: 'npc',
  /** One extracted location */
  LOCATION: 'location'
}

// Error kinds
export const SseErrorKind = {
  /** Disconnected or could not connect */
  CONNECTION: 'connection',
  /** Heartbeat or generation timed out */
  TIMEOUT: 'timeout',
  /** Backend reported an error event */
  EVENT: 'event',
  /** Non-2xx HTTP status on a fetch stream */
  HTTP: 'http',
  /** Cancelled by the caller */
  CANCEL: 'cancel',
  /** Subscription retry limit reached */
  GIVE_UP: 'give_up'
}

/** SSE error carrying a kind, a readable message and the raw payload. */
export class SseError extends Error {
  constructor(kind, message, data) {
    super(message || t('shared.sse.defaultError'))
    this.name = 'SseError'
    this.kind = kind
    this.data = data
  }
}

/** Default reconnect parameters with exponential backoff. */
const DEFAULT_RETRY = {
  maxRetries: 10,
  baseDelay: 1500,
  maxDelay: 30000
}

/** Call a callback without letting its errors break the client state machine. */
function safeCall(fn, ...args) {
  if (typeof fn !== 'function') return
  try { fn(...args) } catch (_) { /* Ignore callback errors. */ }
}

/** Parse payloads as JSON, falling back to raw text. */
function parseData(raw) {
  if (raw == null || raw === '') return null
  try { return JSON.parse(raw) } catch (_) { return raw }
}

/** Extract event and data fields from one SSE frame. */
function parseSseFrame(part) {
  let event = ''
  let data = ''
  for (const line of part.split('\n')) {
    if (line.startsWith('event:')) event = line.slice(6).trim()
    else if (line.startsWith('data:')) data += line.slice(5).trim()
  }
  if (!event && !data) return null
  return { event, data }
}

/**
 * Subscription stream for world events, actions and live observer streams.
 *
 * Reconnects with exponential backoff and gives up after maxRetries. With heartbeatTimeoutMs
 * set, a connection silent for longer than that (including pings) is treated as dead and retried.
 */
export function createSubscription(opts = {}) {
  const { url, events = [], onEvent, onConnected, onPing, onError, onReconnect, onGiveUp } = opts
  const maxRetries = opts.maxRetries ?? DEFAULT_RETRY.maxRetries
  const baseDelay = opts.baseDelay ?? DEFAULT_RETRY.baseDelay
  const maxDelay = opts.maxDelay ?? DEFAULT_RETRY.maxDelay
  const heartbeatTimeoutMs = opts.heartbeatTimeoutMs ?? 0

  let source = null
  let closed = false
  let retries = 0
  let timer = null
  let heartbeatTimer = null
  let lastEventAt = Date.now()
  let connectedOnce = false

  /** Dispatch named events; ping uses its own callback. */
  function dispatch(name, raw) {
    lastEventAt = Date.now()
    if (name === SSE_EVENTS.PING) { onPing && onPing(); return }
    try { onEvent && onEvent(name, parseData(raw)) } catch (e) { /* Callback errors do not stop the stream. */ }
  }

  /** Close the current EventSource without touching the reconnect timer. */
  function closeSource() {
    if (source) {
      try { source.close() } catch (_) { /* Ignore close errors. */ }
      source = null
    }
  }

  /** Open or reopen the connection. */
  function connect() {
    if (closed) return
    let es
    try {
      es = new EventSource(url)
    } catch (e) {
      // Constructor failures (for example an invalid URL) follow the normal retry path.
      handleFailure(new SseError(SseErrorKind.CONNECTION, t('shared.sse.connectFailed', { message: (e && e.message) || '' })))
      return
    }
    source = es
    es.onopen = () => {
      if (closed) { es.close(); return }
      lastEventAt = Date.now()
      retries = 0
      connectedOnce = true
      onConnected && onConnected()
    }
    // Register named events matching the backend.
    ;(events || []).forEach(name => es.addEventListener(name, ev => dispatch(name, ev.data)))
    // Default events for unnamed data lines.
    es.onmessage = ev => dispatch('message', ev.data)
    es.onerror = () => {
      if (closed) return
      closeSource()
      handleFailure(new SseError(SseErrorKind.CONNECTION, t('shared.sse.disconnected')))
    }
  }

  /** Reconnect with backoff, or give up at the retry limit. */
  function handleFailure(error) {
    if (closed) return
    if (retries >= maxRetries) {
      // Retry limit reached: give up and notify the caller.
      onGiveUp && onGiveUp()
      onError && onError(new SseError(SseErrorKind.GIVE_UP, t('shared.sse.retryGaveUp'), error))
      close()
      return
    }
    retries++
    // Exponential backoff capped at maxDelay, plus jitter to avoid reconnect storms.
    const delay = Math.min(baseDelay * Math.pow(2, retries - 1), maxDelay) + Math.random() * 500
    onReconnect && onReconnect(retries, delay, error)
    timer = setTimeout(() => { if (!closed) connect() }, delay)
  }

  /** Reconnect when nothing arrives within heartbeatTimeoutMs. */
  function startHeartbeatWatch() {
    if (heartbeatTimeoutMs <= 0) return
    heartbeatTimer = setInterval(() => {
      if (closed) return
      if (Date.now() - lastEventAt > heartbeatTimeoutMs) {
        closeSource()
        handleFailure(
          new SseError(SseErrorKind.TIMEOUT, t('shared.sse.heartbeatTimeout', { ms: heartbeatTimeoutMs }))
        )
      }
    }, Math.max(heartbeatTimeoutMs, 5000))
  }

  connect()
  startHeartbeatWatch()

  return {
    /** Current state: open, reconnecting or closed. */
    get state() {
      if (closed) return 'closed'
      return source ? 'open' : 'reconnecting'
    },
    /** Close and stop reconnecting. */
    close() {
      closed = true
      if (timer) { clearTimeout(timer); timer = null }
      if (heartbeatTimer) { clearInterval(heartbeatTimer); heartbeatTimer = null }
      closeSource()
    }
  }
}

/**
 * One-shot generation stream.
 *
 * Never reconnects after a drop, preventing duplicate generations and charges. Terminal events
 * close the stream and call onDone; error events surface as EVENT errors. timeoutMs is optional,
 * and isTerminal can distinguish a per-character done from a full round being done.
 */
export function createGeneration(opts = {}) {
  const { url, events = [], onEvent, onConnected, onPing, onDone, onError } = opts
  const isTerminal = opts.isTerminal || null
  const terminalEvents = opts.terminalEvents || [SSE_EVENTS.DONE, SSE_EVENTS.RESULT, SSE_EVENTS.FINISHED]
  const timeoutMs = opts.timeoutMs ?? 0

  let source = null
  let closed = false
  let terminalReceived = false
  let timeoutTimer = null

  /** Dispatch events: ping separately, error as failure, terminal events as completion. */
  function dispatch(name, raw) {
    if (closed) return
    if (name === SSE_EVENTS.PING) { onPing && onPing(); return }
    if (name === SSE_EVENTS.ERROR) {
      const data = parseData(raw)
      const msg = (data && typeof data === 'object' && data.message) || t('shared.sse.generateFailed')
      fail(new SseError(SseErrorKind.EVENT, msg, data))
      return
    }
    const data = parseData(raw)
    onEvent && onEvent(name, data)
    // Terminal events close the stream; a later onerror is treated as a normal end.
    const terminal = isTerminal ? isTerminal(name, data) : terminalEvents.includes(name)
    if (terminal) {
      terminalReceived = true
      close()
      onDone && onDone(data)
    }
  }

  /** Shared failure path for disconnects, timeouts and errors. */
  function fail(error) {
    if (closed) return
    terminalReceived = true
    close()
    onError && onError(error)
  }

  /** Close the connection and timers. */
  function close() {
    if (closed) return
    closed = true
    if (timeoutTimer) { clearTimeout(timeoutTimer); timeoutTimer = null }
    if (source) {
      try { source.close() } catch (_) { /* Ignore close errors. */ }
      source = null
    }
  }

  let es
  try {
    es = new EventSource(url)
  } catch (e) {
    fail(new SseError(SseErrorKind.CONNECTION, t('shared.sse.connectFailed', { message: (e && e.message) || '' })))
    return { close }
  }
  source = es
  es.onopen = () => { if (!closed) onConnected && onConnected() }
  ;(events || []).forEach(name => es.addEventListener(name, ev => dispatch(name, ev.data)))
  es.onmessage = ev => dispatch('message', ev.data)
  es.onerror = () => {
    // Generation streams do not reconnect; silence after a terminal event is normal.
    if (closed) return
    if (terminalReceived) return
    fail(new SseError(SseErrorKind.CONNECTION, t('shared.sse.generateDisconnected')))
  }

  if (timeoutMs > 0) {
    timeoutTimer = setTimeout(() => {
      if (!closed && !terminalReceived) {
        fail(new SseError(SseErrorKind.TIMEOUT, t('shared.sse.generateTimeout', { ms: timeoutMs })))
      }
    }, timeoutMs)
  }

  return { close }
}

/**
 * POST fetch stream for workflows, parsing, crowds and location extraction.
 *
 * Accepts FormData or JSON bodies, parses event/data frames, aborts on cancel and optionally
 * times out. Error events terminate with EVENT; a natural end calls onDone with the terminal payload.
 */
export function streamFetch(opts = {}) {
  const { url, method = 'POST', headers, body, onEvent, onError, onDone } = opts
  const timeoutMs = opts.timeoutMs ?? 0
  const abortController = typeof AbortController !== 'undefined' ? new AbortController() : null
  let cancelled = false

  const promise = (async () => {
    let res
    try {
      res = await fetch(url, { method, headers, body, signal: abortController ? abortController.signal : undefined })
    } catch (e) {
      if (cancelled || (e && e.name === 'AbortError')) return null
      onError &&
        onError(new SseError(SseErrorKind.CONNECTION, t('shared.sse.streamRequestFailed', { message: (e && e.message) || '' })))
      return null
    }
    if (!res.ok || !res.body) {
      let msg = t('shared.sse.streamHttpFailed', { status: res.status })
      try { msg = (await res.json())?.message || msg } catch (_) { /* Ignore non-JSON error bodies. */ }
      onError && onError(new SseError(SseErrorKind.HTTP, msg))
      return null
    }
    try {
      const reader = res.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      let terminalPayload = null
      while (true) {
        if (cancelled) return null
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const parts = buffer.split('\n\n')
        buffer = parts.pop() || ''
        for (const part of parts) {
          const frame = parseSseFrame(part)
          if (!frame) continue
          if (frame.event === SSE_EVENTS.ERROR) {
            const data = parseData(frame.data)
            const msg = (data && typeof data === 'object' && data.message) || t('shared.sse.streamExecFailed')
            onError && onError(new SseError(SseErrorKind.EVENT, msg, data))
            return null
          }
          const data = parseData(frame.data)
          // Record the terminal payload (result/done/finished); other events dispatch normally.
          if (frame.event === SSE_EVENTS.RESULT || frame.event === SSE_EVENTS.DONE
              || frame.event === SSE_EVENTS.FINISHED) {
            terminalPayload = data
            onEvent && onEvent(frame.event, data)
          } else {
            onEvent && onEvent(frame.event, data)
          }
        }
      }
      if (!cancelled) onDone && onDone(terminalPayload)
      return terminalPayload
    } catch (e) {
      if (cancelled || (e && e.name === 'AbortError')) return null
      onError &&
        onError(new SseError(SseErrorKind.CONNECTION, t('shared.sse.streamReadInterrupted', { message: (e && e.message) || '' })))
      return null
    }
  })()

  if (timeoutMs > 0) {
    setTimeout(() => {
      if (!cancelled && abortController) {
        cancelled = true
        abortController.abort()
        onError && onError(new SseError(SseErrorKind.TIMEOUT, t('shared.sse.streamTimeout', { ms: timeoutMs })))
      }
    }, timeoutMs)
  }

  return {
    /** Cancel without triggering onError. */
    cancel() {
      cancelled = true
      if (abortController) { try { abortController.abort() } catch (_) { /* Ignore abort errors. */ } }
    },
    /** Resolves with the terminal payload, or null when cancelled or failed. */
    promise
  }
}
