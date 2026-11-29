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

// 决策与协调 API：前瞻推演 / 决策 state delta / 冲突检测与资源占用 / ToM 档位
// R6-A3：换成生成客户端。参数仍以 params 原样透传（契约只声明了常用键，其余筛选键由后端解释）。
import { configuration, unwrap } from './client'
import { DecisionCoordinationApi } from './generated/api/decision-coordination-api'

const decisionCoordinationApi = new DecisionCoordinationApi(configuration)

// 前瞻推演记录列表（npcRef 可空=全项目；limit 截断）
export const fetchForesightRecords = (projectId, params) =>
  unwrap(decisionCoordinationApi.decisioncoordinationForesightList(projectId, undefined, undefined, { params }))
// 前瞻触发+段落预览（不开会话不落库；{stimulusText?, importance?, urgent?, type?}）
export const previewForesight = (projectId, params) =>
  unwrap(
    decisionCoordinationApi.decisioncoordinationForesightPreview(
      projectId,
      undefined,
      undefined,
      undefined,
      undefined,
      { params }
    )
  )
// 决策 state delta 回看（npcRef 可空=全项目）
export const fetchStateDeltas = (projectId, params) =>
  unwrap(decisionCoordinationApi.decisioncoordinationStateDeltaList(projectId, undefined, undefined, { params }))
// 冲突检测记录列表（npcRef 可空=全项目）
export const fetchConflictRecords = (projectId, params) =>
  unwrap(decisionCoordinationApi.decisioncoordinationConflictList(projectId, undefined, undefined, { params }))
// 资源占用登记列表（全项目）
export const fetchOccupancy = (projectId, params) =>
  unwrap(decisionCoordinationApi.decisioncoordinationOccupancyList(projectId, undefined, { params }))
// ToM 推断深度档位预览（{personaJson?}）
export const fetchTomPreview = (projectId, params) =>
  unwrap(decisionCoordinationApi.decisioncoordinationTomPreview(projectId, undefined, { params }))
