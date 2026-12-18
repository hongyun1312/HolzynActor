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

// 世界功能域 API：世界时钟 / 时间线事件 / 场景 / 世界演化
// 传输层= 生成客户端：path 前缀/解包/错误语义统一由 client.js 承担，本文件只做参数收口；
// 世界事件总线 SSE 地址构建函数列入例外清单（只把前缀换成 /api/v1）。
import { configuration, unwrap } from './client'
import { EnvironmentApi } from './generated/api/environment-api'
import { EvolutionApi } from './generated/api/evolution-api'
import { MacroApi } from './generated/api/macro-api'
import { MesoApi } from './generated/api/meso-api'
import { RealtimeDecisionApi } from './generated/api/realtime-decision-api'
import { SceneApi } from './generated/api/scene-api'
import { TimelineApi } from './generated/api/timeline-api'
import { WorldClockApi } from './generated/api/world-clock-api'
import { WorldEventApi } from './generated/api/world-event-api'
import { WorldFrameApi } from './generated/api/world-frame-api'
import { WorldLocationApi } from './generated/api/world-location-api'
import { AI_TIMEOUT } from './http'
import { runUnaryTask } from './unaryTasks'

const worldClockApi = new WorldClockApi(configuration)
const worldFrameApi = new WorldFrameApi(configuration)
const environmentApi = new EnvironmentApi(configuration)
const realtimeDecisionApi = new RealtimeDecisionApi(configuration)
const timelineApi = new TimelineApi(configuration)
const worldEventApi = new WorldEventApi(configuration)
const sceneApi = new SceneApi(configuration)
const evolutionApi = new EvolutionApi(configuration)
const macroApi = new MacroApi(configuration)
const mesoApi = new MesoApi(configuration)
const worldLocationApi = new WorldLocationApi(configuration)

// ==================== 世界时钟 + 世界模拟 ====================
// 世界时钟状态（当前游戏时刻/速率/最近推进摘要）
export const fetchWorldClock = (projectId) => unwrap(worldClockApi.worldclockGet(projectId))
// 世界时钟（rate/paused/worldStartAt/worldStartGameHour；空字段保持原值）
export const updateWorldClock = (projectId, data) => unwrap(worldClockApi.worldclockUpdate(projectId, data))
// 手动补推一轮（调试/演示：立即按当前流逝推进角色/人群/事件）
export const advanceWorldClock = (projectId) => unwrap(worldClockApi.worldclockAdvance(projectId))

// ==================== 每日世界帧（S4 天气可视化数据源） ====================
// 当前生效世界帧。**契约（UI V2.0 §8.4）：恒 200**——首个游戏日 00:00 之前 generated=false
// （世界还没过完第一个游戏日，属正常状态，非错误），此时帧字段为空、hint 为人类可读原因；
// 已生成时 generated=true。调用方读 generated 分支，不要靠 catch 404 判断「未生成」。
// weatherJson = {"区域": {"condition": "晴", "temperature": 15, "wind": "北风"}}
export const fetchWorldFrame = (projectId) => unwrap(worldFrameApi.worldframeCurrent(projectId))

// ==================== 时间季节系统 ====================
// 统一环境上下文（季节/游戏月/时刻阶段/日出日落/天气/气温/体感/环境状态文本/感官标签；
// 确定性计算 + 润色缓存读取，零同步 AI）
export const fetchEnvironmentContext = (projectId, gameSecond) =>
  unwrap(environmentApi.environmentContext(projectId, gameSecond))
// 项目季节骨架配置（季节固定绑定表 + 四季骨架：内置默认/项目覆盖）
export const fetchClimateConfig = (projectId) => unwrap(environmentApi.environmentConfig(projectId))
// 覆盖项目四季骨架（body={configJson}：含 spring/summer/autumn/winter 四季的骨架 JSON）
export const updateClimateConfig = (projectId, configJson) =>
  unwrap(environmentApi.environmentUpdateConfig(projectId, { configJson }))

// ==================== 实时决策激活 ====================
// 查询项目实时决策激活状态（{active, manualEnabled, sandboxActive, evolutionActive}）
export const fetchRealtimeDecision = (projectId) => unwrap(realtimeDecisionApi.realtimedecisionGet(projectId))
// 实时决策激活：{action: open|close|set, reason?: sandbox|evolution, enabled?: boolean}
// open/close=页面生命周期驱动（沙盘页/演化页）；set=手动常开（手动优先于页面自动态）
export const setRealtimeDecision = (projectId, data) =>
  unwrap(realtimeDecisionApi.realtimedecisionUpdate(projectId, data))

// ==================== 时间线/事件 ====================
// 项目统一时间线（事件/行动/记忆聚合；params: types/characterId/startDate/endDate）
export const fetchProjectTimeline = (projectId, params) =>
  unwrap(
    timelineApi.timelineTimeline(
      projectId,
      params?.types,
      params?.characterId,
      params?.startDate,
      params?.endDate,
      params?.limit,
      params?.offset
    )
  )
// 手动新增事件（持久化 actor_event，source=manual）
export const createProjectEvent = (projectId, data) => unwrap(timelineApi.timelineCreateEvent(projectId, data))
// AI 从世界观/项目概况识别生成事件（source=ai）
export const aiGenerateProjectEvent = (projectId) => runUnaryTask(`/api/v1/worlds/${projectId}/events/ai-generate/runs`)
// 世界事件总线：项目世界事件查询（params: kind/source/locationId/characterRef/fromGameHour/toGameHour/limit）
export const fetchWorldEvents = (projectId, params) =>
  unwrap(
    worldEventApi.worldeventQuery(
      projectId,
      params?.kind,
      params?.source,
      params?.locationId,
      params?.characterRef,
      params?.fromGameHour,
      params?.toGameHour,
      params?.limit
    )
  )
// 世界事件总线：项目世界事件流 SSE URL（EventSource 消费；事件名 world-event）
// 例外：原生 EventSource 不接受 axios 配置，保留手写 URL（只改用版本化前缀）。
export const worldEventsStreamUrl = (projectId) => `/api/v1/worlds/${projectId}/world-events/stream`
// V1.2 因果链：当前事件 + 父链（root-first）+ 直接子事件；upDepth≤12，childLimit≤50
export const fetchEventCausality = (projectId, eventId, params) =>
  unwrap(worldEventApi.worldeventCausality(projectId, eventId, params?.upDepth, params?.childLimit))

// ==================== 场景（世界演化场景/地点） ====================
export const fetchScenes = (projectId) => unwrap(sceneApi.sceneList(projectId))
export const createScene = (projectId, data) => unwrap(sceneApi.sceneCreate(projectId, data))
export const updateScene = (id, data) => unwrap(sceneApi.sceneUpdate(id, data))
export const deleteScene = (id) => unwrap(sceneApi.sceneDelete(id))
// 场景 AI 自动填充：基于世界观+角色详情自动生成场景（耗时长，覆盖默认超时）
export const aiGenerateScenes = (projectId, data) =>
  runUnaryTask(`/api/v1/worlds/${projectId}/scenes/ai-generate/runs`, data)

// ==================== 世界演化（场景化演化） ====================
export const fetchEvolutions = (projectId) => unwrap(evolutionApi.evolutionList(projectId))
// 开始演化：{mode? manual/ai, sceneId?, background?, characterIds?}（AI 模式含选角，耗时长）
export const startEvolution = (projectId, data) =>
  unwrap(evolutionApi.evolutionStart(projectId, data, { timeout: AI_TIMEOUT }))
export const fetchEvolutionDetail = (id) => unwrap(evolutionApi.evolutionDetail(id))
// 推进一轮（AI 编排角色言行/加入退场/收尾；可能触发归档）
export const advanceEvolution = (id) => unwrap(evolutionApi.evolutionTurn(id, { timeout: AI_TIMEOUT }))
// 手动加入/退场角色
export const joinEvolution = (id, characterId) => unwrap(evolutionApi.evolutionJoin(id, { characterId }))
export const leaveEvolution = (id, characterId) => unwrap(evolutionApi.evolutionLeave(id, { characterId }))
// 结束演化并归档（事件入时间线 + 参与者角色级记忆隔离）
export const finishEvolution = (id) => unwrap(evolutionApi.evolutionFinish(id, { timeout: AI_TIMEOUT }))
// 删除演化会话（级联清理参与者与轮次消息；归档事件保留在时间线）
export const deleteEvolution = (id) => unwrap(evolutionApi.evolutionDelete(id))

// ==================== 宏观社会演化 ====================
// 当前宏观状态摘要（核心指标 + 简报 + 全量五段 indicators + 民怨/季节/收成系数/模板）
export const fetchMacroState = (projectId) => unwrap(macroApi.macroState(projectId))
// 宏观指标快照历史（params: tickType/fromDay/toDay/limit；曲线回看源）
export const fetchMacroSnapshots = (projectId, params) =>
  unwrap(macroApi.macroSnapshot(projectId, params?.tickType, params?.fromDay, params?.toDay, params?.limit))
// 宏观事件列表（params: fromDay/toDay/severity/limit）
export const fetchMacroEvents = (projectId, params) =>
  unwrap(macroApi.macroEvents(projectId, params?.fromDay, params?.toDay, params?.severity, params?.limit))
// NPC 行动入账流水
export const fetchMacroDeltas = (projectId, params) =>
  unwrap(macroApi.macroDeltas(projectId, params?.day, params?.npcRef, params?.limit))
// 初始化/重置宏观状态（body 可空：population/grainPriceBase/grainStock/...）
export const initializeMacro = (projectId, overrides) => unwrap(macroApi.macroInitialize(projectId, overrides || {}))
// 世界观模板
export const fetchMacroTemplate = (projectId) => unwrap(macroApi.macroTemplate(projectId))
// 手动覆盖世界观模板（body={templateId: ancient|xianxia|wuxia|modern|future}）
export const setMacroTemplate = (projectId, templateId) => unwrap(macroApi.macroSetTemplate(projectId, { templateId }))

// ==================== 中观协调 + 二阶涌现 ====================
// 中观组织列表
export const fetchMacroGroups = (projectId) => unwrap(mesoApi.mesoGroups(projectId))
// 二阶涌现事件列表
export const fetchMacroEmergence = (projectId, params) => unwrap(mesoApi.mesoEmergence(projectId, params?.limit))
// 行为多样性注入记录
export const fetchMacroDiversity = (projectId, params) =>
  unwrap(mesoApi.mesoDiversity(projectId, params?.actorRef, params?.limit))

// ==================== 世界观地点表（AI 提取 + 手动维护，项目级） ====================
// 查询项目全部地点（排序稳定）
export const fetchWorldLocations = (projectId) => unwrap(worldLocationApi.worldlocationList(projectId))
//
export const createWorldLocation = (projectId, data) => unwrap(worldLocationApi.worldlocationCreate(projectId, data))
// 地点
export const updateWorldLocation = (projectId, id, data) =>
  unwrap(worldLocationApi.worldlocationUpdate(projectId, id, data))
// 删除地点
export const deleteWorldLocation = (projectId, id) => unwrap(worldLocationApi.worldlocationDelete(projectId, id))
// 编辑模式全量保存（增删改查一体，按数组顺序整体替换）
export const batchSaveWorldLocations = (projectId, items) =>
  unwrap(worldLocationApi.worldlocationBatchReplace(projectId, items))
// AI 重新提取地点（基于已存地理设定文本，与现有合并追加；耗时长，覆盖默认超时）
export const extractWorldLocations = (projectId) =>
  unwrap(worldLocationApi.worldlocationExtract(projectId, { timeout: AI_TIMEOUT }))
