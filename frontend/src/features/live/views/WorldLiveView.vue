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

  World live view: one page answering "what is happening in this world right now".

  Reads only, plus the two time controls; intervening belongs to the map page, and a second entry
  for the same action is the duplication this page exists to remove. Sources: sandbox overview,
  the sandbox SSE stream, the world clock, macro state, and the causality endpoint.
-->
<template>
  <PageShell width="wide" fill :title="t('nav.item.live.name')">
    <template #actions>
      <RuntimeStatusPill
        :status="runStatus"
        :status-label="runStatusLabel"
        :time-text="clockText"
        :time-tooltip="clockTooltip"
        :primary-text="runStatus === 'stopped' ? t('world.clock.startRun') : t('world.clock.resume')"
        :pause-text="t('world.clock.pause')"
        :advance-text="t('world.clock.advance')"
        :busy="clockBusy"
        @primary="toggleRun"
        @advance="advanceOne"
      />
    </template>

    <!-- ===== 顶部：连接状态与口径说明（一行，永不折行） ===== -->
    <div class="wl-bar">
      <span class="wl-live" :class="{ 'is-off': !liveConnected }">
        <i class="wl-dot" aria-hidden="true"></i>
        {{ liveConnected ? t('world.live.connected') : t('world.live.disconnected') }}
      </span>
      <span class="wl-bar-sep"></span>
      <span class="wl-bar-item">{{ t('world.live.rate', { rate: clock.rate ?? '—' }) }}</span>
      <span class="wl-bar-spacer"></span>
      <span class="wl-bar-item wl-muted">{{ t('world.live.chainHint') }}</span>
    </div>

    <!-- ===== 实时因果浮层：仅 importance≥3 且带 cause 的事件（V1.2） ===== -->
    <transition name="wl-cause">
      <div
        v-if="causeOverlay"
        class="wl-cause"
        role="button"
        tabindex="0"
        @click="openCauseDrawer"
        @keyup.enter="openCauseDrawer"
      >
        <button
          type="button"
          class="wl-cause-close"
          :title="t('world.live.collapse')"
          @click.stop="causeOverlay = null"
        >
          ×
        </button>
        <div class="wl-cause-kicker">{{ t('world.live.causeKicker') }}</div>
        <div class="wl-cause-title">{{ causeOverlay.title || t('world.live.causeTitleFallback') }}</div>
        <div class="wl-cause-cause">
          {{ t('world.live.causeOf', { title: causeOverlay.causeTitle }) }}
        </div>
        <div class="wl-cause-action">{{ t('world.live.causeAction') }}</div>
      </div>
    </transition>

    <!-- ===== 主体两栏：左=实时事件流，右=角色当前行动 + 宏观快照 ===== -->
    <div class="wl-grid">
      <!-- 左：此刻动态流 -->
      <section class="wl-card wl-feed-card">
        <header class="wl-card-head">
          <h2 class="wl-card-title">{{ t('world.live.feedTitle') }}</h2>
          <el-tag size="small" effect="plain">{{ t('world.live.feedCount', { count: feed.length }) }}</el-tag>
          <span class="wl-card-spacer"></span>
          <el-button size="small" text :disabled="!feed.length" @click="feed = []">{{
            t('world.live.clear')
          }}</el-button>
        </header>

        <EmptyState
          v-if="!feed.length"
          size="panel"
          :title="t('world.live.feedEmptyTitle')"
          :desc="t('world.live.feedEmptyDesc')"
          :primary-text="t('world.live.feedEmptyAction')"
          @primary="go('/sandbox')"
        />
        <ol v-else class="wl-feed">
          <li
            v-for="(it, i) in feedRows"
            :key="i"
            class="wl-feed-item"
            :class="{ 'is-clickable': it.eventId != null }"
            :title="it.fullTime || (it.eventId != null ? t('world.live.clickForChain') : '')"
            @click="openFeedItem(it)"
          >
            <span v-if="it.showDay" class="wl-feed-day">{{ it.dayLabel }}</span>
            <span class="wl-feed-time">{{ it.time }}</span>
            <el-tag size="small" effect="plain" class="wl-feed-badge">{{ badgeLabel(it) }}</el-tag>
            <span class="wl-feed-text">{{ it.text }}</span>
          </li>
        </ol>
      </section>

      <!-- 右：角色当前行动 + 宏观快照 -->
      <div class="wl-side">
        <section class="wl-card">
          <header class="wl-card-head">
            <h2 class="wl-card-title">{{ t('world.live.actorsTitle') }}</h2>
            <el-tag size="small" effect="plain">{{ actorTotal }}</el-tag>
            <span class="wl-card-spacer"></span>
            <el-button size="small" text @click="go('/characters')">{{ t('world.live.allActors') }}</el-button>
          </header>
          <EmptyState
            v-if="!actors.length"
            size="panel"
            :title="t('world.live.actorsEmptyTitle')"
            :desc="t('world.live.actorsEmptyDesc')"
          />
          <ul v-else class="wl-actors">
            <li
              v-for="a in actors"
              :key="a.npcRef"
              class="wl-actor"
              :title="
                a.count > 1
                  ? t('world.live.duplicateHint', {
                      count: a.count,
                      refs: a.refs.join(t('common.text.listSeparator'))
                    })
                  : ''
              "
              @click="go('/characters')"
            >
              <span class="wl-actor-name">{{ a.npcName || a.npcRef }}</span>
              <el-tag v-if="a.npcType !== 'common'" size="small" effect="plain" type="warning">{{
                t('world.live.special')
              }}</el-tag>
              <span v-if="a.count > 1" class="wl-actor-dup">×{{ a.count }}</span>
              <span class="wl-actor-action" :title="a.actionText || a.statusText || ''">{{
                a.actionText || a.statusText || t('world.live.noAction')
              }}</span>
            </li>
          </ul>
        </section>

        <section class="wl-card">
          <header class="wl-card-head">
            <h2 class="wl-card-title">{{ t('world.live.macroTitle') }}</h2>
            <span class="wl-card-spacer"></span>
            <el-button size="small" text @click="go('/graph')">{{ t('world.live.worldGraph') }}</el-button>
          </header>
          <div class="wl-metrics">
            <MetricCard
              :label="t('world.live.population')"
              :value="macro?.population"
              :unit="t('world.live.populationUnit')"
              :hint="t('world.live.populationHint')"
            />
            <MetricCard
              :label="t('world.live.grainPrice')"
              :unit="t('world.live.grainPriceUnit')"
              :value="macro?.grainPrice != null ? Math.round(macro.grainPrice) : null"
              :hint="
                macro?.marketActivity != null
                  ? t('world.live.marketActivity', { value: Math.round(macro.marketActivity) })
                  : t('world.live.marketActivityUnknown')
              "
            />
            <MetricCard
              :label="t('world.live.grievance')"
              :value="macro?.grievance != null ? Math.round(macro.grievance) : null"
              :hint="macro?.topIssue ? t('world.live.topIssue', { issue: macro.topIssue }) : t('world.live.noIssue')"
            />
            <MetricCard
              :label="t('world.live.seasonHarvest')"
              :value="seasonText"
              :missing="!macro?.season"
              :missing-reason="t('world.live.seasonMissing')"
              :hint="macro?.topFaction ? t('world.live.topFaction', { faction: macro.topFaction }) : ''"
            />
          </div>
        </section>
      </div>
    </div>

    <CausalityDrawer v-model="causalityVisible" :project-id="projectId" :event-id="causalityEventId" />
  </PageShell>
</template>

<script setup>
/**
 * 世界直播页（V2.0 §4.2 P4）。
 *
 * @see docs/设计文档/HolzynActor_界面布局与IA人性化重构_方案_V2.0.md §4.2 P4
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import PageShell from '@/shared/layout/PageShell.vue'
import EmptyState from '@/shared/components/EmptyState.vue'
import MetricCard from '@/shared/components/MetricCard.vue'
import RuntimeStatusPill from '@/shared/components/RuntimeStatusPill.vue'
import { createSubscription } from '@/shared/sse/sseClient'
import {
  engineSecondNow,
  gameSecondNow,
  formatWorldTimeMinute,
  formatWorldDateLabel,
  parseWorldTimeText,
  calendarNameOf
} from '@/shared/worldClock'
import {
  fetchSandboxOverview,
  sandboxStreamUrl,
  sandboxInterveneClock,
  fetchWorldClock,
  fetchMacroState
} from '@/shared/api/home'
import { fetchWorldEvents, fetchEventCausality } from '@/shared/api/world'
import { buildWorldFeed, latestActionByWho, describeEvent } from '@/shared/narrative/worldFeed'
import { toDisplayText } from '@/shared/narrative/displayText'
import CausalityDrawer from '@/features/causality/CausalityDrawer.vue'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const projectId = Number(route.params.id)

/** 实时连接状态（false 时顶部条会明说「未连接」，而不是让用户对着空列表猜） */
const liveConnected = ref(false)
/** 时间控制请求进行中 */
const clockBusy = ref(false)
/** SSE 订阅句柄 */
let sub = null
/** 每秒推进的「当前游戏时刻」（前端按锚点自行推算，不轮询后端） */
let clockTick = null

/** 世界时钟锚点（字段与沙盘页同一份契约） */
const clock = reactive({
  rate: null,
  gameDay: 0,
  paused: null,
  engineGameSecond: null,
  engineRefRealTime: null,
  engineTickGameSeconds: null,
  gameSecond: null,
  refRealTime: null,
  calendarName: ''
})
const liveGameSecond = ref(null)
/** 宏观状态（读失败静默：本页不该因为宏观未初始化而整页报错） */
const macro = ref(null)
/** 此刻动态流（最新在前，上限 200 条） */
const feed = ref([])
/** 因果抽屉（V1.2） */
const causalityVisible = ref(false)
const causalityEventId = ref(null)
/** 实时因果浮层（仅 importance≥3 且带 cause；6 秒自动收起） */
const causeOverlay = ref(null)
let causeTimer = null
let causeSeq = 0
/** 角色状态表（npc:state 事件持续覆盖同一 npcRef） */
const statesMap = reactive({})
/** 角色名 → 最近一次「谁做了什么」（历史行动流回填，状态表里的 actionText 常常是空的） */
const recentActions = ref(new Map())

const FEED_LIMIT = 200
const ACTOR_LIMIT = 10

// ==================== 派生状态 ====================

/**
 * 运行状态（V2.2 收敛「持续运行/模拟状态」重叠）：
 * `paused === null` → 未知（还没拿到时钟事件，如实显示，不假装运行中）；
 * worldRunning=0 → 已停止；运行中且暂停 → 已暂停；否则运行中。
 */
const runStatus = computed(() => {
  if (clock.paused === null || clock.paused === undefined) return 'idle'
  if (clock.worldRunning !== 1) return 'stopped'
  return clock.paused ? 'paused' : 'running'
})
const runStatusLabel = computed(() =>
  runStatus.value === 'idle'
    ? t('world.live.statusConnecting')
    : runStatus.value === 'stopped'
      ? t('world.live.statusStopped')
      : ''
)

/**
 * 世界时间文本（沙盘页同款格式：世界历 0420年05月15日 06时00分）。
 *
 * <p>前面加「现在」：本页同时显示两类时间——胶囊是<b>此刻</b>的推算时钟，事件行是<b>那件事发生</b>
 * 时的时刻。两者都带 HH:mm 却不标语义时，玩家会以为系统有两个时钟在互相打脸（实测「世界历 15:36」
 * 与「15:56」并存）。</p>
 */
const clockText = computed(() => {
  if (liveGameSecond.value == null) return ''
  return t('world.live.now', {
    time: formatWorldTimeMinute(liveGameSecond.value, clock.calendarName)
  })
})
const clockTooltip = computed(() => {
  if (liveGameSecond.value == null) return t('world.live.clockTooltipPending')
  return t('world.live.clockTooltip', { time: clockText.value, rate: clock.rate ?? '—' })
})

/** 季节枚举（后端按 spring/summer/autumn/winter 存）→ 本语言；未知值原样返回，不编造 */
const seasonLabel = (key) =>
  ({
    spring: t('world.live.seasonSpring'),
    summer: t('world.live.seasonSummer'),
    autumn: t('world.live.seasonAutumn'),
    winter: t('world.live.seasonWinter')
  })[key]

/** 季节 · 收成文本（缺一不可，避免出现「— · 」这类半截值） */
const seasonText = computed(() => {
  const s = macro.value?.season
  const h = macro.value?.harvestFactor
  if (!s) return null
  const label = seasonLabel(String(s).toLowerCase()) || s
  return h ? `${label} · ${Number(h).toFixed(2)}` : label
})

/**
 * Current actions: named characters first, then urgency, then name.
 *
 * Identical name and action are merged into one row with a ×N count and a tooltip listing the
 * refs, because sample worlds reuse names and two identical rows read as a duplicate and send the
 * reader back to the roster. The order is stable so an SSE state overwrite does not reshuffle rows.
 */
const actors = computed(() => {
  const byKey = new Map()
  for (const a of Object.values(statesMap)) {
    const name = a.npcName || a.npcRef
    const activity = activityOf(a)
    const key = `${name}|${activity}`
    const hit = byKey.get(key)
    if (hit) {
      hit.count += 1
      hit.refs.push(a.npcRef)
    } else byKey.set(key, { ...a, actionText: activity, count: 1, refs: [a.npcRef] })
  }
  const arr = [...byKey.values()]
  arr.sort((a, b) => {
    const ta = a.npcType === 'common' ? 1 : 0
    const tb = b.npcType === 'common' ? 1 : 0
    if (ta !== tb) return ta - tb
    const ua = Number(a.urgencyLevel || 0)
    const ub = Number(b.urgencyLevel || 0)
    if (ua !== ub) return ub - ua
    return String(a.npcName || a.npcRef).localeCompare(String(b.npcName || b.npcRef), 'zh-Hans-CN')
  })
  return arr.slice(0, ACTOR_LIMIT)
})

/** 场景内角色总数（标签写总数、列表只渲染前 ACTOR_LIMIT 行，避免「10」让人误以为是全部） */
const actorTotal = computed(() => Object.keys(statesMap).length)

/**
 * What a character is doing right now.
 *
 * `actionText` is only filled while moving or speaking, so the column otherwise collapses into
 * one idle label. Priority: state action, then the last action from the stream, then the short
 * state phrase, dropping values that carry no information such as idle.
 */
function activityOf(a) {
  const clean = (v) => (v && !/^空闲$/.test(String(v).trim()) ? String(v).trim() : '')
  const name = String(a.npcName || '').trim()
  const own = clean(a.actionText) || clean(recentActions.value.get(a.npcName)?.text)
  // 行动流里的句子是「谁 + 做了什么」，卡片前面已经单独渲染了名字，这里去掉重复的名字前缀
  const stripped = name && own.startsWith(name) ? own.slice(name.length).trim() : own
  return stripped || clean(a.statusText) || ''
}

// ==================== 数据加载 ====================

function go(path) {
  router.push(`/world/${projectId}${path}`)
}

/** 世界时间锚点 → 前端每秒推算 */
function applyClockPayload(data) {
  if (!data) return
  Object.assign(clock, data)
  const cal = data.calendarName || calendarNameOf(data.gameTimeText)
  if (cal) clock.calendarName = cal
  liveGameSecond.value = calcLiveGameSecond()
}
function calcLiveGameSecond() {
  if (clock.engineGameSecond != null) {
    return engineSecondNow(
      clock.engineGameSecond,
      clock.engineRefRealTime,
      clock.rate,
      clock.paused,
      clock.engineTickGameSeconds
    )
  }
  return gameSecondNow(clock.gameSecond, clock.refRealTime, clock.rate, clock.paused)
}
function startClockTick() {
  stopClockTick()
  clockTick = setInterval(() => {
    liveGameSecond.value = calcLiveGameSecond()
  }, 1000)
}
function stopClockTick() {
  if (clockTick) {
    clearInterval(clockTick)
    clockTick = null
  }
}

/** 角色状态：同一 npcRef 只保留一条（与沙盘页 ensureNpc 的语义一致） */
function applyStates(list) {
  for (const s of list || []) {
    if (!s || !s.npcRef) continue
    statesMap[s.npcRef] = { ...(statesMap[s.npcRef] || {}), ...s }
  }
}

function mkItem(time, badgeKey, text, meta = {}) {
  // Calendar dates move into the group label and the row only shows the time of day.
  const parts = parseWorldTimeText(time)
  return {
    time: parts ? `${parts.hour}:${parts.minute}` : String(time || ''),
    dayLabel: parts ? formatWorldDateLabel(parts) : '',
    fullTime: parts ? String(time || '') : '',
    badgeKey,
    text: humanize(toDisplayText(text).slice(0, 300)),
    eventId: meta.eventId ?? null,
    causeEventId: meta.causeEventId ?? null,
    importance: meta.importance ?? null
  }
}

const feedRows = computed(() => {
  let lastDay = null
  return feed.value.map((it) => {
    const showDay = !!it.dayLabel && it.dayLabel !== lastDay
    if (it.dayLabel) lastDay = it.dayLabel
    return { ...it, showDay }
  })
})

/**
 * 把开发者标识换成人名：后端事件标题里带 `npc:12` 这类内部引用（实测直接上屏成
 * 「npc:1：开始移动（守脉堂正院）」）。能查到名字就换成人名，查不到则保留原文——
 * 宁可露出 ref，也不要显示成「未知角色」把有用信息抹掉。
 */
function humanize(text) {
  if (!text || !text.includes('npc:')) return text
  return text.replace(/npc:(\d+)/g, (whole, id) => statesMap[`npc:${id}`]?.npcName || whole)
}

/** 时间戳 → HH:MM:SS（实时事件没有「世界时间」字段，用本机时钟；历史事件用世界时间） */
function timeOf(v) {
  const d = v instanceof Date ? v : new Date(v)
  if (Number.isNaN(d.getTime())) return '--:--'
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}:${String(d.getSeconds()).padStart(2, '0')}`
}

function badgeLabel(it) {
  return it.badgeKey ? t(it.badgeKey) : it.badge || ''
}

/**
 * 关系事件的正文带内部数值（实测直接上屏成「好感 5→13（累计 Δ8，8 次往来），信任 0→0，状态=陌生」）：
 * 直播是给玩家看的，只留人话部分（关系变化 + 起因），数值留给因果抽屉与调试页。
 */
function readable(text) {
  if (!text) return text
  const cuts = ['好感 ', 'Affection '].map((marker) => text.indexOf(marker)).filter((index) => index >= 0)
  if (!cuts.length) return text
  const cut = Math.min(...cuts)
  const head = text.slice(0, cut).replace(/[；;，,]\s*$/, '')
  const reason = text.match(/(?:起因|Reason|reason)[：:]\s*(.+)$/)
  const merged = [head, reason ? t('narrative.feed.reason', { reason: reason[1] }) : '']
    .filter(Boolean)
    .join(t('narrative.feed.clauseSeparator'))
  return merged || head || text
}

/** 追加一条动态（最新在前；超出上限丢弃最旧的；同一条文案连着来两次只留一条） */
function pushFeed(badgeKey, text, meta = {}) {
  if (!text) return
  const shown = readable(humanize(text))
  const head = feed.value[0]
  if (head && head.badgeKey === badgeKey && head.text === shown) return
  feed.value.unshift(mkItem(timeOf(new Date()), badgeKey, shown, meta))
  if (feed.value.length > FEED_LIMIT) feed.value.length = FEED_LIMIT
  if (Number(meta.importance || 0) >= 3 && meta.causeEventId != null && meta.eventId != null) {
    showCauseOverlay(meta, shown)
  }
}

/**
 * 实时因果浮层：先立即展示（不阻塞事件流），再异步补上父事件标题。
 * 6 秒自动收起；用户点击则打开因果抽屉。
 */
async function showCauseOverlay(meta, text) {
  const token = ++causeSeq
  const eventId = Number(meta.eventId)
  causeOverlay.value = {
    eventId,
    title: meta.title || text,
    causeTitle: t('world.live.causeEarlier'),
    causeEventId: meta.causeEventId
  }
  if (causeTimer) {
    clearTimeout(causeTimer)
    causeTimer = null
  }
  causeTimer = setTimeout(() => {
    if (token === causeSeq) causeOverlay.value = null
  }, 6000)
  try {
    const res = await fetchEventCausality(projectId, eventId, { upDepth: 1, childLimit: 1 })
    if (token !== causeSeq) return
    const ancestors = res?.ancestors || []
    const parent = ancestors[ancestors.length - 1]
    if (parent?.title) {
      causeOverlay.value = { ...causeOverlay.value, causeTitle: parent.title }
    }
  } catch (_) {
    /* 父事件取不到时保留「先前发生的事」，不阻断浮层 */
  }
}

function openCauseDrawer() {
  if (!causeOverlay.value?.eventId) return
  causalityEventId.value = causeOverlay.value.eventId
  causalityVisible.value = true
  causeOverlay.value = null
}

function openFeedItem(it) {
  if (it?.eventId == null) return
  causalityEventId.value = Number(it.eventId)
  causalityVisible.value = true
}

/**
 * Seeds the feed with recent history: the world is paused by default, so SSE alone would leave the
 * panel empty on first visit. Only the five kinds that mean "someone did something" are requested,
 * because 93% of the event table is relation deltas that read as ledger lines.
 */
const FEED_KINDS = ['action', 'move_encounter', 'dialog', 'fact', 'world']

/** npc 引用 → 人名（状态表里没有就返回空串，由叙述层保留原文） */
function resolveNpcName(ref) {
  return statesMap[ref]?.npcName || ''
}

async function loadRecentEvents() {
  try {
    const pages = await Promise.all(
      FEED_KINDS.map((kind) => fetchWorldEvents(projectId, { kind, limit: 40 }).catch(() => []))
    )
    const rows = pages.flatMap((res) => (Array.isArray(res) ? res : res?.records || res?.list || []))
    const opts = { resolveName: resolveNpcName, calendarName: clock.calendarName }
    feed.value = buildWorldFeed(rows, { ...opts, limit: FEED_LIMIT })
    recentActions.value = latestActionByWho(buildWorldFeed(rows, { ...opts, limit: 400 }))
  } catch (_) {
    /* 历史事件拿不到不影响实时流 */
  }
}

// ==================== SSE 分发（13 事件契约，与沙盘页同源） ====================

function handleSseEvent(name, data) {
  if (!data) return
  switch (name) {
    case 'sandbox:init':
      if (data.clock) applyClockPayload(data.clock)
      applyStates(data.states || [])
      break
    case 'npc:state': {
      const cur = statesMap[data.npcRef]
      if (cur) Object.assign(cur, data)
      else if (data.npcRef) statesMap[data.npcRef] = { ...data }
      break
    }
    case 'npc:thought':
      pushFeed(
        'narrative.badge.thought',
        t('narrative.feed.spokenLine', { name: nameOf(data.npcRef), text: data.text || '' })
      )
      break
    case 'npc:talk':
      pushFeed(
        'narrative.badge.talk',
        t('narrative.feed.spokenLine', { name: nameOf(data.npcRef), text: data.text || '' })
      )
      break
    case 'npc:encounter':
      pushFeed('narrative.badge.encounter', data.greet || data.message || '')
      break
    case 'npc:walking':
      pushFeed(
        'narrative.badge.walking',
        t('narrative.feed.walkingTo', {
          name: data.npcName || nameOf(data.npcRef),
          target: data.targetLocationName || t('narrative.feed.somewhere')
        })
      )
      break
    case 'npc:arrived':
      pushFeed(
        'narrative.badge.arrived',
        data.locationName
          ? t('narrative.feed.arrivedAt', { name: nameOf(data.npcRef), place: data.locationName })
          : t('narrative.feed.arrived', { name: nameOf(data.npcRef) })
      )
      break
    case 'npc:join':
      if (data.npcRef)
        statesMap[data.npcRef] = {
          ...(statesMap[data.npcRef] || {}),
          npcRef: data.npcRef,
          npcName: data.name,
          npcType: data.npcType
        }
      pushFeed('narrative.badge.join', t('narrative.feed.enteredScene', { name: data.name || data.npcRef }))
      break
    case 'npc:leave':
      delete statesMap[data.npcRef]
      pushFeed('narrative.badge.leave', t('narrative.feed.leftScene', { name: data.name || data.npcRef }))
      break
    case 'scene:event': {
      // 与历史事件同一口径：关系数值/传播过程不进用户视野，只留「有人做了什么」
      const described = describeEvent(data, { resolveName: resolveNpcName })
      if (described) {
        pushFeed(described.badgeKey, described.text, {
          eventId: data.id ?? data.eventId,
          causeEventId: data.causeEventId,
          importance: data.importance,
          title: data.title
        })
      }
      break
    }
    case 'clock': {
      const was = clock.paused
      applyClockPayload(data)
      if (was !== data.paused) {
        pushFeed(
          'narrative.badge.clock',
          data.paused ? t('narrative.feed.worldPaused') : t('narrative.feed.worldContinued')
        )
      }
      break
    }
    case 'weather':
      pushFeed(
        'narrative.badge.weather',
        data.message || t('narrative.feed.weatherChanged', { condition: data.condition || '' })
      )
      break
    default:
      break
  }
}

/** npcRef → 可读名字（状态表里没有时回落到 ref 本身，绝不显示 undefined） */
function nameOf(ref) {
  if (!ref) return t('narrative.feed.unknownCharacter')
  return statesMap[ref]?.npcName || ref
}

// ==================== 时间控制（唯一两处，语义已在按钮 tooltip 说明） ====================

/**
 * 主按钮（V2.2 统一语义，与设置页「世界时钟」/ 世界地图顶栏同源）：
 * 已停止 → 开启世界运行（worldRunning=1 且恢复暂停）；已暂停 → 开始推进（恢复）；运行中 → 暂停。
 */
async function toggleRun() {
  if (runStatus.value === 'idle') {
    ElMessage.info(t('world.live.message.connecting'))
    return
  }
  clockBusy.value = true
  try {
    if (runStatus.value === 'stopped') {
      await sandboxInterveneClock(projectId, { worldRunning: 1, paused: false })
      ElMessage.success(t('world.live.message.runStarted'))
    } else if (runStatus.value === 'paused') {
      await sandboxInterveneClock(projectId, { paused: false })
      ElMessage.success(t('world.live.message.resumed'))
    } else {
      await sandboxInterveneClock(projectId, { paused: true })
      ElMessage.success(t('world.live.message.paused'))
    }
    await refreshClock()
  } catch (e) {
    ElMessage.error(t('world.live.message.clockFailed', { message: e?.message || t('common.text.unknownError') }))
  } finally {
    clockBusy.value = false
  }
}

/** 次按钮：只推进一轮（单步），与「开始推进」的持续运行不同 */
async function advanceOne() {
  clockBusy.value = true
  try {
    await sandboxInterveneClock(projectId, { advance: true })
    await refreshClock()
  } catch (e) {
    ElMessage.error(t('world.live.message.advanceFailed', { message: e?.message || t('common.text.unknownError') }))
  } finally {
    clockBusy.value = false
  }
}

async function refreshClock() {
  try {
    applyClockPayload(await fetchWorldClock(projectId))
  } catch (_) {
    /* 静默：SSE 会补正 */
  }
}

// ==================== 生命周期 ====================

async function loadSnapshot() {
  try {
    applyStates((await fetchSandboxOverview(projectId))?.states || [])
  } catch (_) {
    /* 静默 */
  }
  try {
    macro.value = await fetchMacroState(projectId)
  } catch (_) {
    macro.value = null
  }
  await Promise.all([refreshClock(), loadRecentEvents()])
}

function connectStream() {
  try {
    sub = createSubscription({
      url: sandboxStreamUrl(projectId),
      events: [
        'sandbox:init',
        'npc:walking',
        'npc:arrived',
        'npc:state',
        'npc:thought',
        'npc:talk',
        'npc:join',
        'npc:leave',
        'scene:event',
        'clock',
        'weather',
        'npc:encounter'
      ],
      heartbeatTimeoutMs: 45000,
      onConnected: () => {
        liveConnected.value = true
      },
      onEvent: handleSseEvent,
      onError: () => {
        liveConnected.value = false
      },
      onGiveUp: () => {
        liveConnected.value = false
        ElMessage.warning(t('world.live.message.streamGaveUp'))
      }
    })
  } catch (_) {
    /* 连接失败静默；顶部状态条已经说明 */
  }
}

onMounted(async () => {
  await loadSnapshot()
  startClockTick()
  connectStream()
})

// 项目切换（顶栏项目切换器会复用同一路由）时必须重建订阅，否则会继续显示旧项目的事件
watch(
  () => route.params.id,
  async (id) => {
    if (!id) return
    sub?.close?.()
    sub = null
    Object.keys(statesMap).forEach((k) => delete statesMap[k])
    feed.value = []
    causeOverlay.value = null
    causalityVisible.value = false
    clock.paused = null
    macro.value = null
    liveConnected.value = false
    await loadSnapshot()
    connectStream()
  }
)

onBeforeUnmount(() => {
  sub?.close?.()
  sub = null
  stopClockTick()
  if (causeTimer) {
    clearTimeout(causeTimer)
    causeTimer = null
  }
})
</script>

<style scoped>
/* ===== 顶部状态条：一行，永不折行（窄屏靠省略号让位，不换行） ===== */
.wl-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
}
.wl-live {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  color: var(--state-success, #22c55e);
  font-weight: 600;
}
.wl-live.is-off {
  color: var(--state-warn, #f59e0b);
}
.wl-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: currentColor;
}
.wl-bar-sep {
  width: 1px;
  height: 14px;
  background: var(--border-l2);
  flex-shrink: 0;
}
.wl-bar-item {
  flex-shrink: 0;
}
.wl-bar-spacer {
  flex: 1;
  min-width: 8px;
}
.wl-muted {
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Phone portrait: the bar opts every item out of shrinking, so the trailing hint ran past the
   clipped edge instead of ellipsising. On this tier the items may shrink and the ellipsis works. */
html[data-viewport='phone'] .wl-bar-item {
  flex-shrink: 1;
  min-width: 0;
}
html[data-viewport='phone'] .wl-bar {
  gap: 8px;
  padding: 8px 10px;
}

/* ===== 实时因果浮层（V1.2）：只对 importance≥3 且带 cause 的实时事件出现 ===== */
.wl-cause {
  position: fixed;
  right: 24px;
  bottom: 96px;
  z-index: var(--z-toast);
  width: min(360px, calc(100vw - 48px));
  padding: 14px 16px 12px;
  background: var(--bg-layer-1, #fff);
  border: 1px solid var(--border-l1, #e5e7eb);
  border-left: 3px solid var(--color-primary, #2563eb);
  border-radius: var(--radius-md);
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.14);
  cursor: pointer;
  text-align: left;
}
.wl-cause:hover {
  border-color: var(--color-primary, #2563eb);
}
.wl-cause-close {
  position: absolute;
  top: 4px;
  right: 6px;
  border: 0;
  background: transparent;
  color: var(--text-tertiary, #9ca3af);
  font-size: var(--fs-subtitle);
  line-height: 1;
  cursor: pointer;
  padding: 4px;
}
.wl-cause-kicker {
  font-size: var(--fs-caption);
  letter-spacing: 0.14em;
  color: var(--color-primary, #2563eb);
  font-weight: 700;
}
.wl-cause-title {
  margin-top: 5px;
  font-size: var(--fs-body-sm);
  line-height: 1.5;
  font-weight: 650;
  color: var(--text-primary, #111827);
}
.wl-cause-cause {
  margin-top: 4px;
  font-size: var(--fs-meta);
  line-height: 1.55;
  color: var(--text-secondary, #6b7280);
}
.wl-cause-action {
  margin-top: 8px;
  font-size: var(--fs-caption);
  color: var(--color-primary, #2563eb);
  font-weight: 600;
}
.wl-cause-enter-active,
.wl-cause-leave-active {
  transition:
    opacity var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
}
.wl-cause-enter-from,
.wl-cause-leave-to {
  opacity: 0;
  transform: translateY(6px);
}

/* ===== 两栏栅格：左宽右窄；1024 档以下由外壳进入 medium，本页随之收成单栏 =====
 重构：两栏改为**吃满页头之后的剩余高度**（原先卡片各自 max-height:62vh/34vh，
   1440×960 下右栏「角色当前行动」列表被切在半行上，页面底部还空着 100px 背景）。
   现在整页不滚动，事件流与角色列表各自在卡片内滚动。 */
.wl-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(340px, 1fr);
  grid-template-rows: minmax(0, 1fr);
  gap: var(--content-gap, 16px);
  align-items: stretch;
  flex: 1 1 auto;
  min-height: 0;
}
.wl-side {
  display: flex;
  flex-direction: column;
  gap: var(--content-gap, 16px);
  min-width: 0;
  min-height: 0;
}
/* 右栏：角色卡吃满剩余，宏观快照按内容高度贴在底部 */
.wl-side > .wl-card:first-child {
  flex: 1 1 auto;
  min-height: 0;
}
.wl-side > .wl-card:last-child {
  flex: 0 0 auto;
}

/* ===== 卡片 ===== */
.wl-card {
  display: flex;
  flex-direction: column;
  background: var(--surface-content, var(--bg-layer-1));
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  padding: 12px 14px;
  min-width: 0;
  min-height: 0;
}
.wl-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.wl-card-title {
  margin: 0;
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.wl-card-spacer {
  flex: 1;
}

/* ===== 动态流：卡片内的长列表，卡片多高它就多高（不再用 62vh 硬顶） ===== */
.wl-feed-card {
  flex: 1 1 auto;
  min-height: 0;
}
.wl-feed {
  list-style: none;
  margin: 0;
  padding: 0;
  flex: 1 1 auto;
  overflow-y: auto;
  min-height: 0;
}
.wl-feed-item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 6px 2px;
  border-bottom: 1px dashed var(--border-l1);
  font-size: var(--fs-body);
  line-height: 1.6;
}
.wl-feed-item:last-child {
  border-bottom: none;
}
.wl-feed-item.is-clickable {
  cursor: pointer;
}
.wl-feed-item.is-clickable:hover {
  background: var(--bg-hover);
}
/* 世界日期分组标题：同一世界日只出现一次，避免 30 行重复同一串长日期 */
.wl-feed-day {
  flex-shrink: 0;
  color: var(--text-placeholder);
  font-size: var(--fs-meta);
  font-weight: 600;
  white-space: nowrap;
}
.wl-feed-time {
  flex-shrink: 0;
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
  font-size: var(--fs-meta);
  white-space: nowrap;
}
.wl-feed-badge {
  flex-shrink: 0;
}
.wl-feed-text {
  color: var(--text-regular);
  min-width: 0;
  word-break: break-word;
}

/* ===== 角色当前行动 ===== */
.wl-actors {
  list-style: none;
  margin: 0;
  padding: 0;
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}
.wl-actor {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 6px 2px;
  cursor: pointer;
  border-bottom: 1px dashed var(--border-l1);
  font-size: var(--fs-body);
}
.wl-actor:last-child {
  border-bottom: none;
}
.wl-actor:hover .wl-actor-name {
  color: var(--accent-text);
}
.wl-actor-name {
  flex-shrink: 0;
  font-weight: 600;
  color: var(--text-primary);
}
/* 同名同状态合并标记：弱化但可见，鼠标悬停给出 ref 列表 */
.wl-actor-dup {
  flex-shrink: 0;
  font-size: var(--fs-meta);
  font-weight: 600;
  padding: 0 5px;
  border-radius: var(--radius-pill);
  color: var(--text-tertiary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
}
.wl-actor-action {
  color: var(--text-secondary);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ===== 宏观快照：一卡一数（复用 MetricCard，2×2） ===== */
.wl-metrics {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

/* 1024 档以下：单栏（与外壳 shellMode 的降级方向一致）——此时高度交回页面滚动 */
@media (max-width: 1024px) {
  .wl-grid {
    grid-template-columns: 1fr;
    grid-template-rows: none;
    flex: 0 0 auto;
    align-items: start;
  }
  .wl-side {
    flex: 0 0 auto;
  }
  .wl-feed-card {
    flex: 0 0 auto;
  }
  .wl-feed {
    overflow: visible;
  }
  .wl-actors {
    overflow: visible;
  }
}
</style>
