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

// 陪伴域 API（/api/v1/companions/**）。
//
// 传输层=生成客户端（`CompanionSpaceApi` / `CompanionChatApi`）：方法名与必填参数由契约决定，
// 前端不拼 URL。两条 POST 流式端点（发一句 / 重说）是例外——契约描述的是普通响应，
// axios 的 Promise 表达不了「一段一段推过来」，因此按仓库统一的 SSE 例外清单走 streamFetch。
import axios from 'axios'
import http, { AI_TIMEOUT } from './http'
import { streamFetch } from '@/shared/sse/sseClient'
import { configuration, unwrap } from './client'
import { fileNameFromDisposition, saveBlob } from './download'
import { CompanionChatApi } from './generated/api/companion-chat-api'
import { CompanionLifeApi } from './generated/api/companion-life-api'
import { CompanionSpaceApi } from './generated/api/companion-space-api'

const spaceApi = new CompanionSpaceApi(configuration)
const chatApi = new CompanionChatApi(configuration)
const lifeApi = new CompanionLifeApi(configuration)

/**
 * 陪伴角色列表（含最近一条消息与未读数）。
 *
 * @returns {Promise<Array<object>>} 列表（按最近说话时间倒序）
 */
export const listCompanions = () => unwrap(spaceApi.companionspaceList())

/**
 * 创建陪伴角色。
 *
 * @param {object} draft 创建请求（name 必填；projectId 为空即陪伴空间）
 * @returns {Promise<object>} 新角色主档
 */
export const createCompanion = (draft) => unwrap(spaceApi.companionspaceCreate(draft))

/**
 * 角色详情（主档 + 状态 + 当前线程）。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<object>} 详情
 */
export const getCompanion = (id) => unwrap(spaceApi.companionspaceDetail(id))

/**
 * 更新主档（补丁语义：不传的字段不改）。
 *
 * @param {number} id 角色 ID
 * @param {object} patch 补丁
 * @returns {Promise<object>} 更新后的主档
 */
export const updateCompanion = (id, patch) => unwrap(spaceApi.companionspaceUpdate(id, patch))

/**
 * 软删角色。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<object>} 删除结果
 */
export const deleteCompanion = (id) => unwrap(spaceApi.companionspaceDelete(id))

/**
 * 当前状态（心情 / 相位 / 未读）。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<object>} 状态
 */
export const getCompanionStatus = (id) => unwrap(spaceApi.companionspaceStatus(id))

/**
 * 个人时间线。
 *
 * @param {number} id 角色 ID
 * @param {string} [date] 本地日（YYYY-MM-DD，缺省为她的今天）
 * @returns {Promise<Array<object>>} 条目（按时间升序）
 */
export const getCompanionTimeline = (id, date) => unwrap(spaceApi.companionspaceTimeline(id, date))

/**
 * 读作息。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<object>} 作息
 */
export const getCompanionSchedule = (id) => unwrap(spaceApi.companionspaceSchedule(id))

/**
 * 改作息。
 *
 * @param {number} id 角色 ID
 * @param {object} body 新作息
 * @returns {Promise<object>} 保存后的作息
 */
export const updateCompanionSchedule = (id, body) => unwrap(spaceApi.companionspaceUpdateSchedule(id, body))

/**
 * 历史消息。
 *
 * @param {number} id 角色 ID
 * @param {{threadId?: number, beforeId?: number, limit?: number}} [params] 查询条件
 * @returns {Promise<Array<object>>} 消息（按时间正序）
 */
export const getCompanionMessages = (id, params = {}) =>
  unwrap(chatApi.companionchatHistory(id, params.threadId, params.beforeId, params.limit))

/**
 * 已读回执。
 *
 * @param {number} id 角色 ID
 * @param {number} messageId 已读到的消息 ID
 * @returns {Promise<{marked: number, unread: number}>} 标记结果
 */
export const markCompanionRead = (id, messageId) => unwrap(chatApi.companionchatRead(id, messageId))

/**
 * 换一个新会话。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<{threadId: number, localDate: string}>} 新线程
 */
export const newCompanionThread = (id) => unwrap(chatApi.companionchatNewThread(id))

// —— 她的生活（心情曲线 / 日记 / 惦记 / 自己的时间）——
//
// 这一组都走生成客户端：契约已经把这些视图的形状钉死，前端不再自己拼字段。

/**
 * 心情曲线（按时间正序）。
 *
 * @param {number} id 角色 ID
 * @param {number} [days] 取最近几天（1–30，缺省 7）
 * @returns {Promise<Array<object>>} 曲线点（mood / delta / reason / source / atEpochMilli）
 */
export const getCompanionMood = (id, days) => unwrap(lifeApi.companionlifeMood(id, days))

/**
 * 日记列表（按日期倒序）。
 *
 * @param {number} id 角色 ID
 * @param {number} [limit] 条数上限（1–60，缺省 30）
 * @returns {Promise<Array<object>>} 日记
 */
export const getCompanionDiaries = (id, limit) => unwrap(lifeApi.companionlifeDiary(id, limit))

/**
 * 让她写今天的日记（已经写过时返回那一篇，不重复生成）。
 *
 * @param {number} id 角色 ID
 * @param {string} [date] 要补的日期（YYYY-MM-DD，缺省为她的今天）
 * @returns {Promise<object>} 日记
 */
export const writeCompanionDiary = (id, date) => unwrap(lifeApi.companionlifeWriteDiary(id, date))

/**
 * 惦记列表（按 ID 倒序）。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<Array<object>>} 惦记
 */
export const getCompanionCommitments = (id) => unwrap(lifeApi.companionlifeCommitments(id))

/**
 * 新增一条惦记。
 *
 * @param {number} id 角色 ID
 * @param {{kind?: string, content: string, dueAtEpochMilli?: number}} draft 惦记内容
 * @returns {Promise<object>} 落库后的惦记
 */
export const addCompanionCommitment = (id, draft) => unwrap(lifeApi.companionlifeAddCommitment(id, draft))

/**
 * 取消一条惦记（只允许 pending → cancelled）。
 *
 * @param {number} id 角色 ID
 * @param {number} commitmentId 惦记 ID
 * @returns {Promise<object>} 取消后的惦记
 */
export const cancelCompanionCommitment = (id, commitmentId) =>
  unwrap(lifeApi.companionlifeUpdateCommitment(id, commitmentId, { status: 'cancelled' }))

/**
 * 她自己的时间（笔记流，不含没说出口的独白）。
 *
 * @param {number} id 角色 ID
 * @param {number} [limit] 条数上限（1–60，缺省 30）
 * @returns {Promise<Array<object>>} 笔记
 */
export const getCompanionNotes = (id, limit) => unwrap(lifeApi.companionlifeNotes(id, limit))

/**
 * 立刻评估一次主动（仍受抑制清单与概率约束，抖不中就不会有消息）。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<{fired: boolean, spoken: boolean, kind?: string, probability?: number}>} 评估结果
 */
export const triggerCompanionProactive = (id) => unwrap(lifeApi.companionlifeTriggerProactive(id))

/**
 * 养成面板（阶段 / 两条关系的值 / 曲线 / 里程碑 / 最近的增减）。
 *
 * <p>服务端只给结果不给算式：阶段、阈值、当日上限都在填值那侧算好，前端照画即可。</p>
 *
 * @param {number} id 角色 ID
 * @param {number} [days] 曲线回看天数（1–60，缺省 14）
 * @returns {Promise<object>} 面板视图
 */
export const getCompanionBond = (id, days) => unwrap(lifeApi.companionlifeBond(id, days))

/**
 * 发一句（SSE：ack → read → typing → segment×N → done）。
 *
 * <p>超时按 AI 量级给：服务端为了「像在打字」会故意把一轮拖到十几秒以上，
 * 拿普通请求的 10 秒兜底会把正常回复判成失败。</p>
 *
 * @param {number} id 角色 ID
 * @param {string} content 用户输入
 * @param {{onEvent?: Function, onError?: Function, onDone?: Function}} [handlers] 事件回调
 * @returns {{promise: Promise<any>, cancel: Function}} 可取消的流
 */
export const sendCompanionMessage = (id, content, handlers = {}) =>
  streamFetch({
    url: `/api/v1/companions/${id}/messages`,
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ content }),
    timeoutMs: AI_TIMEOUT,
    ...handlers
  })

/**
 * 重说（丢弃她最后一条回复并重新生成）。
 *
 * @param {number} id 角色 ID
 * @param {{onEvent?: Function, onError?: Function, onDone?: Function}} [handlers] 事件回调
 * @returns {{promise: Promise<any>, cancel: Function}} 可取消的流
 */
export const regenerateCompanion = (id, handlers = {}) =>
  streamFetch({
    url: `/api/v1/companions/${id}/regenerate`,
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: '{}',
    timeoutMs: AI_TIMEOUT,
    ...handlers
  })

// —— 角色档案导出 / 导入（.holzyn 容器里的 companion 内容块）——
//
// 为什么这三个都手写传输：导出是 blob 下载（需要响应头里的文件名），导入是 multipart 上传，
// 生成的客户端按 JSON 建模这两类请求都会失败（同上传世界封面 / 导入世界包的例外清单）。

/**
 * 导出角色档案（`.holzyn`，后端流式直出并附带建议文件名）。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<{blob: Blob, fileName: string}>} 包体与文件名
 */
export const exportCompanionArchive = async (id) => {
  const resp = await axios.get(`/api/v1/companions/${id}/export`, {
    responseType: 'blob',
    timeout: 0 // 档案可能有几十万条消息，不能掐表
  })
  const blob = resp.data
  if (blob && blob.type && blob.type.indexOf('application/json') === 0) {
    const text = await blob.text()
    let msg = '导出失败'
    try {
      const parsed = JSON.parse(text)
      msg = parsed.message || msg
    } catch (_) {
      /* 非 JSON 就沿用默认文案 */
    }
    throw new Error(msg)
  }
  const header = resp.headers && (resp.headers['content-disposition'] || resp.headers['Content-Disposition'])
  return { blob, fileName: fileNameFromDisposition(header) || `companion-${id}.holzyn` }
}

/**
 * 导出并直接触发浏览器下载。
 *
 * @param {number} id 角色 ID
 * @returns {Promise<string>} 实际保存的文件名
 */
export const downloadCompanionArchive = async (id) => {
  const { blob, fileName } = await exportCompanionArchive(id)
  saveBlob(blob, fileName)
  return fileName
}

/**
 * 导入前预览（不落库）：她是谁、包里有多少条消息、本机是否已有同一个她。
 *
 * @param {File} file 档案包
 * @returns {Promise<object>} `{name, companionUid, counts, existingCompanionId, existingCompanionName, ...}`
 */
export const previewCompanionArchive = (file) => {
  const fd = new FormData()
  fd.append('file', file, file.name || 'companion.holzyn')
  return http.post('/api/v1/companions/import/preview', fd, { timeout: 0 })
}

/**
 * 导入角色档案。
 *
 * @param {File} file 档案包
 * @param {'AUTO'|'NEW'|'OVERWRITE'} [mode] 导入语义（默认 AUTO：冲突时返回 CONFLICT 不写库）
 * @returns {Promise<object>} `{status, companionId, companionUid, name, detail, counts, elapsedMs}`
 */
export const importCompanionArchive = (file, mode = 'AUTO') => {
  const fd = new FormData()
  fd.append('file', file, file.name || 'companion.holzyn')
  fd.append('mode', mode)
  return http.post('/api/v1/companions/import', fd, { timeout: 0 })
}
