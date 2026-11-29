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

// 运行模式 API（/api/v1/worlds/{id}/operating-mode 与 /api/v1/modes/capabilities）。
//
// 传输层=R6-A3 生成客户端（`OperatingModeApi`）：契约变更后重新生成即同步，
// 方法名与必填参数由 openapi 契约直接决定，不在前端手工拼 URL。
import { configuration, unwrap } from './client'
import { OperatingModeApi } from './generated/api/operating-mode-api'

const operatingModeApi = new OperatingModeApi(configuration)

/**
 * 读项目当前运行模式。
 *
 * @param {number} projectId 项目 ID
 * @returns {Promise<{mode: string, customized: boolean, capabilities: string[], deviations: string[]}>}
 */
export const fetchOperatingMode = (projectId) => unwrap(operatingModeApi.operatingmodeView(projectId))

/**
 * 切换运行模式。
 *
 * @param {number} projectId 项目 ID
 * @param {{mode: string, confirmThaw?: boolean, source?: string}} body 目标模式与确认位
 * @returns {Promise<object>} 切换后的模式视图
 */
export const switchOperatingMode = (projectId, body) =>
  unwrap(operatingModeApi.operatingmodeSwitchMode(projectId, body))

/**
 * 三模式能力矩阵（前端裁剪入口与守卫的唯一来源）。
 *
 * @returns {Promise<{capabilities: string[], modes: Array<{mode: string, states: Record<string, string>}>}>}
 */
export const fetchModeCapabilities = () => unwrap(operatingModeApi.operatingmodeCapabilities())
