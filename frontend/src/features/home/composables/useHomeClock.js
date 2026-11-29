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
 * 新首页世界时钟域（features/home/composables）。
 *
 * <p><b>为什么抽出来</b>：NewHomeView.vue 原本 1211 行，时钟的取数 / 本地插值 / 干预动作与地图、
 * 角色活动流、演化面板的装配挤在同一个文件里。本 composable 只承担时钟域：后端时钟载荷落地、
 * 每秒本地插值、昼夜夜色强度、顶栏时钟文案，以及暂停恢复 / 速率 / 推进一轮 / 世界运行开关四类干预。</p>
 *
 * <p><b>纯提取</b>：函数体、默认值、失败策略（谁静默吞掉、谁弹 ElMessage）与拆分前逐字一致；
 * 跨域动作（写事件流 / 重拉天气 / 重拉在途移动）由 useHomeStation 注入，本文件不另发请求。</p>
 */
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  gameSecondNow,
  engineSecondNow,
  formatWorldTimeMinute,
  formatCompactDayTime,
  calendarNameOf
} from '@/shared/worldClock'
import { fetchWorldClock, sandboxInterveneClock } from '@/shared/api/home'

/**
 * 世界时钟状态与干预动作。
 *
 * @param {number} projectId 项目 id
 * @param {object} deps 跨域依赖（由 useHomeStation 注入）
 * @param {(kind: string, badge: string, text: string) => void} deps.pushFeed 写入事件流
 * @param {() => Promise<void>} deps.refreshWeather 天气重拉（推进一轮后）
 * @param {() => Promise<void>} deps.loadMovements 在途移动重拉（推进一轮后）
 * @returns {object} 时钟状态（clock / liveGameSecond / clockText / nightAmount / busy 态）与干预动作
 */
export function useHomeClock(projectId, { pushFeed, refreshWeather, loadMovements }) {
  /** 世界时钟 */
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
  /** 本地插值后的当前游戏秒 */
  const liveGameSecond = ref(0)
  let clockTick = null

  /** 时钟 / 推进 busy 态 */
  const clockBusy = ref(false)
  const advancing = ref(false)

  /**
   * 夜色强度 0~1（新地图的昼夜层）。
   *
   * <p>为什么在这里算而不在后端：新地图的底色是烘死的正午卫星图，夜色只是一层乘算色片，
   * 属于**表现**而不是世界状态。世界时钟（gameSecond）才是权威，前端按"一日内时刻"插值就够了：
   * 05:00 前仍是深夜，05:00–06:00 渐亮，06:00–18:00 全白天，18:00–20:00 渐暗，之后全黑。</p>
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

  /** 时钟文案（本地插值 → 后端文本 → 紧凑回退） */
  const clockText = computed(() => {
    const gs = liveGameSecond.value
    if (clock.refRealTime != null && clock.rate) return formatWorldTimeMinute(gs, clock.calendarName)
    if (clock.gameTimeText) return clock.gameTimeText
    if (clock.gameDay != null) return formatCompactDayTime(gs || clock.gameSecond || 0)
    return '—'
  })

  // ==================== 时钟 ====================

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
      /* 静默 */
    }
  }

  // ==================== 时钟干预 ====================

  async function togglePause() {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { paused: !clock.paused })
      applyClockPayload(res?.clock || {})
    } catch (e) {
      ElMessage.error(e.message || '时钟操作失败')
    } finally {
      clockBusy.value = false
    }
  }

  /**
   * 世界运行主开关（V2.2 新增）：直接控制常驻运行 worldRunning。
   * 关闭 = 引擎完全不推进本项目；开启 = 常驻自转（同时恢复暂停，避免开启后仍卡在暂停态）。
   */
  async function onWorldRunningChange(v) {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { worldRunning: v ? 1 : 0, paused: v ? false : undefined })
      applyClockPayload(res?.clock || {})
      pushFeed('clock', '世界运行', v ? '世界运行已开启（常驻自转）' : '世界运行已关闭（引擎不再推进）')
      ElMessage.success(v ? '世界运行已开启' : '世界运行已关闭')
    } catch (e) {
      ElMessage.error(e.message || '操作失败')
      refreshClockAnchor()
    } finally {
      clockBusy.value = false
    }
  }

  /** 主按钮（世界停止时）：开启世界运行并恢复推进（与开关同语义的一次性动作） */
  async function enableWorldRun() {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { worldRunning: 1, paused: false })
      applyClockPayload(res?.clock || {})
      pushFeed('clock', '世界运行', '世界运行已开启：世界开始推进')
      ElMessage.success('世界运行已开启：世界开始推进')
    } catch (e) {
      ElMessage.error(e.message || '操作失败')
      refreshClockAnchor()
    } finally {
      clockBusy.value = false
    }
  }

  async function advanceOne() {
    advancing.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { advance: true })
      pushFeed('clock', '推进', `推进一轮（${res?.gameHour ?? ''} 游戏小时）`)
      refreshClockAnchor()
      refreshWeather()
      loadMovements()
    } catch (e) {
      ElMessage.error(e.message || '推进失败')
    } finally {
      advancing.value = false
    }
  }

  async function onRateChange(rate) {
    clockBusy.value = true
    try {
      const res = await sandboxInterveneClock(projectId, { rate: Number(rate) })
      applyClockPayload(res?.clock || {})
      ElMessage.success(`速率已设为 ×${Number(rate)}`)
    } catch (e) {
      ElMessage.error(e.message || '速率设置失败')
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
