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

// 知识库功能域 API：文档 / 上传 / 向量化 / RAG 检索（R6-A3：换成生成客户端）
import { configuration, unwrap } from './client'
import http from './http'
import { KnowledgeApi } from './generated/api/knowledge-api'

const knowledgeApi = new KnowledgeApi(configuration)

export const fetchKnowledgeDocs = (projectId) => unwrap(knowledgeApi.knowledgeList(projectId))
export const createKnowledgeDoc = (projectId, data) => unwrap(knowledgeApi.knowledgeCreate(projectId, data))
export const fetchKnowledgeDoc = (id) => unwrap(knowledgeApi.knowledgeDetail(id))
export const updateKnowledgeDoc = (id, data) => unwrap(knowledgeApi.knowledgeUpdate(id, data))
export const deleteKnowledgeDoc = (id) => unwrap(knowledgeApi.knowledgeDelete(id))
export const reindexKnowledgeDoc = (id) => unwrap(knowledgeApi.knowledgeReindex(id))
// 上传 txt/md 新建知识文档（multipart；characterId 可空=项目级）
// 例外清单：契约把该端点声明成了 JSON 体（springdoc 对 @RequestPart 的推断不完整），
// 用生成客户端会丢掉 file 分片，因此保留手写 FormData，只把路径切到 /api/v1。
export const uploadKnowledgeDoc = (projectId, file, characterId) => {
  const fd = new FormData()
  fd.append('file', file)
  if (characterId) fd.append('characterId', characterId)
  return http.post(`/api/v1/worlds/${projectId}/knowledge-docs/upload`, fd, { timeout: 60000 })
}
// 检索预览（embedding 优先，文本关键词降级）
export const searchKnowledgeDoc = (projectId, data) => unwrap(knowledgeApi.knowledgeSearch(projectId, data))
