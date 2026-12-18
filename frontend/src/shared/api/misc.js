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

// 通用功能域 API：健康检查 / AI 调用分页（传输层换成生成客户端）
import { configuration, unwrap } from './client'
import { HealthApi } from './generated/api/health-api'
import { DebugApi } from './generated/api/debug-api'

const healthApi = new HealthApi(configuration)
const debugApi = new DebugApi(configuration)

// ==================== 健康检查 ====================
export const fetchHealth = () => unwrap(healthApi.healthHealth())

// ==================== AI 运行观测（只读；顶栏 AI 运行状态抽屉数据源） ====================
/**
 * AI 调用记录分页查询（只读，零 AI 成本）。
 * <p>复用既有的调试域只读接口 `GET /api/debug/ai-calls`：本轮先用它驱动顶栏的
 * 「推理中 / 最近调用 / 失败数」快照；批次③ 会新增面向主前端的聚合只读接口
 * `GET /api/worlds/{projectId}/ai-runtime/status` 并切换到它（见设计规格 §8.2）。</p>
 */
export const fetchAiCalls = (params) =>
  unwrap(
    debugApi.debugAiCalls(
      undefined,
      undefined,
      undefined,
      undefined,
      undefined,
      undefined,
      undefined,
      undefined,
      undefined,
      undefined,
      { params, timeout: 8000 }
    )
  )
