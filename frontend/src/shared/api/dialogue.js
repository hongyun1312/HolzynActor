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

// 对谈模式 API（后端 /api/worlds/{id}/dialogue/*， 前端单聊闭环接入）
// 语义：与「浮生」主模式同级的静止世界聊天（世界冻结于 frozen_game_second，零世界推进）。
// SSE 端点（chat/regenerate）为 POST 流式，走 streamFetch（EventSource 仅支持 GET）。
// 传输层= 生成客户端；三个 SSE URL 构建函数列入例外清单（只把前缀换成 /api/v1）。
import { configuration, unwrap } from './client'
import { DialogueApi } from './generated/api/dialogue-api'
import http from './http'
import { runUnaryTask } from './unaryTasks'

const dialogueApi = new DialogueApi(configuration)

// ==================== 会话 CRUD ====================
// 新建对谈会话（创建即冻结：运行中自动暂停 + 冻结时刻快照）→ DialogueSessionVO
export const createDialogueSession = (projectId, data) => unwrap(dialogueApi.dialogueCreate(projectId, data))
// 项目对谈会话列表（按更新时间倒序；keyword 可空=全量， 支持按标题/角色名/地点名搜索）→ DialogueSessionVO[]
export const fetchDialogueSessions = (projectId, keyword) =>
  unwrap(dialogueApi.dialogueSessions(projectId, keyword || undefined))
// 单会话 → DialogueSessionVO
export const fetchDialogueSession = (projectId, sessionId) => unwrap(dialogueApi.dialogueOne(projectId, sessionId))
// 重命名会话 → DialogueSessionVO
export const renameDialogueSession = (projectId, sessionId, title) =>
  unwrap(dialogueApi.dialogueRename(projectId, sessionId, { title }))
// 关闭会话（status=closed；历史保留可查阅）→ { closed }
export const closeDialogueSession = (projectId, sessionId) => unwrap(dialogueApi.dialogueClose(projectId, sessionId))

// ==================== 消息 ====================
// 会话消息列表（seq 正序）→ DialogueMessageVO[]
export const fetchDialogueMessages = (projectId, sessionId) =>
  unwrap(dialogueApi.dialogueMessages(projectId, sessionId))
// 编辑玩家消息（作废其后所有消息）→ DialogueMessageVO
export const editDialogueMessage = (projectId, sessionId, messageId, content) =>
  unwrap(dialogueApi.dialogueEdit(projectId, sessionId, messageId, { content }))
// 删除消息（含其后所有消息）→ { deleted }
export const deleteDialogueMessage = (projectId, sessionId, messageId) =>
  unwrap(dialogueApi.dialogueDelete(projectId, sessionId, messageId))
// 换一条（swipe：轮换到下一候选回复）→ DialogueMessageVO
export const swipeDialogueMessage = (projectId, sessionId, messageId) =>
  unwrap(dialogueApi.dialogueSwipe(projectId, sessionId, messageId))

// ==================== 开场白 / 流式对话 ====================
// AI 动态开场白（新会话首句；成功落库为 assistant 消息）→ { content }
export const generateDialogueGreeting = (projectId, sessionId) =>
  runUnaryTask(`/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/greeting/runs`)

/**
 * 一轮对谈 SSE URL（POST + JSON body，EventSource 不可用 → streamFetch 消费）。
 * 事件契约：meta(sessionId/characterRef) → token(delta)* → done(messageId/content/characterRef/characterName/seq) | error(message)。
 * 例外：SSE 流式通道不经过 axios 解包，保留手写 URL（只改用版本化前缀）。
 */
export const dialogueChatUrl = (projectId, sessionId) =>
  `/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/chat`

/**
 * 重写一条角色回复 SSE URL（POST + JSON body；body.messageId 可空=取会话最后一条角色回复）。
 * 事件契约同 chat；新回复 metaJson.swipes 携带旧回复供「换一条」轮换。
 * 例外：SSE 流式通道不经过 axios 解包，保留手写 URL（只改用版本化前缀）。
 */
export const dialogueRegenerateUrl = (projectId, sessionId) =>
  `/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/regenerate`

// ==================== 世界书（会话级关键词触发条目） ====================
// 会话世界书条目列表（含停用；按 priority 升序）→ DialogueWorldbookVO[]
export const fetchDialogueWorldbook = (projectId, sessionId) =>
  unwrap(dialogueApi.dialogueWorldbookList(projectId, sessionId))
// 新增/更新世界书条目（同会话同关键词唯一：已存在 → 更新）→ DialogueWorldbookVO
export const createDialogueWorldbook = (projectId, sessionId, data) =>
  unwrap(dialogueApi.dialogueWorldbookUpsert(projectId, sessionId, data))
// 更新已存在条目（按条目 ID，归属校验）→ DialogueWorldbookVO
export const updateDialogueWorldbook = (projectId, sessionId, entryId, data) =>
  unwrap(dialogueApi.dialogueWorldbookUpdate(projectId, sessionId, entryId, data))
// 删除世界书条目 → { deleted }
export const deleteDialogueWorldbook = (projectId, sessionId, entryId) =>
  unwrap(dialogueApi.dialogueWorldbookDelete(projectId, sessionId, entryId))

// ==================== 上下文配置 / 用量 ====================
// 上下文配置（作者注释 + 滚动窗口摘要水位 + 世界书条目数）→ DialogueContextConfigVO
export const fetchDialogueContextConfig = (projectId, sessionId) =>
  unwrap(dialogueApi.dialogueContextConfig(projectId, sessionId))
// 更新作者注释配置（authorNote/authorNoteDepth/authorNoteFrequency；空串=清除）→ DialogueContextConfigVO
export const saveDialogueAuthorNote = (projectId, sessionId, data) =>
  unwrap(dialogueApi.dialogueUpdateContextConfig(projectId, sessionId, data))
// 上下文用量估算（消息/段字符 + 估算 token）→ DialogueUsageVO
export const fetchDialogueUsage = (projectId, sessionId) => unwrap(dialogueApi.dialogueUsage(projectId, sessionId))

// ==================== 群聊（场景化成员 / 换场 / 拉人） ====================
// 群聊成员列表（present 在场在前、manual 拉人在后）→ DialogueGroupMemberVO[]
export const fetchDialogueGroupMembers = (projectId, sessionId) =>
  unwrap(dialogueApi.dialogueGroupMembers(projectId, sessionId))
// 拉人（临时加入，manual 标记；换场保留）→ DialogueGroupMemberVO[]
export const inviteDialogueGroupMember = (projectId, sessionId, characterRef) =>
  unwrap(dialogueApi.dialogueGroupInvite(projectId, sessionId, { characterRef }))
// 移除成员（在场或拉人均可）→ { removed }
export const removeDialogueGroupMember = (projectId, sessionId, characterRef) =>
  unwrap(dialogueApi.dialogueGroupRemove(projectId, sessionId, { characterRef }))
// 换场（切地点重算在场成员；manual 拉人保留）→ { session, members }
export const changeDialogueGroupLocation = (projectId, sessionId, locationId) =>
  unwrap(dialogueApi.dialogueGroupChangeLocation(projectId, sessionId, { locationId }))

/**
 * 一轮群聊 SSE URL（POST + JSON body，streamFetch 消费）。
 * 事件契约：meta(type=group/total) → 每成员 group-member(index/characterRef/characterName) →
 * token(delta/characterRef)* → group-member-done(messageId/content/characterRef/characterName/seq)
 * ｜ error(memberRef/message) → done(replied/skipped/failed/aborted)。
 * 例外：SSE 流式通道不经过 axios 解包，保留手写 URL（只改用版本化前缀）。
 */
export const dialogueGroupChatUrl = (projectId, sessionId) =>
  `/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/group/chat`

// ==================== 沉淀（确认卡片 preview + 应用 apply） ====================
// 沉淀确认卡片：AI 抽取每位对谈角色的关系 delta + NPC 记忆要点（只读不落库，供确认展示）→ DialogueConsolidationVO
export const fetchDialogueConsolidationPreview = (projectId, sessionId) =>
  runUnaryTask(`/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/consolidate/preview/runs`)
// 应用沉淀（用户确认后；候选由卡片原样回传）→ DialogueConsolidationResultVO
export const applyDialogueConsolidation = (projectId, sessionId, characters) =>
  unwrap(dialogueApi.dialogueConsolidateApply(projectId, sessionId, { characters }))

// ==================== 候选回复（输入框上方三选一） ====================
// 读取最近一批已存候选（零 AI）→ { messageId, options:[{tone,text}] }
export const fetchDialogueSuggestions = (projectId, sessionId) =>
  http.get(`/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/suggestions`)
// 生成（或换一批）并覆盖落库；AI 生成走 20s 超时，比列表请求宽、比正文流式窄
export const generateDialogueSuggestions = (projectId, sessionId) =>
  runUnaryTask(`/api/v1/worlds/${projectId}/dialogue/sessions/${sessionId}/suggestions/runs`)
