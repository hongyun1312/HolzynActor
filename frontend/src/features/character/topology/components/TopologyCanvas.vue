<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0

  TopologyCanvas：关系工作台的画布层（AntV G6 v5）。

  为什么把它单列成组件（而不是继续写在 RelationTopology.vue 里）：
    画布层只关心「怎么把给定的图数据和位置画出来、以及把交互事件抛出去」——
    数据从哪来（后端/筛选/ego）、布局选哪个、选中后右侧显示什么，全部属于外层工作台。
    拆开后本组件可以独立验证（尺寸变化、主题切换、大图 LOD、导出 PNG），
    也让「位置」这件事只有一个来源：props.positions（deterministicLayout 算好的）。

  与旧实现的关键差异：
    ① 位置不再由 G6 力导向现场算（同一世界每次进来位置都变，用户找不到刚才那个人），
       而是接收确定性位置表；切换布局时用 translateElementTo 做位移动画（平滑过渡）；
    ② 圈子用 hull 外框（背景层，不遮节点）+ 圈名标签，让「哪几拨人」一眼可读；
    ③ 关系文字默认按需显示（大厂图谱的常规做法），避免几百条边同时打标；
    ④ LOD：节点多/缩得小时只保留重要与高连接节点的姓名；
    ⑤ 缩放/平移/拖动/右键/悬停全部走 G6 内建行为，事件统一 emit 给工作台。
-->
<template>
  <div
    ref="rootRef"
    class="topo-canvas"
    :class="[variant, { 'is-empty': !hasNodes, 'is-sky': sky }]"
    :style="sky ? { background: theme.sky.base } : null"
  >
    <!--
      星海底图（nebula 布局专用）：夜空渐变 + 星云柔光 + 星尘，画在 G6 画布**之下**。
      为什么单独一层 canvas 而不是 CSS 背景：
        ① 星云要跟着图的相机走（团心是世界坐标），CSS 做不到；
        ② 导出 PNG 时可以把「夜空 + 图」叠成一张，CSS 背景进不了 canvas.toDataURL。
    -->
    <canvas v-show="sky && hasNodes" ref="skyRef" class="topo-canvas__sky" aria-hidden="true"></canvas>
    <div ref="stageRef" class="topo-canvas__stage"></div>

    <!--
      小地图：外置容器（v-show 保证插件创建时容器必然存在）。
      ⚠ 必须再套一层定位壳：G6 的小地图插件会给传入的容器写 inline style「position: relative」，
      直接把这个容器 absolute 定位会被 inline 覆盖成文档流元素，于是它被推到画布底部之外
      （实测：容器 y=836/848，只露出 12px，小地图整个看不见）。定位交给外层壳，内层随插件折腾。
    -->
    <div v-show="showMinimap && hasNodes" class="topo-canvas__minimap-slot">
      <div ref="minimapRef" class="topo-canvas__minimap"></div>
    </div>

    <!-- 画布内空提示（筛选后无结果时不要把用户丢在一片空白里） -->
    <div v-if="!hasNodes" class="topo-canvas__blank">
      <slot name="empty"></slot>
    </div>
  </div>
</template>

<script setup>
/**
 * 关系画布（G6 v5 封装）。
 *
 * <p>对外只暴露两件事：<b>渲染</b>（props 进）与<b>交互</b>（events 出）；生命周期与
 * 数据 diff 由内部管理，外层不必关心 G6 的实例细节。</p>
 *
 * <p>性能约定：节点集合不变时只做样式重绘（draw），位置变化走位移动画（translate），
 * 只有「节点集合/主题」变化才重建画布——保证 20~60 节点的村庄规模每次交互都是即时响应。</p>
 *
 * <p>本文件只保留「容器 + 装配 + 同步编排 + 星海底图」：G6 装配、几何视野、拖拽状态分别落在
 * lib/topologyGraph.js、lib/topologyLayout.js、lib/topologyInteractions.js，三者都只经显式
 * 注入的 props/refs/getter 读状态，没有模块级单例。</p>
 */
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { buildCanvasData } from '../lib/g6Adapter.js'
import { createTopologyGraph } from '../lib/topologyGraph.js'
import { createTopologyLayout, worldToStage } from '../lib/topologyLayout.js'
import { createTopologyInteractions } from '../lib/topologyInteractions.js'
import { seededRandom, hashString } from '../lib/deterministicLayout.js'
import { alphaColor } from '../lib/topologyTheme.js'

const props = defineProps({
  /** 可见节点（已过筛选；normalizeGraph 形状） */
  nodes: { type: Array, default: () => [] },
  /** 可见边（已双向合并；normalizeGraph 形状） */
  edges: { type: Array, default: () => [] },
  /** 确定性位置表：角色 ID → {x,y} */
  positions: { type: Object, default: () => ({}) },
  /** 圈子列表（含 type/label/typeLabel） */
  clusters: { type: Array, default: () => [] },
  /** 角色 ID → 圈子 ID */
  clusterOf: { type: Object, default: () => ({}) },
  /** 角色 ID → 度数 */
  degree: { type: Object, default: () => ({}) },
  /** 主题包（topologyTheme.buildTheme 结果） */
  theme: { type: Object, required: true },
  /** 选中节点 ID（''=未选） */
  selectedNodeId: { type: String, default: '' },
  /** 选中边 ID（''=未选） */
  selectedEdgeId: { type: String, default: '' },
  /** 详情栏悬停的边 ID（仅视觉高亮，不改选中） */
  hoverEdgeId: { type: String, default: '' },
  /** 搜索命中的节点 ID（高亮环） */
  highlightIds: { type: Array, default: () => [] },
  /** 是否画圈子外框 */
  showHulls: { type: Boolean, default: true },
  /** 关系文字档位（EDGE_LABEL_MODE） */
  showEdgeLabels: { type: String, default: 'smart' },
  /** 是否显示小地图 */
  showMinimap: { type: Boolean, default: true },
  /** 是否显示点状网格底纹 */
  showGrid: { type: Boolean, default: true },
  /** 是否允许自由拖动单个节点（默认关：拖动会破坏确定性布局） */
  draggable: { type: Boolean, default: false },
  /**
   * 浮层安全边距（px）：自适应视野时把图内容居中到「没被工具条/图例/状态条/小地图压住的区域」。
   * 这是图谱工作台的常规处理——否则 fitView 会把节点正好放到浮动面板底下。
   */
  insets: {
    type: Object,
    default: () => ({ top: 100, left: 24, right: 24, bottom: 44 })
  },
  /** 变体：page=整页工作台 / tab=角色页内嵌 */
  variant: { type: String, default: 'page' },
  /**
   * 自适应视野的最小缩放下限（0=不限）。
   *
   * <p>默认视图（fitView）把全部内容塞进安全区，节点多时 zoom 会掉到 0.2 以下，
   * 整张图缩成一小团看不清（角色页内嵌 464px 宽画布 + 26 节点实测 zoom≈0.19）。
   * 设下限后默认视图至少放大到该倍数（超出视野的内容靠平移/滚轮查看），
   * 而「自适应视野（回到全图）」走 fitAll()，显式忽略下限真正看全。</p>
   */
  minFitZoom: { type: Number, default: 0 },
  /**
   * 星海模式（nebula 布局）。
   *
   * <p>开启后：夜空底图 + 发光粒子节点 + 「拖一颗星、两跳内的邻居跟着摆」的牵引动效。
   * 其余布局一律为 false —— 它们要的是干净的结构图，星尘与牵引只会干扰读图。</p>
   */
  sky: { type: Boolean, default: false },
  /**
   * 星云团（星海底图用）：世界坐标下的团心与半径
   * `[{ id, x, y, radius, color }]`，由布局结果的 clusters 提供。
   */
  clouds: { type: Array, default: () => [] }
})

const emit = defineEmits([
  'node-click', 'edge-click', 'blank-click',
  'node-menu', 'edge-menu', 'blank-menu',
  'node-dblclick', 'viewport-change', 'ready'
])

const rootRef = ref(null)
const stageRef = ref(null)
const minimapRef = ref(null)
const skyRef = ref(null)

const hasNodes = computed(() => props.nodes.length > 0)

// ==================== 分层装配（布局 → 交互 → 画布） ====================

/**
 * 画布实例的延迟取用（布局层/交互层先建，运行时才取实例，初始化期不做反向解引用）。
 *
 * @returns {object|null} G6 实例
 */
function currentGraph() {
  return graphLayer.getGraph()
}

const layout = createTopologyLayout({ props, stageRef, getGraph: currentGraph })
const interactions = createTopologyInteractions({ props, getGraph: currentGraph })
const graphLayer = createTopologyGraph({
  props, emit, stageRef, minimapRef, layout, interactions, scheduleSky
})

// ==================== 星海底图（nebula 布局专用） ====================

/** 上次绘制时的「尺寸 + 主题 + 星云」指纹（只在这些真变了的时候整块重画） */
let skySig = ''
/** 视口变化时的合并重绘句柄（拖动/缩放一帧最多画一次） */
let skyRaf = 0

/**
 * 画星海底图：夜空渐变 → 远处星云 → 团内星云（跟相机）→ 星尘 → 暗角。
 *
 * <p>三层各司其职：渐变给「天」，远处星云给色温层次，<b>团内星云</b>才是数据——
 * 它的圆心来自布局给出的圈子几何，会随缩放/平移跟着图一起走，于是「同一拨人」
 * 在视觉上真的坐在同一团光里；星尘只负责让大面积深色不显得脏。</p>
 */
function paintSky() {
  const cv = skyRef.value
  const el = stageRef.value
  if (!cv || !el) return
  const w = el.clientWidth || 0
  const h = el.clientHeight || 0
  if (w < 20 || h < 20) return
  const dpr = Math.min(2, window.devicePixelRatio || 1)
  const pw = Math.round(w * dpr)
  const ph = Math.round(h * dpr)
  if (cv.width !== pw || cv.height !== ph) {
    cv.width = pw
    cv.height = ph
  }
  cv.style.width = `${w}px`
  cv.style.height = `${h}px`
  const ctx = cv.getContext('2d')
  if (!ctx) return
  const s = props.theme.sky
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  ctx.clearRect(0, 0, w, h)

  // ① 夜空：斜向渐变（上浅下深），单靠纯色会像一块黑板
  const base = ctx.createLinearGradient(0, 0, w * 0.12, h)
  base.addColorStop(0, s.top)
  base.addColorStop(0.58, s.base)
  base.addColorStop(1, s.bottom)
  ctx.fillStyle = base
  ctx.fillRect(0, 0, w, h)

  // 星尘种子：同一张图每次进来星位一致（星空可以很安静，但不该每次眨眼都换位置）
  const rand = seededRandom(hashString(props.nodes.map(n => n.id).sort().join('|') + '#' + props.clouds.length))

  // ② 远处星云（屏幕固定）：只给色温层次，不表达数据
  for (let i = 0; i < 3; i++) {
    const cx = w * (0.14 + rand() * 0.72)
    const cy = h * (0.12 + rand() * 0.72)
    const r = Math.max(w, h) * (0.34 + rand() * 0.26)
    const tone = s.clouds[i % s.clouds.length]
    const g = ctx.createRadialGradient(cx, cy, 0, cx, cy, r)
    g.addColorStop(0, `rgba(${tone}, ${s.cloudAlpha})`)
    g.addColorStop(0.55, `rgba(${tone}, ${s.cloudAlpha * 0.34})`)
    g.addColorStop(1, `rgba(${tone}, 0)`)
    ctx.fillStyle = g
    ctx.fillRect(cx - r, cy - r, r * 2, r * 2)
  }

  // ③ 团内星云：世界坐标 → 舞台像素，跟着相机走（这是「圈子」在星海里的化身）
  if (props.clouds.length && graphLayer.isAlive()) {
    const g6 = graphLayer.getGraph()
    const zoom = g6.getZoom()
    const pos = g6.getPosition()
    for (const c of props.clouds) {
      if (!c || !c.color) continue
      const [px, py] = worldToStage({ x: c.x || 0, y: c.y || 0 }, zoom, pos)
      const r = Math.max(28, (c.radius || 60) * zoom * 1.55)
      if (px + r < -60 || px - r > w + 60 || py + r < -60 || py - r > h + 60) continue
      const g = ctx.createRadialGradient(px, py, 0, px, py, r)
      g.addColorStop(0, alphaColor(c.color, props.theme.isDark ? 0.24 : 0.19))
      g.addColorStop(0.5, alphaColor(c.color, props.theme.isDark ? 0.12 : 0.09))
      g.addColorStop(1, alphaColor(c.color, 0))
      ctx.fillStyle = g
      ctx.fillRect(px - r, py - r, r * 2, r * 2)
    }
  }

  // ④ 星尘：密度按面积给（大画布不空、小画布不乱），大小/亮度遵循幂律——
  //    真实星空就是这样：绝大多数是暗点，只有极少数亮星。
  const count = Math.max(40, Math.min(260, Math.round((w * h) / 5200)))
  for (let i = 0; i < count; i++) {
    const x = rand() * w
    const y = rand() * h
    const t = rand()
    const r = 0.35 + t * t * 1.5
    const a = (0.14 + rand() * 0.62) * s.dustAlpha
    ctx.beginPath()
    ctx.fillStyle = `rgba(${s.dust}, ${a.toFixed(3)})`
    ctx.arc(x, y, r, 0, Math.PI * 2)
    ctx.fill()
  }

  // ⑤ 暗角：把注意力收回中间（浅色主题反过来压一点灰，避免整块发白）
  const vg = ctx.createRadialGradient(w / 2, h / 2, Math.min(w, h) * 0.32, w / 2, h / 2, Math.max(w, h) * 0.8)
  vg.addColorStop(0, 'rgba(0,0,0,0)')
  vg.addColorStop(1, props.theme.isDark ? 'rgba(0,0,0,.46)' : 'rgba(120,140,170,.16)')
  ctx.fillStyle = vg
  ctx.fillRect(0, 0, w, h)
}

/** 尺寸/主题/星云变化 → 重画（不变则跳过） */
function syncSky() {
  if (!props.sky) return
  const el = stageRef.value
  if (!el) return
  const sig = [
    el.clientWidth, el.clientHeight,
    props.theme.isDark ? 'd' : 'l',
    props.nodes.length,
    props.clouds.map(c => `${c.id}:${Math.round(c.radius || 0)}`).join(',')
  ].join('|')
  if (sig === skySig) return
  skySig = sig
  paintSky()
}

/** 视口变化 → 合并到下一帧重画（星云要跟着相机） */
function scheduleSky() {
  if (!props.sky || skyRaf) return
  skyRaf = window.requestAnimationFrame(() => {
    skyRaf = 0
    paintSky()
  })
}

// ==================== 数据同步 ====================

/**
 * 同步串行化。
 *
 * <p>同一 tick 里可能连着发好几次同步：切到星海时「星海开关」和「位置表」两个 watcher
 * 都会各叫一次，前后两次都去 setData / translate / draw 的话，中间那次的位置与样式会被
 * 后一次覆盖，画面上就是一次抖动或者停在半路。这里排成队列，后一次永远等前一次收尾。</p>
 */
let syncChain = Promise.resolve()

/**
 * 同步数据（自动选择「重建」还是「位移动画」）。
 *
 * @param {object} [opts] 选项
 *
 * @param {boolean} [opts.animate] 位置变化时是否走位移动画
 *
 * @param {boolean} [opts.fit] 是否自适应视野
 *
 * @returns {Promise<void>} 完成
 */
function sync(opts = {}) {
  syncChain = syncChain.then(() => syncNow(opts)).catch((err) => {
    // 画布被销毁、数据中途换掉都会让 G6 抛错 —— 记一笔即可，不让一次失败卡死后面的同步
    if (import.meta.env.DEV) console.error('[topology] sync failed', err)
  })
  return syncChain
}

/**
 * 同步的真实实现（由 {@link sync} 串行调用，不直接对外）。
 *
 * @param {object} [opts] 同 sync
 *
 * @returns {Promise<void>} 完成
 */
async function syncNow(opts = {}) {
  if (!hasNodes.value) {
    graphLayer.destroy()
    return
  }
  if (!stageRef.value) return
  const data = buildCanvasData({
    nodes: props.nodes,
    edges: props.edges,
    positions: props.positions,
    clusterOf: props.clusterOf,
    clusters: props.clusters,
    degree: props.degree,
    theme: props.theme
  })

  if (!graphLayer.isAlive()) {
    if (!(await graphLayer.createGraph(data))) return
    await layout.fitView(false)
    await interactions.applyStates()
    // 开发期调试钩子（生产构建下 import.meta.env.DEV 为 false，整段被摇树掉）：
    // 现场验收脚本需要读取真实缩放/元素包围盒来判断"图有没有真的铺满画布"
    if (import.meta.env.DEV) window.__holzynTopo = graphLayer.getGraph()
    syncSky()
    emit('ready')
    return
  }

  // 尺寸同步 → 插件 → 重建/位移 → 样式 → 视野
  await graphLayer.applyData(data, opts)
  if (opts.fit) await layout.fitView(true)
  await interactions.applyStates()
  // 星海底图跟着「这一轮到底显示谁」重画一次（星云团心来自布局，节点数变了也要换星尘密度）
  syncSky()
}

// ==================== 导出 ====================
/** DataURL → HTMLImageElement（导出叠图用） */
function loadImage(src) {
  return new Promise((resolve, reject) => {
    const img = new Image()
    img.onload = () => resolve(img)
    img.onerror = () => reject(new Error('图片解码失败'))
    img.src = src
  })
}

/**
 * 导出当前画布为 PNG DataURL。
 *
 * <p>星海模式走「所见即所得」：夜空底图 + 视口内的图叠成一张。
 * 不能用 mode=overall —— 那是「整张图（忽略视口）」且底图透明，导出来会是一张
 * 白底/透明底的普通关系图，夜空与星云全丢。</p>
 *
 * @returns {Promise<string>} DataURL（失败返回空串）
 */
async function exportPNG() {
  if (!graphLayer.isAlive()) return ''
  if (!props.sky) return graphLayer.snapshot('overall')
  const shot = await graphLayer.snapshot('viewport')
  if (!shot) return ''
  try {
    const img = await loadImage(shot)
    const cv = document.createElement('canvas')
    cv.width = img.width || (skyRef.value ? skyRef.value.width : 1200)
    cv.height = img.height || (skyRef.value ? skyRef.value.height : 800)
    const ctx = cv.getContext('2d')
    if (!ctx) return shot
    if (skyRef.value && skyRef.value.width) ctx.drawImage(skyRef.value, 0, 0, cv.width, cv.height)
    ctx.drawImage(img, 0, 0, cv.width, cv.height)
    return cv.toDataURL('image/png')
  } catch {
    return ''
  }
}

// ==================== 生命周期与响应式桥接 ====================
/** 主题变化：状态样式与插件配色都烘焙在实例里，直接重建最稳 */
watch(() => props.theme, () => {
  graphLayer.destroy()
  skySig = ''
  void nextTick(() => sync({ fit: true }))
})

/** 星海开关（切布局）：底图重画 + 停掉牵引；否则会残留上一档的光晕与位移 */
watch(() => props.sky, () => {
  interactions.resetPull(false)
  skySig = ''
  void nextTick(() => sync({ fit: false }))
})

/** 星云团几何变化（筛选/切布局）：底图重画 */
watch(() => props.clouds, () => {
  skySig = ''
  syncSky()
})

/** 数据/位置/圈子：决定重建还是位移动画 */
watch(
  [() => props.nodes, () => props.edges, () => props.clusters, () => props.positions],
  ([, , , newPos], [, , , oldPos]) => {
    const animated = !!newPos && !!oldPos && newPos !== oldPos && props.nodes.length > 0
    // 位置表换了（切布局/筛选）：先把牵引归零，否则旧的主位会把节点拉住
    if (animated) interactions.resetPull(false)
    void sync({ animate: animated })
  }
)

/** 样式档位（关系文字/LOD/圈子外框/小地图/网格） */
watch(
  [() => props.showEdgeLabels, () => props.showHulls, () => props.showMinimap, () => props.showGrid],
  () => { void sync({ animate: false }) }
)

/** 交互状态：只重算状态，不重绘数据（保证点选零延迟） */
watch([() => props.selectedNodeId, () => props.selectedEdgeId, () => props.hoverEdgeId, () => props.highlightIds], () => {
  void interactions.applyStates()
})

/**
 * 拖动开关：行为常驻、由 enable 谓词决定是否生效 —— 这里不需要任何动作。
 *
 * <p>历史实现是「改开关 → 销毁并重建画布」，代价是每次切换都要重新布局视野，
 * 而且会踩到 G6 插件的销毁竞态（见 createGraph 的 behaviors 注释）。</p>
 */

/** 浮层安全边距变化（图例/小地图开合）：只重新居中，不打断用户当前缩放 */
watch(() => props.insets, () => { void layout.recenterToSafeArea(true) })

let resizeObserver = null

onMounted(async () => {
  await nextTick()
  await sync({ fit: true })
  syncSky()
  if (stageRef.value) {
    resizeObserver = new ResizeObserver(() => {
      layout.syncSize()
      syncSky()
      void layout.fitViewIfOverflow()
    })
    resizeObserver.observe(stageRef.value)
  }
})

onBeforeUnmount(() => {
  if (resizeObserver) { resizeObserver.disconnect(); resizeObserver = null }
  if (skyRaf) { window.cancelAnimationFrame(skyRaf); skyRaf = 0 }
  // 停掉牵引的 rAF 与未到期的闪烁定时器，再销毁实例（顺序固定，只调用一次）
  interactions.dispose()
  graphLayer.destroy()
})

defineExpose({
  fitView: layout.fitView, fitAll: layout.fitAll, zoomTo: layout.zoomTo, zoomBy: layout.zoomBy,
  getZoom: layout.getZoom, focusNode: layout.focusNode, flashEdges: interactions.flashEdges,
  exportPNG, applyStates: interactions.applyStates, recenterToSafeArea: layout.recenterToSafeArea
})
</script>

<style scoped>
.topo-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 0;
  background: var(--bg-layer-1);
  overflow: hidden;
}
/* 整页工作台：画布铺满外壳，圆角由外壳决定（不再是一个悬浮的白框） */
.topo-canvas.page { border-radius: 0; }
/* 角色页内嵌：保持卡片感（与页内其它卡片一致） */
.topo-canvas.tab {
  min-height: 380px;
  max-height: 720px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
}
.topo-canvas__stage { width: 100%; height: 100%; position: relative; z-index: 1; }
.topo-canvas.tab .topo-canvas__stage { height: 100%; min-height: 380px; }

/* 星海底图：铺满整块画布、压在 G6 画布之下（G6 的 background 是 transparent，
   于是夜空、星云、星尘都能透上来；导出 PNG 时也复用这层画布） */
.topo-canvas__sky {
  position: absolute;
  inset: 0;
  display: block;
  z-index: 0;
  pointer-events: none;
}

/* 小地图：右下角浮动（避开左侧图例与底部状态条）。
   外层壳负责定位与外观，内层只负责装插件画布（插件会覆盖内层的 position）。 */
.topo-canvas__minimap-slot {
  position: absolute;
  right: 12px;
  bottom: 12px;
  width: 164px;
  height: 110px;
  box-sizing: border-box;
  border: 1px solid var(--border-l2);
  border-radius: 10px;
  background: color-mix(in srgb, var(--bg-layer-1) 88%, transparent);
  backdrop-filter: blur(6px);
  box-shadow: var(--shadow-lv2);
  overflow: hidden;
  z-index: 6;
}
.topo-canvas__minimap {
  width: 162px;
  height: 108px;
}

.topo-canvas__blank {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 4;
  pointer-events: none;
}
</style>

<style>
/* 非 scoped：G6 Tooltip 的 HTML 注入到 body/画布容器，必须全局选择器命中 */
.topo-tip {
  font-size: 12px;
  line-height: 1.65;
  color: var(--text-primary);
  max-width: 280px;
  word-break: break-word;
}
.topo-tip .tw-title { font-weight: 600; margin-bottom: 3px; }
.topo-tip .tw-row { display: flex; gap: 6px; align-items: baseline; flex-wrap: wrap; }
.topo-tip .tw-k { color: var(--text-tertiary); flex-shrink: 0; }
.topo-tip .tw-dot { width: 8px; height: 8px; border-radius: 50%; display: inline-block; align-self: center; }
.topo-tip .tw-note { color: var(--text-secondary); font-size: 12.5px; margin-top: 3px; }
.topo-tip .tw-tag {
  margin-left: 6px;
  font-size: 12px;
  color: #fff;
  background: var(--accent);
  border-radius: 3px;
  padding: 0 4px;
  font-weight: 500;
}
</style>
