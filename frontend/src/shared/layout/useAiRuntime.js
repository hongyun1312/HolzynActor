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

import { onBeforeUnmount } from 'vue'
import { fetchAiRuntimeStatus } from '@/shared/api'
import { useLayoutStore } from '@/shared/store/layout'
import { t, te } from '@/i18n'

/** Base poll interval in ms; failures back off exponentially so a stopped backend causes no request storm */
const BASE_INTERVAL = 8000
const MAX_INTERVAL = 60000

/** Default statistics window in minutes: the status strip answers "what just happened", so 30 is enough and cheapest */
export const WINDOW_MINUTES = 30

/** Selectable statistics windows, matching the backend clamp of 1 to 10080 minutes */
export const RUNTIME_WINDOWS = [
  { value: 30, key: 'w30' },
  { value: 360, key: 'w360' },
  { value: 1440, key: 'w1440' },
  { value: 10080, key: 'w10080' }
]

/** Localized label of a statistics window */
export function windowLabel(w) {
  return t(`shell.aiRuntime.window.${w.key}`)
}

/** Current window, module-level so the next poll and manual refresh both use the new value */
let currentWindow = WINDOW_MINUTES

/**
 * Switch the statistics window and refresh immediately.
 *
 * Returns a promise that settles when the refresh completes.
 */
export function setRuntimeWindow(minutes) {
  const v = Number(minutes)
  if (Number.isFinite(v) && v >= 1) currentWindow = Math.round(v)
  return refreshAiRuntime()
}

/** Statuses treated as in flight, matching the backend ActorAiCallLog.status values */
const IN_FLIGHT = new Set(['running', 'pending', 'streaming', 'queued'])

/**
 * Scene identifier to display name.
 *
 * Labels live in the catalog; an unregistered scene falls back to the raw identifier rather than an
 * invented translation. Adding a scene means adding one catalog entry.
 */
export function sceneLabel(scene) {
  if (!scene) return t('shell.aiRuntime.noScene')
  const key = `shell.scene.${scene}`
  return te(key) ? t(key) : scene
}

/** Status to catalog key and Element Plus tag type */
const STATUS_META = {
  success: { key: 'success', type: 'success' },
  failed: { key: 'failed', type: 'danger' },
  error: { key: 'failed', type: 'danger' },
  timeout: { key: 'timeout', type: 'warning' },
  degraded: { key: 'degraded', type: 'warning' },
  running: { key: 'running', type: 'primary' },
  pending: { key: 'pending', type: 'info' },
  streaming: { key: 'streaming', type: 'primary' },
  queued: { key: 'pending', type: 'info' }
}

/** Status label and tag type; an unknown status keeps its raw value */
export function statusMeta(status) {
  const meta = STATUS_META[status]
  if (!meta) return { label: status || t('shell.aiRuntime.unknown'), type: 'info' }
  return { label: t(`shell.aiStatus.${meta.key}`), type: meta.type }
}

/**
 * Backend call item to panel row, adding the localized scene name while keeping the field names the
 * drawer template already uses.
 */
function toRow(it) {
  return {
    id: it?.id,
    traceId: it?.traceId,
    scene: it?.scene,
    sceneName: sceneLabel(it?.scene),
    model: it?.model,
    status: it?.status,
    characterId: it?.characterId,
    durationMs: it?.durationMs,
    tokenIn: it?.tokenIn,
    tokenOut: it?.tokenOut,
    cacheHit: !!it?.cacheHit,
    createdAt: it?.createdAt,
    errorMessage: it?.errorMessage
  }
}

/**
 * Module-level polling handle.
 *
 * A singleton because the topbar activity dot in AppShell and the AI runtime drawer need the same
 * snapshot, and the drawer's refresh button must trigger a fetch immediately. Being module-level
 * means any caller can use refreshAiRuntime without mounting a second poller.
 */
let poller = null

/**
 * Refresh immediately, for the drawer button and the topbar icon. Resolves silently when no poller
 * is active.
 */
export function refreshAiRuntime() {
  return poller ? poller.refreshNow() : Promise.resolve()
}

/**
 * AI runtime polling, the data source for the topbar activity dot and the AI runtime drawer.
 *
 * Fetches the aggregate read-only endpoint GET /api/worlds/{projectId}/ai-runtime/status on a timer
 * and writes a snapshot into the layout store:
 * {
 *   inFlight, recent[],            in-flight count and the latest call log
 *   failedTotal, failures[],       failure count and details for the window
 *   total, tokenTotal, cacheHitRate, avgDurationMs, p95DurationMs,
 *   byScene[], traceEnabled, degraded, updatedAt, lastError
 * }
 *
 * One aggregate request rather than a page plus a failure page: totals, tokens, cache hit rate,
 * latency percentiles, scene distribution and failure details arrive together, halving the request
 * count and letting the backend own the definition of failure, where error and timeout both count.
 *
 * No SSE because AI call records are historical facts written per call, not streamed events, and
 * polling is cheap: a single windowed table query that triggers no AI call.
 *
 * Lifecycle: start() is called once in AppShell and the poller stops on unmount.
 *
 * getProjectId supplies the current project id.
 */
export function useAiRuntime(getProjectId) {
  const layout = useLayoutStore()
  let timer = null
  let interval = BASE_INTERVAL
  let stopped = false

  /** Fetch one snapshot */
  async function tick() {
    if (stopped) return
    const projectId = typeof getProjectId === 'function' ? getProjectId() : null
    if (projectId == null) {
      // Outside a project (gallery, global pages) there is no project-scoped runtime, so keep an empty snapshot
      layout.setAiRuntime({
        inFlight: 0,
        recent: [],
        failures: [],
        failedTotal: 0,
        total: 0,
        tokenTotal: 0,
        cacheHitRate: 0,
        avgDurationMs: 0,
        p95DurationMs: 0,
        byScene: [],
        windowMinutes: currentWindow,
        sampled: false,
        traceEnabled: true,
        degraded: false,
        updatedAt: new Date().toISOString(),
        lastError: ''
      })
      return
    }
    try {
      const status = await fetchAiRuntimeStatus(projectId, currentWindow)
      const recent = (status?.recent || []).map(toRow)
      layout.setAiRuntime({
        inFlight: recent.filter((i) => IN_FLIGHT.has(i.status)).length,
        recent: recent.slice(0, 12),
        failures: (status?.failures || []).map(toRow),
        failedTotal: status?.failed ?? 0,
        total: status?.total ?? 0,
        tokenTotal: status?.tokenTotal ?? 0,
        tokenIn: status?.tokenIn ?? 0,
        tokenOut: status?.tokenOut ?? 0,
        cacheHitRate: status?.cacheHitRate ?? 0,
        avgDurationMs: status?.avgDurationMs ?? 0,
        p95DurationMs: status?.p95DurationMs ?? 0,
        byScene: status?.byScene || [],
        windowMinutes: status?.windowMinutes ?? currentWindow,
        sampled: !!status?.sampled,
        traceEnabled: status?.traceEnabled !== false,
        degraded: !!status?.degraded,
        updatedAt: new Date().toISOString(),
        lastError: status?.degraded ? t('shell.aiRuntime.degraded') : ''
      })
      interval = BASE_INTERVAL
    } catch (e) {
      // Backend not ready or endpoint unavailable: mark degraded so the activity dot stays dark, without blocking the user
      layout.setAiRuntime({
        inFlight: 0,
        recent: [],
        failures: [],
        failedTotal: 0,
        total: 0,
        tokenTotal: 0,
        cacheHitRate: 0,
        avgDurationMs: 0,
        p95DurationMs: 0,
        byScene: [],
        windowMinutes: currentWindow,
        sampled: false,
        traceEnabled: true,
        degraded: true,
        updatedAt: new Date().toISOString(),
        lastError: e?.message || t('shell.aiRuntime.unknownError')
      })
      interval = Math.min(MAX_INTERVAL, Math.round(interval * 1.6))
    } finally {
      if (!stopped) timer = setTimeout(tick, interval)
    }
  }

  /** Fetch now and reset the backoff */
  function refreshNow() {
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
    interval = BASE_INTERVAL
    return tick()
  }

  function start() {
    if (stopped) return
    if (timer) clearTimeout(timer)
    tick()
  }

  function stop() {
    stopped = true
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
    if (poller === instance) poller = null
  }

  const instance = { start, stop, refreshNow }
  poller = instance
  onBeforeUnmount(stop)

  return instance
}
