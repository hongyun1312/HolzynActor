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
  <!-- Legend: road grades and character activity. Colors come from the backend palette
       or the shared frontend constants. -->
  <div class="wm-legend">
    <!-- On a phone the legend covers the whole canvas, so it starts folded into a single chip. -->
    <button v-if="isPhone" type="button" class="wm-legend-toggle" @click="rowsOpen = !rowsOpen">
      {{ t('home.map.legend.title')
      }}<span class="wm-legend-caret">{{ rowsOpen ? '▾' : '▸' }}</span>
    </button>
    <template v-if="showRows">
      <div v-for="g in legendRoads" :key="g.grade" class="wm-legend-row">
        <i class="wm-legend-bar" :style="{ background: g.color, height: g.px + 'px' }" />
        <span>{{ g.label }}</span>
      </div>
      <div v-if="legendActivities.length && charactersOn" class="wm-legend-sep" />
      <div v-for="a in charactersOn ? legendActivities : []" :key="a.key" class="wm-legend-row">
        <i class="wm-legend-dot" :style="{ background: a.color }" />
        <span>{{ t(`home.map.legend.activity.${a.key}`) }}</span>
      </div>
    </template>
  </div>

  <!-- Road-grade debug panel, shown only after developer mode is unlocked. It shares the
       legend's grade palette so labels and colors stay in sync. -->
  <div v-if="devUnlocked" class="wm-road-debug">
    <button type="button" class="wm-road-debug-head" @click="emit('toggle-debug')">
      <span class="wm-road-debug-dot" /> {{ t('home.map.legend.debugTitle') }}
      <span class="wm-road-debug-caret">{{ debugOpen ? '▾' : '▸' }}</span>
    </button>
    <div v-if="debugOpen" class="wm-road-debug-body">
      <label v-for="g in roadGradeOptions" :key="g.grade" class="wm-road-debug-row">
        <input type="checkbox" :checked="roadGrades.includes(g.grade)" @change="toggleRoadGrade(g.grade)" />
        <i class="wm-legend-bar" :style="{ background: g.color, height: g.px + 'px' }" />
        <span>{{ g.label }}</span>
        <em>{{ roadGradeCount(g.grade) }}</em>
      </label>
      <div class="wm-road-debug-actions">
        <button type="button" @click="setAllRoadGrades(true)">{{
          t('home.map.legend.selectAll')
        }}</button>
        <button type="button" @click="setAllRoadGrades(false)">{{
          t('home.map.legend.selectNone')
        }}</button>
      </div>
      <div class="wm-road-debug-note">{{ t('home.map.legend.debugNote') }}</div>
    </div>
  </div>
</template>

<script setup>
/** Map legend and road-grade debug panel. It only emits grade changes. */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { devUnlocked } from '@/shared/composables/useDevMode'
import { useShellLayout } from '@/shared/layout/useShellLayout'
import { ACTIVITY_LEGEND } from '../../map/mapRenderCharacters'

const { t } = useI18n()

/* Phone portrait: the legend is a key, not a control, and at 390px wide it covered most of the
   canvas. It folds into one chip that the reader opens on demand; wider tiers always show it. */
const { isPhone } = useShellLayout()
const rowsOpen = ref(false)
const showRows = computed(() => !isPhone.value || rowsOpen.value)

const props = defineProps({
  /** Render bundle (palette, roads and characters) */
  bundle: { type: Object, default: null },
  /** Whether the character layer is on */
  charactersOn: { type: Boolean, default: true },
  /** Road grades currently drawn */
  roadGrades: { type: Array, default: () => [] },
  /** Debug panel expansion state, owned by the parent */
  debugOpen: { type: Boolean, default: false }
})

const emit = defineEmits(['change-grades', 'toggle-debug'])

const legendRoads = computed(() => {
  const palette = props.bundle?.palette || {}
  return [3, 2, 1, 0].map((grade) => ({
    grade,
    label: palette.roadLabels?.[String(grade)] || t('home.map.legend.grade', { grade }),
    color: palette.roadColors?.[String(grade)] || '#a68f6a',
    px: 2 + grade * 1.6
  }))
})
const legendActivities = computed(() => ((props.bundle?.characters || []).length ? ACTIVITY_LEGEND : []))

/** Debug panel options using the same grade labels and colors. */
const roadGradeOptions = computed(() =>
  [3, 2, 1, 0].map((grade) => ({
    grade,
    label:
      props.bundle?.palette?.roadLabels?.[String(grade)] ||
      t('home.map.legend.grade', { grade }),
    color: props.bundle?.palette?.roadColors?.[String(grade)] || '#a68f6a',
    px: 2 + grade * 1.6
  }))
)

/** Number of roads at a grade in the bundle. */
function roadGradeCount(grade) {
  const roads = props.bundle?.roads || []
  return roads.filter((r) => (Number(r.grade) || 0) === grade).length
}

/** Toggle one road grade. */
function toggleRoadGrade(grade) {
  const next = props.roadGrades.includes(grade)
    ? props.roadGrades.filter((v) => v !== grade)
    : [...props.roadGrades, grade].sort((a, b) => b - a)
  emit('change-grades', next)
}

/** Select or clear every road grade. */
function setAllRoadGrades(on) {
  emit('change-grades', on ? [3, 2, 1, 0] : [])
}
</script>

<style scoped>
/* 图例 */
.wm-legend {
  position: absolute;
  right: 84px;
  bottom: 10px;
  padding: 6px 9px;
  border-radius: var(--radius-sm);
  background: rgba(9, 16, 28, 0.6);
  border: 1px solid rgba(140, 175, 255, 0.22);
  backdrop-filter: blur(8px);
  display: flex;
  flex-direction: column;
  gap: 4px;
  z-index: 2;
}
.wm-legend-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-body-sm);
  color: #c6d6ef;
}
.wm-legend-bar {
  display: inline-block;
  width: 16px;
  border-radius: var(--radius-xs);
}
.wm-legend-dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  margin: 0 4px;
}
.wm-legend-sep {
  height: 1px;
  margin: 3px 0;
  background: rgba(140, 175, 255, 0.22);
}
.wm-legend-toggle {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0;
  border: 0;
  background: transparent;
  color: #c6d6ef;
  font-family: inherit;
  font-size: var(--fs-body-sm);
  cursor: pointer;
}
.wm-legend-caret {
  opacity: 0.7;
}

/* ---- 调试面板：按等级显示道路（仅调试用；样式与图例一致，靠左下堆叠） ---- */
.wm-road-debug {
  position: absolute;
  left: 10px;
  bottom: 96px;
  min-width: 168px;
  border-radius: var(--radius-sm);
  background: rgba(9, 16, 28, 0.72);
  border: 1px dashed rgba(255, 196, 120, 0.38);
  backdrop-filter: blur(8px);
  color: #d8c9a8;
  font-size: var(--fs-body-sm);
  z-index: 3;
  overflow: hidden;
}
.wm-road-debug-head {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 6px 9px;
  border: 0;
  background: transparent;
  color: inherit;
  font-size: var(--fs-body-sm);
  cursor: pointer;
}
.wm-road-debug-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: #ffc478;
  box-shadow: 0 0 6px rgba(255, 196, 120, 0.8);
}
.wm-road-debug-caret {
  margin-left: auto;
  opacity: 0.7;
}
.wm-road-debug-body {
  padding: 2px 9px 8px;
}
.wm-road-debug-row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 0;
  cursor: pointer;
}
.wm-road-debug-row input {
  accent-color: #ffc478;
}
.wm-road-debug-row em {
  margin-left: auto;
  font-style: normal;
  opacity: 0.55;
}
.wm-road-debug-actions {
  display: flex;
  gap: 6px;
  margin: 6px 0 4px;
}
.wm-road-debug-actions button {
  flex: 1;
  padding: 2px 0;
  border-radius: var(--radius-xs);
  border: 1px solid rgba(255, 196, 120, 0.35);
  background: rgba(255, 196, 120, 0.08);
  color: #ffd9a8;
  font-size: var(--fs-meta);
  cursor: pointer;
}
.wm-road-debug-note {
  opacity: 0.45;
  line-height: 1.35;
}

/* Phone portrait: the legend is a chip at the bottom-right corner, lifted clear of the floating
   assistant bubble that sits in that corner, and the road-grade debug panel (a developer
   affordance, already hidden unless dev mode is unlocked) stays out of the canvas. */
html[data-viewport='phone'] .wm-legend {
  right: 8px;
  bottom: 56px;
}
html[data-viewport='phone'] .wm-road-debug {
  display: none;
}
</style>
