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
 * 关系画布的 G6 装配层 —— 实例创建/销毁、插件装配、事件绑定、选项与数据同步。
 *
 * <p>G6 实例是一份重资源（canvas + 插件 + 行为），创建顺序与销毁时机一旦和响应式代码搅在
 * 一起，就会出现「插件延迟回调打到已销毁实例」这类只在现场复现的问题；收进工厂后，一个组件
 * 只对应一个实例，创建点与销毁点各只有一处。指纹与 LOD 档位都在闭包里，实例只经
 * {@code getGraph()} 外泄。</p>
 */

import { Graph } from '@antv/g6'
import {
  createNodeStyle,
  createEdgeStyle,
  nodeStateStyles,
  edgeStateStyles,
  shouldShowAllEdgeLabels,
  labelSetOf,
  tooltipOf
} from './g6Adapter.js'

/**
 * 创建画布控制器（一个组件实例一份）。
 *
 * @param {object} ctx 依赖：props（只读）、emit、stageRef、minimapRef、
 * layout（几何/视野控制器）、interactions（交互控制器）、scheduleSky（星海底图合并重绘）
 * @returns {object} 画布方法集
 */
export function createTopologyGraph({ props, emit, stageRef, minimapRef, layout, interactions, scheduleSky }) {
  let graph = null
  /** 已渲染的节点 ID 指纹（判断「集合是否变化」以决定重建还是位移动画） */
  let nodeSig = ''
  /** 已应用的插件指纹（避免每次重绘都重建插件导致小地图闪烁） */
  let pluginSig = ''

  /** 当前是否处于「缩得很小」的视野（LOD 依据） */
  let zoomedOut = false

  /**
   * 常显标签的节点集合（LOD）。
   *
   * @returns {Set<string>} 节点 ID 集合
   */
  function currentLabelSet() {
    return labelSetOf({ nodes: props.nodes, degree: props.degree, zoomOut: zoomedOut })
  }

  /**
   * 关系文字是否常显。
   *
   * @returns {boolean} 是否全显
   */
  function showAllEdgeLabels() {
    return shouldShowAllEdgeLabels({ mode: props.showEdgeLabels, edgeCount: props.edges.length })
  }

  /** 节点样式函数（每次重建/选项变化都重新生成：内部闭包持有当前 LOD 判定） */
  function nodeStyleFn() {
    const labelSet = currentLabelSet()
    return createNodeStyle({
      theme: props.theme,
      degree: props.degree,
      visibleLabel: (id) => labelSet.has(id),
      sky: props.sky
    })
  }

  /** 边样式函数 */
  function edgeStyleFn() {
    const all = showAllEdgeLabels()
    return createEdgeStyle({
      theme: props.theme,
      showLabel: () => all,
      sky: props.sky
    })
  }

  /** 节点选项（type + 样式回调 + 状态样式；setNode 是整体替换，必须每次给全） */
  function nodeOptions() {
    return {
      type: 'circle',
      style: nodeStyleFn(),
      state: nodeStateStyles(props.theme, props.sky)
    }
  }

  /** 边选项 */
  function edgeOptions() {
    return {
      type: 'line',
      style: edgeStyleFn(),
      state: edgeStateStyles(props.theme, props.sky)
    }
  }

  /** 稳定插件（小地图/网格/提示）——只有配置真变了才重建 */
  function basePlugins() {
    const list = [
      {
        type: 'tooltip',
        key: 'tip',
        trigger: 'hover',
        // ⚠ 覆盖 @antv/component 硬编码的 tooltip 浅色样式（背景 rgba(255,255,255,0.96)、
        // 深色文字 rgba(0,0,0,0.65)、Roboto 字体），它们不随深浅主题变化 → 深色模式下卡片仍是浅色。
        // 改用主题令牌 + CSS 变量：内联样式的 var() 会在主题切换时实时重新求值，深浅自动适配。
        // 注意属性名必须是 kebab-case：applyStyleSheet 用 cssText 拼接，camelCase 会被浏览器忽略。
        style: {
          '.tooltip': {
            background: 'var(--bg-layer-1)',
            color: 'var(--text-primary)',
            'box-shadow': 'var(--shadow-lv2)',
            border: '1px solid var(--border-light)',
            'border-radius': 'var(--radius-md)',
            padding: '10px 12px',
            'font-family': 'inherit'
          }
        },
        getContent: (ev) => {
          const id = String(ev?.target?.id || '')
          const datum = id ? graph?.getElementData(id) : null
          if (!datum) return ''
          const kind = id.startsWith('e:') ? 'edge' : 'node'
          return tooltipOf({ datum, kind })
        }
      }
    ]
    if (props.showGrid) {
      list.push({
        type: 'grid-line',
        key: 'grid',
        size: 30,
        stroke: props.theme.gridStroke,
        border: false,
        follow: true,
        zIndex: -2
      })
    }
    if (props.showMinimap && minimapRef.value) {
      list.push({
        type: 'minimap',
        key: 'minimap',
        container: minimapRef.value,
        size: [162, 108],
        padding: 5,
        shape: 'key',
        // 边不画进小地图（小地图的用途是「我在哪」，不是看关系细节）
        filter: (id, elementType) => elementType === 'node'
      })
    }
    return list
  }

  /** 全部插件（稳定插件 + 圈子外框；外框几何由布局层按圈子的成员与配色给出） */
  function allPlugins(hulls) {
    return [...basePlugins(), ...(props.showHulls ? layout.hullPlugins(hulls) : [])]
  }

  /** 插件指纹（变了才 setPlugins，避免小地图无谓重建） */
  function pluginSignature(hulls) {
    if (!props.showHulls) return `nohull|${props.showMinimap}|${props.showGrid}`
    return (
      `${props.showMinimap}|${props.showGrid}|` +
      hulls.map((h) => `${h.id}:${h.members.join(',')}:${h.label}`).join(';')
    )
  }

  /** 节点集合指纹（顺序无关） */
  function signatureOf(list) {
    return list
      .map((n) => String(n.id))
      .sort()
      .join('|')
  }

  /**
   * Mute the minimap redraw once its graph is gone.
   *
   * G6 5.1.1 debounces the minimap redraw by 128 ms and that debounce has no cancel, so a graph
   * destroyed inside the window still runs the callback against a cleared context and throws
   * "Cannot read properties of undefined (reading 'getData')" - once per topology visit, because the
   * theme watcher rebuilds the instance right after the first render. The guard makes the late
   * callback a no-op and leaves the live path untouched.
   *
   * @param {Graph} g graph instance that owns the plugins
   */
  function guardMinimap(g) {
    const minimap = g.getPluginInstance?.('minimap')
    if (!minimap) return
    for (const name of ['renderMinimap', 'renderMask']) {
      const original = minimap[name]?.bind(minimap)
      if (original)
        minimap[name] = () => {
          if (g && !g.destroyed) original()
        }
    }
  }

  /**
   * 绑定交互事件（统一转成工作台语义：选中谁 / 右键谁 / 点了空白）。
   *
   * @param {Graph} g 画布实例
   */
  function bindEvents(g) {
    g.on('node:click', (ev) => emit('node-click', String(ev?.target?.id || ''), ev))
    g.on('edge:click', (ev) => emit('edge-click', String(ev?.target?.id || ''), ev))
    g.on('canvas:click', () => emit('blank-click'))
    g.on('node:dblclick', (ev) => emit('node-dblclick', String(ev?.target?.id || ''), ev))
    g.on('node:contextmenu', (ev) => {
      ev?.preventDefault?.()
      emit('node-menu', String(ev?.target?.id || ''), ev)
    })
    g.on('edge:contextmenu', (ev) => {
      ev?.preventDefault?.()
      emit('edge-menu', String(ev?.target?.id || ''), ev)
    })
    g.on('canvas:contextmenu', (ev) => {
      ev?.preventDefault?.()
      emit('blank-menu', ev)
    })
    g.on('viewport:change', () => {
      const z = g.getZoom()
      const out = z < 0.55
      if (out !== zoomedOut) {
        zoomedOut = out
        // 视野档位变化才重算 LOD 标签（避免每次平移都重排标签）
        void applyStyleOptions()
      }
      // 星海：星云团跟着相机走（合并到下一帧，平移时不会每个事件都重画一次）
      if (props.sky) scheduleSky()
      emit('viewport-change', { zoom: z, position: g.getPosition() })
    })
    // 星海牵引：drag-element 负责挪被拖的那颗，这里只登记「谁被拖了/拖完松手了」。
    // ⚠ 必须无条件注册：画布实例只在主题变化时重建，若按「当前是否星海」决定注册，
    // 从别的布局切到星海（例如角色页 Tab 默认圈子分区）后就没有牵引，只有节点自己在动。
    // 两个回调内部都按 props.sky 提前返回，非星海档不会有任何副作用。
    g.on('node:dragstart', interactions.onPullStart)
    g.on('node:dragend', interactions.onPullEnd)
  }

  /**
   * 创建画布实例（DOM 就绪后、首次渲染前调用；同时完成插件/节点指纹记账）。
   *
   * @param {object} data buildCanvasData 输出
   *
   * @returns {Promise<boolean>} 是否创建成功（容器太小则放弃，下次同步再试）
   */
  async function createGraph(data) {
    const el = stageRef.value
    if (!el) return false
    const width = el.clientWidth || 800
    const height = el.clientHeight || 520
    if (width < 20 || height < 20) return false

    graph = new Graph({
      container: el,
      width,
      height,
      // 位置完全由我们提供（确定性布局），因此不配置 layout —— 见 lib/deterministicLayout.js
      data: { nodes: data.nodes, edges: data.edges },
      node: nodeOptions(),
      edge: edgeOptions(),
      behaviors: [
        'drag-canvas',
        'zoom-canvas',
        // 自由拖动：星海档必开（拖一颗星带动邻居），其余档跟随「显示选项」的开关。
        // ⚠ 用 enable 谓词而不是在 behaviors 数组里增删：增删会重建整个画布实例，
        // 切布局时既掉帧，又会让 G6 插件的延迟回调（小地图的 renderMinimap）打到
        // 已销毁的实例上抛 "Cannot read properties of undefined (reading 'getData')"。
        { type: 'drag-element', enable: () => props.sky || props.draggable },
        { type: 'hover-activate', degree: 1, state: 'active', inactiveState: 'inactive' }
      ],
      plugins: allPlugins(data.hulls),
      theme: props.theme.isDark ? 'dark' : 'light',
      // 背景交给 CSS（fullbleed 时与外壳同色，画布不再是一个"白框"）
      background: 'transparent',
      padding: 56,
      zoomRange: [0.12, 3.5],
      autoResize: false,
      animation: false
    })
    bindEvents(graph)
    guardMinimap(graph)
    pluginSig = pluginSignature(data.hulls)
    await graph.render()
    nodeSig = signatureOf(data.nodes)
    return true
  }

  /**
   * 应用节点/边样式选项（不重跑数据、不重置视口）。
   *
   * <p>用于：LOD 档位变化、关系文字档位切换——只重绘元素，位置与视口保持不动。</p>
   *
   * @returns {Promise<void>} 完成
   */
  async function applyStyleOptions() {
    if (!graph || graph.destroyed) return
    graph.setNode(nodeOptions())
    graph.setEdge(edgeOptions())
    await graph.draw()
    await interactions.applyStates()
  }

  /**
   * 完整重建数据（节点集合或主题变化时）。
   *
   * @param {object} data buildCanvasData 输出
   *
   * @param {object} [opts] 选项
   *
   * @param {boolean} [opts.fit] 渲染后是否自适应视野
   *
   * @returns {Promise<void>} 完成
   */
  async function rebuildData(data, opts = {}) {
    if (!graph || graph.destroyed) return
    graph.setData({ nodes: data.nodes, edges: data.edges })
    await graph.render()
    nodeSig = signatureOf(data.nodes)
    if (opts.fit) await layout.fitView(true)
    await interactions.applyStates()
  }

  /**
   * 同步一帧数据（实例已存在时）：插件 → 重建/位移 → 样式 → 视野。
   *
   * <p>⚠ 插件必须先于任何 render 同步：圈子外框的成员列表若还停留在上一轮的可见集合上，
   * 它会在 AFTER_RENDER 里对已被筛掉的节点调用 getNodeData → graphlib 抛
   * "Node not found for id"。先换插件再渲染，外框成员与画面永远一致。</p>
   *
   * @param {object} data buildCanvasData 输出
   *
   * @param {object} [opts] 选项（animate：位置变化是否走位移动画）
   *
   * @returns {Promise<void>} 完成
   */
  async function applyData(data, opts = {}) {
    if (!graph || graph.destroyed) return
    // 尺寸变化（外壳折叠/展开、窗口缩放）
    layout.syncSize()

    const sig = signatureOf(data.nodes)
    const sigChanged = sig !== nodeSig
    const pluginChanged = pluginSignature(data.hulls) !== pluginSig

    if (pluginChanged) {
      graph.setPlugins(allPlugins(data.hulls))
      // setPlugins builds fresh plugin instances, so the late-callback guard has to be reapplied
      guardMinimap(graph)
      pluginSig = pluginSignature(data.hulls)
    }

    if (sigChanged) {
      // 节点集合变了（筛选/ego/圈子收窄）：重画后按安全区整体适配——
      // 筛完只剩一个圈子却还停在原来那张全图的视野里，是图谱产品最常见的"点了没反应"观感
      await rebuildData(data, { fit: true })
    } else {
      // 节点集合没变：只更新边与样式（保留用户当前视野，不打断观察）
      graph.setData({ nodes: data.nodes, edges: data.edges })
      if (opts.animate) {
        // ⚠ G6 v5 的 Point 类型是 [x, y] 数组（不是 {x,y} 对象）：传对象会在
        // translateNodeTo 里解构失败并抛 "position is not iterable"，动画与后续同步一起中断。
        const moved = {}
        for (const n of data.nodes) {
          const p = props.positions[n.id]
          if (p) moved[n.id] = [p.x, p.y]
        }
        await graph.translateElementTo(moved, true)
      }
      // ⚠ 样式选项必须在位移动画**之后**再设：setNode/setEdge 内部走 model.refreshData()，
      // 把全部元素标成「已更新」，而 translateElementTo 的绘制阶段是 stage='translate'
      // （只认 x/y/z，样式一律忽略）。先设样式的话这批更新会被位移动画消费掉，
      // 等到 draw() 时变更已空 —— 实测表现就是「切到下一档后节点还是上一档的样式」。
      // translateElementTo 会等动画结束才 resolve，所以这里设样式不会打断滑动过渡。
      graph.setEdge(edgeOptions())
      graph.setNode(nodeOptions())
      await graph.draw()
      // 新装的圈子外框要等一次完整渲染才会画出来（AFTER_RENDER）
      if (pluginChanged) await graph.render()
      // 位置变了（换布局）：节点滑到位后再把视野适配到安全区，形成"整体滑过去"的过渡
      if (opts.animate) await layout.fitView(true)
    }
  }

  /** 是否已有可用的画布实例 */
  function isAlive() {
    return !!graph && !graph.destroyed
  }

  /** 当前画布实例（未创建时返回 null） */
  function getGraph() {
    return graph
  }

  /**
   * 画布截图（DataURL）。
   *
   * @param {string} mode 'overall'（整张图，忽略视口）| 'viewport'（当前视口）
   *
   * @returns {Promise<string>} DataURL（失败返回空串）
   */
  async function snapshot(mode) {
    if (!graph || graph.destroyed) return ''
    try {
      return await graph.toDataURL({ mode, type: 'image/png' })
    } catch {
      return ''
    }
  }

  /** 销毁画布实例（卸载/主题切换时调用；重复调用无副作用） */
  function destroy() {
    if (graph) {
      try {
        graph.destroy()
      } catch {
        /* 忽略销毁异常 */
      }
      graph = null
    }
    nodeSig = ''
    pluginSig = ''
  }

  return { isAlive, getGraph, createGraph, applyData, destroy, snapshot }
}
