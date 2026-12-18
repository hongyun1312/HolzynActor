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
  <div v-loading="loading" class="wg-pane">
    <!-- Clock, its three state tags and the stock counts answer one question: where is the
         world right now. They share a surface so the page opens with three cards, not five. -->
    <div class="wg-card tech-card">
      <div class="wg-head">
        <div class="wg-clock-main">
          <span class="wg-clock-label">{{ t('observe.overview.engineLocation') }}</span>
          <span class="wg-clock-value">{{ clockText }}</span>
        </div>
        <div class="wg-clock-tags">
          <el-tag size="small" effect="plain" type="info">{{
            t('common.clock.dayNumber', { day: overview?.time?.gameDay ?? '—' })
          }}</el-tag>
          <el-tag size="small" effect="light" :type="overview?.time?.paused ? 'warning' : 'success'">
            {{ overview?.time?.paused ? t('observe.overview.clockPaused') : t('observe.overview.clockRunning') }}
          </el-tag>
          <el-tag size="small" effect="plain" :type="overview?.time?.worldRunning ? 'success' : 'info'">
            {{ overview?.time?.worldRunning ? t('observe.overview.worldRunning') : t('observe.overview.worldIdle') }}
          </el-tag>
        </div>
      </div>
      <div class="wg-counts">
        <div v-for="c in countCells" :key="c.key" class="wg-count">
          <span class="wg-count-num">{{ c.value ?? '—' }}</span>
          <span class="wg-count-label">{{ c.label }}</span>
        </div>
      </div>
    </div>

    <!-- Macro summary -->
    <div class="wg-card tech-card">
      <div class="wg-card-title">{{ t('observe.overview.macroTitle') }}</div>
      <div class="wg-macro">
        <div v-for="m in macroCells" :key="m.label" class="wg-macro-cell">
          <div class="wg-macro-label">{{ m.label }}</div>
          <div class="wg-macro-value">{{ m.value }}</div>
        </div>
      </div>
      <div v-if="overview?.macro?.summary" class="wg-summary">{{ overview.macro.summary }}</div>
      <div class="wg-macro-top">
        <span v-if="overview?.macro?.topFaction"
          >{{ t('observe.overview.topFaction') }} <b>{{ overview.macro.topFaction }}</b></span
        >
        <span v-if="overview?.macro?.topIssue"
          >{{ t('observe.overview.topIssue') }} <b>{{ overview.macro.topIssue }}</b></span
        >
        <span v-if="overview?.macro?.season"
          >{{ t('observe.overview.season') }} <b>{{ seasonLabel(overview.macro.season) }}</b></span
        >
      </div>
    </div>

    <!-- Events and chronicles are both reverse-chronological logs, so they share one surface
         split by a hairline. Each column keeps its own title, count and empty state. -->
    <div class="wg-card tech-card wg-records">
      <div class="wg-col">
        <div class="wg-card-title">{{ t('observe.overview.recentEventsTitle', { count: recentEvents.length }) }}</div>
        <div v-if="!recentEvents.length" class="wg-empty">
          <span class="wg-empty-title">{{ t('observe.overview.noEventsTitle') }}</span>
          <span class="wg-empty-hint">{{ t('observe.overview.noEventsHint') }}</span>
        </div>
        <div v-for="e in recentEvents" :key="e.id" class="wg-row">
          <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
          <span class="wg-row-main">{{ cleanTitle(e.title) || t('observe.common.untitled') }}</span>
          <span class="wg-row-sub"
            >{{ fmtHour(e.gameHour) }}<template v-if="e.locationName"> · {{ e.locationName }}</template></span
          >
        </div>
      </div>
      <div class="wg-col">
        <div class="wg-card-title">{{
          t('observe.overview.recentChroniclesTitle', { count: overview?.recentChronicles?.length || 0 })
        }}</div>
        <div v-if="!overview?.recentChronicles?.length" class="wg-empty">
          <span class="wg-empty-title">{{ t('observe.overview.noChroniclesTitle') }}</span>
          <span class="wg-empty-hint">{{ t('observe.overview.noChroniclesHint') }}</span>
        </div>
        <div v-for="c in overview?.recentChronicles || []" :key="c.id" class="wg-row is-chronicle">
          <span class="wg-day">{{ t('common.clock.dayNumber', { day: c.gameDay }) }}</span>
          <span class="wg-row-main">{{ c.title }}</span>
          <span class="wg-row-sub">{{ chronicleSub(c) }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * World graph · overview pane: engine clock, stock counts, macro summary, events and chronicles.
 *
 * Pure renderer. The page composable owns loading and shaping; this component only formats
 * three things the backend emits untranslated: the season enum, the chronicle source enum and
 * the internal reference prefix in event titles.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Overview loading flag */
  loading: { type: Boolean, default: false },
  /** Overview payload */
  overview: { type: Object, default: null },
  /** Stock count cells (five figures: locations, characters, events, relations, factions) */
  countCells: { type: Array, default: () => [] },
  /** Macro cells (six figures: population, grain price, grain stock, market, grievance, harvest) */
  macroCells: { type: Array, default: () => [] },
  /** Event kind label resolver */
  kindLabel: { type: Function, required: true },
  /** Game hour formatter */
  fmtHour: { type: Function, required: true },
  /** Fallback time text builder */
  timeText: { type: Function, required: true }
})

/** Strip the calendar prefix: the topbar already names the world, so showing it twice wastes a line */
const clockText = computed(() => {
  const time = props.overview?.time
  const full = time?.gameTimeText || props.timeText(time) || '—'
  const cal = time?.calendarName
  return cal && full.startsWith(cal) ? full.slice(cal.length).trim() || full : full
})

/** Season enum to localized label; unknown values stay raw. */
function seasonLabel(s) {
  if (!s) return ''
  const key = String(s).toLowerCase()
  const known = ['spring', 'summer', 'autumn', 'fall', 'winter', 'monsoon', 'dry']
  return known.includes(key) ? t(`observe.overview.seasons.${key}`) : s
}

/** Drop relation ledger rows: "A on B +3" is bookkeeping, not a readable plot event, and it
 *  crowded out the real events (18 of 20 rows in one measured screen). */
const recentEvents = computed(() => (props.overview?.recentEvents || []).filter((e) => e.kind !== 'relation'))

/** Strip the internal reference prefix from an event title. */
function cleanTitle(text) {
  return String(text || '').replace(/^(?:npc|char|character|crowd|common)[:：]\s*\d+\s*[：:]\s*/i, '')
}

/** Chronicle source enum to localized label; unknown English enums stay hidden. */
function originLabel(s) {
  if (!s) return ''
  const key = String(s).toLowerCase()
  const known = ['daily', 'instant', 'hourly', 'weekly', 'manual', 'ai', 'evolution', 'system']
  if (known.includes(key)) return t(`observe.overview.cadence.${key}`)
  return /^[\x20-\x7f]+$/.test(String(s)) ? '' : String(s)
}

/** Chronicle row meta: season and source, either one may be missing */
function chronicleSub(c) {
  return [seasonLabel(c?.season), originLabel(c?.source)].filter(Boolean).join(' · ')
}
</script>

<style scoped>
.wg-pane {
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
  min-height: 0;
}

/* ===== Overview card ===== */
.wg-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3, 12px);
  flex-wrap: wrap;
}
.wg-clock-main {
  display: flex;
  align-items: baseline;
  gap: var(--space-2, 8px);
}
.wg-clock-label {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}
.wg-clock-value {
  font-size: var(--fs-title);
  font-weight: 600;
  color: var(--text-primary);
  letter-spacing: 0.5px;
}
.wg-clock-tags {
  display: flex;
  gap: var(--space-2, 8px);
  flex-wrap: wrap;
}

/* Stock counts read as one strip: figure then label, no frame per cell. Five bordered tiles
   inside the overview card were the densest thing on the page. */
.wg-counts {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-1, 4px) var(--space-6, 24px);
  padding-top: var(--space-2, 8px);
  border-top: 1px solid var(--border-l1);
}
.wg-count {
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.wg-count-num {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.wg-count-label {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}

/* ===== Generic card ===== */
.wg-card {
  padding: var(--space-4, 16px);
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}
.wg-card-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}

/* ===== Recent records: one surface, two columns ===== */
.wg-records {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0;
  padding: 0;
}
.wg-col {
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  min-width: 0;
  min-height: 240px;
  padding: var(--space-4, 16px);
}
.wg-col + .wg-col {
  border-left: 1px solid var(--border-l1);
}
/* Below the 1024 breakpoint the two columns stack, so the divider has to follow the axis */
@media (max-width: 1024px) {
  .wg-records {
    grid-template-columns: 1fr;
  }
  .wg-col + .wg-col {
    border-left: 0;
    border-top: 1px solid var(--border-l1);
  }
}

/* ===== Macro ===== */
.wg-macro {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(120px, 1fr));
  gap: var(--space-2, 8px);
}
.wg-macro-cell {
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  padding: var(--space-2, 8px) 10px;
}
.wg-macro-label {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}
.wg-macro-value {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
}
.wg-summary {
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  color: var(--text-regular);
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  padding: 10px 12px;
}
.wg-macro-top {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
}

/* ===== List rows ===== */
.wg-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0;
  border-bottom: 1px dashed var(--border-l1);
  min-width: 0;
}
.wg-row:last-child {
  border-bottom: none;
}
.wg-row-main {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-body-sm);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wg-row-sub {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  white-space: nowrap;
}
.wg-kind {
  flex: none;
}
.wg-day {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  white-space: nowrap;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}
.wg-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 120px;
  padding: 22px 0;
  text-align: center;
}
.wg-empty-title {
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
}
.wg-empty-hint {
  color: var(--text-tertiary);
  font-size: var(--fs-meta);
}
</style>
