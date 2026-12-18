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
  <div v-loading="loading" class="wg-pane">
    <div class="wg-toolbar tech-card">
      <el-select v-model="characterModel" size="small" clearable filterable :placeholder="t('observe.relation.placeholder')" class="wg-select is-inline" @change="reloadRelations">
        <el-option v-for="c in allCharacters" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-select v-model="limitModel" size="small" class="wg-select is-narrow">
        <el-option :value="100" :label="t('observe.relation.limit', { count: 100 })" />
        <el-option :value="300" :label="t('observe.relation.limit', { count: 300 })" />
        <el-option :value="0" :label="t('observe.common.all')" />
      </el-select>
      <span class="wg-dim">{{
        t('observe.relation.countSummary', { total: relationsCount, shown: relationRows.length })
      }}</span>
    </div>
    <el-table v-if="relationRows.length" :data="relationRows" size="small" class="wg-table is-page">
      <el-table-column :label="t('observe.relation.columnFrom')" min-width="120">
        <template #default="{ row }">
          {{ row.fromName }}<span class="wg-dim"> · {{ row.fromRef }}</span>
          <el-tag v-if="isPlayerRef(row.fromRef)" size="small" type="success" effect="light" class="wg-player-tag">{{ t('observe.common.player') }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="" width="46" align="center">
        <template #default>→</template>
      </el-table-column>
      <el-table-column :label="t('observe.relation.columnTo')" min-width="120">
        <template #default="{ row }">
          {{ row.toName }}<span class="wg-dim"> · {{ row.toRef }}</span>
          <el-tag v-if="isPlayerRef(row.toRef)" size="small" type="success" effect="light" class="wg-player-tag">{{ t('observe.common.player') }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="relationType" :label="t('observe.relation.columnRelation')" width="120" />
      <el-table-column prop="affinity" :label="t('observe.relation.columnAffinity')" width="90" sortable />
      <el-table-column prop="trust" :label="t('observe.relation.columnTrust')" width="90" sortable />
      <el-table-column prop="relationState" :label="t('observe.relation.columnStatus')" width="120" show-overflow-tooltip />
      <el-table-column prop="description" :label="t('observe.relation.columnDescription')" min-width="200" show-overflow-tooltip />
    </el-table>
    <div v-else class="wg-empty">{{ t('observe.relation.empty') }}</div>
  </div>
</template>

<script setup>
/**
 * Relation facet for the world graph page: character filter and relation table.
 *
 * Totals and rendered rows are derived by the page composable.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** All characters for the filter dropdown. */
  allCharacters: { type: Array, default: () => [] },
  /** Total relation edges. */
  relationsCount: { type: Number, default: 0 },
  /** Rendered relation rows after the cap. */
  relationRows: { type: Array, default: () => [] },
  /** Loading state. */
  loading: { type: Boolean, default: false },
  /** Character filter. */
  relationCharacterId: { type: [Number, String], default: null },
  /** Row cap; 0 shows all. */
  relationLimit: { type: Number, default: 100 },
  /** Player reference resolver for row highlighting. */
  isPlayerRef: { type: Function, required: true }
})

const emit = defineEmits(['update:relationCharacterId', 'update:relationLimit', 'reload-relations'])

/** Character filter backed directly by page state. */
const characterModel = computed({
  get: () => props.relationCharacterId,
  set: (v) => emit('update:relationCharacterId', v)
})
/** Row cap backed directly by page state. */
const limitModel = computed({
  get: () => props.relationLimit,
  set: (v) => emit('update:relationLimit', v)
})

/** Reload relations when the character filter changes. */
function reloadRelations() {
  emit('reload-relations')
}
</script>

<style scoped>
.wg-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}

/* ===== Toolbar ===== */
.wg-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  flex-wrap: wrap;
}
.wg-select {
  width: 100%;
}
.wg-select.is-inline {
  width: 200px;
}
.wg-select.is-narrow {
  width: 140px;
}

/* ===== Relation table ===== */
.wg-table {
  width: 100%;
}
.wg-table.is-page {
  background: var(--bg-layer-1);
  border-radius: var(--radius-md);
  padding: 4px;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}
.wg-player-tag {
  margin-left: 6px;
}
.wg-empty {
  padding: 22px 0;
  text-align: center;
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
}
</style>
