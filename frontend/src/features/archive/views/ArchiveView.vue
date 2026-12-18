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
  <!-- Wide table with eight columns plus actions, so the page uses the wide shell width. -->
  <PageShell width="wide" fill class="archive-page">
    <!-- Header via PageHeader; export formats share one dropdown. -->
    <PageHeader :title="t('archive.header.title')" :desc="t('archive.header.desc')">
      <template #actions>
        <el-button
          :loading="scanning"
          @click="doScanAge"
          :title="t('archive.header.scanAgeTitle')"
        >
          <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('archive.header.scanAge') }}
        </el-button>
        <el-dropdown trigger="click" @command="doExport">
          <el-button :loading="exporting">
            <el-icon><HIcon name="Download" /></el-icon>&nbsp;{{ t('archive.header.export') }}
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="json">{{ t('archive.header.exportJson') }}</el-dropdown-item>
              <el-dropdown-item command="markdown">{{ t('archive.header.exportMarkdown') }}</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </template>
    </PageHeader>

    <!-- Filters, table and pager sit on one card so the body stays readable on glass themes. -->
    <div class="ar-panel tech-card">
      <div class="ar-filters">
        <el-select
          v-model="filters.characterRef"
          clearable
          filterable
          :placeholder="t('archive.filters.allCharacters')"
          class="ar-f-filter ar-f-char"
          @change="reload"
        >
          <el-option v-for="c in characters" :key="c.id" :label="c.name" :value="npcRef(c.id)" />
        </el-select>
        <el-select v-model="filters.type" clearable :placeholder="t('archive.filters.allTypes')" class="ar-f-filter" @change="reload">
          <el-option v-for="key in typeKeys" :key="key" :label="typeLabel(key)" :value="key" />
        </el-select>
        <el-select v-model="filters.reason" clearable :placeholder="t('archive.filters.allReasons')" class="ar-f-filter" @change="reload">
          <el-option v-for="key in reasonKeys" :key="key" :label="reasonLabel(key)" :value="key" />
        </el-select>
        <el-input
          v-model="filters.keyword"
          clearable
          :placeholder="t('archive.filters.keyword')"
          class="ar-f-filter ar-f-kw"
          @clear="reload"
          @keyup.enter="reload"
        >
          <template #prefix
            ><el-icon><HIcon name="Search" /></el-icon
          ></template>
        </el-input>
        <el-button type="primary" @click="reload">
          <el-icon><HIcon name="Search" /></el-icon>&nbsp;{{ t('archive.filters.query') }}
        </el-button>
      </div>

      <!-- Archive list -->
      <div v-loading="loading" class="ar-body">
        <div class="ar-table-wrap">
          <el-table :data="rows" height="100%" class="ar-table" :empty-text="t('archive.empty')" row-key="id">
            <el-table-column :label="t('archive.columns.content')" min-width="280" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="ar-content">{{ row.content }}</span>
              </template>
            </el-table-column>
            <el-table-column :label="t('archive.columns.type')" width="88" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="typeTag(row.type)" effect="plain">{{
                  typeLabel(row.type) || row.type
                }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('archive.columns.reason')" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="reasonTag(row.archiveReason)" effect="light">{{
                  reasonLabel(row.archiveReason) || row.archiveReason
                }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('archive.columns.owner')" width="120" align="center">
              <template #default="{ row }">
                <span class="ar-ref">{{ refLabel(row.characterRef, characters) }}</span>
              </template>
            </el-table-column>
            <el-table-column :label="t('archive.columns.importance')" width="80" align="center">
              <template #default="{ row }">
                <el-tag size="small" effect="light">{{ row.importanceAtArchive ?? '—' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('archive.columns.archivedAt')" width="150" align="center">
              <template #default="{ row }"
                ><span class="ar-time">{{ fmtTime(row.archivedAt) }}</span></template
              >
            </el-table-column>
            <el-table-column :label="t('archive.columns.state')" width="88" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.restored === 1 ? 'success' : 'info'" effect="plain">
                  {{ row.restored === 1 ? t('archive.state.restored') : t('archive.state.unrestored') }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('archive.columns.actions')" width="132" align="center" fixed="right">
              <template #default="{ row }">
                <el-button size="small" link type="primary" :disabled="row.restored === 1" @click="doRestore(row)"
                  >{{ t('archive.actions.restore') }}</el-button
                >
                <el-button size="small" link type="danger" @click="doDelete(row)">{{ t('archive.actions.delete') }}</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- Pager fixed at the bottom of the card; the table scrolls above it. -->
        <div class="ar-pager">
          <el-pagination
            v-model:current-page="page"
            v-model:page-size="size"
            :total="total"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next, jumper"
            @current-change="load"
            @size-change="reload"
          />
        </div>
      </div>
    </div>
  </PageShell>
</template>

<script setup>
/**
 * Memory archive page.
 *
 * Lists and searches project-level cold-storage archives with filters, restore, soft delete,
 * export and a manual aged-memory scan. Archived text stays searchable and restorable but is not
 * injected into daily prompts. Character filters reuse /api/worlds/{id}/characters.
 */
import { ref, reactive, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchCharacters,
  fetchArchives,
  restoreArchive,
  deleteArchive,
  scanAgeArchive,
  exportArchives
} from '@/shared/api'
// Shared identity helper
import { npcRef, npcIdOf } from '@/shared/npcRef'
// Shared page skeleton
import PageShell from '@/shared/layout/PageShell.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'

const route = useRoute()
const { t } = useI18n()
const projectId = Number(route.params.id)

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)
const scanning = ref(false)
const exporting = ref(false)
const characters = ref([])

const filters = reactive({ characterRef: '', type: '', reason: '', keyword: '' })

// Label lookups
const typeKeys = ['semantic', 'episodic', 'reflection', 'plan', 'core', 'working']
const reasonKeys = ['age', 'superseded', 'downgraded', 'evicted', 'manual']

function typeLabel(key) {
  return typeKeys.includes(key) ? t(`archive.types.${key}`) : key || ''
}

function reasonLabel(key) {
  return reasonKeys.includes(key) ? t(`archive.reasons.${key}`) : key || ''
}

function typeTag(t) {
  return (
    { semantic: 'primary', episodic: 'success', reflection: 'warning', plan: 'info', core: 'danger', working: 'info' }[
      t
    ] || ''
  )
}
function reasonTag(r) {
  return (
    { age: 'info', superseded: 'warning', downgraded: 'success', evicted: 'danger', manual: 'primary' }[r] || 'info'
  )
}
function refLabel(ref, chars) {
  if (!ref) return t('archive.ownerProject')
  // Archive owner refs use npc:{id}; special and ordinary characters share one id space.
  const id = npcIdOf(ref)
  if (id != null) {
    const c = chars.find((x) => x.id === id)
    return c ? c.name : ref
  }
  return ref
}
function fmtTime(t) {
  if (!t) return '—'
  const d = new Date(t)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

async function loadChars() {
  try {
    characters.value = await fetchCharacters(projectId)
  } catch (_) {
    characters.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (filters.characterRef) params.characterRef = filters.characterRef
    if (filters.type) params.type = filters.type
    if (filters.reason) params.reason = filters.reason
    if (filters.keyword && filters.keyword.trim()) params.keyword = filters.keyword.trim()
    const data = await fetchArchives(projectId, params)
    rows.value = data.list || []
    total.value = data.total || 0
  } catch (e) {
    ElMessage.error(e.message || t('archive.messages.loadFailed'))
  } finally {
    loading.value = false
  }
}

function reload() {
  page.value = 1
  load()
}

async function doRestore(row) {
  try {
    await ElMessageBox.confirm(
      t('archive.confirm.restoreMessage', {
        owner: refLabel(row.characterRef, characters),
        type: typeLabel(row.type) || row.type
      }),
      t('archive.confirm.restoreTitle'),
      { type: 'warning' }
    )
  } catch (_) {
    return
  }
  try {
    const r = await restoreArchive(row.id)
    ElMessage.success(
      t('archive.confirm.restored', {
        target:
          r.sourceTable === 'actor_core_memory'
            ? t('archive.confirm.restoreTargetCore')
            : t('archive.confirm.restoreTargetLongTerm'),
        id: r.createdId
      })
    )
    await load()
  } catch (e) {
    ElMessage.error(e.message || t('archive.messages.restoreFailed'))
  }
}

async function doDelete(row) {
  try {
    await ElMessageBox.confirm(t('archive.confirm.deleteMessage'), t('archive.confirm.deleteTitle'), {
      type: 'warning'
    })
  } catch (_) {
    return
  }
  try {
    await deleteArchive(row.id)
    ElMessage.success(t('archive.confirm.deleted'))
    await load()
  } catch (e) {
    ElMessage.error(e.message || t('archive.messages.deleteFailed'))
  }
}

async function doScanAge() {
  scanning.value = true
  try {
    const r = await scanAgeArchive(projectId)
    ElMessage.success(t('archive.confirm.scanDone', { count: r.archived }))
    await load()
  } catch (e) {
    ElMessage.error(e.message || t('archive.messages.scanFailed'))
  } finally {
    scanning.value = false
  }
}

/** Trigger a browser download for an export blob. */
function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(new Blob([blob]))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
}

async function doExport(format) {
  exporting.value = true
  try {
    const params = { format }
    if (filters.characterRef) params.characterRef = filters.characterRef
    const blob = await exportArchives(projectId, params)
    const ext = format === 'markdown' ? 'md' : 'json'
    downloadBlob(blob, `memory-archive-${projectId}.${ext}`)
    ElMessage.success(t('archive.confirm.exportStarted'))
  } catch (e) {
    ElMessage.error(e.message || t('archive.messages.exportFailed'))
  } finally {
    exporting.value = false
  }
}

onMounted(() => {
  loadChars()
  load()
})
</script>

<style scoped>
/* Page: header plus a full-height card that fills the remaining height; the page does not scroll. */
.archive-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
}
.archive-page :deep(.page-header) {
  margin-bottom: 0;
  flex: none;
}
/* Filters, table and pager share one card so the body stays readable on glass themes. */
.ar-panel {
  flex: 1 1 auto;
  min-height: 0;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
}
.ar-filters {
  display: flex;
  gap: var(--space-2, 8px);
  flex-wrap: wrap;
  align-items: center;
  flex: none;
}
.ar-f-filter {
  width: 150px;
}
.ar-f-char {
  width: 170px;
}
.ar-f-kw {
  width: 220px;
  flex: 1 1 220px;
}
.ar-body {
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  flex: 1 1 auto;
  min-height: 0;
}
.ar-table-wrap {
  flex: 1 1 auto;
  min-height: 0;
}
.ar-table {
  width: 100%;
}
.ar-content {
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.ar-ref {
  font-size: var(--fs-body);
  color: var(--text-secondary);
}
.ar-time {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
  color: var(--text-secondary);
  font-size: var(--fs-body);
}
.ar-pager {
  display: flex;
  justify-content: flex-end;
  flex: none;
}

/* Narrow screens: the card stops forcing full height and the table scrolls with the page. */
@media (max-width: 900px) {
  .archive-page {
    height: auto;
  }
  .ar-panel {
    min-height: 0;
  }
  .ar-body {
    min-height: 320px;
  }
  .ar-f-filter {
    width: 100%;
    flex: 1 1 140px;
  }
}
</style>
