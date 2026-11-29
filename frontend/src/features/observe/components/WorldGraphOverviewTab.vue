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
    <!-- 时间条：权威引擎位置 -->
    <div class="wg-clock tech-card">
      <div class="wg-clock-main">
        <span class="wg-clock-label">引擎位置</span>
        <span class="wg-clock-value">{{ clockText }}</span>
      </div>
      <div class="wg-clock-tags">
        <el-tag size="small" effect="plain" type="info">第 {{ overview?.time?.gameDay ?? '—' }} 日</el-tag>
        <el-tag size="small" effect="light" :type="overview?.time?.paused ? 'warning' : 'success'">
          {{ overview?.time?.paused ? '时钟暂停' : '时钟推进' }}
        </el-tag>
        <el-tag size="small" effect="plain" :type="overview?.time?.worldRunning ? 'success' : 'info'">
          {{ overview?.time?.worldRunning ? '世界运行中' : '世界静止' }}
        </el-tag>
      </div>
    </div>

    <!-- 六维存量 -->
    <div class="wg-counts">
      <div v-for="c in countCells" :key="c.key" class="wg-count tech-card">
        <div class="wg-count-num">{{ c.value ?? '—' }}</div>
        <div class="wg-count-label">{{ c.label }}</div>
      </div>
    </div>

    <!-- 宏观物资摘要 -->
    <div class="wg-card tech-card">
      <div class="wg-card-title">宏观物资</div>
      <div class="wg-macro">
        <div v-for="m in macroCells" :key="m.label" class="wg-macro-cell">
          <div class="wg-macro-label">{{ m.label }}</div>
          <div class="wg-macro-value">{{ m.value }}</div>
        </div>
      </div>
      <div v-if="overview?.macro?.summary" class="wg-summary">{{ overview.macro.summary }}</div>
      <div class="wg-macro-top">
        <span v-if="overview?.macro?.topFaction"
          >最强势力 <b>{{ overview.macro.topFaction }}</b></span
        >
        <span v-if="overview?.macro?.topIssue"
          >当前议题 <b>{{ overview.macro.topIssue }}</b></span
        >
        <span v-if="overview?.macro?.season"
          >季节 <b>{{ seasonLabel(overview.macro.season) }}</b></span
        >
      </div>
    </div>

    <!-- 最近事件 + 最近编年史（空态给最小高度：改前两张卡只有一行「暂无」，页面下方整片空到画布） -->
    <div class="wg-two-col">
      <div class="wg-card tech-card">
        <div class="wg-card-title">
          最近事件 <span class="wg-dim">（{{ recentEvents.length }}）</span>
        </div>
        <div v-if="!recentEvents.length" class="wg-empty">
          <span class="wg-empty-title">暂无事件记录</span>
          <span class="wg-empty-hint">世界推进后，剧情事件会汇总到这里</span>
        </div>
        <div v-for="e in recentEvents" :key="e.id" class="wg-row">
          <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
          <span class="wg-row-main">{{ cleanTitle(e.title) || '（无标题）' }}</span>
          <span class="wg-row-sub"
            >{{ fmtHour(e.gameHour) }}<template v-if="e.locationName"> · {{ e.locationName }}</template></span
          >
        </div>
      </div>
      <div class="wg-card tech-card">
        <div class="wg-card-title">
          最近编年史 <span class="wg-dim">（{{ overview?.recentChronicles?.length || 0 }}）</span>
        </div>
        <div v-if="!overview?.recentChronicles?.length" class="wg-empty">
          <span class="wg-empty-title">暂无编年史条目</span>
          <span class="wg-empty-hint">积累若干游戏日后，编年史会自动归档</span>
        </div>
        <div v-for="c in overview?.recentChronicles || []" :key="c.id" class="wg-row is-chronicle">
          <span class="wg-day">第 {{ c.gameDay }} 日</span>
          <span class="wg-row-main">{{ c.title }}</span>
          <span class="wg-row-sub">{{ chronicleSub(c) }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 世界图谱 · 总览切面（时间条 / 六维存量 / 宏观摘要 / 最近事件与最近编年史）。
 *
 * <p>R6-A4 纯提取：DOM 层级、元素顺序、class 名、v-if/v-for 条件与文案与拆分前逐字一致；
 * 数据由页面 composable 提供，本组件只渲染。</p>
 * <p>2026-11-27 布局与文案收口：① 时间条不再重复日历名（顶栏已有世界名）；
 * ② 季节枚举（`spring`）翻成中文；③ 两张底部空卡给最小高度并补一行说明，页面不再大片空到画布。</p>
 */
import { computed } from 'vue'

const props = defineProps({
  /** 总览加载态 */
  loading: { type: Boolean, default: false },
  /** 总览数据 */
  overview: { type: Object, default: null },
  /** 六维存量卡片 */
  countCells: { type: Array, default: () => [] },
  /** 宏观指标卡 */
  macroCells: { type: Array, default: () => [] },
  /** 事件类型中文名 */
  kindLabel: { type: Function, required: true },
  /** 游戏小时格式化 */
  fmtHour: { type: Function, required: true },
  /** 时间节点兜底文案 */
  timeText: { type: Function, required: true }
})

/** 时间条文案：`gameTimeText` 形如「云岚纪·窄屏验收 1050年03月12日 08时39分」，
 *  世界名在顶栏已有，这里剥掉日历名前缀只留时钟本体（同一屏不再出现两遍世界名）。 */
const clockText = computed(() => {
  const t = props.overview?.time
  const full = t?.gameTimeText || props.timeText(t) || '—'
  const cal = t?.calendarName
  return cal && full.startsWith(cal) ? full.slice(cal.length).trim() || full : full
})

/** 季节枚举 → 中文（后端在 `macro.season` / 编年史 `season` 上写的是英文枚举） */
function seasonLabel(s) {
  if (!s) return ''
  return (
    { spring: '春季', summer: '夏季', autumn: '秋季', fall: '秋季', winter: '冬季', monsoon: '雨季', dry: '旱季' }[
      String(s).toLowerCase()
    ] || s
  )
}

/** 「最近事件」去掉关系数值流水：那是内部账本（谁对谁 +N），不是可读的剧情事件，
 *  实测一屏 20 条里 18 条是「关系变化: 甲 对 乙」，真事件被挤到看不见。 */
const recentEvents = computed(() => (props.overview?.recentEvents || []).filter((e) => e.kind !== 'relation'))

/** 剥掉标题里的内部引用前缀（`npc:5: 途中交互（白芷）` → `途中交互（白芷）`） */
function cleanTitle(t) {
  return String(t || '').replace(/^(?:npc|char|character|crowd|common)[:：]\s*\d+\s*[：:]\s*/i, '')
}

/** 编年史来源枚举 → 中文；纯英文枚举无法翻译时不上屏（改前直接显示 `春季 · instant`） */
function originLabel(s) {
  if (!s) return ''
  const hit = {
    daily: '每日归档',
    instant: '即时',
    hourly: '每小时',
    weekly: '每周',
    manual: '手动',
    ai: 'AI',
    evolution: '演化',
    system: '系统'
  }[String(s).toLowerCase()]
  if (hit) return hit
  return /^[\x20-\x7f]+$/.test(String(s)) ? '' : String(s)
}

/** 编年史行右侧副标签：季节 · 来源（任一为空则只显示另一个） */
function chronicleSub(c) {
  return [seasonLabel(c?.season), originLabel(c?.source)].filter(Boolean).join(' · ')
}
</script>

<style scoped>
.wg-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}

/* ===== 时间条 ===== */
.wg-clock {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 16px;
  flex-wrap: wrap;
}
.wg-clock-main {
  display: flex;
  align-items: baseline;
  gap: 10px;
}
.wg-clock-label {
  font-size: 12px;
  color: var(--text-secondary);
}
.wg-clock-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-primary);
  letter-spacing: 0.5px;
}
.wg-clock-tags {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

/* ===== 指标卡 ===== */
.wg-counts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  gap: 12px;
}
.wg-count {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.wg-count-num {
  font-size: 22px;
  font-weight: 600;
  color: var(--text-primary);
}
.wg-count-label {
  font-size: 12px;
  color: var(--text-secondary);
}

/* ===== 通用卡片 ===== */
.wg-card {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}
.wg-card-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}
.wg-two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  min-width: 0;
}
/* 底部两张列表卡至少占 240px：空态时不至于只剩一行字、下面整片露出画布 */
.wg-two-col > .wg-card {
  min-height: 240px;
}
/* V2.0 批次二：断点 1200 → 1024（全站三档）。取 1024 而非 1440 是为了保持
   1440 档的两栏布局不变（该档有基线截图，改档位会造成无谓的视觉差异）。 */
@media (max-width: 1024px) {
  .wg-two-col {
    grid-template-columns: 1fr;
  }
}

/* ===== 宏观 ===== */
.wg-macro {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(120px, 1fr));
  gap: 10px;
}
.wg-macro-cell {
  background: var(--bg-hover);
  border-radius: 8px;
  padding: 8px 10px;
}
.wg-macro-label {
  font-size: 12px;
  color: var(--text-secondary);
}
.wg-macro-value {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
}
.wg-summary {
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-regular);
  background: var(--bg-hover);
  border-radius: 8px;
  padding: 10px 12px;
}
.wg-macro-top {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--text-regular);
}

/* ===== 列表行 ===== */
.wg-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0;
  border-bottom: 1px dashed var(--border-color);
  min-width: 0;
}
.wg-row:last-child {
  border-bottom: none;
}
.wg-row-main {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wg-row-sub {
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
}
.wg-kind {
  flex: none;
}
.wg-day {
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: 12px;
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
  font-size: 13px;
}
.wg-empty-hint {
  color: var(--text-tertiary);
  font-size: 12px;
}
</style>
