<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  You may not use this file except in compliance with the License.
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
  <!-- Default world landing page: what is happening right now.
       The map always leads; the clock and vitals sit above it, and the roster and world
       evolution open on demand in drawers. -->
  <div class="hm-home project-col">
    <!-- One top container holds clock controls, the next-step hint and four vitals. -->
    <section class="hm-head">
      <HomeTopbar
        flat
        :clock="clock"
        :clock-text="clockText"
        :rt-decision="rtDecision"
        :weather="weather"
        :live-connected="liveConnected"
        :clock-busy="clockBusy"
        :advancing="advancing"
        :rt-busy="rtBusy"
        :weather-busy="weatherBusy"
        @rate-change="onRateChange"
        @toggle-pause="togglePause"
        @advance="advanceOne"
        @rt-toggle="toggleRtManual"
        @weather-change="onWeatherChange"
        @open-intervene="interveneOpen = true"
        @open-roleplay="roleplayOpen = true"
        @world-running-change="onWorldRunningChange"
        @enable-run="enableWorldRun"
      />

      <!-- Answer "what can I do now" before inviting the player to explore the map. -->
      <NextMoveBar flat :move="nextMove" @go="goTo" @act="onNextAct" />

      <!-- Four vitals; everything else lives in the World drawer. -->
      <div class="hm-strip">
        <div class="hm-vitals">
          <div v-for="v in vitals" :key="v.key" class="hm-vital" :title="v.hint">
            <span class="hm-vital-label">{{ v.label }}</span>
            <span class="hm-vital-value" :class="v.tone"
              >{{ v.value }}<em v-if="v.unit">{{ v.unit }}</em></span
            >
          </div>
        </div>
        <div class="hm-strip-right">
          <span v-if="!npcList.length" class="hm-strip-note is-off">{{ t('home.strip.noResidents') }}</span>
          <span v-else-if="clock.worldRunning !== 1" class="hm-strip-note is-off">{{ t('home.strip.stopped') }}</span>
          <span v-else-if="clock.paused" class="hm-strip-note is-paused">{{ t('home.strip.paused') }}</span>
          <span v-else class="hm-strip-note is-live">
            <i class="hm-live-dot" aria-hidden="true" />{{ t('home.strip.running') }}
          </span>
        </div>
      </div>
    </section>

    <HomeNarrativeCard
      compact
      :story="story"
      :has-story="hasStory"
      :source="source"
      :hooks="hooks"
      :main-line="mainLine"
      :today-beat="todayBeat"
      :failed="narrativeFailed"
      @view-threads="goThreads"
    />

    <!-- Map stage -->
    <div class="hm-stage">
      <WorldMapPixi
        :project-id="projectId"
        :night="nightAmount"
        :npcs="npcList"
        :scene-size="sceneSize"
        :selected-ref="selectedRef"
        @pick-feature="onPickMapFeature"
        @pick-empty="onPickEmpty"
        @ready="onMapReady"
      />

      <!-- Location card for a clicked area, building or home. -->
      <HomeLocationCard
        v-if="locationDetail"
        :detail="locationDetail"
        @close="locationDetail = null"
        @select-npc="selectNpcByName"
      />
    </div>

    <!-- Bottom dock: the latest event plus three on-demand entries. -->
    <div class="hm-dock">
      <button type="button" class="hm-now" :title="latestEvent.text || t('home.dock.openLive')" @click="openLive">
        <span class="hm-now-dot" :class="{ 'is-quiet': !latestEvent.time }" aria-hidden="true" />
        <Transition name="hm-now" mode="out-in">
          <span :key="latestEvent.key" class="hm-now-body">
            <span v-if="latestEvent.time" class="hm-now-time">{{ latestEvent.time }}</span>
            <span class="hm-now-text">{{ latestEvent.text }}</span>
          </span>
        </Transition>
        <span class="hm-now-more">{{ t('home.dock.live') }}</span>
      </button>
      <div class="hm-dock-actions">
        <button type="button" class="hm-dock-btn" :title="t('home.dock.openCast')" @click="castOpen = true">
          {{ t('home.dock.cast') }}<span class="hm-dock-count">{{ npcList.length }}</span>
        </button>
        <button type="button" class="hm-dock-btn" :title="t('home.dock.openWorld')" @click="worldOpen = true">
          {{ t('home.dock.world') }}
        </button>
        <button type="button" class="hm-dock-btn" :title="t('home.dock.openIntervene')" @click="interveneOpen = true">
          {{ t('home.dock.intervene') }}
        </button>
      </div>
    </div>

    <!-- Character roster drawer -->
    <el-drawer v-model="castOpen" direction="ltr" size="372px" :with-header="false" class="h-drawer hm-drawer">
      <div class="hm-drawer-body">
        <CharacterActivityPanel
          :npcs="npcList"
          :selected-ref="selectedRef"
          :moving-map="movingMap"
          :filter="filter"
          @select="selectNpc"
          @change-filter="filter = $event"
          @talk="doTalk"
          @act="doAction"
          @event-inject="doEvent"
          @ask="askAssistantAbout"
        />
      </div>
    </el-drawer>

    <!-- World evolution drawer -->
    <el-drawer v-model="worldOpen" direction="rtl" size="408px" :with-header="false" class="h-drawer hm-drawer">
      <div class="hm-drawer-body is-column">
        <header class="hm-drawer-head">
          <span class="hm-drawer-title">{{ t('home.dock.world') }}</span>
          <span class="hm-drawer-hint">{{ t('home.dock.worldHint') }}</span>
          <button type="button" class="hm-drawer-close" :title="t('home.dock.close')" @click="worldOpen = false">
            ×
          </button>
        </header>
        <WorldEvolutionPanel
          :feed="feed"
          :macro="macro"
          :curve-data="curveData"
          :curve-open="curveOpen"
          :meso-groups="mesoGroups"
          :emergence-events="emergenceEvents"
          :ai-runtime="aiRuntime"
          :ai-window="aiWindow"
          @toggle-curve="toggleCurve"
          @clear-feed="feed = []"
        />
      </div>
    </el-drawer>

    <!-- Intervention drawer -->
    <InterventionDrawer
      v-model="interveneOpen"
      :npcs="npcList"
      :clock="clock"
      @talk="doTalk"
      @act="doAction"
      @event-inject="doEvent"
      @rate-change="onRateChange"
      @pause="togglePause"
      @advance="advanceOne"
    />

    <!-- Roleplay drawer -->
    <RoleplayDrawer v-model="roleplayOpen" :project-id="projectId" />

    <!-- Initial loading mask -->
    <div v-if="!loaded" v-loading="true" class="hm-loading" />
  </div>
</template>

<script setup>
/**
 * World map, the default landing page.
 *
 * The template only wires clock controls, four vitals, the map, drawers and the latest
 * event row. State and data loading live in useHomeStation.
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import HomeTopbar from '../components/HomeTopbar.vue'
import NextMoveBar from '../components/NextMoveBar.vue'
import WorldMapPixi from '../components/WorldMapPixi.vue'
import CharacterActivityPanel from '../components/CharacterActivityPanel.vue'
import WorldEvolutionPanel from '../components/WorldEvolutionPanel.vue'
import InterventionDrawer from '../components/InterventionDrawer.vue'
import RoleplayDrawer from '../components/RoleplayDrawer.vue'
import HomeLocationCard from '../components/HomeLocationCard.vue'
import HomeNarrativeCard from '../components/HomeNarrativeCard.vue'
import { useHomeStation } from '../composables/useHomeStation'
import { useHomeNarrative } from '../composables/useHomeNarrative'
import { useNextMove } from '../composables/useNextMove'
import { fetchWorldInitStatus } from '@/shared/api/worldInit'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const projectId = Number(route.params.id)

const {
  clock,
  clockText,
  nightAmount,
  liveConnected,
  clockBusy,
  advancing,
  rtDecision,
  rtBusy,
  weather,
  weatherBusy,
  onRateChange,
  togglePause,
  advanceOne,
  toggleRtManual,
  onWeatherChange,
  onWorldRunningChange,
  enableWorldRun,
  npcList,
  selectedRef,
  movingMap,
  filter,
  selectNpc,
  doTalk,
  doAction,
  doEvent,
  askAssistantAbout,
  sceneSize,
  onPickMapFeature,
  onPickEmpty,
  onMapReady,
  locationDetail,
  selectNpcByName,
  feed,
  macro,
  curveData,
  curveOpen,
  mesoGroups,
  emergenceEvents,
  aiRuntime,
  aiWindow,
  toggleCurve,
  interveneOpen,
  roleplayOpen,
  loaded
} = useHomeStation(projectId)

const {
  story,
  hasStory,
  source,
  hooks,
  mainLine,
  todayBeat,
  failed: narrativeFailed
} = useHomeNarrative(projectId, clock)

/** Drawer switches for the character roster and world evolution. */
const castOpen = ref(false)
const worldOpen = ref(false)

/** World setup status; null means unavailable, which is treated as non-blocking. */
const initStatus = ref(null)

/** Next step derived from setup, cast size and running state. */
const nextMove = useNextMove(() => ({
  projectId,
  initStatus: initStatus.value,
  npcCount: npcList.value.length,
  worldRunning: clock.worldRunning ?? null,
  paused: clock.paused ?? null
}))

/** Navigate from the next-step bar. */
function goTo(path) {
  if (path) router.push(path)
}

/** Delegate next-step actions to the clock controls instead of duplicating them. */
function onNextAct(act) {
  if (act === 'enable-run') enableWorldRun()
  else if (act === 'resume') togglePause()
}

onMounted(async () => {
  try {
    initStatus.value = await fetchWorldInitStatus(projectId)
  } catch (_) {
    initStatus.value = null
  }
})

/** Four vitals that answer how the world is doing right now. */
const vitals = computed(() => {
  const m = macro.value || {}
  const num = (v, digits = 0) =>
    v === null || v === undefined || Number.isNaN(Number(v)) ? '—' : Number(v).toFixed(digits)
  return [
    {
      key: 'population',
      label: t('home.vitals.population.label'),
      value: num(m.population),
      unit: t('home.vitals.population.unit'),
      hint: t('home.vitals.population.hint')
    },
    {
      key: 'grain',
      label: t('home.vitals.grainPrice.label'),
      value: num(m.grainPrice, 1),
      unit: t('home.vitals.grainPrice.unit'),
      hint: t('home.vitals.grainPrice.hint')
    },
    {
      key: 'grievance',
      label: t('home.vitals.grievance.label'),
      value: num(m.grievance),
      unit: t('home.vitals.grievance.unit'),
      tone: Number(m.grievance) >= 60 ? 'is-bad' : '',
      hint: t('home.vitals.grievance.hint')
    },
    {
      key: 'cast',
      label: t('home.vitals.cast.label'),
      value: npcList.value.length,
      unit: t('home.vitals.cast.unit'),
      hint: t('home.vitals.cast.hint')
    }
  ]
})

/** Placeholder when the feed has no event. */
const pausedHintText = computed(() =>
  clock.worldRunning !== 1 ? t('home.pause.stoppedHint') : t('home.pause.quietHint')
)

/** Latest event shown in the bottom row. */
const latestEvent = computed(() => {
  const last = feed.value && feed.value.length ? feed.value[feed.value.length - 1] : null
  if (!last) {
    return { key: 'empty', time: '', text: pausedHintText.value }
  }
  return {
    key: `${last.time}-${last.text}`,
    time: last.time || '',
    text: last.text || (last.badgeKey ? t(last.badgeKey) : last.badge) || ''
  }
})

/** Open the world livestream. */
function openLive() {
  router.push(`/world/${projectId}/live`)
}

/** Opens the existing timeline grouped by narrative thread. */
function goThreads() {
  router.push({ path: `/world/${projectId}/timeline`, query: { group: 'thread' } })
}
</script>

<style scoped>
.hm-home {
  display: flex;
  flex-direction: column;
  width: 100%;
  height: 100%;
  min-height: 0;
  gap: 10px;
  padding: 10px;
  background: var(--hm-page-bg);
  box-sizing: border-box;
}

/* ===== 顶部单容器：控制行 / 下一步 / 体征行 ===== */
.hm-head {
  flex: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 14px 8px;
  background: var(--hm-panel);
  border: 1px solid var(--hm-border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lv1);
}

/* 体征行：虚线分隔代替第二张卡——同一容器里的两组信息，靠分隔线分层而不是靠卡片边缘 */
.hm-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 30px;
  padding-top: 8px;
  border-top: 1px dashed var(--hm-border-soft);
}
.hm-vitals {
  display: flex;
  align-items: center;
  gap: 28px;
  min-width: 0;
}
.hm-vital {
  display: flex;
  align-items: baseline;
  gap: 8px;
  white-space: nowrap;
}
.hm-vital-label {
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
}
.hm-vital-value {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--hm-text);
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}
.hm-vital-value em {
  margin-left: 3px;
  font-style: normal;
  font-size: var(--fs-caption);
  font-weight: 400;
  color: var(--hm-text-faint);
}
.hm-vital-value.is-bad {
  color: var(--hm-red);
}
.hm-strip-right {
  flex: none;
}
.hm-strip-note {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
  white-space: nowrap;
}
.hm-strip-note.is-live {
  color: var(--hm-green);
}
.hm-strip-note.is-paused {
  color: var(--hm-gold-soft);
}
.hm-live-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: currentColor;
  box-shadow: 0 0 0 0 currentColor;
  animation: hm-live-pulse var(--anim-drift) var(--ease-standard) infinite;
}
@keyframes hm-live-pulse {
  0%,
  100% {
    opacity: 1;
    transform: scale(1);
  }
  50% {
    opacity: 0.45;
    transform: scale(0.82);
  }
}

/* ===== 地图舞台 ===== */
.hm-stage {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  border-radius: var(--radius-lg);
  overflow: hidden;
  background: #cfe4ee;
}

/* 底部事件条：一行「此刻」，点进世界直播；与地图同宽、独占一行，不压地图内容 */
.hm-dock {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  justify-content: space-between;
  /* 给右下角常驻的助手悬浮球让位：底部动作按钮不压到球上 */
  padding-right: 66px;
}
.hm-now {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  height: 40px;
  padding: 0 12px;
  border: 1px solid var(--hm-border-soft);
  border-radius: var(--radius-md);
  background: var(--hm-panel-strong);
  box-shadow: var(--shadow-lv2);
  color: var(--hm-text);
  font-family: inherit;
  font-size: var(--fs-body-sm);
  text-align: left;
  cursor: pointer;
  transition:
    border-color var(--duration-hover) var(--ease-standard),
    box-shadow var(--duration-hover) var(--ease-standard);
}
.hm-now:hover {
  border-color: var(--hm-border-strong);
  box-shadow: var(--shadow-lv3);
}
.hm-now:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring);
}
.hm-now-dot {
  flex: none;
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  background: var(--hm-green);
}
.hm-now-dot.is-quiet {
  background: var(--hm-text-faint);
}
.hm-now-body {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  flex: 1;
}
.hm-now-time {
  flex: none;
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
  font-variant-numeric: tabular-nums;
}
.hm-now-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hm-now-more {
  flex: none;
  font-size: var(--fs-meta);
  color: var(--accent-text);
}
/* 事件切换：短淡入上移，不干扰阅读 */
.hm-now-enter-active,
.hm-now-leave-active {
  transition:
    opacity var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
}
.hm-now-enter-from {
  opacity: 0;
  transform: translateY(4px);
}
.hm-now-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

.hm-dock-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
}
.hm-dock-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 14px;
  border: 1px solid var(--hm-border-soft);
  border-radius: var(--radius-md);
  background: var(--hm-panel-strong);
  box-shadow: var(--shadow-lv1);
  color: var(--hm-text-soft);
  font-family: inherit;
  font-size: var(--fs-body-sm);
  cursor: pointer;
  transition:
    background var(--duration-hover) var(--ease-standard),
    border-color var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard);
}
.hm-dock-btn:hover {
  background: var(--hm-panel);
  border-color: var(--hm-border-strong);
  color: var(--hm-text);
}
.hm-dock-btn:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring);
}
.hm-dock-count {
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
  font-variant-numeric: tabular-nums;
}

/* ===== 抽屉内容 ===== */
.hm-drawer-body {
  height: 100%;
  min-height: 0;
  display: flex;
}
.hm-drawer-body.is-column {
  flex-direction: column;
  padding: 12px;
  gap: 10px;
  box-sizing: border-box;
  background: var(--bg-layer-1);
}
.hm-drawer-head {
  flex: none;
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.hm-drawer-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
}
.hm-drawer-hint {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.hm-drawer-close {
  margin-left: auto;
  align-self: center;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-tertiary);
  font-size: var(--fs-subtitle);
  line-height: 1;
  cursor: pointer;
}
.hm-drawer-close:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.hm-drawer-close:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring-inset);
}
.hm-loading {
  position: absolute;
  inset: 0;
  z-index: 9;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* 窄窗兜底：体征条改为换行，地图让出高度而不是被压扁 */
@media (max-width: 1180px) {
  .hm-vitals {
    gap: 18px;
  }
  .hm-strip-note {
    display: none;
  }
}
@media (max-width: 900px) {
  .hm-strip {
    flex-wrap: wrap;
  }
  .hm-dock {
    flex-direction: column;
    align-items: stretch;
  }
  .hm-dock-actions {
    justify-content: flex-end;
  }
}

/* Phone portrait: the page scrolls instead of dividing one screen height between four bands, and
   the vitals become a two-column grid because four of them do not fit a 390px row. */
html[data-viewport='phone'] .hm-home {
  height: auto;
  min-height: 100%;
  padding: 8px;
}
/* The single top container keeps one gap step on a phone: the control row already wraps into three lines */
html[data-viewport='phone'] .hm-head {
  padding: 10px 12px 8px;
  gap: 6px;
}
html[data-viewport='phone'] .hm-strip {
  flex-wrap: wrap;
  gap: 6px;
  min-height: 0;
}
html[data-viewport='phone'] .hm-stage {
  flex: none;
  height: min(58vh, 400px);
  min-height: 300px;
}
html[data-viewport='phone'] .hm-vitals {
  flex: 1 1 100%;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px 12px;
  padding: 2px 0;
}
</style>
