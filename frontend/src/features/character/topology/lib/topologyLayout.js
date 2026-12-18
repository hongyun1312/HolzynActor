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
 * 关系画布的几何与视野层 —— 安全区、包围盒、缩放/适配视野、圈子外框几何。
 *
 * <p>G6 的相机口径（px = (world + position) × zoom、translateBy 收屏幕像素）与「浮层之外
 * 的安全区」是本组件最容易算错的两处，散落在交互代码里时每次调浮层都要重新推一遍；
 * 集中到这里后只剩纯计算 + 一次相机指令。</p>
 *
 * <p>不变式：不持有模块级可变状态，画布实例经 {@code getGraph()} 传入。</p>
 */

import { nodeSizeOf } from './relationPalette.js'
import { CANVAS_FONT } from '../../../../shared/canvasFont.js'

/**
 * 世界坐标 → 舞台内像素坐标。
 *
 * <p>⚠ G6 v5 的相机是「位置 + 缩放」两个量，且 <b>getPosition 返回的是"世界单位"位移</b>，
 * 真正的屏幕映射是 {@code px = (world + position) × zoom}（不是 {@code world × zoom + position}）。
 * 这一点在源码里看不出来，只能靠 viewportByCanvas([0,0]) 反推：
 * position=[514,489]、zoom=0.6697 时 viewportByCanvas([0,0])=[344.19,327.41]=position×zoom。
 * 按错的口径算「重新居中」会偏出上百像素，表现为"切到力导后整张图跑到画布外"（实测就是这个 bug）。
 * 注意：{@code graph.translateBy(dx, dy)} 的入参是<b>屏幕像素</b>（它会自己除以 zoom 写回 position），
 * 所以「算位移」与「下指令」两处单位不同，不要混用。</p>
 *
 * @param {{x:number,y:number}} world 世界坐标
 *
 * @param {number} zoom 缩放
 *
 * @param {Array<number>} pos getPosition() 结果
 *
 * @returns {Array<number>} [px, py] 舞台内像素坐标
 */
export function worldToStage(world, zoom, pos) {
  return [(world.x + pos[0]) * zoom, (world.y + pos[1]) * zoom]
}

/**
 * 创建几何/视野控制器（一个画布实例一份）。
 *
 * @param {object} ctx 依赖
 *
 * @param {object} ctx.props 组件 props（只读）
 *
 * @param {object} ctx.stageRef 舞台容器 ref
 *
 * @param {Function} ctx.getGraph 取当前 G6 实例（可能为 null 或已销毁）
 *
 * @returns {object} 视野方法集
 */
export function createTopologyLayout({ props, stageRef, getGraph }) {
  /**
   * 浮层之外的安全区（舞台内像素坐标）。
   *
   * <p>左侧额外做了一次收口：图例展开时是一条宽面板，但内嵌（tab）变体的画布只有 400 多像素宽，
   * 直接让开整块面板会把图挤成一个点。所以规则是「让位，但必须给内容留下至少 320px」——
   * 一开始写成「最多让出画布宽度的 34%」，结果 828px 的画布只让 281px，图例右边 85px 里的人
   * 照样压在面板下面（验收脚本的「浮层不压住任何人」断言抓到就是这条）。</p>
   *
   * @returns {{x0:number,y0:number,x1:number,y1:number}} 安全区矩形
   */
  function safeArea() {
    const w = stageRef.value ? stageRef.value.clientWidth : 0
    const h = stageRef.value ? stageRef.value.clientHeight : 0
    const ins = props.insets || {}
    const left = Math.min(ins.left || 0, Math.max(0, w - 320))
    return { x0: left, y0: ins.top || 0, x1: w - (ins.right || 0), y1: h - (ins.bottom || 0) }
  }

  /**
   * 一组节点的外接尺寸（世界坐标）：节点圆 + 下方姓名标签 + 圈子外框留白的估算。
   *
   * <p>为什么不直接用 G6 的 getElementRenderBounds：那要等元素渲染完成才准，
   * 而"该缩到多大"必须在缩放前就知道。这里用与渲染同源的尺寸口径（nodeSizeOf）
   * 加标签宽度估算，代价是略有保守（名字长时多留一点），收益是自适应稳定、不抖动。</p>
   *
   * @param {Array} list 节点列表
   *
   * @returns {{minX:number,minY:number,maxX:number,maxY:number}|null} 包围盒
   */
  function extentOf(list) {
    let minX = Infinity
    let minY = Infinity
    let maxX = -Infinity
    let maxY = -Infinity
    for (const n of list) {
      const p = props.positions[n.id]
      if (!p) continue
      const size = nodeSizeOf(n, props.degree[n.id] || 0)
      const halfW = Math.max(size / 2, Math.min(76, String(n.name || '').length * 6.2)) + 20
      const halfH = size / 2 + 15 + 20
      minX = Math.min(minX, p.x - halfW)
      maxX = Math.max(maxX, p.x + halfW)
      minY = Math.min(minY, p.y - halfH)
      maxY = Math.max(maxY, p.y + halfH)
    }
    if (!Number.isFinite(minX)) return null
    return { minX, minY, maxX, maxY }
  }

  /**
   * 当前可见内容的包围盒。
   *
   * @returns {{minX:number,minY:number,maxX:number,maxY:number}|null} 包围盒
   */
  function contentExtent() {
    return extentOf(props.nodes)
  }

  /**
   * 「某人 + 一跳邻居」的包围盒（聚焦用：只看这个人，会把他身边的处境也一起框进来）。
   *
   * @param {string} id 节点 ID
   *
   * @returns {{minX:number,minY:number,maxX:number,maxY:number}|null} 包围盒
   */
  function egoExtent(id) {
    const ego = new Set([id])
    for (const e of props.edges) {
      if (e.source === id) ego.add(e.target)
      else if (e.target === id) ego.add(e.source)
    }
    return extentOf(props.nodes.filter((n) => ego.has(n.id))) || extentOf(props.nodes.filter((n) => n.id === id))
  }

  /**
   * 把某个包围盒的中心移到安全区中心（不改缩放）。
   *
   * <p>用途：① 图例/小地图展开收起后画布可用区域变了，但用户当前的缩放不该被打断——
   * 大厂图谱里「面板一动图就跳回全图」是很烦人的一类交互；② 聚焦某人时先算包围盒再居中。</p>
   *
   * @param {object} bb 包围盒（世界坐标）
   *
   * @param {boolean} [animate] 是否带动画
   *
   * @returns {Promise<void>} 完成
   */
  async function recenterExtent(bb, animate = true) {
    const graph = getGraph()
    if (!graph || graph.destroyed || !stageRef.value || !bb) return
    const zoom = graph.getZoom()
    const pos = graph.getPosition()
    const center = { x: (bb.minX + bb.maxX) / 2, y: (bb.minY + bb.maxY) / 2 }
    const [contentX, contentY] = worldToStage(center, zoom, pos)
    const area = safeArea()
    const safeX = (area.x0 + area.x1) / 2
    const safeY = (area.y0 + area.y1) / 2
    // translateBy 的入参是「屏幕像素」（实测 translateBy([100,0]) 让 getPosition 增了 100/zoom，
    // 而世界原点在视口里正好右移 100px），所以这里直接用屏幕位移，不要再除以 zoom。
    const dx = safeX - contentX
    const dy = safeY - contentY
    if (Math.abs(dx) > 1.5 || Math.abs(dy) > 1.5) {
      await graph.translateBy([dx, dy], animate ? { duration: 240 } : false)
    }
  }

  /**
   * 把某个包围盒适配进「浮层之外的安全区」（缩放 + 居中一次算完）。
   *
   * @param {object} bb 包围盒（世界坐标）
   *
   * @param {object} [opts] 选项
   *
   * @param {boolean} [opts.animate] 是否动画
   *
   * @param {number} [opts.maxZoom] 缩放上限（聚焦时用：别把全图上下文缩没）
   *
   * @returns {Promise<void>} 完成
   */
  async function fitExtent(bb, opts = {}) {
    const graph = getGraph()
    if (!graph || graph.destroyed || !stageRef.value || !bb) return
    const area = safeArea()
    const availW = Math.max(120, area.x1 - area.x0)
    const availH = Math.max(120, area.y1 - area.y0)
    const range = graph.getZoomRange() || [0.12, 3.5]
    const spanX = Math.max(1, bb.maxX - bb.minX)
    const spanY = Math.max(1, bb.maxY - bb.minY)
    let target = Math.min(availW / spanX, availH / spanY)
    if (opts.maxZoom) target = Math.min(target, opts.maxZoom)
    // 最小缩放下限：opts.minZoom 显式给出（fitAll 传 0 表示不限制）时优先，否则用 prop
    const minZ = opts.minZoom != null ? opts.minZoom : props.minFitZoom
    if (minZ) target = Math.max(target, minZ)
    const scale = Math.min(range[1], Math.max(range[0], target))
    const timing = opts.animate ? { duration: 260 } : false
    await graph.zoomTo(scale, timing)
    await recenterExtent(bb, opts.animate)
  }

  /**
   * 自适应视野：把内容缩放到「浮层之外的安全区」里并居中。
   *
   * <p>只调用 G6 的 fitView 会有两个问题：① 它按整块画布留白，图会正好居中在画布正中，
   * 而四周恰好是工具条/图例/小地图/状态条（节点藏在面板下面）；② 它不认浮层，
   * 浮层一变就得整体重算。这里自己按 insets 算目标缩放与目标中心，浮层开合只影响边长。</p>
   *
   * @param {boolean} [animate] 是否带动画
   *
   * @param {object} [opts] 附加选项（透传给 fitExtent：minZoom/maxZoom 等）
   *
   * @returns {Promise<void>} 完成
   */
  async function fitView(animate = true, opts = {}) {
    await fitExtent(contentExtent(), { animate, ...opts })
  }

  /**
   * 自适应视野——「回到全图」：显式忽略最小缩放下限，把全部内容装进安全区。
   *
   * <p>与 fitView 的区别：fitView 在 minFitZoom 配置下会至少放大到该倍数（默认视图更清晰），
   * 但用户点了「自适应视野（回到全图）」（工具栏按钮 / 键盘 f）时语义是「看全」，
   * 此时不能再受下限约束，否则永远看不到全图。</p>
   *
   * @param {boolean} [animate] 是否带动画
   *
   * @returns {Promise<void>} 完成
   */
  async function fitAll(animate = true) {
    await fitExtent(contentExtent(), { animate, minZoom: 0 })
  }

  /**
   * 只按浮层安全边距重新居中（不改缩放）。
   *
   * @param {boolean} [animate] 是否带动画
   *
   * @returns {Promise<void>} 完成
   */
  async function recenterToSafeArea(animate = true) {
    await recenterExtent(contentExtent(), animate)
  }

  /**
   * 容器尺寸变化时：只有内容装不下才重新适配（否则会打断用户当前的缩放/平移）
   *
   * @returns {Promise<void>} 完成
   */
  async function fitViewIfOverflow() {
    const graph = getGraph()
    if (!graph || graph.destroyed || !stageRef.value) return
    const bb = contentExtent()
    if (!bb) return
    const z = graph.getZoom()
    const area = safeArea()
    const availW = area.x1 - area.x0
    const availH = area.y1 - area.y0
    if ((bb.maxX - bb.minX) * z > availW || (bb.maxY - bb.minY) * z > availH) {
      await fitView(false)
    }
  }

  /**
   * 缩放到指定倍数。
   *
   * @param {number} zoom 倍数
   *
   * @returns {Promise<void>} 完成
   */
  async function zoomTo(zoom) {
    const graph = getGraph()
    if (!graph || graph.destroyed) return
    await graph.zoomTo(zoom, { duration: 180 })
  }

  /**
   * 在当前倍数上按比例缩放。
   *
   * @param {number} ratio 比例
   *
   * @returns {Promise<void>} 完成
   */
  async function zoomBy(ratio) {
    const graph = getGraph()
    if (!graph || graph.destroyed) return
    await graph.zoomBy(ratio, { duration: 160 })
  }

  /** 当前缩放倍数 */
  function getZoom() {
    const graph = getGraph()
    return graph && !graph.destroyed ? graph.getZoom() : 1
  }

  /**
   * 聚焦某个角色：把他和「一跳邻居」一起框进安全区，并平滑过渡。
   *
   * <p>为什么不用 G6 的 focusElement：它会把缩放直接拉到 1（或指定 zoom），
   * 对一个 0.67 倍的全景来说等于「一按定位，村里其他人全出画」——用户刚建立的空间记忆被抹掉。
   * 这里改成「聚焦 ego 邻域 + 缩放置顶 1 倍」：看得清这个人，也看得见他身边的人。</p>
   *
   * @param {string} id 节点 ID
   *
   * @param {object} [opts] 选项
   *
   * @param {number} [opts.maxZoom] 缩放上限（默认 1=原始大小；超过 1 会让村里其他人整片出画）
   *
   * @returns {Promise<void>} 完成
   */
  async function focusNode(id, opts = {}) {
    const graph = getGraph()
    if (!graph || graph.destroyed || !id) return
    await fitExtent(egoExtent(id), { animate: true, maxZoom: opts.maxZoom || 1 })
  }

  /**
   * 画布尺寸与容器同步
   */
  function syncSize() {
    const graph = getGraph()
    if (!graph || graph.destroyed || !stageRef.value) return
    const w = stageRef.value.clientWidth
    const h = stageRef.value.clientHeight
    if (w < 20 || h < 20) return
    graph.setSize(w, h)
  }

  /**
   * 圈子外框插件配置（key=hull-<圈子 ID>）。
   *
   * <p>外框几何来自 buildCanvasData 给出的圈子成员（只含真正有位置的人），
   * 这里只负责把它翻译成 G6 hull 插件；配色走主题包，深浅模式自动跟随。</p>
   *
   * @param {Array} hulls buildCanvasData 输出的圈子外框
   *
   * @returns {Array} 插件配置数组
   */
  function hullPlugins(hulls) {
    return hulls.map((h) => ({
      type: 'hull',
      key: `hull-${h.id}`,
      members: h.members,
      padding: 14,
      corner: 'smooth',
      concavity: Infinity,
      // ⚠ 关键：$layer=background 让外框画在节点之下（Hull 默认 appendChild 到 main 层会盖住节点）
      $layer: 'background',
      fill: props.theme.hullFill(h.color),
      stroke: props.theme.hullStroke(h.color),
      lineWidth: 1.8,
      lineDash: [7, 5],
      label: true,
      labelText: `${h.label}${h.typeLabel ? ' · ' + h.typeLabel : ''}（${h.size}）`,
      labelPlacement: 'top',
      // 中文标签不跟随外框曲线旋转（默认 closeToPath+autoRotate 会把"往来商帮"拧成斜的，很难读）
      labelCloseToPath: false,
      labelAutoRotate: false,
      labelFill: props.theme.hullLabelFill,
      labelFontSize: CANVAS_FONT.caption,
      labelFontWeight: 600,
      labelBackground: true,
      labelBackgroundFill: props.theme.hullLabelBg,
      labelBackgroundRadius: 6,
      labelPadding: [2, 6],
      labelOffsetY: -4,
      zIndex: 0
    }))
  }

  return {
    safeArea,
    contentExtent,
    egoExtent,
    fitExtent,
    fitView,
    fitAll,
    recenterExtent,
    recenterToSafeArea,
    fitViewIfOverflow,
    zoomTo,
    zoomBy,
    getZoom,
    focusNode,
    syncSize,
    hullPlugins
  }
}
