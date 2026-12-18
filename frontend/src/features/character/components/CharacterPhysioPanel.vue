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

 Character detail · State tab (internal state and history curve).

  The panel owns its data because this is the only consumer of state. Two watchers load
  on first activation, on character change while active, and on manual refresh; mounting
  never triggers a full load by itself.
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState
      size="inline"
      icon="ic_public_contacts"
      :title="t('character.physio.selectCharacter')"
    />
  </div>
  <template v-else>
    <div class="st-ops">
      <span class="st-hint">{{ t('character.physio.sourceHint') }}</span>
      <el-button size="small" text type="primary" :loading="stateLoading" @click="loadNpcState">
        <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('common.action.refresh') }}
      </el-button>
    </div>

    <!-- Empty state when the endpoint has no data. -->
    <div v-if="!npcState" class="st-empty">
      <EmptyState
        v-if="!stateLoading"
        size="page"
        icon="ic_public_brightness"
        :title="t('character.physio.noStateTitle')"
        :desc="t('character.physio.noStateDesc')"
      />
    </div>

    <template v-else>
      <!-- Urgency warning -->
      <div v-if="npcState.urgencyLevel > 0" class="st-urgent" :class="'lv' + Math.min(3, npcState.urgencyLevel)">
        <el-icon><HIcon name="Warning" /></el-icon>
        <div class="st-urgent-body">
          <div class="st-urgent-title">
            {{
              t('character.physio.urgentTitle', { level: npcState.urgencyLevel })
            }}
          </div>
          <div class="st-urgent-sub">{{ t('character.physio.urgentSub') }}</div>
        </div>
      </div>
      <div class="st-grid">
        <!-- Physiological needs -->
        <div class="st-card">
          <div class="st-card-title">{{ t('character.physio.cards.needs') }}</div>
          <div class="st-needs">
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.hunger') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.hunger)"
                  >{{ npcState.hunger ?? '—'
                  }}<i>{{ needLevel(npcState.hunger) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.hunger ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.hunger)"
              />
            </div>
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.thirst') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.thirst)"
                  >{{ npcState.thirst ?? '—'
                  }}<i>{{ needLevel(npcState.thirst) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.thirst ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.thirst)"
              />
            </div>
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name"
                  >{{ t('character.physio.need.energy') }} / {{ t('character.physio.need.fatigue') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.energy)"
                  >{{ npcState.energy ?? '—' }}<i
                    >{{ t('character.physio.need.fatigue') }} {{ npcState.fatigue ?? '—' }}</i
                  ></span
                >
              </div>
              <el-progress
                :percentage="npcState.energy ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.energy)"
              />
            </div>
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.bladder') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.bladder)"
                  >{{ npcState.bladder ?? '—'
                  }}<i>{{ needLevel(npcState.bladder) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.bladder ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.bladder)"
              />
            </div>
          </div>
        </div>
        <!-- Extended needs -->
        <div class="st-card">
          <div class="st-card-title">{{ t('character.physio.cards.extended') }}</div>
          <div class="st-needs">
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.health') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.health)"
                  >{{ npcState.health ?? '—'
                  }}<i>{{ needLevel(npcState.health) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.health ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.health)"
              />
            </div>
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.hygiene') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.hygiene)"
                  >{{ npcState.hygiene ?? '—'
                  }}<i>{{ needLevel(npcState.hygiene) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.hygiene ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.hygiene)"
              />
            </div>
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.social') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.social)"
                  >{{ npcState.social ?? '—'
                  }}<i>{{ needLevel(npcState.social) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.social ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.social)"
              />
            </div>
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.fun') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.fun)"
                  >{{ npcState.fun ?? '—'
                  }}<i>{{ needLevel(npcState.fun) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.fun ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.fun)"
              />
            </div>
            <div class="st-need">
              <div class="st-need-head">
                <span class="st-need-name">{{ t('character.physio.need.comfort') }}</span
                ><span class="st-need-val" :class="stNeedTone(npcState.comfort)"
                  >{{ npcState.comfort ?? '—'
                  }}<i>{{ needLevel(npcState.comfort) }}</i></span
                >
              </div>
              <el-progress
                :percentage="npcState.comfort ?? 0"
                :stroke-width="8"
                :show-text="false"
                :color="stNeedColor(npcState.comfort)"
              />
            </div>
            <div v-if="npcState.envModifier != null" class="st-envmod">
              {{ t('character.physio.envModifier') }}<b
                :class="npcState.envModifier >= 0 ? 'pos' : 'neg'"
                >{{ npcState.envModifier >= 0 ? '+' : '' }}{{ npcState.envModifier }}</b
              >
            </div>
          </div>
        </div>
        <!-- Mood and dominant emotion -->
        <div class="st-card">
          <div class="st-card-title">{{ t('character.physio.cards.mood') }}</div>
          <div class="st-mood">
            <div class="st-need-head">
              <span class="st-need-name">{{ t('character.physio.need.mood') }}</span>
              <span class="st-need-val"
                >{{ npcState.mood ?? '—' }}<i>{{ stMoodText(npcState.mood) }}</i></span
              >
            </div>
            <el-progress
              :percentage="npcState.mood ?? 0"
              :stroke-width="8"
              :show-text="false"
              :color="stMoodColor(npcState.mood)"
            />
          </div>
          <div class="st-emotion">
            <div class="st-emotion-row">
              <span class="st-emotion-label">{{ t('character.physio.emotion.label') }}</span>
              <el-tag size="small" :type="stEmotionTag(npcState.dominantEmotion)" effect="dark">{{
                stEmotionLabel(npcState.dominantEmotion)
              }}</el-tag>
              <span
                v-if="npcState.emotionLabelExplicit === 1"
                class="st-explicit"
                :title="t('character.physio.emotion.aiAssessedTitle')"
                >{{ t('character.physio.emotion.aiAssessed') }}</span
              >
            </div>
            <div class="st-emotion-row">
              <span class="st-emotion-label">{{ t('character.physio.emotion.intensity') }}</span>
              <el-progress
                :percentage="npcState.emotionIntensity ?? 0"
                :stroke-width="8"
                :show-text="true"
                :color="stNeedColor(npcState.emotionIntensity)"
                style="flex: 1"
              />
            </div>
          </div>
          <!-- PAD dimensions -->
          <div class="st-pad">
            <div class="st-pad-title">{{ t('character.physio.pad.title') }}</div>
            <div class="st-pad-row">
              <span class="st-pad-axis">{{ t('character.physio.pad.pleasure') }}</span>
              <el-progress
                :percentage="stPadPercent(npcState.emotionPleasure)"
                :stroke-width="8"
                :show-text="false"
                :color="stPadColor(npcState.emotionPleasure)"
                style="flex: 1"
              />
              <span class="st-pad-val" :class="stPadColorClass(npcState.emotionPleasure)">{{
                stFmtPad(npcState.emotionPleasure)
              }}</span>
            </div>
            <div class="st-pad-row">
              <span class="st-pad-axis">{{ t('character.physio.pad.arousal') }}</span>
              <el-progress
                :percentage="stPadPercent(npcState.emotionArousal)"
                :stroke-width="8"
                :show-text="false"
                :color="stPadColor(npcState.emotionArousal)"
                style="flex: 1"
              />
              <span class="st-pad-val" :class="stPadColorClass(npcState.emotionArousal)">{{
                stFmtPad(npcState.emotionArousal)
              }}</span>
            </div>
            <div class="st-pad-row">
              <span class="st-pad-axis">{{ t('character.physio.pad.dominance') }}</span>
              <el-progress
                :percentage="stPadPercent(npcState.emotionDominance)"
                :stroke-width="8"
                :show-text="false"
                :color="stPadColor(npcState.emotionDominance)"
                style="flex: 1"
              />
              <span class="st-pad-val" :class="stPadColorClass(npcState.emotionDominance)">{{
                stFmtPad(npcState.emotionDominance)
              }}</span>
            </div>
          </div>
        </div>
        <!-- Metadata -->
        <div class="st-card">
          <div class="st-card-title">{{ t('character.physio.cards.meta') }}</div>
          <div class="st-meta">
            <div class="st-meta-row">
              <span>{{ t('character.physio.meta.npcType') }}</span
              ><b>{{
                npcState.npcType === 'special'
                  ? t('character.physio.meta.special')
                  : t('character.physio.meta.crowd')
              }}</b>
            </div>
            <div class="st-meta-row">
              <span>{{ t('character.physio.meta.ref') }}</span
              ><b class="mono">{{ npcState.npcRef }}</b>
            </div>
            <div class="st-meta-row">
              <span>{{ t('character.physio.meta.gameTime') }}</span
              ><b>{{ fmtGameClock(npcState.gameSecond) }}</b>
            </div>
            <div class="st-meta-row">
              <span>{{ t('character.physio.meta.lastEat') }}</span
              ><b>{{ fmtGameClock(npcState.lastEatGameSecond) }}</b>
            </div>
            <div class="st-meta-row">
              <span>{{ t('character.physio.meta.lastSleep') }}</span
              ><b>{{ fmtGameClock(npcState.lastSleepGameSecond) }}</b>
            </div>
            <div class="st-meta-row">
              <span>{{ t('character.physio.meta.updated') }}</span
              ><b>{{ npcState.updatedAt ? fmtTime(npcState.updatedAt) : '—' }}</b>
            </div>
          </div>
        </div>
      </div>
      <!-- state history curve sampled per game hour. -->
      <div class="st-history-block">
        <div class="st-history-head">
          <span class="st-history-title">{{ t('character.physio.history.title') }}</span>
          <el-select v-model="stCurveNeed" size="small" style="width: 120px" @change="buildStateCurve">
            <el-option
              v-for="n in stCurveNeeds"
              :key="n.value"
              :label="t(`character.physio.need.${n.value}`)"
              :value="n.value"
            />
          </el-select>
          <span class="st-hint">{{
            t('character.physio.history.sampleInfo', {
              count: stHistory.length,
              max: npcStateHistoryMax
            })
          }}</span>
        </div>
        <div v-if="stHistory.length" class="st-curve">
          <EChart :option="stCurveOption" height="280px" />
        </div>
        <div v-else class="st-empty">
          <EmptyState
            v-if="!stateLoading"
            size="inline"
            :title="t('character.physio.history.empty')"
          />
        </div>
      </div>
    </template>
  </template>
</template>

<script setup>
/** State tab: needs, mood, emotion, PAD and the history curve. */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { fetchNpcState, fetchNpcStateHistory } from '@/shared/api'
// 统一身份引用（G1a：special:/crowd: 已废弃，一律 npc:{id}）
import { npcRef } from '@/shared/npcRef'
import EChart from '@/shared/components/EChart.vue'
import { CANVAS_FONT } from '@/shared/canvasFont'
// V2.0 批次二：空态统一走 EmptyState
import EmptyState from '@/shared/components/EmptyState.vue'

const { t } = useI18n()

const props = defineProps({
  /** Selected character; null shows the guide empty state */
  character: { type: Object, default: null },
  /** Project id */
  projectId: { type: Number, required: true },
  /** Whether this tab is active */
  active: { type: Boolean, default: false }
})

// ===== State =====
const npcState = ref(null)
const stateLoading = ref(false)

// State history curve sampled per game hour, keeping the latest 168 points.
const stHistory = ref([])
const stCurveNeed = ref('hunger')
const npcStateHistoryMax = 168
const stCurveNeeds = [
  { value: 'hunger' },
  { value: 'thirst' },
  { value: 'energy' },
  { value: 'bladder' },
  { value: 'health' },
  { value: 'mood' },
  { value: 'social' },
  { value: 'fun' },
  { value: 'hygiene' }
]
const stCurveOption = computed(() => {
  const pts = stHistory.value
  const key = stCurveNeed.value
  return {
    tooltip: {
      trigger: 'axis',
      formatter: (params) => {
        const p = params[0]
        if (!p) return ''
        const raw = pts[p.dataIndex]
        const lbl = stCurveNeeds.some((n) => n.value === key)
          ? t(`character.physio.need.${key}`)
          : key
        return (
          `${fmtGameClock(raw?.gameSecond)}<br/>${lbl}: <b>${raw?.[key] ?? '—'}</b>` +
          (raw?.urgencyLevel
            ? `<br/><span style="color:#ff6b6b">${t('character.physio.history.urgent', {
                level: raw.urgencyLevel
              })}</span>`
            : '')
        )
      }
    },
    grid: { left: 44, right: 20, top: 30, bottom: 32 },
    xAxis: {
      type: 'category',
      data: pts.map((p) => fmtGameHour(p.gameSecond)),
      axisLabel: { fontSize: CANVAS_FONT.caption }
    },
    yAxis: { type: 'value', min: 0, max: 100 },
    series: [
      {
        type: 'line',
        data: pts.map((p) => p[key] ?? null),
        smooth: true,
        symbol: 'circle',
        symbolSize: 5,
        lineStyle: { width: 2 },
        areaStyle: { opacity: 0.12 },
        markLine: {
          silent: true,
          data: [
            {
              yAxis: 30,
              lineStyle: { color: '#ffb84d', type: 'dashed' },
              label: { formatter: t('character.physio.history.mild') }
            },
            {
              yAxis: 15,
              lineStyle: { color: '#ff6b6b', type: 'dashed' },
              label: { formatter: t('character.physio.history.strong') }
            }
          ]
        }
      }
    ]
  }
})

/** Load current state and history; failures keep the empty state. */
async function loadNpcState() {
  if (!props.character) {
    npcState.value = null
    stHistory.value = []
    return
  }
  stateLoading.value = true
  try {
    const ref = npcRef(props.character.id)
    npcState.value = await fetchNpcState(props.projectId, ref)
    // History failure never blocks the current state.
    try {
      stHistory.value = await fetchNpcStateHistory(props.projectId, ref, npcStateHistoryMax)
    } catch (_) {
      stHistory.value = []
    }
  } catch (_) {
    /* Keep the empty state when the endpoint fails. */
  } finally {
    stateLoading.value = false
  }
}

// Load once when this tab becomes active.
watch(
  () => props.active,
  (active) => {
    if (active) loadNpcState()
  },
  { immediate: true }
)
// Reload when the character changes while this tab stays active.
watch(
  () => props.character?.id,
  () => {
    if (props.active) loadNpcState()
  }
)

/** Display helpers for needs, mood, emotion and PAD. */
function stNeedColor(v) {
  if (v == null) return 'var(--text-tertiary)'
  if (v < 30) return 'var(--state-error)'
  if (v < 60) return 'var(--state-warn)'
  return 'var(--state-success)'
}
function stNeedTone(v) {
  if (v == null) return ''
  if (v < 30) return 'low'
  if (v < 60) return 'mid'
  return ''
}
function needLevel(v) {
  if (v == null) return ''
  if (v < 30) return t('character.physio.needLevel.low')
  if (v < 60) return t('character.physio.needLevel.mid')
  return t('character.physio.needLevel.ok')
}
function stMoodColor(v) {
  if (v == null) return 'var(--text-tertiary)'
  if (v < 40) return 'var(--state-error)'
  if (v < 65) return 'var(--state-warn)'
  return 'var(--state-success)'
}
function stEmotionLabel(e) {
  const known = ['calm', 'happy', 'angry', 'sad', 'fearful', 'surprised', 'disgusted']
  return known.includes(e) ? t(`character.physio.emotion.values.${e}`) : e || '—'
}
function stPadPercent(v) {
  if (v == null) return 50
  return Math.round(((Math.max(-1, Math.min(1, v)) + 1) / 2) * 100)
}
function stPadColor(v) {
  if (v == null) return 'var(--text-tertiary)'
  return v >= 0 ? 'var(--state-success)' : 'var(--state-error)'
}
function stFmtPad(v) {
  if (v == null) return '—'
  return (v >= 0 ? '+' : '') + v.toFixed(2)
}
/** Mood text for a value. */
function stMoodText(v) {
  if (v == null) return ''
  if (v < 35) return t('character.physio.mood.low')
  if (v < 60) return t('character.physio.mood.fair')
  if (v < 80) return t('character.physio.mood.good')
  return t('character.physio.mood.great')
}
/** Tag color for an emotion; custom values use success. */
function stEmotionTag(e) {
  return (
    {
      calm: 'info',
      happy: 'success',
      angry: 'danger',
      sad: 'warning',
      fearful: 'warning',
      surprised: 'primary',
      disgusted: 'danger'
    }[e] || 'success'
  )
}
/** Color class for a PAD value. */
function stPadColorClass(v) {
  if (v == null) return ''
  return v >= 0 ? 'pos' : 'neg'
}
/** Game seconds to HH:MM. */
function fmtGameClock(sec) {
  if (sec == null || sec < 0) return '—'
  const h = Math.floor(sec / 3600) % 24
  const m = Math.floor((sec % 3600) / 60)
  return String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0')
}
/** Game seconds to a localized day-and-hour label. */
function fmtGameHour(sec) {
  if (sec == null || sec < 0) return '—'
  const h = Math.floor(sec / 3600)
  return t('character.physio.gameHour', {
    day: Math.floor(h / 24) + 1,
    hour: String(h % 24).padStart(2, '0')
  })
}
/** Format a timestamp as YYYY-MM-DD HH:mm. */
function fmtTime(value) {
  return value ? String(value).slice(0, 16).replace('T', ' ') : ''
}
</script>

<style scoped>
.main-empty {
  border: none;
  box-shadow: none;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
}
.mono {
  font-family: var(--font-mono, Consolas, 'Courier New', monospace);
}
/* ==================== state tab ==================== */
.st-ops {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}
.st-hint {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  margin-right: auto;
}
.st-empty {
  padding: 12px 0;
}
.st-urgent {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  margin-bottom: 12px;
  border: 1px solid;
}
.st-urgent.lv1 {
  background: rgba(255, 184, 77, 0.1);
  border-color: #ffb84d;
  color: #ffb84d;
}
.st-urgent.lv2 {
  background: rgba(255, 107, 107, 0.1);
  border-color: #ff6b6b;
  color: #ff6b6b;
}
.st-urgent.lv3 {
  background: rgba(214, 48, 48, 0.14);
  border-color: #d63030;
  color: #d63030;
}
.st-urgent-body {
  flex: 1;
  min-width: 0;
}
.st-urgent-title {
  font-weight: 700;
  font-size: var(--fs-body);
}
.st-urgent-sub {
  font-size: var(--fs-meta);
  opacity: 0.85;
  margin-top: 2px;
}
.st-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 12px;
}
.st-card {
  background: var(--bg-card, rgba(255, 255, 255, 0.04));
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 12px 14px;
}
.st-card-title {
  font-weight: 700;
  font-size: var(--fs-body);
  color: var(--text-primary);
  margin-bottom: 10px;
  padding-bottom: 6px;
  border-bottom: 1px solid var(--border-light);
}
.st-needs {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.st-need {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.st-need-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.st-need-name {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-regular);
}
.st-need-val {
  font-size: var(--fs-body);
  font-weight: 700;
  color: var(--text-primary);
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.st-need-val i {
  font-style: normal;
  font-size: var(--fs-meta);
  font-weight: 400;
  color: var(--text-placeholder);
}
.st-need-val.low {
  color: #ff6b6b;
}
.st-need-val.mid {
  color: #ffb84d;
}
.st-envmod {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-top: 4px;
}
.st-envmod b.pos {
  color: #52d68a;
}
.st-envmod b.neg {
  color: #ff6b6b;
}
.st-mood {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 12px;
}
.st-emotion {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.st-emotion-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.st-emotion-label {
  font-size: var(--fs-body);
  color: var(--text-regular);
  width: 64px;
  flex-shrink: 0;
}
.st-explicit {
  font-size: var(--fs-meta);
  color: #409eff;
  background: rgba(64, 158, 255, 0.12);
  padding: 1px 6px;
  border-radius: var(--radius-xs);
}
.st-pad {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed var(--border-light);
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.st-pad-title {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-secondary);
}
.st-pad-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.st-pad-axis {
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
  width: 64px;
  flex-shrink: 0;
}
.st-pad-val {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  width: 46px;
  text-align: right;
  font-family: var(--font-mono, monospace);
}
.st-pad-val.pos {
  color: #52d68a;
}
.st-pad-val.neg {
  color: #ff6b6b;
}
.st-meta {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.st-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: var(--fs-body-sm);
}
.st-meta-row span {
  color: var(--text-secondary);
}
.st-meta-row b {
  color: var(--text-primary);
  font-weight: 600;
  text-align: right;
  word-break: break-all;
}
/* ==================== state history curve ==================== */
.st-history-block {
  margin-top: 14px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 12px 14px;
}
.st-history-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
  flex-wrap: wrap;
}
.st-history-title {
  font-weight: 700;
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.st-curve {
  margin-top: 4px;
}
</style>
