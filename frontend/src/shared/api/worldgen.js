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

// 工作流世界观生成 API：创意发散生成任务 / 节点操作 / 6 维预览确认 / SSE 进度
// 后端 WorldGenController（api/worldgen）。：普通请求换成生成客户端；两条 SSE 走 streamFetch。
import { configuration, unwrap } from './client'
import { WorldGenApi } from './generated/api/world-gen-api'
import { streamFetch, SSE_EVENTS } from '@/shared/sse/sseClient'

const worldGenApi = new WorldGenApi(configuration)

// ==================== 工作流定义 ====================
// 可用工作流模板列表（WorldGenWorkflowVO[]：id/code/name/version/nodeCount/enabled）
export const fetchWorldgenWorkflows = () => unwrap(worldGenApi.worldgenWorkflows())

// ==================== 任务 ====================
// 创建并异步执行世界观生成任务 → {taskId}
export const createWorldgenTask = (data) => unwrap(worldGenApi.worldgenCreateTask(data))
// 任务详情（节点进度 + 尝试历史 + Token 汇总；retry/skip 也返回任务 VO）
export const fetchWorldgenTask = (taskId) => unwrap(worldGenApi.worldgenTask(taskId))
// 节点详情（输入/输出/尝试历史）
export const fetchWorldgenNode = (taskId, nodeId) => unwrap(worldGenApi.worldgenNode(taskId, nodeId))

// ==================== 节点操作（失败节点原地续跑，CAS） ====================
// 重试本节点（expectedAttemptCount = 客户端看到的该节点当前尝试数，防并发双击）
export const retryWorldgenNode = (taskId, nodeId, expectedAttemptCount) =>
  unwrap(worldGenApi.worldgenRetryNode(taskId, nodeId, { expectedAttemptCount }))
// 跳过本节点（标记 skipped 后从下一节点继续）
export const skipWorldgenNode = (taskId, nodeId, expectedAttemptCount) =>
  unwrap(worldGenApi.worldgenSkipNode(taskId, nodeId, { expectedAttemptCount }))

// ==================== 6 维产物预览 / 确认落库 ====================
// 预览（不写库）：WorldGenPreviewVO{ taskId, projectId, workflowCode, dimensions[], sections{}, locations[] }
export const fetchWorldgenPreview = (taskId) => unwrap(worldGenApi.worldgenPreview(taskId))
// 确认落库（幂等防覆盖）：{ taskId, projectId, sections{}, locationAdded, locationCandidates }
export const confirmWorldgenTask = (taskId) => unwrap(worldGenApi.worldgenConfirm(taskId))

// ==================== SSE 进度流（生成型，GET） ====================
// 事件约定：log={level,message,time}（控制台行）、stage={name,index,total}（阶段进度）、
// result=任务结果（{taskId,status,nodeCount}）、error={message}（任务失败）。
// error 事件抛 Error。断线不重连（生成型语义：防重复执行）。
//
// 返回可取消句柄 { promise, cancel }：调用方在「换任务 / 离开页面」时必须 cancel，
// 否则旧任务的流仍会把日志推进同一个控制台，看起来像新一轮还在输出上一次的内容。
/**
 * 打开任务进度流（可取消）。
 *
 * @param taskId 任务 ID
 * @param handlers { onLog, onStage, onResult }
 * @return {{promise: Promise<object|null>, cancel: Function}}
 */
export const openWorldgenStream = (taskId, handlers = {}) => {
  let lastErr = null
  const handle = streamFetch({
    url: `/api/v1/worldgen/tasks/${taskId}/stream`,
    method: 'GET',
    onEvent: (name, data) => {
      if (name === SSE_EVENTS.LOG) handlers.onLog?.(data)
      else if (name === SSE_EVENTS.STAGE) handlers.onStage?.(data)
      else if (name === SSE_EVENTS.RESULT) handlers.onResult?.(data)
    },
    onError: (err) => {
      lastErr = err
    }
  })
  const promise = handle.promise.then((result) => {
    if (lastErr) throw lastErr
    return result
  })
  return { promise, cancel: handle.cancel }
}

/** 任务进度流（只关心结果的旧入口；需要中途取消请用 {@link openWorldgenStream}） */
export const worldgenStream = (taskId, handlers = {}) => openWorldgenStream(taskId, handlers).promise

// ==================== 完整项目流水线 SSE ====================
// key=build 任务 ID；后端 WorldGenPipelineService 编排「角色生成 → 角色落库 → 故事规划 →
// 世界初始化 6 步 → 世界诞生编年史」，事件约定与任务 SSE 一致（log/stage/result/error）。
// result={status:'succeeded', projectId, characterTaskId}；断线不重连（生成型语义）。
/**
 * 打开完整项目流水线进度流（可取消）。
 *
 * @param buildTaskId build 任务 ID
 * @param handlers { onLog, onStage, onResult }
 * @return {{promise: Promise<object|null>, cancel: Function}}
 */
export const openWorldgenPipelineStream = (buildTaskId, handlers = {}) => {
  let lastErr = null
  const handle = streamFetch({
    url: `/api/v1/worldgen/pipelines/${buildTaskId}/stream`,
    method: 'GET',
    onEvent: (name, data) => {
      if (name === SSE_EVENTS.LOG) handlers.onLog?.(data)
      else if (name === SSE_EVENTS.STAGE) handlers.onStage?.(data)
      else if (name === SSE_EVENTS.RESULT) handlers.onResult?.(data)
    },
    onError: (err) => {
      lastErr = err
    }
  })
  const promise = handle.promise.then((result) => {
    if (lastErr) throw lastErr
    return result
  })
  return { promise, cancel: handle.cancel }
}

/** 完整项目流水线（只关心结果的旧入口；需要中途取消请用 {@link openWorldgenPipelineStream}） */
export const worldgenPipelineStream = (buildTaskId, handlers = {}) =>
  openWorldgenPipelineStream(buildTaskId, handlers).promise

// ==================== 故事规划档案 ====================
// 项目故事规划列表（版本链升序）：每版含 storyPlanJson/styleProfileJson JSON 原文 +
// storyPlanMd/styleProfileMd Markdown 渲染 + atmosphereSegment 世界氛围片段 + createdAt。
// 供世界详情页「故事规划展示区」（含历史版本切换）与「生成故事规划」按钮完成态刷新。
export const fetchStoryPlans = (projectId) => unwrap(worldGenApi.worldgenStoryPlans(projectId))
