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
 * Weather domain for the home page.
 *
 * Weather arrives from the world frame and the environment context. The UI distinguishes
 * "not generated yet" from a failed request, and both sources settle into one state.
 */
import { reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchEnvironmentContext, fetchWorldFrame, sandboxSwitchWeather } from '@/shared/api/home'
import { weatherConditionLabel } from '../homeLabels'

/** Weather state, loading and switching. */
export function useHomeWeather(projectId, { pushFeed }) {
  const { t } = useI18n()
  /** Weather */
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
  /** Weather switch busy flag. */
  const weatherBusy = ref(false)

  // ==================== Weather ====================

  /**
   * Apply weather from a world frame. A missing frame is a normal state (`generated === false`)
   * with a hint, not a request failure, so it is shown rather than swallowed.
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
      /* Ignore malformed weather JSON. */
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
      /* Only network and service failures reach here; missing frames use generated. */
    }
    try {
      applyWeatherPayload(await fetchEnvironmentContext(projectId))
    } catch (_) {
      /* Environment context is optional. */
    }
  }

  async function onWeatherChange(condition) {
    if (!condition) return
    weatherBusy.value = true
    try {
      const vo = await sandboxSwitchWeather(projectId, condition)
      applyWeatherPayload(vo)
      const label = weatherConditionLabel(condition, t) || condition
      pushFeed(
        'clock',
        'narrative.badge.weather',
        t('home.feed.weatherSwitched', { condition: label })
      )
      ElMessage.success(t('home.toast.weatherSwitched', { condition: label }))
    } catch (e) {
      refreshWeather()
      ElMessage.error(e.message || t('home.toast.weatherFailed'))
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
