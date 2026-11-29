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
  <!-- 图例：路网等级 + 角色活动（颜色都来自后端 palette / 前端同一份常量）。
       R6-A4 从 WorldMapPixi 拆出；显隐条件仍由父组件判。 -->
  <div class="wm-legend">
    <div v-for="g in legendRoads" :key="g.grade" class="wm-legend-row">
      <i class="wm-legend-bar" :style="{ background: g.color, height: g.px + 'px' }" />
      <span>{{ g.label }}</span>
    </div>
    <div v-if="legendActivities.length && charactersOn" class="wm-legend-sep" />
    <div v-for="a in charactersOn ? legendActivities : []" :key="a.key" class="wm-legend-row">
      <i class="wm-legend-dot" :style="{ background: a.color }" />
      <span>{{ a.label }}</span>
    </div>
  </div>

  <!-- 调试面板：按等级选择性显示道路（仅调试用，不参与正式交互）。
       与图例共用「等级 → 颜色/粗细」这套色板，所以跟图例放在同一个组件里，
       保证两者永远同一份推导，不出现第二套等级文案。
       默认不面向玩家：只有解锁开发者模式后才渲染，避免把调试旋钮摆在地图角上。 -->
  <div v-if="devUnlocked" class="wm-road-debug">
    <button type="button" class="wm-road-debug-head" @click="emit('toggle-debug')">
      <span class="wm-road-debug-dot" /> 调试 · 道路等级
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
        <button type="button" @click="setAllRoadGrades(true)">全选</button>
        <button type="button" @click="setAllRoadGrades(false)">全不选</button>
      </div>
      <div class="wm-road-debug-note">仅调试用：不影响生成数据，只改画布上的道路图层</div>
    </div>
  </div>
</template>

<script setup>
/**
 * 地图图例 + 道路等级调试面板。
 *
 * <p>两个根节点都是「贴着画布左下的浮层」，拆分前是相邻兄弟且显隐条件完全相同，
 * 放在同一个组件里可以保住它们之间的 DOM 顺序（相对图例仍在其后）。</p>
 *
 * <p>本组件只读渲染包（bundle）推导文案与色板，不请求后端、不改数据：
 * 勾选道路等级只发 `change-grades`，由父组件转给渲染器过滤画布图层。</p>
 */
import { computed } from 'vue'
import { devUnlocked } from '@/shared/composables/useDevMode'
import { ACTIVITY_LEGEND } from '../../map/mapRenderCharacters'

const props = defineProps({
  /** 渲染包（只有 palette / roads / characters 被用到） */
  bundle: { type: Object, default: null },
  /** 角色图层是否打开（决定活动图例行是否显示） */
  charactersOn: { type: Boolean, default: true },
  /** 当前参与绘制的道路等级 */
  roadGrades: { type: Array, default: () => [] },
  /** 调试面板是否展开（状态留在父组件：显隐条件把本组件整体卸载时不该丢） */
  debugOpen: { type: Boolean, default: false }
})

const emit = defineEmits(['change-grades', 'toggle-debug'])

const legendRoads = computed(() => {
  const palette = props.bundle?.palette || {}
  return [3, 2, 1, 0].map((grade) => ({
    grade,
    label: palette.roadLabels?.[String(grade)] || `等级 ${grade}`,
    color: palette.roadColors?.[String(grade)] || '#a68f6a',
    px: 2 + grade * 1.6
  }))
})
const legendActivities = computed(() => ((props.bundle?.characters || []).length ? ACTIVITY_LEGEND : []))

/** 调试面板：四个道路等级的选项（颜色/名称与图例同源）。 */
const roadGradeOptions = computed(() =>
  [3, 2, 1, 0].map((grade) => ({
    grade,
    label: props.bundle?.palette?.roadLabels?.[String(grade)] || `等级 ${grade}`,
    color: props.bundle?.palette?.roadColors?.[String(grade)] || '#a68f6a',
    px: 2 + grade * 1.6
  }))
)

/** 某等级在 bundle 里有几条（调试时用来看"这一档到底生成了多少"）。 */
function roadGradeCount(grade) {
  const roads = props.bundle?.roads || []
  return roads.filter((r) => (Number(r.grade) || 0) === grade).length
}

/** 调试：勾选/取消某个道路等级。 */
function toggleRoadGrade(grade) {
  const next = props.roadGrades.includes(grade)
    ? props.roadGrades.filter((v) => v !== grade)
    : [...props.roadGrades, grade].sort((a, b) => b - a)
  emit('change-grades', next)
}

/** 调试：全选 / 全不选。 */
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
  border-radius: 8px;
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
  font-size: 12.5px;
  color: #c6d6ef;
}
.wm-legend-bar {
  display: inline-block;
  width: 16px;
  border-radius: 2px;
}
.wm-legend-dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin: 0 4px;
}
.wm-legend-sep {
  height: 1px;
  margin: 3px 0;
  background: rgba(140, 175, 255, 0.22);
}

/* ---- 调试面板：按等级显示道路（仅调试用；样式与图例一致，靠左下堆叠） ---- */
.wm-road-debug {
  position: absolute;
  left: 10px;
  bottom: 96px;
  min-width: 168px;
  border-radius: 8px;
  background: rgba(9, 16, 28, 0.72);
  border: 1px dashed rgba(255, 196, 120, 0.38);
  backdrop-filter: blur(8px);
  color: #d8c9a8;
  font-size: 12.5px;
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
  font-size: 12.5px;
  cursor: pointer;
}
.wm-road-debug-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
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
  border-radius: 5px;
  border: 1px solid rgba(255, 196, 120, 0.35);
  background: rgba(255, 196, 120, 0.08);
  color: #ffd9a8;
  font-size: 12px;
  cursor: pointer;
}
.wm-road-debug-note {
  opacity: 0.45;
  line-height: 1.35;
}
</style>
