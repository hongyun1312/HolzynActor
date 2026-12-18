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

// 项目功能域 API：项目 CRUD / 世界观设定 / 角色卡生成 / .holzyn 导入导出
//
// 函数签名保持不变，内部改调「由 OpenAPI 契约生成的客户端」（./generated）。
// 生成客户端的方法名 = 契约里的 operationId（如 worldlifecycle_list → worldlifecycleList），
// 路径来自契约（已由 prefix-v1.mjs 重写为 /api/v1/**）。解包与错误语义统一在 ./client.js。
import { configuration, unwrap } from './client'
import { t } from '@/i18n'
import { WorldLifecycleApi } from './generated/api/world-lifecycle-api'
import { ProjectApi } from './generated/api/project-api'
import { ProjectImportApi } from './generated/api/project-import-api'
import { CharacterApi } from './generated/api/character-api'
import { WorldEngineApi } from './generated/api/world-engine-api'
import { AI_TIMEOUT } from './http'
import http from './http'
// SSE 流不经过生成客户端（契约描述的是普通响应，EventSource/streamFetch 无法由 axios 表达）
import { streamFetch, SSE_EVENTS } from '@/shared/sse/sseClient'

const worldLifecycleApi = new WorldLifecycleApi(configuration)
const projectApi = new ProjectApi(configuration)
const projectImportApi = new ProjectImportApi(configuration)
const characterApi = new CharacterApi(configuration)
const worldEngineApi = new WorldEngineApi(configuration)

// ==================== 项目/世界观 ====================
// 项目列表（分页参数走 options.params：契约未声明这两个查询参数，但后端支持，行为与改造前一致）
export const fetchProjects = (params) => unwrap(worldLifecycleApi.worldlifecycleList({ params }))
export const createProject = (data) => unwrap(worldLifecycleApi.worldlifecycleCreate(data))
export const fetchProject = (id) => unwrap(worldLifecycleApi.worldlifecycleDetail(id))
export const updateProject = (id, data) => unwrap(worldLifecycleApi.worldlifecycleUpdateMeta(id, data))
export const deleteProject = (id) => unwrap(worldLifecycleApi.worldlifecycleDelete(id))
export const fetchWorldSetting = (projectId) => unwrap(projectApi.projectWorldSetting(projectId))
export const saveWorldSetting = (projectId, data) => unwrap(projectApi.projectSaveWorldSetting(projectId, data))
// World output language. Hand-written instead of generated: the operation is newer than the
// generated client, and switching language must not re-save the whole setting (that would drag the
// knowledge sync along and rewrite sections from a possibly stale form).
export const updateContentLanguage = (projectId, language) =>
  http.put(`/api/v1/worlds/${projectId}/content-language`, { language })
export const generateCards = (projectId) =>
  unwrap(characterApi.characterGenerateCards(projectId, { timeout: AI_TIMEOUT }))

// ==================== 文件导入建项目（上传解析/预览确认/AI补角色） ====================
// 上传文件解析（multipart：生成客户端已声明 Array<File>，boundary 由 axios 自动带）
export const importParse = (files) => unwrap(projectImportApi.projectimportParse(files, { timeout: 0 }))
// SSE 流式解析（例外清单：流式响应必须走 streamFetch；只把路径切到 /api/v1）
export const importParseStream = async (files, onProgress) => {
  const fd = new FormData()
  files.forEach((f) => fd.append(`files`, f))
  let lastErr = null
  const { promise } = streamFetch({
    url: `/api/v1/worlds/parse/parse/stream`,
    method: 'POST',
    body: fd,
    onEvent: (name, data) => {
      if (name === SSE_EVENTS.PROGRESS) {
        try {
          onProgress && onProgress(data)
        } catch (_) {
          /* 忽略单条进度回调异常 */
        }
      }
    },
    onError: (err) => {
      lastErr = err
    }
  })
  const result = await promise
  if (lastErr) throw lastErr
  if (!result) throw new Error(t('shared.api.noResult'))
  return result
}
// AI 自动生成符合世界观的角色档案
export const importGenerateCharacters = (data) =>
  unwrap(projectImportApi.projectimportGenerateCharacters(data, { timeout: 0 }))
// 确认创建世界 + 世界观 + 角色
export const importConfirm = (data) => unwrap(projectImportApi.projectimportConfirm(data, { timeout: 60000 }))

// 存档包（.holzyn v3）的导入/导出在 shared/api/worldStore.js：exportWorld / importWorld
// （V1.1.2-beta.1 删除了 v2 逐表 JSON 的 exportProjectPackage / importProjectPackage）

// ==================== 世界引擎配置（运行模式三档 minimal/standard/ultimate） ====================
// 读取世界引擎配置 → {projectId, runMode, runModeLabel, budgetPerTick, maxStepHours}
export const fetchWorldEngineConfig = (projectId) => unwrap(worldEngineApi.worldengineGet(projectId))
// 世界引擎配置（目前支持 run_mode）→ {"runMode":"minimal|standard|ultimate"}
export const updateWorldEngineConfig = (projectId, data) => unwrap(worldEngineApi.worldengineUpdate(projectId, data))
