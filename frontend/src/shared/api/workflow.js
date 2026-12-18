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

// New-project workflow APIs: file parse and world init. Both stream via SSE so the wizard
// console can show backend logs live.
// Events: log={level,message,time}, stage={name,index,total},
// result=WorldParseResultVO or WorldInitResultVO, error={message}.
// Both go through shared/sse/sseClient.streamFetch for uniform error classification.

import { streamFetch, SSE_EVENTS } from '@/shared/sse/sseClient'
import { t } from '@/i18n'
import axios from 'axios'
import { unwrap } from './client'
import { subscribeTask } from './tasks'

/**
 * File-parse workflow (SSE): split, optionally expand, create the project plus world setting,
 * store knowledge docs, then separate characters into the cast.
 * Expansion is opt-in: expand=false (default) stores chunks as written; expand=true lets AI
 * expand any chunk under 1500 characters.
 *
 * @param files raw File list to parse (txt/md)
 *
 * @param expand true=AI expand short chunks / false=store as written (default)
 *
 * @param handlers callbacks: { onLog(line), onStage(stage), onResult(result) }; `worldMode` here
 * sets the mode of the created world ('normal' | 'daily'), the wizard's daily branch relies on it
 *
 * @return Promise<result> (the result event payload; rejects on an error event)
 */
export const parseWorkflowStream = async (files, expand, handlers = {}) => {
  if (typeof expand === 'object' && expand !== null) {
    // Legacy calls passed the handlers object as the second argument
    handlers = expand
    expand = false
  }
  const fd = new FormData()
  files.forEach((f) => fd.append('files', f))
  fd.append('expand', expand ? 'true' : 'false')
  if (handlers.worldMode) fd.append('worldMode', handlers.worldMode)
  const task = await unwrap(axios.post('/api/v1/worlds/import/runs', fd, { timeout: 0 }))
  return new Promise((resolve, reject) => {
    subscribeTask(task.taskId, {
      onEvent: (name, data) => {
        if (name === 'log') handlers.onLog?.(data)
        else if (name === 'stage') handlers.onStage?.(data)
      },
      onTerminal: (name, data) => {
        if (name === 'result') {
          handlers.onResult?.(data)
          resolve(data)
        } else {
          const message = data?.message || t('shared.api.noResult')
          handlers.onError?.({ message })
          reject(new Error(message))
        }
      }
    })
  })
}

/**
 * World init workflow (SSE): places, character cards, field dictionary plus ordinary NPCs,
 * relationship graph, world clock, knowledge vectorisation.
 *
 * @param projectId project id
 *
 * @param rebuild true=full rebuild / false=skip what already exists (idempotent)
 *
 * @param handlers callbacks: { onLog(line), onStage(stage), onResult(result) }
 *
 * @return Promise<result> (the result event payload; rejects on an error event)
 */
export const initWorkflowStream = async (projectId, rebuild, handlers = {}) => {
  let lastErr = null
  const { promise } = streamFetch({
    url: `/api/v1/worlds/${projectId}/init/stream`,
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ rebuild: !!rebuild }),
    onEvent: (name, data) => {
      if (name === SSE_EVENTS.LOG) handlers.onLog?.(data)
      else if (name === SSE_EVENTS.STAGE) handlers.onStage?.(data)
      else if (name === SSE_EVENTS.RESULT) handlers.onResult?.(data)
    },
    onError: (err) => {
      lastErr = err
    }
  })
  const result = await promise
  if (lastErr) throw lastErr
  if (!result) throw new Error(t('shared.api.worldInitNoResult'))
  return result
}
