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
 * 新首页天气域（features/home/composables）。
 *
 * <p><b>为什么抽出来</b>：天气有两条来源（世界帧 weatherJson + 环境上下文），落地顺序与
 * 「未生成 vs 接口挂了」的区分规则（UI V2.0 §8.4）原本埋在 NewHomeView.vue 的 1200 行里；
 * 顶栏天气菜单 / 世界演化面板都只看这几个字段，抽成单一域后规则只有一处。</p>
 *
 * <p><b>纯提取</b>：函数体、字段先后顺序、静默吞异常的位置与拆分前逐字一致。</p>
 */
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchEnvironmentContext, fetchWorldFrame, sandboxSwitchWeather } from '@/shared/api/home'

/**
 * 天气状态与切换动作。
 *
 * @param {number} projectId 项目 id
 * @param {object} deps 跨域依赖（由 useHomeStation 注入）
 * @param {(kind: string, badge: string, text: string) => void} deps.pushFeed 写入事件流
 * @returns {object} 天气状态（weather / weatherBusy）与加载/切换动作
 */
export function useHomeWeather(projectId, { pushFeed }) {
  /** 天气 */
  const weather = reactive({
    condition: null,
    temperature: null,
    wind: null,
    region: null,
    season: null,
    seasonName: null,
    month: null,
    phase: null,
    phaseName: null,
    sunrise: null,
    sunset: null,
    feelsLikeC: null,
    framePending: false,
    frameHint: ''
  })
  /** 天气切换 busy 态 */
  const weatherBusy = ref(false)

  // ==================== 天气 ====================

  /**
   * 应用世界帧里的天气。
   *
   * <p>UI V2.0 §8.4 契约（2026-10-15 改判）：`GET /world-frame` <b>恒 200</b>——首个游戏日 00:00
   * 之前还没有世界帧，这是世界的正常状态而非错误。未生成时 `generated === false` 且带 `hint`，
   * 此处<b>显式读字段</b>并把原因透出（顶栏「⋯ 更多 → 天气」会显示它），
   * 不再像改造前那样靠 `catch` 吞掉 404——那样"未生成"和"接口挂了"在前端无从区分，
   * 且每次首访都在 DevTools 留一条红色 4xx（实测唯一 4xx 来源）。</p>
   */
  function applyFrameWeather(frame) {
    if (!frame) return
    if (frame.generated === false) {
      weather.framePending = true
      weather.frameHint = frame.hint || ''
      return
    }
    weather.framePending = false
    weather.frameHint = ''
    if (!frame.weatherJson) return
    try {
      const parsed = JSON.parse(frame.weatherJson)
      const keys = Object.keys(parsed || {})
      if (!keys.length) return
      const region = keys.includes('主区域') ? '主区域' : keys[0]
      const entry = parsed[region] || {}
      weather.condition = entry.condition || null
      weather.temperature = entry.temperature != null ? entry.temperature : null
      weather.wind = entry.wind || null
      weather.region = region
    } catch (_) {
      /* 忽略 */
    }
  }

  function applyWeatherPayload(data) {
    if (!data) return
    if (data.condition != null) weather.condition = data.condition
    if (data.temperature != null) weather.temperature = data.temperature
    if (data.wind != null) weather.wind = data.wind
    if (data.region != null) weather.region = data.region
    if (data.season != null) weather.season = data.season
    if (data.seasonName != null) weather.seasonName = data.seasonName
    if (data.month != null) weather.month = data.month
    if (data.phase != null) weather.phase = data.phase
    if (data.phaseName != null) weather.phaseName = data.phaseName
    if (data.sunrise != null) weather.sunrise = data.sunrise
    if (data.sunset != null) weather.sunset = data.sunset
    if (data.feelsLikeC != null) weather.feelsLikeC = data.feelsLikeC
  }

  async function refreshWeather() {
    try {
      applyFrameWeather(await fetchWorldFrame(projectId))
    } catch (_) {
      /* 仅网络/服务异常时兜底：未生成已由 generated 字段表达，不再是异常 */
    }
    try {
      applyWeatherPayload(await fetchEnvironmentContext(projectId))
    } catch (_) {
      /* 静默 */
    }
  }

  async function onWeatherChange(condition) {
    if (!condition) return
    weatherBusy.value = true
    try {
      const vo = await sandboxSwitchWeather(projectId, condition)
      applyWeatherPayload(vo)
      pushFeed('clock', '天气', vo?.message || `天气已切换为「${condition}」`)
      ElMessage.success(vo?.message || `天气已切换为「${condition}」`)
    } catch (e) {
      refreshWeather()
      ElMessage.error(e.message || '天气切换失败')
    } finally {
      weatherBusy.value = false
    }
  }

  return {
    weather,
    weatherBusy,
    applyFrameWeather,
    applyWeatherPayload,
    refreshWeather,
    onWeatherChange
  }
}
