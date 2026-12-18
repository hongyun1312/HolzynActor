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
  <div class="timeline-view">
    <!-- 统一页头：标题 + 说明 + 页面级操作（新增事件 / AI 识别） -->
    <PageHeader :title="t('nav.item.timeline.name')" :desc="t('nav.item.timeline.desc')">
      <template #actions>
        <el-button size="small" type="warning" plain :loading="aiGenerating" @click="doAiGenerate">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('world.timeline.aiDetect') }}
        </el-button>
        <el-button size="small" type="primary" @click="openAddEvent">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('world.timeline.addEvent') }}
        </el-button>
      </template>
    </PageHeader>

    <!-- 工具栏：精度切换 + 类型筛选 + 当前游戏时间 -->
    <div class="tl-toolbar">
      <div class="toolbar-left">
        <el-segmented v-model="precision" :options="precisionOptions" size="small" />
        <el-segmented v-model="groupMode" :options="groupOptions" size="small" />
        <el-checkbox-group v-model="typeFilter" class="type-filter" @change="reload">
          <el-checkbox-button value="event">{{ t('world.timeline.filterEvent') }}</el-checkbox-button>
          <el-checkbox-button value="action">{{ t('world.timeline.filterAction') }}</el-checkbox-button>
          <el-checkbox-button value="memory">{{ t('world.timeline.filterMemory') }}</el-checkbox-button>
        </el-checkbox-group>
      </div>
      <div class="toolbar-right">
        <el-tag v-if="clock" size="small" type="danger" effect="light" class="now-tag"
          >▬ {{ t('world.timeline.now') }} · {{ nowText }}</el-tag
        >
      </div>
    </div>

    <!-- 主体 · 竖轴时间线（新→旧，滚到底自动续加载下一批） -->
    <div ref="bodyRef" class="tl-body" v-loading="loading">
      <div v-if="!loading && nodes.length === 0" class="tl-empty">
        <EmptyState
          size="page"
          icon="ic_public_clock"
          :title="t('world.timeline.emptyTitle')"
          :desc="t('world.timeline.emptyDesc')"
          :points="[t('world.timeline.emptyPoint1'), t('world.timeline.emptyPoint2'), t('world.timeline.emptyPoint3')]"
        />
      </div>
      <div v-else class="tl-axis-wrap">
        <!-- 竖轴 -->
        <div class="tl-axis">
          <!-- 横红线：标记当前项目所处时间段（来自世界时钟）。放在轴顶部 = 「最新的在最近处」 -->
          <div class="tl-now-line">
            <span class="tl-now-label">{{ t('world.timeline.now') }} · {{ nowText }}</span>
          </div>
          <!-- 分组刻度标签（按精度切换：年/月/日）+ 节点卡片（新→旧） -->
          <div v-for="(grp, gi) in groups" :key="gi" class="tl-group">
            <div class="tl-group-label">
              {{ grp.label }}
              <span v-if="grp.hint" class="tl-group-hint">{{ grp.hint }}</span>
            </div>
            <div v-for="n in grp.items" :key="n.key" class="tl-node" :class="`kind-${n.kind}`" @click="selectNode(n)">
              <div class="tl-card">
                <div class="tl-card-head">
                  <el-tag size="small" :type="nodeTagType(n.kind)" effect="plain">{{ nodeKindLabel(n.kind) }}</el-tag>
                  <el-tag
                    v-if="n.source && sourceLabel(n.source) && sourceLabel(n.source) !== nodeKindLabel(n.kind)"
                    size="small"
                    type="info"
                    effect="plain"
                    class="src-tag"
                    >{{ sourceLabel(n.source) }}</el-tag
                  >
                  <span class="tl-card-time" :title="n.gameTime || ''">{{
                    n.gameTime ? compactGameTime(n.gameTime) : fmtTime(n.time)
                  }}</span>
                </div>
                <div class="tl-card-title">{{ headTitle(n) }}</div>
                <div v-if="displayText(n)" class="tl-card-text">{{ displayText(n) }}</div>
              </div>
            </div>
          </div>
        </div>
        <!-- 续加载进度 / 到底提示（同时是 IntersectionObserver 的观测哨兵） -->
        <div ref="sentinelRef" class="tl-foot">
          <span class="tl-count">{{ t('world.timeline.shown', { shown: nodes.length, total }) }}</span>
          <el-button v-if="hasMore" size="small" plain :loading="loadingMore" @click="loadMore">
            {{ loadingMore ? t('world.timeline.loadingMore') : t('world.timeline.loadMore') }}
          </el-button>
          <span v-else-if="nodes.length > 0" class="tl-end">{{ t('world.timeline.earliest') }}</span>
        </div>
      </div>
    </div>

    <!-- 事件详情抽屉 -->
    <el-drawer v-model="detailDrawer" :title="selected?.title || t('world.timeline.detailTitle')" size="420px">
      <template v-if="selected">
        <div class="dt-grid">
          <div class="dt-item">
            <span class="k">{{ t('world.timeline.fieldType') }}</span><span class="v"
              ><el-tag size="small" :type="nodeTagType(selected.kind)" effect="plain">{{
                nodeKindLabel(selected.kind)
              }}</el-tag></span
            >
          </div>
          <div class="dt-item">
            <span class="k">{{ t('world.timeline.fieldWorldTime') }}</span><span class="v">{{
              selected.gameTime || '—'
            }}</span>
          </div>
          <div class="dt-item">
            <span class="k">{{ t('world.timeline.fieldRealTime') }}</span><span class="v">{{
              fmtTime(selected.time)
            }}</span>
          </div>
          <div class="dt-item">
            <span class="k">{{ t('world.timeline.fieldCharacter') }}</span><span class="v">{{
              selected.characterName || t('world.timeline.worldFallback')
            }}</span>
          </div>
          <div class="dt-item">
            <span class="k">{{ t('world.timeline.fieldSource') }}</span><span class="v">{{
              selected.source ? sourceLabel(selected.source) : '—'
            }}</span>
          </div>
        </div>
        <div class="dt-content">{{ displayText(selected) }}</div>
      </template>
    </el-drawer>

    <!-- 事件对话框（手动持久化；AI 识别走上方按钮） -->
    <el-dialog v-model="addDialog.visible" :title="t('world.timeline.addEventTitle')" width="520px">
      <el-form label-width="80px">
        <el-form-item :label="t('world.timeline.fieldTitle')">
          <el-input v-model="addDialog.title" :placeholder="t('world.timeline.titlePlaceholder')" maxlength="100" />
        </el-form-item>
        <el-form-item :label="t('world.timeline.fieldContent')" required>
          <el-input
            v-model="addDialog.content"
            type="textarea"
            :rows="4"
            :placeholder="t('world.timeline.contentPlaceholder')"
            maxlength="2000"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addDialog.visible = false">{{ t('world.timeline.cancel') }}</el-button>
        <el-button type="primary" :loading="addDialog.loading" @click="doAddEvent">{{
          t('world.timeline.confirmAdd')
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Timeline: the project chronicle on a vertical axis of game time.
 *
 * Toolbar (precision, type filter, manual entry, AI detection), grouped axis with node cards and
 * a now marker, and a detail drawer. Data comes from /api/worlds/{id}/timeline; the world-events
 * SSE stream reloads the axis whenever an event lands.
 */
import { ref, reactive, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import {
  fetchProjectTimeline,
  createProjectEvent,
  aiGenerateProjectEvent,
  fetchWorldClock,
  fetchNarrativeThreads,
  worldEventsStreamUrl
} from '@/shared/api'
import { stripInternal, clipSentence } from '@/shared/narrative/worldFeed'
import { parseWorldTimeText } from '@/shared/worldClock'
import { createSubscription, SSE_EVENTS } from '@/shared/sse/sseClient'
import PageHeader from '@/shared/layout/PageHeader.vue'
// V2.0 批次二：空态统一走 EmptyState
import EmptyState from '@/shared/components/EmptyState.vue'

const route = useRoute()
const projectId = Number(route.params.id)
const { t } = useI18n()

// ===== 工具栏 =====
const precisionOptions = computed(() => [
  { label: t('world.timeline.precisionYear'), value: 'year' },
  { label: t('world.timeline.precisionMonth'), value: 'month' },
  { label: t('world.timeline.precisionDay'), value: 'day' }
])
const precision = ref('month')
const typeFilter = ref(['event', 'action', 'memory'])

/** Axis grouping: by the calendar, or by the narrative line each event belongs to. */
const groupOptions = computed(() => [
  { label: t('world.timeline.groupTime'), value: 'time' },
  { label: t('world.timeline.groupThread'), value: 'thread' }
])
const groupMode = ref(route.query.group === 'thread' ? 'thread' : 'time')
/** Lines of the project, loaded lazily on the first switch to thread grouping. */
const narrativeThreads = ref([])

// Data
/**
 * Batch size for the first page and for continuation. 100 rather than 25: it covers recent
 * history without endless scrolling and stays inside the first-render budget. Kept aligned with
 * `TimelineService.PAGE_DEFAULT_LIMIT`, or the two disagree about how much "100" is.
 */
const PAGE_SIZE = 100

/** 单次请求条数上限（后端 clampLimit 的上限 500；续加载按批取，不用一次要全量） */
const MAX_LIMIT = 500

/** 已加载的节点（累积；不是「本批」） */
const nodes = ref([])
/** 过滤后的总条数（后端返回，不是已加载条数） */
const total = ref(0)
/** 是否还有更早的节点可续加载 */
const hasMore = ref(false)
/** 首屏/重新加载中 */
const loading = ref(false)
/** 续加载中（防止滚动抖动触发并发请求） */
const loadingMore = ref(false)
const clock = ref(null)
const aiGenerating = ref(false)
const selected = ref(null)
const detailDrawer = ref(false)
/** 滚动容器（IntersectionObserver 的 root） */
const bodyRef = ref(null)
/** 续加载哨兵（滚到它附近就自动拉下一批） */
const sentinelRef = ref(null)

// ===== 新增事件 =====
const addDialog = reactive({ visible: false, loading: false, title: '', content: '' })

/**
 * 类型文案（多类节点——event/manual/evolution/system + action/crowd/world； 增 roleplay；
 * /：world_frame=世界帧事件[每日帧宏观事件/扩散到达/演化归档统一类别]；
 * crowd/common 同义（新写入 common，历史 crowd 兼容），都按「居民活动」渲染）
 */
function nodeKindLabel(kind) {
  return (
    {
      event: t('world.timeline.label.worldEvent'),
      manual: t('world.timeline.label.manualEvent'),
      evolution: t('world.timeline.label.evolution'),
      system: t('world.timeline.label.system'),
      action: t('world.timeline.label.characterAction'),
      crowd: t('world.timeline.label.crowdActivity'),
      common: t('world.timeline.label.crowdActivity'),
      world: t('world.timeline.label.worldEvent'),
      memory: t('world.timeline.label.memoryMilestone'),
      roleplay: t('world.timeline.label.npcConversation'),
      world_frame: t('world.timeline.label.worldFrame'),
      dialog: t('world.timeline.label.dialog'),
      fact: t('world.timeline.label.agreement'),
      move_encounter: t('world.timeline.label.encounter'),
      macro: t('world.timeline.label.worldAffair'),
      // Events the narrative director publishes: one per game day, plus the climax written when
      // a line is paid off.
      narrative: t('world.timeline.label.storyBeat'),
      narrative_climax: t('world.timeline.label.climax'),
      // 行动节点的触发源是引擎内部概念（执行/刺激/刺激恢复），对读者都只是「角色行动」
      execution: t('world.timeline.label.characterAction'),
      stimulus: t('world.timeline.label.characterAction'),
      stimulus_resume: t('world.timeline.label.characterAction'),
      scheduled: t('world.timeline.label.characterAction'),
      after_dialog: t('world.timeline.label.characterAction')
    }[kind] || t('world.timeline.label.worldActivity')
  )
}
function nodeTagType(kind) {
  return (
    {
      event: 'warning',
      manual: 'info',
      evolution: 'danger',
      system: 'info',
      action: 'primary',
      crowd: 'success',
      common: 'success',
      world: 'warning',
      memory: 'success',
      roleplay: 'primary',
      world_frame: 'warning',
      narrative: 'primary',
      narrative_climax: 'danger'
    }[kind] || 'info'
  )
}

/** 来源文案（未知来源返回空串：英文枚举不上屏） */
function sourceLabel(s) {
  return (
    {
      manual: t('world.timeline.label.manual'),
      ai: t('world.timeline.label.ai'),
      simulation: t('world.timeline.label.simulation'),
      evolution: t('world.timeline.label.evolution'),
      dialog: t('world.timeline.label.dialog'),
      // 行动的来源枚举与节点类别同名，映射成同一个中文标签，卡片上就不会出现
      // 「角色行动 + 行动」两枚含义重复的标签（改前每张行动卡都带着）
      action: t('world.timeline.label.characterAction'),
      crowd: t('world.timeline.label.crowdActivity'),
      common: t('world.timeline.label.crowdActivity'),
      roleplay: t('world.timeline.label.npcShort'),
      director: t('world.timeline.label.director')
    }[s] || ''
  )
}

/** 时间格式化 */
function fmtTime(t) {
  if (!t) return ''
  return String(t).slice(0, 16).replace('T', ' ')
}

/**
 * Short world time: the calendar prefix is dropped on cards (the full text stays in the tooltip
 * and the drawer) and the shape follows the locale.
 */
function compactGameTime(text) {
  const parts = parseWorldTimeText(text)
  return parts
    ? t('world.timeline.dateTime', {
        month: parts.month,
        day: parts.day,
        hour: parts.hour,
        minute: parts.minute
      })
    : String(text || '')
}

/**
 * 「现在」的短文案：改前工具栏与轴顶都整串显示「云岚纪·窄屏验收 1050年03月12日 08时30分07秒」，
 * 世界名在顶栏已经有了、秒位也没有读者，一行红标签被撑到 330px。统一走短口径。
 */
const nowText = computed(() => {
  const c = clock.value
  if (!c) return '—'
  const raw = String(c.gameTimeText || '')
  const compact = compactGameTime(raw)
  if (compact && compact !== raw) return compact
  return raw || t('world.timeline.dayPeriod', { day: c.day || 1, period: c.periodText || '' })
})

/**
 * Display title of a node: the engine prefixes action titles with internal refs such as
 * `npc:10：`, and showing those puts ids on screen, so only the readable half is kept.
 */
function headTitle(n) {
  const raw = stripInternal(n?.title || '')
  const cleaned = raw.replace(/^(?:npc|char|character|crowd|common)[:：]\s*\d+\s*[：:]\s*/i, '')
  return cleaned || raw
}

/**
 * Display body of a node: a group conversation arrives as a transcript, which reads as a wall of
 * text on the chronicle, so it is compressed to one line; other kinds are clipped at 80 chars.
 */
function displayText(n) {
  const raw = stripInternal(n?.text || '')
  if (!raw) return ''
  // 标题已经把这句话说完（「盐花：回棚屋拿块咸菜配粥吃…」+ 同一句正文）时不再重复渲染
  const title = stripInternal(n?.title || '').replace(/^[^：:]{1,14}[：:]/, '')
  if (title && raw.startsWith(title.slice(0, 12))) return ''
  if (/^第\s*\d+\s*轮[：:]/.test(raw) || /交谈[；;]/.test(raw.slice(0, 40))) {
    const place = /在\s*([^；;，。]{1,20}?)\s*交谈/.exec(raw)?.[1]
    return place ? t('narrative.feed.groupTalkAt', { place }) : t('narrative.feed.groupTalk')
  }
  return clipSentence(raw, 80)
}

/**
 * 节点排序比较器（新→旧），与后端聚合排序完全同源。
 *
 * <p>后端优先 game_hour（世界时钟刻度），没有才用真实时间兜底；前端续加载时把每批拼起来后
 * 仍要按同一口径排，否则「第 2 批」会插到第 1 批中间（旧实现按 time 升序重排就踩过这个坑）。</p>
 */
function compareNodeDesc(a, b) {
  const ga = a?.gameHour
  const gb = b?.gameHour
  if (ga != null && gb != null && Number(ga) !== Number(gb)) return Number(gb) - Number(ga)
  return String(b?.time || '').localeCompare(String(a?.time || ''))
}

/**
 * Nodes to render: newest first, minus the rows that carry no reader value.
 *
 * Relation deltas are an internal ledger (`affinity 100 -> 100, delta 0`), roleplay rows are a
 * second snapshot of the same dialog, and an action that was interrupted and replanned lands
 * three or four identical rows — one per engine phase. Only the last of those is a story.
 */
const orderedNodes = computed(() => {
  const ACTION_KINDS = new Set(['action', 'execution', 'stimulus', 'stimulus_resume', 'scheduled', 'after_dialog'])
  const seen = new Set()
  return [...nodes.value].sort(compareNodeDesc).filter((n) => {
    if (n.kind === 'relation' || n.kind === 'roleplay') return false
    if (!ACTION_KINDS.has(n.kind)) return true
    const key = `${n.characterName || n.characterId || ''}|${n.gameHour ?? ''}|${String(n.title || n.text || '').slice(0, 24)}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
})

/** Thread owning a node: the event the director published for a beat, or one beat evidence row. */
const threadByEventId = computed(() => {
  const map = new Map()
  for (const thread of narrativeThreads.value) {
    for (const beat of thread.beats || []) {
      if (beat.eventId != null) map.set(Number(beat.eventId), thread)
      for (const id of beat.evidenceEventIds || []) map.set(Number(id), thread)
    }
  }
  return map
})

/**
 * Axis groups under the current mode.
 *
 * Time mode cuts by year / month / day and keeps the chronological order. Thread mode walks the
 * lines in salience order so the day's main line leads, and parks everything the director never
 * attached to a line at the end: those rows are real, they just are not part of a story yet.
 */
const groups = computed(() => {
  const ordered = orderedNodes.value
  if (groupMode.value !== 'thread') {
    const out = []
    let cur = null
    for (const n of ordered) {
      const label = groupKeyOf(n)
      if (!cur || cur.label !== label) {
        cur = { label, hint: '', items: [] }
        out.push(cur)
      }
      cur.items.push(n)
    }
    return out
  }
  const buckets = new Map()
  const loose = []
  for (const n of ordered) {
    const eventId = eventIdOf(n)
    const thread = eventId == null ? null : threadByEventId.value.get(eventId)
    if (!thread) {
      loose.push(n)
      continue
    }
    const bucket = buckets.get(thread.id)
    if (bucket) bucket.items.push(n)
    else buckets.set(thread.id, { label: thread.title, hint: '', items: [n] })
  }
  const out = []
  for (const thread of narrativeThreads.value) {
    const bucket = buckets.get(thread.id)
    if (!bucket) continue
    bucket.hint = t('world.timeline.threadCount', {
      status: threadStatusText(thread.status),
      count: bucket.items.length
    })
    out.push(bucket)
  }
  if (loose.length) {
    out.push({
      label: t('world.timeline.looseLabel'),
      hint: t('world.timeline.looseHint', { count: loose.length }),
      items: loose
    })
  }
  return out
})

/** Actor event id behind a timeline node key (`event-123`), null for every other node kind. */
function eventIdOf(n) {
  const m = /^event-(\d+)$/.exec(String(n?.key || ''))
  return m ? Number(m[1]) : null
}

/** Thread status as a word a reader can use. */
function threadStatusText(status) {
  const key = {
    open: 'open',
    escalating: 'escalating',
    turning: 'turning',
    closed: 'closed',
    stalled: 'stalled',
    archived: 'archived'
  }[status]
  return key ? t(`world.timeline.threadStatus.${key}`) : t('world.timeline.threadStatus.fallback')
}

/** Load the lines once; a failed load keeps the switch usable and retries on the next toggle. */
async function loadNarrativeThreads() {
  if (narrativeThreads.value.length) return
  try {
    narrativeThreads.value = (await fetchNarrativeThreads(projectId)) || []
  } catch (_) {
    narrativeThreads.value = []
  }
}

watch(
  groupMode,
  (mode) => {
    if (mode === 'thread') loadNarrativeThreads()
  },
  { immediate: true }
)

/** 世界时间里的年月日（「… 1050年03月13日 17时39分」→ 1050/03/13）；没有世界时间的节点返回 null */
function gameParts(n) {
  const parts = parseWorldTimeText(n?.gameTime)
  return parts ? { y: parts.year, m: parts.month, d: parts.day } : null
}

/**
 * 分组标签（年/月/日三级精度）。
 *
 * <p>改前按 `n.time`（现实时间）切片，编年史的分组刻度显示成「2026-11」——读者看到的
 * 是现实月份，跟世界里的年月日对不上。有世界时间就按世界时间切，没有（早期节点）才退回现实时间。</p>
 */
function groupKeyOf(n) {
  const p = gameParts(n)
  if (!p) return groupLabel(n.time)
  if (precision.value === 'year') return t('world.timeline.group.year', { year: p.y })
  if (precision.value === 'day') return t('world.timeline.group.day', { month: p.m, day: p.d })
  return t('world.timeline.group.month', { year: p.y, month: p.m })
}

/** 按精度计算分组标签（现实时间兜底） */
function groupLabel(value) {
  const s = String(value || '')
  const unknown = t('common.text.unknown')
  if (precision.value === 'year') return s.slice(0, 4) || unknown
  if (precision.value === 'day') return s.slice(0, 10) || unknown
  return s.slice(0, 7) || unknown
}

/** 组装请求参数（类型筛选） */
function buildParams(offset, limit) {
  const params = { limit, offset }
  if (typeFilter.value.length > 0) params.types = typeFilter.value.join(',')
  return params
}

/**
 * 取一批节点（统一解包「分页信封」与旧版裸数组）。
 *
 * @param {number} offset 起始偏移
 * @param {number} limit 条数
 * @returns {Promise<{nodes: Array, total: number, hasMore: boolean}>}
 */
async function fetchPage(offset, limit) {
  const resp = await fetchProjectTimeline(projectId, buildParams(offset, limit))
  // 兼容两种响应：新版 {nodes,total,limit,offset,hasMore} 与旧版裸数组
  if (Array.isArray(resp)) {
    return { nodes: resp, total: offset + resp.length, hasMore: false }
  }
  const list = Array.isArray(resp?.nodes) ? resp.nodes : []
  return {
    nodes: list,
    total: Number.isFinite(resp?.total) ? resp.total : offset + list.length,
    hasMore: resp?.hasMore === true
  }
}

/**
 * 首屏/重新加载（重置为最新一批）。
 *
 * @param {{ append?: boolean }} opts append=true 表示续加载（不重置）
 */
async function load(opts = {}) {
  const append = opts.append === true
  if (append && (loadingMore.value || loading.value || !hasMore.value)) return
  if (append) loadingMore.value = true
  else loading.value = true
  try {
    const offset = append ? nodes.value.length : 0
    const page = await fetchPage(offset, PAGE_SIZE)
    if (append) {
      // 世界事件可能在两次请求之间插入顶部，导致 offset 边界重复——按 key 去重（幂等）
      const seen = new Set(nodes.value.map((n) => n.key))
      nodes.value = nodes.value.concat(page.nodes.filter((n) => !seen.has(n.key)))
    } else {
      nodes.value = page.nodes
    }
    total.value = page.total
    hasMore.value = page.hasMore
  } catch (e) {
    if (!append) ElMessage.error(e.message || t('world.timeline.message.loadFailed'))
  } finally {
    if (append) loadingMore.value = false
    else loading.value = false
    await nextTick()
    ensureObserver()
  }
}

/** 重新加载首屏（类型筛选变化时） */
function reload() {
  return load()
}

/** 续加载下一批（滚到底自动触发，也可点「加载更多」） */
function loadMore() {
  return load({ append: true })
}

/**
 * 世界有新事件时同步顶部节点，但不把用户已经翻出来的历史丢掉。
 *
 * <p>旧实现收到 SSE 直接 `load()` 重置成一批：用户翻到第 5 批时来一条世界事件，
 * 页面瞬间被弹回最新 100 条。这里按「已加载条数」重取顶部窗口（后端单次上限 500），
 * 与已有节点按 key 合并去重后再本地排序，位置不乱、新事件也能立刻出现。</p>
 */
async function refreshLoaded() {
  if (loading.value || loadingMore.value) return
  const want = Math.min(Math.max(nodes.value.length, PAGE_SIZE), MAX_LIMIT)
  try {
    const page = await fetchPage(0, want)
    const fresh = new Map(page.nodes.map((n) => [n.key, n]))
    const merged = page.nodes.concat(nodes.value.filter((n) => !fresh.has(n.key)))
    nodes.value = merged.sort(compareNodeDesc).slice(0, Math.max(page.nodes.length, nodes.value.length))
    total.value = page.total
    hasMore.value = page.hasMore || merged.length < page.total
    await nextTick()
    ensureObserver()
  } catch (_) {
    /* 静默：SSE 刷新失败不影响已有内容，用户手动加载即可 */
  }
}

// ===== 滚动续加载（IntersectionObserver） =====

/** 观察器（root = 时间线滚动容器 .tl-body，不是 window） */
let observer = null
/** 当前被观察的哨兵元素（分支切换后 DOM 会换新节点，需重新 observe） */
let observedEl = null

/**
 * 确保哨兵已挂上观察器。
 *
 * <p>为什么不用 Element Plus 的 `v-infinite-scroll`：element-plus 2.14.4 里该指令已标记弃用
 * （源码 `useDeprecated({ scope:'ElInfiniteScroll', version:'3.0.0', replacement:'the el-scrollbar
 * infinite scroll' })`），且 2.14.4 的 el-scrollbar 尚无 end-reached 事件；本页滚动容器是普通
 * div（.tl-body, overflow-y:auto），用原生 IntersectionObserver + root 指定容器最稳且零依赖。</p>
 */
function ensureObserver() {
  const root = bodyRef.value
  const target = sentinelRef.value
  if (!root || !target || typeof IntersectionObserver === 'undefined') return
  if (observedEl === target) return
  if (!observer) {
    observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) loadMore()
      },
      { root, rootMargin: '300px 0px' }
    )
  } else {
    observer.disconnect()
  }
  observer.observe(target)
  observedEl = target
}

/** 卸掉观察器（离开页面/容器被销毁） */
function teardownObserver() {
  if (observer) {
    observer.disconnect()
    observer = null
  }
  observedEl = null
}

/** 选中节点打开详情 */
function selectNode(n) {
  selected.value = n
  detailDrawer.value = true
}

/** 打开新增事件对话框 */
function openAddEvent() {
  addDialog.title = ''
  addDialog.content = ''
  addDialog.visible = true
}

/** 手动新增事件（持久化到 actor_event，source=manual） */
async function doAddEvent() {
  if (!addDialog.content.trim()) return ElMessage.warning(t('world.timeline.message.contentRequired'))
  addDialog.loading = true
  try {
    await createProjectEvent(projectId, {
      title: addDialog.title.trim() || t('world.timeline.message.defaultTitle'),
      content: addDialog.content.trim()
    })
    ElMessage.success(t('world.timeline.message.added'))
    addDialog.visible = false
    await refreshLoaded()
  } catch (e) {
    ElMessage.error(e.message || t('world.timeline.message.addFailed'))
  } finally {
    addDialog.loading = false
  }
}

/** AI 从世界观识别生成事件 */
async function doAiGenerate() {
  aiGenerating.value = true
  try {
    const event = await aiGenerateProjectEvent(projectId)
    ElMessage.success(
      t('world.timeline.message.aiGenerated', {
        title: event.title || t('world.timeline.message.aiEventFallback')
      })
    )
    await refreshLoaded()
  } catch (e) {
    ElMessage.error(e.message || t('world.timeline.message.aiFailed'))
  } finally {
    aiGenerating.value = false
  }
}

onMounted(async () => {
  try {
    clock.value = await fetchWorldClock(projectId)
  } catch (_) {
    clock.value = null
  }
  await load()
  connectWorldEvents()
})

/**
 * 世界事件流 SSE：收到 world-event 自动重新加载时间线（行动/居民/事件/演化实时上轴；
 * 统一订阅型客户端——断线自动重连[指数退避]，心跳监听，页面离开关闭）
 */
let worldSub = null
function connectWorldEvents() {
  try {
    worldSub = createSubscription({
      url: worldEventsStreamUrl(projectId),
      events: [SSE_EVENTS.WORLD_EVENT, SSE_EVENTS.ERROR],
      heartbeatTimeoutMs: 45000, // 15s 心跳 ×3：超时视为死连自动重连
      onEvent: (name) => {
        if (name === SSE_EVENTS.WORLD_EVENT) refreshLoaded()
      }
    })
  } catch (_) {
    /* 连接失败静默（页面仍可手动刷新） */
  }
}

onBeforeUnmount(() => {
  if (worldSub) {
    worldSub.close()
    worldSub = null
  }
  teardownObserver()
})
</script>

<style scoped>
/* 限宽走统一令牌；高度取外壳内容区 100%（替代 calc(100vh - 140px) 魔法值） */
.timeline-view {
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: 100%;
  min-height: 0;
}

/* 工具栏 */
.tl-toolbar {
  /* 规范 §7：内容面不用磨砂，直接给内容层底色（--surface-content），
     改前是 --bg-layer-1（0.85 半透明），云间列车画布直接透到工具栏与时间轴面板里。 */
  background: var(--surface-content, var(--bg-layer-1));
  border-radius: var(--radius-md);
  border: 1px solid var(--border-l1);
  padding: 10px 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.toolbar-left {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}
.type-filter {
  display: inline-flex;
}
.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}
.now-tag {
  font-weight: 600;
}

/* 主体 */
.tl-body {
  flex: 1;
  background: var(--surface-content, var(--bg-layer-1));
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  padding: 20px 28px;
  overflow-y: auto;
  min-height: 0;
}
.tl-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
}
/* 编年史是长文阅读列：轴 + 卡片收在 860px 内居中，
   改前卡片 max-width 40em 贴着左轴、右侧整片留白（1140 面板里空出 400px 像没画完）。 */
.tl-axis-wrap {
  position: relative;
  max-width: 860px;
  margin: 0 auto;
}
.tl-axis {
  border-left: 2px solid var(--border-l2);
  margin-left: 12px;
  padding-left: 24px;
  display: flex;
  flex-direction: column;
}
.tl-group {
  display: flex;
  flex-direction: column;
}
.tl-group-label {
  font-size: var(--fs-body);
  font-weight: 700;
  color: var(--text-secondary);
  margin: 14px 0 8px;
  padding: 2px 8px;
  background: var(--surface-content-2, var(--bg-layer-2));
  border-radius: var(--radius-xs);
  display: inline-block;
  width: fit-content;
}
/* Secondary line of a group label (thread status and size, or why rows stand alone). */
.tl-group-hint {
  margin-left: 8px;
  font-size: var(--fs-meta);
  font-weight: 400;
  color: var(--text-tertiary);
}
.tl-node {
  position: relative;
  margin-bottom: 12px;
  cursor: pointer;
}
/* 节点横线指向时间轴 */
.tl-node::before {
  content: '';
  position: absolute;
  left: -24px;
  top: 18px;
  width: 24px;
  height: 2px;
  background: var(--border-l2);
}
.tl-node::after {
  content: '';
  position: absolute;
  left: -28px;
  top: 14px;
  width: 12px;
  height: 12px;
  border-radius: var(--radius-circle);
  border: 3px solid var(--surface-content, var(--bg-layer-1));
  box-shadow: 0 0 0 2px var(--text-placeholder);
}
.tl-node.kind-event::after {
  background: #e6a23c;
  box-shadow: 0 0 0 2px #e6a23c;
}
.tl-node.kind-action::after {
  background: #409eff;
  box-shadow: 0 0 0 2px #409eff;
}
.tl-node.kind-memory::after {
  background: #67c23a;
  box-shadow: 0 0 0 2px #67c23a;
}
.tl-node.kind-crowd::after,
.tl-node.kind-common::after {
  background: #67c23a;
  box-shadow: 0 0 0 2px #67c23a;
}
.tl-node.kind-world::after {
  background: #e6a23c;
  box-shadow: 0 0 0 2px #e6a23c;
}
.tl-node.kind-evolution::after {
  background: #f56c6c;
  box-shadow: 0 0 0 2px #f56c6c;
}
.tl-node.kind-world_frame::after {
  background: #e6a23c;
  box-shadow: 0 0 0 2px #e6a23c;
}
.tl-node.kind-manual::after {
  background: #909399;
  box-shadow: 0 0 0 2px #909399;
}
.tl-node.kind-system::after {
  background: #909399;
  box-shadow: 0 0 0 2px #909399;
}
.tl-node.kind-roleplay::after {
  background: #409eff;
  box-shadow: 0 0 0 2px #409eff;
}
/* V2.0 批次二：680 硬编码 → 长文阅读列令牌（时间线卡片承载事件正文，与正文列同源，CJK 40 字/行） */
.tl-card {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  padding: 10px 14px;
  background: var(--surface-content-2, var(--bg-layer-2));
  transition:
    box-shadow var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard);
  max-width: none;
}
.tl-card:hover {
  box-shadow: var(--card-shadow);
  border-color: var(--accent-border, var(--brand-primary));
}
.tl-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}
.src-tag {
  margin-left: 0;
}
.tl-card-time {
  font-size: var(--fs-meta);
  color: var(--text-placeholder);
  margin-left: auto;
  white-space: nowrap;
  flex-shrink: 0;
}
.tl-card-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
}
.tl-card-text {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.6;
  margin-top: 4px;
  white-space: pre-wrap;
  word-break: break-word;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
/* 横红线：标记「现在」（轴顶——最新的节点紧贴它，向下才是历史） */
.tl-now-line {
  position: relative;
  margin-bottom: 10px;
  margin-left: -26px;
  padding-left: 26px;
}
.tl-now-line::before {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  top: 6px;
  border-top: 2px solid var(--el-color-danger);
}
.tl-now-label {
  position: relative;
  z-index: 1;
  display: inline-block;
  background: var(--el-color-danger);
  color: #fff;
  font-size: var(--fs-meta);
  padding: 2px 10px;
  border-radius: var(--radius-xs);
  font-weight: 600;
}

/* 续加载提示条（也是 IntersectionObserver 的观测哨兵：滚到它就自动拉下一批） */
.tl-foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 14px 0 6px;
  border-top: 1px dashed var(--border-light);
  margin-top: 12px;
}
.tl-count {
  font-size: var(--fs-body-sm);
  color: var(--text-placeholder);
}
.tl-end {
  font-size: var(--fs-body-sm);
  color: var(--text-placeholder);
}

/* 详情抽屉 */
.dt-grid {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 16px;
}
.dt-item {
  display: flex;
  gap: 8px;
}
.dt-item .k {
  color: var(--text-secondary);
  font-size: var(--fs-body);
  width: 70px;
  flex-shrink: 0;
}
.dt-item .v {
  color: var(--text-primary);
  font-size: var(--fs-body);
}
.dt-content {
  font-size: var(--fs-subtitle);
  color: var(--text-regular);
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  padding: 14px;
}
</style>
