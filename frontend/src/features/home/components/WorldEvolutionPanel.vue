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
  <!-- World evolution drawer: AI runtime, macro society, organizations and emergence,
       plus the live world feed. Everything is passed in by the parent. -->
  <div class="hm-evolution">
    <!-- AI 运行状态条（细，一行） -->
    <div class="hm-ai" :class="{ busy: aiRuntime?.inflight > 0 }" :title="aiHint">
      <span class="hm-ai-dot" />
      <span class="hm-ai-text">
        {{
          aiRuntime?.inflight > 0
            ? t('home.evolution.aiBusy', { count: aiRuntime.inflight })
            : t('home.evolution.aiIdle')
        }}
      </span>
      <span v-if="aiRuntime?.recentTotal" class="hm-ai-meta">
        {{
          t('home.evolution.aiMeta', {
            window: aiWindow,
            total: aiRuntime.recentTotal,
            failed: aiRuntime.recentFailed || 0
          })
        }}
      </span>
    </div>

    <!-- Macro society: key metrics stay visible; the chart opens on demand -->
    <section class="hm-sec" :class="{ open: curveOpen }">
      <button type="button" class="hm-sec-head" :aria-expanded="curveOpen" @click="emit('toggle-curve')">
        <span class="hm-sec-title">{{ t('home.evolution.macroTitle') }}</span>
        <template v-if="macro">
          <span v-if="macro.season" class="hm-macro-sec" :class="'season-' + (macro.season || '')">{{
            seasonName(macro.season)
          }}</span>
          <span class="hm-sec-metric"
            >{{ t('home.evolution.grainPrice') }}
            <b>{{ macro.grainPrice != null ? Math.round(macro.grainPrice) : '—' }}</b></span
          >
          <span class="hm-sec-metric" :class="grievanceCls(macro.grievance)"
            >{{ t('home.evolution.grievance') }}
            <b>{{ macro.grievance != null ? Math.round(macro.grievance) : '—' }}</b>/100</span
          >
          <span class="hm-sec-metric"
            >{{ t('home.evolution.harvest') }}
            <b>{{ (macro.harvestFactor || 0).toFixed(2) }}</b></span
          >
          <!-- 口径提示：粮价/民怨/人口只在世界日 00:05 结算一次，日内本来就不变。
               不写这句时，「盯了 8 小时数字没动」会被读成系统卡住（实测玩家就是这么判断的）。 -->
          <span class="hm-sec-note" :title="t('home.evolution.settledHint')"
            >{{ t('home.evolution.settled') }}</span
          >
        </template>
        <span v-else class="hm-sec-metric">{{ t('home.evolution.uninitialized') }}</span>
        <span class="hm-sec-caret">{{ curveOpen ? '▾' : '▸' }}</span>
      </button>
      <div v-show="curveOpen" class="hm-sec-body">
        <div ref="curveEl" class="hm-curve-canvas" />
        <div v-if="!curveData.length" class="hm-curve-empty">{{ t('home.evolution.curveEmpty') }}</div>
      </div>
    </section>

    <!-- Meso organizations and emergent events, collapsed by default -->
    <section v-if="mesoGroups.length || emergenceEvents.length" class="hm-sec" :class="{ open: orgOpen }">
      <button type="button" class="hm-sec-head" :aria-expanded="orgOpen" @click="orgOpen = !orgOpen">
        <span class="hm-sec-title">{{ t('home.evolution.orgTitle') }}</span>
        <span class="hm-sec-metric">{{
          t('home.evolution.orgSummary', {
            groups: mesoGroups.length,
            events: emergenceEvents.length
          })
        }}</span>
        <span class="hm-sec-caret">{{ orgOpen ? '▾' : '▸' }}</span>
      </button>
      <div v-show="orgOpen" class="hm-sec-body is-scroll">
        <div v-if="mesoGroups.length" class="hm-meso-section">
          <div class="hm-meso-title">{{ t('home.evolution.mesoTitle') }}</div>
          <div v-for="g in mesoGroups" :key="g.id" class="hm-meso-row">
            <span class="hm-g-name">{{ g.name }}</span>
            <el-tag size="small" effect="plain">{{ groupTypeLabel(g.type) }}</el-tag>
            <span class="hm-g-meta"
              >{{
                t('home.evolution.groupImpact', {
                  influence: g.influence != null ? Math.round(g.influence) : '—',
                  count: g.memberCount ?? 0
                })
              }}</span
            >
          </div>
        </div>
        <div v-if="emergenceEvents.length" class="hm-meso-section">
          <div class="hm-meso-title">{{ t('home.evolution.emergenceTitle') }}</div>
          <div v-for="ev in emergenceEvents" :key="ev.id" class="hm-meso-row">
            <el-tag size="small" :type="macroEvtTag(ev.severity)" effect="plain">{{
              ev.emergenceTypeDisplay || ev.emergenceType
            }}</el-tag>
            <span class="hm-ev-text">{{ ev.narrative || '' }}</span>
          </div>
        </div>
      </div>
    </section>

    <!-- 事件流（实时；默认只显示最近几条，避免一屏都是「谁谁入睡」） -->
    <div class="hm-feed">
      <div class="hm-feed-head">
        <span class="hm-feed-title">{{ t('home.evolution.feedTitle') }}</span>
        <el-tag v-if="feed.length" size="small" effect="plain">{{
          t('home.evolution.feedCount', { count: feed.length })
        }}</el-tag>
        <el-button text size="small" class="hm-feed-clear" @click="emit('clear-feed')">{{
          t('home.evolution.clear')
        }}</el-button>
      </div>
      <div ref="feedListEl" class="hm-feed-list">
        <div v-for="(it, i) in shownFeed" :key="i" class="hm-feed-item" :class="it.kind">
          <span class="hm-feed-time">{{ it.time }}</span>
          <span class="hm-feed-badge">{{
            it.badgeKey ? t(it.badgeKey) : it.badge || it.kind
          }}</span>
          <span class="hm-feed-text">{{ it.text }}</span>
        </div>
        <div v-if="!feed.length" class="hm-feed-empty">{{ t('home.evolution.feedEmpty') }}</div>
      </div>
      <button
        v-if="feed.length > FEED_PREVIEW"
        type="button"
        class="hm-feed-more"
        @click="feedExpanded = !feedExpanded"
      >
        {{
          feedExpanded
            ? t('home.evolution.showFewer')
            : t('home.evolution.showAll', { count: feed.length })
        }}
      </button>
    </div>
  </div>
</template>

<script setup>
/** World evolution drawer: AI runtime, macro chart, organizations and the feed. */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { CANVAS_FONT } from '@/shared/canvasFont'
import { seasonLabel } from '../homeLabels'

const { t, locale } = useI18n()

const props = defineProps({
  /** Feed rows with kind, badge key, text and time */
  feed: { type: Array, default: () => [] },
  /** Macro state */
  macro: { type: Object, default: null },
  /** Macro snapshots for the chart */
  curveData: { type: Array, default: () => [] },
  /** Whether the chart is open */
  curveOpen: { type: Boolean, default: false },
  /** Meso organizations */
  mesoGroups: { type: Array, default: () => [] },
  /** Emergent events */
  emergenceEvents: { type: Array, default: () => [] },
  /** AI runtime summary */
  aiRuntime: { type: Object, default: null },
  /** AI statistic window in minutes */
  aiWindow: { type: Number, default: 30 }
})
const emit = defineEmits(['toggle-curve', 'clear-feed'])

/** Organizations are collapsed by default because they change slowly. */
const orgOpen = ref(false)

/** Number of feed rows shown before expanding. */
const FEED_PREVIEW = 8
const feedExpanded = ref(false)
const shownFeed = computed(() => (feedExpanded.value ? props.feed : props.feed.slice(-FEED_PREVIEW)))

const curveEl = ref(null)
const feedListEl = ref(null)
let chart = null
/** ECharts module, loaded on first chart render. */
let echartsLib = null

/** Load ECharts once and reuse the module. */
async function ensureEcharts() {
  if (!echartsLib) echartsLib = await import('echarts')
  return echartsLib
}

const aiHint = computed(() => {
  const r = props.aiRuntime || {}
  return t('home.evolution.aiHint', {
    state:
      r.inflight > 0
        ? t('home.evolution.aiHintBusy', { count: r.inflight })
        : t('home.evolution.aiHintIdle'),
    window: props.aiWindow,
    total: r.recentTotal || 0,
    failed: r.recentFailed || 0
  })
})

function seasonName(s) {
  return seasonLabel(s, t) || '—'
}
function grievanceCls(g) {
  return g >= 80 ? 'gv-high' : g >= 50 ? 'gv-mid' : ''
}
function macroEvtTag(sev) {
  return sev >= 5 ? 'danger' : sev === 4 ? 'warning' : sev === 3 ? 'primary' : 'info'
}
function groupTypeLabel(type) {
  return type ? t(`home.evolution.groupTypes.${type}`) : '—'
}

/** 读取当前主题下的 CSS 变量值（echarts 渲染到 canvas，无法直接引用 CSS var，需取值） */
function cssVar(name, fallback) {
  if (typeof document === 'undefined') return fallback
  const v = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return v || fallback
}

/** 曲线数据 → echarts option（粮价/民怨/市场活跃度三条折线） */
function buildCurveOption() {
  const rows = props.curveData || []
  const days = rows.map((r) => `D${(r.gameDay ?? 0) + 1}`)
  const line = (key, name, color) => ({
    name,
    type: 'line',
    smooth: true,
    symbol: 'circle',
    symbolSize: 4,
    data: rows.map((r) => (r[key] != null ? Math.round(r[key] * 10) / 10 : null)),
    lineStyle: { width: 1.8, color },
    itemStyle: { color },
    connectNulls: true
  })
  return {
    grid: { left: 36, right: 12, top: 24, bottom: 24 },
    tooltip: { trigger: 'axis' },
    legend: {
      data: [
        t('home.evolution.chart.grainPrice'),
        t('home.evolution.chart.grievance'),
        t('home.evolution.chart.market')
      ],
      textStyle: { color: cssVar('--hm-text-dim', '#9db8e8'), fontSize: CANVAS_FONT.meta },
      top: 0
    },
    xAxis: {
      type: 'category',
      data: days,
      axisLabel: { color: cssVar('--hm-text-faint', '#6b7fa8'), fontSize: CANVAS_FONT.caption }
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: cssVar('--hm-text-faint', '#6b7fa8'), fontSize: CANVAS_FONT.caption },
      splitLine: { lineStyle: { color: cssVar('--hm-border-soft', 'rgba(120,160,255,0.12)') } }
    },
    series: [
      line('grainPrice', t('home.evolution.chart.grainPrice'), cssVar('--hm-gold', '#ffd45c')),
      line('grievance', t('home.evolution.chart.grievance'), cssVar('--hm-red', '#ff6b6b')),
      line('marketActivity', t('home.evolution.chart.market'), cssVar('--hm-green', '#52d68a'))
    ]
  }
}

function renderCurve() {
  if (!props.curveOpen || !props.curveData.length) return
  nextTick(async () => {
    if (!curveEl.value) return
    // echarts 按需加载（V2.0 §8.3）：曲线面板默认折叠，静态 import 会让**首屏**无条件下载
    // 约 1.1 MB（gzip 361 KB）——实测沙盘直落最大的一笔 JS。只有真正要画时才 import。
    const ec = await ensureEcharts()
    if (!ec || !curveEl.value) return // 异步等待期间可能已卸载/折叠
    if (!chart) chart = ec.init(curveEl.value)
    chart.setOption(buildCurveOption(), true)
  })
}

watch(() => [props.curveOpen, props.curveData], renderCurve)
watch(locale, renderCurve)
onMounted(() => {
  renderCurve()
  // 容器尺寸变化时自适应（面板宽度拖拽/折叠）
  if (typeof ResizeObserver !== 'undefined') {
    resizeObs = new ResizeObserver(() => chart && chart.resize())
    if (curveEl.value) resizeObs.observe(curveEl.value)
  }
})
let resizeObs = null
onBeforeUnmount(() => {
  if (resizeObs) {
    try {
      resizeObs.disconnect()
    } catch (_) {
      /* 忽略 */
    }
  }
  if (chart) {
    chart.dispose()
    chart = null
  }
})

/** 事件流滚动到底（父组件推新事件时由 watch feed 触发） */
watch(
  () => props.feed.length,
  () => {
    nextTick(() => {
      const el = feedListEl.value
      if (el) el.scrollTop = el.scrollHeight
    })
  }
)
</script>

<style scoped>
.hm-evolution {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  gap: 8px;
  overflow: hidden;
}
/* AI 运行状态条 */
.hm-ai {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border-radius: var(--radius-sm);
  background: var(--hm-panel);
  border: 1px solid var(--hm-border);
  font-size: var(--fs-body-sm);
  color: var(--hm-text-dim);
  flex-shrink: 0;
  cursor: help;
}
.hm-ai-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  background: var(--hm-dot);
  flex-shrink: 0;
}
.hm-ai.busy .hm-ai-dot {
  background: var(--hm-gold);
  box-shadow: 0 0 6px color-mix(in srgb, var(--hm-gold) 80%, transparent);
  animation: pulse var(--anim-pulse) infinite;
}
.hm-ai-text {
  font-weight: 600;
  white-space: nowrap;
}
.hm-ai-meta {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
}
/* 宏观条（折叠小节统一外观：表头一行带关键指标，展开才占高度） */
.hm-sec {
  border-radius: var(--radius-md);
  background: var(--hm-panel);
  border: 1px solid var(--hm-border);
  flex-shrink: 0;
  overflow: hidden;
}
.hm-sec.open {
  border-color: var(--hm-border-strong, var(--hm-border));
}
.hm-sec-head {
  width: 100%;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 7px 10px;
  cursor: pointer;
  text-align: left;
  border: none;
  background: transparent;
  color: inherit;
  transition: background var(--duration-control) var(--ease-standard);
}
.hm-sec-head:hover {
  background: var(--accent-soft);
}
.hm-sec-title {
  font-size: var(--fs-meta);
  font-weight: 700;
  color: var(--hm-text);
}
.hm-sec-metric {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-dim);
  font-variant-numeric: tabular-nums;
}
.hm-sec-metric b {
  color: var(--hm-text-soft);
  font-weight: 700;
}
.hm-sec-metric.gv-high b {
  color: var(--hm-red);
}
.hm-sec-metric.gv-mid b {
  color: var(--hm-amber);
}
/* 口径说明：比指标更弱一档，只用来说明「这个数字多久变一次」，不抢指标的视线 */
.hm-sec-note {
  font-size: var(--fs-caption);
  color: var(--hm-text-faint);
  border: 1px solid var(--hm-line, rgba(255, 255, 255, 0.12));
  border-radius: var(--radius-pill);
  padding: 0 6px;
  line-height: 16px;
  cursor: help;
  white-space: nowrap;
}
.hm-sec-caret {
  margin-left: auto;
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
}
.hm-sec-body {
  padding: 0 10px 10px;
}
.hm-sec-body.is-scroll {
  max-height: 34vh;
  overflow-y: auto;
}
.hm-macro-sec {
  font-size: var(--fs-meta);
  font-weight: 700;
  padding: 1px 7px;
  border-radius: var(--radius-xs);
  color: var(--hm-season-text);
  border: 1px solid var(--hm-border-strong, var(--hm-border));
  font-variant-numeric: tabular-nums;
}
.hm-macro-sec.season-spring {
  background: color-mix(in srgb, var(--hm-green) 22%, transparent);
  border-color: color-mix(in srgb, var(--hm-green) 55%, transparent);
}
.hm-macro-sec.season-summer {
  background: color-mix(in srgb, var(--hm-amber) 22%, transparent);
  border-color: color-mix(in srgb, var(--hm-amber) 55%, transparent);
}
.hm-macro-sec.season-autumn {
  background: color-mix(in srgb, var(--hm-orange) 22%, transparent);
  border-color: color-mix(in srgb, var(--hm-orange) 55%, transparent);
}
.hm-macro-sec.season-winter {
  background: color-mix(in srgb, var(--hm-blue) 22%, transparent);
  border-color: color-mix(in srgb, var(--hm-blue) 55%, transparent);
}
/* 曲线 */
.hm-curve-canvas {
  width: 100%;
  height: 170px;
}
.hm-curve-empty {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-faint);
  text-align: center;
  padding: 30px 10px;
}
/* 中观/涌现 */
.hm-meso-section {
  margin-bottom: 8px;
}
.hm-meso-title {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-text-dim);
  margin-bottom: 4px;
}
.hm-meso-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-body-sm);
  color: var(--hm-text-soft);
  margin-bottom: 3px;
}
.hm-g-name {
  font-weight: 600;
  color: var(--hm-gold);
  white-space: nowrap;
}
.hm-g-meta {
  margin-left: auto;
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
  white-space: nowrap;
}
.hm-ev-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 事件流 */
.hm-feed {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--hm-panel);
  backdrop-filter: blur(8px);
  border: 1px solid var(--hm-border);
  border-radius: var(--radius-md);
  overflow: hidden;
}
.hm-feed-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-bottom: 1px solid var(--hm-border-soft);
  flex-shrink: 0;
}
.hm-feed-title {
  font-size: var(--fs-meta);
  font-weight: 700;
  color: var(--hm-text-dim);
}
.hm-feed-clear {
  margin-left: auto;
  color: var(--hm-text-faint);
}
.hm-feed-list {
  flex: 1;
  overflow-y: auto;
  padding: 4px 12px;
}
.hm-feed-item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: var(--fs-body-sm);
  color: var(--hm-text-soft);
  line-height: 1.7;
  white-space: nowrap;
}
.hm-feed-time {
  font-size: var(--fs-meta);
  color: var(--hm-text-faint);
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
/* 事件类型标签：只做文字说明，不做色块。
   原来是用饱和色底 + 反白字，一屏几十行时色块比内容还抢眼，
   且底色取的是页背景令牌（透明的），文字直接看不见。 */
.hm-feed-badge {
  flex-shrink: 0;
  font-size: var(--fs-meta);
  font-weight: 400;
  color: var(--hm-text-faint);
  white-space: nowrap;
}
.hm-feed-badge::after {
  content: '·';
  margin-left: 6px;
  color: var(--hm-border);
}
.hm-feed-item.event .hm-feed-badge,
.hm-feed-item.talk .hm-feed-badge {
  color: var(--hm-text-dim);
}
.hm-feed-text {
  overflow: hidden;
  text-overflow: ellipsis;
}
.hm-feed-empty {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-faint);
  padding: 18px 6px;
  line-height: 1.8;
  text-align: center;
}
.hm-feed-more {
  flex: none;
  margin-top: 6px;
  padding: 6px 0;
  border: none;
  border-top: 1px dashed var(--hm-border-soft);
  background: transparent;
  color: var(--text-secondary);
  font-family: inherit;
  font-size: var(--fs-meta);
  cursor: pointer;
  transition: color var(--duration-hover) var(--ease-standard);
}
.hm-feed-more:hover {
  color: var(--accent-text);
}
.hm-feed-more:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring-inset);
}
.hm-feed-list::-webkit-scrollbar {
  width: 5px;
}
.hm-feed-list::-webkit-scrollbar-thumb {
  background: var(--hm-border);
  border-radius: var(--radius-xs);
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
</style>
