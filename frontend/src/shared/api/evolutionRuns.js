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

import http from './http'
import { cancelTask, listActiveTasks, subscribeTask } from './tasks'

const STREAM_EVENTS = ['schedule', 'system', 'message-start', 'token', 'done', 'finished']

/**
 * Starts or joins backend-owned evolution playback.
 *
 * Closing the view only disconnects it; explicit cancellation stops the backend task.
 */
export function runEvolutionStream(evolutionId, handlers = {}) {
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
      const task = await http.post(`/api/v1/evolutions/${evolutionId}/stream/runs`, null, { timeout: 0 })
      taskId = task.taskId
      if (stopped) {
        void cancelTask(taskId).catch(() => {})
        return
      }
      if (detached) return
      subscription = subscribeEvolutionTask(
        taskId,
        handlers,
        Number(task.lastSequence || 0),
        () => !stopped && !detached,
        closeView
      )
      if (stopped || detached) closeView()
    } catch (e) {
      if (!stopped && !detached) handlers.onError?.({ message: e?.message || '' })
    }
  })()
  return handle
}

/** Subscribes to buffered evolution events after the supplied cursor without owning the task. */
export function subscribeEvolutionTask(taskId, handlers = {}, cursor = 0, active = () => true, onClosed = () => {}) {
  return subscribeTask(
    taskId,
    {
      events: STREAM_EVENTS,
      onEvent: (name, data) => {
        if (active()) handlers.onEvent?.(name, data)
      },
      onTerminal: (name, data) => {
        const stillActive = active()
        onClosed()
        if (!stillActive) return
        if (name === 'result') handlers.onFinished?.(data || {})
        else if (name === 'error' || name === 'cancelled') {
          handlers.onError?.({ kind: 'event', data: data || {} })
        }
      }
    },
    cursor
  )
}

/** Returns the active backend playback task for an evolution, including its replay cursor. */
export async function findActiveEvolutionStream(evolutionId) {
  const tasks = await listActiveTasks({ scope: `evolution:${evolutionId}`, kind: 'world-evolution-stream' })
  return (tasks || []).find((task) => task && task.taskId) || null
}
