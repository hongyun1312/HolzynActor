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
 * 创意发散生成的进度流编排（从 WorldgenPanel.vue 纯提取）。
 *
 * <p>职责：任务控制台与完整项目流水线的「状态 + 订阅 + 清理」——
 * 任务节点轮询（GET /api/worldgen/tasks/{taskId}，2s 一次，终态自停）、
 * 任务 SSE（log/stage/result，断线且任务仍在运行则自动重连）、
 * 节点列表合并（已执行节点取任务产物，未执行节点按工作流定义补占位）、
 * 完整项目流水线 SSE（key=build 任务 ID，按日志 / 阶段事件推进 5 步）、
 * 以及离开页面时的定时器与订阅标记清理。</p>
 *
 * <p>两条 SSE 仍各只由本组合式发起一次：组件侧只把返回值绑定到模板与对话框，不重复建连。</p>
 *
 * @param {object} [options]
 * @param {import('vue').Ref<object>} [options.consoleRef] 任务控制台组件 ref（模板 ref 由面板持有）
 * @param {import('vue').Ref<object>} [options.pipelineConsoleRef] 流水线控制台组件 ref（同上）
 * @param {() => void} [options.onTaskSucceeded] 任务成功后的回调（面板据此加载 6 维预览）
 */
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchWorldgenTask, worldgenStream, worldgenPipelineStream } from '@/shared/api'
import { gridFx } from '@/shared/components/gridFx'

/** 生成链路 5 步（初始态：世界观已落库，角色生成进行中） */
function initialPipelineSteps() {
  return [
    { label: '世界观设定（6 维生成 + 落库）', status: 'succeeded' },
    { label: '核心角色生成（character 工作流）', status: 'running' },
    { label: '故事规划（三层力学 + 风格档案）', status: 'pending' },
    { label: '世界初始化（地基 / 角色 / 居民 / 落成 / 补全）', status: 'pending' },
    { label: '世界诞生编年史记录', status: 'pending' }
  ]
}

export function useWorldgenSSE(options = {}) {
  const router = useRouter()
  // 模板 ref 由面板持有（template ref="consoleRef"），组合式只负责往里追加日志行
  const consoleRef = options.consoleRef || ref(null)
  const pipelineConsoleRef = options.pipelineConsoleRef || ref(null)
  const onTaskSucceeded = options.onTaskSucceeded

  // ==================== 控制台状态 ====================
  const taskId = ref(null)
  const projectId = ref(null)
  const projectName = ref('')
  const workflowName = ref('')
  const workflowNodeCount = ref(0)
  /** 工作流节点定义（顺序=执行顺序；来自 GET /api/worldgen/workflows 的 nodes 字段） */
  const workflowNodes = ref([])
  const task = ref(null) // 最近一次轮询到的任务 VO
  const taskDone = ref(false) // 任务成功 → 展示预览区
  let pollTimer = null // 节点状态轮询定时器
  let streamRunning = false // SSE 订阅运行标记（防重复订阅）

  // ==================== 完整项目流水线状态（pipeline 视图） ====================
  const pipelineRunning = ref(false)
  const pipelineStatusText = ref('') // 运行中 / 已完成 / 已中断
  const pipelineStatusTag = ref('primary')
  // 生成链路 5 步
  const pipelineSteps = ref(initialPipelineSteps())
  /**
   * 已爆过点的阶段序号（网格方块爆点防重复）。
   * <p>SSE 断线重连会把阶段事件重放一遍（后端回放日志补齐），若不记住上次序号，
   * 每次重连都会在同一个阶段再亮一次；同时它也让「同一阶段只爆一次」与阶段总数无关。</p>
   */
  let lastBurstStageIndex = -1

  // ==================== 计算属性 ====================
  /**
   * 控制台节点列表：已执行节点取任务产物，未执行节点按工作流定义补占位。
   *
   * <p>为什么用定义补而不是空占位：空占位只能显示「等待执行」，用户看不出接下来会发生什么；
   * 有定义就能显示真实阶段名（记录策划/世界骨架/时空/…）。定义缺失（老数据/解析失败）时
   * 退回旧行为——按 nodeCount 补空占位。</p>
   */
  const displayNodes = computed(() => {
    const nodes = task.value?.nodes || []
    const defs = workflowNodes.value || []
    if (!defs.length) {
      const list = nodes.slice()
      const total = workflowNodeCount.value || list.length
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
    // 定义里没有、任务里却有的节点（老定义/后加节点）：追加在末尾，绝不丢执行记录
    for (const n of nodes) {
      if (!defs.some((d) => d.nodeId === n.nodeId)) list.push(n)
    }
    return list
  })

  /** 失败节点（任务失败时展示失败卡片） */
  const failedNodes = computed(() => {
    if (!task.value || task.value.status !== 'failed') return []
    return (task.value.nodes || []).filter((n) => n.status === 'failed')
  })

  // ==================== 工具 ====================
  /** 当前时间 HH:mm:ss */
  function now() {
    return new Date().toTimeString().slice(0, 8)
  }

  /** 向任务控制台追加一行日志（面板的重试 / 跳过提示复用，时间戳口径一致） */
  function pushLog(message, level = 'info') {
    consoleRef.value?.push({ level, time: now(), message })
  }

  // ==================== 控制台：SSE + 轮询 ====================
  function startConsole() {
    stopPolling()
    subscribeStream()
    startPolling()
  }

  /** 订阅任务 SSE 进度流（log/stage/result/error，断线且任务仍在运行则自动重连——SSE 回放补齐日志） */
  async function subscribeStream() {
    if (!taskId.value || streamRunning) return
    streamRunning = true
    consoleRef.value?.clear()
    consoleRef.value?.setRunning(true)
    consoleRef.value?.push({
      level: 'info',
      time: now(),
      message: `[世界观生成] 任务开始：项目「${projectName.value}」，工作流「${workflowName.value}」（任务 #${taskId.value}）`
    })
    try {
      await worldgenStream(taskId.value, {
        onLog: (log) =>
          consoleRef.value?.push({ level: log.level || 'info', time: log.time || now(), message: log.message }),
        onStage: () => {
          /* 阶段由日志体现；进度条用于初始化页 */
        },
        onResult: () => {
          /* 收尾由流结束后的任务刷新处理 */
        }
      })
      streamRunning = false
      consoleRef.value?.setRunning(false)
      // 流正常结束（result 事件）→ 刷新任务收尾
      const t = await refreshTask()
      if (t && t.status === 'succeeded') {
        taskDone.value = true
        onTaskSucceeded?.()
      }
    } catch (e) {
      streamRunning = false
      consoleRef.value?.setRunning(false)
      consoleRef.value?.push({
        level: 'error',
        time: now(),
        message: `[世界观生成] 进度流中断：${e.message || '连接失败'}`
      })
      const t = await refreshTask()
      // 任务仍在运行（断线 / 重试发起后）→ 自动重连订阅（SSE 回放补齐日志）；终态（failed）不重连
      if (t && t.status === 'running') {
        setTimeout(subscribeStream, 800)
      }
    }
  }

  /** 轮询任务详情（每 2s 刷新节点状态；终态自动停止） */
  function startPolling() {
    stopPolling()
    pollTimer = setInterval(refreshTask, 2000)
  }
  function stopPolling() {
    if (pollTimer) {
      clearInterval(pollTimer)
      pollTimer = null
    }
  }

  /** 刷新任务详情；终态（succeeded/failed/canceled）停止轮询；成功时触发预览加载 */
  async function refreshTask() {
    if (!taskId.value) return task.value
    try {
      const t = await fetchWorldgenTask(taskId.value)
      task.value = t
      if (t && (t.status === 'succeeded' || t.status === 'failed' || t.status === 'canceled')) {
        stopPolling()
      }
      if (t && t.status === 'succeeded' && !taskDone.value) {
        taskDone.value = true
        onTaskSucceeded?.()
      }
      return t
    } catch (_) {
      return task.value
    }
  }

  /** 停止控制台（返回表单/离开页面时清理定时器与订阅标记） */
  function stopConsole() {
    stopPolling()
    streamRunning = false
  }

  /** 重置完整项目流水线状态（返回表单/重新开始） */
  function resetPipeline() {
    pipelineRunning.value = false
    pipelineStatusText.value = ''
    pipelineStatusTag.value = 'primary'
    pipelineSteps.value = initialPipelineSteps()
    lastBurstStageIndex = -1
  }

  // ==================== 完整项目流水线（pipeline SSE） ====================

  /**
   * 订阅完整项目流水线进度（key=build 任务 ID）：log/stage/result/error。
   * 阶段推进：
   * 日志「开始故事规划」→ 角色步 done + 故事步 running；「故事规划完成/未完成」→ 故事步 done；
   * 收到首个初始化 stage → 初始化步 running；流正常结束（result）→ 全步 done + 跳转世界详情；
   * error → 标记中断并提示手动补齐路径。
   */
  async function startPipeline() {
    if (!taskId.value || pipelineRunning.value) return
    pipelineRunning.value = true
    lastBurstStageIndex = -1
    pipelineStatusText.value = '运行中'
    pipelineStatusTag.value = 'primary'
    pipelineConsoleRef.value?.clear()
    pipelineConsoleRef.value?.setRunning(true)
    pipelineConsoleRef.value?.push({
      level: 'info',
      time: now(),
      message: `[完整项目] 已确认落库，开始串接：角色工作流 → 故事规划 → 世界初始化 5 阶段（build 任务 #${taskId.value}）`
    })
    try {
      await worldgenPipelineStream(taskId.value, {
        onLog: (log) => {
          pipelineConsoleRef.value?.push({ level: log.level || 'info', time: log.time || now(), message: log.message })
          const msg = (log && log.message) || ''
          // 角色落库完成 → 角色步 done（故事规划紧随其后）
          if (msg.includes('角色落库完成') && pipelineSteps.value[1].status !== 'succeeded') {
            pipelineSteps.value[1].status = 'succeeded'
            pipelineSteps.value[2].status = 'running'
          }
          // 故事规划开始/完成/未完成 → 故事步状态推进
          // （失败不阻塞世界创建，但 UI 须如实显示「未完成（可补跑）」而非「已完成」）
          if (msg.includes('开始故事规划')) {
            pipelineSteps.value[2].status = 'running'
          }
          if (msg.includes('故事规划完成')) {
            pipelineSteps.value[2].status = 'succeeded'
            pipelineSteps.value[3].status = 'running'
          }
          if (msg.includes('故事规划未完成')) {
            pipelineSteps.value[2].status = 'warn'
            pipelineSteps.value[3].status = 'running'
          }
        },
        onStage: (st) => {
          // 收到初始化阶段事件 → 初始化步运行中（故事规划已收尾）
          if (pipelineSteps.value[3].status !== 'succeeded') {
            pipelineSteps.value[3].status = 'running'
          }
          // 阶段推进：在流水线卡上亮一小片（16 粒）；同一阶段重放只算一次
          const stageIndex = Number(st?.index)
          if (!Number.isFinite(stageIndex) || stageIndex === lastBurstStageIndex) return
          lastBurstStageIndex = stageIndex
          gridFx.burstAt('[data-fx-anchor="worldgen-pipeline"]', 16)
        }
      })
      pipelineRunning.value = false
      pipelineConsoleRef.value?.setRunning(false)
      pipelineStatusText.value = '已完成'
      pipelineStatusTag.value = 'success'
      // 故事步保留实际状态（succeeded=已完成 / warn=未完成可补跑），不再强制置为已完成
      pipelineSteps.value[3].status = 'succeeded'
      pipelineSteps.value[4].status = 'succeeded'
      // 流水线收尾：这一片整体亮一下（30 粒）。爆点层挂在 AppShell 上、跨路由常驻，
      // 紧接着的跳转不会把它扫掉（方块已在固定层里，位置与页面无关）
      gridFx.burstAt('[data-fx-anchor="worldgen-pipeline"]', 30)
      const storyDone = pipelineSteps.value[2].status === 'succeeded'
      ElMessage.success(
        storyDone
          ? '完整项目已生成：世界观 + 核心角色 + 故事规划 + 居民 + 关系 + 时钟 + 知识库全部就绪'
          : '完整项目已生成（故事规划未完成、不阻塞运行，可到世界详情「生成故事规划」补跑）：世界观 + 核心角色 + 居民 + 关系 + 时钟 + 知识库已就绪'
      )
      router.push(`/world/${projectId.value}/world`)
    } catch (e) {
      pipelineRunning.value = false
      pipelineConsoleRef.value?.setRunning(false)
      pipelineStatusText.value = '已中断'
      pipelineStatusTag.value = 'danger'
      const msg = e && e.message ? e.message : '连接中断'
      pipelineConsoleRef.value?.push({ level: 'error', time: now(), message: `[完整项目] 流水线中断：${msg}` })
      ElMessageBox.confirm(
        `完整项目生成中断：${msg}\n\n已生成部分保留。可返回本项目空间手动补齐：\n① 角色任务（任务控制台）\n② 故事规划（世界详情「生成故事规划」）\n③ 「世界初始化」按钮\n④ 重试「确认落库」续跑串接。`,
        '生成中断',
        { confirmButtonText: '去项目空间', cancelButtonText: '留在本页', type: 'warning' }
      )
        .then(() => router.push(`/world/${projectId.value}/world`))
        .catch(() => {
          /* 留在本页 */
        })
    }
  }

  return {
    // 任务 / 控制台状态
    taskId,
    projectId,
    projectName,
    workflowName,
    workflowNodeCount,
    workflowNodes,
    task,
    taskDone,
    displayNodes,
    failedNodes,
    // 订阅与轮询（面板的重试 / 跳过需要重启控制台）
    startConsole,
    stopConsole,
    startPolling,
    subscribeStream,
    pushLog,
    // 完整项目流水线
    pipelineStatusText,
    pipelineStatusTag,
    pipelineSteps,
    startPipeline,
    resetPipeline
  }
}
