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
import { subscribeTask } from './tasks'

export const extractWorldLocationsRun = async (projectId, handlers = {}) => {
  const task = await unwrap(
    axios.post(`/api/v1/worlds/${projectId}/world-locations/extract/runs`, null, { timeout: 0 })
  )
  return new Promise((resolve, reject) => {
    subscribeTask(
      task.taskId,
      {
        events: ['start', 'location'],
        onEvent: (name, data) => {
          if (name === 'location' && data) handlers.onLocation?.(data)
          else if (name === 'start') handlers.onStart?.(data)
        },
        onTerminal: (name, data) => {
          if (name === 'result') {
            handlers.onDone?.(data || {})
            resolve(data || {})
          } else {
            const error = new Error(data?.message || '地点提取失败')
            handlers.onError?.(error)
            reject(error)
          }
        }
      },
      0
    )
  })
}
