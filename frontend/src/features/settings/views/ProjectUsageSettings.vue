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
  <div class="settings-stack">
    <!-- Shared page header; inside the settings dialog the dialog title and tabs carry it -->
    <PageHeader
      v-if="!embedded"
      :title="t('usageSettings.header.title')"
      :desc="projectId ? t('usageSettings.header.descProject') : t('usageSettings.header.descGlobal')"
    />
    <!-- Project or global scope note; inside the dialog the dialog header explains the mode -->
    <el-alert
      v-if="!embedded && projectId"
      type="success"
      :closable="false"
      show-icon
      :title="t('usageSettings.alerts.projectTitle')"
      :description="t('usageSettings.alerts.projectDesc')"
    />
    <el-alert
      v-else-if="!embedded"
      type="success"
      :closable="false"
      show-icon
      :title="t('usageSettings.alerts.userTitle')"
      :description="t('usageSettings.alerts.userDesc')"
    />

    <!-- Overview cards -->
    <div v-loading="loading" class="usage-cards">
      <div class="usage-card">
        <div class="num">{{ usage.summary?.count ?? 0 }}</div>
        <div class="lbl">{{ t('usageSettings.cards.calls') }}</div>
      </div>
      <div class="usage-card">
        <div class="num">{{ usage.summary?.tokenIn ?? 0 }}</div>
        <div class="lbl">{{ t('usageSettings.cards.tokenIn') }}</div>
      </div>
      <div class="usage-card">
        <div class="num">{{ usage.summary?.tokenOut ?? 0 }}</div>
        <div class="lbl">{{ t('usageSettings.cards.tokenOut') }}</div>
      </div>
      <div class="usage-card">
        <div class="num">{{ usage.summary?.cacheHitRate ?? 0 }}%</div>
        <div class="lbl">{{ t('usageSettings.cards.cacheHitRate') }}</div>
      </div>
      <div class="usage-card">
        <div class="num">{{ usage.summary?.cacheHit ?? 0 }}</div>
        <div class="lbl">{{ t('usageSettings.cards.cacheHit') }}</div>
      </div>
      <div class="usage-card">
        <div class="num">{{ usage.summary?.cacheMiss ?? 0 }}</div>
        <div class="lbl">{{ t('usageSettings.cards.cacheMiss') }}</div>
      </div>
      <div class="usage-card">
        <div class="num">{{ ((usage.summary?.durationMs || 0) / 1000).toFixed(1) }}s</div>
        <div class="lbl">{{ t('usageSettings.cards.totalDuration') }}</div>
      </div>
    </div>

    <!-- Time range filter -->
    <div class="usage-filter">
      <el-radio-group v-model="rangePreset" size="small" @change="applyRangePreset">
        <el-radio-button value="7">{{ t('usageSettings.filters.last7') }}</el-radio-button>
        <el-radio-button value="30">{{ t('usageSettings.filters.last30') }}</el-radio-button>
        <el-radio-button value="custom">{{ t('usageSettings.filters.custom') }}</el-radio-button>
      </el-radio-group>
      <el-date-picker
        v-if="rangePreset === 'custom'"
        v-model="customRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        :range-separator="t('usageSettings.filters.rangeSeparator')"
        :start-placeholder="t('usageSettings.filters.startPlaceholder')"
        :end-placeholder="t('usageSettings.filters.endPlaceholder')"
        size="small"
        style="width: 240px"
        @change="loadUsage"
      />
      <el-button size="small" type="primary" @click="loadUsage">{{ t('usageSettings.filters.query') }}</el-button>
      <span class="set-tip"
        >{{ t('usageSettings.filters.sceneHint') }}</span
      >
    </div>

    <!-- Aggregation tabs -->
    <div class="set-card">
      <el-tabs v-model="groupTab">
        <el-tab-pane v-if="!projectId" :label="t('usageSettings.tabs.project')" name="project">
          <el-table :data="usage.byProject || []" border size="small">
            <el-table-column prop="label" :label="t('usageSettings.columns.project')" min-width="140" />
            <el-table-column prop="count" :label="t('usageSettings.columns.count')" width="80" />
            <el-table-column prop="tokenIn" :label="t('usageSettings.columns.tokenIn')" width="110" />
            <el-table-column prop="tokenOut" :label="t('usageSettings.columns.tokenOut')" width="110" />
            <el-table-column prop="cacheHitRate" :label="t('usageSettings.columns.hitRate')" width="90" />
            <el-table-column prop="durationMs" :label="t('usageSettings.columns.duration')" width="100" />
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('usageSettings.tabs.scene')" name="scene">
          <el-table :data="usage.byScene || []" border size="small">
            <el-table-column prop="label" :label="t('usageSettings.columns.scene')" min-width="140" />
            <el-table-column prop="count" :label="t('usageSettings.columns.count')" width="80" />
            <el-table-column prop="tokenIn" :label="t('usageSettings.columns.tokenIn')" width="110" />
            <el-table-column prop="tokenOut" :label="t('usageSettings.columns.tokenOut')" width="110" />
            <el-table-column prop="cacheHitRate" :label="t('usageSettings.columns.hitRate')" width="90" />
            <el-table-column prop="durationMs" :label="t('usageSettings.columns.duration')" width="100" />
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('usageSettings.tabs.model')" name="model">
          <el-table :data="usage.byModel || []" border size="small">
            <el-table-column prop="label" :label="t('usageSettings.columns.model')" min-width="140" />
            <el-table-column prop="count" :label="t('usageSettings.columns.count')" width="80" />
            <el-table-column prop="tokenIn" :label="t('usageSettings.columns.tokenIn')" width="110" />
            <el-table-column prop="tokenOut" :label="t('usageSettings.columns.tokenOut')" width="110" />
            <el-table-column prop="cacheHitRate" :label="t('usageSettings.columns.hitRate')" width="90" />
            <el-table-column prop="durationMs" :label="t('usageSettings.columns.duration')" width="100" />
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('usageSettings.tabs.date')" name="date">
          <el-table :data="usage.byDate || []" border size="small">
            <el-table-column prop="label" :label="t('usageSettings.columns.date')" min-width="140" />
            <el-table-column prop="count" :label="t('usageSettings.columns.count')" width="80" />
            <el-table-column prop="tokenIn" :label="t('usageSettings.columns.tokenIn')" width="110" />
            <el-table-column prop="tokenOut" :label="t('usageSettings.columns.tokenOut')" width="110" />
            <el-table-column prop="cacheHitRate" :label="t('usageSettings.columns.hitRate')" width="90" />
            <el-table-column prop="durationMs" :label="t('usageSettings.columns.duration')" width="100" />
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('usageSettings.tabs.character')" name="character">
          <el-table :data="byCharacter" border size="small">
            <el-table-column prop="label" :label="t('usageSettings.columns.character')" min-width="140" />
            <el-table-column prop="count" :label="t('usageSettings.columns.count')" width="80" />
            <el-table-column prop="tokenIn" :label="t('usageSettings.columns.tokenIn')" width="110" />
            <el-table-column prop="tokenOut" :label="t('usageSettings.columns.tokenOut')" width="110" />
            <el-table-column prop="durationMs" :label="t('usageSettings.columns.duration')" width="100" />
          </el-table>
          <div class="set-tip">{{ t('usageSettings.tabs.characterNote') }}</div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- Detail rows -->
    <div class="set-card">
      <div class="set-card-title">{{ t('usageSettings.detail.title') }}</div>
      <el-table :data="usage.detail || []" border size="small" max-height="320">
        <el-table-column :label="t('usageSettings.columns.time')" min-width="150">
          <template #default="{ row }">{{ (row.createdAt || '').slice(0, 16).replace('T', ' ') }}</template>
        </el-table-column>
        <!-- Character column: the server resolves the name; the id stays in the tooltip for diagnosis -->
        <el-table-column :label="t('usageSettings.columns.character')" min-width="120">
          <template #default="{ row }">
            <span :title="row.characterId ? t('usageSettings.detail.characterIdTitle', { id: row.characterId }) : ''">{{
              row.characterName || t('usageSettings.detail.projectLevel')
            }}</span>
          </template>
        </el-table-column>
        <!-- Scene column: the server resolves the display name; the raw code stays in the tooltip -->
        <el-table-column :label="t('usageSettings.columns.scene')" min-width="110">
          <template #default="{ row }">
            <span :title="row.scene ? t('usageSettings.detail.sceneTitle', { scene: row.scene }) : ''">{{ row.sceneName || row.scene || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="model" :label="t('usageSettings.columns.model')" min-width="120" />
        <el-table-column prop="tokenIn" :label="t('usageSettings.columns.tokenInShort')" width="80" />
        <el-table-column prop="tokenOut" :label="t('usageSettings.columns.tokenOutShort')" width="80" />
        <el-table-column prop="cacheHitTokens" :label="t('usageSettings.columns.hit')" width="80" />
        <el-table-column prop="cacheMissTokens" :label="t('usageSettings.columns.miss')" width="80" />
        <el-table-column prop="durationMs" :label="t('usageSettings.columns.durationShort')" width="90" />
      </el-table>
      <div v-if="usage.detailTruncated" class="set-tip">
        {{ t('usageSettings.detail.truncated', { count: (usage.detail || []).length }) }}
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Settings, AI usage.
 *
 * Two scopes over one view: a project filters by its own id, while the global entry point passes no
 * project and shows the user's total. Both offer overview cards (calls, input and output tokens,
 * cache hit rate, total duration), aggregations by project, scene, model, date and character, a time
 * range picker and the detail rows. The data comes from /api/usage/stats, whose projectId is optional.
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchUsageStats } from '@/shared/api'
import PageHeader from '@/shared/layout/PageHeader.vue'

const route = useRoute()
const { t } = useI18n()
// Project id inside a project space; null on the global settings page, which means all projects.
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))

// When embedded in the settings dialog, the dialog already explains the scope, so the extra note is hidden.
defineProps({ embedded: { type: Boolean, default: false } })

const loading = ref(false)
const usage = ref({})
const groupTab = ref('scene')
const rangePreset = ref('30')
const customRange = ref(null)

/** Character aggregation prefers the server rollup: archived detail is truncated, so a local sum drifts. */
const byCharacter = computed(() => {
  const server = usage.value.byCharacter
  if (Array.isArray(server) && server.length) return server
  const map = new Map()
  for (const d of usage.value.detail || []) {
    const key =
      d.characterName ||
      (d.characterId
        ? t('usageSettings.detail.characterFallback', { id: d.characterId })
        : t('usageSettings.detail.projectLevel'))
    const cur = map.get(key) || { label: key, count: 0, tokenIn: 0, tokenOut: 0, durationMs: 0 }
    cur.count += 1
    cur.tokenIn += d.tokenIn || 0
    cur.tokenOut += d.tokenOut || 0
    cur.durationMs += d.durationMs || 0
    map.set(key, cur)
  }
  return [...map.values()].sort((a, b) => b.count - a.count)
})

/** Applies a preset range. */
function applyRangePreset() {
  if (rangePreset.value === 'custom') return
  loadUsage()
}

/** Loads the stats for the current scope. */
async function loadUsage() {
  loading.value = true
  try {
    // Global scope sends no project id, which the endpoint reads as "all projects".
    const params = projectId.value ? { projectId: projectId.value } : {}
    const today = new Date()
    if (rangePreset.value === '7') {
      const start = new Date(today.getTime() - 6 * 86400000)
      params.startDate = fmtDate(start)
      params.endDate = fmtDate(today)
    } else if (rangePreset.value === '30') {
      const start = new Date(today.getTime() - 29 * 86400000)
      params.startDate = fmtDate(start)
      params.endDate = fmtDate(today)
    } else if (customRange.value && customRange.value.length === 2) {
      params.startDate = customRange.value[0]
      params.endDate = customRange.value[1]
    }
    usage.value = await fetchUsageStats(params)
  } catch (e) {
    ElMessage.error(e.message || t('usageSettings.messages.loadFailed'))
  } finally {
    loading.value = false
  }
}

/** Formats a date as YYYY-MM-DD. */
function fmtDate(d) {
  const pad = (x) => String(x).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

onMounted(loadUsage)
</script>

<style scoped>
/* Cards, titles, notes and tips follow the global settings page conventions. */
/* Overview cards share the settings card material: light surface, hairline border, prominent numbers. */
.usage-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: var(--space-3, 12px);
}
.usage-card {
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  padding: 16px 14px;
  text-align: center;
}
.usage-card .num {
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--accent-text);
  line-height: 1.3;
}
.usage-card .lbl {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-top: 4px;
}
/* Time range toolbar */
.usage-filter {
  display: flex;
  align-items: center;
  gap: var(--space-3, 12px);
  flex-wrap: wrap;
}
</style>
