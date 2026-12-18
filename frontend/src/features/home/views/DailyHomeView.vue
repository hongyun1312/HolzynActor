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
    Landing page of a daily world ("Today").

    It answers one question: how did today go around here. There is no macro vitals bar (this
    world has no macro layer); the map stays on the left because places, homes and movement are
    what a daily world rests on, and the right side carries what happened today (street talk,
    conversations, actions). The same route renders the world map in a normal world and this page
    here: the mode picks the page, rather than two routes forking.
  -->
  <div class="dy">
    <header class="dy-head">
      <div class="dy-title">
        <span class="dy-eyebrow">{{ t('home.daily.eyebrow') }}</span>
        <h1 class="dy-clock">{{ clockText || '—' }}</h1>
        <p class="dy-sub">
          <span v-if="weather.condition"
            >{{ weatherConditionLabel(weather.condition, t)
            }}<template v-if="weather.temperature != null"> · {{ weather.temperature }}°C</template></span
          >
          <span v-else-if="weather.framePending">{{ t('home.daily.framePending') }}</span>
          <span v-else>{{ t('home.daily.weatherUnknown') }}</span>
          <span class="dy-dot">·</span>
          <span>{{ t('home.daily.residents', { count: npcList.length }) }}</span>
          <span v-if="weather.seasonName" class="dy-dot">·</span>
          <span v-if="seasonText">{{ seasonText }}</span>
        </p>
      </div>
      <div class="dy-ops">
        <el-button :loading="clockBusy" @click="togglePause">{{
          clock.paused ? t('home.daily.resume') : t('home.daily.pause')
        }}</el-button>
        <el-button type="primary" :loading="advancing" @click="advanceOne">{{ t('home.daily.advance') }}</el-button>
      </div>
    </header>

    <div class="dy-body">
      <div class="dy-map">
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
        <HomeLocationCard
          v-if="locationDetail"
          :detail="locationDetail"
          @close="locationDetail = null"
          @select-npc="selectNpcByName"
        />
      </div>

      <aside class="dy-side">
        <HomeNarrativeCard
          :story="story"
          :has-story="hasStory"
          :source="source"
          :hooks="hooks"
          :main-line="mainLine"
          :today-beat="todayBeat"
          :failed="narrativeFailed"
          @view-threads="goThreads"
        />

        <div class="dy-side-head">
          <h2>{{ t('home.daily.today') }}</h2>
          <span class="dy-side-count">{{ t('home.daily.feedCount', { count: todayFeed.length }) }}</span>
        </div>
        <p v-if="!todayFeed.length" class="dy-empty">{{ t('home.daily.feedEmpty') }}</p>
        <ol v-else class="dy-feed">
          <li v-for="(item, i) in todayFeed" :key="i" class="dy-feed-row">
            <span class="dy-feed-time">{{ item.time || '—' }}</span>
            <span class="dy-feed-badge">{{ item.badgeKey ? t(item.badgeKey) : item.badge || item.kind }}</span>
            <span class="dy-feed-text">{{ item.text }}</span>
          </li>
        </ol>

        <div class="dy-links">
          <button type="button" class="dy-link" @click="go('chat')">{{ t('home.daily.links.chat') }}</button>
          <button type="button" class="dy-link" @click="go('characters')">
            {{ t('home.daily.links.characters') }}
          </button>
          <button type="button" class="dy-link" @click="go('timeline')">
            {{ t('home.daily.links.timeline') }}
          </button>
          <button type="button" class="dy-link" @click="go('topology')">
            {{ t('home.daily.links.topology') }}
          </button>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import WorldMapPixi from '../components/WorldMapPixi.vue'
import HomeLocationCard from '../components/HomeLocationCard.vue'
import HomeNarrativeCard from '../components/HomeNarrativeCard.vue'
import { useHomeStation } from '../composables/useHomeStation'
import { useHomeNarrative } from '../composables/useHomeNarrative'
import { seasonLabel, weatherConditionLabel } from '../homeLabels'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
/**
 * Project id as a plain number.
 *
 * It must not be a computed ref: the page's data entry `useHomeStation(projectId)` pastes the
 * value straight into request paths, so a ref turns every call into
 * `/api/v1/worlds/[object Object]/...` with a uniform 400 and leaves the whole page blank
 * ("0 residents / weather unknown") — which is the first screen of daily mode. Route params do
 * not change within this page's lifetime, so reading once matches the normal-mode home page.
 */
const projectId = Number(route.params.id)

const {
  clock,
  clockText,
  clockBusy,
  advancing,
  togglePause,
  advanceOne,
  weather,
  npcList,
  nightAmount,
  sceneSize,
  selectedRef,
  onPickMapFeature,
  onPickEmpty,
  onMapReady,
  locationDetail,
  selectNpcByName,
  feed
} = useHomeStation(projectId)

/**
 * Narrative card: yesterday's story plus the lines left hanging.
 *
 * Reloads hang off the game day (see `useHomeNarrative`), so it refetches only after a day
 * boundary instead of carrying a timer; a failure here dims the card and never the feed.
 */
const {
  story,
  hasStory,
  source,
  hooks,
  mainLine,
  todayBeat,
  failed: narrativeFailed
} = useHomeNarrative(projectId, clock)

/** Show the season by code; fall back to the backend name when it sends one. */
const seasonText = computed(() => seasonLabel(weather.season, t) || weather.seasonName || '')

/**
 * Today's events, newest first, at most 20.
 *
 * What separates this from the world livestream is scope, not source: the livestream is every
 * event in order, this is "what happened on this street today" — only the latest rows, no paging
 * and no filters, because a daily world page should not carry a list that needs operating.
 */
const todayFeed = computed(() => [...(feed.value || [])].slice(-20).reverse())

/** Navigate to another page of this world (chat / characters / timeline / topology). */
function go(rel) {
  router.push(`/world/${projectId}/${rel}`)
}

/** Opens the existing timeline grouped by narrative thread. */
function goThreads() {
  router.push({ path: `/world/${projectId}/timeline`, query: { group: 'thread' } })
}
</script>

<style scoped>
.dy {
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: 100%;
  min-height: 0;
  padding: 16px 18px 18px;
}
.dy-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
.dy-title {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.dy-eyebrow {
  font-size: var(--fs-body-sm);
  letter-spacing: 0.08em;
  color: var(--text-tertiary);
}
.dy-clock {
  margin: 0;
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--text-primary);
}
.dy-sub {
  margin: 0;
  font-size: var(--fs-body);
  color: var(--text-regular);
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.dy-dot {
  color: var(--text-tertiary);
}
.dy-ops {
  display: flex;
  align-items: center;
  gap: 8px;
}
.dy-body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: 14px;
  flex: 1 1 auto;
  min-height: 0;
}
.dy-map {
  position: relative;
  min-height: 0;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  overflow: hidden;
  background: var(--bg-layer-1);
}
.dy-side {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 0;
  padding: 14px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  background: var(--bg-layer-1);
  overflow: hidden;
}
.dy-side-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}
.dy-side-head h2 {
  margin: 0;
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
}
.dy-side-count {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.dy-empty {
  margin: 0;
  font-size: var(--fs-body);
  line-height: 1.7;
  color: var(--text-tertiary);
}
.dy-feed {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
  overflow-y: auto;
  min-height: 0;
}
.dy-feed-row {
  display: grid;
  grid-template-columns: 44px auto minmax(0, 1fr);
  gap: 8px;
  align-items: baseline;
  padding-bottom: 8px;
  border-bottom: 1px dashed var(--border-l1);
}
.dy-feed-time {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.dy-feed-badge {
  font-size: var(--fs-meta);
  padding: 1px 6px;
  border-radius: var(--radius-pill);
  color: var(--text-secondary);
  background: var(--fill-quaternary, rgba(120, 120, 140, 0.1));
}
.dy-feed-text {
  font-size: var(--fs-body);
  line-height: 1.6;
  color: var(--text-regular);
}
.dy-links {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 4px;
  border-top: 1px solid var(--border-l1);
}
.dy-link {
  padding: 6px 12px;
  font-size: var(--fs-body);
  color: var(--text-regular);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  background: transparent;
  cursor: pointer;
}
.dy-link:hover {
  border-color: var(--accent-border);
  color: var(--accent-text);
}
@media (max-width: 1080px) {
  .dy-body {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: minmax(0, 1fr) auto;
  }
  .dy-side {
    max-height: 320px;
  }
}

/* Phone portrait: one column that scrolls with the page instead of a fixed-height grid.
   Keeping height:100% here squeezed the map to ~175px, far less than the 325px the map toolbar
   needs, and the 1.5rem clock filled a third of that with three wrapped lines. */
html[data-viewport='phone'] .dy {
  height: auto;
  min-height: 100%;
  gap: 12px;
  padding: 12px;
  /* The assistant launcher is fixed at bottom-right (48px + 22px inset): without clearance the last
     feed line sits underneath it and reads as cut off (D-12, 414x896 screenshot). */
  padding-bottom: 92px;
}
html[data-viewport='phone'] .dy-head {
  flex-direction: column;
  align-items: stretch;
  gap: 10px;
}
html[data-viewport='phone'] .dy-clock {
  font-size: var(--fs-title);
  line-height: 1.4;
}
html[data-viewport='phone'] .dy-ops {
  width: 100%;
}
html[data-viewport='phone'] .dy-ops :deep(.el-button) {
  flex: 1 1 0;
  margin-left: 0;
}
html[data-viewport='phone'] .dy-body {
  grid-template-rows: none;
  gap: 12px;
}
/* A fixed band rather than a viewport share: the canvas keeps a usable drawing area and the
   floating toolbar and legend stay inside it. */
html[data-viewport='phone'] .dy-map {
  height: min(60vh, 400px);
  min-height: 300px;
}
html[data-viewport='phone'] .dy-side {
  max-height: none;
}
html[data-viewport='phone'] .dy-feed {
  overflow: visible;
}
</style>
