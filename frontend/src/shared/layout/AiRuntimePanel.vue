<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <!--
    AI runtime drawer: at a glance, whether anything is inferring, what was called recently and how
    much failed. The data comes from a read-only endpoint at no AI cost. The product deliberately
    ignores AI cost to keep the world lifelike, which means the backend infers continuously, so users
    need a status window that does not interrupt them rather than digging through the debug console.
  -->
  <div class="arp">
    <!-- Summary cards for the window: in flight, failures, calls, tokens, cache hits and latency -->
    <div class="arp-summary">
      <div class="arp-metric">
        <span class="arp-metric-num" :class="{ busy: inFlight > 0 }">{{ inFlight }}</span>
        <span class="arp-metric-label">{{ t('shell.aiRuntime.metric.inFlight') }}</span>
      </div>
      <div class="arp-metric">
        <span class="arp-metric-num" :class="{ bad: failedTotal > 0 }">{{ failedTotal }}</span>
        <span class="arp-metric-label">{{ t('shell.aiRuntime.metric.failed') }}</span>
      </div>
      <div class="arp-metric">
        <span class="arp-metric-num">{{ total }}</span>
        <span class="arp-metric-label">{{ t('shell.aiRuntime.metric.calls', { window: windowText }) }}</span>
      </div>
    </div>
    <div class="arp-summary is-second">
      <div class="arp-metric">
        <span class="arp-metric-num">{{ tokenText }}</span>
        <span class="arp-metric-label">{{ t('shell.aiRuntime.metric.token') }}</span>
      </div>
      <div class="arp-metric">
        <span class="arp-metric-num">{{ cacheText }}</span>
        <span class="arp-metric-label">{{ t('shell.aiRuntime.metric.cache') }}</span>
      </div>
      <div class="arp-metric">
        <span class="arp-metric-num">{{ latencyText }}</span>
        <span class="arp-metric-label">{{ t('shell.aiRuntime.metric.latency') }}</span>
      </div>
    </div>

    <div v-if="degraded" class="arp-warn">
      <el-icon :size="14"><HIcon name="ic_public_security" /></el-icon>
      <span>{{ t('shell.aiRuntime.degradedWarn') }}</span>
    </div>
    <div v-else-if="!traceEnabled" class="arp-warn">
      <el-icon :size="14"><HIcon name="ic_public_security" /></el-icon>
      <span
        >{{ t('shell.aiRuntime.traceOffBefore') }} <code>holzyn.actor.debug.ai-log.enabled</code>
        {{ t('shell.aiRuntime.traceOffAfter') }}</span
      >
    </div>

    <div class="arp-block-head">
      <span>{{ t('shell.aiRuntime.taskCenter') }}</span>
      <span class="arp-updated">{{ updatedText }}</span>
      <el-button class="arp-refresh" size="small" text @click="refreshNow">{{
        t('shell.aiRuntime.refresh')
      }}</el-button>
    </div>

    <!-- Window switch: 30 minutes by default for the present, up to 7 days when looking back -->
    <el-radio-group v-model="window" class="arp-window" size="small" @change="onWindowChange">
      <el-radio-button v-for="w in RUNTIME_WINDOWS" :key="w.value" :value="w.value">{{
        windowLabel(w)
      }}</el-radio-button>
    </el-radio-group>

    <div v-if="sampled" class="arp-hint">
      {{ t('shell.aiRuntime.sampledBefore') }}<strong>{{ t('shell.aiRuntime.sampledStrong') }}</strong
      >{{ t('shell.aiRuntime.sampledAfter') }}
    </div>

    <!-- Panel tabs: categories inside one drawer, so plain el-tabs; PageTabs is for page-level navigation -->
    <el-tabs v-model="tab" class="arp-tabs">
      <el-tab-pane :label="t('shell.aiRuntime.tab.recent')" name="recent">
        <div v-if="!recent.length" class="arp-empty">{{ t('shell.aiRuntime.emptyRecent') }}</div>
        <div v-for="row in recent" :key="'r' + row.id" class="arp-row">
          <el-tag size="small" :type="meta(row.status).type" effect="plain">{{ meta(row.status).label }}</el-tag>
          <span class="arp-row-main">
            <span class="arp-row-title">{{ row.sceneName || row.scene || t('shell.aiRuntime.noScene') }}</span>
            <span class="arp-row-sub">
              <span v-if="row.characterId">{{ t('shell.aiRuntime.character', { id: row.characterId }) }} · </span>
              <span v-if="row.model">{{ row.model }} · </span>
              <span v-if="row.durationMs != null">{{ row.durationMs }}ms</span>
              <span v-if="row.tokenIn || row.tokenOut"> · {{ row.tokenIn || 0 }}↑{{ row.tokenOut || 0 }}↓</span>
              <span v-if="row.cacheHit"> · {{ t('shell.aiRuntime.cacheHit') }}</span>
            </span>
          </span>
          <span class="arp-row-time">{{ shortTime(row.createdAt) }}</span>
        </div>
      </el-tab-pane>

      <el-tab-pane name="failures">
        <template #label>
          <span>{{
            failedTotal ? t('shell.aiRuntime.tab.failuresCount', { n: failedTotal }) : t('shell.aiRuntime.tab.failures')
          }}</span>
        </template>
        <div v-if="!failures.length" class="arp-empty">{{ t('shell.aiRuntime.emptyFailures') }}</div>
        <div v-for="row in failures" :key="'f' + row.id" class="arp-row is-fail">
          <el-tag size="small" :type="meta(row.status).type" effect="plain">{{ meta(row.status).label }}</el-tag>
          <span class="arp-row-main">
            <span class="arp-row-title">{{ row.sceneName || row.scene || t('shell.aiRuntime.noScene') }}</span>
            <span class="arp-row-sub">{{ row.errorMessage || t('shell.aiRuntime.noErrorInfo') }}</span>
          </span>
          <span class="arp-row-time">{{ shortTime(row.createdAt) }}</span>
        </div>
        <div v-if="failures.length" class="arp-hint">{{ t('shell.aiRuntime.failuresHint') }}</div>
      </el-tab-pane>

      <el-tab-pane :label="t('shell.aiRuntime.tab.scenes')" name="scenes">
        <div v-if="!byScene.length" class="arp-empty">{{ t('shell.aiRuntime.emptyRecent') }}</div>
        <div v-for="s in byScene" :key="'s' + s.scene" class="arp-scene">
          <span class="arp-scene-name">{{ sceneLabel(s.scene) }}</span>
          <span class="arp-scene-bar">
            <span class="arp-scene-fill" :style="{ width: sceneBarWidth(s.count) }"></span>
          </span>
          <span class="arp-scene-num">
            {{ t('shell.aiRuntime.sceneCount', { n: s.count })
            }}{{ s.failed ? t('shell.aiRuntime.sceneFailed', { n: s.failed }) : '' }}
          </span>
        </div>
        <div v-if="byScene.length" class="arp-hint">{{ t('shell.aiRuntime.scenesHint') }}</div>
      </el-tab-pane>
    </el-tabs>

    <div v-if="lastError" class="arp-error">{{ lastError }}</div>

    <div class="arp-foot">
      <el-button size="small" @click="goUsage">{{ t('shell.aiRuntime.goUsage') }}</el-button>
      <el-button size="small" text @click="goDebug">{{ t('shell.aiRuntime.goDebug') }}</el-button>
    </div>
  </div>
</template>

<script setup>
/**
 * AI runtime drawer body.
 *
 * Read-only rendering of the snapshot useAiRuntime writes into the layout store, plus a manual
 * refresh and the entry to AI usage. The polling lifecycle belongs to AppShell because the topbar
 * activity dot needs the same snapshot.
 */
import { computed, ref, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useLayoutStore } from '@/shared/store/layout'
import { t } from '@/i18n'
import {
  statusMeta,
  refreshAiRuntime,
  sceneLabel,
  setRuntimeWindow,
  RUNTIME_WINDOWS,
  windowLabel
} from './useAiRuntime'

const router = useRouter()
const route = useRoute()
const layout = useLayoutStore()

/** Panel tabs: recent calls, failures, scene distribution */
const tab = ref('recent')

/**
 * Statistics window in minutes. It starts from the snapshot's window, a switch triggers an immediate
 * refresh through setRuntimeWindow, and the watch realigns the local value with whatever window the
 * backend actually applied, since the backend clamps to 1 to 10080.
 */
const window = ref(30)
watch(
  () => layout.aiRuntime?.windowMinutes,
  (v) => {
    if (v) window.value = v
  },
  { immediate: true }
)

/** Switch the window */
function onWindowChange(v) {
  setRuntimeWindow(v)
}

const sampled = computed(() => !!snapshotRaw.value.sampled)

/** Raw snapshot, read for fields such as sampled; same source as snapshot in the template */
const snapshotRaw = computed(() => layout.aiRuntime || {})

/** Manual refresh through the module-level poller; the snapshot lands in the shared store */
function refreshNow() {
  refreshAiRuntime()
}

const snapshot = computed(() => layout.aiRuntime || {})
const inFlight = computed(() => Number(snapshot.value.inFlight || 0))
const failedTotal = computed(() => Number(snapshot.value.failedTotal || 0))
const total = computed(() => Number(snapshot.value.total || 0))
const cacheHitRate = computed(() => Number(snapshot.value.cacheHitRate || 0))
const avgDurationMs = computed(() => Number(snapshot.value.avgDurationMs || 0))
const p95DurationMs = computed(() => Number(snapshot.value.p95DurationMs || 0))
const byScene = computed(() => snapshot.value.byScene || [])
const traceEnabled = computed(() => snapshot.value.traceEnabled !== false)
const recent = computed(() => snapshot.value.recent || [])
const failures = computed(() => snapshot.value.failures || [])
const degraded = computed(() => !!snapshot.value.degraded)

/** Window label such as "last 30 minutes" */
const windowText = computed(() => t('shell.aiRuntime.windowText', { n: snapshot.value.windowMinutes || 30 }))

/** Token total, abbreviated past ten thousand so the drawer does not show a long digit string */
const tokenText = computed(() => {
  const v = Number(snapshot.value.tokenTotal || 0)
  if (v >= 10000) return t('shell.aiRuntime.tokenTenThousand', { v: (v / 10000).toFixed(1) })
  return String(v)
})

/** Cache hit rate */
const cacheText = computed(() => `${Math.round(cacheHitRate.value * 100)}%`)

/** Average and P95 latency */
const latencyText = computed(() => `${avgDurationMs.value} / ${p95DurationMs.value}ms`)

/** Scene bar width, scaled to the largest count with a 6% floor so every bar stays visible */
const maxSceneCount = computed(() => Math.max(1, ...byScene.value.map((s) => Number(s.count || 0))))

/** Width of one scene bar, as a percentage */
function sceneBarWidth(count) {
  const pct = Math.round((Number(count || 0) / maxSceneCount.value) * 100)
  return Math.max(6, pct) + '%'
}

const updatedText = computed(() => {
  if (!snapshot.value.updatedAt) return t('shell.aiRuntime.neverUpdated')
  const d = new Date(snapshot.value.updatedAt)
  const time = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}:${String(d.getSeconds()).padStart(2, '0')}`
  return t('shell.aiRuntime.updatedAt', { time })
})

const lastError = computed(() =>
  snapshot.value.lastError ? t('shell.aiRuntime.readFailed', { error: snapshot.value.lastError }) : ''
)

const meta = statusMeta

/** Compact time display, HH:mm:ss, with a placeholder when absent */
function shortTime(v) {
  if (!v) return '—'
  const s = String(v)
  const m = s.match(/T(\d{2}:\d{2}:\d{2})/)
  return m ? m[1] : s.slice(-8)
}

/** Open the AI usage page, preferring the project scope */
function goUsage() {
  layout.closeDrawer('ai-runtime')
  const m = route.path.match(/^\/world\/(\d+)/)
  router.push(m ? `/world/${m[1]}/settings/usage` : '/settings/appearance')
}

/** Open the debug console in a new tab; it is built separately under /debug/ */
function goDebug() {
  // The local ref named window shadows the global one, so window.open here would call .open on a ref
  // object and throw a TypeError. globalThis names the global explicitly; the ref keeps its name so
  // the template's v-model stays untouched.
  globalThis.open('/debug/#/ai', '_blank', 'noopener')
}
</script>

<style scoped>
.arp {
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
}

.arp-summary {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--space-2, 8px);
}
.arp-summary.is-second {
  margin-top: calc(-1 * var(--space-2, 8px));
}
.arp-metric {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 10px 6px;
  background: var(--bg-layer-2);
  border-radius: var(--radius-md);
}
.arp-metric-num {
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--text-primary);
  line-height: 1.1;
}
.arp-summary.is-second .arp-metric-num {
  font-size: var(--fs-subtitle);
}
.arp-metric-num.busy {
  color: var(--accent-text);
}
.arp-metric-num.bad {
  color: var(--state-error);
}
.arp-metric-label {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}

.arp-tabs :deep(.el-tabs__header) {
  margin-bottom: 6px;
}
.arp-tabs :deep(.el-tabs__item) {
  font-size: var(--fs-body);
  height: 32px;
  line-height: 32px;
}
.arp-window {
  width: 100%;
}
.arp-window :deep(.el-radio-button) {
  flex: 1;
}
.arp-window :deep(.el-radio-button__inner) {
  width: 100%;
  padding: 6px 4px;
  font-size: var(--fs-body-sm);
}
.arp-hint {
  margin-top: 8px;
  padding: 8px 10px;
  font-size: var(--fs-meta);
  line-height: 1.6;
  color: var(--text-tertiary);
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
}
.arp-row.is-fail .arp-row-sub {
  color: var(--state-error);
  opacity: 0.85;
}

/* Scene distribution bars */
.arp-scene {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
}
.arp-scene-name {
  width: 84px;
  flex-shrink: 0;
  font-size: var(--fs-body);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.arp-scene-bar {
  flex: 1;
  height: 8px;
  background: var(--bg-layer-2);
  border-radius: var(--radius-pill);
  overflow: hidden;
}
.arp-scene-fill {
  display: block;
  height: 100%;
  background: var(--accent);
  border-radius: var(--radius-pill);
  transition: width var(--duration-control) var(--ease-standard);
}
.arp-scene-num {
  flex-shrink: 0;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-family: var(--dsw-font-family-code);
}

.arp-warn {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  padding: 8px 10px;
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  color: var(--state-warn);
  background: var(--state-warn-bg, var(--bg-layer-2));
  border-radius: var(--radius-sm);
}

.arp-block-head {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  font-size: var(--fs-body-sm);
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--text-tertiary);
  text-transform: uppercase;
  padding-top: var(--space-2, 8px);
  border-top: 1px solid var(--border-l1);
}
.arp-updated {
  font-weight: 400;
  letter-spacing: 0;
  text-transform: none;
}
.arp-refresh {
  margin-left: auto;
}

.arp-empty {
  padding: 16px 0;
  text-align: center;
  font-size: var(--fs-body);
  color: var(--text-tertiary);
}

.arp-row {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  padding: 6px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.arp-row:last-of-type {
  border-bottom: none;
}
.arp-row-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
}
.arp-row-title {
  font-size: var(--fs-body);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.arp-row-sub {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.arp-row-time {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  flex-shrink: 0;
  font-family: var(--dsw-font-family-code);
}

.arp-error {
  font-size: var(--fs-meta);
  color: var(--state-error);
  word-break: break-all;
}
.arp-foot {
  margin-top: auto;
  padding-top: var(--space-2, 8px);
}
</style>
