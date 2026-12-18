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

  Relation management for one ordinary NPC plus the project-wide relation preview.
  Draft rows are edited in place but owned by the parent; no request is sent from here.
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="t('crowd.relation.title', { name: crowdName })"
    width="760px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <el-alert type="info" :closable="false" show-icon class="cat-tip">
      {{ t('crowd.relation.desc1') }}
      {{ t('crowd.relation.desc2') }}
    </el-alert>
    <div class="rel-ops">
      <el-button size="small" type="primary" :loading="generating" @click="emit('generate')">
        <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;{{ t('crowd.relation.generateAi') }}
      </el-button>
      <el-button size="small" @click="emit('add-draft')">
        <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('crowd.relation.addManual') }}
      </el-button>
      <el-radio-group v-model="modeModel" size="small">
        <el-radio-button value="supplement">{{ t('crowd.relation.supplement') }}</el-radio-button>
        <el-radio-button value="rebuild">{{ t('crowd.relation.rebuild') }}</el-radio-button>
      </el-radio-group>
    </div>

    <div class="rel-sec-title">{{ t('crowd.relation.existing', { count: existing.length }) }}</div>
    <div v-if="existing.length" class="rel-existing">
      <div v-for="(r, i) in existing" :key="i" class="rel-existing-row">
        <el-tag size="small" effect="plain" type="primary">{{ r.type }}</el-tag>
        <span class="rel-text">{{ r.from }} ↔ {{ r.to }}</span>
        <span class="muted rel-desc">{{ r.description || '' }}</span>
      </div>
    </div>
    <div v-else class="muted rel-empty">{{ t('crowd.relation.emptyExisting') }}</div>

    <div class="rel-sec-title">{{ t('crowd.relation.drafts', { count: drafts.length }) }}</div>
    <div v-if="drafts.length" class="rel-drafts">
      <div v-for="d in drafts" :key="d._key" class="rel-draft-row">
        <el-checkbox v-model="d.checked" />
        <el-input v-model="d.from" size="small" :placeholder="t('crowd.relation.placeholderA')" style="width: 130px" />
        <el-input v-model="d.to" size="small" :placeholder="t('crowd.relation.placeholderB')" style="width: 130px" />
        <el-input v-model="d.relationType" size="small" :placeholder="t('crowd.relation.placeholderType')" style="width: 110px" />
        <el-input v-model="d.description" size="small" :placeholder="t('crowd.relation.placeholderDescription')" style="flex: 1" />
        <el-button size="small" text type="danger" @click="emit('remove-draft', d._key)">
          <el-icon><HIcon name="Delete" /></el-icon>
        </el-button>
      </div>
    </div>
    <div v-else class="muted rel-empty">{{ t('crowd.relation.emptyDrafts') }}</div>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">{{ t('common.action.close') }}</el-button>
      <el-button type="primary" :loading="saving" :disabled="!drafts.length" @click="emit('save')"
        >{{ t('crowd.relation.saveButton', { count: checkedCount }) }}</el-button
      >
    </template>
  </el-dialog>

  <!-- Project-wide relation preview and confirmation -->
  <el-dialog
    :model-value="allVisible"
    :title="t('crowd.relation.allPreviewTitle')"
    width="760px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:allVisible', v)"
  >
    <el-alert type="warning" :closable="false" show-icon class="cat-tip">
      {{ t('crowd.relation.allPreviewHint', {
        mode: allMode === 'rebuild' ? t('crowd.relation.modeRebuild') : t('crowd.relation.modeSupplement')
      }) }}
    </el-alert>
    <div class="preview-ops">
      <span class="muted">{{
        t('crowd.relation.selectedAll', { selected: allSelected.length, total: allItems.length })
      }}</span>
    </div>
    <el-table :data="allItems" size="small" max-height="400" @selection-change="onAllSelection">
      <el-table-column type="selection" width="40" />
      <el-table-column prop="from" :label="t('crowd.relation.columnA')" width="140" show-overflow-tooltip />
      <el-table-column prop="to" :label="t('crowd.relation.columnB')" width="140" show-overflow-tooltip />
      <el-table-column prop="relationType" :label="t('crowd.relation.columnType')" width="120" show-overflow-tooltip />
      <el-table-column prop="description" :label="t('crowd.relation.columnDescription')" min-width="180" show-overflow-tooltip />
    </el-table>
    <template #footer>
      <el-button @click="emit('update:allVisible', false)">{{ t('common.action.cancel') }}</el-button>
      <el-button
        type="primary"
        :loading="allSaving"
        :disabled="!allSelected.length"
        @click="emit('all-confirm', allSelected)"
        >{{ t('crowd.relation.confirmAll', { count: allSelected.length }) }}</el-button
      >
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Relation dialog for one NPC and the project-wide relation preview dialog.
 *
 * Checked counts and preview selection are local display state.
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Dialog visibility. */
  modelValue: { type: Boolean, default: false },
  /** Current ordinary NPC name. */
  crowdName: { type: String, default: '' },
  /** Existing relations filtered by name. */
  existing: { type: Array, default: () => [] },
  /** Draft rows; owned by the parent and edited in place. */
  drafts: { type: Array, default: () => [] },
  /** Storage mode: supplement or rebuild. */
  mode: { type: String, default: 'supplement' },
  /** AI generation in progress. */
  generating: { type: Boolean, default: false },
  /** Save in progress. */
  saving: { type: Boolean, default: false },
  /** Project-wide preview dialog visibility. */
  allVisible: { type: Boolean, default: false },
  /** Project-wide preview items. */
  allItems: { type: Array, default: () => [] },
  /** Storage mode for the project-wide preview. */
  allMode: { type: String, default: 'supplement' },
  /** Project-wide save in progress. */
  allSaving: { type: Boolean, default: false }
})

const emit = defineEmits([
  'update:modelValue',
  'update:mode',
  'update:allVisible',
  'generate',
  'add-draft',
  'remove-draft',
  'save',
  'all-confirm'
])

/** Writable storage mode proxy backed by the parent. */
const modeModel = computed({
  get: () => props.mode,
  set: (v) => emit('update:mode', v)
})

/** Number of checked draft rows. */
const checkedCount = computed(() => props.drafts.filter((d) => d.checked).length)

/** Selected rows in the project-wide preview. */
const allSelected = ref([])

/** Project-wide preview selection change. */
function onAllSelection(sel) {
  allSelected.value = sel
}

/** Clear the selection each time the preview opens. */
watch(
  () => props.allVisible,
  (v) => {
    if (v) allSelected.value = []
  }
)
</script>

<style scoped>
.cat-tip {
  margin-bottom: 12px;
}
.rel-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.rel-sec-title {
  font-weight: 600;
  margin: 10px 0 6px;
}
.rel-existing {
  max-height: 200px;
  overflow: auto;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 8px 12px;
}
.rel-existing-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.rel-existing-row:last-child {
  border-bottom: none;
}
.rel-text {
  font-size: var(--fs-body);
}
.muted {
  color: var(--text-secondary);
  font-size: var(--fs-body);
}
.rel-desc {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rel-empty {
  padding: 8px 0;
}
.rel-drafts {
  max-height: 260px;
  overflow: auto;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 8px 12px;
}
.rel-draft-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.rel-draft-row:last-child {
  margin-bottom: 0;
}
.preview-ops {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
</style>
