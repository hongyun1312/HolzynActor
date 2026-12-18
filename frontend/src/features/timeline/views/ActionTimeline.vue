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
    <div class="tl-top">
      <!-- Filter column -->
      <div class="tl-side">
        <div class="tl-side-title">{{ t('actionTimeline.filters.title') }}</div>
        <el-form label-position="top" size="small">
          <el-form-item :label="t('actionTimeline.filters.character')">
            <el-select v-model="filter.characterId" clearable :placeholder="t('actionTimeline.filters.allCharacters')" style="width: 100%">
              <el-option v-for="ch in characters" :key="ch.id" :label="ch.name" :value="ch.id" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('actionTimeline.filters.timeRange')">
            <el-date-picker
              v-model="filter.dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              :range-separator="t('actionTimeline.filters.rangeSeparator')"
              :start-placeholder="t('actionTimeline.filters.startPlaceholder')"
              :end-placeholder="t('actionTimeline.filters.endPlaceholder')"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item :label="t('actionTimeline.filters.status')">
            <el-select v-model="filter.status" clearable :placeholder="t('actionTimeline.filters.allStatuses')" style="width: 100%">
              <el-option :label="t('actionTimeline.filters.statePlanned')" value="planned" />
              <el-option :label="t('actionTimeline.filters.stateDone')" value="done" />
              <el-option :label="t('actionTimeline.filters.stateCancelled')" value="cancelled" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('actionTimeline.filters.triggerType')">
            <el-select v-model="filter.triggerType" clearable :placeholder="t('actionTimeline.filters.allTriggers')" style="width: 100%">
              <el-option :label="t('actionTimeline.filters.triggerManual')" value="manual" />
              <el-option :label="t('actionTimeline.filters.triggerAfterDialog')" value="after_dialog" />
              <el-option :label="t('actionTimeline.filters.triggerScheduled')" value="scheduled" />
              <el-option :label="t('actionTimeline.filters.triggerEvent')" value="event" />
            </el-select>
          </el-form-item>
          <el-button type="primary" :loading="loading" style="width: 100%" @click="load">{{ t('actionTimeline.filters.query') }}</el-button>
          <el-button style="width: 100%; margin-left: 0" @click="resetFilter">{{ t('actionTimeline.filters.reset') }}</el-button>
        </el-form>
        <el-divider />
        <el-button type="warning" style="width: 100%" @click="openTrigger">{{ t('actionTimeline.actions.trigger') }}</el-button>
      </div>

      <!-- Vertical timeline -->
      <div class="tl-main">
        <div class="tl-header">
          <span class="tl-title">{{ t('actionTimeline.timeline.title') }}</span>
          <el-tag v-if="live" size="small" type="success">{{ t('actionTimeline.timeline.live') }}</el-tag>
        </div>
        <div v-if="timeline.length === 0" class="tl-empty">
          <EmptyState size="inline" icon="ic_public_clock" :title="t('actionTimeline.timeline.empty')" />
        </div>
        <div v-else class="tl-list">
          <div
            v-for="n in timeline"
            :key="`${n.kind}-${n.id}`"
            class="tl-node"
            :class="`kind-${n.kind}`"
            @click="selectNode(n)"
          >
            <div class="tl-time">{{ fmtTime(n.time) }}</div>
            <div class="tl-dot" />
            <div class="tl-body">
              <div class="tl-head">
                <el-tag size="small" :type="nodeTagType(n.kind)">{{ nodeKindLabel(n.kind) }}</el-tag>
                <span class="tl-char">{{ charName(n.characterId) || t('actionTimeline.timeline.world') }}</span>
                <el-tag v-if="n.status" size="small" effect="plain" :type="statusTagType(n.status)">{{
                  statusLabel(n.status)
                }}</el-tag>
              </div>
              <div class="tl-text">{{ nodeText(n) }}</div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Detail panel for the selected node -->
    <div v-if="selected" class="tl-detail">
      <div class="detail-header">
        <span class="detail-title">{{ t('actionTimeline.detail.title') }}</span>
        <el-button size="small" text @click="selected = null"
          ><el-icon><HIcon name="Close" /></el-icon
        ></el-button>
      </div>
      <div class="detail-grid">
        <div class="detail-item">
          <span class="k">{{ t('actionTimeline.detail.type') }}</span><span class="v">{{ selected.type || '—' }}</span>
        </div>
        <div class="detail-item">
          <span class="k">{{ t('actionTimeline.detail.target') }}</span><span class="v">{{ selected.target || '—' }}</span>
        </div>
        <div class="detail-item">
          <span class="k">{{ t('actionTimeline.detail.reason') }}</span><span class="v">{{ selected.reason || selected.detail || '—' }}</span>
        </div>
        <div class="detail-item">
          <span class="k">{{ t('actionTimeline.detail.priority') }}</span><span class="v">{{ selected.urgency != null ? selected.urgency : '—' }}</span>
        </div>
        <div class="detail-item">
          <span class="k">{{ t('actionTimeline.detail.status') }}</span><span class="v">{{ selected.status ? statusLabel(selected.status) : '—' }}</span>
        </div>
        <div class="detail-item">
          <span class="k">{{ t('actionTimeline.detail.duration') }}</span
          ><span class="v">{{ selected.duration != null ? t('actionTimeline.detail.durationMinutes', { minutes: selected.duration }) : '—' }}</span>
        </div>
        <div v-if="selected.params && Object.keys(selected.params).length" class="detail-item wide">
          <span class="k">{{ t('actionTimeline.detail.params') }}</span
          ><span class="v">
            <pre class="param-pre">{{ JSON.stringify(selected.params, null, 2) }}</pre>
          </span>
        </div>
      </div>
      <div class="detail-ops">
        <template v-if="selected.kind === 'plan'">
          <el-button size="small" @click="regenerate(selected)">{{ t('actionTimeline.detail.regenerate') }}</el-button>
          <!-- Both status changes live in one menu: they mutate the same field, and the destructive
               one must not be the first thing next to the primary action. -->
          <el-dropdown trigger="click" @command="(c) => markStatus(selected, c)">
            <el-button size="small" type="warning" plain>{{ t('actionTimeline.detail.changeStatus') }}</el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="done">{{ t('actionTimeline.detail.markDone') }}</el-dropdown-item>
                <el-dropdown-item command="cancelled" divided>{{ t('actionTimeline.detail.cancelAction') }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
        <el-button size="small" @click="exportNode(selected)">{{ t('actionTimeline.detail.export') }}</el-button>
      </div>
    </div>

    <!-- Manual trigger dialog -->
    <el-dialog v-model="triggerDialog.visible" :title="t('actionTimeline.dialog.title')" width="520px">
      <el-form label-width="90px">
        <el-form-item :label="t('actionTimeline.dialog.character')" required>
          <el-select v-model="triggerDialog.characterId" :placeholder="t('actionTimeline.dialog.characterPlaceholder')" style="width: 100%">
            <el-option v-for="ch in characters" :key="ch.id" :label="ch.name" :value="ch.id" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('actionTimeline.dialog.reason')">
          <el-input v-model="triggerDialog.reason" type="textarea" :rows="2" :placeholder="t('actionTimeline.dialog.reasonPlaceholder')" />
        </el-form-item>
        <el-form-item :label="t('actionTimeline.dialog.plannedTime')">
          <el-date-picker
            v-model="triggerDialog.plannedTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm"
            :placeholder="t('actionTimeline.dialog.plannedPlaceholder')"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('actionTimeline.dialog.situation')">
          <el-input
            v-model="triggerDialog.situation"
            type="textarea"
            :rows="2"
            :placeholder="t('actionTimeline.dialog.situationPlaceholder')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="triggerDialog.visible = false">{{ t('actionTimeline.dialog.cancel') }}</el-button>
        <el-button type="primary" :loading="triggerDialog.loading" @click="submitTrigger">{{ t('actionTimeline.dialog.submit') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Action timeline page.
 *
 * Filter column on the left, a reverse-chronological timeline in the middle with three node kinds
 * (decision, world event, execution log) colour-coded, and a detail panel for the selected node.
 * An SSE subscription appends new actions without a refresh.
 */
import { ref, reactive, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchCharacters,
  fetchProjectActionTimeline,
  triggerAction,
  updateActionStatus,
  actionStreamUrl
} from '@/shared/api'
import { createSubscription, SSE_EVENTS } from '@/shared/sse/sseClient'
import EmptyState from '@/shared/components/EmptyState.vue'

const route = useRoute()
const { t } = useI18n()
const projectId = Number(route.params.id)

const characters = ref([])
const plans = ref([])
const logs = ref([])
const events = ref([])
const timeline = ref([])
const selected = ref(null)
const loading = ref(false)
const live = ref(false)

const filter = reactive({ characterId: null, dateRange: null, status: null, triggerType: null })
const triggerDialog = reactive({
  visible: false,
  characterId: null,
  reason: '',
  plannedTime: null,
  situation: '',
  loading: false
})

/** Character name, or null when the id is unknown */
function charName(cid) {
  const ch = characters.value.find((x) => x.id === cid)
  return ch ? ch.name : null
}

/** Timestamp to `YYYY-MM-DD HH:mm` */
function fmtTime(t) {
  if (!t) return ''
  return String(t).slice(0, 16).replace('T', ' ')
}

/** Node kind label. */
function nodeKindLabel(kind) {
  return kind === 'plan'
    ? t('actionTimeline.kinds.action')
    : kind === 'event'
      ? t('actionTimeline.kinds.event')
      : t('actionTimeline.kinds.execution')
}

/** Node kind to tag colour */
function nodeTagType(kind) {
  return kind === 'plan' ? 'primary' : kind === 'event' ? 'warning' : 'info'
}

/** Status label. */
function statusLabel(s) {
  return ['planned', 'executing', 'done', 'cancelled'].includes(s) ? t(`actionTimeline.statuses.${s}`) : s
}

/** Status code to tag colour */
function statusTagType(s) {
  return { planned: 'info', executing: 'warning', done: 'success', cancelled: 'danger' }[s] || 'info'
}

/** One-line text of a node, prefixed with the character when it has one */
function nodeText(n) {
  const withName = (text) =>
    n.characterId
      ? t('actionTimeline.timeline.nodeWithCharacter', { name: charName(n.characterId), text })
      : text
  if (n.kind === 'plan') return withName(n.action || '')
  if (n.kind === 'event') return n.content || ''
  return withName(n.summary || '')
}

/** Load the project timeline for the current filter */
async function load() {
  loading.value = true
  try {
    const params = {}
    if (filter.characterId) params.characterId = filter.characterId
    if (filter.status) params.status = filter.status
    if (filter.triggerType) params.triggerType = filter.triggerType
    if (filter.dateRange && filter.dateRange.length === 2) {
      params.startDate = filter.dateRange[0]
      params.endDate = filter.dateRange[1]
    }
    const data = await fetchProjectActionTimeline(projectId, params)
    plans.value = data.plans || []
    logs.value = data.logs || []
    events.value = data.events || []
    timeline.value = collapseRepeats(data.timeline || [])
    selected.value = null
  } catch (e) {
    ElMessage.error(e.message || t('actionTimeline.messages.loadFailed'))
  } finally {
    loading.value = false
  }
}

/**
 * Drop repeated nodes that describe one action.
 *
 * An interrupted character replans, so the same sentence reappears three or four times under
 * engine-internal labels (execution / stimulus / stimulus recovery) that read as noise. Keep the
 * earliest node per character and action text within a ten minute window; world events are short
 * and distinct, so they are never merged.
 */
function collapseRepeats(nodes) {
  const last = new Map()
  const out = []
  for (const n of nodes) {
    if (n.kind === 'event') {
      out.push(n)
      continue
    }
    const text = String(n.kind === 'plan' ? n.action || '' : n.summary || '').trim()
    if (!text) {
      out.push(n)
      continue
    }
    const key = `${n.characterId ?? 0}|${text.slice(0, 20)}`
    const t = Date.parse(n.time || '') || 0
    const prev = last.get(key)
    if (prev != null && Math.abs(prev - t) < 10 * 60 * 1000) continue
    last.set(key, t)
    out.push(n)
  }
  return out
}

/** Clear every filter and reload */
function resetFilter() {
  filter.characterId = null
  filter.dateRange = null
  filter.status = null
  filter.triggerType = null
  load()
}

/** Select a node; decisions are merged with the full record from the plan list */
function selectNode(n) {
  if (n.kind === 'plan') {
    const full = plans.value.find((p) => p.id === n.id)
    selected.value = { ...n, ...(full || {}) }
  } else {
    selected.value = { ...n }
  }
}

/** Open the manual trigger dialog with a clean form */
function openTrigger() {
  triggerDialog.characterId = null
  triggerDialog.reason = ''
  triggerDialog.plannedTime = null
  triggerDialog.situation = ''
  triggerDialog.visible = true
}

/** Submit the manual trigger */
async function submitTrigger() {
  if (!triggerDialog.characterId) return ElMessage.warning(t('actionTimeline.messages.selectCharacter'))
  triggerDialog.loading = true
  try {
    const body = { reason: triggerDialog.reason || undefined, situation: triggerDialog.situation || undefined }
    if (triggerDialog.plannedTime) body.plannedTime = triggerDialog.plannedTime
    await triggerAction(triggerDialog.characterId, body)
    ElMessage.success(
      triggerDialog.plannedTime
        ? t('actionTimeline.messages.scheduledCreated')
        : t('actionTimeline.messages.triggered')
    )
    triggerDialog.visible = false
    await load()
  } catch (e) {
    ElMessage.error(e.message || t('actionTimeline.messages.triggerFailed'))
  } finally {
    triggerDialog.loading = false
  }
}

/** Re-run the decision behind a node, reusing its reason */
async function regenerate(node) {
  try {
    await triggerAction(node.characterId, {
      reason: node.reason || t('actionTimeline.messages.regenerateReason')
    })
    ElMessage.success(t('actionTimeline.messages.regenerated'))
    await load()
  } catch (e) {
    ElMessage.error(e.message || t('actionTimeline.messages.regenerateFailed'))
  }
}

/** Move a node to another status after confirmation */
async function markStatus(node, status) {
  try {
    await ElMessageBox.confirm(
      t('actionTimeline.messages.markConfirm', { status: statusLabel(status) }),
      t('actionTimeline.messages.markTitle'),
      { type: 'warning' }
    )
    await updateActionStatus(node.id, status)
    ElMessage.success(t('actionTimeline.messages.statusUpdated'))
    await load()
  } catch (_) {
    /* Cancelled by the user, or the request failed */
  }
}

/** Download one node as JSON */
function exportNode(node) {
  const blob = new Blob([JSON.stringify(node, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `action-${node.kind || 'node'}-${node.id || Date.now()}.json`
  a.click()
  URL.revokeObjectURL(url)
}

/** Subscribe to the action stream; the shared client reconnects on its own and watches heartbeats */
let actionSub = null
function subscribeStream() {
  try {
    actionSub = createSubscription({
      url: actionStreamUrl(),
      events: [SSE_EVENTS.ACTION, SSE_EVENTS.ERROR],
      heartbeatTimeoutMs: 45000, // three missed 15s heartbeats count as a dead connection
      onConnected: () => {
        live.value = true
      },
      onPing: () => {
        live.value = true
      },
      onReconnect: () => {
        live.value = false
      },
      onGiveUp: () => {
        live.value = false
      },
      onEvent: (name) => {
        if (name === SSE_EVENTS.ACTION) load()
      }
    })
  } catch (_) {
    /* A failed subscription must not block the page */
  }
}

onMounted(async () => {
  try {
    characters.value = await fetchCharacters(projectId)
  } catch (_) {
    /* The character list is decorative: an empty one still renders the timeline */
  }
  await load()
  subscribeStream()
})

onBeforeUnmount(() => {
  if (actionSub) {
    actionSub.close()
    actionSub = null
  }
})
</script>

<style scoped>
/* Fill the shell content area instead of subtracting a magic viewport height */
.timeline-view {
  display: flex;
  flex-direction: column;
  gap: 16px;
  height: 100%;
  min-height: 0;
}
.tl-top {
  display: flex;
  gap: 16px;
  flex: 1;
  min-height: 0;
}
/* Aside width comes from the shared two-column token, not a hardcoded pixel value */
.tl-side {
  width: var(--page-aside-w, 260px); background: var(--bg-layer-1); border-radius: var(--radius-lg);
  border: 1px solid var(--border-light); padding: 14px; overflow-y: auto; flex-shrink: 0;
}
.tl-side-title {
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 10px;
}
.tl-main {
  flex: 1; background: var(--bg-layer-1); border-radius: var(--radius-lg);
  border: 1px solid var(--border-light); padding: 16px;
  display: flex; flex-direction: column; overflow: hidden;
}
.tl-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
/* Panel heading, not a page header: page headers always go through PageHeader */
.tl-title {
  font-size: var(--fs-title);
  font-weight: 700;
  color: var(--text-primary);
}
.tl-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}
.tl-list {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-right: 6px;
}
.tl-node {
  display: flex;
  gap: 12px;
  padding: 10px 8px;
  border-left: 3px solid transparent;
  border-radius: var(--radius-sm);
  cursor: pointer;
}
.tl-node:hover {
  background: var(--bg-hover, var(--bg-layer-2));
}
.tl-node.kind-plan {
  border-left-color: #409eff;
}
.tl-node.kind-event {
  border-left-color: #e6a23c;
}
.tl-node.kind-log {
  border-left-color: var(--text-tertiary);
}
.tl-time {
  width: 120px;
  flex-shrink: 0;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  padding-top: 4px;
}
.tl-dot {
  width: 10px;
  height: 10px;
  border-radius: var(--radius-circle);
  margin-top: 7px;
  flex-shrink: 0;
}
.kind-plan .tl-dot {
  background: #409eff;
}
.kind-event .tl-dot {
  background: #e6a23c;
}
.kind-log .tl-dot {
  background: var(--text-tertiary);
}
.tl-body {
  flex: 1;
  min-width: 0;
}
.tl-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}
.tl-char {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-primary);
}
.tl-text {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.5;
}
.tl-detail {
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-light);
  padding: 14px 16px;
}
.detail-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.detail-title {
  font-weight: 600;
  color: var(--text-primary);
}
.detail-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 10px 20px;
}
.detail-item {
  display: flex;
  gap: 8px;
}
.detail-item.wide {
  grid-column: 1 / -1;
}
.detail-item .k {
  color: var(--text-secondary);
  font-size: var(--fs-body);
  flex-shrink: 0;
}
.detail-item .v {
  color: var(--text-primary);
  font-size: var(--fs-body);
  word-break: break-word;
}
.param-pre {
  margin: 0;
  font-size: var(--fs-body-sm);
  background: var(--bg-layer-2);
  padding: 8px;
  border-radius: var(--radius-xs);
  white-space: pre-wrap;
  word-break: break-word;
}
.detail-ops {
  margin-top: 12px;
  display: flex;
  gap: 8px;
}
</style>
