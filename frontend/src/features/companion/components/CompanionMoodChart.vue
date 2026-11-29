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
  <!-- 心情曲线：一条线 + 最近几次变化的缘由。数值本身没有意义，"为什么变了"才是 -->
  <div class="mood">
    <div v-if="loading" class="mood-hint">正在读她的心情…</div>

    <template v-else-if="points.length">
      <div class="mood-head">
        <span class="mood-now" :class="`is-${tone}`">{{ moodLabel(current) }}</span>
        <span class="mood-num">{{ current }}</span>
        <span class="mood-days">近 {{ days }} 天 · {{ points.length }} 次记录</span>
      </div>

      <svg class="mood-chart" viewBox="0 0 300 100" preserveAspectRatio="none" role="img"
           :aria-label="`心情曲线，当前${moodLabel(current)}`">
        <line v-for="line in guides" :key="line" class="mood-guide" x1="0" :y1="line" x2="300" :y2="line" />
        <polyline class="mood-line" :points="path" vector-effect="non-scaling-stroke" />
        <circle v-if="lastPoint" class="mood-dot" :cx="lastPoint.x" :cy="lastPoint.y" r="2.4" />
      </svg>

      <ul class="mood-reasons">
        <li v-for="item in reasons" :key="item.atEpochMilli" class="mood-reason">
          <span class="mood-reason-delta" :class="item.delta >= 0 ? 'is-up' : 'is-down'">
            {{ item.delta > 0 ? '+' : '' }}{{ item.delta }}
          </span>
          <span class="mood-reason-text">{{ item.reason || '没有留下原因' }}</span>
          <span class="mood-reason-time">{{ formatTime(item.atEpochMilli, '') }}</span>
        </li>
      </ul>
    </template>

    <div v-else class="mood-hint">还没有心情记录。聊几句，或者等她自己过完一天。</div>
  </div>
</template>

<script setup>
/**
 * 心情曲线。
 *
 * <p>为什么用 SVG 而不是图表库：这里只有一条 0–100 的折线，引入 echarts 会让陪伴页
 * 多背一个几百 KB 的依赖，而它要表达的信息不足一屏。</p>
 *
 * <p>为什么纵向是固定 0–100 而不是自适应：自适应会把"从 62 掉到 61"画成断崖，
 * 用户会误以为她情绪崩了。固定量程让起伏看起来像起伏。</p>
 */
import { computed, onMounted, ref } from 'vue'
import { getCompanionMood } from '@/shared/api/companion'
import { formatTime, moodLabel, moodTone } from '../lifeText'

const props = defineProps({
  /** 角色 ID */
  companionId: { type: Number, required: true },
  /** 取最近几天 */
  days: { type: Number, default: 7 }
})

const points = ref([])
const loading = ref(true)

const current = computed(() => (points.value.length ? points.value[points.value.length - 1].mood : 0))
const tone = computed(() => moodTone(current.value))
const guides = [25, 50, 75]

/** 折线坐标：x 按序号均分，y 把 0–100 反转成 SVG 的 100–0。 */
const path = computed(() => {
  const list = points.value
  if (!list.length) return ''
  const step = list.length > 1 ? 300 / (list.length - 1) : 0
  return list.map((p, i) => `${(step * i).toFixed(1)},${(100 - clamp(p.mood)).toFixed(1)}`).join(' ')
})

const lastPoint = computed(() => {
  const list = points.value
  if (list.length < 2) return null
  return { x: 300, y: 100 - clamp(list[list.length - 1].mood) }
})

/** 最近 6 次带原因的变化。 */
const reasons = computed(() =>
  points.value.filter((p) => p.reason || p.delta).slice(-6).reverse()
)

onMounted(load)

async function load() {
  loading.value = true
  try {
    points.value = (await getCompanionMood(props.companionId, props.days)) || []
  } catch (_) {
    points.value = []
  } finally {
    loading.value = false
  }
}

function clamp(value) {
  return Math.max(0, Math.min(100, Number(value) || 0))
}
</script>

<style scoped>
.mood { display: flex; flex-direction: column; gap: 12px; }
.mood-hint { color: var(--text-tertiary); font-size: 0.82rem; padding: 18px 0; text-align: center; }
.mood-head { display: flex; align-items: baseline; gap: 8px; }
.mood-now { font-size: 0.95rem; font-weight: 600; }
.mood-now.is-good { color: var(--success-color, #00b42a); }
.mood-now.is-low { color: var(--warning-color, #ff7d00); }
.mood-now.is-calm { color: var(--text-regular); }
.mood-num { font-size: 1.4rem; font-weight: 700; color: var(--text-primary); }
.mood-days { margin-left: auto; font-size: 0.72rem; color: var(--text-tertiary); }
.mood-chart { width: 100%; height: 120px; display: block; }
.mood-guide { stroke: var(--border-l1); stroke-width: 1; stroke-dasharray: 2 3; }
.mood-line { fill: none; stroke: var(--brand-primary); stroke-width: 1.6; stroke-linejoin: round; }
.mood-dot { fill: var(--brand-primary); }
.mood-reasons { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 6px; }
.mood-reason { display: flex; align-items: baseline; gap: 8px; font-size: 0.8rem; }
.mood-reason-delta { flex-shrink: 0; width: 34px; font-variant-numeric: tabular-nums; color: var(--text-tertiary); }
.mood-reason-delta.is-up { color: var(--success-color, #00b42a); }
.mood-reason-delta.is-down { color: var(--warning-color, #ff7d00); }
.mood-reason-text { flex: 1; min-width: 0; color: var(--text-regular); }
.mood-reason-time { flex-shrink: 0; font-size: 0.7rem; color: var(--text-tertiary); }
</style>
