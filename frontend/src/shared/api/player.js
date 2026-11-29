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

// 玩家化身 API（/api/v1/worlds/{id}/player/**）。
//
// 与陪伴域一样走生成客户端：进入 / 离场 / 快照 / 移动 / 说话 / 心跳 / 背包七类动作的
// 方法名与必填参数都由契约决定，前端不拼 URL。
import { configuration, unwrap } from './client'
import { PlayerAvatarApi } from './generated/api/player-avatar-api'

const avatarApi = new PlayerAvatarApi(configuration)

/**
 * 当前快照。
 *
 * @param {number|string} projectId 项目 ID
 * @returns {Promise<{present: boolean, avatar: object|null}>} 在场与否 + 化身
 */
export const getPlayer = (projectId) => unwrap(avatarApi.playeravatarSnapshot(projectId))

/**
 * 进入世界（已有身份则恢复在场，位置回到上次站的地方）。
 *
 * @param {number|string} projectId 项目 ID
 * @param {{name?: string, personaJson?: string}} [draft] 初始设定
 * @returns {Promise<object>} 在场化身
 */
export const enterWorld = (projectId, draft) => unwrap(avatarApi.playeravatarEnter(projectId, draft))

/**
 * 离场（幂等）。
 *
 * @param {number|string} projectId 项目 ID
 * @returns {Promise<{left: boolean}>} 离场结果
 */
export const leaveWorld = (projectId) => unwrap(avatarApi.playeravatarLeave(projectId))

/**
 * 走到某个地点。
 *
 * @param {number|string} projectId 项目 ID
 * @param {string} locationKey 地点名或地点 ID 的数字串
 * @returns {Promise<object>} 移动后的化身
 */
export const movePlayer = (projectId, locationKey) =>
  unwrap(avatarApi.playeravatarMove(projectId, { locationKey }))

/**
 * 在世界里说一句话。
 *
 * @param {number|string} projectId 项目 ID
 * @param {string} text 说的话
 * @param {string} [targetRef] 想跟谁说
 * @returns {Promise<{eventId:number, locationName:string, heardBy:string[], gameSecond:number}>} 说话结果
 */
export const sayInWorld = (projectId, text, targetRef) =>
  unwrap(avatarApi.playeravatarSay(projectId, { text, targetRef }))

/**
 * 心跳（前端定时调用；超过阈值不跳即视为离场）。
 *
 * @param {number|string} projectId 项目 ID
 * @returns {Promise<{present: boolean}>} 是否仍在场
 */
export const heartbeatPlayer = (projectId) => unwrap(avatarApi.playeravatarHeartbeat(projectId))

/**
 * 背包增减。
 *
 * @param {number|string} projectId 项目 ID
 * @param {{defKey: string, delta: number, note?: string}} body 物品与变化量
 * @returns {Promise<object>} 变化后的化身
 */
export const changePlayerItems = (projectId, body) =>
  unwrap(avatarApi.playeravatarItems1(projectId, body))

/**
 * 背包整包。
 *
 * @param {number|string} projectId 项目 ID
 * @returns {Promise<Array<object>>} 物品列表
 */
export const getPlayerItems = (projectId) => unwrap(avatarApi.playeravatarItems(projectId))
