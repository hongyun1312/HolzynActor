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
 * 世界图谱页的数据层（features/observe/composables）。
 *
 * <p><b>为什么抽出来</b>：WorldGraphView 原本 1404 行，七个切面的取数、筛选态、并置面板与
 * 格式化函数全挤在一处。本 composable 只承担**页面数据与动作**：7 个 `load*` 的数据加载、
 * 视图态派生（计数卡 / 宏观卡 / 关系行 / 玩家高亮）、并置面板与右键菜单；七个切面组件只做
 * 渲染，用 props 拿数据、用 emit 上报动作，自身不发请求。</p>
 *
 * <p><b>纯提取</b>：函数体、默认值与提示文案与拆分前逐字一致；`route` / `projectId` 仍只有
 * 这一处监听。加载触发点（`onMounted` 只取总览、`watch(tab)` 按切面懒加载、`refresh()` 重取
 * 当前切面）保留在 WorldGraphView 父组件，本 composable 只提供 7 个 `load*` 与视图态。</p>
 */
import { ref, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  fetchWorldGraphOverview,
  fetchWorldGraphLocations,
  fetchWorldGraphCharacters,
  fetchWorldGraphEvents,
  fetchWorldGraphRelations,
  fetchWorldGraphFactions,
  fetchWorldGraphMacro,
  fetchWorldGraphCharacterView,
  fetchWorldGraphLocationView,
  fetchWorldGraphFactionView
} from '@/shared/api'
import { createPanelContext } from '@/shared/layout/usePanelContext'
import { openContextMenu } from '@/shared/layout/useContextMenu'

/**
 * @returns {object} 页面数据、视图态与动作（WorldGraphView 模板逐项绑定）
 */
export function useWorldGraphData() {
  const route = useRoute()
  const projectId = Number(route.params.id)

  /** 当前切面（第二层导航） */
  const tab = ref('overview')
  /** 统一错误提示（单域失败不阻断其他域） */
  const error = ref('')
  /** 各域加载态（按域独立，避免一个域转圈锁住全页） */
  const loading = ref({
    overview: false,
    locations: false,
    locationView: false,
    characters: false,
    characterView: false,
    events: false,
    relations: false,
    factions: false,
    factionView: false,
    macro: false
  })

  const overview = ref(null)
  const locations = ref([])
  const locationView = ref(null)
  const activeLocationId = ref(null)
  const characters = ref([])
  const allCharacters = ref([])
  const characterView = ref(null)
  const activeCharacterId = ref(null)
  const events = ref([])
  const relations = ref([])
  /** 因果抽屉（V1.2 M6） */
  const causalityVisible = ref(false)
  const causalityEventId = ref(null)
  const factions = ref([])
  const factionView = ref(null)
  const activeFactionId = ref(null)
  const macro = ref(null)

  // ===== 可并置多面板工作区（WorkspaceSplit + usePanelContext）=====
  /**
   * 每个「列表↔详情」切面一组面板上下文（列表栏/详情栏/并置的关联对象栏各一份）。
   * <p>页面持有桶而不只是面板自建，是因为列表栏的选中需要驱动页面级数据加载；把桶交给
   * `WorkspaceSplit` 的 `pane.context` 后，页面与面板共享同一份状态，而**不同栏之间**互不干扰。</p>
   */
  const panels = {
    locations: {
      list: createPanelContext('wg.locations.list'),
      detail: createPanelContext('wg.locations.detail'),
      child: createPanelContext('wg.locations.child')
    },
    characters: {
      list: createPanelContext('wg.characters.list'),
      detail: createPanelContext('wg.characters.detail'),
      child: createPanelContext('wg.characters.child')
    },
    factions: {
      list: createPanelContext('wg.factions.list'),
      detail: createPanelContext('wg.factions.detail'),
      child: createPanelContext('wg.factions.child')
    }
  }

  /** 当前并置出来的「关联对象」栏：{ owner 切面, kind, id, name }；null = 未并置 */
  const childPane = ref(null)
  /** 并置栏数据（**独立于**角色/势力切面的详情数据，避免互相覆盖） */
  const childCharView = ref(null)
  const childFactionView = ref(null)
  const childLoading = ref(false)

  /**
   * 打开并置栏（第三栏），加载被点开对象的视角数据。
   *
   * @param {'character'|'faction'} kind 对象类型
   * @param {number} id 对象 id
   * @param {string} name 对象名（用于标题占位）
   * @param {'locations'|'characters'|'factions'} owner 哪个切面并置出来的
   * @returns {Promise<void>} 无返回
   */
  async function openChildPane(kind, id, name, owner) {
    childPane.value = { owner, kind, id, name }
    childLoading.value = true
    try {
      if (kind === 'character') {
        childCharView.value = null
        childFactionView.value = null
        childCharView.value = await fetchWorldGraphCharacterView(projectId, id)
      } else {
        childCharView.value = null
        childFactionView.value = null
        childFactionView.value = await fetchWorldGraphFactionView(projectId, id)
      }
    } catch (e) {
      ElMessage.warning(`并置面板数据加载失败：${e?.message || '未知错误'}`)
    } finally {
      childLoading.value = false
    }
  }

  /** 关闭并置栏 */
  function closeChildPane() {
    childPane.value = null
    childCharView.value = null
    childFactionView.value = null
  }

  /**
   * 生成某切面的面板描述数组（列表栏 + 详情栏 [+ 并置的关联对象栏]）。
   *
   * @param {'locations'|'characters'|'factions'} facet 切面键
   * @param {string} listTitle 列表栏标题
   * @param {number} listCount 列表计数
   * @param {string} detailTitle 详情栏标题
   * @returns {Array} 面板描述数组
   */
  function panesFor(facet, listTitle, listCount, detailTitle) {
    const arr = [
      {
        key: 'list',
        title: listTitle,
        count: listCount,
        resizable: true,
        collapsible: true,
        min: 190,
        max: 480,
        context: panels[facet].list
      },
      { key: 'detail', title: detailTitle, flex: true, context: panels[facet].detail }
    ]
    if (childPane.value?.owner === facet) {
      arr.push({ key: 'child', title: '关联对象', flex: true, closable: true, context: panels[facet].child })
    }
    return arr
  }

  /** 地点切面面板（详情栏标题用固定标签，避免与详情正文里的对象名重复显示） */
  const locationPanes = computed(() => panesFor('locations', '地点', locations.value.length, '地点详情'))
  /** 角色切面面板 */
  const characterPanes = computed(() => panesFor('characters', '角色', characters.value.length, '角色详情'))
  /** 势力切面面板 */
  const factionPanes = computed(() => panesFor('factions', '势力', factions.value.length, '势力详情'))

  /** 并置栏展示的目标（供 GraphChildCard 使用） */
  const childTarget = computed(() =>
    childPane.value ? { kind: childPane.value.kind, id: childPane.value.id, name: childPane.value.name } : null
  )

  /**
   * 从并置栏跳到对应切面看完整信息（并置栏是「顺手看」，完整信息仍在切面里）。
   *
   * @param {'characters'|'factions'} tabKey 目标切面
   * @param {number} id 对象 id
   * @returns {void} 无返回
   */
  function openFromChild(tabKey, id) {
    tab.value = tabKey
    if (tabKey === 'characters') {
      resetCharFilters()
      openCharacter(id)
    } else {
      openFaction(id)
    }
  }

  /** 角色切面筛选 */
  const charType = ref('')
  const charLocationId = ref(null)
  const charTypeOptions = [
    { label: '全部', value: '' },
    { label: '特殊型', value: 'special' },
    { label: '普通型', value: 'common' }
  ]

  /** 事件 / 关系切面筛选 */
  const eventKind = ref('')
  const eventCharacterId = ref(null)
  const eventLimit = ref(50)
  const relationCharacterId = ref(null)
  /** 关系表显示条数上限（0 = 全部）；图谱可能上千条关系边，默认截断保证渲染顺畅 */
  const relationLimit = ref(100)
  /**
   * 事件类型筛选项。
   * <p>取值来自**真实数据实测**（青禾村 project_id=1 的事件表里实际存在的 kind：relation / roleplay /
   * action / world / event），不是照抄枚举——初版只列了文档里的五种，结果筛不出真实最多的「关系变化」。</p>
   */
  const kindOptions = [
    { label: '关系变化', value: 'relation' },
    { label: '角色扮演', value: 'roleplay' },
    { label: '角色行动', value: 'action' },
    { label: '世界事件', value: 'event' },
    { label: '世界演化', value: 'world' },
    { label: '人群事件', value: 'crowd' },
    { label: '演化里程碑', value: 'evolution' }
  ]

  /** 六维存量卡片 */
  const countCells = computed(() => {
    const c = overview.value?.counts || {}
    return [
      { key: 'locations', label: '地点', value: c.locations },
      { key: 'characters', label: '角色', value: c.characters },
      { key: 'events', label: '事件', value: c.events },
      { key: 'relations', label: '关系', value: c.relations },
      { key: 'factions', label: '势力', value: c.factions }
    ]
  })

  /** 宏观指标卡（总览页用 6 项摘要） */
  const macroCells = computed(() => {
    const m = macro.value || overview.value?.macro || {}
    return [
      { label: '人口', value: m.population ?? '—' },
      { label: '粮价', value: fmtNum(m.grainPrice) },
      { label: '粮库存', value: fmtNum(m.grainStock) },
      { label: '市场活跃', value: fmtNum(m.marketActivity) },
      { label: '民怨', value: fmtNum(m.grievance) },
      { label: '收成系数', value: fmtNum(m.harvestFactor) }
    ]
  })

  /** 势力间关系分（Map → 列表，便于渲染） */
  const factionRelationRows = computed(() => {
    const map = factionView.value?.relations || {}
    return Object.keys(map).map((k) => ({ key: k, value: map[k] }))
  })

  /** 关系表实际渲染行（relationLimit=0 时全量） */
  const relationRows = computed(() => {
    const rows = relations.value || []
    return relationLimit.value > 0 ? rows.slice(0, relationLimit.value) : rows
  })

  /** 玩家同构角色的 ref 集合（关系表高亮用；CharacterNode.controller 由后端 M6 补） */
  const playerRefs = computed(
    () =>
      new Set(
        (allCharacters.value || [])
          .filter((c) => c.controller === 'player')
          .map((c) => c.ref)
          .filter(Boolean)
      )
  )
  function isPlayerRef(ref) {
    return !!ref && playerRefs.value.has(ref)
  }

  /** 打开因果抽屉（事件列表 / 事件卡） */
  function openCausality(event) {
    if (!event?.id) return
    causalityEventId.value = Number(event.id)
    causalityVisible.value = true
  }

  /** 数字格式化（保留 2 位，空值显示 —） */
  function fmtNum(v) {
    if (v === null || v === undefined || v === '') return '—'
    const n = Number(v)
    if (Number.isNaN(n)) return String(v)
    return Number.isInteger(n) ? String(n) : n.toFixed(2)
  }

  /** 游戏小时 → 「第 N 天 HH:00」（gameHour 自世界起点起算） */
  function fmtHour(h) {
    if (h === null || h === undefined) return '—'
    const day = Math.floor(Number(h) / 24) + 1
    const hour = Number(h) % 24
    return `第 ${day} 天 ${String(hour).padStart(2, '0')}:00`
  }

  /** 时间节点兜底文案（gameTimeText 缺失时） */
  function timeText(t) {
    if (!t) return '—'
    if (t.gameDay === null || t.gameDay === undefined) return '—'
    return `第 ${t.gameDay} 日 · 第 ${t.gameHour} 小时`
  }

  /** 事件类型中文名（未收录的类型原样显示，便于发现新的 kind 而不是被静默吞掉） */
  function kindLabel(kind) {
    if (!kind) return '事件'
    const hit = kindOptions.find((k) => k.value === kind)
    if (hit) return hit.label
    // 事件切面的筛选项只覆盖主要几类；总览「最近事件」里还会冒出引擎写入的
    // fact / move_encounter / relation 等 kind，改前直接把枚举摊在标签上（显示成 `fact`、`move_encounter`）。
    // 这里补齐到与时间线同一套中文口径，未收录的仍原样显示。
    const map = {
      memory: '记忆',
      system: '系统',
      stimulus: '刺激',
      scene: '场景',
      birth: '出生',
      death: '死亡',
      fact: '约定',
      relation: '关系变化',
      move_encounter: '相遇',
      dialog: '对话',
      roleplay: 'NPC 自发对话',
      world_frame: '世界帧',
      evolution: '演化归档',
      manual: '手动事件',
      crowd: '居民活动',
      common: '居民活动'
    }
    return map[kind] || kind
  }

  /** 角色类型中文名 */
  function charTypeLabel(t) {
    if (t === 'special') return '特殊型'
    if (t === 'common') return '普通型'
    return t || '—'
  }

  /** 包一层：任何域失败都只提示，不抛（本页是只读查询台，不能因为一个域失败整页白屏） */
  async function guard(key, fn, label) {
    loading.value[key] = true
    try {
      await fn()
      if (error.value && error.value.includes(label)) error.value = ''
    } catch (e) {
      error.value = `${label}加载失败：${e?.message || e}`
    } finally {
      loading.value[key] = false
    }
  }

  /** 总览（同时缓存地点与角色，供其他切面筛选复用） */
  async function loadOverview() {
    await guard(
      'overview',
      async () => {
        overview.value = await fetchWorldGraphOverview(projectId)
      },
      '总览'
    )
  }

  /** 地点列表 */
  async function loadLocations() {
    await guard(
      'locations',
      async () => {
        locations.value = (await fetchWorldGraphLocations(projectId)) || []
      },
      '地点'
    )
  }

  /** 地点视角聚合 */
  async function openLocation(id) {
    activeLocationId.value = id
    locationView.value = null
    await guard(
      'locationView',
      async () => {
        locationView.value = await fetchWorldGraphLocationView(projectId, id)
      },
      '地点详情'
    )
  }

  /** 角色列表（切面内筛选） */
  async function loadCharacters() {
    const params = {}
    if (charType.value) params.type = charType.value
    if (charLocationId.value) params.locationId = charLocationId.value
    await guard(
      'characters',
      async () => {
        characters.value = (await fetchWorldGraphCharacters(projectId, params)) || []
        if (!charType.value && !charLocationId.value) allCharacters.value = characters.value
      },
      '角色'
    )
  }

  /** 角色视角聚合 */
  async function openCharacter(id) {
    activeCharacterId.value = id
    characterView.value = null
    await guard(
      'characterView',
      async () => {
        characterView.value = await fetchWorldGraphCharacterView(projectId, id)
      },
      '角色详情'
    )
  }

  /**
   * 从地点详情点开「在场角色」→ **并置第三栏**显示该角色，而不是整页切走。
   *
   * <p>上一版行为是 `tab = 'characters'`（丢掉正在看的地点）。本轮改为并置：用户保持左栏地点
   * 上下文的同时深入看角色；想用完整角色切面时，并置栏底部有「在角色切面打开」。
   * 两栏各自的选中项分属不同面板上下文，互不覆盖。</p>
   *
   * @param {object} c 角色（含 id/name）
   */
  function openCharacterFrom(c) {
    openChildPane('character', c.id, c.name, 'locations')
  }

  /** 清掉角色切面筛选，保证跨切面联动时目标角色一定在列表里 */
  function resetCharFilters() {
    charType.value = ''
    charLocationId.value = null
    loadCharacters()
  }

  /** 事件列表 */
  async function loadEvents() {
    const params = { limit: eventLimit.value }
    if (eventKind.value) params.kind = eventKind.value
    if (eventCharacterId.value) params.characterId = eventCharacterId.value
    await guard(
      'events',
      async () => {
        events.value = (await fetchWorldGraphEvents(projectId, params)) || []
      },
      '事件'
    )
  }

  /** 关系列表 */
  async function loadRelations() {
    const params = {}
    if (relationCharacterId.value) params.characterId = relationCharacterId.value
    await guard(
      'relations',
      async () => {
        relations.value = (await fetchWorldGraphRelations(projectId, params)) || []
      },
      '关系'
    )
  }

  /** 势力列表 */
  async function loadFactions() {
    await guard(
      'factions',
      async () => {
        factions.value = (await fetchWorldGraphFactions(projectId)) || []
      },
      '势力'
    )
  }

  /** 势力视角聚合 */
  async function openFaction(id) {
    activeFactionId.value = id
    factionView.value = null
    await guard(
      'factionView',
      async () => {
        factionView.value = await fetchWorldGraphFactionView(projectId, id)
      },
      '势力详情'
    )
  }

  /**
   * 列表项右键菜单：把「打开详情 / 取用该实体标识」变成一步可达的桌面端动作。
   *
   * <p>为什么不把「打开详情」做成菜单首项就够：图谱是查询台，用户常见动作是**把某个实体名或 ref
   * 复制到别处**（提问、写设定、去调试台查 trace），点击做不到这件事，所以右键菜单在这里有独立价值。</p>
   *
   * @param {MouseEvent} ev 右键事件
   * @param {string} kind 节点类型中文名（地点/角色/势力）
   * @param {object} node 节点数据（含 id/name/ref）
   * @param {Function} open 打开详情的动作（与点击行为一致）
   */
  function openNodeMenu(ev, kind, node, open) {
    const idText = node.ref || String(node.id)
    openContextMenu(ev, {
      title: `${kind} · ${node.name || idText}`,
      context: { kind, node },
      items: [
        { key: 'open', label: '打开详情', icon: 'ic_public_arrow_right', run: open },
        {
          key: 'copy-name',
          label: '复制名称',
          icon: 'ic_public_copy',
          run: () => copyText(node.name, '名称')
        },
        {
          key: 'copy-id',
          label: `复制标识（${idText}）`,
          icon: 'ic_public_copy',
          run: () => copyText(idText, '标识')
        }
      ]
    })
  }

  /**
   * 复制文本到剪贴板（降级不抛：失败给可见提示）。
   *
   * @param {string} text 待复制文本
   * @param {string} what 人类可读的对象名（用于提示文案）
   * @returns {Promise<void>} 无返回
   */
  async function copyText(text, what) {
    if (!text) {
      ElMessage.warning(`没有可复制的${what}`)
      return
    }
    try {
      await navigator.clipboard.writeText(String(text))
      ElMessage.success(`已复制${what}`)
    } catch (_) {
      ElMessage.warning('当前环境不允许写剪贴板，请手动复制')
    }
  }

  /** 宏观节点 */
  async function loadMacro() {
    await guard(
      'macro',
      async () => {
        macro.value = await fetchWorldGraphMacro(projectId)
      },
      '宏观'
    )
  }

  return {
    projectId,
    tab,
    error,
    loading,
    overview,
    locations,
    locationView,
    activeLocationId,
    characters,
    allCharacters,
    characterView,
    activeCharacterId,
    events,
    relations,
    causalityVisible,
    causalityEventId,
    factions,
    factionView,
    activeFactionId,
    macro,
    locationPanes,
    characterPanes,
    factionPanes,
    childTarget,
    childCharView,
    childFactionView,
    childLoading,
    openChildPane,
    closeChildPane,
    openFromChild,
    charType,
    charLocationId,
    charTypeOptions,
    eventKind,
    eventCharacterId,
    eventLimit,
    relationCharacterId,
    relationLimit,
    kindOptions,
    countCells,
    macroCells,
    factionRelationRows,
    relationRows,
    isPlayerRef,
    openCausality,
    fmtNum,
    fmtHour,
    timeText,
    kindLabel,
    charTypeLabel,
    openNodeMenu,
    loadOverview,
    loadLocations,
    openLocation,
    loadCharacters,
    openCharacter,
    openCharacterFrom,
    resetCharFilters,
    loadEvents,
    loadRelations,
    loadFactions,
    openFaction,
    loadMacro
  }
}
