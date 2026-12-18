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
 新首页顶栏控制条（建；精简；V2.0 按「工具条预算」重排）。

    V2.0 改造要点（依据界面审计 UI-07 与本轮实测）：
    ① 改造前一行有 9 个可点控件、视觉权重几乎相同（速率 / 继续暂停 / 推进一轮 / 运行态开关 /
       天气 / 干预 / 对戏 / 2 个布局图标），@1024 折行后第二行左半整片留白 —— 用户不知道先点哪个；
    ② 「世界是否在推进」有两个措辞近似的指示器（本组件的「世界运行中/世界静止」+ 地图浮层的
       「已暂停 · 角色不会自主推进」）→ 现在**状态只由时钟组的一个徽标表达**，且与唯一的
       时间控制按钮相邻（状态与其控制在同一处）；
    ③ 常驻动作收敛到 **1 主 + 2 次**（开始推进/暂停 · 推进一轮 · 干预），
       天气 / 对戏·演绎 / 实时决策手动常开 收进「⋯」（PatternFly：工具条内完整展示的动作 ≤3）；
    ④ 保留沙盘的 `--hm-*` 世界主题令牌——沙盘是世界页，遵循「外壳工具化、世界页沉浸化」原则，
       不套用通用外壳组件，只落地同一条规则。
  -->
  <div class="hm-topbar" :class="{ 'is-flat': flat }">
    <!-- 组 1：世界时钟（状态区）——历法文本 + 实时连接 + 世界运行状态徽标 + 世界运行开关 + 速率 -->
    <div class="hm-group hm-clock-group">
      <div class="hm-clock">
        <div class="hm-clock-title">
          {{ t('world.clock.title') }}
          <span class="hm-live" :class="{ on: liveConnected }">{{
            liveConnected ? t('world.clock.liveOn') : t('world.clock.reconnecting')
          }}</span>
          <span class="hm-state" :class="hmState.cls" :title="worldStateHint">
            <i class="hm-state-dot" aria-hidden="true" />
            {{ hmState.text }}
          </span>
        </div>
        <div class="hm-clock-text">{{ clockText }}</div>
      </div>
      <!-- 世界运行开关：直接控制常驻运行（关闭=引擎完全不推进本项目；开启=常驻自转），与状态徽标同组同义 -->
      <label class="hm-run" :title="worldRunningHint">
        <span class="hm-run-label">{{ t('world.clock.worldRunningLabel') }}</span>
        <el-switch v-model="worldRunningValue" size="small" :loading="clockBusy" :disabled="clockBusy" />
      </label>
      <el-select
        v-model="rateValue"
        size="small"
        class="hm-rate"
        :disabled="clockBusy"
        :title="t('world.clock.rateHint')"
        @change="onRateChange"
      >
        <el-option v-for="r in [1, 2, 4, 8, 12, 24, 48, 96]" :key="r" :label="`×${r}`" :value="r" />
      </el-select>
    </div>

    <span class="hm-sep" />

    <!-- 组 2：时间控制——主按钮（开启世界运行 / 开始推进 / 暂停）+ 单步（推进一轮）+ 干预 -->
    <div class="hm-group hm-group-actions">
      <el-button
        size="small"
        data-tour="fr-clock"
        :type="mainBtn.type"
        :loading="clockBusy"
        :title="mainBtn.title"
        @click="onMainBtn"
      >
        {{ mainBtn.text }}
      </el-button>
      <el-button size="small" :loading="advancing" :title="t('world.clock.advanceHint')" @click="emit('advance')">{{
        t('world.clock.advance')
      }}</el-button>
      <el-button
        size="small"
        class="hm-intervene-btn"
        :title="t('world.clock.interveneHint')"
        @click="emit('open-intervene')"
        >⚡ {{ t('world.clock.intervene') }}</el-button
      >
    </div>

    <!-- 组 3：右侧——「⋯ 更多」（天气 / 对戏·演绎 / 实时决策手动常开）+ 布局收放（视图控制） -->
    <div class="hm-group hm-tail">
      <el-dropdown trigger="click" placement="bottom-end" @command="onMore">
        <button type="button" class="hm-more-btn" :title="t('world.clock.moreHint')">
          <span aria-hidden="true">⋯</span>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="roleplay"> 🎭 {{ t('world.clock.roleplay') }} </el-dropdown-item>
            <el-dropdown-item command="rt-switch">
              {{ rtDecision.manualEnabled ? '✓ ' : '' }}{{ t('world.clock.realtimeManual') }}
            </el-dropdown-item>
            <el-dropdown-item divided disabled>
              <span class="hm-dd-title">{{
                t('world.clock.weatherWith', {
                  condition: weatherConditionLabel(weather.condition, t) || '—'
                })
              }}</span>
            </el-dropdown-item>
            <el-dropdown-item v-if="!weather.condition" disabled>
              <span class="hm-dd-title hm-dd-note">{{ weatherHint }}</span>
            </el-dropdown-item>
            <el-dropdown-item
              v-for="c in WEATHERS"
              :key="c.value"
              :command="'weather-' + c.value"
              :disabled="weatherBusy"
            >
              {{ c.icon }} {{ t(`home.weather.condition.${c.key}`)
              }}{{ weather.condition === c.value ? t('world.clock.current') : '' }}
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>

      <!-- 布局收放已随「地图占满」下线：地图恒为整宽，角色/世界改为按需召唤的抽屉 -->
    </div>
  </div>
</template>

<script setup>
/**
 * 新首页顶栏控制条。
 * <p>职责：世界时钟（历法/速率/暂停/推进一轮）+ 实时决策开关 + 世界运行态 + 天气切换 +
 * 干预入口 + 对戏/演绎抽屉入口 + 左右面板收放。纯展示组件：数据由父组件传入，交互事件上抛。</p>
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { weatherConditionLabel } from '../homeLabels'

const { t } = useI18n()

const props = defineProps({
  /** 世界时钟 */
  clock: { type: Object, default: () => ({}) },
  /** 本地插值后的时钟文案 */
  clockText: { type: String, default: '—' },
  /** 实时决策激活状态 */
  rtDecision: { type: Object, default: () => ({}) },
  /** 天气状态 */
  weather: { type: Object, default: () => ({}) },
  /** SSE 连接状态 */
  liveConnected: { type: Boolean, default: false },
  clockBusy: { type: Boolean, default: false },
  advancing: { type: Boolean, default: false },
  rtBusy: { type: Boolean, default: false },
  weatherBusy: { type: Boolean, default: false },
  /** Drop the card chrome: the bar then lives inside the page's single top container */
  flat: { type: Boolean, default: false }
})
const emit = defineEmits([
  'rate-change',
  'toggle-pause',
  'advance',
  'rt-toggle',
  'weather-change',
  'open-intervene',
  'open-roleplay',
  'world-running-change',
  'enable-run'
])

const WEATHERS = [
  { value: '晴', icon: '☀️', key: 'sunny' },
  { value: '雨', icon: '🌧️', key: 'rainy' },
  { value: '雪', icon: '❄️', key: 'snowy' },
  { value: '阴', icon: '☁️', key: 'overcast' }
]

/** 速率（本地态：父组件回填 clock.rate 后同步，避免下拉显示滞后） */
const rateValue = ref(props.clock?.rate || 4)
watch(
  () => props.clock?.rate,
  (v) => {
    if (v != null) rateValue.value = v
  }
)

function onRateChange(v) {
  emit('rate-change', v)
}

/**
 * 世界运行开关（常驻运行 worldRunning）。
 * <p>V2.2：世界地图页直接控制「世界运行」——关闭=引擎完全不推进本项目；开启=常驻自转。
 * 与顶栏状态徽标 / 主按钮同源（同一权威字段），不再像设置页旧版那样与「暂停」双开关并存歧义。</p>
 */
const worldRunningValue = computed({
  get: () => props.clock?.worldRunning === 1,
  set: (v) => emit('world-running-change', v)
})

/** 世界运行开关的说明 */
const worldRunningHint = computed(() =>
  props.clock?.worldRunning === 1 ? t('world.clock.runningOnHint') : t('world.clock.runningOffHint')
)

/**
 * 世界运行状态徽标（唯一权威状态）：已停止 / 已暂停 / 运行中。
 * <p>V2.2 收敛：worldRunning=0 → 已停止；运行中且 paused → 已暂停；否则运行中。</p>
 */
const hmState = computed(() => {
  const clock = props.clock || {}
  if (clock.worldRunning !== 1) return { cls: 'is-stopped', text: t('world.clock.stateStopped') }
  if (clock.paused) return { cls: 'is-paused', text: t('world.clock.statePaused') }
  return { cls: 'is-running', text: t('world.clock.stateRunning') }
})

/**
 * 主按钮（唯一时间控制入口）：世界停止 → 「开启世界运行」；暂停 → 「开始推进」；运行 → 「暂停」。
 */
const mainBtn = computed(() => {
  const clock = props.clock || {}
  if (clock.worldRunning !== 1) {
    return {
      text: t('world.clock.startRun'),
      title: t('world.clock.startRunHint'),
      type: 'success'
    }
  }
  if (clock.paused) {
    return { text: t('world.clock.resume'), title: t('world.clock.resumeHint'), type: 'success' }
  }
  return { text: t('world.clock.pause'), title: t('world.clock.pauseHint'), type: 'warning' }
})

function onMainBtn() {
  if (props.clock?.worldRunning !== 1) {
    emit('enable-run')
    return
  }
  emit('toggle-pause')
}

/**
 * 「⋯ 更多」命令分发。
 *
 * <p>V2.0：天气 / 对戏·演绎 / 实时决策手动常开三项从常驻位置降权到这里——
 * 它们都是低频或可替代入口（对戏抽屉在干预抽屉旁、天气更适合在世界帧面板看），
 * 而工具条常驻动作预算只有 3 个（见组件头注释）。</p>
 *
 * @param {string} cmd `roleplay` | `rt-switch` | `weather-<天气>`
 */
function onMore(cmd) {
  if (cmd === 'roleplay') {
    emit('open-roleplay')
    return
  }
  if (cmd === 'rt-switch') {
    emit('rt-toggle', !props.rtDecision.manualEnabled)
    return
  }
  if (typeof cmd === 'string' && cmd.startsWith('weather-')) emit('weather-change', cmd.slice('weather-'.length))
}

/**
 * 世界运行状态徽标的完整说明。
 *
 * <p>V2.2：状态以「世界运行（worldRunning）+ 时钟暂停（paused）」收敛为唯一主状态——
 * 已停止 / 已暂停 / 运行中三态；实时决策是否激活只作为补充说明出现在 tooltip 里。</p>
 */
const worldStateHint = computed(() => {
  const clock = props.clock || {}
  if (clock.worldRunning !== 1) {
    return t('world.clock.stateHintStopped')
  }
  const base = clock.paused ? t('world.clock.stateHintPaused') : t('world.clock.stateHintRunning')
  const rt = props.rtDecision?.active ? t('world.clock.realtimeOn') : t('world.clock.realtimeOff')
  return t('world.clock.stateHintJoin', { base, realtime: rt })
})

const rtHint = computed(() => {
  if (!props.rtDecision.active) return t('home.topbar.realtimeInactive')
  const parts = []
  if (props.rtDecision.manualEnabled) parts.push(t('home.topbar.realtimeManual'))
  if (props.rtDecision.sandboxActive) parts.push(t('home.topbar.realtimeSandbox'))
  if (props.rtDecision.evolutionActive) parts.push(t('home.topbar.realtimeEvolution'))
  return t('home.topbar.realtimeActive', { parts: parts.join(' + ') })
})

const weatherHint = computed(() => {
  const w = props.weather
  if (!w.condition) {
    // UI V2.0 §8.4 契约：GET /world-frame 恒 200，未生成时 generated=false + hint。
    // 「世界还没过完第一个游戏日」是有原因的正常状态，不该只显示「天气数据未加载」这种开发者口吻。
    if (w.framePending) return w.frameHint || t('world.clock.weatherPending')
    return t('world.clock.weatherNotLoaded')
  }
  const detail = `${weatherConditionLabel(w.condition, t)}${w.temperature != null ? ` · ${w.temperature}℃` : ''}${w.wind ? ` · ${w.wind}` : ''}`
  return t('world.clock.weatherNow', { detail, region: w.region || t('world.clock.mainRegion') })
})
</script>

<style scoped>
.hm-topbar {
  display: flex;
  align-items: center;
  /* V2.0：**禁止折行**（改造前 @1024 折行后第二行左半整片留白）。
     空间不足时靠时钟文本省略与「⋯ 更多」消化，而不是换行。 */
  flex-wrap: nowrap;
  gap: 10px;
  padding: 8px 12px;
  background: var(--hm-panel);
  backdrop-filter: blur(8px);
  border: 1px solid var(--hm-border);
  border-radius: var(--radius-md);
  color: var(--hm-text);
  overflow: hidden;
}
/* Flat variant: the host card already draws the panel, so this row keeps only its layout */
.hm-topbar.is-flat {
  padding: 0;
  background: transparent;
  backdrop-filter: none;
  border: 0;
  border-radius: 0;
  overflow: visible;
}
/* 分组：组内紧、组间用分隔线（从「一排按钮」变成「几组信息」） */
.hm-group {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
/* 时间控制组不参与压缩（主行动必须永远可点） */
.hm-group-actions {
  flex-shrink: 0;
}
/* 右侧动作区（更多 + 布局）：整体靠右 */
.hm-tail {
  margin-left: auto;
  gap: 10px;
  flex-shrink: 0;
}
.hm-sep {
  width: 1px;
  height: 22px;
  background: var(--hm-border-soft);
  flex-shrink: 0;
}

/* 唯一断点（档位值）：窄屏只收掉非关键的「实时/重连中」小标签，保留状态徽标与全部动作 */
@media (max-width: 1024px) {
  .hm-topbar {
    gap: 8px;
    padding: 7px 10px;
  }
  .hm-sep {
    display: none;
  }
  .hm-live {
    display: none;
  }
}

.hm-clock {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.hm-clock-title {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-text-dim);
  display: flex;
  align-items: center;
  gap: 6px;
}
.hm-live {
  font-size: var(--fs-meta);
  font-weight: 600;
  color: var(--hm-amber);
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.hm-live::before {
  content: '';
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  background: var(--hm-amber);
}
.hm-live.on {
  color: var(--hm-green);
}
.hm-live.on::before {
  background: var(--hm-green);
  box-shadow: 0 0 6px var(--hm-green);
  animation: pulse var(--anim-pulse) infinite;
}
.hm-clock-text {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.hm-rate {
  width: 78px;
  flex-shrink: 0;
}

/* V2.2 世界运行开关：直接控制常驻运行（与状态徽标同组、同义） */
.hm-run {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--hm-border);
  background: var(--hm-panel);
  flex-shrink: 0;
  cursor: pointer;
}
.hm-run-label {
  font-size: var(--fs-meta);
  font-weight: 700;
  color: var(--hm-text-dim);
  white-space: nowrap;
  user-select: none;
}
.hm-run .el-switch {
  --el-switch-on-color: var(--hm-green, var(--state-success));
}
.hm-run:hover {
  border-color: var(--hm-border-strong);
}

/* V2.0 世界运行状态徽标：**唯一**的"世界是否在推进"指示器（与时间控制按钮同处一组） */
.hm-state {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 1px 7px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-meta);
  font-weight: 700;
  border: 1px solid var(--hm-border);
  color: var(--hm-text-dim);
  cursor: help;
  white-space: nowrap;
}
.hm-state-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--hm-dot);
}
.hm-state.is-running {
  color: var(--hm-green);
  border-color: color-mix(in srgb, var(--hm-green) 45%, transparent);
}
.hm-state.is-running .hm-state-dot {
  background: var(--hm-green);
  box-shadow: 0 0 6px var(--hm-green);
  animation: pulse var(--anim-pulse) infinite;
}
.hm-state.is-paused {
  color: var(--hm-amber);
  border-color: color-mix(in srgb, var(--hm-amber) 45%, transparent);
}
.hm-state.is-paused .hm-state-dot {
  background: var(--hm-amber);
}
.hm-state.is-stopped {
  color: var(--hm-text-faint);
  border-color: var(--hm-border);
}
.hm-state.is-stopped .hm-state-dot {
  background: var(--hm-text-faint);
}

/* 「⋯ 更多」：降权入口（天气 / 对戏·演绎 / 实时决策手动常开） */
.hm-more-btn {
  width: 28px;
  height: 26px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--hm-border);
  background: transparent;
  border-radius: var(--radius-sm);
  cursor: pointer;
  color: var(--hm-text-dim);
  font-size: var(--fs-meta);
  font-family: inherit;
  font-weight: 700;
  letter-spacing: 1px;
  transition: all var(--duration-hover) var(--ease-standard);
}
.hm-more-btn:hover {
  color: var(--hm-text);
  background: var(--bg-hover);
  border-color: var(--hm-border-strong);
}
.hm-dd-title {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
/* 天气不可用时的原因说明（正常换行、给足行长——这是给用户看的解释，不是装饰） */
.hm-dd-note {
  display: block;
  max-width: 22em;
  white-space: normal;
  line-height: 1.5;
}

.hm-intervene-btn,
.hm-roleplay-btn {
  white-space: nowrap;
}

@keyframes pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.4;
  }
}

/* Phone portrait: the no-wrap budget above assumes a desktop width. At 390px the clock text, the
   run switch, the rate select and three buttons summed to more than twice the available width, the
   toolbar clipped them all and the clock label was squeezed to one character per line. Each group
   now takes its own row instead. */
html[data-viewport='phone'] .hm-topbar {
  flex-wrap: wrap;
  gap: 8px;
  padding: 8px 10px;
  overflow: visible;
}
html[data-viewport='phone'] .hm-clock-group {
  flex: 1 1 100%;
  flex-wrap: wrap;
}
html[data-viewport='phone'] .hm-clock {
  flex: 1 1 100%;
}
html[data-viewport='phone'] .hm-clock-text {
  font-size: var(--fs-body);
}
/* The action row must not grow: when it did, it filled the line and pushed the overflow menu onto a
   row of its own, which cost about 46px of the little height the map has left on a phone. Tighter
   button padding is what makes three actions plus the menu fit one 390px row. */
html[data-viewport='phone'] .hm-group-actions {
  flex: 0 1 auto;
  flex-wrap: wrap;
  gap: 6px;
}
html[data-viewport='phone'] .hm-group-actions .el-button {
  padding: 0 8px;
  font-size: var(--fs-body-sm);
}
html[data-viewport='phone'] .hm-tail {
  margin-left: auto;
  gap: 6px;
}
</style>
