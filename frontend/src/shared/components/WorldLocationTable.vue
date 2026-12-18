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
  <div class="world-location-table">
    <!-- Toolbar: count, AI extraction, edit and save -->
    <div class="loc-toolbar">
      <el-tag size="small" type="info" effect="plain">{{
        t('common.worldLocation.count', { count: list.length })
      }}</el-tag>
      <span v-if="extracting" class="loc-extracting"
        ><el-icon class="is-loading"><HIcon name="Loading" /></el-icon
        >{{ t('common.worldLocation.extracting', { count: extractCount }) }}</span
      >
      <div class="loc-toolbar-right">
        <!-- AI extraction needs persisted geography text, so it only appears with a projectId -->
        <el-button v-if="extractable && !editing" size="small" :loading="extracting" @click="doExtract">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('common.worldLocation.extract') }}
        </el-button>
        <el-button v-if="editable && !editing" size="small" type="primary" plain @click="startEdit">{{
          t('common.action.edit')
        }}</el-button>
        <template v-if="editing">
          <el-button size="small" type="primary" :loading="saving" @click="saveEdit">{{
            t('common.action.save')
          }}</el-button>
          <el-button size="small" @click="cancelEdit">{{ t('common.action.cancel') }}</el-button>
        </template>
      </div>
    </div>

    <!-- Table, in read only and edit form -->
    <el-table v-if="list.length > 0" :data="list" border size="small" style="width: 100%">
      <el-table-column :label="t('common.worldLocation.columnName')" min-width="130">
        <template #default="{ row }">
          <el-input
            v-if="editing"
            v-model="row.name"
            :placeholder="t('common.worldLocation.namePlaceholder')"
            maxlength="100"
          />
          <span v-else class="loc-name">{{ row.name || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column :label="t('common.worldLocation.columnType')" width="110">
        <template #default="{ row }">
          <el-input
            v-if="editing"
            v-model="row.type"
            :placeholder="t('common.worldLocation.typePlaceholder')"
            maxlength="50"
          />
          <el-tag v-else size="small" effect="plain" type="info">{{ row.type || '—' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column :label="t('common.worldLocation.columnIntro')" min-width="280">
        <template #default="{ row }">
          <el-input
            v-if="editing"
            v-model="row.intro"
            type="textarea"
            :rows="2"
            maxlength="2000"
            :placeholder="t('common.worldLocation.introPlaceholder')"
          />
          <span v-else class="loc-intro">{{ row.intro || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column :label="t('common.worldLocation.columnImportance')" width="90" align="center">
        <template #default="{ row }">
          <el-input-number
            v-if="editing"
            v-model="row.importance"
            :min="1"
            :max="5"
            size="small"
            controls-position="right"
            style="width: 82px"
          />
          <el-tag v-else size="small" :type="impType(row.importance)">{{ row.importance ?? 3 }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="editing" :label="t('common.text.actions')" width="90" align="center">
        <template #default="{ $index }">
          <el-button
            size="small"
            text
            type="danger"
            :title="t('common.worldLocation.removeTitle')"
            @click="removeRow($index)"
          >
            <el-icon><HIcon name="Delete" /></el-icon>
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- Empty state explains how to start, since the table is part of worldview editing -->
    <div v-if="list.length === 0 && !editing" class="loc-empty">
      <EmptyState
        size="page"
        icon="ic_gallery_map_all"
        :title="t('common.worldLocation.emptyTitle')"
        :desc="t('common.worldLocation.emptyDesc')"
        :primary-text="editable ? t('common.worldLocation.emptyAdd') : ''"
        :secondary-text="extractable ? t('common.worldLocation.emptyExtract') : ''"
        @primary="startEdit"
        @secondary="doExtract"
      />
    </div>

    <!-- Edit mode appends new rows here -->
    <div v-if="editing" class="loc-add">
      <el-button size="small" @click="addRow"
        ><el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('common.worldLocation.add') }}</el-button
      >
      <span class="loc-hint">{{ t('common.worldLocation.addHint') }}</span>
    </div>
  </div>
</template>

<script setup>
/**
 * Worldview place table, reused by the world detail places tab, the worldview editor and the new project
 * parse preview.
 *
 * With a projectId it runs in persisted mode: rows load from /world-locations on mount, edits save through
 * a batch replace, and AI extraction appends places found in the stored geography text. Without one it runs
 * in draft mode: the list binds through v-model, edits stay local and no request is made.
 *
 * Data comes from /api/worlds/{id}/world-locations, which travels with the .holzyn export.
 */
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchWorldLocations, batchSaveWorldLocations } from '@/shared/api'
// Shared SSE client, so framing and error classification stay identical across streams
import { extractWorldLocationsRun } from '@/shared/api/worldLocationRun'
import EmptyState from '@/shared/components/EmptyState.vue'

const { t } = useI18n()

const props = defineProps({
  /** Project id; present means persisted mode, absent means draft mode bound with v-model */
  projectId: { type: [String, Number], default: null },
  /** Draft mode list, mirrored from the parent; ignored in persisted mode */
  modelValue: { type: Array, default: () => [] },
  /** Whether the edit entry point shows */
  editable: { type: Boolean, default: true },
  /** Whether AI extraction shows; it only takes effect in persisted mode */
  extractable: { type: Boolean, default: true }
})
const emit = defineEmits(['update:modelValue'])

const list = ref([])
const editing = ref(false)
const saving = ref(false)
const extracting = ref(false)
const extractCount = ref(0) // Places streamed in by the running extraction, shown row by row

/** Draft mode: keep a local copy in step with the parent list */
watch(
  () => props.modelValue,
  (v) => {
    if (!props.projectId) list.value = (v || []).map((r) => ({ ...r }))
  },
  { immediate: true, deep: true }
)

/** Persisted mode: load on mount */
async function load() {
  if (!props.projectId) return
  try {
    list.value = await fetchWorldLocations(props.projectId)
  } catch (e) {
    ElMessage.error(e.message || t('common.worldLocation.message.loadFailed'))
  }
}

/** Draft mode: push local edits back through v-model */
function syncParent() {
  if (!props.projectId)
    emit(
      'update:modelValue',
      list.value.map((r) => ({ ...r }))
    )
}

function startEdit() {
  editing.value = true
}

/** Cancel: persisted mode rereads the database, draft mode falls back to the parent list */
function cancelEdit() {
  editing.value = false
  if (props.projectId) load()
  else list.value = (props.modelValue || []).map((r) => ({ ...r }))
}

function addRow() {
  list.value.push({ name: '', type: '', intro: '', importance: 3 })
  syncParent()
}

function removeRow(i) {
  list.value.splice(i, 1)
  syncParent()
}

/** Persisted mode batch replaces; draft mode only drops rows without a name and syncs */
async function saveEdit() {
  const items = list.value.filter((r) => r.name && String(r.name).trim())
  if (props.projectId) {
    saving.value = true
    try {
      list.value = await batchSaveWorldLocations(props.projectId, items)
      ElMessage.success(t('common.worldLocation.message.saved', { count: items.length }))
    } catch (e) {
      ElMessage.error(e.message || t('common.worldLocation.message.saveFailed'))
    } finally {
      saving.value = false
    }
  } else {
    list.value = items
    syncParent()
  }
  editing.value = false
}

/**
 * Stream AI extraction over the stored geography text, appending each place as it arrives. The backend
 * deduplicates by name before the merge. Events are start, location, done and error.
 */
let mounted = true
onBeforeUnmount(() => {
  mounted = false
})

async function doExtract() {
  if (!props.projectId) return
  extracting.value = true
  extractCount.value = 0
  try {
    await extractWorldLocationsRun(props.projectId, {
      onLocation: (data) => {
        if (mounted && data && typeof data === 'object') {
          // Append as they come: existing places stay first, new ones keep generation order
          list.value = [
            ...list.value,
            { name: data.name, type: data.type, intro: data.intro, importance: data.importance }
          ]
          extractCount.value++
        }
      },
      onDone: (done) => {
        if (mounted) {
          if (done) {
            ElMessage.success(t('common.worldLocation.message.extractDone', { total: done.total, added: done.added }))
          } else {
            ElMessage.success(t('common.worldLocation.message.extractDoneShort'))
          }
        }
      },
      onError: (err) => {
        if (!mounted) return
        ElMessage.error(err?.message || t('common.worldLocation.message.extractFailed'))
        if (props.projectId) load()
      }
    })
    if (mounted && extractCount.value === 0) ElMessage.info(t('common.worldLocation.message.extractEmpty'))
  } catch (e) {
    if (!mounted) return
    ElMessage.error(e.message || t('common.worldLocation.message.extractFailed'))
    // Reread once on failure so the table does not keep a half applied batch
    if (props.projectId) await load()
  } finally {
    extracting.value = false
  }
}

/** Importance tag colour */
function impType(v) {
  return v >= 4 ? 'danger' : v >= 3 ? 'warning' : 'info'
}

onMounted(load)
</script>

<style scoped>
.world-location-table {
  width: 100%;
}
.loc-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.loc-toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
}
.loc-extracting {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.loc-name {
  font-weight: 600;
  color: var(--text-primary);
}
.loc-intro {
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}
.loc-empty {
  padding: 4px 0;
}
.loc-add {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 10px;
}
.loc-hint {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
</style>
