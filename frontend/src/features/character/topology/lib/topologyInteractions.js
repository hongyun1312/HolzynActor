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
 * 关系画布的交互层 —— 选中/高亮状态、星海牵引动效、实时事件闪烁。
 *
 * <p><b>为什么独立成层</b>：这三件事的共同点是「一帧一帧地写画布状态」：选中要重算全图
 * 元素状态，拖一颗星要带着两跳邻居一起动，实时事件要让关系闪一下。它们共享同一批运行时
 * 状态（正在拖谁、当前位移、待清理的定时器），散在组件里既难读，也难保证「启动点唯一、
 * 停止点唯一、卸载必停」；收进一个工厂后，状态随实例生灭。</p>
 *
 * <p><b>不变式</b>：本模块不持有模块级可变状态，也不 import 画布层 —— 画布实例一律通过
 * 调用方传入的 {@code getGraph()} 取用（未创建 / 已销毁时返回 null）。</p>
 */

import { hashString } from './deterministicLayout.js'

/**
 * 计算元素状态表（选中 / 悬停 / 搜索命中 / 弱化）。
 *
 * <p>纯函数：只读入当前可见集合与选中项，输出 {@code {元素ID: 状态名数组}}，
 * 由调用方原样交给 {@code graph.setElementState}。</p>
 *
 * @param {object} input 输入
 *
 * @param {Array} input.nodes 可见节点
 *
 * @param {Array} input.edges 可见边
 *
 * @param {string} input.selectedNodeId 选中节点 ID
 *
 * @param {string} input.selectedEdgeId 选中边 ID
 *
 * @param {string} input.hoverEdgeId 详情栏悬停的边 ID
 *
 * @param {Array<string>} input.highlightIds 搜索命中的节点 ID
 *
 * @returns {Object<string, Array<string>>} 元素 ID → 状态数组
 */
export function stateMapOf({ nodes = [], edges = [], selectedNodeId = '', selectedEdgeId = '', hoverEdgeId = '', highlightIds = [] }) {
  const selNodes = new Set()
  const selEdges = new Set()
  const center = selectedNodeId
  if (center) {
    selNodes.add(center)
    for (const e of edges) {
      if (e.source === center || e.target === center) {
        selEdges.add(e.id)
        selNodes.add(e.source)
        selNodes.add(e.target)
      }
    }
  }
  const highlight = new Set(highlightIds || [])
  const hasFocus = !!center
  const map = {}
  for (const n of nodes) {
    if (highlight.has(n.id)) map[n.id] = ['highlight']
    else if (!hasFocus) map[n.id] = []
    else map[n.id] = selNodes.has(n.id) ? ['selected'] : ['inactive']
  }
  for (const e of edges) {
    if (hasFocus) {
      if (e.id === selectedEdgeId) map[e.id] = ['selected']
      else if (e.id === hoverEdgeId) map[e.id] = ['active']
      else if (selEdges.has(e.id)) map[e.id] = ['active']
      else map[e.id] = ['inactive']
    } else if (e.id === selectedEdgeId) {
      map[e.id] = ['selected']
    } else if (e.id === hoverEdgeId) {
      map[e.id] = ['active']
    } else if (highlight.size && (highlight.has(e.source) || highlight.has(e.target))) {
      map[e.id] = ['highlight']
    } else {
      map[e.id] = []
    }
  }
  return map
}

/**
 * 牵引权重（按跳数）：1 跳明显跟动，2 跳轻微牵连，3 跳以外一律不动。
 *
 * <p>为什么不是「全图一起动」：用户的原话是「不要整体都剧烈晃动」。两跳正好覆盖
 * 「我碰的这个人 + 他的直接关系 + 关系的关系」——看得出的因果，又不会把整张图拖走。</p>
 */
const PULL_WEIGHT = [0, 0.46, 0.15]

/**
 * 各跳的时间常数（秒）：2 跳慢半拍，看起来是「被带着走」而不是整体平移；
 * 全部是<b>临界阻尼</b>（指数逼近，无过冲），所以松手不会出现果冻式回弹。
 */
const PULL_TAU = [0, 0.11, 0.17]

/**
 * 创建交互控制器（一个画布实例一份，状态全部落在闭包里）。
 *
 * @param {object} ctx 依赖
 *
 * @param {object} ctx.props 组件 props（只读；星海开关/位置表/边表/选中项都从这里读）
 *
 * @param {Function} ctx.getGraph 取当前 G6 实例（可能为 null 或已销毁）
 *
 * @returns {object} 交互方法集（状态切换、拖拽、闪烁、销毁）
 */
export function createTopologyInteractions({ props, getGraph }) {
  /** 牵引运行时状态 */
  const pull = {
    /** 是否正被指针拖着（true=拖拽中，false=松手归位中） */
    active: false,
    /** 被拖的星 ID（拖拽中由 G6 负责它的位置，本模块只读它的位移） */
    draggingId: '',
    /** 当前整体位移（世界坐标） */
    delta: { x: 0, y: 0 },
    /** id → { w, tau, home, x, y } */
    items: new Map(),
    raf: 0,
    last: 0,
    /** 上一帧的 translate 还没画完就不再叠（避免低帧率机器上请求堆积） */
    inflight: false
  }

  /** 闪烁定时器句柄（dispose 时统一清掉，避免卸载后回调打到已销毁的实例上） */
  const timers = new Set()

  /** 每个节点一个固定的时间常数抖动（同一个人每次被带动的手感一致） */
  function pullJitter(id) {
    return ((hashString(String(id)) % 1000) / 1000)
  }

  /**
   * 以 startId 为心，按 BFS 收集 1~2 跳邻居。
   *
   * @param {string} startId 起点
   *
   * @returns {Map<string, number>} id → 跳数（起点为 0）
   */
  function pullDepths(startId) {
    const adj = new Map()
    for (const e of props.edges) {
      if (!adj.has(e.source)) adj.set(e.source, [])
      if (!adj.has(e.target)) adj.set(e.target, [])
      adj.get(e.source).push(e.target)
      adj.get(e.target).push(e.source)
    }
    const depth = new Map([[startId, 0]])
    let frontier = [startId]
    for (let hop = 1; hop <= 2; hop++) {
      const next = []
      for (const id of frontier) {
        for (const nb of adj.get(id) || []) {
          if (depth.has(nb)) continue
          depth.set(nb, hop)
          next.push(nb)
        }
      }
      frontier = next
    }
    return depth
  }

  /**
   * 开始牵引：记录参与节点的主位（home）与当前位，启动缓动循环。
   *
   * @param {string} id 被拖的星
   */
  function beginPull(id) {
    const graph = getGraph()
    if (!props.sky || !graph || graph.destroyed || !id) return
    const homes = props.positions || {}
    if (!homes[id]) return
    const depth = pullDepths(id)
    pull.items.clear()
    for (const [nid, hop] of depth) {
      const home = homes[nid]
      if (!home) continue
      let cur = null
      // 元素可能已被筛掉 / 还没画出来：读不到位就保持 null，由下面的兜底回主位
      try { cur = graph.getElementPosition(nid) } catch { /* 保持 null */ }
      const x = Array.isArray(cur) ? Number(cur[0]) : Number(cur?.x)
      const y = Array.isArray(cur) ? Number(cur[1]) : Number(cur?.y)
      pull.items.set(nid, {
        w: PULL_WEIGHT[hop] || 0,
        tau: PULL_TAU[hop] * (0.84 + 0.32 * pullJitter(nid)),
        home: { x: home.x, y: home.y },
        x: Number.isFinite(x) ? x : home.x,
        y: Number.isFinite(y) ? y : home.y
      })
    }
    pull.active = true
    pull.draggingId = id
    pull.delta.x = 0
    pull.delta.y = 0
    pull.last = 0
    startPullLoop()
  }

  /** 启动缓动循环（已在跑则不重复排帧） */
  function startPullLoop() {
    if (pull.raf) return
    pull.raf = window.requestAnimationFrame(stepPull)
  }

  /**
   * 缓动循环：把每颗星推向「主位 + 权重 × 位移」。
   *
   * <p>用指数逼近而不是弹簧：弹簧在临界阻尼附近仍有可见过冲，用户明确说过不要果冻感；
   * 指数逼近单调收敛，松手后就是干脆地滑回去。</p>
   *
   * @param {number} ts 帧时间戳
   */
  function stepPull(ts) {
    const graph = getGraph()
    pull.raf = 0
    if (!props.sky || !graph || graph.destroyed) {
      resetPull(false)
      return
    }
    const dt = pull.last ? Math.min(0.05, Math.max(0.008, (ts - pull.last) / 1000)) : 0.016
    pull.last = ts

    // 拖拽中：被拖的那颗由 G6 的 drag-element 挪，这里只读它的位移（不覆盖它）
    if (pull.active && pull.draggingId) {
      const it = pull.items.get(pull.draggingId)
      // 筛选/删除可能让被拖的星在循环跑到一半时消失：读不到就当作松手，交给归位逻辑
      let cur = null
      try { cur = graph.getElementPosition(pull.draggingId) } catch { /* 保持 null */ }
      if (it && Array.isArray(cur)) {
        it.x = Number(cur[0])
        it.y = Number(cur[1])
        pull.delta.x = it.x - it.home.x
        pull.delta.y = it.y - it.home.y
      } else {
        pull.active = false
        pull.delta.x = 0
        pull.delta.y = 0
      }
    }

    const moved = {}
    let pending = false
    for (const [id, it] of pull.items) {
      const tx = it.home.x + it.w * pull.delta.x
      const ty = it.home.y + it.w * pull.delta.y
      const k = 1 - Math.exp(-dt / Math.max(0.02, it.tau))
      it.x += (tx - it.x) * k
      it.y += (ty - it.y) * k
      if (Math.abs(tx - it.x) > 0.1 || Math.abs(ty - it.y) > 0.1) {
        pending = true
      } else {
        it.x = tx
        it.y = ty
      }
      // 拖拽期间跳过被拖的那颗（G6 正在管它），松手后才由这里把它送回主位
      if (!(pull.active && id === pull.draggingId)) moved[id] = [it.x, it.y]
    }

    if (Object.keys(moved).length && !pull.inflight) {
      pull.inflight = true
      // ⚠ G6 v5 的位置是 [x, y] 数组（传对象会在 translateNodeTo 里解构失败）
      // catch 兜住「元素已被筛掉」这类瞬时错误，否则一帧失败会让整个循环停摆
      graph.translateElementTo(moved, false)
        .catch(() => {})
        .finally(() => { pull.inflight = false })
    }

    if (pull.active || pending) startPullLoop()
    else resetPull(true)
  }

  /**
   * 结束牵引并把所有星送回主位。
   *
   * @param {boolean} snap 是否立刻回到主位（销毁/切换布局时用）
   */
  function resetPull(snap) {
    if (pull.raf) {
      window.cancelAnimationFrame(pull.raf)
      pull.raf = 0
    }
    pull.active = false
    pull.draggingId = ''
    pull.delta.x = 0
    pull.delta.y = 0
    pull.last = 0
    const graph = getGraph()
    if (snap && graph && !graph.destroyed) {
      const homes = {}
      for (const [id, it] of pull.items) homes[id] = [it.home.x, it.home.y]
      if (Object.keys(homes).length) graph.translateElementTo(homes, false).catch(() => {})
    }
    pull.items.clear()
  }

  /** 拖拽开始（G6 的 drag-element 已经在移动节点，这里只做登记） */
  function onPullStart(ev) {
    if (!props.sky) return
    const id = String(ev?.target?.id || '')
    if (id) beginPull(id)
  }

  /** 拖拽结束：位移归零 → 循环把整团星滑回主位 */
  function onPullEnd() {
    if (!props.sky) return
    if (!pull.active) return
    pull.active = false
    pull.delta.x = 0
    pull.delta.y = 0
    startPullLoop()
  }

  /**
   * 应用选中/搜索高亮状态。
   *
   * @returns {Promise<void>} 完成
   */
  async function applyStates() {
    const graph = getGraph()
    if (!graph || graph.destroyed) return
    await graph.setElementState(stateMapOf({
      nodes: props.nodes,
      edges: props.edges,
      selectedNodeId: props.selectedNodeId,
      selectedEdgeId: props.selectedEdgeId,
      hoverEdgeId: props.hoverEdgeId,
      highlightIds: props.highlightIds
    }), false)
  }

  /**
   * 闪烁若干条边（实时关系事件到达时的视觉提示）。
   *
   * @param {Array<string>} edgeIds 边 ID
   *
   * @param {number} [duration] 闪烁时长（ms）
   *
   * @returns {Promise<void>} 完成
   */
  async function flashEdges(edgeIds, duration = 1800) {
    const graph = getGraph()
    if (!graph || graph.destroyed) return
    const ids = (edgeIds || []).filter(Boolean)
    if (!ids.length) return
    const map = {}
    ids.forEach(id => { map[id] = ['pulse'] })
    await graph.setElementState(map, false)
    const timer = window.setTimeout(() => {
      timers.delete(timer)
      void applyStates()
    }, duration)
    timers.add(timer)
  }

  /** 停止一切动效与定时器（卸载时调用一次；之后本控制器不再产生任何回调） */
  function dispose() {
    resetPull(false)
    for (const timer of timers) window.clearTimeout(timer)
    timers.clear()
  }

  return { applyStates, flashEdges, onPullStart, onPullEnd, resetPull, dispose }
}
