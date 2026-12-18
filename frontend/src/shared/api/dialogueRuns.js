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
import { cancelTask, subscribeTask } from './tasks'

const ACTIONS = {
  chat: 'chat',
  regenerate: 'regenerate',
  groupChat: 'group/chat'
}

const TURN_EVENTS = [
  'meta',
  'token',
  'done',
  'group-member',
  'group-member-done',
  'group-member-replace',
  'group-member-error'
]

/**
 * Starts or joins the backend-owned turn for one dialogue session.
 *
 * detach closes only this view; cancel explicitly stops the backend turn so an unfinished reply is not stored.
 */
export function runDialogueTurn(projectId, sessionId, action, body, handlers = {}) {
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
  const path = ACTIONS[action]
  void (async () => {
    try {
      const task = await unwrap(
        axios.post(`/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/${path}/runs`, body, {
          timeout: 0
        })
      )
      taskId = task.taskId
      if (stopped) {
        void cancelTask(taskId).catch(() => {})
        return
      }
      if (detached) return
      subscription = subscribeTask(
        taskId,
        {
          events: TURN_EVENTS,
          onEvent: (name, data) => {
            if (!stopped && !detached) handlers.onEvent?.(name, data)
          },
          onTerminal: (name, data) => {
            closeView()
            if (stopped || detached) return
            if (name === 'cancelled') handlers.onCancelled?.()
            else if (name === 'error') handlers.onError?.({ kind: 'event', data })
            else handlers.onTerminal?.(name, data)
          }
        },
        0
      )
      if (stopped || detached) closeView()
    } catch (e) {
      if (!stopped && !detached) handlers.onError?.({ message: e?.message || '' })
    }
  })()
  return handle
}
