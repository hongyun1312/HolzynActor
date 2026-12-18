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

  Crowd filter bar. Filter state belongs to the parent; this component only emits actions.
  Dropdown options are derived from the field dictionary entries passed in.
-->
<template>
  <!-- Two rows: search and query/reset first, then all field filters. -->
  <div class="filter-bar">
    <div class="fb-row fb-row-main">
      <el-input
        v-model="keywordModel"
        :placeholder="t('crowd.filter.keywordPlaceholder')"
        clearable
        class="fb-keyword"
        @keyup.enter="emit('search')"
        @clear="emit('search')"
      >
        <template #prefix
          ><el-icon><HIcon name="Search" /></el-icon
        ></template>
      </el-input>
      <el-button type="primary" @click="emit('search')">{{ t('common.action.query') }}</el-button>
      <el-button @click="emit('reset')">{{ t('common.action.reset') }}</el-button>
      <span class="fb-spacer"></span>
      <el-button type="danger" plain :disabled="!selectionCount" @click="emit('batch-delete')">
        {{ t('crowd.filter.batchDelete', { count: selectionCount }) }}
      </el-button>
    </div>

    <div class="fb-row">
      <el-select
        v-model="genderModel"
        :placeholder="t('crowd.fields.gender')"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 96px"
        @change="emit('search')"
      >
        <el-option v-for="g in genderOptions" :key="g" :label="genderLabel(g)" :value="g" />
      </el-select>
      <el-select
        v-model="raceModel"
        :placeholder="t('crowd.fields.race')"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 104px"
        @change="emit('race-change')"
      >
        <el-option v-for="r in raceOptions" :key="r" :label="r" :value="r" />
      </el-select>
      <el-select
        v-model="subRaceModel"
        :placeholder="t('crowd.fields.subRace')"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 112px"
        :disabled="!filters.race"
        @change="emit('search')"
      >
        <el-option v-for="s in subRaceOptions" :key="s" :label="s" :value="s" />
      </el-select>
      <el-select
        v-model="affiliationModel"
        :placeholder="t('crowd.fields.affiliation')"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 132px"
        @change="emit('search')"
      >
        <el-option v-for="a in affiliationOptions" :key="a" :label="a" :value="a" />
      </el-select>
      <el-select
        v-model="occupationModel"
        :placeholder="t('crowd.fields.occupation')"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 108px"
        @change="emit('search')"
      >
        <el-option v-for="o in occupationOptions" :key="o" :label="o" :value="o" />
      </el-select>
      <el-select
        v-model="locationModel"
        :placeholder="t('crowd.fields.location')"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 112px"
        @change="emit('search')"
      >
        <el-option v-for="l in locationOptions" :key="l" :label="l" :value="l" />
      </el-select>
      <span class="fb-age">
        <span class="muted">{{ t('crowd.fields.age') }}</span>
        <el-input-number
          v-model="ageMinModel"
          :min="0"
          :max="10000"
          controls-position="right"
          :placeholder="t('crowd.filter.unlimited')"
          style="width: 92px"
        />
        <span class="muted">~</span>
        <el-input-number
          v-model="ageMaxModel"
          :min="0"
          :max="10000"
          controls-position="right"
          :placeholder="t('crowd.filter.unlimited')"
          style="width: 92px"
        />
      </span>
    </div>
  </div>
</template>

<script setup>
/**
 * Filter bar: every resident field, age range and keyword, plus query, reset and batch delete.
 *
 * Filter state is replaced as a whole through update:filters.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { GENDER_OPTIONS, genderLabel, unique } from '../crowdMeta'

const { t } = useI18n()

const props = defineProps({
  /** Filter model owned by the parent. */
  filters: { type: Object, required: true },
  /** Race entries with level1 and level2 values. */
  raceEntries: { type: Array, default: () => [] },
  /** Affiliation entries. */
  affiliationEntries: { type: Array, default: () => [] },
  /** Occupation entries. */
  occupationEntries: { type: Array, default: () => [] },
  /** Location candidates from the world and existing residents. */
  locationOptions: { type: Array, default: () => [] },
  /** Selected row count for the batch delete button. */
  selectionCount: { type: Number, default: 0 }
})

const emit = defineEmits(['search', 'reset', 'race-change', 'batch-delete', 'update:filters'])

/** Gender values shared with the resident dialog. */
const genderOptions = GENDER_OPTIONS

/** Build a readable and writable model that replaces the whole filter object. */
function filterModel(key) {
  return computed({
    get: () => props.filters[key],
    set: (v) => emit('update:filters', { ...props.filters, [key]: v })
  })
}

const genderModel = filterModel('gender')
const raceModel = filterModel('race')
const subRaceModel = filterModel('subRace')
const affiliationModel = filterModel('affiliation')
const occupationModel = filterModel('occupation')
const locationModel = filterModel('location')
const ageMinModel = filterModel('ageMin')
const ageMaxModel = filterModel('ageMax')
const keywordModel = filterModel('keyword')

/** Filter dropdown options derived from the field dictionary. */
const raceOptions = computed(() => unique(props.raceEntries.map((r) => r.level1)))
const subRaceOptions = computed(() =>
  unique(
    props.raceEntries
      .filter((r) => !props.filters.race || r.level1 === props.filters.race)
      .map((r) => r.level2)
      .filter(Boolean)
  )
)
const affiliationOptions = computed(() => unique(props.affiliationEntries.map((r) => r.level1)))
const occupationOptions = computed(() => unique(props.occupationEntries.map((r) => r.level1)))
</script>

<style scoped>
.filter-bar {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 14px;
}
.fb-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.fb-keyword {
  width: 260px;
}
.fb-spacer {
  flex: 1 1 auto;
}
.fb-age {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.fb-row :deep(.el-button + .el-button) {
  margin-left: 0;
}
.muted {
  color: var(--text-secondary);
  font-size: var(--fs-body);
}
/* Narrow screens: the search box spans the row. */
@media (max-width: 900px) {
  .fb-keyword {
    width: 100%;
  }
}
</style>
