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

// 角色功能域 API：NPC 角色 / 角色档案 / 行动
// 传输层=R6-A3 生成客户端：path 前缀 / R 解包 / 错误语义统一由 client.js 承担，本文件只做参数收口；
// AI 长任务的超时经生成方法最后一个参数 options 透传（AI_TIMEOUT 仍从 http.js 取常量）。
// 例外：行动事件流 SSE 的 URL 构建函数（保留手写，仅把前缀切到 /api/v1）。
import { configuration, unwrap } from './client'
import { ActionApi } from './generated/api/action-api'
import { CharacterApi } from './generated/api/character-api'
import { GoalApi } from './generated/api/goal-api'
import { GrowthDebugApi } from './generated/api/growth-debug-api'
import { MemoryApi } from './generated/api/memory-api'
import { AI_TIMEOUT } from './http'

const actionApi = new ActionApi(configuration)
const characterApi = new CharacterApi(configuration)
const goalApi = new GoalApi(configuration)
const growthDebugApi = new GrowthDebugApi(configuration)
const memoryApi = new MemoryApi(configuration)

// ==================== 角色/角色档案 ====================
// 说明：接口路径保留历史命名（card），语义已是"角色档案"——返回 CharacterCardVO
// （personaJson=11 维档案 JSON 原文、personaRenderText=服务端渲染好的全量 11 维中文文本、source/version/updatedAt）。
// systemPrompt 字段已随 删除（改为运行时按场景渲染分片），前端不得再读取。
export const fetchCharacters = (projectId) => unwrap(characterApi.characterList(projectId))
export const createCharacter = (projectId, data) => unwrap(characterApi.characterCreate(projectId, data))
export const updateCharacter = (id, data) => unwrap(characterApi.characterUpdate(id, data))
export const deleteCharacter = (id) => unwrap(characterApi.characterDelete(id))
// 含 AI：11 维档案长输出，超时统一走 AI_TIMEOUT（300s）——旧的 60s 会把仍在生成的请求掐断
export const generateCharacterCard = (characterId) =>
  unwrap(characterApi.characterGenerateCard(characterId, { timeout: AI_TIMEOUT }))
export const fetchCharacterCard = (characterId) => unwrap(characterApi.characterCard(characterId))
export const fetchCharacterCardVersions = (characterId) => unwrap(characterApi.characterCardVersions(characterId))
export const editCharacterCard = (characterId, data) => unwrap(characterApi.characterEditCard(characterId, data))
// ：AI 补全缺失维（只填真空维，已覆盖维保留；无缺失零 AI 调用）
export const completeCharacterCard = (characterId) =>
  unwrap(characterApi.characterCompleteCard(characterId, { timeout: AI_TIMEOUT }))
// ：回滚到指定版本（保存为新版本 source=restored；版本号继续自增）
export const restoreCharacterCard = (characterId, version) =>
  unwrap(characterApi.characterRestoreCard(characterId, { version }, { timeout: 60000 }))

// ==================== 角色关系拓扑图 ====================
//
//
// 说明：普通人群重构后 crowd 节点 = 每个普通型 NPC 以具体人名独立成节点，crowdName 存其归属。
export const fetchCharacterRelations = (projectId) => unwrap(characterApi.characterRelationsGraph(projectId))
// AI 生成关系预览（scope=character|project，不落库）→ [{from,to,relationType,description}]
export const generateCharacterRelations = (projectId, data) =>
  unwrap(characterApi.characterGenerateRelations(projectId, data, { timeout: AI_TIMEOUT }))
// 关系批量入库（预览确认后写入）→ {added, total}
export const batchSaveCharacterRelations = (projectId, data) =>
  unwrap(characterApi.characterBatchSaveRelations(projectId, data))

// ==================== 角色关系手动 CRUD + AI 精修（，用户） ====================
// 端点支持 characterRef（统一身份引用 npc:{id}，单主表后不再分 special/crowd，修 幽灵歧义）与名称兜底：
//
export const createCharacterRelation = (projectId, data) =>
  unwrap(characterApi.characterCreateRelation(projectId, data))
// 编辑 → PUT /api/character-relations/{id}（空字段保留原值）
export const updateCharacterRelation = (id, data) => unwrap(characterApi.characterUpdateRelation(id, data))
//
export const deleteCharacterRelation = (id) => unwrap(characterApi.characterDeleteRelation(id))
// AI 精修 → POST /api/worlds/{projectId}/character-relations/{id}/ai-refine（好感/信任/状态交 AI 综合判断）
export const aiRefineCharacterRelation = (projectId, id) =>
  unwrap(characterApi.characterAiRefineRelation(projectId, id, { timeout: AI_TIMEOUT }))

// ==================== 行动 ====================
export const fetchActions = (characterId) => unwrap(actionApi.actionList(characterId))
export const triggerAction = (characterId, data) => unwrap(actionApi.actionTrigger(characterId, data))
export const fetchActionTimeline = (characterId) => unwrap(actionApi.actionTimeline(characterId))
// 项目级行动时间线（聚合决策/世界事件/执行日志 + 角色/状态/触发源/时间范围筛选）
export const fetchProjectActionTimeline = (projectId, params) =>
  unwrap(
    actionApi.actionProjectTimeline(
      projectId,
      params?.characterId,
      params?.status,
      params?.triggerType,
      params?.startDate,
      params?.endDate
    )
  )
// 标记行动计划状态（done/cancelled/planned）
export const updateActionStatus = (planId, status) => unwrap(actionApi.actionUpdateStatus(planId, { status }))
// SSE 行动事件流 URL（时间线实时刷新）
// 例外：SSE 通道（EventSource 自建 URL，无 axios 解包），保留手写传输，仅把前缀切到 /api/v1
export const actionStreamUrl = () => `/api/v1/actions/stream`

// ==================== 长期记忆（角色级抽取） ====================
// 手动触发角色记忆抽取（调试/补抽，返回本次新增条数）
export const extractCharacterMemories = (characterId) => unwrap(memoryApi.memoryExtract(characterId))

// ==================== 目标/计划（，agent/thinking 规划组件） ====================
// 目标列表（全部状态，新在前）→ ActorCharacterGoal[]
export const fetchGoals = (projectId, characterId) => unwrap(goalApi.goalListGoals(projectId, characterId))
// 手动创建目标 → {title, description?, priority?}
export const createGoal = (projectId, characterId, data) => unwrap(goalApi.goalCreateGoal(projectId, characterId, data))
// AI 生成目标（goal_gen，无 active 目标时生成，失败静默）→ 新建目标数
export const generateGoals = (projectId, characterId) =>
  unwrap(goalApi.goalGenerateGoal(projectId, characterId, { timeout: AI_TIMEOUT }))
// 目标（状态/标题/优先级；空字段保持原值）→ {status?, title?, priority?}
export const updateGoal = (goalId, data) => unwrap(goalApi.goalUpdateGoal(goalId, data))
// 删除目标（软删）
export const deleteGoal = (goalId) => unwrap(goalApi.goalDeleteGoal(goalId))
// 角色「目标/计划」聚合（角色页 Tab 数据源）→ {goals, goalsSummary, planSummary, planToday}
export const fetchGoalPlan = (projectId, characterId) => unwrap(goalApi.goalGoalPlan(projectId, characterId))

// ==================== 全生命周期阶段机（调试观测数据源，只读） ====================
//
//
// 概览 Tab「发育阶段」区块数据源；旧 jar 无端点时 catch 静默（前端显示 —）
export const fetchGrowthOverview = (projectId) => unwrap(growthDebugApi.growthdebugOverview(projectId))

// ==================== 人格演化 + 社会面具（调试观测数据源，只读） ====================
//
// oldValue,newValue,delta,stageCap,source,aiReason,evidenceJson,createdAt}] }（含证据链，验收② 反查）
export const fetchGrowthShiftLogs = (projectId, npcRef) => unwrap(growthDebugApi.growthdebugShiftLog(projectId, npcRef))
//
//
// （真实/表达 PAD 分离，验收⑤ 观测）
export const fetchGrowthMaskStatus = (projectId, npcRef) => unwrap(growthDebugApi.growthdebugMask(projectId, npcRef))
