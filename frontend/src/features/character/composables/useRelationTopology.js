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
 * 关系工作台的状态与数据（UI V3.0 · 从 RelationTopology.vue 纯提取，行为零变更）。
 *
 * <p>分工：数据与状态在这里（唯一数据源）；画布、工具条、图例、详情栏都是受控子组件，
 * 只负责显示与抛出意图。这样「画布上看到的」「图例里数的」「详情栏里列的」永远同源。</p>
 *
 * <p>数据源：GET /api/worlds/{id}/character-relations（后端返回 nodes[npc/crowd/ghost] + relations
 * + 角色 meta：头像/性别/年龄/阶段/归属/职业/地点/家族）。</p>
 *
 * <p>实时：GET /api/worlds/{id}/world-events/stream 的 kind=relation 事件 →
 * 边闪烁 + 明细刷新（好感/信任/状态随之变化，粗细与颜色自动跟随）。</p>
 *
 * <p>DOM 契约：画布实例通过 {@code deps.canvasRef} 传入，本文件只调用它的
 * focusNode / fitAll / fitView / zoomBy / exportPNG / flashEdges，不持有 DOM。</p>
 */
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchCharacterRelations, generateCharacterRelations, batchSaveCharacterRelations,
  createCharacterRelation, updateCharacterRelation, deleteCharacterRelation, aiRefineCharacterRelation,
  worldEventsStreamUrl
} from '@/shared/api'
import { createSubscription, SSE_EVENTS } from '@/shared/sse/sseClient'
// 统一身份引用
import { npcRef } from '@/shared/npcRef'
// 纯逻辑层（与拓扑页共用同一份主题/分圈/布局/格式化）
import { buildTheme, themeKey, readTokens } from '../topology/lib/topologyTheme.js'
import { buildClusters, CLUSTER_SOURCE_LABEL } from '../topology/lib/communities.js'
import { computeLayout, LAYOUT_LABEL, HULL_LAYOUTS } from '../topology/lib/deterministicLayout.js'
import {
  normalizeGraph, applyFilters, defaultFilters, computeCentrality, relationRowsOf, datasetKey
} from '../topology/lib/relationGraphModel.js'
import { colorForCluster, colorForType, relStateLabel, clusterTypeLabel, relStateColor } from '../topology/lib/relationPalette.js'
import { countText } from '../topology/lib/relationFormat.js'

/**
 * 关系工作台的数据/状态/副作用。
 *
 * @param {object} props 父组件 props（projectId / selectedCharacterId / active / refreshKey / variant）
 * @param {{ canvasRef: import('vue').Ref, stageRef?: import('vue').Ref, emit?: Function }} deps
 *   canvasRef=画布实例引用（父组件持有，用于 6 个视图方法）；stageRef=.topo-stage 元素（右键定位坐标系）；
 *   emit=父组件 emits（选中回传左侧列表/清空选中）
 * @returns {object} 模板需要用到的状态、派生值与动作（含生命周期挂载与全部 watch）
 */
export function useRelationTopology(props, deps = {}) {
  const canvasRef = deps.canvasRef || ref(null)
  /** 右键菜单定位坐标系（画布外壳暴露的 .topo-stage 元素，与拆分前同一个元素） */
  const stageRef = deps.stageRef || ref(null)
  const emit = deps.emit || (() => {})

  // ==================== 数据状态 ====================
  const state = ref('loading')
  const errorMsg = ref('')
  const rawNodes = ref([])
  const rawRelations = ref([])

  const generating = ref(false)
  const saving = ref(false)
  const hintDismissed = ref(false)
  const preview = reactive({ visible: false, mode: 'supplement', scope: 'character', characterId: null, items: [] })

  // ==================== 工作台状态 ====================
  /**
   * 布局 ID。
   *
   * <p>整页工作台（variant=page）默认「星海」：这个页面的第一印象应该是
   * 「一村子的人各自散在夜空里」，而不是一张整齐的排布图；星海也是唯一带拖拽牵引的一档
   * （拖一颗星，两跳内的邻居跟着摆）。角色页内嵌的 Tab（variant=tab）仍默认「圈子分区」——
   * 那块画布只有 400 多像素宽，星云的「空」在那点面积里显不出来，反而挤。
   * 需要看结构时切到其余五档，那几档的观感与交互完全不变。</p>
   */
  const layoutId = ref(props.variant === 'page' ? 'nebula' : 'community')
  /** 搜索词 */
  const search = ref('')
  /** 筛选条件 */
  const filters = reactive(defaultFilters())
  /** 显示选项 */
  const options = reactive({
    showHulls: true,
    showMinimap: true,
    showGrid: true,
    /** 关系文字：smart（小图全显）/ all / selected / none */
    showEdgeLabels: 'smart',
    /** 自由拖动单个节点（默认关：拖动会破坏确定性布局） */
    draggable: false,
    /** SSE 实时关系变迁 */
    realtime: true
  })
  /** 选中 */
  const selectedNodeId = ref('')
  const selectedEdgeId = ref('')
  /** 详情栏悬停的行对应的边（仅视觉高亮，不改选中） */
  const hoverEdgeId = ref('')
  /** 详情栏收起 */
  const dockCollapsed = ref(false)
  /** 图例展开（默认收起：图例只在左下角留一个标题条，画布留给图；
   *  需要看圈子/关系类型配色时点工具栏「图例」，或点这个标题条展开） */
  const legendOpen = ref(false)
  /** 全屏（实际状态由父组件的 fullscreenchange 监听同步） */
  const fullscreen = ref(false)

  // ==================== 关系 CRUD 状态 ====================
  const drawerVisible = ref(false)
  const formVisible = ref(false)
  const formMode = ref('create')
  const editingId = ref(null)
  const refiningId = ref(null)
  /** 编辑弹窗初始值（每次打开换新对象：弹窗自己持有表单，不回写 props） */
  const formSeed = ref(emptySeed())

  // ==================== 主题 ====================
  /** 主题包（画布配色唯一来源） */
  const theme = ref(buildTheme())
  /** 主题指纹（变化时重建画布） */
  const currentThemeKey = ref(themeKey())
  let themeObserver = null

  /** 重新读取设计令牌（深/浅主题、个性化主色联动） */
  function refreshTheme() {
    const t = readTokens()
    const k = themeKey(t)
    if (k === currentThemeKey.value) return
    currentThemeKey.value = k
    theme.value = buildTheme(t)
  }

  // ==================== 归一化模型与派生结构 ====================
  /** 归一化模型（双向合并、权重、新鲜度） */
  const model = computed(() => normalizeGraph({ nodes: rawNodes.value, relations: rawRelations.value }))

  /** 圈子分区（**全量**：圈子是世界的结构，不随筛选而改变含义） */
  const clusterInfo = computed(() => buildClusters({ nodes: model.value.nodes, edges: model.value.edges }))
  const clusters = computed(() => clusterInfo.value.clusters)
  const clusterOf = computed(() => clusterInfo.value.clusterOf)
  /** 角色 ID → 圈子（便于详情栏取用） */
  const clusterById = computed(() => new Map(clusters.value.map(c => [c.id, c])))

  /** 中心性（PageRank + 度数；影响力排行与 radial 中心选取共用） */
  const centrality = computed(() => computeCentrality(model.value.nodes, model.value.edges))

  /** 关系类型汇总（图例 + 筛选选项；按条数降序，颜色与画布同源） */
  const typeStats = computed(() => {
    const map = new Map()
    for (const e of model.value.edges) {
      for (const t of e.relationTypes.length ? e.relationTypes : [e.relationType]) {
        map.set(t, (map.get(t) || 0) + 1)
      }
    }
    return [...map.entries()]
      .map(([value, count]) => ({ value, count, color: colorForType(value) }))
      .sort((a, b) => b.count - a.count || a.value.localeCompare(b.value))
  })

  /** 关系状态汇总（筛选选项） */
  const stateStats = computed(() => {
    const map = new Map()
    for (const e of model.value.edges) {
      const k = e.relationState || ''
      map.set(k, (map.get(k) || 0) + 1)
    }
    return [...map.entries()].map(([value, count]) => ({
      value,
      count,
      label: value ? relStateLabel(value) : '未演化',
      color: relStateColor(value)
    })).sort((a, b) => b.count - a.count)
  })

  /** 中心人物（radial 布局中心） */
  const radialCenterId = computed(() => centrality.value.top[0]?.id || '')

  /** 搜索命中集合（画布高亮 + 状态条计数） */
  const searchResult = computed(() => applyFilters(model.value, filters, {
    clusterOf: clusterOf.value,
    search: search.value,
    clusterLabelOf: (id) => clusterById.value.get(clusterOf.value[id])?.label || ''
  }))
  const highlightIds = computed(() => [...searchResult.value.matchedBySearch])
  const searchHitCount = computed(() => highlightIds.value.length)

  /** 可见节点/边（筛选 + 搜索 + ego） */
  const visibleNodes = computed(() => searchResult.value.nodes)
  const visibleEdges = computed(() => searchResult.value.edges)
  const visibleIds = computed(() => new Set(visibleNodes.value.map(n => n.id)))

  /** 可见圈子（把全量圈子投影到可见成员上，布局领地与图例计数才与实际一致） */
  const visibleClusters = computed(() => clusters.value
    .map(c => {
      const members = c.members.filter(id => visibleIds.value.has(id))
      return { ...c, members, size: members.length }
    })
    .filter(c => c.members.length > 0)
    .sort((a, b) => b.size - a.size || String(a.label).localeCompare(String(b.label))))

  // ==================== 布局（确定性 + 缓存） ====================
  /** 位置缓存（键 = 布局 + 可见集合 + 中心；命中即复用，避免筛选时重复计算） */
  const layoutCache = new Map()
  const LAYOUT_CACHE_MAX = 16
  let storageKey = ''

  /** 计算（或复用）当前布局 */
  const layoutResult = computed(() => {
    const nodes = visibleNodes.value
    const edges = visibleEdges.value
    if (!nodes.length) return { positions: {}, clusters: [], size: { width: 0, height: 0 } }
    const focusId = layoutId.value === 'radial'
      ? (selectedNodeId.value || radialCenterId.value)
      : null
    const key = datasetKey({ nodes, edges }, `${layoutId.value}|${focusId || ''}`)
    const hit = layoutCache.get(key)
    if (hit) return hit
    const res = computeLayout({
      nodes, edges, clusters: visibleClusters.value, layout: layoutId.value, options: { focusId }
    })
    layoutCache.set(key, res)
    if (layoutCache.size > LAYOUT_CACHE_MAX) {
      // 简单淘汰：清掉最早插入的一条（Map 保序）
      const first = layoutCache.keys().next().value
      layoutCache.delete(first)
    }
    persistLayout(key, res.positions)
    return res
  })

  const positions = computed(() => layoutResult.value.positions)

  /** 星海模式（nebula）：夜空底图 + 发光粒子 + 拖拽牵引，只在这一档生效 */
  const skyMode = computed(() => layoutId.value === 'nebula')

  /**
   * 星云团几何（星海底图用）：每个可见圈子的质心与外接半径（世界坐标）。
   *
   * <p>为什么不直接用 layoutResult.clusters：位置缓存命中时（含 localStorage 还原）
   * 只带了 positions，clusters 是空的——那样刷新一次页面星云就没了。这里从
   * 圈子成员的位置现算，任何时候都成立，且与画布上的节点位置严格一致。</p>
   */
  const clouds = computed(() => {
    if (!skyMode.value) return []
    const pos = positions.value
    const out = []
    for (const c of visibleClusters.value) {
      let sx = 0
      let sy = 0
      let n = 0
      for (const id of c.members) {
        const p = pos[id]
        if (!p) continue
        sx += p.x
        sy += p.y
        n += 1
      }
      if (!n) continue
      const cx = sx / n
      const cy = sy / n
      let far = 0
      for (const id of c.members) {
        const p = pos[id]
        if (!p) continue
        far = Math.max(far, Math.hypot(p.x - cx, p.y - cy))
      }
      out.push({ id: c.id, x: cx, y: cy, radius: Math.max(46, far * 1.18), color: colorForCluster(c) })
    }
    return out
  })

  /** 位置持久化（跨会话稳定：同一世界下次进来还是同一张图） */
  function persistLayout(key, pos) {
    if (!storageKey) return
    try {
      const raw = window.localStorage.getItem(storageKey)
      const store = raw ? JSON.parse(raw) : {}
      store[key] = pos
      const keys = Object.keys(store)
      // 只保留最近 8 份，避免无限增长
      while (keys.length > 8) {
        const k = keys.shift()
        delete store[k]
      }
      window.localStorage.setItem(storageKey, JSON.stringify(store))
    } catch (_) { /* 隐私模式/超额：静默降级为不缓存 */ }
  }

  /** 读取持久化位置到缓存 */
  function restoreLayouts() {
    storageKey = `holzyn:topo:pos:${props.projectId}`
    try {
      const raw = window.localStorage.getItem(storageKey)
      if (!raw) return
      const store = JSON.parse(raw)
      for (const [k, v] of Object.entries(store || {})) layoutCache.set(k, { positions: v, clusters: [], size: { width: 0, height: 0 } })
    } catch (_) { /* 忽略损坏缓存 */ }
  }

  /** 布局中文名（状态条） */
  const layoutLabel = computed(() => LAYOUT_LABEL[layoutId.value] || layoutId.value)

  // ==================== 选中与详情 ====================
  const selectedNode = computed(() => model.value.nodes.find(n => n.id === selectedNodeId.value) || null)
  const selectedCluster = computed(() => {
    const cid = clusterOf.value[selectedNodeId.value]
    return cid ? clusterById.value.get(cid) || null : null
  })
  const selectedClusterSource = computed(() => (selectedCluster.value ? selectedCluster.value.sourceLabel : ''))
  const selectedDegree = computed(() => centrality.value.degree[selectedNodeId.value] || 0)

  /** 选中者的关系行（详情栏清单；基于**全量**边，避免 ego 半径把清单也砍掉） */
  const selectedRows = computed(() => {
    if (!selectedNodeId.value) return []
    const nodeById = new Map(model.value.nodes.map(n => [n.id, n]))
    return relationRowsOf(selectedNodeId.value, model.value.edges, nodeById, (id) => {
      const c = clusterById.value.get(clusterOf.value[id])
      return c ? colorForCluster(c) : '#94a3b8'
    })
  })

  /** 影响力排行（未选中时详情栏内容） */
  const ranking = computed(() => centrality.value.top.slice(0, 30).map(n => {
    const c = clusterById.value.get(clusterOf.value[n.id])
    return {
      id: n.id,
      name: n.name,
      degree: centrality.value.degree[n.id] || 0,
      color: c ? colorForCluster(c) : '#94a3b8',
      clusterLabel: c ? c.label : ''
    }
  }))

  /** tab 变体当前选中角色名 */
  const selectedName = computed(() => {
    const id = props.selectedCharacterId
    if (id == null) return ''
    const n = model.value.nodes.find(x => x.id === `npc-${id}`)
    return n ? n.name : ''
  })

  /** 生成按钮文案 */
  const generateText = computed(() => {
    if (props.variant === 'tab') return selectedName.value ? `AI 补全「${selectedName.value}」的关系` : 'AI 补全关系'
    return model.value.edges.length ? 'AI 补充全项目关系' : 'AI 识别全项目关系'
  })

  /** ego 中心角色名 */
  const egoCenterName = computed(() => {
    if (!filters.egoCenter) return ''
    const n = model.value.nodes.find(x => x.id === filters.egoCenter)
    return n ? n.name : ''
  })

  /** 图例里的圈子（全量；颜色与画布同源） */
  const legendClusters = computed(() => clusters.value.map(c => ({
    id: c.id,
    label: c.label,
    typeLabel: c.typeLabel || clusterTypeLabel(c.type),
    sourceLabel: c.sourceLabel || CLUSTER_SOURCE_LABEL[c.source] || '',
    size: c.size,
    color: colorForCluster(c)
  })))

  /** 图例里的关系类型（最多 12 种，多的引导用筛选面板） */
  const legendTypes = computed(() => typeStats.value.slice(0, 12))
  const moreTypeCount = computed(() => Math.max(0, typeStats.value.length - 12))
  /** 筛选面板的类型/状态选项 */
  const typeOptions = computed(() => typeStats.value)
  const stateOptions = computed(() => stateStats.value)

  /** 状态条计数文案 */
  const countLabel = computed(() => countText(
    visibleNodes.value.length, visibleEdges.value.length,
    model.value.nodes.length, model.value.edges.length))

  /**
   * 画布安全边距（自适应视野时避开浮动面板）。
   *
   * <p>只把「整条边被占住」的浮层算进边距：顶部工具条、底部状态条/小地图——
   * 左下角的图例收起时只有一条标题栏（不到 40px 高），把整条左边让出来反而会让图变小、
   * 画面更空；但图例一旦展开就是一块 356px 宽的面板，这时必须让位，否则半个村的人藏在面板底下
   * （TopologyCanvas 内部还会把左边的让位收口到「内容至少留 320px 宽」）。</p>
   */
  const canvasInsets = computed(() => ({
    // 顶部要同时让开工具条（68px）与圈子外框的圈名标签（浮在节点上方 ~20px）
    top: 100,
    left: legendOpen.value ? 372 : 24,
    right: 24,
    // 底部：小地图占右下 110px，状态条被抬到它上方（bottom:148 + 高 34）——
    // 边距必须按「最高的那块浮层」算，否则最下面一排人会被状态条压住（实测过）
    bottom: options.showMinimap ? 196 : 92
  }))

  /**
   * 当前布局是否画圈子外框。
   *
   * <p>用户的开关偏好照旧保留，但 concentric / radial 下强制不画：这两个布局按「重要度 / 跳数」
   * 重排，同一个圈子的人被打散到不同环上，外框会变成几个穿过整张图的大椭圆、圈名还叠在一起。</p>
   */
  const hullsEnabled = computed(() => options.showHulls && HULL_LAYOUTS.includes(layoutId.value))

  /** 抽屉数据（原始关系表，含未在图上合并的双向两条） */
  const drawerRows = computed(() => rawRelations.value)

  // ==================== 数据加载 ====================
  /** 拉取关系图数据并重建模型 */
  async function load() {
    state.value = 'loading'
    errorMsg.value = ''
    try {
      const data = await fetchCharacterRelations(props.projectId)
      const list = data?.nodes || []
      if (list.length === 0) {
        state.value = 'no-characters'
        return
      }
      rawNodes.value = list
      rawRelations.value = data?.relations || []
      // 选中的角色若已不在数据里（被删除/改名），清空选中
      if (selectedNodeId.value && !list.some(n => n.id === selectedNodeId.value)) {
        selectedNodeId.value = ''
        selectedEdgeId.value = ''
      }
      state.value = 'ready'
      lastLoadedKey = props.refreshKey
      await nextTick()
      refreshTheme()
    } catch (e) {
      state.value = 'error'
      errorMsg.value = e.message || '加载关系拓扑失败'
    }
  }

  // ==================== 交互 ====================
  /** 选中一个角色（同时清空边选中） */
  function selectNode(id) {
    selectedNodeId.value = id || ''
    selectedEdgeId.value = ''
    if (id) dockCollapsed.value = false
  }

  /** 在画布中定位某人 */
  function locateNode(id) {
    if (!id) return
    selectNode(id)
    canvasRef.value?.focusNode(id)
  }

  /** 画布点击节点 */
  function onNodeClick(id) {
    if (!id) return
    const node = model.value.nodes.find(n => n.id === id)
    if (!node) return
    // 角色页 Tab：点 NPC 双向联动到左侧列表（保持旧行为）
    if (props.variant === 'tab' && node.kind === 'npc') {
      const numId = Number(String(id).replace('npc-', ''))
      if (!Number.isNaN(numId)) emit('select-character', numId)
    }
    selectNode(id)
  }

  /** 画布点击边：选中这条关系 → 详情栏切到「谁对谁」中关系更多的那一端 */
  function onEdgeClick(id) {
    const edge = model.value.edges.find(e => e.id === id)
    if (!edge) return
    selectedEdgeId.value = id
    const a = centrality.value.degree[edge.source] || 0
    const b = centrality.value.degree[edge.target] || 0
    selectNode(a >= b ? edge.source : edge.target)
  }

  /** 画布点击空白 */
  function onBlankClick() {
    selectedNodeId.value = ''
    selectedEdgeId.value = ''
    if (props.variant === 'tab') emit('clear-selection')
  }

  /** 双击节点：聚焦（平滑居中放大） */
  function onNodeDblClick(id) {
    if (!id) return
    selectNode(id)
    canvasRef.value?.focusNode(id)
  }

  /** 详情栏点击某条关系：选中这条边并聚焦到对方 */
  function onPickRelation(row) {
    selectedEdgeId.value = row.edgeId
    canvasRef.value?.focusNode(row.otherId)
  }

  /** 详情栏悬停某条关系：画布上把它临时高亮（鼠标离开自动复原，不改选中态） */
  function onHoverRelation(edgeId) {
    hoverEdgeId.value = edgeId || ''
  }

  /**
   * 键盘：Esc 取消选中 · f 自适应 · +/- 缩放 · ←→↑↓ 沿关系走到相邻角色。
   *
   * <p>「用键盘在关系网里走」是大图产品里非常实用的一招：用鼠标在几百个点里找邻居很难，
   * 用方向键顺着关系走却能一层层把一个人的社交圈看全。</p>
   *
   * @param {KeyboardEvent} e 键盘事件
   */
  function onKeydown(e) {
    if (e.target && ['INPUT', 'TEXTAREA'].includes(e.target.tagName)) return
    const key = e.key
    if (key === 'Escape') {
      onBlankClick()
      return
    }
    if (key === 'f' || key === 'F') {
      canvasRef.value?.fitAll(true)
      return
    }
    if (key === '+' || key === '=') {
      canvasRef.value?.zoomBy(1.25)
      return
    }
    if (key === '-' || key === '_') {
      canvasRef.value?.zoomBy(0.8)
      return
    }
    if (['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(key)) {
      e.preventDefault()
      walkSelection(key)
    }
  }

  /** 沿关系走到相邻角色（在选中者的关系行里按方向键循环） */
  function walkSelection(key) {
    const rows = selectedRows.value
    if (!rows.length) {
      // 未选中：选中排行第一的人
      if (ranking.value.length) locateNode(ranking.value[0].id)
      return
    }
    const idx = rows.findIndex(r => r.otherId === lastWalkId)
    const step = (key === 'ArrowRight' || key === 'ArrowDown') ? 1 : -1
    const next = rows[(((idx < 0 ? 0 : idx + step) % rows.length) + rows.length) % rows.length]
    lastWalkId = next.otherId
    locateNode(next.otherId)
  }
  let lastWalkId = ''

  /** 筛选条件补丁 */
  function patchFilters(patch) {
    Object.assign(filters, patch)
    if (patch && patch.egoCenter !== undefined && patch.egoCenter) dockCollapsed.value = false
  }

  /** 显示选项补丁 */
  function patchOptions(patch) {
    Object.assign(options, patch)
  }

  /** 重置筛选（保留 ego 中心？不保留——「重置」就该回到全量） */
  function resetFilters() {
    Object.assign(filters, defaultFilters())
    search.value = ''
  }

  // ==================== AI 关系生成（预览确认后入库） ====================
  /**
   * 点击生成：先判定范围是否已有数据 → 有则弹窗选「重建/补充」→ 调 AI 生成预览 → 弹预览确认弹窗。
   *
   * @param {string} scope character（当前选中角色）/ project（全项目）
   */
  async function handleGenerate(scope) {
    if (scope === 'character' && props.selectedCharacterId == null) {
      ElMessage.warning('请先在左侧选择一个角色，或改用全局拓扑页生成全项目关系')
      return
    }
    const hasData = scope === 'project' ? model.value.edges.length > 0 : charHasRelations()
    let mode = 'supplement'
    if (hasData) {
      try {
        await ElMessageBox.confirm(
          scope === 'project'
            ? '该项目已存在关系数据，请选择生成方式：\n「重建」将清空整个项目的关系表后重新生成；\n「补充」保留已有关系，仅追加新识别到的。'
            : `角色「${selectedName.value}」已存在关系数据，请选择生成方式：\n「重建」将清空该角色的相关关系后重新生成；\n「补充」保留已有关系，仅追加新识别到的。`,
          '生成方式', { confirmButtonText: '重建并生成', cancelButtonText: '补充生成', type: 'warning', distinguishCancelAndClose: true }
        )
        mode = 'rebuild'
      } catch (action) {
        if (action === 'cancel') mode = 'supplement'
        else return // 点右上角 X 关闭：取消整个操作
      }
    }
    generating.value = true
    try {
      const drafts = await generateCharacterRelations(props.projectId, {
        scope,
        characterId: scope === 'character' ? Number(props.selectedCharacterId) : null,
        mode
      })
      preview.items = (drafts || []).map(d => ({ ...d, checked: true }))
      preview.mode = mode
      preview.scope = scope
      preview.characterId = scope === 'character' ? Number(props.selectedCharacterId) : null
      if (preview.items.length === 0) {
        ElMessage.info('AI 未识别到任何关系，可先完善世界观设定与角色详细信息后重试')
        preview.visible = false
      } else {
        preview.visible = true
      }
    } catch (e) {
      ElMessage.error(e.message || '关系生成失败')
    } finally {
      generating.value = false
    }
  }

  /** 当前选中角色是否已有关系 */
  function charHasRelations() {
    const id = props.selectedCharacterId
    if (id == null) return false
    const key = `npc-${id}`
    return model.value.edges.some(e => e.source === key || e.target === key)
  }

  const checkedCount = computed(() => preview.items.filter(i => i.checked).length)
  const allChecked = computed(() => preview.items.length > 0 && checkedCount.value === preview.items.length)

  /** 全选/全不选 */
  function toggleAll(v) {
    preview.items.forEach(i => { i.checked = !!v })
  }

  /** 该名字是否「幽灵」（角色表/普通人群都没有） */
  function isGhostName(name) {
    return !model.value.nodes.some(n => n.name === name && n.kind !== 'ghost')
  }

  /** 确认入库 */
  async function confirmSave() {
    const checked = preview.items.filter(i => i.checked)
    if (checked.length === 0) return
    saving.value = true
    try {
      const res = await batchSaveCharacterRelations(props.projectId, {
        mode: preview.mode,
        characterId: preview.characterId,
        items: checked.map(({ from, to, relationType, description }) => ({ from, to, relationType, description }))
      })
      ElMessage.success(`已入库 ${res?.added ?? checked.length} 条关系`)
      preview.visible = false
      await load()
      canvasRef.value?.fitView(true)
    } catch (e) {
      ElMessage.error(e.message || '入库失败')
    } finally {
      saving.value = false
    }
  }

  // ==================== 关系 CRUD ====================
  /** 空表单初始值（编辑器内部结构，逐字沿用拆分前的取值） */
  function emptySeed() {
    return {
      fromKey: '', toKey: '',
      relationType: '', description: '',
      affinity: 0, trust: 0, relationState: 'auto'
    }
  }

  /** 节点 key → {ref, name}（npc-{id}/crowd-{id} → 统一身份引用 npc:{id}；ghost → 仅名称） */
  function refOfNodeKey(key) {
    const n = model.value.nodes.find(x => x.id === key)
    if (!n) return { ref: null, name: '' }
    if (key.startsWith('npc-')) return { ref: npcRef(key.slice(4)), name: n.name }
    if (key.startsWith('crowd-')) return { ref: npcRef(key.slice(6)), name: n.name }
    return { ref: null, name: n.name }
  }

  /** 打开新增弹窗（preFromKey=右键起点可空） */
  function openCreate(preFromKey) {
    formMode.value = 'create'
    editingId.value = null
    formSeed.value = { ...emptySeed(), fromKey: preFromKey || '' }
    formVisible.value = true
  }

  /** 打开编辑弹窗（预填行数据） */
  function openEdit(row) {
    const edge = model.value.edges.find(e => (e.items || []).some(i => i.id === row.id))
    formMode.value = 'edit'
    editingId.value = row.id
    formSeed.value = {
      fromKey: row.fromKey || (edge ? edge.source : ''),
      toKey: row.toKey || (edge ? edge.target : ''),
      relationType: row.relationType || '',
      description: row.description || '',
      affinity: row.affinity ?? 0,
      trust: row.trust ?? 0,
      relationState: row.relationState || 'auto'
    }
    formVisible.value = true
  }

  /** 详情栏的「编辑」：从关系行取主记录 */
  function openEditRow(row) {
    const main = row.items && row.items.length ? row.items[0] : null
    if (main) openEdit(main)
  }

  /** 保存（新增/编辑）：表单值由 RelationEditDialog 上抛，载荷结构与拆分前逐字一致 */
  async function saveForm(values) {
    if (!values.fromKey || !values.toKey) return
    saving.value = true
    try {
      const f = refOfNodeKey(values.fromKey)
      const t = refOfNodeKey(values.toKey)
      const isEdit = formMode.value === 'edit'
      const editing = rawRelations.value.find(r => r.id === editingId.value)
      const fChanged = !isEdit || !sameRef(f.ref, editing && editing.fromRef)
      const tChanged = !isEdit || !sameRef(t.ref, editing && editing.toRef)
      const payload = {
        relationType: values.relationType || null,
        description: values.description || null,
        affinity: values.affinity,
        trust: values.trust,
        relationState: values.relationState === 'auto' ? null : values.relationState
      }
      if (fChanged) { payload.fromRef = f.ref; payload.fromName = f.name || null }
      if (tChanged) { payload.toRef = t.ref; payload.toName = t.name || null }
      if (isEdit) {
        await updateCharacterRelation(editingId.value, payload)
        ElMessage.success('关系已更新')
      } else {
        await createCharacterRelation(props.projectId, payload)
        ElMessage.success('关系已新增')
      }
      formVisible.value = false
      await load()
    } catch (e) {
      ElMessage.error(e.message || '保存失败')
    } finally {
      saving.value = false
    }
  }

  /** 两端 ref 是否相同（null 与 null 视为相同） */
  function sameRef(a, b) {
    return (a || '') === (b || '')
  }

  /** 删除关系（确认后） */
  async function handleDelete(row) {
    try {
      await ElMessageBox.confirm(
        `确定删除关系「${row.fromName || '?'} → ${row.toName || '?'}（${row.relationType || '未知'}）」吗？`,
        '删除关系', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
    } catch (_) {
      return
    }
    try {
      await deleteCharacterRelation(row.id)
      ElMessage.success('关系已删除')
      await load()
    } catch (e) {
      ElMessage.error(e.message || '删除失败')
    }
  }

  /** 详情栏的「删除」：双向边一次删两条（先问清楚） */
  async function handleDeleteRow(row) {
    if (!row.items || row.items.length <= 1) {
      if (row.items && row.items[0]) handleDelete(row.items[0])
      return
    }
    try {
      await ElMessageBox.confirm(
        `这是一条双向关系（含 ${row.items.length} 条记录）：${row.items.map(i => `${i.fromName} → ${i.toName}（${i.relationType}）`).join('、')}。删除后两个方向都会消失。`,
        '删除双向关系', { type: 'warning', confirmButtonText: '全部删除', cancelButtonText: '取消' })
    } catch (_) {
      return
    }
    try {
      for (const item of row.items) await deleteCharacterRelation(item.id)
      ElMessage.success(`已删除 ${row.items.length} 条关系`)
      await load()
    } catch (e) {
      ElMessage.error(e.message || '删除失败')
    }
  }

  /** AI 精修单条关系 */
  async function handleAiRefine(row) {
    refiningId.value = row.id
    try {
      const res = await aiRefineCharacterRelation(props.projectId, row.id)
      ElMessage.success(`AI 精修完成：好感 ${res?.affinity ?? row.affinity ?? 0} · 信任 ${res?.trust ?? row.trust ?? 0} · ${relStateLabel(res?.relationState || row.relationState)}`)
      await load()
    } catch (e) {
      ElMessage.error(e.message || 'AI 精修失败')
    } finally {
      refiningId.value = null
    }
  }

  /** 详情栏的「AI 精修」 */
  function handleAiRefineRow(row) {
    const main = row.items && row.items.length ? row.items[0] : null
    if (main) handleAiRefine(main)
  }

  // ==================== 右键菜单 ====================
  const ctxMenu = reactive({ visible: false, x: 0, y: 0, type: 'canvas', edgeLabel: '', edgeId: '', nodeKey: '' })

  const ctxNodeName = computed(() => {
    const n = model.value.nodes.find(x => x.id === ctxMenu.nodeKey)
    return n ? n.name : ''
  })

  /** 节点右键 */
  function onNodeMenu(id, ev) {
    if (!id) return
    ctxMenu.edgeId = ''
    ctxMenu.edgeLabel = ''
    ctxMenu.nodeKey = id
    ctxMenu.type = 'node'
    openCtxAt(ev)
  }

  /** 边右键 */
  function onEdgeMenu(id, ev) {
    const edge = model.value.edges.find(e => e.id === id)
    if (!edge) return
    const main = edge.items && edge.items.length ? edge.items[0] : null
    ctxMenu.nodeKey = ''
    ctxMenu.edgeId = main ? main.id : ''
    ctxMenu.edgeLabel = main ? `${main.fromName} → ${main.toName}（${main.relationType}）` : '关系'
    ctxMenu.type = 'edge'
    openCtxAt(ev)
  }

  /** 空白右键 */
  function onBlankMenu(ev) {
    ctxMenu.edgeId = ''
    ctxMenu.edgeLabel = ''
    ctxMenu.nodeKey = ''
    ctxMenu.type = 'canvas'
    openCtxAt(ev)
  }

  /** 右键菜单定位（视口边缘内收；坐标系 = .topo-stage 的 getBoundingClientRect + 鼠标点） */
  function openCtxAt(ev) {
    let px = 0
    let py = 0
    const c = ev && ev.client
    if (c && (c.x != null || c[0] != null)) {
      px = c.x ?? c[0]
      py = c.y ?? c[1]
    } else if (ev && ev.clientX != null) {
      px = ev.clientX
      py = ev.clientY
    } else if (stageRef.value) {
      const rect = stageRef.value.getBoundingClientRect()
      px = rect.left + ((ev && ev.x) || 0)
      py = rect.top + ((ev && ev.y) || 0)
    }
    ctxMenu.x = Math.max(4, Math.min(px, window.innerWidth - 240))
    ctxMenu.y = Math.max(4, Math.min(py, window.innerHeight - 160))
    ctxMenu.visible = true
  }

  function closeCtxMenu() {
    ctxMenu.visible = false
    ctxMenu.edgeId = ''
    ctxMenu.edgeLabel = ''
    ctxMenu.nodeKey = ''
  }

  function ctxEditEdge() {
    const id = ctxMenu.edgeId
    closeCtxMenu()
    const row = rawRelations.value.find(r => r.id === id)
    if (row) openEdit(row)
  }

  function ctxRefineEdge() {
    const id = ctxMenu.edgeId
    closeCtxMenu()
    const row = rawRelations.value.find(r => r.id === id)
    if (row) handleAiRefine(row)
  }

  function ctxDeleteEdge() {
    const id = ctxMenu.edgeId
    closeCtxMenu()
    const row = rawRelations.value.find(r => r.id === id)
    if (row) handleDelete(row)
  }

  function ctxAddRelation() {
    const fromKey = ctxMenu.nodeKey || ''
    closeCtxMenu()
    openCreate(fromKey)
  }

  /** 右键「以 TA 为中心」：设 ego 中心 + 选中 + 定位 */
  function ctxFocusNode() {
    const id = ctxMenu.nodeKey
    closeCtxMenu()
    if (!id) return
    patchFilters({ egoCenter: id, egoRadius: 1 })
    locateNode(id)
  }

  // ==================== SSE 实时关系变迁 ====================
  const liveState = ref('off')
  const liveEvents = ref([])
  let subscription = null
  let reloadTimer = null
  let lastLoadedKey = ''

  /** 实时状态文案 */
  const liveText = computed(() => {
    if (!options.realtime) return '实时已关闭'
    if (liveState.value === 'on') return '实时已连接'
    if (liveState.value === 'connecting') return '实时连接中…'
    return '实时未连接'
  })

  /** 订阅世界事件流（全仓唯一一处订阅入口） */
  function connectLive() {
    if (subscription || !options.realtime) return
    liveState.value = 'connecting'
    subscription = createSubscription({
      url: worldEventsStreamUrl(props.projectId),
      events: [SSE_EVENTS.WORLD_EVENT, SSE_EVENTS.ERROR],
      onConnected: () => { liveState.value = 'on' },
      onEvent: (name, data) => {
        if (name !== SSE_EVENTS.WORLD_EVENT || !data) return
        handleLiveEvent(data)
      },
      onError: () => { liveState.value = 'off' },
      onGiveUp: () => { liveState.value = 'off' }
    })
  }

  /** 断开订阅（唯一一处解绑：卸载时必走） */
  function disconnectLive() {
    if (subscription) {
      try { subscription.close() } catch (_) { /* 忽略 */ }
      subscription = null
    }
    liveState.value = 'off'
  }

  /**
   * 处理世界事件：只关心 kind=relation（关系变迁），解析 payloadJson 后闪烁对应边并刷新明细。
   *
   * @param {object} ev 世界事件载荷（WorldEventViews.toMap）
   */
  function handleLiveEvent(ev) {
    if (ev.kind !== 'relation') return
    let payload = null
    try {
      payload = typeof ev.payloadJson === 'string' ? JSON.parse(ev.payloadJson) : ev.payloadJson
    } catch (_) {
      payload = null
    }
    if (!payload) return
    const fromName = payload.fromName || '?'
    const toName = payload.toName || '?'
    const delta = Number(payload.delta) || 0
    // 找到对应的边（按 relationId 精确匹配，退化为按姓名对匹配）
    const hit = model.value.edges.find(e => (e.items || []).some(i => i.id === payload.relationId))
      || model.value.edges.find(e => {
        const names = new Set([fromName, toName])
        const a = model.value.nodes.find(n => n.id === e.source)
        const b = model.value.nodes.find(n => n.id === e.target)
        return a && b && names.has(a.name) && names.has(b.name)
      })
    const key = `${ev.id || ev.eventId || Date.now()}-${Math.random().toString(36).slice(2, 7)}`
    liveEvents.value.unshift({
      key,
      fromName,
      toName,
      delta,
      reason: payload.reason || '',
      relationStateLabel: relStateLabel(payload.relationState)
    })
    if (liveEvents.value.length > 4) liveEvents.value = liveEvents.value.slice(0, 4)
    // 边闪烁 + 明细刷新（好感/信任变化会改变边的粗细与颜色）
    if (hit) void canvasRef.value?.flashEdges([hit.id])
    scheduleReload()
    window.setTimeout(() => {
      liveEvents.value = liveEvents.value.filter(e => e.key !== key)
    }, 9000)
  }

  /** 合并短时间内的多次事件，避免连续重拉 */
  function scheduleReload() {
    if (reloadTimer) return
    reloadTimer = window.setTimeout(async () => {
      reloadTimer = null
      await load()
    }, 900)
  }

  // ==================== 生命周期 ====================
  onMounted(async () => {
    restoreLayouts()
    await load()
    themeObserver = new MutationObserver(() => refreshTheme())
    themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme', 'style'] })
    if (props.active) connectLive()
  })

  onBeforeUnmount(() => {
    disconnectLive()
    if (reloadTimer) { window.clearTimeout(reloadTimer); reloadTimer = null }
    if (themeObserver) { themeObserver.disconnect(); themeObserver = null }
  })

  /** tab 变体：父级选中变化 → 图上高亮并选中 */
  watch(() => props.selectedCharacterId, (id) => {
    const key = id == null ? '' : `npc-${id}`
    if (key) selectNode(key)
    else if (selectedNodeId.value.startsWith('npc-')) selectNode('')
  })

  /** 刷新键变化：重新拉取 */
  watch(() => props.refreshKey, () => { if (props.active || props.variant === 'page') load() })

  /** 激活状态变化：重连实时 + 尺寸自适应 */
  watch(() => props.active, (v) => {
    if (v) {
      if (props.refreshKey !== lastLoadedKey) { load(); return }
      nextTick(() => canvasRef.value?.fitView(false))
      connectLive()
    } else {
      disconnectLive()
    }
  })

  /** 实时开关 */
  watch(() => options.realtime, (on) => {
    if (on && (props.active || props.variant === 'page')) connectLive()
    else disconnectLive()
  })

  /** 选中者被筛掉时自动取消 ego/选中，避免「详情栏有内容但图上找不到人」 */
  watch(visibleIds, (ids) => {
    if (selectedNodeId.value && !ids.has(selectedNodeId.value)) {
      // 若只是被 ego 半径排除，自动放宽到能看见他（ego 中心本身永远可见）
      if (!filters.egoCenter || selectedNodeId.value !== filters.egoCenter) selectNode('')
    }
  })

  /** 搜索命中首个结果时自动聚焦（搜就要立刻看到） */
  watch(searchHitCount, (n) => {
    if (!search.value || n === 0) return
    const first = highlightIds.value[0]
    if (first) canvasRef.value?.focusNode(first)
  })

  /** radial 布局中心变化时重算（选中的角色成为中心，符合「以人为心」的语义） */
  watch(selectedNodeId, () => {
    if (layoutId.value === 'radial') void nextTick(() => canvasRef.value?.fitView(true))
  })

  return {
    // 数据状态
    state, errorMsg, load, generating, saving, hintDismissed, preview,
    // 工作台状态
    layoutId, search, filters, options, selectedNodeId, selectedEdgeId, hoverEdgeId, dockCollapsed,
    legendOpen, fullscreen, theme,
    // 派生模型与结构
    model, clusters, clusterOf, centrality, visibleNodes, visibleEdges, visibleClusters, positions,
    clouds, canvasInsets, hullsEnabled, layoutLabel, countLabel, searchHitCount, highlightIds,
    skyMode, typeOptions, stateOptions, legendClusters, legendTypes, moreTypeCount, egoCenterName,
    generateText,
    // 选中与详情
    selectedNode, selectedCluster, selectedClusterSource, selectedRows, selectedDegree, ranking,
    selectNode, locateNode, onNodeClick, onEdgeClick, onBlankClick, onNodeDblClick, onPickRelation,
    onHoverRelation, onKeydown,
    // 筛选
    patchFilters, patchOptions, resetFilters,
    // 生成流程
    handleGenerate, checkedCount, allChecked, toggleAll, isGhostName, confirmSave,
    // CRUD
    drawerVisible, drawerRows, refiningId, formMode, formSeed, openCreate, openEdit, openEditRow,
    saveForm, handleDelete, handleDeleteRow, handleAiRefine, handleAiRefineRow,
    // 右键菜单
    ctxMenu, ctxNodeName, onNodeMenu, onEdgeMenu, onBlankMenu, closeCtxMenu,
    ctxEditEdge, ctxRefineEdge, ctxDeleteEdge, ctxAddRelation, ctxFocusNode,
    // SSE
    liveState, liveEvents, liveText
  }
}
