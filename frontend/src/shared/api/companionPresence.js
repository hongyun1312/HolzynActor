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

// 陪伴入场 API（/api/v1/worlds/{projectId}/companions/** 与 /api/v1/companions/present）。
//
// 传输层仍是生成客户端（`CompanionPresenceApi`）：方法名与必填参数由契约决定，前端不拼 URL。
// 这里只做两件事——把 R 信封拆开、给调用方一个可读的函数名。
import { configuration, unwrap } from './client'
import { CompanionPresenceApi } from './generated/api/companion-presence-api'

const api = new CompanionPresenceApi(configuration)

/**
 * 带她进世界（落点是你此刻站的地方）。
 *
 * @param {number|string} projectId 项目 ID
 * @param {number|string} companionId 陪伴角色 ID
 * @returns {Promise<object>} 入场后的影子（含位置）
 */
export const enterCompanionWorld = (projectId, companionId) =>
  unwrap(api.companionpresenceEnter(Number(projectId), Number(companionId)))

/**
 * 让她回去（幂等）。
 *
 * @param {number|string} projectId 项目 ID
 * @param {number|string} companionId 陪伴角色 ID
 * @returns {Promise<object>} 离场结果
 */
export const leaveCompanionWorld = (projectId, companionId) =>
  unwrap(api.companionpresenceLeave(Number(projectId), Number(companionId)))

/**
 * 某个世界里在场的陪伴角色（含位置）。
 *
 * @param {number|string} projectId 项目 ID
 * @returns {Promise<Array<object>>} 在场影子列表
 */
export const listCompanionsInWorld = (projectId) =>
  unwrap(api.companionpresencePresent(Number(projectId)))

/**
 * 跨世界的入场索引：她现在在哪个世界。
 *
 * @returns {Promise<Array<object>>} 索引条目
 */
export const listCompanionsPresent = () => unwrap(api.companionpresencePresentIndex())
