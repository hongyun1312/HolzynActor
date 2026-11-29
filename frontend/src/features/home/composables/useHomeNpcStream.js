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
 * 新首页角色实时域（features/home/composables）。
 *
 * <p><b>为什么抽出来</b>：角色状态表、在途移动表、沙盘 SSE 的 13 事件分发（含 M2 npc:walking /
 * M3 npc:encounter）、以及「断线兜底的总览快照」是一个整体——它们共享同一套 upsert 语义
 * （ensureNpc / mergeInternalState / applyStates / upsertMovement）。原本这些夹在 NewHomeView.vue
 * 的取数与拾取交互之间，抽成单一域后「谁改角色状态」只有这里一处。</p>
 *
 * <p><b>纯提取</b>：事件分支顺序、兜底文案、失败策略与拆分前逐字一致；时钟/天气/事件流只通过
 * useHomeStation 注入的回调落地，本文件不直接改视图状态。</p>
 */
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { createSubscription } from '@/shared/sse/sseClient'
import { toDisplayText } from '@/shared/narrative/displayText'
import { fetchHomeMovements, fetchSandboxOverview, sandboxStreamUrl } from '@/shared/api/home'

/**
 * 角色实时状态、在途移动与 SSE 订阅。
 *
 * @param {number} projectId 项目 id
 * @param {object} deps 跨域依赖（由 useHomeStation 注入）
 * @param {import('vue').Ref<string>} deps.filter 左栏角色类型筛选（空 = 全部）
 * @param {object} deps.clock 世界时钟（**只读**：clock 事件用它判断暂停态是否翻转）
 * @param {(kind: string, badge: string, text: string) => void} deps.pushFeed 写入事件流
 * @param {(data: object) => void} deps.applyClockPayload 时钟载荷落地
 * @param {(data: object) => void} deps.applyWeatherPayload 天气载荷落地
 * @param {() => Promise<void>} deps.refreshWeather 天气重拉（世界帧事件）
 * @returns {object} 角色状态表 / 列表 / 在途移动 / SSE 生命周期
 */
export function useHomeNpcStream(
  projectId,
  { filter, clock, pushFeed, applyClockPayload, applyWeatherPayload, refreshWeather }
) {
  const liveConnected = ref(false)
  /** 世界地图尺度（米）：总览与沙盘初始化事件都会回写 */
  const sceneSize = ref(500)

  /** NPC 状态表：npcRef → 状态对象 */
  const statesMap = reactive({})

  /** 在途移动表（刷新/SSE walking 增量） */
  const movements = ref([])

  /** 选中角色（npcRef） */
  const selectedRef = ref(null)

  let sub = null

  // ==================== 派生 ====================

  /** 全部 NPC 状态列表（按引用排序） */
  const npcList = computed(() =>
    Object.values(statesMap)
      .filter((n) => (filter.value ? n.npcType === filter.value : true))
      .sort((a, b) => (a.npcRef < b.npcRef ? -1 : 1))
  )

  /** 选中 NPC */
  const selected = computed(() => (selectedRef.value ? statesMap[selectedRef.value] : null))

  /** 移动表 → 左栏移动中状态映射（npcRef → {targetLocationName, progress}） */
  const movingMap = computed(() => {
    const m = {}
    for (const mv of movements.value) {
      m[mv.npcRef] = { targetLocationName: mv.targetLocationName, progress: mv.progress }
    }
    return m
  })

  // ==================== 加载 ====================

  /** 初始总览：场景尺寸 + 全部 NPC 状态（SSE 断线兜底） */
  async function loadOverview() {
    try {
      const ov = await fetchSandboxOverview(projectId)
      if (ov?.mainScene?.sceneSize) sceneSize.value = ov.mainScene.sceneSize
      applyStates(ov?.states || [])
    } catch (e) {
      ElMessage.error(e.message || '加载沙盘失败')
    }
  }

  /** 在途移动列表 */
  async function loadMovements() {
    try {
      movements.value = await fetchHomeMovements(projectId)
    } catch (_) {
      movements.value = []
    }
  }

  // ==================== SSE ====================

  /** 订阅沙盘实时流（13 事件契约，含 M2 npc:walking 与 M3 npc:encounter） */
  function connectStream() {
    try {
      sub = createSubscription({
        url: sandboxStreamUrl(projectId),
        events: [
          'sandbox:init',
          'npc:moved',
          'npc:walking',
          'npc:arrived',
          'npc:state',
          'npc:thought',
          'npc:talk',
          'npc:join',
          'npc:leave',
          'scene:event',
          'clock',
          'weather',
          'npc:encounter'
        ],
        heartbeatTimeoutMs: 45000,
        onConnected: () => {
          liveConnected.value = true
        },
        onEvent: handleSseEvent,
        onError: () => {
          liveConnected.value = false
        },
        onGiveUp: () => {
          liveConnected.value = false
          ElMessage.warning('沙盘实时连接重试达上限，请刷新页面重连')
        }
      })
    } catch (_) {
      /* 连接失败静默 */
    }
  }

  /** 关闭实时流（页面卸载） */
  function closeStream() {
    if (sub) {
      sub.close()
      sub = null
    }
  }

  /** SSE 统一分发 */
  function handleSseEvent(name, data) {
    if (!data) return
    switch (name) {
      case 'sandbox:init': {
        if (data.mainScene?.sceneSize) sceneSize.value = data.mainScene.sceneSize
        if (data.clock) applyClockPayload(data.clock)
        applyStates(data.states || [])
        break
      }
      case 'npc:moved': {
        const npc = ensureNpc(data.npcRef)
        if (npc && Array.isArray(data.to) && data.to.length >= 3) {
          npc.moveState = 'walking'
          npc.posX = data.to[0]
          npc.posZ = data.to[2]
        }
        pushFeed('moved', '移动', `${npcName(npc)} 开始移动`)
        break
      }
      case 'npc:walking': {
        // M2：真实移动开始/途中（增量更新坐标 + 移动表）
        const npc = ensureNpc(data.npcRef)
        if (npc) {
          npc.moveState = 'walking'
          if (Array.isArray(data.from) && data.from.length >= 3) {
            npc.posX = data.from[0]
            npc.posZ = data.from[2]
          }
        }
        upsertMovement(data)
        pushFeed('moved', '移动', `${data.npcName || data.npcRef || ''} 正走向 ${data.targetLocationName || ''}`)
        break
      }
      case 'npc:arrived': {
        const npc = ensureNpc(data.npcRef)
        if (npc) {
          npc.moveState = 'idle'
          if (Array.isArray(data.pos) && data.pos.length >= 3) {
            npc.posX = data.pos[0]
            npc.posZ = data.pos[2]
            npc.heading = data.heading
          }
        }
        removeMovement(data.npcRef)
        pushFeed('arrived', '到达', `${npcName(npc)} 到达${data.locationName ? `（${data.locationName}）` : ''}`)
        break
      }
      case 'npc:state': {
        const npc = ensureNpc(data.npcRef)
        if (npc) {
          if (data.moveState != null) npc.moveState = data.moveState
          if (data.actionText != null) npc.actionText = toDisplayText(data.actionText)
          if (data.statusText != null) npc.statusText = toDisplayText(data.statusText)
          if (data.gameSecond != null) npc.gameSecond = data.gameSecond
          mergeInternalState(npc, data)
        }
        break
      }
      case 'npc:thought': {
        const npc = ensureNpc(data.npcRef)
        if (npc) {
          npc.thoughtText = data.text
          npc.thoughtSource = data.source
        }
        pushFeed('thought', '想法', `${npcName(npc)}：${data.text}`)
        break
      }
      case 'npc:talk': {
        pushFeed('talk', '对话', `${nameOf(data.npcRef)}：${data.text || ''}`)
        break
      }
      case 'npc:encounter': {
        // M3：途中相遇（移动者 vs 驻留者，greet 文本）
        const text = data.greet || data.message || ''
        if (text) pushFeed('talk', '相遇', text)
        break
      }
      case 'npc:join': {
        ensureNpc(data.npcRef, { npcType: data.npcType, npcName: data.name })
        pushFeed('join', '登场', `${data.name || data.npcRef} 进入场景`)
        break
      }
      case 'npc:leave': {
        delete statesMap[data.npcRef]
        if (selectedRef.value === data.npcRef) selectedRef.value = null
        pushFeed('leave', '退场', `${data.name || data.npcRef} 离开场景`)
        break
      }
      case 'scene:event': {
        const title = data.title || ''
        const content = data.content || ''
        if (data.kind === 'world_frame' && String(data.sourceKey || '').startsWith('frame:')) refreshWeather()
        pushFeed('event', '事件', `${title}${content ? ' — ' + content : ''}`)
        break
      }
      case 'clock': {
        const wasPaused = clock.paused
        applyClockPayload(data)
        if (wasPaused !== data.paused) pushFeed('clock', '时钟', data.paused ? '世界暂停' : '世界继续运行')
        break
      }
      case 'weather': {
        applyWeatherPayload(data)
        pushFeed('clock', '天气', data.message || `天气变化：${data.condition || ''}`)
        break
      }
      default:
        break
    }
  }

  // ==================== 状态管理 ====================

  function ensureNpc(npcRef, extra = {}) {
    if (!npcRef) return null
    if (!statesMap[npcRef]) {
      statesMap[npcRef] = reactive({
        npcRef,
        npcType: 'special',
        npcName: null,
        posX: null,
        posZ: null,
        heading: null,
        moveState: 'idle',
        actionText: '',
        statusText: '',
        thoughtText: '',
        thoughtSource: null,
        gameSecond: null,
        hunger: null,
        thirst: null,
        energy: null,
        bladder: null,
        health: null,
        mood: null,
        dominantEmotion: null,
        emotionIntensity: null,
        emotionPleasure: null,
        emotionArousal: null,
        emotionDominance: null,
        urgencyLevel: 0,
        urgencyText: '',
        ...extra
      })
    }
    if (extra.npcName) statesMap[npcRef].npcName = extra.npcName
    return statesMap[npcRef]
  }

  const INTERNAL_STATE_KEYS = [
    'hunger',
    'thirst',
    'energy',
    'bladder',
    'health',
    'mood',
    'dominantEmotion',
    'emotionIntensity',
    'emotionPleasure',
    'emotionArousal',
    'emotionDominance',
    'urgencyLevel',
    'urgencyText'
  ]

  function mergeInternalState(npc, data) {
    if (!npc || !data) return
    for (const k of INTERNAL_STATE_KEYS) if (data[k] != null) npc[k] = data[k]
  }

  function applyStates(states) {
    for (const s of states || []) {
      if (!s || !s.npcRef) continue
      ensureNpc(s.npcRef, { npcType: s.npcType, npcName: s.npcName })
      Object.assign(statesMap[s.npcRef], {
        posX: s.posX,
        posZ: s.posZ,
        heading: s.heading,
        moveState: s.moveState,
        actionText: toDisplayText(s.actionText),
        statusText: toDisplayText(s.statusText),
        thoughtText: toDisplayText(s.thoughtText),
        thoughtSource: s.thoughtSource,
        gameSecond: s.gameSecond
      })
      mergeInternalState(statesMap[s.npcRef], s)
    }
  }

  /** SSE walking 增量 → 移动表 upsert（无 from 时保留旧条目） */
  function upsertMovement(data) {
    const idx = movements.value.findIndex((m) => m.npcRef === data.npcRef)
    if (idx >= 0) {
      const old = movements.value[idx]
      movements.value.splice(idx, 1, {
        ...old,
        ...data,
        fromX: Array.isArray(data.from) && data.from.length >= 3 ? data.from[0] : old.fromX,
        fromZ: Array.isArray(data.from) && data.from.length >= 3 ? data.from[2] : old.fromZ,
        toX: Array.isArray(data.to) && data.to.length >= 3 ? data.to[0] : old.toX,
        toZ: Array.isArray(data.to) && data.to.length >= 3 ? data.to[2] : old.toZ
      })
    } else {
      movements.value.push({
        npcRef: data.npcRef,
        npcName: data.npcName,
        fromX: Array.isArray(data.from) && data.from.length >= 3 ? data.from[0] : null,
        fromZ: Array.isArray(data.from) && data.from.length >= 3 ? data.from[2] : null,
        toX: Array.isArray(data.to) && data.to.length >= 3 ? data.to[0] : null,
        toZ: Array.isArray(data.to) && data.to.length >= 3 ? data.to[2] : null,
        progress: data.progress != null ? data.progress : 0,
        targetLocationName: data.targetLocationName,
        reason: data.reason
      })
    }
  }

  function removeMovement(npcRef) {
    const idx = movements.value.findIndex((m) => m.npcRef === npcRef)
    if (idx >= 0) movements.value.splice(idx, 1)
  }

  // ==================== 拾取交互 ====================

  function selectNpc(npcRef) {
    selectedRef.value = selectedRef.value === npcRef ? null : npcRef
  }

  // ==================== 工具 ====================

  function npcName(npc) {
    return npc?.npcName || npc?.npcRef || ''
  }
  function nameOf(npcRef) {
    return statesMap[npcRef]?.npcName || npcRef || ''
  }

  return {
    liveConnected,
    sceneSize,
    statesMap,
    movements,
    selectedRef,
    selected,
    npcList,
    movingMap,
    loadOverview,
    loadMovements,
    connectStream,
    closeStream,
    selectNpc,
    npcName,
    nameOf
  }
}
