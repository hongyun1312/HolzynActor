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

  Resident create/edit dialog. Form state lives here; the parent only selects the row,
  mode and saving state, and receives the cleaned payload on save.
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="mode === 'create' ? t('crowd.dialog.createTitle') : t('crowd.dialog.editTitle', { name: form.name })"
    width="680px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <el-form ref="editFormRef" :model="form" :rules="editRules" label-width="92px">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="t('crowd.fields.name')" prop="name">
            <el-input v-model="form.name" maxlength="50" :placeholder="t('crowd.dialog.namePlaceholder')" />
          </el-form-item>
        </el-col>
        <el-col :span="6">
          <el-form-item :label="t('crowd.fields.gender')">
            <el-select v-model="form.gender" clearable filterable allow-create default-first-option style="width: 100%">
              <el-option v-for="g in genderOptions" :key="g" :label="genderLabel(g)" :value="g" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="6">
          <el-form-item :label="t('crowd.fields.age')">
            <el-input-number v-model="form.age" :min="0" :max="10000" controls-position="right" style="width: 100%" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="t('crowd.fields.race')">
            <el-select
              v-model="form.race"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
              @change="onFormRaceChange"
            >
              <el-option v-for="r in raceOptions" :key="r" :label="r" :value="r" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="t('crowd.fields.subRace')">
            <el-select
              v-model="form.subRace"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
              :disabled="!form.race"
            >
              <el-option v-for="s in formSubRaceOptions" :key="s" :label="s" :value="s" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="t('crowd.fields.affiliation')">
            <el-select
              v-model="form.affiliation"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
            >
              <el-option v-for="a in affiliationOptions" :key="a" :label="a" :value="a" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="t('crowd.fields.occupation')">
            <el-select
              v-model="form.occupation"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
            >
              <el-option v-for="o in occupationOptions" :key="o" :label="o" :value="o" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item :label="t('crowd.fields.currentLocation')">
        <el-select v-model="form.location" clearable filterable allow-create default-first-option style="width: 100%">
          <el-option v-for="l in locationOptions" :key="l" :label="l" :value="l" />
        </el-select>
      </el-form-item>
      <el-form-item :label="t('crowd.fields.detail')">
        <el-input
          v-model="form.detail"
          type="textarea"
          :rows="4"
          maxlength="4000"
          show-word-limit
          :placeholder="t('crowd.dialog.detailPlaceholder')"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">{{ t('common.action.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" @click="submit">{{ t('common.action.save') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Resident create/edit dialog.
 *
 * Keeping the form here means the parent only tracks the active row; the save payload
 * conversion (empty string to undefined) stays with the form.
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { GENDER_OPTIONS, genderLabel, unique } from '../crowdMeta'

const { t } = useI18n()

const props = defineProps({
  /** Dialog visibility. */
  modelValue: { type: Boolean, default: false },
  /** create or edit. */
  mode: { type: String, default: 'create' },
  /** Row being edited, or null when creating. */
  resident: { type: Object, default: null },
  /** Saving state owned by the parent. */
  saving: { type: Boolean, default: false },
  /** Race entries for the race and subrace options. */
  raceEntries: { type: Array, default: () => [] },
  /** Affiliation entries. */
  affiliationEntries: { type: Array, default: () => [] },
  /** Occupation entries. */
  occupationEntries: { type: Array, default: () => [] },
  /** Location candidates from the world and existing residents. */
  locationOptions: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:modelValue', 'save'])

/** Gender values shared with the filter bar. */
const genderOptions = GENDER_OPTIONS

const editFormRef = ref(null)
const form = ref(blankForm())
const editRules = computed(() => ({
  name: [{ required: true, message: t('crowd.dialog.nameRequired'), trigger: 'blur' }]
}))

/** Race options from level1 entries. */
const raceOptions = computed(() => unique(props.raceEntries.map((r) => r.level1)))
/** Affiliation options. */
const affiliationOptions = computed(() => unique(props.affiliationEntries.map((r) => r.level1)))
/** Occupation options. */
const occupationOptions = computed(() => unique(props.occupationEntries.map((r) => r.level1)))

/** Subrace options for the selected race. */
const formSubRaceOptions = computed(() => {
  const race = form.value.race
  if (!race) return []
  return unique(
    props.raceEntries
      .filter((r) => r.level1 === race)
      .map((r) => r.level2)
      .filter(Boolean)
  )
})

/** Initialize the form whenever the dialog opens or the row changes. */
watch(
  () => [props.modelValue, props.resident, props.mode],
  () => {
    if (props.modelValue) initForm()
  }
)

/** Empty form; age stays null. */
function blankForm() {
  return {
    name: '',
    gender: '',
    race: '',
    subRace: '',
    age: null,
    affiliation: '',
    location: '',
    occupation: '',
    detail: ''
  }
}

/** Initialize the form from the edited row. */
function initForm() {
  if (props.mode === 'create') {
    form.value = blankForm()
    return
  }
  const row = props.resident || {}
  form.value = {
    name: row.name || '',
    gender: row.gender || '',
    race: row.race || '',
    subRace: row.subRace || '',
    age: row.age,
    affiliation: row.affiliation || '',
    location: row.location || '',
    occupation: row.occupation || '',
    detail: row.detail || ''
  }
}

/** Clear the subrace when the race changes. */
function onFormRaceChange() {
  form.value.subRace = ''
}

/** Validate and convert the form into a save payload (empty strings become undefined). */
async function submit() {
  try {
    await editFormRef.value.validate()
  } catch (_) {
    // Keep the same visible failure message as the parent save flow.
    ElMessage.error(t('crowd.dialog.saveFailed'))
    return
  }
  const f = form.value
  emit('save', {
    name: f.name,
    gender: f.gender || undefined,
    race: f.race || undefined,
    subRace: f.subRace || undefined,
    age: f.age,
    affiliation: f.affiliation || undefined,
    location: f.location || undefined,
    occupation: f.occupation || undefined,
    detail: f.detail || undefined
  })
}
</script>
