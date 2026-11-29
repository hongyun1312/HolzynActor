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
    <!-- 页头 -->
    <PageHeader title="普通型人群" desc="普通居民名单与调度">
      <template #actions>
        <el-button :loading="relationAllLoading" @click="openAllRelations">
          <el-icon><HIcon name="Connection" /></el-icon>&nbsp;为全部普通 NPC 生成关系
        </el-button>
        <el-button @click="openFieldDict">
          <el-icon><HIcon name="FolderOpened" /></el-icon>&nbsp;字段字典
        </el-button>
        <el-button type="primary" @click="openGen">
          <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;AI 生成居民
        </el-button>
      </template>
    </PageHeader>

    <!-- 环境摘要 -->
    <el-alert v-if="envSummary" class="env-alert" type="success" :closable="false" show-icon>
      <template #title>
        <div class="env-title">当前居民环境</div>
        <div class="env-body">{{ envSummary }}</div>
      </template>
    </el-alert>

    <!-- 统计条（主/次分类字段分布） -->
    <CrowdStatsBar :stats="stats" :top-affiliations="topAffiliations" />

    <!-- 主面板：调度条（状态）+ 筛选条 + 表格 + 分页，整块吃掉剩余高度。
         改前三者各自占一整行、表格再往下排，页面只能整体滚动，1440×960 下分页永远落在折叠线之外。 -->
    <div class="crowd-panel">
      <div class="schedule-bar">
        <el-switch v-model="scheduleEnabled" :loading="scheduleSaving" @change="toggleSchedule" />
        <span class="muted">定时调度（每 5 分钟程序化推进全部居民状态）</span>
        <span v-if="runtime.lastScheduleAt" class="muted">· 最近 {{ formatTime(runtime.lastScheduleAt) }}</span>
        <span class="bar-spacer"></span>
        <el-button :loading="scheduling" @click="doSchedule(false)">
          <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;程序化调度
        </el-button>
        <el-button type="warning" :loading="schedulingAi" @click="doSchedule(true)">
          <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;AI 两级调度
        </el-button>
      </div>

      <!-- 筛选条（全部字段可筛：性别/种族/次级种族/归属/职业/所在地/年龄区间/关键词） -->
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

      <!-- 居民表格（新字段列，全部字段可排序：后端排序白名单） -->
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

    <!-- /编辑居民对话框（含次级种族，字段取自字段字典可手动补充） -->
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

    <!-- 字段字典管理对话框（AI 一次性拟定 → 预览确认 → 整体保存；手动增删） -->
    <CrowdFieldDictDialog
      v-model="dictDialog.visible"
      :seed="dictDialog.seed"
      :generating="dictDialog.generating"
      :saving="dictDialog.saving"
      @generate="generateFieldDictAI"
      @save="saveFieldDictAll"
    />

    <!-- AI 生成居民对话框（SSE 进度）+ 生成结果预览确认对话框 -->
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

    <!-- 关系管理对话框（查看现有关系 + AI 生成 + 手动增删 + 批量入库）+ 全部普通 NPC 关系预览确认 -->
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
 * 普通型人群页（项目级， 分类体系重构后）。
 * <p>职责：普通型 NPC 的表格化管理——新字段列（名称/性别/种族/次级种族/年龄/归属/职业/所在地/详情/关系/操作），
 * 全部字段可筛选可排序（走后端 NpcQuery + sortBy/sortDir 白名单）+ 关键词 + 分页；
 * 标准字段数据（字段字典）管理（AI 一次性拟定 → 预览确认【字段树含出处 + 主次分类字段选择】→ 整体保存；
 * 手动增删行）；统计按主/次分类字段分布 + 归属分布；AI 分批生成（SSE 逐条 + 前置校验字段字典）；
 * 普通 NPC 关系单独生成（复用角色关系生成流程，写 actor_character_relation，可查看/手动增删）；
 * 两级 AI 调度（项目级按主次分类字段分组 + 归属下发指令 → 归属级合并执行）/ 程序化调度 / 定时开关 / 环境摘要。</p>
 * <p>数据来源：/api/worlds/{id}/ordinary-npcs 系列接口 + /api/worlds/{id}/character-relations。</p>
 * <p>拆分注（纯提取）：页面只剩「页头 + 环境摘要 + 调度条」与子组件的装配；列表/筛选/统计/增删改在
 * useCrowdResidents，调度在 useCrowdSchedule，字段字典在 useCrowdFieldDict，AI 生成在 useCrowdGeneration
 * （SSE 留在 composable），关系在 useCrowdRelations；展示拆到 components/ 下的 7 个组件，
 * 子组件只有 props/emits，不发请求。节点顺序、class 名、文案与拆分前一致。</p>
 */
import { onMounted } from 'vue'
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

const props = defineProps({ projectId: { type: [String, Number], default: null } })
const route = useRoute()
const projectId = props.projectId || route.params.id

// ===== 数据与动作（依赖按「取数 → 调度 → 字段字典 → 生成」顺序显式接线；请求全在 composable 内） =====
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
/* 整页：页头 → 环境摘要 → 统计条 → 主面板（吃掉剩余高度）。
   页面不滚动，表格在面板内滚动、分页贴面板底（改前整页滚动，分页永远在折叠线以下）。 */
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
/* 页头样式由全局类 .page-header/.page-title/.page-desc/.page-actions 提供 */
.env-alert {
  margin: 0;
  flex: none;
}
.env-title {
  font-weight: 600;
  margin-bottom: 2px;
}
.env-body {
  font-size: 0.85rem;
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
  border-radius: var(--radius-md, 12px);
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
  font-size: 0.8rem;
}

/* 窄屏：主面板不再强行整高，表格给最小高度（避免手机上只剩两行） */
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
