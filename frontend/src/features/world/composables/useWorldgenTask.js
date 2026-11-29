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
 * worldgen 工作流任务的状态与轮询（features/world/composables）。
 *
 * <p><b>为什么抽出来</b>：世界详情页里「生成角色」与「生成故事规划」两套流程此前是逐行复制的
 * （确认 → 建任务 → 每 2s 轮询 → 终态停止 → 完成回调），差异只有文案与工作流编码。
 * 这里把**机制**收一份，文案与编码由调用方显式传入（不藏默认值）。</p>
 *
 * <p><b>纯提取</b>：轮询间隔、终态判定、错误处理、重入保护开关都保持拆分前行为
 * （「生成故事规划」有重入保护，「生成角色」没有——按原样保留，不在拆分时顺手统一）。</p>
 */
import { ref, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createWorldgenTask, fetchWorldgenTask, fetchWorldgenWorkflows } from '@/shared/api'

/**
 * 工作流节点定义缓存（code → nodes[]，顺序=执行顺序）。
 *
 * <p>用途：任务只记录「已执行的节点」，尚未执行到的节点没有数据——只有 nodeCount 时
 * 前端只能显示一排「等待执行」。拿到定义后，占位节点也能显示自己的真实阶段名。</p>
 */
export function useWorldgenWorkflowDefs() {
  const workflowDefNodes = ref({})

  /** 加载工作流定义（失败不报错：退回旧的空占位行为） */
  async function loadWorkflowDefs() {
    try {
      const list = await fetchWorldgenWorkflows()
      const map = {}
      for (const w of list || []) {
        if (w && w.code && Array.isArray(w.nodes) && w.nodes.length) {
          map[w.code] = w.nodes
        }
      }
      workflowDefNodes.value = map
    } catch (_) {
      workflowDefNodes.value = {}
    }
  }

  /**
   * 合并任务节点与工作流定义：已执行节点取任务产物，未执行节点取定义里的阶段名。
   *
   * <p>定义缺失（老库/解析失败）时退回旧行为：按 workflowNodeCount 补空占位。</p>
   *
   * @param {object|null} task 任务 VO
   * @param {string} code 工作流编码
   * @returns {Array} 展示用节点列表
   */
  function mergeNodes(task, code) {
    const nodes = (task && task.nodes) || []
    const defs = workflowDefNodes.value[code] || []
    if (!defs.length) {
      const list = nodes.slice()
      const total = (task && task.workflowNodeCount) || list.length
      for (let i = list.length; i < total; i++) {
        list.push({ nodeId: '', label: '', status: 'pending' })
      }
      return list
    }
    const list = []
    for (const def of defs) {
      const hit = nodes.find((n) => n.nodeId && n.nodeId === def.nodeId)
      if (hit) {
        list.push({ ...hit, label: hit.label || def.label })
      } else {
        list.push({ nodeId: def.nodeId, label: def.label, stepType: def.stepType, status: 'pending' })
      }
    }
    // 定义里没有、任务里却有的节点：追加在末尾，绝不丢执行记录
    for (const n of nodes) {
      if (!defs.some((d) => d.nodeId === n.nodeId)) list.push(n)
    }
    return list
  }

  return { workflowDefNodes, loadWorkflowDefs, mergeNodes }
}

/**
 * 单个 worldgen 工作流的任务状态与轮询。
 *
 * @param {object} options 任务参数（必填项全部显式传入，不做隐式默认）
 * @param {number} options.projectId 项目 ID
 * @param {string} options.workflowCode 工作流编码（同时用于节点定义查表）
 * @param {(task: object|null, code: string) => Array} options.mergeNodes 节点合并函数（由 useWorldgenWorkflowDefs 提供）
 * @param {string} options.confirmTitle 确认框标题
 * @param {string} options.confirmMessage 确认框正文
 * @param {string} options.startedMessage 任务创建成功提示
 * @param {string} options.createFailedMessage 任务创建失败兜底提示
 * @param {boolean} [options.reentryGuard] 是否做重入保护（防连点叠任务）
 * @param {(() => void)|null} [options.onSucceeded] 任务成功后的回调（刷新展示区数据）
 * @returns {object} 弹窗可见性 / 启动态 / 任务 VO / 节点列表 / 启动 / 停止
 */
export function useWorldgenTask(options) {
  const { projectId, workflowCode, mergeNodes, confirmTitle, confirmMessage } = options
  const { startedMessage, createFailedMessage, reentryGuard, onSucceeded } = options

  const dialogVisible = ref(false)
  const starting = ref(false)
  const task = ref(null)
  let pollTimer = null

  /** 节点列表（含未开始占位） */
  const nodes = computed(() => mergeNodes(task.value, workflowCode))

  /**
   * 启动任务：确认 → 创建任务（世界设定由后端自动注入）→ 弹窗轮询进度。
   */
  async function start() {
    if (reentryGuard && starting.value) return
    try {
      await ElMessageBox.confirm(confirmMessage, confirmTitle, {
        confirmButtonText: '开始生成',
        cancelButtonText: '取消',
        type: 'info'
      })
    } catch (_) {
      return
    }
    starting.value = true
    dialogVisible.value = true
    task.value = null
    try {
      const res = await createWorldgenTask({ projectId, workflowCode, inputs: {}, mode: 'worldview_only' })
      ElMessage.success(startedMessage)
      await refresh(res.taskId)
      startPolling(res.taskId)
    } catch (e) {
      task.value = null
      ElMessage.error(e.message || createFailedMessage)
    } finally {
      starting.value = false
    }
  }

  /** 轮询任务（每 2s；终态停止，成功回调刷新展示区） */
  function startPolling(taskId) {
    stop()
    pollTimer = setInterval(() => refresh(taskId), 2000)
  }

  /** 停止轮询（幂等；卸载与完成态都会调） */
  function stop() {
    if (pollTimer) {
      clearInterval(pollTimer)
      pollTimer = null
    }
  }

  /** 拉一次任务详情（失败时保留上一次任务，不打断轮询视觉） */
  async function refresh(taskId) {
    try {
      const t = await fetchWorldgenTask(taskId)
      task.value = t
      if (t && (t.status === 'succeeded' || t.status === 'failed' || t.status === 'canceled')) {
        stop()
        if (t.status === 'succeeded' && onSucceeded) onSucceeded()
      }
      return t
    } catch (_) {
      return task.value
    }
  }

  return { dialogVisible, starting, task, nodes, start, stop }
}
