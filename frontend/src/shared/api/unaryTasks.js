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
import { subscribeTask } from './tasks'

/** Submits a one-shot operation as a backend task and resolves with its terminal result. */
export async function runUnaryTask(url, body = null) {
  const task = await http.post(url, body, { timeout: 0 })
  return awaitTaskResult(task.taskId, Number(task.lastSequence || 0))
}

/** Waits for an existing task result, including after a page returns while it was running. */
export function awaitTaskResult(taskId, after = 0) {
  return new Promise((resolve, reject) => {
    subscribeTask(
      taskId,
      {
        onTerminal: (name, data) => {
          if (name === 'result') resolve(data)
          else reject(new Error(data?.message || 'Task did not complete'))
        }
      },
      after
    )
  })
}
