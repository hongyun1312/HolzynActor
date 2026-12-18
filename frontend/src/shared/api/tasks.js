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

import axios from 'axios'
import { unwrap } from './client'

const TASK_EVENTS = ['log', 'stage', 'progress', 'step', 'result', 'error', 'cancelled']
const TERMINAL_EVENTS = new Set(['result', 'error', 'cancelled'])

export const listActiveTasks = (params = {}) => unwrap(axios.get('/api/v1/tasks', { params }))

export const getTask = (taskId) => unwrap(axios.get(`/api/v1/tasks/${taskId}`))

export const cancelTask = (taskId) => unwrap(axios.post(`/api/v1/tasks/${taskId}/cancel`))

function parseEventData(raw) {
  if (raw == null || raw === '') return null
  try {
    return JSON.parse(raw)
  } catch (_) {
    return raw
  }
}

/**
 * Subscribes to backend-owned task progress without tying task life to this connection.
 *
 * EventSource reconnects with Last-Event-ID; the server replays only later events. Closing the returned
 * handle detaches this view and never cancels the backend task.
 */
export function subscribeTask(taskId, handlers = {}, cursor = 0) {
  const after = Number.isFinite(Number(cursor)) && Number(cursor) > 0 ? `?after=${Number(cursor)}` : ''
  const source = new EventSource(`/api/v1/tasks/${taskId}/stream${after}`)
  let closed = false
  const close = () => {
    if (closed) return
    closed = true
    source.close()
  }

  const names = new Set([...TASK_EVENTS, ...(handlers.events || [])])
  names.forEach((name) => {
    source.addEventListener(name, (event) => {
      if (closed) return
      const data = parseEventData(event.data)
      if (TERMINAL_EVENTS.has(name)) {
        close()
        handlers.onTerminal?.(name, data, event.lastEventId)
        return
      }
      handlers.onEvent?.(name, data, event.lastEventId)
    })
  })
  source.onopen = () => {
    handlers.onConnected?.()
  }
  source.onerror = () => {
    if (closed) return
    handlers.onConnectionIssue?.()
  }
  return {
    close,
    get closed() {
      return closed
    }
  }
}
