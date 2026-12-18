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
import { cancelTask, listActiveTasks, subscribeTask } from './tasks'

export const WORLD_INIT_TASK_KIND = 'world-init-run'

const scopeOf = (projectId) => `project:${projectId}:init`

export const startWorldInitRun = (projectId, request) =>
  unwrap(axios.post(`/api/v1/worlds/${projectId}/init/runs`, request))

export const findActiveWorldInitRun = async (projectId) => {
  const tasks = await listActiveTasks({ scope: scopeOf(projectId), kind: WORLD_INIT_TASK_KIND })
  return tasks?.[0] || null
}

export { cancelTask, subscribeTask }
