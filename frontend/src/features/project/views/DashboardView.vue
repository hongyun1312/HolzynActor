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
  <!-- Wide page shell; the page no longer sets its own max width. -->
  <PageShell width="wide" fill class="dashboard-view">
    <!-- Incomplete initialisation banner with progress and a direct entry -->
    <div v-if="initStatus && !initStatus.complete" class="dash-init-banner tech-card">
      <div class="dib-text">
        <div class="dib-title">
          {{ t('dashboard.init.title') }}
          <el-tag size="small" type="warning" effect="plain">
            {{ t('dashboard.init.progress', {
              requiredDone: initStatus.requiredDoneCount,
              requiredTotal: initStatus.requiredTotalCount,
              done: initStatus.doneCount,
              total: initStatus.totalCount
            }) }}
          </el-tag>
        </div>
        <div class="dib-desc">
          {{
            initStatus.message ||
            t('dashboard.init.defaultMessage')
          }}
        </div>
      </div>
      <el-button size="small" type="primary" @click="go('/init')">
        <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;{{ t('dashboard.init.go') }}
      </el-button>
    </div>

    <!-- Header card: world name, status, current game time and primary actions -->
    <div class="dash-head tech-card">
      <div class="dh-main">
        <div class="dh-title">
          <span class="dh-name">{{ project?.name || t('dashboard.head.projectFallback') }}</span>
          <el-tag v-if="world?.genre" size="small" type="primary" effect="plain">{{ genreLabel(world.genre) }}</el-tag>
          <el-tag size="small" :type="statusType(project?.status)" effect="light">{{
            statusText(project?.status)
          }}</el-tag>
          <span class="dh-sim">
            <!-- One status pill; realtime decision state is explained in a tooltip. -->
            <RuntimeStatusPill
              :status="simStatus.status"
              :status-label="simStatus.label"
              primary-text=""
              advance-text=""
              :time-text="''"
            />
            <el-tooltip placement="top" :content="rtStatusHint">
              <span class="wo-rt-note">{{ rtDecision.active ? t('dashboard.head.rtActive') : t('dashboard.head.rtInactive') }}</span>
            </el-tooltip>
            <span class="wo-switch">
              <el-switch
                size="small"
                :model-value="rtDecision.manualEnabled"
                :loading="rtBusy"
                @change="toggleRtManual"
              />
              <span class="wo-switch-label" :title="t('dashboard.head.manualTitle')"
                >{{ t('dashboard.head.manualLabel') }}</span
              >
            </span>
          </span>
        </div>
        <!-- Live clock: local interpolation calibrated by SSE clock events -->
        <div class="dh-clock">
          <span class="dh-clock-value" :class="{ 'clock-live': !!clock }">{{ clock ? clockText : '—' }}</span>
          <span v-if="clock" class="dh-clock-rate">{{ t('dashboard.head.rate', { rate: clock.rate }) }}</span>
        </div>
        <div class="dh-summary">
          {{ world?.summary || project?.summary || t('dashboard.head.summaryFallback') }}
        </div>
      </div>
      <div class="dh-ops">
        <!-- Shared toolbar: at most two inline actions, the rest in overflow -->
        <Toolbar :max-inline="2" :narrow-max-inline="1" :actions="welcomeActions" @action="onWelcomeAction" />
      </div>
    </div>

    <!-- Macro society card -->
    <div class="world-ov-card tech-card">
      <div class="wo-cell">
        <div class="wo-label">{{ t('dashboard.macro.title') }}</div>
        <div class="wo-value">{{ macro?.templateId ? templateLabel(macro.templateId) : t('dashboard.macro.uninitialized') }}</div>
        <div
          v-if="macro"
          class="wo-sub"
          :title="t('dashboard.macro.tooltip', { intensity: aiIntensityLabel, day: (macro.gameDay || 0) + 1 })"
        >
          {{ t('dashboard.macro.intensity', { intensity: aiIntensityLabel, day: (macro.gameDay || 0) + 1 }) }}
        </div>
        <div class="wo-sub" v-else>{{ t('dashboard.macro.initHint') }}</div>
      </div>
      <div class="wo-divider"></div>
      <div class="wo-cell">
        <div class="wo-label">{{ t('dashboard.macro.population') }}</div>
        <div class="wo-value">{{ macro?.population ?? '—' }}</div>
        <div class="wo-sub">{{ t('dashboard.macro.populationUnit') }}</div>
      </div>
      <div class="wo-divider"></div>
      <div class="wo-cell">
        <div class="wo-label">{{ t('dashboard.macro.grainPrice') }}</div>
        <div class="wo-value">{{ macro?.grainPrice != null ? Math.round(macro.grainPrice) : '—' }}</div>
        <div class="wo-sub">
          {{ t('dashboard.macro.grainSub', { activity: macro?.marketActivity != null ? Math.round(macro.marketActivity) : '—' }) }}
        </div>
      </div>
      <div class="wo-divider"></div>
      <div class="wo-cell">
        <div class="wo-label">{{ t('dashboard.macro.grievance') }}</div>
        <div class="wo-value" style="display: flex; align-items: center; gap: 8px">
          <span>{{ macro?.grievance != null ? Math.round(macro.grievance) : '—' }}</span>
          <el-progress
            v-if="macro?.grievance != null"
            :percentage="Math.round(macro.grievance)"
            :stroke-width="6"
            :show-text="false"
            style="width: 80px"
            :color="grievanceColor(macro.grievance)"
          />
        </div>
        <div class="wo-sub">{{ t('dashboard.macro.grievanceSub') }}</div>
      </div>
      <div class="wo-divider"></div>
      <div class="wo-cell">
        <div class="wo-label">{{ t('dashboard.macro.season') }}</div>
        <div class="wo-value">
          {{ seasonName(macro?.season) }}{{ macro?.harvestFactor ? ' · ' + macro.harvestFactor.toFixed(2) : '' }}
        </div>
        <div class="wo-sub">{{ macro?.season ? t('dashboard.macro.seasonSub') : t('dashboard.macro.seasonLater') }}</div>
      </div>
      <div class="wo-divider"></div>
      <!-- Macro details entry into the sandbox macro panel -->
      <div class="wo-cell" style="cursor: pointer" @click="go('/sandbox')">
        <div class="wo-label">{{ t('dashboard.macro.detail') }}</div>
        <div class="wo-value" style="font-size: var(--fs-body-sm); color: var(--brand-primary)">{{ t('dashboard.macro.detailLink') }}</div>
        <div class="wo-sub">{{ t('dashboard.macro.detailSub') }}</div>
      </div>
    </div>

    <!-- Four metric cards, one primary metric per card with unit, tooltip and missing reason -->
    <div class="stats-row">
      <MetricCard
        :label="t('dashboard.stats.characters.label')"
        :value="charCount.special + charCount.common"
        :unit="t('dashboard.stats.characters.unit')"
        :hint="t('dashboard.stats.characters.hint')"
        :missing="charCount.special + charCount.common === 0"
        :missing-reason="t('dashboard.stats.characters.missing')"
        :breakdown="[
          { label: t('dashboard.stats.characters.breakdownSpecial'), value: charCount.special },
          { label: t('dashboard.stats.characters.breakdownCommon'), value: charCount.common }
        ]"
        :action-text="t('dashboard.stats.characters.action')"
        @action="go('/characters')"
      />
      <MetricCard
        :label="t('dashboard.stats.knowledge.label')"
        :value="kb.docs"
        :unit="t('dashboard.stats.knowledge.unit')"
        :hint="t('dashboard.stats.knowledge.hint')"
        :missing="kb.docs === 0"
        :missing-reason="t('dashboard.stats.knowledge.missing')"
        :breakdown="[
          { label: t('dashboard.stats.knowledge.breakdownChunks'), value: kb.chunks },
          { label: t('dashboard.stats.knowledge.breakdownVectorized'), value: kb.vectorRate + '%' }
        ]"
        :action-text="t('dashboard.stats.knowledge.action')"
        @action="go('/knowledge')"
      />
      <MetricCard
        :label="t('dashboard.stats.memory.label')"
        :value="memory.total"
        :unit="t('dashboard.stats.memory.unit')"
        :hint="
          memory.partial
            ? t('dashboard.stats.memory.hintPartial')
            : t('dashboard.stats.memory.hint')
        "
        :missing="memory.total === 0"
        :missing-reason="t('dashboard.stats.memory.missing')"
        :breakdown="memoryBreakdown"
        :action-text="t('dashboard.stats.memory.action')"
        @action="go('/world-memory')"
      />
      <MetricCard
        :label="t('dashboard.stats.ai.label')"
        :value="fmtTokens(usage.tokens)"
        :unit="t('dashboard.stats.ai.unit')"
        :hint="t('dashboard.stats.ai.hint')"
        :missing="!usage.count"
        :missing-reason="t('dashboard.stats.ai.missing')"
        :breakdown="[{ label: t('dashboard.stats.ai.breakdownCalls'), value: usage.count }]"
        :action-text="t('dashboard.stats.ai.action')"
        @action="go('/settings/usage')"
      />
    </div>

    <!-- Recent activity -->
    <div class="recent-card tech-card">
      <div class="recent-title">{{ t('dashboard.recent.title') }}</div>
      <div v-if="recent.length === 0" class="recent-empty">
        {{ t('dashboard.recent.empty') }}
      </div>
      <div v-else class="recent-list">
        <div v-for="(r, i) in recent" :key="i" class="recent-item" @click="jumpTo(r)">
          <span class="recent-time">{{ fmtTime(r.time) }}</span>
          <el-tag size="small" :type="recentTagType(r.type)" effect="plain">{{ recentTypeLabel(r.type) }}</el-tag>
          <span class="recent-text" :title="r.text">{{ r.text }}</span>
        </div>
      </div>
    </div>
  </PageShell>
</template>

<script setup>
/**
 * Project dashboard: project header, world overview, macro society, four metric cards and recent
 * activity assembled from the existing project, world, character, knowledge, memory, usage,
 * action and conversation endpoints.
 */
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessageBox } from 'element-plus'
import PageShell from '@/shared/layout/PageShell.vue'
import MetricCard from '@/shared/components/MetricCard.vue'
import RuntimeStatusPill from '@/shared/components/RuntimeStatusPill.vue'
import Toolbar from '@/shared/components/Toolbar.vue'
import { createSubscription } from '@/shared/sse/sseClient'
import { gameSecondNow, engineSecondNow, formatWorldTimeMinute, calendarNameOf } from '@/shared/worldClock'
import { toDisplayText } from '@/shared/narrative/displayText'
import { genreLabel } from '@/shared/worldGenres'
import {
  fetchProject,
  fetchWorldSetting,
  fetchWorldClock,
  fetchCharacters,
  fetchKnowledgeDocs,
  fetchMemories,
  fetchUsageStats,
  fetchProjectActionTimeline,
  fetchConversations,
  sandboxStreamUrl,
  fetchRealtimeDecision,
  setRealtimeDecision,
  fetchMacroState,
  fetchWorldEngineConfig,
  fetchWorldInitStatus
} from '@/shared/api'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const projectId = Number(route.params.id)

const project = ref(null)
const world = ref(null)
const clock = ref(null)

/**
 * Simulation state derived from the same fields as the world clock: worldRunning=0 is stopped,
 * a paused running world is paused, otherwise it is advancing.
 */
const simStatus = computed(() => {
  const c = clock.value || {}
  if (c.worldRunning !== 1) return { status: 'stopped', label: t('dashboard.status.stopped') }
  if (c.paused) return { status: 'paused', label: t('dashboard.status.paused') }
  return { status: 'running', label: t('dashboard.status.running') }
})

// Macro society summary and AI intensity, refreshed every 60 seconds
const macro = ref(null)
const aiIntensityLabel = ref('—')
let macroTimer = null

// World initialisation status, shown as a banner while incomplete
const initStatus = ref(null)

/** Read initialisation status; failures stay silent. */
async function loadInitStatus() {
  try {
    initStatus.value = await fetchWorldInitStatus(projectId)
  } catch (_) {
    initStatus.value = null
  }
}

/** Season display name. */
function seasonName(s) {
  return ['spring', 'summer', 'autumn', 'winter'].includes(s) ? t(`dashboard.macro.seasons.${s}`) : '—'
}
/** Template display name. */
function templateLabel(key) {
  return ['xianxia', 'ancient', 'wuxia', 'modern', 'future'].includes(key)
    ? t(`dashboard.macro.templates.${key}`)
    : key || '—'
}
/** Grievance bar colour: below 50 green, below 80 orange, otherwise red. */
function grievanceColor(g) {
  return g >= 80 ? '#e74c3c' : g >= 50 ? '#e6a23c' : '#52c41a'
}

/** Load the macro summary and AI intensity; 404 means not initialised. */
async function loadMacro() {
  try {
    macro.value = await fetchMacroState(projectId)
  } catch (_) {
    /* Not initialised or failed: stay silent. */
  }
  try {
    const c = await fetchWorldEngineConfig(projectId)
    aiIntensityLabel.value = c.aiIntensityLabel || t('dashboard.macro.defaultIntensity')
  } catch (_) {
    /* The engine row is created lazily; keep the default. */
  }
}

// Realtime decision state: active when manually enabled, the sandbox is open or evolution runs
const rtDecision = reactive({ active: false, manualEnabled: false, sandboxActive: false, evolutionActive: false })
const rtBusy = ref(false)

// Live clock interpolated locally and calibrated by SSE clock events
const liveGameSecond = ref(0)
let clockTick = null
let clockSub = null

/** Full world calendar text down to the minute. */
const clockText = computed(() => {
  if (!clock.value) return '—'
  return formatWorldTimeMinute(
    liveGameSecond.value,
    clock.value.calendarName || calendarNameOf(clock.value.gameTimeText)
  )
})

// Statistics
const charCount = reactive({ special: 0, common: 0 })
const kb = reactive({ docs: 0, chunks: 0, vectorRate: 0 })
const memory = reactive({ character: 0, project: 0, total: 0, partial: false })
/** Breakdown is hidden when the first page does not hold every memory. */
const memoryBreakdown = computed(() => {
  if (memory.partial || memory.total === 0) return []
  return [
    { label: t('dashboard.stats.memory.breakdownCharacter'), value: memory.character },
    { label: t('dashboard.stats.memory.breakdownProject'), value: memory.project }
  ]
})
const usage = reactive({ tokens: 0, count: 0 })

// Recent activity
const recent = ref([])

/** Project status label and tag type. */
function statusText(s) {
  return s === 1
    ? t('dashboard.status.generated')
    : s === 2
      ? t('dashboard.status.ongoing')
      : t('dashboard.status.draft')
}
function statusType(s) {
  return s === 1 ? 'success' : s === 2 ? 'primary' : 'info'
}

/** Jump relative to /world/:id. */
function go(sub) {
  router.push(`/world/${projectId}${sub}`)
}

/**
 * Entry to the full-screen world initialisation page after a confirmation. The page merges
 * eleven steps into five stages that run in sequence, can pause and skip completed content.
 */
function openWorldInit() {
  ElMessageBox.confirm(
    t('dashboard.initConfirm.body'),
    t('dashboard.initConfirm.title'),
    {
      confirmButtonText: t('dashboard.initConfirm.confirm'),
      cancelButtonText: t('dashboard.initConfirm.cancel'),
      type: 'info'
    }
  )
    .then(() => {
      router.push(`/world/${projectId}/init`)
    })
    .catch(() => {
      /* Cancelled by the user */
    })
}

/** Compact token formatting. */
function fmtTokens(t) {
  const n = Number(t) || 0
  if (n >= 10000) return (n / 10000).toFixed(1) + 'w'
  if (n >= 1000) return (n / 1000).toFixed(1) + 'k'
  return String(n)
}

/** Time display. */
function fmtTime(t) {
  if (!t) return ''
  return String(t).slice(5, 16).replace('T', ' ')
}

/** Recent activity type label. */
function recentTypeLabel(type) {
  return ['event', 'action', 'dialog', 'memory'].includes(type)
    ? t(`dashboard.recent.types.${type}`)
    : type
}
function recentTagType(type) {
  return { event: 'warning', action: 'primary', dialog: 'success', memory: 'info' }[type] || 'info'
}

/** Memory kind label. */
function memKindLabel(m) {
  if (m.type === 'semantic') {
    return m.subtype === 'summary'
      ? t('dashboard.recent.memoryKinds.summary')
      : t('dashboard.recent.memoryKinds.fact')
  }
  if (m.type === 'episodic') return t('dashboard.recent.memoryKinds.episodic')
  if (m.type === 'reflection') return t('dashboard.recent.memoryKinds.reflection')
  if (m.type === 'plan') return t('dashboard.recent.memoryKinds.plan')
  return t('dashboard.recent.memoryKinds.memory')
}

/** Recent activity destination: timeline, dialogue or world detail. */
function jumpTo(r) {
  if (r.type === 'dialog') go('/chat')
  else if (r.type === 'memory') go('/world')
  else go('/timeline')
}

/** Load the project, worldview and clock. */
async function loadBase() {
  try {
    project.value = await fetchProject(projectId)
  } catch (_) {
    /* Ignore */
  }
  try {
    world.value = await fetchWorldSetting(projectId)
  } catch (_) {
    /* Ignore */
  }
  try {
    applyClockPayload(await fetchWorldClock(projectId))
  } catch (_) {
    /* Ignore */
  }
}

// Live clock: interpolation and SSE calibration

/**
 * Merge a clock payload and recalibrate the interpolation anchor. Accepts either a world-clock
 * VO or a sandbox clock event without a standalone calendar name.
 */
function applyClockPayload(data) {
  if (!data) return
  if (!clock.value) clock.value = {}
  Object.assign(clock.value, data)
  const cal = data.calendarName || calendarNameOf(data.gameTimeText)
  if (cal) clock.value.calendarName = cal
  liveGameSecond.value = calcLiveGameSecond()
}

/**
 * Interpolate the current game second. With engine fields it shows the engine's real position;
 * without them it falls back to the flowing clock.
 */
function calcLiveGameSecond() {
  const c = clock.value
  if (!c) return 0
  if (c.engineGameSecond != null) {
    return engineSecondNow(c.engineGameSecond, c.engineRefRealTime, c.rate, c.paused, c.engineTickGameSeconds)
  }
  return gameSecondNow(c.gameSecond, c.refRealTime, c.rate, c.paused)
}

/** Start the local clock tick and refresh it once per real second. */
function startClockTick() {
  stopClockTick()
  clockTick = setInterval(() => {
    liveGameSecond.value = calcLiveGameSecond()
  }, 1000)
  liveGameSecond.value = calcLiveGameSecond()
}

/** Stop the local clock tick. */
function stopClockTick() {
  if (clockTick) {
    clearInterval(clockTick)
    clockTick = null
  }
}

/**
 * Calibrate the anchor from sandbox clock events using the same protocol as the map page. Only
 * clock and sandbox:init clock values are consumed; failures leave the one-shot anchor working.
 */
function connectClockStream() {
  try {
    clockSub = createSubscription({
      url: sandboxStreamUrl(projectId),
      events: ['sandbox:init', 'clock'],
      heartbeatTimeoutMs: 45000,
      onEvent: (name, data) => {
        if (!data) return
        if (name === 'sandbox:init') {
          if (data.clock) applyClockPayload(data.clock)
        } else if (name === 'clock') applyClockPayload(data)
      },
      onError: () => {
        /* The world-clock anchor and local interpolation still work. */
      },
      onGiveUp: () => {
        /* Silence */
      }
    })
  } catch (_) {
    /* Connection failures stay silent */
  }
}

/** Load the metric card values. */
async function loadStats() {
  try {
    const chars = await fetchCharacters(projectId)
    charCount.special = chars.filter((c) => c.type !== 'common').length
    charCount.common = chars.filter((c) => c.type === 'common').length
  } catch (_) {
    /* Ignore */
  }
  try {
    const docs = await fetchKnowledgeDocs(projectId)
    kb.docs = docs.length
    kb.chunks = docs.reduce((s, d) => s + (d.chunkCount || 0), 0)
    const vec = docs.filter((d) => d.vectorized)
    kb.vectorRate = docs.length ? Math.round((vec.length / docs.length) * 100) : 0
  } catch (_) {
    /* Ignore */
  }
  try {
    const page = await fetchMemories(projectId, { page: 1, size: 200 })
    const list = page.list || []
    memory.total = Number(page.total ?? list.length)
    memory.partial = memory.total > list.length
    if (!memory.partial) {
      memory.project = list.filter((m) => !m.characterId).length
      memory.character = list.length - memory.project
    }
  } catch (_) {
    /* Ignore */
  }
  try {
    const s = await fetchUsageStats({ projectId })
    usage.tokens = (s?.summary?.tokenIn || 0) + (s?.summary?.tokenOut || 0)
    usage.count = s?.summary?.count || 0
  } catch (_) {
    /* Ignore */
  }
}

/** Merge the action timeline, conversations and memory into the latest dozen items. */
async function loadRecent() {
  const items = []
  try {
    const tl = await fetchProjectActionTimeline(projectId, {})
    ;(tl.timeline || []).forEach((n) => {
      items.push({
        type: n.kind === 'event' ? 'event' : 'action',
        time: n.time,
        text: toDisplayText(n.kind === 'event' ? n.content : n.action || n.summary || '').slice(0, 120)
      })
    })
  } catch (_) {
    /* Ignore */
  }
  try {
    const convs = await fetchConversations(projectId)
    ;(convs || []).forEach((c) => {
      items.push({
        type: 'dialog',
        time: c.updatedAt,
        text: t('dashboard.recent.conversation', {
          title: c.title || (c.mode === 'group' ? t('dashboard.recent.groupChat') : t('dashboard.recent.singleChat'))
        })
      })
    })
  } catch (_) {
    /* Ignore */
  }
  try {
    const page = await fetchMemories(projectId, { page: 1, size: 10 })
    ;(page.list || []).forEach((m) => {
      items.push({
        type: 'memory',
        time: m.createdAt,
        text: t('dashboard.recent.memory', { kind: memKindLabel(m), content: m.content }).slice(0, 80)
      })
    })
  } catch (_) {
    /* Ignore */
  }
  const seen = new Set()
  recent.value = items
    .filter((it) => {
      const key = `${it.type}|${String(it.text || '').slice(0, 24)}`
      if (seen.has(key)) return false
      seen.add(key)
      return true
    })
    .sort((a, b) => String(b.time || '').localeCompare(String(a.time || '')))
    .slice(0, 12)
}

onMounted(() => {
  loadBase()
  loadStats()
  loadRecent()
  startClockTick()
  connectClockStream()
  loadRtState()
  loadMacro()
  loadInitStatus()
  macroTimer = setInterval(loadMacro, 60000) // Refresh macro metrics every minute.
})
onBeforeUnmount(() => {
  stopClockTick()
  if (macroTimer) {
    clearInterval(macroTimer)
    macroTimer = null
  }
  if (clockSub) {
    clockSub.close()
    clockSub = null
  }
})

// Realtime decision state: display and manual override only; page presence drives the rest

/** Fetch the activation state; this page only displays it and toggles the manual override. */
async function loadRtState() {
  try {
    const st = await fetchRealtimeDecision(projectId)
    if (st) {
      rtDecision.active = !!st.active
      rtDecision.manualEnabled = !!st.manualEnabled
      rtDecision.sandboxActive = !!st.sandboxActive
      rtDecision.evolutionActive = !!st.evolutionActive
    }
  } catch (_) {
    /* Silence */
  }
}

/** Manual override: the world keeps advancing even without opening the map page. */
async function toggleRtManual(enabled) {
  rtBusy.value = true
  try {
    const st = await setRealtimeDecision(projectId, { action: 'set', enabled })
    if (st) {
      rtDecision.active = !!st.active
      rtDecision.manualEnabled = !!st.manualEnabled
    }
  } catch (_) {
    /* Silence */
  } finally {
    rtBusy.value = false
  }
}

/** Full explanation of realtime decision activation for the tooltip. */
const rtStatusHint = computed(() => {
  const parts = []
  if (rtDecision.manualEnabled) parts.push(t('dashboard.realtime.manual'))
  if (rtDecision.sandboxActive) parts.push(t('dashboard.realtime.sandbox'))
  if (rtDecision.evolutionActive) parts.push(t('dashboard.realtime.evolution'))
  const why = parts.length
    ? t('dashboard.realtime.source', { sources: parts.join(' + ') })
    : t('dashboard.realtime.noSource')
  return t('dashboard.realtime.hint', { why })
})

/** Header actions handed to the shared toolbar for priority and overflow. */
const welcomeActions = computed(() => [
  {
    key: 'chat',
    label: t('dashboard.realtime.actions.chat'),
    icon: 'ChatDotRound',
    kind: 'primary',
    title: t('dashboard.realtime.actions.chatTitle')
  },
  {
    key: 'sandbox',
    label: t('dashboard.realtime.actions.sandbox'),
    icon: 'MapLocation',
    title: t('dashboard.realtime.actions.sandboxTitle')
  },
  {
    key: 'characters',
    label: t('dashboard.realtime.actions.characters'),
    icon: 'Plus',
    title: t('dashboard.realtime.actions.charactersTitle')
  },
  {
    key: 'init',
    label: t('dashboard.realtime.actions.init'),
    icon: 'Setting',
    kind: 'danger',
    title: t('dashboard.realtime.actions.initTitle')
  }
])

/** Dispatch header actions. */
function onWelcomeAction(key) {
  if (key === 'chat') {
    go('/chat')
    return
  }
  if (key === 'sandbox') {
    go('/sandbox')
    return
  }
  if (key === 'characters') {
    go('/characters')
    return
  }
  if (key === 'init') {
    openWorldInit()
    return
  }
}
</script>

<style scoped>
/* PageShell supplies width and centring. The page fills the available height: header, macro
   overview, metrics and recent activity, with the last card taking the remaining space. */
.dashboard-view {
  display: flex;
  flex-direction: column;
  gap: 12px;
  height: 100%;
  min-height: 0;
}

/* Incomplete initialisation banner */
.dash-init-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 18px;
  border-left: 3px solid var(--el-color-warning, #e6a23c);
}
.dib-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.dib-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.dib-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.6;
}
@media (max-width: 900px) {
  .dash-init-banner {
    flex-direction: column;
    align-items: flex-start;
  }
}

/* Header card: world name, status, current time and primary actions */
.dash-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 24px;
  padding: 18px 24px;
  flex: none;
}
.dh-main {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}
.dh-title {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
/* Pills in the title row never shrink so long world names cannot clip their labels. */
.dh-title > * {
  flex: none;
}
.dh-title :deep(.el-tag) {
  white-space: nowrap;
}
.dh-name {
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--text-primary);
}
.dh-sim {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-left: 4px;
}
.dh-clock {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
}
.dh-clock-value {
  font-size: var(--fs-title);
  font-weight: 600;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.dh-clock-rate {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
/* Clamp the summary to two lines so long summaries do not stretch the card. */
.dh-summary {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.dh-ops {
  flex: none;
}
@media (max-width: 900px) {
  .dash-head {
    flex-direction: column;
  }
  .dh-ops {
    align-self: stretch;
  }
}

/* World overview: six macro cells in one row */
.world-ov-card {
  padding: 16px 24px;
  display: flex;
  align-items: flex-start;
  gap: 18px;
  flex: none;
}
.wo-cell {
  flex: 1;
  min-width: 96px;
}
.wo-divider {
  width: 1px;
  height: 44px;
  background: var(--border-l1);
  flex-shrink: 0;
}
.wo-label {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-bottom: 6px;
}
.wo-value {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
/* Notes wrap instead of being truncated so the explanation stays readable. */
.wo-sub {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-top: 4px;
  line-height: 1.5;
  white-space: normal;
  overflow-wrap: anywhere;
}

/* Metrics row */
.stats-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 16px;
}
/* Legacy stat card classes were replaced by MetricCard; keep only the shared overrides. */
.stat-card {
  padding: 16px 20px;
  cursor: pointer;
  transition: all var(--duration-control) var(--ease-standard);
}
.stat-card:hover {
  border-color: var(--brand-primary);
  box-shadow: var(--card-shadow-hover);
}
.stat-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 10px;
}
.stat-nums {
  display: flex;
  gap: 28px;
}
.stat-num {
  display: flex;
  flex-direction: column;
}
.stat-num .num {
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--brand-primary);
  line-height: 1.2;
}
.stat-num .lbl {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.stat-link {
  font-size: var(--fs-body-sm);
  color: var(--brand-primary);
  margin-top: 10px;
}

/* Simulation status cell: status pill, explanation and actions; labels never wrap vertically. */
.wo-value {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.wo-rt-note {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  cursor: help;
  white-space: nowrap;
}
.wo-state-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 6px;
  flex-wrap: wrap;
}
.wo-switch {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.wo-switch-label {
  white-space: nowrap;
  cursor: help;
}

/* Recent activity fills the remaining height and scrolls inside the card. */
.recent-card {
  padding: 16px 20px;
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.recent-title {
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 12px;
  flex: none;
}
.recent-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-secondary);
  font-size: var(--fs-body);
  text-align: center;
  padding: 20px 0;
}
.recent-list {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}
.recent-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 8px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  transition: background var(--duration-hover) var(--ease-standard);
  border-bottom: 1px solid var(--border-light);
}
.recent-item:last-child {
  border-bottom: none;
}
.recent-item:hover {
  background: var(--bg-light);
}
.recent-time {
  font-size: var(--fs-body-sm);
  color: var(--text-placeholder);
  width: 110px;
  flex-shrink: 0;
}
.recent-text {
  flex: 1;
  font-size: var(--fs-body);
  color: var(--text-regular);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Phone portrait: the header title row opts every child out of shrinking, so the simulation pill
   plus the realtime note and switch kept their full 444px and pushed the whole card past the
   screen edge. They get their own wrapped row instead, and the six-cell macro card becomes two
   rows of three with the dividers dropped. */
html[data-viewport='phone'] .dh-title > * {
  flex: 0 1 auto;
  min-width: 0;
}
html[data-viewport='phone'] .dh-sim {
  flex: 1 1 100%;
  margin-left: 0;
  gap: 8px;
}
html[data-viewport='phone'] .dh-clock-value {
  font-size: var(--fs-subtitle);
}
html[data-viewport='phone'] .dash-head {
  padding: 14px;
  gap: 14px;
}
html[data-viewport='phone'] .world-ov-card {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 14px;
  padding: 14px;
}
html[data-viewport='phone'] .wo-cell {
  min-width: 0;
}
html[data-viewport='phone'] .wo-divider {
  display: none;
}
</style>
