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
 * 新首页站点装配（features/home/composables）。
 *
 * <p><b>为什么抽出来</b>：NewHomeView.vue 拆分前 1211 行，其中约 900 行是脚本——世界地图取数、
 * 地点详情卡、筛选/拾取、干预动作、实时决策、宏观曲线、面板收放与挂载生命周期全挤在同一处。
 * 本 composable 只负责**站点级装配**：把时钟域 / 天气域 / 角色实时域接起来，并持有页面级 UI 状态
 * （地图三态、地点详情、抽屉开关、面板收放、宏观曲线）。视图只负责渲染与事件接线。</p>
 *
 * <p><b>纯提取</b>：加载顺序（总览 + 地图 + 在途移动 + 天气地点 → SSE → 时钟滴答 → 时钟锚点 →
 * 实时决策 → 宏观轮询）、失败策略与文案逐字沿用拆分前实现；子域之间不互相 import，
 * 需要跨域的动作都以依赖形式注入（见各子 composable 的 deps 说明）。</p>
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAiRuntime } from '@/shared/layout/useAiRuntime'
import { fetchWorldEvents } from '@/shared/api/world'
import { buildWorldFeed } from '@/shared/narrative/worldFeed'
import {
  fetchHomeLocationDetail,
  fetchHomeWorldMap,
  fetchMacroEmergence,
  fetchMacroEvents,
  fetchMacroGroups,
  fetchMacroSnapshots,
  fetchMacroState,
  fetchWorldLocations,
  sandboxInterveneAction,
  sandboxInterveneEvent,
  sandboxInterveneTalk,
  setRealtimeDecision
} from '@/shared/api/home'
import { askAssistant } from '@/features/assistant/assistantStore'
import { useHomeClock } from './useHomeClock'
import { useHomeNpcStream } from './useHomeNpcStream'
import { useHomeWeather } from './useHomeWeather'

/**
 * 新首页站点状态与动作。
 *
 * @param {number} projectId 项目 id
 * @returns {object} 时钟 / 天气 / 角色实时 / 地图 / 地点 / 干预 / 宏观 / 面板的合并视图接口
 */
export function useHomeStation(projectId) {
  const router = useRouter()

  // ==================== 事件流 ====================
  /** 事件流 */
  const feed = ref([])

  const kindBadge = {
    moved: '移动',
    arrived: '到达',
    state: '状态',
    thought: '想法',
    talk: '对话',
    join: '登场',
    leave: '退场',
    event: '事件',
    clock: '时钟',
    action: '行动',
    injected: '注入'
  }

  function nowTime() {
    const d = new Date()
    return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  }

  function pushFeed(kind, badge, text) {
    feed.value.push({ kind, badge: badge || kindBadge[kind] || kind, text, time: nowTime() })
    if (feed.value.length > 200) feed.value.splice(0, feed.value.length - 200)
  }

  /**
   * 进页先铺一层「最近发生过什么」。
   *
   * <p>只靠 SSE 的话，世界暂停时事件流是空的——用户第一眼看到的是一个空框，而不是
   * 「这个世界已经活了两天」。这里按类别取最近的事实类事件（关系数值与传播过程不上屏），
   * 压成一句话后按时间正序铺进流里（面板最新在底部）。</p>
   */
  const SEED_KINDS = ['action', 'move_encounter', 'dialog', 'fact', 'world']

  async function seedFeed() {
    try {
      const pages = await Promise.all(
        SEED_KINDS.map((kind) => fetchWorldEvents(projectId, { kind, limit: 30 }).catch(() => []))
      )
      const rows = pages.flatMap((res) => (Array.isArray(res) ? res : res?.records || res?.list || []))
      const items = buildWorldFeed(rows, {
        limit: 60,
        resolveName: (ref) => statesMap[ref]?.npcName || ''
      })
      for (const it of items.reverse()) {
        feed.value.push({ kind: 'event', badge: it.badge, text: it.text, time: it.time })
      }
    } catch (_) {
      /* 历史事件取不到不影响实时流 */
    }
  }

  // ==================== 子域 composable ====================
  /** 左栏角色类型筛选（空 = 全部） */
  const filter = ref('')

  const weatherApi = useHomeWeather(projectId, { pushFeed })
  const clockApi = useHomeClock(projectId, {
    pushFeed,
    refreshWeather: weatherApi.refreshWeather,
    // 角色实时域在下方创建：推进一轮后要重拉在途移动，调用时才求值（避免两域构造期互相引用）
    loadMovements: () => streamApi.loadMovements()
  })
  const { clock, clockText, refreshClockAnchor, startClockTick, stopClockTick } = clockApi
  const { refreshWeather } = weatherApi

  const streamApi = useHomeNpcStream(projectId, {
    filter,
    clock,
    pushFeed,
    applyClockPayload: clockApi.applyClockPayload,
    applyWeatherPayload: weatherApi.applyWeatherPayload,
    refreshWeather
  })
  const {
    sceneSize,
    statesMap,
    npcList,
    selectedRef,
    selectNpc,
    nameOf,
    loadOverview,
    loadMovements,
    connectStream,
    closeStream
  } = streamApi

  // ==================== 状态 ====================
  const loaded = ref(false)

  /**
   * 首屏地图数据加载状态（P0-2）：
   * - loading：首次加载中（v-loading 已覆盖，不弹卡）
   * - ok：地图数据就绪（有区域/建筑/住所任一项）
   * - empty：地图加载成功但世界未初始化（无任何布局数据）
   * - error：地图接口失败（显示错误 + 重试）
   */
  const mapLoadState = ref('loading')
  const mapLoadError = ref('')
  /** 时钟暂停提示是否被用户手动关闭（会话内） */
  const pausedHintDismissed = ref(false)

  /** 世界地图（中心化坐标，home.js 已换算） */
  const regions = ref([])
  const roads = ref([])
  const placements = ref([])
  const homes = ref([])

  /** 图层筛选 */
  const showLayers = reactive({ roads: true, buildings: true, homes: true, npcs: true })

  /** 地点表（world-locations：名称/类型/简介/重要度） */
  const worldLocations = ref([])

  /** 抽屉开关 */
  const interveneOpen = ref(false)
  const roleplayOpen = ref(false)

  /** 地点选中态 */
  const activeLocationId = ref(null)
  const locationDetail = ref(null)

  /** 干预 busy 态 */
  const talking = ref(false)
  const acting = ref(false)
  const injecting = ref(false)
  const rtBusy = ref(false)

  /** 实时决策激活状态 */
  const rtDecision = reactive({ active: false, manualEnabled: false, sandboxActive: false, evolutionActive: false })

  /** 宏观 + 曲线 */
  const macro = ref(null)
  const macroEvents = ref([])
  const mesoGroups = ref([])
  const emergenceEvents = ref([])
  const curveData = ref([])
  const curveOpen = ref(false)
  let macroTimer = null

  /** AI 运行状态（顶栏/右栏共用轮询快照） */
  const aiWindow = 30
  const aiRuntime = useAiRuntime(() => projectId)

  // ==================== 派生 ====================

  /**
   * 首屏阻塞态提示（P0-2 保留：世界未初始化 / 地图加载失败）。
   * <p>拆分：**时钟暂停不再走这里**——它原来是一张盖住地图正中的大卡（240×300），
   * 世界一停就把地图挡掉一半；现改为地图顶部一条紧凑横幅（见 pausedBanner），
   * 只有「没有地图内容可看」的阻塞态才继续居中提示。</p>
   */
  const homeStatus = computed(() => {
    // ① 地图接口失败：错误 + 重试
    if (mapLoadState.value === 'error') {
      return {
        kind: 'error',
        icon: '⚠️',
        title: '世界地图加载失败',
        desc: mapLoadError.value || '暂时无法获取世界地图，请检查网络后重试。',
        action: '重新加载',
        run: reloadMap
      }
    }
    // ② 世界未初始化：地图为空 → 引导去初始化
    if (mapLoadState.value === 'empty') {
      return {
        kind: 'uninit',
        icon: '🗺️',
        title: '世界尚未初始化',
        desc: '还没有生成世界地图与角色场景。初始化后，角色才会在这片大地上生活、移动。',
        action: '去初始化',
        run: goInit
      }
    }
    return null
  })

  /** 时钟暂停横幅（由居中大卡改为地图顶部紧凑横幅） */
  const pausedBanner = computed(() => {
    if (mapLoadState.value !== 'ok' || !clock.paused || pausedHintDismissed.value) return null
    return { time: clockText.value }
  })

  // ==================== 面板收放（数据栏太多 → 可一键收起，把画面还给地图） ====================
  const PANEL_KEY = 'holzyn-actor.home.panels.v1'
  /** 左栏（角色活动流）是否收起 */
  const leftCollapsed = ref(loadPanel('left'))
  /** 右栏（世界演化）是否收起 */
  const rightCollapsed = ref(loadPanel('right'))

  function loadPanel(side) {
    try {
      const raw = localStorage.getItem(PANEL_KEY)
      if (raw) return !!JSON.parse(raw)[side]
    } catch (_) {
      /* 忽略 */
    }
    return false
  }
  function savePanels() {
    try {
      localStorage.setItem(PANEL_KEY, JSON.stringify({ left: leftCollapsed.value, right: rightCollapsed.value }))
    } catch (_) {
      /* 忽略 */
    }
  }
  function toggleLeftPanel() {
    leftCollapsed.value = !leftCollapsed.value
    savePanels()
  }
  function toggleRightPanel() {
    rightCollapsed.value = !rightCollapsed.value
    savePanels()
  }

  // ==================== 地图 / 天气 / 地点加载 ====================

  /** 世界地图：区域/道路/建筑/住所（home.js 已换算中心化坐标） */
  async function loadWorldMap() {
    mapLoadState.value = 'loading'
    mapLoadError.value = ''
    try {
      const m = await fetchHomeWorldMap(projectId)
      if (m?.sceneSize) sceneSize.value = m.sceneSize
      regions.value = m.regions || []
      roads.value = m.roads || []
      placements.value = m.placements || []
      homes.value = m.homes || []
      // 世界未初始化 = 地图加载成功但没有任何布局数据（区域/建筑/住所全空）
      mapLoadState.value = regions.value.length || placements.value.length || homes.value.length ? 'ok' : 'empty'
    } catch (e) {
      mapLoadState.value = 'error'
      mapLoadError.value = e?.message || '加载世界地图失败'
    }
  }

  /** P0-2：地图加载失败后的「重新加载」（地图 + 在途移动一起重拉） */
  async function reloadMap() {
    await loadWorldMap()
    await loadMovements()
  }

  /** P0-2：去初始化 → 进入世界初始化页（独立全屏，6 步工作流；默认「跳过已生成」幂等模式） */
  function goInit() {
    router.push(`/world/${projectId}/init`)
  }

  /** 并行加载天气与地点表 */
  async function loadWeatherAndLocations() {
    await refreshWeather()
    try {
      worldLocations.value = (await fetchWorldLocations(projectId)) || []
    } catch (_) {
      worldLocations.value = []
    }
  }

  // ==================== 拾取交互 ====================

  function selectNpcByName(name) {
    const hit = Object.values(statesMap).find((n) => (n.npcName || '') === name)
    if (hit) {
      selectNpc(hit.npcRef)
      locationDetail.value = null
    }
  }

  function onPickNpc(npcRef) {
    selectNpc(npcRef)
    locationDetail.value = null
  }
  function onPickEmpty() {
    selectedRef.value = null
    locationDetail.value = null
    activeLocationId.value = null
  }

  /**
   * 新地图点选要素 → 地点详情卡。
   *
   * <p>新图的要素（建筑/农田/林地/码头…）是**米坐标 + 语义标签**，不再有旧图的 region/placement
   * 三套模型。这里把要素就地摊成详情卡能显示的最小集：名字、类别、一句构成说明（语义 + 层数 + 尺寸）。
   * 若要素带 locationCode 且能对上世界地点表，则补上它的简介——那条链路（地点 → 在场角色）
   * 要等 M7 把 actor 的位置锚到要素上才通，现在只取静态字段。</p>
   *
   * @param {object} f /map/bundle 里的单个 feature
   */
  function onPickMapFeature(f) {
    if (!f) return onPickEmpty()
    selectedRef.value = null
    activeLocationId.value = null
    const loc = f.locationCode ? matchWorldLocation(f.locationCode) : null
    // semantic 是摆放器写下的**结构化标注**（一般是 {"compound":true,"part":0} 这类内部字段），
    // 直接 join 进文案会把 JSON 摆在用户脸上，所以只接受"看起来是人话"的字符串。
    const semanticText =
      typeof f.semantic === 'string' && f.semantic && !f.semantic.trim().startsWith('{') ? f.semantic : ''
    const parts = [
      semanticText,
      f.category,
      f.floors ? `${f.floors} 层` : '',
      f.w && f.d ? `${Math.round(f.w)}×${Math.round(f.d)} 米` : ''
    ]
    locationDetail.value = {
      name: f.name || (loc && loc.name) || f.code || '未知之地',
      type: f.category || (loc && loc.type) || '',
      intro: [loc?.intro, parts.filter(Boolean).join(' · ')].filter(Boolean).join('　'),
      nearby: [],
      homes: [],
      placements: []
    }
  }

  /**
   * 地图首次渲染就绪 → 结束"地图加载中"的阻塞态。
   *
   * <p>新地图自己拉数据，父组件的 mapLoadState 是旧管线（/world-map）留下的三态机。
   * 这里把"就绪"回写进去，避免旧的空态/错误卡盖在新地图上。</p>
   */
  function onMapReady() {
    mapLoadState.value = 'ok'
    mapLoadError.value = ''
  }

  /** 点击区域 → 地点详情卡（world-map/location/{id}） */
  async function onPickRegion(r) {
    activeLocationId.value = r.locationId
    selectedRef.value = null
    try {
      const detail = await fetchHomeLocationDetail(projectId, r.locationId)
      // 在场角色：detail.characters 为名称数组（服务端按 actor_profile.location_id）
      locationDetail.value = {
        ...detail,
        name: detail.name || r.name,
        nearby: detail.characters || []
      }
    } catch (_) {
      // 详情接口失败降级：仅区域信息 + 本地就近匹配
      locationDetail.value = {
        name: r.name,
        type: '',
        intro: r.regionDesc || '',
        nearby: nearbyNpcNames(r)
      }
    }
  }

  /** 点击建筑 → 地点详情卡（按摆放名匹配地点表 + 就近 NPC） */
  function onPickPlacement(p) {
    // 旧 WorldMap2D 时代用它把像素坐标换算成米坐标；新地图管线已中心化换算，这里保留取值口径
    const _size = validSceneSize(sceneSize.value)
    const px = p.posX,
      pz = p.posZ
    const loc = matchWorldLocation(p.name)
    const nearby = []
    for (const n of Object.values(statesMap)) {
      if (n.posX == null || n.posZ == null) continue
      if (Math.hypot(n.posX - px, n.posZ - pz) <= 10) nearby.push(n.npcName || n.npcRef)
    }
    locationDetail.value = {
      name: loc ? loc.name : p.name || '未知位置',
      type: loc ? loc.type : p.category || '',
      intro: loc ? loc.intro : '',
      nearby
    }
    activeLocationId.value = null
  }

  /** 点击住所 → 详情卡（名称 + 住户名单） */
  function onPickHome(h) {
    activeLocationId.value = null
    locationDetail.value = {
      name: h.name || '住所',
      type: '住所',
      intro: `${h.locationName || ''}${h.region ? ' · ' + h.region : ''}${h.note ? ' · ' + h.note : ''}`,
      nearby: (h.members || []).map((m) => m.characterName || m.characterRef)
    }
  }

  /** 区域内就近 NPC 名称（详情接口失败降级） */
  function nearbyNpcNames(r) {
    const names = []
    for (const n of Object.values(statesMap)) {
      if (n.posX == null || n.posZ == null) continue
      if (Math.hypot(n.posX - r.centerX, n.posZ - r.centerZ) <= (Number(r.radius) || 0) + 1) {
        names.push(n.npcName || n.npcRef)
      }
    }
    return names
  }

  function matchWorldLocation(name) {
    const list = worldLocations.value || []
    if (!list.length || !name) return null
    const hit = list.find((l) => l.name === name)
    if (hit) return hit
    return list.find((l) => (l.name && name.includes(l.name)) || (l.name && l.name.includes(name))) || null
  }

  function validSceneSize(v) {
    const n = Number(v)
    return Number.isFinite(n) && n >= 100 ? n : 500
  }

  // ==================== 干预 ====================

  async function doTalk({ npcRef, content }) {
    if (!npcRef || !content) return
    talking.value = true
    try {
      const res = await sandboxInterveneTalk(projectId, { npcRef, content })
      pushFeed('talk', '插话', `你对${nameOf(npcRef)}说：${content}`)
      ElMessage.success(res?.message || '插话已发送')
    } catch (e) {
      ElMessage.error(e.message || '插话失败')
    } finally {
      talking.value = false
    }
  }

  async function doAction(npcRef) {
    if (!npcRef) return
    acting.value = true
    try {
      const res = await sandboxInterveneAction(projectId, { npcRef, reason: '新首页手动触发' })
      pushFeed('action', '行动', `${nameOf(npcRef)} 触发行动（${res.status || 'planned'}）`)
      ElMessage.success(`已触发 ${nameOf(npcRef)} 的行动（${res.status || 'planned'}）`)
    } catch (e) {
      ElMessage.error(e.message || '触发行动失败')
    } finally {
      acting.value = false
    }
  }

  async function doEvent(content) {
    if (!content) return
    injecting.value = true
    try {
      const ev = await sandboxInterveneEvent(projectId, { content })
      pushFeed('event', '注入', `事件已注入：${content}`)
      ElMessage.success(`事件 #${ev?.id ?? ''} 已注入世界`)
    } catch (e) {
      ElMessage.error(e.message || '事件注入失败')
    } finally {
      injecting.value = false
    }
  }

  /** 沙盘「问问助手」：把选中角色上下文带入助手提问（唤起全局助手侧边栏，问题带 npcRef 提升实体解析鲁棒性）。 */
  function askAssistantAbout(npcRef) {
    const npc = npcList.value.find((n) => n.npcRef === npcRef)
    const name = npc?.npcName || npcRef || '这个角色'
    askAssistant(`讲讲${name}（${npcRef}）现在的情况`)
  }

  // ==================== 实时决策 ====================

  async function activateSandbox() {
    try {
      const st = await setRealtimeDecision(projectId, { action: 'open', reason: 'sandbox' })
      applyRtState(st)
      pushFeed('clock', '实时决策', '世界已开始运行')
    } catch (_) {
      /* 静默 */
    }
  }

  async function deactivateSandbox() {
    try {
      const st = await setRealtimeDecision(projectId, { action: 'close', reason: 'sandbox' })
      applyRtState(st)
    } catch (_) {
      /* 静默 */
    }
  }

  async function toggleRtManual(enabled) {
    rtBusy.value = true
    try {
      const st = await setRealtimeDecision(projectId, { action: 'set', enabled })
      applyRtState(st)
      pushFeed('clock', '实时决策', enabled ? '手动常开：世界持续推进' : '手动关闭：仅页面打开时世界推进')
    } catch (e) {
      ElMessage.error(e.message || '实时决策开关操作失败')
    } finally {
      rtBusy.value = false
    }
  }

  function applyRtState(st) {
    if (!st) return
    rtDecision.active = !!st.active
    rtDecision.manualEnabled = !!st.manualEnabled
    rtDecision.sandboxActive = !!st.sandboxActive
    rtDecision.evolutionActive = !!st.evolutionActive
  }

  // ==================== 宏观 + 曲线 ====================

  async function loadMacro() {
    try {
      macro.value = await fetchMacroState(projectId)
    } catch (_) {
      /* 未初始化静默 */
    }
    try {
      macroEvents.value = (await fetchMacroEvents(projectId, { limit: 6 })) || []
    } catch (_) {
      macroEvents.value = []
    }
    try {
      mesoGroups.value = ((await fetchMacroGroups(projectId)) || []).slice(0, 6)
    } catch (_) {
      mesoGroups.value = []
    }
    try {
      emergenceEvents.value = (await fetchMacroEmergence(projectId, { limit: 5 })) || []
    } catch (_) {
      emergenceEvents.value = []
    }
  }

  async function toggleCurve() {
    curveOpen.value = !curveOpen.value
    if (curveOpen.value && !curveData.value.length) {
      try {
        const snap = await fetchMacroSnapshots(projectId, { limit: 30 })
        curveData.value = Array.isArray(snap) ? snap : []
      } catch (_) {
        curveData.value = []
      }
    }
  }

  // ==================== 初始化 + SSE ====================

  onMounted(async () => {
    await Promise.all([loadOverview(), loadWorldMap(), loadMovements(), loadWeatherAndLocations()])
    connectStream()
    seedFeed()
    startClockTick()
    refreshClockAnchor()
    activateSandbox()
    loadMacro()
    macroTimer = setInterval(loadMacro, 60000)
    loaded.value = true
  })

  onBeforeUnmount(() => {
    closeStream()
    if (macroTimer) {
      clearInterval(macroTimer)
      macroTimer = null
    }
    stopClockTick()
    deactivateSandbox()
  })

  return {
    // 时钟域
    ...clockApi,
    // 天气域
    ...weatherApi,
    // 角色实时域
    ...streamApi,
    // 站点级
    filter,
    loaded,
    feed,
    leftCollapsed,
    rightCollapsed,
    toggleLeftPanel,
    toggleRightPanel,
    mapLoadState,
    mapLoadError,
    pausedHintDismissed,
    showLayers,
    regions,
    roads,
    placements,
    homes,
    worldLocations,
    interveneOpen,
    roleplayOpen,
    activeLocationId,
    locationDetail,
    rtDecision,
    rtBusy,
    macro,
    macroEvents,
    mesoGroups,
    emergenceEvents,
    curveData,
    curveOpen,
    aiWindow,
    aiRuntime,
    homeStatus,
    pausedBanner,
    loadWorldMap,
    reloadMap,
    goInit,
    loadWeatherAndLocations,
    selectNpcByName,
    onPickNpc,
    onPickEmpty,
    onPickMapFeature,
    onMapReady,
    onPickRegion,
    onPickPlacement,
    onPickHome,
    nearbyNpcNames,
    matchWorldLocation,
    validSceneSize,
    doTalk,
    doAction,
    doEvent,
    askAssistantAbout,
    activateSandbox,
    deactivateSandbox,
    toggleRtManual,
    loadMacro,
    toggleCurve
  }
}
