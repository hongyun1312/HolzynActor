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

/**
 * 开发者模式控制台 API 层。
 *
 * <p><b>为什么单独一个文件而不是塞进既有 api/*</b>：开发者模式是「一个页面域」而不是「一个业务域」，
 * 它同时消费三类后端：</p>
 * <ul>
 *   <li>{@code /api/dev/**} —— 本轮新增（参数目录/审计/NPC 全息/总览自检/系统）；</li>
 *   <li>{@code /api/debug/**} —— 既有调试只读面（AI Trace / 日志 SSE / DB 浏览 / 漂移 / Prompt 指标）；</li>
 *   <li>既有业务只读接口（世界时钟 / 宏观 / 记忆 / 决策协调 / 评估）——直接复用 {@code @/shared/api} 里已导出的函数，
 *       本文件只为「调试面里没有、但开发者页需要」的那几个补薄封装。</li>
 * </ul>
 * <p>这样做的目的是让「哪些调用是调试专用的」在代码里一目了然：以后下线 debug-frontend 时，
 * 只需看本文件与 features/dev 目录。</p>
 *
 * <p>传输层=R6-A3 生成客户端：path 前缀 / R 解包 / 错误语义统一由 client.js 承担，本文件只做参数收口；
 * 契约里没有声明的旧筛选键不再透传（实测后端也未消费）。末尾三条 SSE 通道属于例外清单，
 * 仍由页面自建 EventSource（URL 已切到 /api/v1）。</p>
 */

import { configuration, unwrap } from './client'
import { DebugApi } from './generated/api/debug-api'
import { DecisionApi } from './generated/api/decision-api'
import { DecisionCoordinationApi } from './generated/api/decision-coordination-api'
import { DevApi } from './generated/api/dev-api'
import { GrowthDebugApi } from './generated/api/growth-debug-api'
import { GuardRailApi } from './generated/api/guard-rail-api'
import { MemoryApi } from './generated/api/memory-api'
import { NpcStateTuningApi } from './generated/api/npc-state-tuning-api'
import { PromptMetricsApi } from './generated/api/prompt-metrics-api'
import { RealtimeStimulusApi } from './generated/api/realtime-stimulus-api'
import { SceneRoutingApi } from './generated/api/scene-routing-api'
import { SystemInfoApi } from './generated/api/system-info-api'
import { TestApi } from './generated/api/test-api'
import { UnityBridgeApi } from './generated/api/unity-bridge-api'
import { WorldEngineApi } from './generated/api/world-engine-api'
import { WorldEngineDecisionApi } from './generated/api/world-engine-decision-api'
import { WorldMemoryApi } from './generated/api/world-memory-api'

const devApi = new DevApi(configuration)
const debugApi = new DebugApi(configuration)
const decisionApi = new DecisionApi(configuration)
const decisionCoordinationApi = new DecisionCoordinationApi(configuration)
const growthDebugApi = new GrowthDebugApi(configuration)
const guardRailApi = new GuardRailApi(configuration)
const memoryApi = new MemoryApi(configuration)
const npcStateTuningApi = new NpcStateTuningApi(configuration)
const promptMetricsApi = new PromptMetricsApi(configuration)
const realtimeStimulusApi = new RealtimeStimulusApi(configuration)
const sceneRoutingApi = new SceneRoutingApi(configuration)
const systemInfoApi = new SystemInfoApi(configuration)
const testApi = new TestApi(configuration)
const unityBridgeApi = new UnityBridgeApi(configuration)
const worldEngineApi = new WorldEngineApi(configuration)
const worldEngineDecisionApi = new WorldEngineDecisionApi(configuration)
const worldMemoryApi = new WorldMemoryApi(configuration)

/* ==================== 1. /api/dev（本轮新增） ==================== */

/** 开发者总览（引擎/内容/成本/参数 + 最近异常） */
export const fetchDevOverview = (projectId) => unwrap(devApi.devOverview(projectId))

/** 前置条件自检（DB/迁移/世界挂载/AI 供应商/决策模型/目录可写） */
export const fetchDevHealth = (projectId) => unwrap(devApi.devHealth(projectId))

/** 系统环境（版本/JDK/OS/内存/目录/迁移/覆盖文件） */
export const fetchDevSystem = () => unwrap(devApi.devSystem())

/**
 * 参数目录。
 *
 * @param {{domain?: string, keyword?: string}} params 过滤条件
 * @returns {Promise<{rows: Array, stats: Object}>} 参数行 + 统计
 */
export const fetchDevParams = (params = {}) => unwrap(devApi.devParams(params.domain, params.keyword))

/** 参数目录统计（总数/已改/待重启/按域分布） */
export const fetchDevParamStats = () => unwrap(devApi.devParamStats())

/** 已改参数（覆盖行） */
export const fetchDevOverriddenParams = () => unwrap(devApi.devOverridden())

/**
 * 写入单个参数。
 *
 * @param {{key: string, value: string, confirm?: boolean, page?: string, operator?: string}} body 载荷
 */
export const saveDevParam = (body) => unwrap(devApi.devSaveParam(body))

/**
 * 单键恢复默认。
 *
 * @param {{key: string, page?: string, operator?: string}} params 查询参数
 */
export const resetDevParam = (params) => unwrap(devApi.devResetParam(params.key, params.page, params.operator))

/**
 * 全部恢复默认（confirm 必须为 true）。
 *
 * @param {{confirm: boolean, page?: string, operator?: string}} body 载荷
 */
export const resetAllDevParams = (body) => unwrap(devApi.devResetAll(body))

/**
 * 审计分页。
 *
 * @param {{page?: number, size?: number, action?: string, target?: string}} params 查询参数
 */
export const fetchDevAudit = (params = {}) =>
  unwrap(devApi.devAudit(params.page, params.size, params.action, params.target))

/**
 * 追加审计（重启后端 / 导出数据等前端动作留痕）。
 *
 * @param {object} body {action, target, oldValue?, newValue?, effect?, page?, operator?, note?}
 */
export const appendDevAudit = (body) => unwrap(devApi.devAppendAudit(body))

/** 角色列表（特殊型 + 普通型，含状态摘要） */
export const fetchDevNpcs = (projectId) => unwrap(devApi.devNpcs(projectId))

/**
 * NPC 全息详情。
 *
 * @param {number} projectId 世界 ID
 * @param {string} ref 角色引用（npc:{id}）
 * @param {number} [gameSecond] 游戏时刻（空=取引擎时钟）
 */
export const fetchDevNpcHologram = (projectId, ref, gameSecond) =>
  unwrap(devApi.devHologram(projectId, ref, gameSecond))

/* ==================== 2. /api/debug（既有只读调试面） ==================== */

/** 调试总览 */
export const fetchDebugOverview = () => unwrap(debugApi.debugOverview())

/** 世界引擎快照（时钟 + 引擎配置 + 角色状态 + 近期事件 + 近期 AI 调用） */
export const fetchEngineSnapshot = (projectId) => unwrap(debugApi.debugEngineSnapshot(projectId))

/** AgentRuntime 概览（脑力档/组件级状态/预算使用） */
export const fetchAgentRuntimeOverview = (projectId) => unwrap(debugApi.debugAgentRuntimeOverview(projectId))

/** 日志缓冲分页 */
// 契约只声明 page/size/level/keyword；旧调用点传的 limit 后端从未消费，故不收
export const fetchLogBuffer = (params = {}) =>
  unwrap(debugApi.debugLogsBuffer(params.page, params.size, params.level, params.keyword))

/** AI 调用列表（分页） */
export const fetchAiCalls = (params = {}) =>
  unwrap(
    debugApi.debugAiCalls(
      params.projectId,
      params.scene,
      params.status,
      params.keyword,
      params.startDate,
      params.endDate,
      params.sort,
      params.failedFirst,
      params.page,
      params.size
    )
  )

/** 单条 AI 调用详情（含 detailJson） */
export const fetchAiCallDetail = (id) => unwrap(debugApi.debugAiCallDetail(id))

/** 决策链路列表 */
export const fetchAiTraces = (params = {}) =>
  unwrap(
    debugApi.debugAiCallTraces(
      params.projectId,
      params.characterId,
      params.scene,
      params.status,
      params.keyword,
      params.startDate,
      params.endDate,
      params.page,
      params.size
    )
  )

/** 单条决策链路详情 */
export const fetchAiTraceDetail = (traceId) => unwrap(debugApi.debugAiCallTraceDetail(traceId))

/** 某角色最近 N 次决策链路 */
export const fetchCharacterTraces = (characterId, limit = 10) =>
  unwrap(debugApi.debugCharacterTraces(characterId, limit))

/** 漂移度量 */
export const fetchDriftMetrics = (params = {}) =>
  unwrap(debugApi.debugDriftMetrics(params.projectId, params.characterId, params.days))

/** 用量聚合 */
export const fetchUsageStats = (days = 30) => unwrap(debugApi.debugUsageStats(days))

/** DB 白名单表清单 */
export const fetchDbTables = () => unwrap(debugApi.debugDbTables())

/** DB 白名单表分页浏览 */
export const fetchDbTable = (table, params = {}) =>
  unwrap(debugApi.debugDbBrowse(table, params.page, params.size, params.keyword))

/* ---- 数据域：系统库 / 存档库分开浏览（开发者页专用，按范围显式指定目标库） ---- */

/**
 * 可浏览的库范围：系统库（目录库）+ 每个存档（独立世界库）。
 *
 * @returns {Promise<{system: object, archives: Array}>} 范围清单
 */
export const fetchDevDbScopes = () => unwrap(devApi.devDbScopes())

/**
 * 指定范围的表清单（行数 / 列数）。
 *
 * @param {{scope?: string, worldId?: number}} params scope=system|world
 * @returns {Promise<Array>} 表信息列表
 */
export const fetchDevDbTables = (params = {}) => unwrap(devApi.devDbTables(params.scope, params.worldId))

/**
 * 指定范围的表只读分页浏览。
 *
 * @param {string} table 表名
 * @param {{scope?: string, worldId?: number, page?: number, size?: number, keyword?: string}} params 参数
 * @returns {Promise<object>} {table,page,size,total,columns,items}
 */
export const fetchDevDbTable = (table, params = {}) =>
  unwrap(devApi.devDbBrowse(table, params.scope, params.worldId, params.page, params.size, params.keyword))

/**
 * 某存档的目录结构（存档形态：世界库 + 清单 + 资源目录）。
 *
 * @param {number} worldId 存档 ID
 * @returns {Promise<object>} 目录结构
 */
export const fetchDevDbFiles = (worldId) => unwrap(devApi.devDbFiles(worldId))

/** 配置脱敏查看（供应商 + Prompt 模板清单） */
export const fetchDebugConfig = () => unwrap(debugApi.debugConfig())

/** Prompt 指标规格 */
export const fetchPromptSpecs = () => unwrap(promptMetricsApi.promptmetricsSpecs())

/** Prompt 指标统计 */
export const fetchPromptStats = () => unwrap(promptMetricsApi.promptmetricsStats())

/** Prompt 指标告警 */
export const fetchPromptAlerts = () => unwrap(promptMetricsApi.promptmetricsAlerts())

/** 护栏状态 */
export const fetchGuardRails = () => unwrap(guardRailApi.guardrailStatus())

/** 场景路由生效表 */
export const fetchSceneRouting = () => unwrap(sceneRoutingApi.sceneroutingEffective())

/** 系统 schema 迁移状态 */
export const fetchSystemSchema = () => unwrap(systemInfoApi.systeminfoSchema())

/* ==================== 3. 调试面之外的既有只读接口补封装 ==================== */

/** 刺激日志（最近 N 条；projectId 可空=全部） */
export const fetchStimulusLog = (params = {}) =>
  unwrap(realtimeStimulusApi.realtimestimulusLog(params.projectId, params.limit))

/** 刺激/护栏命中统计 */
export const fetchStimulusStats = (projectId) => unwrap(realtimeStimulusApi.realtimestimulusStats(projectId))

/** 决策模型 判定层状态（逐场景开关） */
export const fetchDecisionStatus = () => unwrap(decisionApi.decisionStatus())

/** 决策模型 判定统计（分布/top1Prob/熵/采纳） */
export const fetchDecisionGateStats = (max = 50) => unwrap(decisionApi.decisionStats(max))

/** 认知 LOD + 微决策（N5） */
export const fetchN5Cognition = () => unwrap(growthDebugApi.growthdebugN5())

/** 成长模块概览 */
export const fetchGrowthOverview = () => unwrap(growthDebugApi.growthdebugOverview())

/** 记忆健康度 */
export const fetchMemoryHealth = (projectId, characterRef) =>
  unwrap(memoryApi.memoryMemoryHealth(projectId, characterRef))

/** 记忆注入预览 */
export const fetchInjectionPreview = (projectId, params = {}) =>
  unwrap(memoryApi.memoryInjectionPreview(projectId, params.characterRef, params.scenario, params.query))

/** 记忆注入路由预览 */
export const fetchInjectRoute = (projectId, params = {}) =>
  unwrap(
    memoryApi.memoryInjectRoutePreview(projectId, params.characterRef, params.scenario, params.query, params.urgency)
  )

/** 项目记忆概览 */
export const fetchWorldMemoryOverview = (projectId) => unwrap(worldMemoryApi.worldmemoryOverview(projectId))

/** 项目记忆编年史 */
// 契约只声明 fromDay/toDay/entityKey/importance/page/size；旧调用点传的 limit 后端从未消费
export const fetchChronicle = (projectId, params = {}) =>
  unwrap(
    worldMemoryApi.worldmemoryChronicle(
      projectId,
      params.fromDay,
      params.toDay,
      params.entityKey,
      params.importance,
      params.page,
      params.size
    )
  )

/** 项目记忆实体状态 */
// 同上：旧调用点传的 limit 不在契约内，后端也未消费
export const fetchWorldEntities = (projectId, params = {}) =>
  unwrap(worldMemoryApi.worldmemoryEntities(projectId, params.type, params.asOfGameDay, params.page, params.size))

/** 决策协调 · 前置推演 */
export const fetchForesight = (projectId) =>
  unwrap(decisionCoordinationApi.decisioncoordinationForesightList(projectId))

/** 决策协调 · 冲突 */
export const fetchDecisionConflicts = (projectId) =>
  unwrap(decisionCoordinationApi.decisioncoordinationConflictList(projectId))

/** 决策协调 · 资源占用 */
export const fetchDecisionOccupancy = (projectId) =>
  unwrap(decisionCoordinationApi.decisioncoordinationOccupancyList(projectId))

/** 世界引擎状态（tick/预算/重试） */
export const fetchWorldEngine = (projectId) => unwrap(worldEngineApi.worldengineGet(projectId))

/** 世界引擎决策统计 */
export const fetchDecisionStats = (projectId) => unwrap(worldEngineDecisionApi.worldenginedecisionDecisionStats(projectId))

/** 行为评估批跑列表 */
export const fetchEvalRuns = (projectId) => unwrap(testApi.testListEvalRuns(projectId))

/** 评估批跑详情 */
export const fetchEvalRunDetail = (projectId, evalRunId) => unwrap(testApi.testEvalRunDetail(projectId, evalRunId))

/** 测试会话列表 */
export const fetchTestRuns = (projectId) => unwrap(testApi.testListRuns(projectId))

/** Unity 对接状态 */
export const fetchUnityStatus = (projectId) => unwrap(unityBridgeApi.unitybridgeStatus(projectId))

/** NPC 状态调参 · 全量可调参数（既有注册表） */
export const fetchNpcStateConfig = () => unwrap(npcStateTuningApi.npcstatetuningEffective())

/** NPC 状态调参 · 保存单键 */
export const saveNpcStateConfig = (key, value) => unwrap(npcStateTuningApi.npcstatetuningSave(key, { value }))

/** NPC 状态调参 · 单键重置 */
export const resetNpcStateConfig = (key) => unwrap(npcStateTuningApi.npcstatetuningReset(key))

/* ==================== 4. SSE 地址（页面自行用 EventSource 订阅） ==================== */

/** 实时日志流（补发最近 500 条 + 实时） */
// 例外：SSE 通道（EventSource 自建 URL，无 axios 解包），保留手写传输，仅把前缀切到 /api/v1
export const debugLogStreamUrl = (params = {}) => {
  const q = new URLSearchParams()
  if (params.level) q.set('level', params.level)
  if (params.keyword) q.set('keyword', params.keyword)
  const s = q.toString()
  return `/api/v1/debug/logs/stream${s ? `?${s}` : ''}`
}

/** 调试事件流（行动事件 + 世界事件） */
// 例外：SSE 通道（同上）
export const debugEventStreamUrl = () => '/api/v1/debug/events/stream'

/** 世界事件流（按世界） */
// 例外：SSE 通道（同上）
export const worldEventStreamUrl = (projectId) => `/api/v1/worlds/${projectId}/world-events/stream`
