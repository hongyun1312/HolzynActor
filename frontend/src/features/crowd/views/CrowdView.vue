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
  <div class="crowd-view">
    <!-- Page header -->
    <PageHeader :title="t('crowd.view.title')" :desc="t('crowd.view.desc')">
      <template #actions>
        <el-button :loading="relationAllLoading" @click="openAllRelations">
          <el-icon><HIcon name="Connection" /></el-icon>&nbsp;{{ t('crowd.view.generateRelations') }}
        </el-button>
        <el-button @click="openFieldDict">
          <el-icon><HIcon name="FolderOpened" /></el-icon>&nbsp;{{ t('crowd.view.fieldDict') }}
        </el-button>
        <el-button type="primary" @click="openGen">
          <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;{{ t('crowd.view.aiGenerate') }}
        </el-button>
      </template>
    </PageHeader>

    <!-- Environment summary -->
    <el-alert v-if="envSummary" class="env-alert" type="success" :closable="false" show-icon>
      <template #title>
        <div class="env-title">{{ t('crowd.view.environmentTitle') }}</div>
        <div class="env-body">{{ envSummary }}</div>
      </template>
    </el-alert>

    <!-- Stats bar (primary and secondary field distributions) -->
    <CrowdStatsBar :stats="stats" :top-affiliations="topAffiliations" />

    <!-- Main panel: schedule bar, filter bar, table and pager share the remaining height. -->
    <div class="crowd-panel">
      <div class="schedule-bar">
        <el-switch v-model="scheduleEnabled" :loading="scheduleSaving" @change="toggleSchedule" />
        <span class="muted">{{ t('crowd.view.scheduleHint') }}</span>
        <span v-if="runtime.lastScheduleAt" class="muted">{{
          t('crowd.view.lastSchedule', { time: formatTime(runtime.lastScheduleAt) })
        }}</span>
        <span class="bar-spacer"></span>
        <el-button :loading="scheduling" @click="doSchedule(false)">
          <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;{{ t('crowd.view.scheduleRun') }}
        </el-button>
        <el-button type="warning" :loading="schedulingAi" @click="doSchedule(true)">
          <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;{{ t('crowd.view.scheduleAi') }}
        </el-button>
      </div>

      <!-- Filter bar (every field plus age range and keyword) -->
      <CrowdFilterBar
        :filters="filters"
        :race-entries="raceEntries"
        :affiliation-entries="affiliationEntries"
        :occupation-entries="occupationEntries"
        :location-options="locationOptions"
        :selection-count="selection.length"
        @search="search"
        @reset="resetFilter"
        @race-change="onRaceFilterChange"
        @batch-delete="doBatchDelete"
        @update:filters="updateFilters"
      />

      <!-- Resident table; every column sorts through the backend whitelist -->
      <CrowdResidentTable
        :list="list"
        :loading="loading"
        :total="total"
        :page="page"
        :size="size"
        @selection-change="onSelectionChange"
        @sort-change="onSortChange"
        @edit="openEdit"
        @delete="doDelete"
        @relation-view="(row) => openRelation(row, false)"
        @relation-generate="(row) => openRelation(row, true)"
        @size-change="onSizeChange"
        @page-change="onPageChange"
      />
    </div>

    <!-- Resident editor; fields come from the field dictionary and can be extended -->
    <CrowdResidentDialog
      v-model="editDialog.visible"
      :mode="editDialog.mode"
      :resident="editDialog.resident"
      :saving="editSaving"
      :race-entries="raceEntries"
      :affiliation-entries="affiliationEntries"
      :occupation-entries="occupationEntries"
      :location-options="locationOptions"
      @save="saveEdit"
    />

    <!-- Field dictionary dialog (AI draft, preview, save; manual rows) -->
    <CrowdFieldDictDialog
      v-model="dictDialog.visible"
      :seed="dictDialog.seed"
      :generating="dictDialog.generating"
      :saving="dictDialog.saving"
      @generate="generateFieldDictAI"
      @save="saveFieldDictAll"
    />

    <!-- AI resident generation (SSE progress) and preview confirmation -->
    <CrowdAiGenerateDialog
      v-model="gen.visible"
      v-model:count="gen.count"
      :running="gen.running"
      :generating="gen.generating"
      :total="gen.total"
      :generated="gen.generated"
      :failed-batches="gen.failedBatches"
      :gen-items="gen.preview"
      :has-field-dict="hasFieldDict"
      v-model:preview-visible="preview.visible"
      :preview-items="preview.items"
      :preview-failed-batches="preview.failedBatches"
      :saving="genSaving"
      @start="startGen"
      @confirm="confirmGen"
    />

    <!-- Relation dialog plus the project-wide relation preview -->
    <CrowdRelationDialog
      v-model="relationDialog.visible"
      v-model:mode="relationDialog.mode"
      :crowd-name="relationDialog.crowdName"
      :existing="relationDialog.existing"
      :drafts="relationDialog.drafts"
      :generating="relationDialog.generating"
      :saving="relationDialog.saving"
      v-model:all-visible="allRelPreview.visible"
      :all-items="allRelPreview.items"
      :all-mode="allRelPreview.mode"
      :all-saving="allRelPreview.saving"
      @generate="runRelationAi"
      @add-draft="addRelDraft"
      @remove-draft="removeRelDraft"
      @save="saveCrowdRelations"
      @all-confirm="confirmAllRelations"
    />
  </div>
</template>

<script setup>
/**
 * Ordinary character page.
 *
 * This file assembles the header, environment summary, schedule bar and dialog components.
 * Data and actions live in the crowd composables; child components only render props and
 * emit actions.
 */
import { onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import PageHeader from '@/shared/layout/PageHeader.vue'
import CrowdStatsBar from '../components/CrowdStatsBar.vue'
import CrowdFilterBar from '../components/CrowdFilterBar.vue'
import CrowdResidentTable from '../components/CrowdResidentTable.vue'
import CrowdResidentDialog from '../components/CrowdResidentDialog.vue'
import CrowdFieldDictDialog from '../components/CrowdFieldDictDialog.vue'
import CrowdAiGenerateDialog from '../components/CrowdAiGenerateDialog.vue'
import CrowdRelationDialog from '../components/CrowdRelationDialog.vue'
import { useCrowdResidents } from '../composables/useCrowdResidents'
import { useCrowdSchedule } from '../composables/useCrowdSchedule'
import { useCrowdFieldDict } from '../composables/useCrowdFieldDict'
import { useCrowdGeneration } from '../composables/useCrowdGeneration'
import { useCrowdRelations } from '../composables/useCrowdRelations'

const { t } = useI18n()

const props = defineProps({ projectId: { type: [String, Number], default: null } })
const route = useRoute()
const projectId = props.projectId || route.params.id

// ===== Data and actions; dependencies load, schedule, dictionary, then generation =====
const residents = useCrowdResidents(projectId)
const schedule = useCrowdSchedule(projectId, { loadPage: residents.loadPage, loadEnv: residents.loadEnv })
const fieldDict = useCrowdFieldDict(projectId, {
  runtime: schedule.runtime,
  loadRuntime: schedule.loadRuntime,
  reloadStats: residents.loadStats
})
const generation = useCrowdGeneration(projectId, {
  hasFieldDict: fieldDict.hasFieldDict,
  openFieldDict: fieldDict.openFieldDict,
  reloadPage: residents.loadPage,
  reloadStats: residents.loadStats,
  reloadEnv: residents.loadEnv
})
const relations = useCrowdRelations(projectId)

const {
  list,
  loading,
  total,
  page,
  size,
  selection,
  filters,
  stats,
  envSummary,
  topAffiliations,
  locationOptions,
  editDialog,
  editSaving,
  loadWorldLocations,
  loadPage,
  loadStats,
  loadEnv,
  search,
  resetFilter,
  onSizeChange,
  onPageChange,
  updateFilters,
  onSelectionChange,
  onSortChange,
  onRaceFilterChange,
  openEdit,
  saveEdit,
  doDelete,
  doBatchDelete
} = residents

const {
  scheduleEnabled,
  scheduleSaving,
  runtime,
  scheduling,
  schedulingAi,
  loadRuntime,
  doSchedule,
  toggleSchedule,
  formatTime
} = schedule

const {
  hasFieldDict,
  raceEntries,
  affiliationEntries,
  occupationEntries,
  dictDialog,
  loadFieldDict,
  openFieldDict,
  generateFieldDictAI,
  saveFieldDictAll
} = fieldDict

const { gen, preview, saving: genSaving, openGen, startGen, confirmGen } = generation

const {
  relationDialog,
  allRelPreview,
  relationAllLoading,
  openRelation,
  addRelDraft,
  removeRelDraft,
  runRelationAi,
  saveCrowdRelations,
  openAllRelations,
  confirmAllRelations
} = relations

onMounted(() => {
  loadPage()
  loadStats()
  loadFieldDict()
  loadEnv()
  loadRuntime()
  loadWorldLocations()
})
</script>

<style scoped>
/* Page: header, environment summary, stats bar, then the main panel takes the rest. */
.crowd-view {
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  margin: 0 auto;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
}
.crowd-view :deep(> .page-header) {
  margin-bottom: 0;
  flex: none;
}
/* Header styles come from the global page-header classes. */
.env-alert {
  margin: 0;
  flex: none;
}
.env-title {
  font-weight: 600;
  margin-bottom: 2px;
}
.env-body {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.6;
  white-space: pre-wrap;
}
.crowd-view :deep(.stats-row) {
  flex: none;
}

.crowd-panel {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  padding: 12px 14px 14px;
  background: var(--surface-content, var(--bg-layer-1));
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
}
.schedule-bar {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  flex: none;
  flex-wrap: wrap;
}
.bar-spacer {
  flex: 1 1 auto;
}
.schedule-bar :deep(.el-button + .el-button) {
  margin-left: 0;
}
.crowd-panel :deep(.filter-bar) {
  flex: none;
  margin-bottom: 0;
}
.crowd-panel > .crt {
  flex: 1 1 auto;
  min-height: 0;
}

.muted {
  color: var(--text-secondary);
  font-size: var(--fs-body);
}

/* Narrow screens: the main panel stops filling the height and the table keeps a minimum. */
@media (max-width: 900px) {
  .crowd-view {
    height: auto;
  }
  .crowd-panel {
    min-height: 0;
  }
  .crowd-panel > .crt {
    min-height: 320px;
  }
}
</style>
