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
  <div class="bond">
    <template v-if="bond">
      <header class="bond-head">
        <div class="bond-stage">
          <span class="bond-stage-name">{{ bond.stage }}</span>
          <span class="bond-stage-days">认识第 {{ bond.daysKnown }} 天</span>
        </div>
        <span v-if="bond.nextStage" class="bond-next">
          再 {{ Math.max(0, bond.nextStageAt - bond.intimacy) }} 点到「{{ bond.nextStage }}」
        </span>
        <span v-else class="bond-next">已经是最高的一级了</span>
      </header>

      <section class="bond-axes">
        <div class="bond-axis">
          <div class="bond-axis-head">
            <span>亲密度</span>
            <b>{{ bond.intimacy }}</b>
          </div>
          <div class="bond-bar">
            <i class="bond-bar-fill is-intimacy" :style="{ width: bond.intimacy + '%' }" />
            <s v-if="bond.nextStage" class="bond-bar-mark" :style="{ left: bond.nextStageAt + '%' }" />
          </div>
        </div>
        <div class="bond-axis">
          <div class="bond-axis-head">
            <span>默契</span>
            <b>{{ bond.rapport }}</b>
          </div>
          <div class="bond-bar">
            <i class="bond-bar-fill is-rapport" :style="{ width: bond.rapport + '%' }" />
          </div>
        </div>
      </section>

      <section v-if="path" class="bond-curve">
        <svg viewBox="0 0 300 100" preserveAspectRatio="none" class="bond-curve-svg">
          <line v-for="g in guides" :key="g" x1="0" :y1="100 - g" x2="300" :y2="100 - g" class="bond-curve-guide" />
          <polyline :points="path" class="bond-curve-line" />
        </svg>
        <span class="bond-curve-tip">最近 {{ days }} 天的亲密度</span>
      </section>

      <section class="bond-milestones">
        <h4 class="bond-title">你们的「第一次」</h4>
        <ul class="bond-milestone-list">
          <li
            v-for="item in bond.milestones"
            :key="item.key"
            class="bond-milestone"
            :class="item.unlocked ? 'is-unlocked' : 'is-locked'"
          >
            <span class="bond-milestone-name">{{ item.label }}</span>
            <span v-if="item.unlocked" class="bond-milestone-note">{{ item.note || item.at }}</span>
            <span v-else class="bond-milestone-hint">{{ item.hint }}</span>
          </li>
        </ul>
      </section>

      <section class="bond-recent">
        <h4 class="bond-title">关系是怎么变的</h4>
        <ul v-if="bond.recent.length" class="bond-change-list">
          <li v-for="item in bond.recent" :key="item.atEpochMs + '-' + item.source" class="bond-change">
            <span class="bond-change-delta" :class="toneOf(item)">
              {{ (item.intimacyDelta > 0 ? '+' : '') + item.intimacyDelta }}
            </span>
            <span class="bond-change-text">{{ item.reason || '没留下原因' }}</span>
            <span class="bond-change-stage">{{ item.stageAfter }}</span>
            <span class="bond-change-time">{{ formatTime(item.atEpochMs, '') }}</span>
          </li>
        </ul>
        <div v-else class="bond-hint">还没有变化。聊几句，她会慢慢记住你。</div>
      </section>
    </template>

    <div v-else-if="loading" class="bond-hint">正在读你们的关系…</div>
    <div v-else class="bond-hint">还读不到她的养成记录。</div>
  </div>
</template>

<script setup>
/**
 * 养成面板：阶段、双轴、里程碑、曲线与「关系是怎么变的」。
 *
 * <p>为什么曲线用 SVG 而不是图表库：只有一条 0–100 的折线，引入图表库会让陪伴页
 * 多背几百 KB，表达的信息不足一屏（与心情曲线同一取舍）。</p>
 *
 * <p>为什么未解锁的里程碑也显示：只给已解锁的会变成一张越来越长的成就表，
 * 用户看不出"还差什么"；把判据一起写出来，它才像养成而不是抽奖。</p>
 *
 * <p>为什么最近变化要带她心里那句话：只给 +3/-2 是账本；带一句话才是"她因为什么动了心"。</p>
 */
import { computed, onMounted, ref, watch } from 'vue'
import { getCompanionBond } from '@/shared/api/companion'
import { formatTime } from '../lifeText'

const props = defineProps({
  /** 角色 ID */
  companionId: { type: Number, required: true },
  /** 曲线回看天数 */
  days: { type: Number, default: 7 }
})

const bond = ref(null)
const loading = ref(true)
const guides = [25, 50, 75]

/** 折线坐标：x 按序号均分，y 把 0–100 反转成 SVG 的 100–0。 */
const path = computed(() => {
  const list = bond.value?.curve || []
  if (list.length < 2) return ''
  const step = 300 / (list.length - 1)
  return list.map((p, i) => `${(step * i).toFixed(1)},${(100 - clamp(p.intimacy)).toFixed(1)}`).join(' ')
})

onMounted(load)
watch(() => props.companionId, load)

async function load() {
  if (!props.companionId) return
  loading.value = true
  try {
    bond.value = await getCompanionBond(props.companionId, props.days)
  } catch {
    bond.value = null
  } finally {
    loading.value = false
  }
}

function toneOf(item) {
  if (item.intimacyDelta > 0) return 'is-up'
  if (item.intimacyDelta < 0) return 'is-down'
  return 'is-flat'
}

function clamp(value) {
  return Math.max(0, Math.min(100, Number(value) || 0))
}
</script>

<style scoped>
.bond {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 4px 2px;
}

.bond-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.bond-stage-name {
  font-size: 15px;
  font-weight: 600;
}

.bond-stage-days,
.bond-next {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.bond-axes {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.bond-axis-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  font-size: 12px;
  color: var(--color-text-secondary);
  margin-bottom: 4px;
}

.bond-axis-head b {
  font-size: 14px;
  color: var(--color-text-primary);
}

.bond-bar {
  position: relative;
  height: 6px;
  border-radius: 3px;
  background: var(--color-fill-quaternary);
  overflow: hidden;
}

.bond-bar-fill {
  display: block;
  height: 100%;
  border-radius: 3px;
  transition: width 0.4s ease;
}

.bond-bar-fill.is-intimacy {
  background: var(--color-danger);
}

.bond-bar-fill.is-rapport {
  background: var(--color-primary);
}

.bond-bar-mark {
  position: absolute;
  top: -2px;
  width: 1px;
  height: 10px;
  background: var(--color-text-tertiary);
}

.bond-curve-svg {
  width: 100%;
  height: 90px;
}

.bond-curve-guide {
  stroke: var(--color-border-secondary);
  stroke-width: 0.5;
  stroke-dasharray: 3 3;
}

.bond-curve-line {
  fill: none;
  stroke: var(--color-danger);
  stroke-width: 1.6;
  stroke-linejoin: round;
  stroke-linecap: round;
}

.bond-curve-tip {
  font-size: 11px;
  color: var(--color-text-tertiary);
}

.bond-title {
  margin: 0 0 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.bond-milestone-list,
.bond-change-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.bond-milestone {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: 8px;
  align-items: baseline;
  font-size: 12px;
}

.bond-milestone.is-unlocked .bond-milestone-name {
  color: var(--color-text-primary);
  font-weight: 600;
}

.bond-milestone.is-locked .bond-milestone-name {
  color: var(--color-text-tertiary);
}

.bond-milestone-note {
  color: var(--color-text-secondary);
}

.bond-milestone-hint {
  color: var(--color-text-tertiary);
  font-size: 11px;
}

.bond-change {
  display: grid;
  grid-template-columns: 34px 1fr auto auto;
  gap: 8px;
  align-items: baseline;
  font-size: 12px;
}

.bond-change-delta {
  font-weight: 600;
}

.bond-change-delta.is-up {
  color: var(--color-danger);
}

.bond-change-delta.is-down {
  color: var(--color-success);
}

.bond-change-delta.is-flat {
  color: var(--color-text-tertiary);
}

.bond-change-text {
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bond-change-stage,
.bond-change-time {
  color: var(--color-text-tertiary);
  font-size: 11px;
}

.bond-hint {
  padding: 12px 0;
  font-size: 12px;
  color: var(--color-text-tertiary);
}
</style>
