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
 * Character realtime domain for the home page.
 *
 * Character state, in-transit movement, the sandbox SSE stream and the overview fallback
 * share one set of upsert rules, so all writes to character state happen here.
 */
import { computed, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { createSubscription } from '@/shared/sse/sseClient'
import { toDisplayText } from '@/shared/narrative/displayText'
import { fetchHomeMovements, fetchSandboxOverview, sandboxStreamUrl } from '@/shared/api/home'
import { weatherConditionLabel } from '../homeLabels'

/** Character state, in-transit movement and the sandbox SSE subscription. */
export function useHomeNpcStream(
  projectId,
  { filter, clock, pushFeed, applyClockPayload, applyWeatherPayload, refreshWeather }
) {
  const { t } = useI18n()
  const liveConnected = ref(false)
  /** World map size in meters, refreshed by overview and init events. */
  const sceneSize = ref(500)

  /** Character states keyed by npcRef. */
  const statesMap = reactive({})

  /** In-transit movement, refreshed by snapshots and walking events. */
  const movements = ref([])

  /** Selected character reference. */
  const selectedRef = ref(null)

  let sub = null

  // ==================== 派生 ====================

  /** All visible character states, sorted by reference. */
  const npcList = computed(() =>
    Object.values(statesMap)
      .filter((n) => (filter.value ? n.npcType === filter.value : true))
      .sort((a, b) => (a.npcRef < b.npcRef ? -1 : 1))
  )

  /** Selected character, or null. */
  const selected = computed(() => (selectedRef.value ? statesMap[selectedRef.value] : null))

  /** Movement lookup for the roster. */
  const movingMap = computed(() => {
    const m = {}
    for (const mv of movements.value) {
      m[mv.npcRef] = { targetLocationName: mv.targetLocationName, progress: mv.progress }
    }
    return m
  })

  // ==================== 加载 ====================

  /** Initial overview: scene size and all character states. */
  async function loadOverview() {
    try {
      const ov = await fetchSandboxOverview(projectId)
      if (ov?.mainScene?.sceneSize) sceneSize.value = ov.mainScene.sceneSize
      applyStates(ov?.states || [])
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.sandboxLoadFailed'))
    }
  }

  /** In-transit movements. */
  async function loadMovements() {
    try {
      movements.value = await fetchHomeMovements(projectId)
    } catch (_) {
      movements.value = []
    }
  }

  // ==================== SSE ====================

  /** Subscribe to the sandbox realtime stream. */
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
          ElMessage.warning(t('home.toast.streamGaveUp'))
        }
      })
    } catch (_) {
      /* A failed connection is silent. */
    }
  }

  /** Close the stream on unmount. */
  function closeStream() {
    if (sub) {
      sub.close()
      sub = null
    }
  }

  /** Dispatch sandbox SSE events. */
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
        pushFeed(
          'moved',
          'narrative.badge.moved',
          t('narrative.feed.startedMoving', {
            name: npcName(npc) || data.npcRef || t('narrative.feed.unknownCharacter')
          })
        )
        break
      }
      case 'npc:walking': {
        // Movement started or progressed: update coordinates and the movement table.
        const npc = ensureNpc(data.npcRef)
        if (npc) {
          npc.moveState = 'walking'
          if (Array.isArray(data.from) && data.from.length >= 3) {
            npc.posX = data.from[0]
            npc.posZ = data.from[2]
          }
        }
        upsertMovement(data)
        pushFeed(
          'moved',
          'narrative.badge.walking',
          t('narrative.feed.walkingTo', {
            name:
              data.npcName || data.npcRef || t('narrative.feed.unknownCharacter'),
            target: data.targetLocationName || t('narrative.feed.somewhere')
          })
        )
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
        pushFeed(
          'arrived',
          'narrative.badge.arrived',
          data.locationName
            ? t('narrative.feed.arrivedAt', {
                name: npcName(npc) || data.npcRef || t('narrative.feed.unknownCharacter'),
                place: data.locationName
              })
            : t('narrative.feed.arrived', {
                name: npcName(npc) || data.npcRef || t('narrative.feed.unknownCharacter')
              })
        )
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
        pushFeed(
          'thought',
          'narrative.badge.thought',
          t('narrative.feed.spokenLine', {
            name: npcName(npc) || data.npcRef || t('narrative.feed.unknownCharacter'),
            text: data.text
          })
        )
        break
      }
      case 'npc:talk': {
        pushFeed(
          'talk',
          'narrative.badge.talk',
          t('narrative.feed.spokenLine', {
            name: nameOf(data.npcRef) || data.npcRef || t('narrative.feed.unknownCharacter'),
            text: data.text || ''
          })
        )
        break
      }
      case 'npc:encounter': {
        // Encounters on the move carry their greeting as world text.
        const text = data.greet || data.message || ''
        if (text) pushFeed('talk', 'narrative.badge.encounter', text)
        break
      }
      case 'npc:join': {
        ensureNpc(data.npcRef, { npcType: data.npcType, npcName: data.name })
        pushFeed(
          'join',
          'narrative.badge.join',
          t('narrative.feed.enteredScene', {
            name: data.name || data.npcRef || t('narrative.feed.unknownCharacter')
          })
        )
        break
      }
      case 'npc:leave': {
        delete statesMap[data.npcRef]
        if (selectedRef.value === data.npcRef) selectedRef.value = null
        pushFeed(
          'leave',
          'narrative.badge.leave',
          t('narrative.feed.leftScene', {
            name: data.name || data.npcRef || t('narrative.feed.unknownCharacter')
          })
        )
        break
      }
      case 'scene:event': {
        const title = data.title || ''
        const content = data.content || ''
        if (data.kind === 'world_frame' && String(data.sourceKey || '').startsWith('frame:')) refreshWeather()
        pushFeed(
          'event',
          'narrative.badge.event',
          content ? t('narrative.feed.eventWithContent', { title, content }) : title
        )
        break
      }
      case 'clock': {
        const wasPaused = clock.paused
        applyClockPayload(data)
        if (wasPaused !== data.paused) {
          pushFeed(
            'clock',
            'narrative.badge.clock',
            data.paused ? t('narrative.feed.worldPaused') : t('narrative.feed.worldContinued')
          )
        }
        break
      }
      case 'weather': {
        applyWeatherPayload(data)
        pushFeed(
          'clock',
          'narrative.badge.weather',
          t('narrative.feed.weatherChanged', {
            condition:
              weatherConditionLabel(data.condition, t) ||
              data.condition ||
              t('home.weather.unknown')
          })
        )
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
