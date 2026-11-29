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
  <!--
    世界地图（项目默认落地页）。

    版式只回答一个问题：此刻这个世界在发生什么。
    自上而下三层：时间控制条 → 体征条（4 个数字）→ 地图（占满剩余空间）。
    角色名单与世界演化是「要看才打开」的二级内容，收进左右抽屉；事件流压在地图底部一行，
    点一下进「世界直播」。地图永远是主角，数据不再与它争宽度。
  -->
  <div class="hm-home project-col">
    <HomeTopbar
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

    <!-- 体征条：只留四个能一眼读懂世界状态的数字，其余指标都在「世界」抽屉里 -->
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
        <span v-if="clock.worldRunning !== 1" class="hm-strip-note is-off">世界运行已关闭</span>
        <span v-else-if="clock.paused" class="hm-strip-note is-paused">已暂停 · 用上方按钮继续</span>
        <span v-else class="hm-strip-note is-live"> <i class="hm-live-dot" aria-hidden="true" />世界正在推进 </span>
      </div>
    </div>

    <!-- 地图舞台 -->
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

      <!-- 地点详情卡（点击区域/建筑/住所弹出） -->
      <HomeLocationCard
        v-if="locationDetail"
        :detail="locationDetail"
        @close="locationDetail = null"
        @select-npc="selectNpcByName"
      />
    </div>

    <!-- 底部：此刻发生的事 + 三个按需入口 -->
    <div class="hm-dock">
      <button type="button" class="hm-now" :title="latestEvent.text || '查看世界直播'" @click="openLive">
        <span class="hm-now-dot" :class="{ 'is-quiet': !latestEvent.time }" aria-hidden="true" />
        <Transition name="hm-now" mode="out-in">
          <span :key="latestEvent.key" class="hm-now-body">
            <span v-if="latestEvent.time" class="hm-now-time">{{ latestEvent.time }}</span>
            <span class="hm-now-text">{{ latestEvent.text }}</span>
          </span>
        </Transition>
        <span class="hm-now-more">直播 ›</span>
      </button>
      <div class="hm-dock-actions">
        <button type="button" class="hm-dock-btn" title="打开角色名单" @click="castOpen = true">
          角色<span class="hm-dock-count">{{ npcList.length }}</span>
        </button>
        <button type="button" class="hm-dock-btn" title="打开世界演化与宏观" @click="worldOpen = true">世界</button>
        <button type="button" class="hm-dock-btn" title="插话 / 触发行动 / 注入事件" @click="interveneOpen = true">
          干预
        </button>
      </div>
    </div>

    <!-- 角色名单：抽屉 -->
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

    <!-- 世界演化：抽屉 -->
    <el-drawer v-model="worldOpen" direction="rtl" size="408px" :with-header="false" class="h-drawer hm-drawer">
      <div class="hm-drawer-body is-column">
        <header class="hm-drawer-head">
          <span class="hm-drawer-title">世界</span>
          <span class="hm-drawer-hint">宏观、组织与动态</span>
          <button type="button" class="hm-drawer-close" title="关闭" @click="worldOpen = false">×</button>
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

    <!-- 干预抽屉 -->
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

    <!-- 对戏/演绎抽屉 -->
    <RoleplayDrawer v-model="roleplayOpen" :project-id="projectId" />

    <!-- 初始加载态 -->
    <div v-if="!loaded" v-loading="true" class="hm-loading" />
  </div>
</template>

<script setup>
/**
 * 世界地图（项目默认落地页）。
 *
 * <p>只做三件事：把时钟控制、四个世界体征、地图摆成一条自上看下的阅读顺序；
 * 把角色名单与世界演化收进抽屉；把事件流压缩成地图底部的一行。</p>
 *
 * <p>数据源（零新增后端）：</p>
 * <ul>
 *   <li>地图：GET /world-map + GET /movements（在途）；</li>
 *   <li>角色实时：沙盘 SSE（npc:state / npc:thought / npc:talk / scene:event / clock / weather 等）；</li>
 *   <li>体征与演化：/macro/state、/macro/events、/ai-runtime/status；</li>
 *   <li>干预：POST /sandbox/intervene/*、天气切换、实时决策激活。</li>
 * </ul>
 *
 * <p>组件只保留模板与事件接线：取数与状态在 features/home/composables 的 useHomeStation 中装配。</p>
 */
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import HomeTopbar from '../components/HomeTopbar.vue'
import WorldMapPixi from '../components/WorldMapPixi.vue'
import CharacterActivityPanel from '../components/CharacterActivityPanel.vue'
import WorldEvolutionPanel from '../components/WorldEvolutionPanel.vue'
import InterventionDrawer from '../components/InterventionDrawer.vue'
import RoleplayDrawer from '../components/RoleplayDrawer.vue'
import HomeLocationCard from '../components/HomeLocationCard.vue'
import { useHomeStation } from '../composables/useHomeStation'

const route = useRoute()
const router = useRouter()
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

/** 抽屉开关（角色 / 世界） */
const castOpen = ref(false)
const worldOpen = ref(false)

/** 四个世界体征：能一眼回答「这个世界现在过得怎么样」 */
const vitals = computed(() => {
  const m = macro.value || {}
  const num = (v, digits = 0) =>
    v === null || v === undefined || Number.isNaN(Number(v)) ? '—' : Number(v).toFixed(digits)
  return [
    { key: 'population', label: '人口', value: num(m.population), unit: '口', hint: '当前世界总人口' },
    { key: 'grain', label: '粮价', value: num(m.grainPrice, 1), unit: '文/石', hint: '粮食市价，越高越紧张' },
    {
      key: 'grievance',
      label: '民怨',
      value: num(m.grievance),
      unit: '/100',
      tone: Number(m.grievance) >= 60 ? 'is-bad' : '',
      hint: '0–100，超过 60 会开始影响秩序'
    },
    { key: 'cast', label: '角色', value: npcList.value.length, unit: '人', hint: '这个世界里活着并有档案的角色数' }
  ]
})

/** 没有任何事件时的占位提示 */
const pausedHintText = computed(() =>
  clock.worldRunning !== 1 ? '世界运行已关闭，点上方「开启世界运行」' : '世界安静着，推进一轮就能看到角色动起来'
)

/** 最新一条事件（底部「此刻」那一行） */
const latestEvent = computed(() => {
  const last = feed.value && feed.value.length ? feed.value[feed.value.length - 1] : null
  if (!last) {
    return { key: 'empty', time: '', text: pausedHintText.value }
  }
  return { key: `${last.time}-${last.text}`, time: last.time || '', text: last.text || last.badge || '' }
})

/** 进世界直播 */
function openLive() {
  router.push(`/world/${projectId}/live`)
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

/* ===== 体征条 ===== */
.hm-strip {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 40px;
  padding: 0 14px;
  background: var(--hm-panel);
  border: 1px solid var(--hm-border-soft);
  border-radius: 12px;
  box-shadow: var(--shadow-lv1);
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
  font-size: 12px;
  color: var(--hm-text-faint);
}
.hm-vital-value {
  font-size: 17px;
  font-weight: 600;
  color: var(--hm-text);
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}
.hm-vital-value em {
  margin-left: 3px;
  font-style: normal;
  font-size: 11px;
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
  font-size: 12px;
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
  border-radius: 50%;
  background: currentColor;
  box-shadow: 0 0 0 0 currentColor;
  animation: hm-live-pulse 2.4s var(--dsw-ease) infinite;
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
  border-radius: 14px;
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
  border-radius: 10px;
  background: var(--hm-panel-strong);
  box-shadow: var(--shadow-lv2);
  color: var(--hm-text);
  font-family: inherit;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.15s var(--dsw-ease),
    box-shadow 0.15s var(--dsw-ease);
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
  border-radius: 50%;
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
  font-size: 12px;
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
  font-size: 12px;
  color: var(--accent-text);
}
/* 事件切换：短淡入上移，不干扰阅读 */
.hm-now-enter-active,
.hm-now-leave-active {
  transition:
    opacity 0.16s var(--dsw-ease),
    transform 0.16s var(--dsw-ease);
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
  border-radius: 10px;
  background: var(--hm-panel-strong);
  box-shadow: var(--shadow-lv1);
  color: var(--hm-text-soft);
  font-family: inherit;
  font-size: 13px;
  cursor: pointer;
  transition:
    background 0.15s var(--dsw-ease),
    border-color 0.15s var(--dsw-ease),
    color 0.15s var(--dsw-ease);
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
  font-size: 12px;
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
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
}
.hm-drawer-hint {
  font-size: 12px;
  color: var(--text-tertiary);
}
.hm-drawer-close {
  margin-left: auto;
  align-self: center;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-tertiary);
  font-size: 16px;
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
    padding: 8px 12px;
  }
  .hm-dock {
    flex-direction: column;
    align-items: stretch;
  }
  .hm-dock-actions {
    justify-content: flex-end;
  }
}
</style>
