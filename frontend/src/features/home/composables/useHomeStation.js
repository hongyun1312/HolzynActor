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
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { useAiRuntime } from '@/shared/layout/useAiRuntime'
import { fetchWorldEvents } from '@/shared/api/world'
import { buildWorldFeed, clipSentence, stripInternal } from '@/shared/narrative/worldFeed'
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
import { mapCategoryLabel } from '../homeLabels'

/**
 * 新首页站点状态与动作。
 *
 * @param {number} projectId 项目 id
 * @returns {object} 时钟 / 天气 / 角色实时 / 地图 / 地点 / 干预 / 宏观 / 面板的合并视图接口
 */
export function useHomeStation(projectId) {
  const router = useRouter()
  const { t } = useI18n()

  // ==================== 事件流 ====================
  /** 事件流 */
  const feed = ref([])

  function nowTime() {
    const d = new Date()
    return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  }

  /**
   * Rows that belong to the page's controls, not to the day's story: the header already shows the
   * clock and the pause state, so repeating them here only pushes real events out of the column.
   */
  const FEED_SKIP_KINDS = new Set(['clock'])

  /**
   * One feed row: engine annotations removed, failure marks dropped, clipped to a readable sentence.
   *
   * The seeded history already went through this treatment, but live rows arrive straight from the
   * event bus, so a reader saw "（未成）", "(目标：…)" and 200-character first-person plans next to
   * short narrative lines — the same page reading like two different products.
   */
  function tidyFeedText(text) {
    return clipSentence(
      stripInternal(String(text || ''))
        .replace(/[（(]未成[）)]/g, '')
        .replace(/\s*[—－]\s*$/, '')
        .trim()
    )
  }

  function pushFeed(kind, badgeKey, text) {
    if (FEED_SKIP_KINDS.has(kind)) return
    const clean = tidyFeedText(text)
    if (!clean) return
    const last = feed.value[feed.value.length - 1]
    if (last && last.text === clean) return
    feed.value.push({
      kind,
      badgeKey: badgeKey || null,
      badge: badgeKey ? t(badgeKey) : kind,
      text: clean,
      time: nowTime()
    })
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
        feed.value.push({
          kind: 'event',
          badgeKey: it.badgeKey,
          badge: it.badge,
          text: it.text,
          time: it.time
        })
      }
    } catch (_) {
      /* 历史事件取不到不影响实时流 */
    }
  }

  // ==================== 子域 composable ====================
  /** Character type filter for the roster; empty means all. */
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

  /** Map load state: loading, ok, empty (uninitialized world) or error. */
  const mapLoadState = ref('loading')
  const mapLoadError = ref('')
  /** Whether the pause hint was dismissed for this session. */
  const pausedHintDismissed = ref(false)

  /** World map data in centered coordinates. */
  const regions = ref([])
  const roads = ref([])
  const placements = ref([])
  const homes = ref([])

  /** Layer switches. */
  const showLayers = reactive({ roads: true, buildings: true, homes: true, npcs: true })

  /** World location table. */
  const worldLocations = ref([])

  /** Drawer switches. */
  const interveneOpen = ref(false)
  const roleplayOpen = ref(false)

  /** Selected location state. */
  const activeLocationId = ref(null)
  const locationDetail = ref(null)

  /** Intervention busy flags. */
  const talking = ref(false)
  const acting = ref(false)
  const injecting = ref(false)
  const rtBusy = ref(false)

  /** Realtime decision state. */
  const rtDecision = reactive({ active: false, manualEnabled: false, sandboxActive: false, evolutionActive: false })

  /** Macro state and curves. */
  const macro = ref(null)
  const macroEvents = ref([])
  const mesoGroups = ref([])
  const emergenceEvents = ref([])
  const curveData = ref([])
  const curveOpen = ref(false)
  let macroTimer = null

  /** Shared AI runtime snapshot. */
  const aiWindow = 30
  const aiRuntime = useAiRuntime(() => projectId)

  // ==================== 派生 ====================

  /** Blocking status card; only missing or failed maps appear here. */
  const homeStatus = computed(() => {
    // ① 地图接口失败：错误 + 重试
    if (mapLoadState.value === 'error') {
      return {
        kind: 'error',
        icon: '⚠️',
         title: t('home.status.mapErrorTitle'),
         desc: mapLoadError.value || t('home.status.mapErrorDesc'),
         action: t('home.status.reload'),
        run: reloadMap
      }
    }
    // ② 世界未初始化：地图为空 → 引导去初始化
    if (mapLoadState.value === 'empty') {
      return {
        kind: 'uninit',
        icon: '🗺️',
        title: t('home.status.uninitTitle'),
        desc: t('home.status.uninitDesc'),
        action: t('home.status.goInit'),
        run: goInit
      }
    }
    return null
  })

  /** Pause banner data. */
  const pausedBanner = computed(() => {
    if (mapLoadState.value !== 'ok' || !clock.paused || pausedHintDismissed.value) return null
    return { time: clockText.value }
  })

  // ==================== Panel collapse ====================
  const PANEL_KEY = 'holzyn-actor.home.panels.v1'
  /** Whether the character activity panel is collapsed. */
  const leftCollapsed = ref(loadPanel('left'))
  /** Whether the world evolution panel is collapsed. */
  const rightCollapsed = ref(loadPanel('right'))

  function loadPanel(side) {
    try {
      const raw = localStorage.getItem(PANEL_KEY)
      if (raw) return !!JSON.parse(raw)[side]
    } catch (_) {
      /* Ignore unavailable storage. */
    }
    return false
  }
  function savePanels() {
    try {
      localStorage.setItem(PANEL_KEY, JSON.stringify({ left: leftCollapsed.value, right: rightCollapsed.value }))
    } catch (_) {
      /* Ignore unavailable storage. */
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

  /** World map: areas, roads, buildings and homes. */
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
      // A successful empty map means the world has no layout data yet.
      mapLoadState.value = regions.value.length || placements.value.length || homes.value.length ? 'ok' : 'empty'
    } catch (e) {
      mapLoadState.value = 'error'
      mapLoadError.value = e?.message || t('home.map.errors.loadFailed')
    }
  }

  /** Reload the map and in-transit movements after a failure. */
  async function reloadMap() {
    await loadWorldMap()
    await loadMovements()
  }

  /** Open the world setup page. */
  function goInit() {
    router.push(`/world/${projectId}/init`)
  }

  /** Load weather and world locations. */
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

  /** Turn a picked map feature into the minimal location detail card. */
  function onPickMapFeature(f) {
    if (!f) return onPickEmpty()
    selectedRef.value = null
    activeLocationId.value = null
    const loc = f.locationCode ? matchWorldLocation(f.locationCode) : null
    // Ignore structured placement annotations; only human-readable strings belong in the card.
    const semanticText =
      typeof f.semantic === 'string' && f.semantic && !f.semantic.trim().startsWith('{') ? f.semantic : ''
    const category = mapCategoryLabel(f.category, t)
    const parts = [
      semanticText,
      category,
      f.floors ? t('home.map.floors', { count: f.floors }) : '',
      f.w && f.d
        ? t('home.map.sizeMeters', {
            width: Math.round(f.w),
            height: Math.round(f.d)
          })
        : ''
    ]
    locationDetail.value = {
      name: f.name || (loc && loc.name) || f.code || t('home.map.unknownPlace'),
      type: category || (loc && loc.type) || '',
      intro: [loc?.intro, parts.filter(Boolean).join(' · ')].filter(Boolean).join(' · '),
      nearby: [],
      homes: [],
      placements: []
    }
  }

  /** Mark the map ready once it renders, bypassing the legacy empty and error cards. */
  function onMapReady() {
    mapLoadState.value = 'ok'
    mapLoadError.value = ''
  }

  /** Picked area to location detail card. */
  async function onPickRegion(r) {
    activeLocationId.value = r.locationId
    selectedRef.value = null
    try {
      const detail = await fetchHomeLocationDetail(projectId, r.locationId)
      // detail.characters is an array of names.
      locationDetail.value = {
        ...detail,
        name: detail.name || r.name,
        nearby: detail.characters || []
      }
    } catch (_) {
      // Fall back to area data and a local proximity match.
      locationDetail.value = {
        name: r.name,
        type: '',
        intro: r.regionDesc || '',
        nearby: nearbyNpcNames(r)
      }
    }
  }

  /** Picked building to location detail card. */
  function onPickPlacement(p) {
    // Coordinates are already centered by the new map pipeline.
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
      name: loc ? loc.name : p.name || t('home.map.unknownLocation'),
      type: loc ? loc.type : mapCategoryLabel(p.category, t) || '',
      intro: loc ? loc.intro : '',
      nearby
    }
    activeLocationId.value = null
  }

  /** Picked home to detail card. */
  function onPickHome(h) {
    activeLocationId.value = null
    locationDetail.value = {
      name: h.name || t('home.map.residence'),
      type: t('home.map.residence'),
      intro: `${h.locationName || ''}${h.region ? ' · ' + h.region : ''}${h.note ? ' · ' + h.note : ''}`,
      nearby: (h.members || []).map((m) => m.characterName || m.characterRef)
    }
  }

  /** Nearby character names for a fallback detail card. */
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

  // ==================== Intervention ====================

  async function doTalk({ npcRef, content }) {
    if (!npcRef || !content) return
    talking.value = true
    try {
      await sandboxInterveneTalk(projectId, { npcRef, content })
      pushFeed(
        'talk',
        'narrative.badge.interject',
        t('home.feed.youSaidTo', { name: nameOf(npcRef), content })
      )
      ElMessage.success(t('home.toast.talkSent'))
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.talkFailed'))
    } finally {
      talking.value = false
    }
  }

  async function doAction(npcRef) {
    if (!npcRef) return
    acting.value = true
    try {
      const res = await sandboxInterveneAction(projectId, {
        npcRef,
        reason: t('home.actions.manualActionReason')
      })
      const status = res.status || 'planned'
      pushFeed(
        'action',
        'narrative.badge.action',
        t('home.feed.actionTriggered', { name: nameOf(npcRef), status })
      )
      ElMessage.success(
        t('home.toast.actionTriggered', { name: nameOf(npcRef), status })
      )
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.actionFailed'))
    } finally {
      acting.value = false
    }
  }

  async function doEvent(content) {
    if (!content) return
    injecting.value = true
    try {
      const ev = await sandboxInterveneEvent(projectId, { content })
      pushFeed(
        'event',
        'narrative.badge.injected',
        t('home.feed.injectedEvent', { content })
      )
      ElMessage.success(t('home.toast.eventInjected', { id: ev?.id ?? '' }))
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.eventInjectFailed'))
    } finally {
      injecting.value = false
    }
  }

  /** Ask the assistant about a character, including the reference for entity resolution. */
  function askAssistantAbout(npcRef) {
    const npc = npcList.value.find((n) => n.npcRef === npcRef)
    const name = npc?.npcName || npcRef || t('home.activity.specialGroup')
    askAssistant(t('home.assistant.aboutCharacter', { name, ref: npcRef }))
  }

  // ==================== 实时决策 ====================

  async function activateSandbox() {
    try {
      const st = await setRealtimeDecision(projectId, { action: 'open', reason: 'sandbox' })
      applyRtState(st)
      pushFeed('clock', 'narrative.badge.realtime', t('home.feed.realtimeStarted'))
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
      pushFeed(
        'clock',
        'narrative.badge.realtime',
        enabled ? t('home.feed.realtimeManualOn') : t('home.feed.realtimeManualOff')
      )
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.rtToggleFailed'))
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
