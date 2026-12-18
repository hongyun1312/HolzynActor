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

  Field dictionary dialog. Rows and classification fields are local edit state;
  the parent supplies an initial snapshot and handles generation and saving.
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="mode === 'preview' ? t('crowd.dict.previewTitle') : t('crowd.dict.manageTitle')"
    width="820px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <el-alert type="info" :closable="false" show-icon class="cat-tip">
      {{ t('crowd.dict.desc1') }}
      {{ t('crowd.dict.desc2') }}
    </el-alert>
    <el-alert v-if="mode === 'preview'" type="warning" :closable="false" show-icon class="cat-tip">
      {{ t('crowd.dict.previewHintBefore') }}<strong>{{ t('crowd.dict.replaceWord') }}</strong>{{ t('crowd.dict.previewHintAfter') }}
    </el-alert>
    <div class="cat-ops">
      <el-button type="primary" :loading="generating" @click="emit('generate')">
        <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;{{ mode === 'preview' ? t('crowd.dict.reGenerate') : t('crowd.dict.aiDraft') }}
      </el-button>
      <el-button :loading="saving" @click="submitSave">
        <el-icon><HIcon name="FolderOpened" /></el-icon>&nbsp;{{ mode === 'preview' ? t('crowd.dict.confirmSave') : t('crowd.dict.saveCurrent') }}
      </el-button>
      <span class="muted">{{ t('crowd.dict.total', { count: fieldDictTotal }) }}</span>
    </div>
    <div class="classify-row">
      <span class="classify-label">{{ t('crowd.dict.primaryField') }}</span>
      <el-select v-model="primaryField" style="width: 150px">
        <el-option v-for="o in CLASSIFY_FIELD_OPTIONS" :key="o.value" :label="fieldLabel(o.value)" :value="o.value" />
      </el-select>
      <span class="classify-label">{{ t('crowd.dict.secondaryField') }}</span>
      <el-select v-model="secondaryField" style="width: 150px">
        <el-option v-for="o in CLASSIFY_FIELD_OPTIONS" :key="o.value" :label="fieldLabel(o.value)" :value="o.value" />
      </el-select>
    </div>
    <!-- Field tree: races (with subraces), affiliations, occupations -->
    <div class="dict-group" v-for="grp in DICT_GROUPS" :key="grp.field">
      <div class="dict-group-title">
        {{ fieldGroupTitle(grp.field) }}
        <span class="muted dict-count">{{ t('crowd.dict.groupCount', { count: rows[grp.field].length }) }}</span>
        <el-button size="small" text type="primary" @click="addDictRow(grp.field)">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('common.action.add') }}
        </el-button>
      </div>
      <div class="dict-table">
        <div v-for="row in rows[grp.field]" :key="row._key" class="dict-row">
          <el-input
            v-model="row.level1"
            size="small"
            maxlength="50"
            :placeholder="
              grp.field === 'race'
                ? t('crowd.dict.placeholderRace')
                : grp.field === 'affiliation'
                  ? t('crowd.dict.placeholderAffiliation')
                  : t('crowd.dict.placeholderOccupation')
            "
            style="width: 180px"
          />
          <el-input
            v-if="grp.field === 'race'"
            v-model="row.level2"
            size="small"
            maxlength="50"
            :placeholder="t('crowd.dict.placeholderSubRace')"
            style="width: 170px"
          />
          <el-input
            v-model="row.source"
            size="small"
            maxlength="1000"
            :placeholder="t('crowd.dict.placeholderSource')"
            style="flex: 1"
          />
          <el-button size="small" text type="danger" @click="removeDictRow(grp.field, row)">
            <el-icon><HIcon name="Delete" /></el-icon>
          </el-button>
        </div>
        <EmptyState v-if="!rows[grp.field].length" size="inline" :title="t('crowd.dict.empty')" />
      </div>
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">{{ t('common.action.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Field dictionary dialog.
 *
 * The defaulted primary and secondary fields follow the current selection, so they
 * are resolved in applySeed; managed snapshots already contain defaults from the parent.
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import EmptyState from '@/shared/components/EmptyState.vue'
import { CLASSIFY_FIELD_OPTIONS, DICT_GROUPS, fieldGroupTitle, fieldLabel } from '../crowdMeta'

const { t } = useI18n()

const props = defineProps({
  /** Dialog visibility. */
  modelValue: { type: Boolean, default: false },
  /** Initial snapshot; a new object per open or AI draft. */
  seed: { type: Object, default: null },
  /** AI draft in progress. */
  generating: { type: Boolean, default: false },
  /** Save in progress. */
  saving: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'generate', 'save'])

/** manage shows saved data; preview shows an AI draft awaiting confirmation. */
const mode = ref('manage')
const primaryField = ref('')
const secondaryField = ref('')
const rows = ref({ race: [], affiliation: [], occupation: [] })

/** Total dictionary entries. */
const fieldDictTotal = computed(() => DICT_GROUPS.reduce((n, g) => n + rows.value[g.field].length, 0))

/** Reset edit state when the dialog opens or a new draft arrives. */
watch(
  () => [props.modelValue, props.seed],
  () => {
    if (props.modelValue && props.seed) applySeed(props.seed)
  }
)

/** Apply the parent snapshot using shallow row copies. */
function applySeed(seed) {
  mode.value = seed.mode || 'manage'
  rows.value = {
    race: cloneRows(seed.rows?.race),
    affiliation: cloneRows(seed.rows?.affiliation),
    occupation: cloneRows(seed.rows?.occupation)
  }
  if (mode.value === 'preview') {
    // Preview: fall back to the current selection and keep primary and secondary different.
    primaryField.value = seed.primaryField || primaryField.value || 'race'
    secondaryField.value = seed.secondaryField || secondaryField.value || 'affiliation'
    if (primaryField.value === secondaryField.value) {
      secondaryField.value = CLASSIFY_FIELD_OPTIONS.find((o) => o.value !== primaryField.value)?.value || 'affiliation'
    }
  } else {
    // Managed snapshot: take the parent defaults as-is.
    primaryField.value = seed.primaryField || 'race'
    secondaryField.value = seed.secondaryField || 'affiliation'
  }
}

/** Shallow-copy a row list. */
function cloneRows(list) {
  return (list || []).map((r) => ({ ...r }))
}

/** Add a row in the given field group. */
function addDictRow(field) {
  rows.value[field].push({
    _key: `new-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    field,
    level1: '',
    level2: '',
    source: ''
  })
}

/** Remove a row. */
function removeDictRow(field, row) {
  rows.value[field] = rows.value[field].filter((r) => r._key !== row._key)
}

/** Validate and emit the save payload. */
function submitSave() {
  const primary = primaryField.value
  const secondary = secondaryField.value
  if (!primary || !secondary) {
    ElMessage.warning(t('crowd.dict.warnPrimary'))
    return
  }
  if (primary === secondary) {
    ElMessage.warning(t('crowd.dict.warnSame'))
    return
  }
  const fields = { race: [], affiliation: [], occupation: [] }
  for (const grp of DICT_GROUPS) {
    for (const row of rows.value[grp.field]) {
      const level1 = String(row.level1 || '').trim()
      if (!level1) continue
      fields[grp.field].push({
        field: grp.field,
        level1,
        level2: grp.field === 'race' ? String(row.level2 || '').trim() || null : null,
        source: String(row.source || '').trim() || undefined
      })
    }
  }
  if (!fields.race.length || !fields.affiliation.length) {
    ElMessage.warning(t('crowd.dict.warnRequired'))
    return
  }
  emit('save', { primaryField: primary, secondaryField: secondary, fields })
}
</script>

<style scoped>
.cat-tip {
  margin-bottom: 12px;
}
.cat-ops {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.muted {
  color: var(--text-secondary);
  font-size: var(--fs-body);
}
.classify-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.classify-label {
  color: var(--text-secondary);
  font-size: var(--fs-body);
}
.dict-group {
  margin-bottom: 14px;
}
.dict-group-title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-weight: 600;
  margin-bottom: 6px;
}
.dict-count {
  font-weight: 400;
}
.dict-table {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 8px;
}
.dict-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.dict-row:last-child {
  margin-bottom: 0;
}
</style>
