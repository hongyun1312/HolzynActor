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
  <!-- Character activity drawer. Rows show four facts; need bars, mood and health only
       appear for the selected character. Special characters and residents are grouped,
       residents start collapsed, and the top search narrows long lists. -->
  <div class="hm-activity">
    <div class="hm-panel-head">
      <span class="hm-panel-title">{{ t('home.activity.title') }}</span>
      <el-tag size="small" effect="plain">{{ props.npcs.length }}</el-tag>
      <span class="hm-head-right">
        <button
          type="button"
          class="hm-seg"
          :class="{ on: filter !== 'special' }"
          :title="t('home.activity.filters.showAllTitle')"
          @click="emit('change-filter', '')"
        >
          {{ t('home.activity.filters.all') }}
        </button>
        <button
          type="button"
          class="hm-seg"
          :class="{ on: filter === 'special' }"
          :title="t('home.activity.filters.showSpecialTitle')"
          @click="emit('change-filter', 'special')"
        >
          {{ t('home.activity.filters.special') }}
        </button>
      </span>
    </div>

    <div class="hm-search">
      <el-input
        v-model="keyword"
        size="small"
        clearable
        :placeholder="t('home.activity.searchPlaceholder')"
      >
        <template #prefix
          ><el-icon><HIcon name="Search" /></el-icon
        ></template>
      </el-input>
    </div>

    <div class="hm-activity-list">
      <!-- Special characters -->
      <template v-if="specialList.length">
        <div class="hm-group-label">
          {{ t('home.activity.specialGroup') }}<span>{{ specialList.length }}</span>
        </div>
        <div
          v-for="n in specialList"
          :key="n.npcRef"
          class="hm-char"
          :class="{ selected: selectedRef === n.npcRef }"
          @click="emit('select', n.npcRef)"
        >
          <el-avatar class="hm-char-avatar" :size="24">{{ (n.npcName || n.npcRef).charAt(0) }}</el-avatar>
          <div class="hm-char-main">
            <div class="hm-char-head">
              <span class="hm-char-name">{{ n.npcName || n.npcRef }}</span>
              <span
                v-if="n.urgencyLevel > 0"
                class="hm-urgent-chip"
                :title="n.urgencyText || t('home.activity.urgent')"
                :class="'lv' + Math.min(3, n.urgencyLevel)"
                >⚠</span
              >
              <span v-if="worst(n)" class="hm-need-chip" :class="worst(n).cls" :title="needTitle(n)">{{
                worst(n).text
              }}</span>
              <span class="hm-char-state" :class="moveCls(n.moveState)">{{ moveLabel(n.moveState) }}</span>
              <button
                class="hm-ask-mini"
                :title="t('home.activity.askAbout')"
                @click.stop="emit('ask', n.npcRef)"
              >
                🤖
              </button>
            </div>
            <div v-if="subText(n)" class="hm-char-sub" :title="subText(n)">
              <span v-if="n.moveState === 'walking' && movingTarget(n)" class="hm-moving">
                → {{ movingTarget(n) }}<i v-if="travelProgress(n)" class="hm-move-pct">{{ travelProgress(n) }}</i>
              </span>
              <span v-else>{{ actText(n) }}</span>
            </div>
          </div>
        </div>
      </template>

      <!-- Residents, collapsed by default -->
      <template v-if="crowdList.length">
        <button type="button" class="hm-group-label is-btn" @click="crowdOpen = !crowdOpen">
          <span class="hm-group-caret">{{ crowdOpen ? '▾' : '▸' }}</span
          >{{ t('home.activity.crowdGroup') }}<span>{{ crowdList.length }}</span>
        </button>
        <template v-if="crowdOpen">
          <div
            v-for="n in crowdList"
            :key="n.npcRef"
            class="hm-char"
            :class="{ selected: selectedRef === n.npcRef }"
            @click="emit('select', n.npcRef)"
          >
            <el-avatar class="hm-char-avatar is-crowd" :size="24">{{ (n.npcName || n.npcRef).charAt(0) }}</el-avatar>
            <div class="hm-char-main">
              <div class="hm-char-head">
                <span class="hm-char-name">{{ n.npcName || n.npcRef }}</span>
                <span class="hm-char-state" :class="moveCls(n.moveState)">{{ moveLabel(n.moveState) }}</span>
              </div>
              <div v-if="subText(n)" class="hm-char-sub" :title="subText(n)">
                <span v-if="n.moveState === 'walking' && movingTarget(n)" class="hm-moving"
                  >→ {{ movingTarget(n) }}</span
                >
                <span v-else>{{ actText(n) }}</span>
              </div>
            </div>
          </div>
        </template>
      </template>

      <div v-if="!specialList.length && !crowdList.length" class="hm-empty">
        {{ props.npcs.length ? t('home.activity.emptyNoMatchTitle') : t('home.activity.emptyTitle') }}<br />
        <span>{{
          props.npcs.length ? t('home.activity.emptyNoMatchHint') : t('home.activity.emptyHint')
        }}</span>
      </div>
    </div>

    <!-- Selected character: needs, health, mood, interjection and action controls -->
    <div v-if="selected" class="hm-intervene">
      <div class="hm-in-head">
        <span class="hm-in-title">{{ selected.npcName || selected.npcRef }}</span>
        <span v-if="actText(selected)" class="hm-in-action">{{ actText(selected) }}</span>
        <button
          type="button"
          class="hm-in-close"
          :title="t('home.activity.deselect')"
          @click="emit('select', selected.npcRef)"
        >
          ✕
        </button>
      </div>
      <div v-if="selected.dominantEmotion || selected.urgencyLevel > 0 || selected.health != null" class="hm-sd">
        <div v-if="selected.urgencyLevel > 0" class="hm-sd-urgent">
          ⚠ {{ selected.urgencyText || t('home.activity.urgent') }}
        </div>
        <div v-if="selected.dominantEmotion" class="hm-sd-emotion">
          {{ t('home.activity.emotion', { emotion: emotionLabel(selected.dominantEmotion) }) }}
          <span class="hm-sd-em-int">{{
            t('home.activity.intensity', { value: selected.emotionIntensity ?? 0 })
          }}</span>
        </div>
        <div v-if="selected.health != null" class="hm-sd-health">
          {{ t('home.activity.health', { value: selected.health }) }}
          <el-progress
            :percentage="selected.health || 0"
            :show-text="false"
            :stroke-width="5"
            :color="healthColor(selected.health)"
          />
        </div>
      </div>
      <!-- Need bars only appear in the selected character's detail area -->
      <div v-if="selected.hunger != null" class="hm-sd-needs">
        <div class="hm-sd-need">
          <span class="hm-sd-need-k">{{ t('home.activity.needs.hunger') }}</span>
          <el-progress
            :percentage="selected.hunger"
            :show-text="false"
            :stroke-width="5"
            :color="needColor(selected.hunger)"
          />
          <b>{{ selected.hunger }}</b>
        </div>
        <div v-if="selected.bladder != null" class="hm-sd-need">
          <span class="hm-sd-need-k">{{ t('home.activity.needs.bladder') }}</span>
          <el-progress
            :percentage="selected.bladder"
            :show-text="false"
            :stroke-width="5"
            :color="needColor(selected.bladder)"
          />
          <b>{{ selected.bladder }}</b>
        </div>
        <div class="hm-sd-need">
          <span class="hm-sd-need-k">{{ t('home.activity.needs.energy') }}</span>
          <el-progress
            :percentage="selected.energy"
            :show-text="false"
            :stroke-width="5"
            :color="needColor(selected.energy)"
          />
          <b>{{ selected.energy }}</b>
        </div>
        <div class="hm-sd-need">
          <span class="hm-sd-need-k">{{ t('home.activity.needs.mood') }}</span>
          <el-progress
            :percentage="selected.mood"
            :show-text="false"
            :stroke-width="5"
            :color="moodColor(selected.mood)"
          />
          <b>{{ selected.mood }}</b>
        </div>
      </div>
      <div v-if="selected.thoughtText" class="hm-sd-thought">💭 {{ selected.thoughtText }}</div>
      <el-input
        v-model="talkText"
        size="small"
        :placeholder="t('home.activity.talkPlaceholder')"
        @keyup.enter="doTalk"
      >
        <template #append>
          <el-button :disabled="!talkText.trim()" :loading="talking" @click="doTalk">{{
            t('home.activity.talk')
          }}</el-button>
        </template>
      </el-input>
      <div class="hm-in-btns">
        <el-button
          v-if="selected.npcType === 'special'"
          size="small"
          :loading="acting"
          @click="emit('act', selected.npcRef)"
          >{{ t('home.activity.triggerAction') }}</el-button
        >
        <el-tag v-else size="small" type="info" effect="plain">{{
          t('home.activity.crowdNoAction')
        }}</el-tag>
        <el-button size="small" class="hm-ask-btn" @click="emit('ask', selected.npcRef)"
          >🤖 {{ t('home.activity.ask') }}</el-button
        >
      </div>
    </div>
    <!-- With no selection: inject a world event -->
    <div v-else class="hm-intervene">
      <div class="hm-in-title">{{ t('home.activity.worldIntervene') }}</div>
      <el-input
        v-model="eventText"
        size="small"
        :placeholder="t('home.activity.eventPlaceholder')"
        @keyup.enter="doEvent"
      >
        <template #append>
          <el-button :disabled="!eventText.trim()" :loading="injecting" @click="doEvent">{{
            t('home.activity.inject')
          }}</el-button>
        </template>
      </el-input>
      <div class="hm-in-hint">{{ t('home.activity.selectHint') }}</div>
    </div>
  </div>
</template>

<script setup>
/** Character activity drawer: list, grouping, search, selected details and intervention. */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { toDisplayText } from '@/shared/narrative/displayText'

const { t } = useI18n()

const props = defineProps({
  /** Character states with needs, mood, thoughts and movement */
  npcs: { type: Array, default: () => [] },
  /** Selected character reference */
  selectedRef: { type: String, default: null },
  /** In-transit movements, keyed by npcRef */
  movingMap: { type: Object, default: () => ({}) },
  /** Current filter: empty means all, special means special NPCs only */
  filter: { type: String, default: '' }
})
const emit = defineEmits(['select', 'change-filter', 'talk', 'act', 'event-inject', 'ask'])

const talkText = ref('')
const eventText = ref('')
const talking = ref(false)
const acting = ref(false)
const injecting = ref(false)
const keyword = ref('')
/** Residents are collapsed by default so special characters keep the view. */
const crowdOpen = ref(false)

const selected = computed(() => props.npcs.find((n) => n.npcRef === props.selectedRef) || null)

/** Filter by name or current action. */
const matched = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return props.npcs
  return props.npcs.filter(
    (n) => (n.npcName || n.npcRef || '').toLowerCase().includes(kw) || actText(n).toLowerCase().includes(kw)
  )
})

const specialList = computed(() => matched.value.filter((n) => n.npcType === 'special'))
const crowdList = computed(() => matched.value.filter((n) => n.npcType !== 'special'))

/** Lowest unmet need, shown as a single chip; returns null when nothing is low. */
function worst(n) {
  const items = [
    { k: t('home.activity.needs.hunger'), v: n.hunger },
    { k: t('home.activity.needs.bladder'), v: n.bladder },
    { k: t('home.activity.needs.energy'), v: n.energy },
    { k: t('home.activity.needs.mood'), v: n.mood }
  ].filter((it) => it.v != null)
  if (!items.length) return null
  items.sort((a, b) => a.v - b.v)
  const w = items[0]
  if (w.v >= 85 && (n.urgencyLevel || 0) === 0) return null
  return {
    text: t('home.activity.needs.tooltip', { label: w.k, value: Math.round(w.v) }),
    cls: w.v < 30 ? 'is-low' : w.v < 60 ? 'is-mid' : 'is-ok'
  }
}

/** Tooltip with all need values. */
function needTitle(n) {
  const parts = []
  const add = (key, label, value) => {
    if (value != null) parts.push(t('home.activity.needs.tooltip', { label: t(label), value }))
  }
  add('hunger', 'home.activity.needs.hunger', n.hunger)
  add('bladder', 'home.activity.needs.bladder', n.bladder)
  add('energy', 'home.activity.needs.energy', n.energy)
  add('mood', 'home.activity.needs.mood', n.mood)
  add('health', 'home.activity.needs.health', n.health)
  return parts.join(' · ') || t('home.activity.needs.noData')
}

/** Row subtitle: avoid repeating the state label. */
function subText(n) {
  if (n.moveState === 'walking' && movingTarget(n)) return `→ ${movingTarget(n)}`
  const act = actText(n).trim()
  if (!act) return ''
  if (act === moveLabel(n.moveState)) return ''
  return act
}

/** Normalize structured action values to display text. */
function actText(n) {
  return toDisplayText(n && n.actionText)
}

function moveCls(s) {
  return (
    { idle: 'is-idle', walking: 'is-walking', acting: 'is-acting', talking: 'is-talking', resting: 'is-resting' }[s] ||
    'is-idle'
  )
}

/** Destination of a moving character, or null. */
function movingTarget(n) {
  const m = props.movingMap[n.npcRef]
  if (m && m.targetLocationName) return m.targetLocationName
  return null
}

/** Movement progress; below 5% it carries no useful information. */
function travelProgress(n) {
  const m = props.movingMap[n.npcRef]
  if (!m || m.progress == null) return ''
  const pct = Math.round(m.progress * 100)
  return pct >= 5 ? `${pct}%` : ''
}

function moveLabel(s) {
  const keys = {
    idle: 'home.activity.move.idle',
    walking: 'home.activity.move.walking',
    acting: 'home.activity.move.acting',
    talking: 'home.activity.move.talking',
    resting: 'home.activity.move.resting'
  }
  return keys[s] ? t(keys[s]) : s || '—'
}
function needColor(v) {
  if (v == null) return 'var(--hm-text-dim)'
  if (v < 30) return 'var(--hm-red)'
  if (v < 60) return 'var(--hm-amber)'
  return 'var(--hm-green)'
}
function moodColor(v) {
  if (v == null) return 'var(--hm-text-dim)'
  if (v < 40) return 'var(--hm-red)'
  if (v < 65) return 'var(--hm-amber)'
  return 'var(--hm-green)'
}
function healthColor(v) {
  if (v == null) return 'var(--hm-text-dim)'
  if (v < 25) return 'var(--hm-red)'
  if (v < 70) return 'var(--hm-amber)'
  return 'var(--hm-green)'
}
function emotionLabel(e) {
  const keys = {
    calm: 'calm',
    happy: 'happy',
    angry: 'angry',
    sad: 'sad',
    fearful: 'fearful',
    surprised: 'surprised',
    disgusted: 'disgusted'
  }
  return keys[e] ? t(`home.activity.emotionValues.${keys[e]}`) : e || '—'
}

async function doTalk() {
  const content = talkText.value.trim()
  if (!selected.value || !content) return
  talking.value = true
  try {
    await emit('talk', { npcRef: selected.value.npcRef, content })
    talkText.value = ''
  } finally {
    talking.value = false
  }
}
async function doEvent() {
  const content = eventText.value.trim()
  if (!content) return
  injecting.value = true
  try {
    await emit('event-inject', content)
    eventText.value = ''
  } finally {
    injecting.value = false
  }
}
</script>

<style scoped>
.hm-activity {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--hm-panel);
  backdrop-filter: blur(8px);
  border: 1px solid var(--hm-border);
  border-radius: var(--radius-md);
  overflow: hidden;
}
.hm-panel-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px 8px;
}
.hm-panel-title {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-text);
}
.hm-head-right {
  margin-left: auto;
  display: inline-flex;
  gap: 2px;
}
.hm-seg {
  border: 1px solid transparent;
  background: transparent;
  cursor: pointer;
  color: var(--hm-text-faint);
  font-size: var(--fs-body-sm);
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  transition: all var(--duration-hover) var(--ease-standard);
}
.hm-seg:hover {
  color: var(--hm-text);
  background: var(--bg-hover);
}
.hm-seg.on {
  color: var(--hm-text);
  background: var(--accent-soft);
  border-color: var(--accent-border);
}

.hm-search {
  padding: 0 12px 8px;
}
.hm-activity-list {
  flex: 1;
  overflow-y: auto;
  padding: 0 8px 8px;
}

/* 分组标题 */
.hm-group-label {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 4px 4px;
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-text-faint);
  letter-spacing: 0.02em;
}
.hm-group-label span {
  font-weight: 600;
  color: var(--hm-text-faint);
  opacity: 0.75;
}
.hm-group-label.is-btn {
  width: 100%;
  border: none;
  background: transparent;
  cursor: pointer;
  text-align: left;
  border-radius: var(--radius-xs);
}
.hm-group-label.is-btn:hover {
  background: var(--bg-hover);
  color: var(--hm-text-dim);
}
.hm-group-caret {
  width: 10px;
}

/* 角色行（列表态：只扫四个信息点） */
.hm-char {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 6px 8px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  margin-bottom: 2px;
  border: 1px solid transparent;
  transition:
    background var(--duration-hover) var(--ease-standard),
    border-color var(--duration-hover) var(--ease-standard);
}
.hm-char:hover {
  background: var(--accent-soft);
}
.hm-char.selected {
  background: var(--accent-softer, var(--accent-soft));
  border-color: var(--accent-border);
}
.hm-char-avatar {
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: var(--fs-body-sm);
  flex-shrink: 0;
}
.hm-char-avatar.is-crowd {
  background: color-mix(in srgb, var(--hm-blue) 18%, transparent);
  color: var(--hm-blue);
}
.hm-char-main {
  flex: 1;
  min-width: 0;
}
.hm-char-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.hm-char-name {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 46%;
}
.hm-char-state {
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
  white-space: nowrap;
}
.hm-char-state.is-walking {
  color: var(--hm-gold);
  font-weight: 600;
}
.hm-char-state.is-acting {
  color: var(--hm-amber);
  font-weight: 600;
}
.hm-char-state.is-talking {
  color: var(--hm-green);
  font-weight: 600;
}
.hm-need-chip {
  font-size: var(--fs-meta);
  font-weight: 700;
  padding: 0 6px;
  border-radius: var(--radius-pill);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  cursor: help;
  border: 1px solid transparent;
}
.hm-need-chip.is-low {
  color: var(--hm-red-soft);
  background: color-mix(in srgb, var(--hm-red) 16%, transparent);
  border-color: color-mix(in srgb, var(--hm-red) 40%, transparent);
}
.hm-need-chip.is-mid {
  color: var(--hm-amber);
  background: color-mix(in srgb, var(--hm-amber) 14%, transparent);
}
.hm-need-chip.is-ok {
  color: var(--hm-text-faint);
  background: var(--bg-hover);
}
.hm-char-sub {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-dim);
  margin-top: 1px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hm-moving {
  color: var(--hm-gold);
  font-weight: 600;
}
.hm-moving i {
  font-style: normal;
  color: var(--hm-text-faint);
  font-weight: 400;
}
/* 移动进度：靠外边距拉开，别粘在地名后面（原「守脉堂正院0%」） */
.hm-moving .hm-move-pct {
  margin-left: 5px;
}
/* 紧急需求：列表里只留一个告警标（文字进 tooltip / 详情区），避免 7 行重复同一句 */
.hm-urgent-chip {
  font-size: var(--fs-body-sm);
  line-height: 1;
  cursor: help;
  flex-shrink: 0;
  color: var(--hm-red-soft);
  animation: hm-urgent-pulse var(--anim-breathe) var(--ease-standard) infinite;
}
.hm-urgent-chip.lv1 {
  opacity: 0.85;
}
@keyframes hm-urgent-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.45;
  }
}
.hm-ask-mini {
  margin-left: auto;
  width: 20px;
  height: 20px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--hm-border);
  border-radius: var(--radius-xs);
  background: transparent;
  font-size: var(--fs-body-sm);
  cursor: pointer;
  opacity: 0;
  transition:
    opacity var(--duration-hover) var(--ease-standard),
    background var(--duration-hover) var(--ease-standard);
}
.hm-char:hover .hm-ask-mini {
  opacity: 0.7;
}
.hm-ask-mini:hover {
  opacity: 1 !important;
  background: var(--accent-soft);
}
.hm-empty {
  font-size: var(--fs-meta);
  color: var(--hm-text-dim);
  text-align: center;
  padding: 26px 10px;
  line-height: 1.8;
}
.hm-empty span {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-faint);
}

/* 详情 / 干预区 */
.hm-intervene {
  padding: 10px 12px;
  border-top: 1px solid var(--hm-border-soft);
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex-shrink: 0;
  max-height: 46%;
  overflow-y: auto;
}
.hm-in-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.hm-in-title {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-text);
}
.hm-in-action {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-dim);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
}
.hm-in-close {
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--hm-text-faint);
  font-size: var(--fs-body-sm);
  padding: 0 2px;
}
.hm-in-close:hover {
  color: var(--hm-text);
}
.hm-sd {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 7px 9px;
  border-radius: var(--radius-sm);
  background: var(--accent-softer, var(--accent-soft));
  border: 1px solid var(--hm-border-soft);
}
.hm-sd-urgent {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-red-soft);
}
.hm-sd-emotion {
  font-size: var(--fs-meta);
  font-weight: 700;
  color: var(--hm-gold-soft);
}
.hm-sd-em-int {
  font-size: var(--fs-meta);
  font-weight: 400;
  color: var(--hm-text-dim);
  margin-left: 6px;
}
.hm-sd-health {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-dim);
}
.hm-sd-needs {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.hm-sd-need {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-meta);
  color: var(--hm-text-dim);
}
.hm-sd-need .el-progress {
  flex: 1;
}
.hm-sd-need-k {
  flex-shrink: 0;
  width: 26px;
  color: var(--hm-text-faint);
}
.hm-sd-need b {
  width: 24px;
  text-align: right;
  color: var(--hm-text);
  font-variant-numeric: tabular-nums;
}
.hm-sd-thought {
  font-size: var(--fs-body-sm);
  color: var(--hm-gold-soft);
  line-height: 1.6;
}
.hm-in-btns {
  display: flex;
  align-items: center;
  gap: 8px;
}
.hm-ask-btn {
  margin-left: auto;
}
.hm-in-hint {
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
  line-height: 1.6;
}
.hm-activity-list::-webkit-scrollbar,
.hm-intervene::-webkit-scrollbar {
  width: 5px;
}
.hm-activity-list::-webkit-scrollbar-thumb,
.hm-intervene::-webkit-scrollbar-thumb {
  background: var(--hm-border);
  border-radius: var(--radius-xs);
}
</style>
