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
 * World clock domain for the home page.
 *
 * Owns clock payloads, local interpolation, night darkness, pause and speed controls,
 * single-round advance and the world-running switch.
 */
import { computed, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  gameSecondNow,
  engineSecondNow,
  formatWorldTimeMinute,
  formatCompactDayTime,
  calendarNameOf
} from '@/shared/worldClock'
import { fetchWorldClock, sandboxInterveneClock } from '@/shared/api/home'

/** World clock state and intervention actions. */
export function useHomeClock(projectId, { pushFeed, refreshWeather, loadMovements }) {
  const { t } = useI18n()
  /** World clock. */
  const clock = reactive({
    gameDay: 1,
    gameHour: 0,
    gameSecond: 0,
    paused: 0,
    rate: 4,
    worldRunning: 1,
    gameTimeText: '',
    refRealTime: null,
    calendarName: null
  })
  /** Locally interpolated game second. */
  const liveGameSecond = ref(0)
  let clockTick = null

  /** Clock and advance busy flags. */
  const clockBusy = ref(false)
  const advancing = ref(false)

  /**
   * Night darkness from 0 to 1. The world clock stays authoritative; this only shapes
   * the overlaid tint: dark until 05:00, dawn until 06:00, day until 18:00, dusk until
   * 20:00, then dark again.
   */
  const nightAmount = computed(() => {
    const daySecond = (((Number(liveGameSecond.value) || 0) % 86400) + 86400) % 86400
    const hour = daySecond / 3600
    if (hour < 5) return 1
    if (hour < 6) return 1 - (hour - 5)
    if (hour < 18) return 0
    if (hour < 20) return (hour - 18) / 2
    return 1
  })

  /** Clock label: local interpolation, then backend text, then compact fallback. */
  const clockText = computed(() => {
    const gs = liveGameSecond.value
    if (clock.refRealTime != null && clock.rate) return formatWorldTimeMinute(gs, clock.calendarName)
    if (clock.gameTimeText) return clock.gameTimeText
    if (clock.gameDay != null) return formatCompactDayTime(gs || clock.gameSecond || 0)
    return '—'
  })

  // ==================== Clock ====================

  function applyClockPayload(data) {
    if (!data) return
    Object.assign(clock, data)
    const cal = data.calendarName || calendarNameOf(data.gameTimeText)
    if (cal) clock.calendarName = cal
    liveGameSecond.value = calcLiveGameSecond()
  }

  function calcLiveGameSecond() {
    if (clock.engineGameSecond != null) {
      return engineSecondNow(
        clock.engineGameSecond,
        clock.engineRefRealTime,
        clock.rate,
        clock.paused,
        clock.engineTickGameSeconds
      )
    }
    return gameSecondNow(clock.gameSecond, clock.refRealTime, clock.rate, clock.paused)
  }

  function startClockTick() {
    stopClockTick()
    clockTick = setInterval(() => {
      liveGameSecond.value = calcLiveGameSecond()
    }, 1000)
    liveGameSecond.value = calcLiveGameSecond()
  }

  function stopClockTick() {
    if (clockTick) {
      clearInterval(clockTick)
      clockTick = null
    }
  }

  async function refreshClockAnchor() {
    try {
      applyClockPayload(await fetchWorldClock(projectId))
    } catch (_) {
      /* A failed refresh is silent. */
    }
  }

  // ==================== Clock intervention ====================

  async function togglePause() {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { paused: !clock.paused })
      applyClockPayload(res?.clock || {})
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.clockFailed'))
    } finally {
      clockBusy.value = false
    }
  }

  /**
   * World-running switch. Off stops the engine for this project; on restores always-on
   * running and clears a pause so the switch cannot leave the world frozen.
   */
  async function onWorldRunningChange(v) {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { worldRunning: v ? 1 : 0, paused: v ? false : undefined })
      applyClockPayload(res?.clock || {})
      pushFeed(
        'clock',
        'narrative.badge.worldRun',
        v ? t('home.feed.worldRunningOn') : t('home.feed.worldRunningOff')
      )
      ElMessage.success(v ? t('home.toast.worldRunningOn') : t('home.toast.worldRunningOff'))
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.operationFailed'))
      refreshClockAnchor()
    } finally {
      clockBusy.value = false
    }
  }

  /** Start running and resume from the main button. */
  async function enableWorldRun() {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { worldRunning: 1, paused: false })
      applyClockPayload(res?.clock || {})
      pushFeed(
        'clock',
        'narrative.badge.worldRun',
        t('home.feed.worldRunningStarted')
      )
      ElMessage.success(t('home.toast.worldRunningStarted'))
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.operationFailed'))
      refreshClockAnchor()
    } finally {
      clockBusy.value = false
    }
  }

  async function advanceOne() {
    advancing.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { advance: true })
      pushFeed(
        'clock',
        'narrative.badge.advance',
        t('home.feed.advancedOneRound', { hours: res?.gameHour ?? '' })
      )
      refreshClockAnchor()
      refreshWeather()
      loadMovements()
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.advanceFailed'))
    } finally {
      advancing.value = false
    }
  }

  async function onRateChange(rate) {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { rate: Number(rate) })
      applyClockPayload(res?.clock || {})
      ElMessage.success(t('home.toast.rateSet', { rate: Number(rate) }))
    } catch (e) {
      ElMessage.error(e.message || t('home.toast.rateFailed'))
    } finally {
      clockBusy.value = false
    }
  }

  return {
    clock,
    liveGameSecond,
    clockText,
    nightAmount,
    clockBusy,
    advancing,
    applyClockPayload,
    startClockTick,
    stopClockTick,
    refreshClockAnchor,
    togglePause,
    onWorldRunningChange,
    enableWorldRun,
    advanceOne,
    onRateChange
  }
}
