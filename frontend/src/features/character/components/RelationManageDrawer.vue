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

  RelationManageDrawer: ledger view of the raw backend relationship table, including
  unmerged bidirectional records, for manual CRUD.
-->
<template>
  <el-drawer
    :model-value="visible"
    :title="t('character.topology.manage.title')"
    size="680px"
    @update:model-value="(v) => emit('update:visible', v)"
  >
    <div class="rel-drawer">
      <div class="rel-drawer-ops">
        <el-button type="primary" size="small" @click="emit('create')">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('character.topology.manage.add') }}
        </el-button>
        <span class="rel-drawer-hint">{{ t('character.topology.manage.hint') }}</span>
      </div>
      <el-table :data="rows" size="small" max-height="60vh" :empty-text="t('character.topology.manage.empty')">
        <el-table-column :label="t('character.topology.manage.from')" min-width="90" show-overflow-tooltip>
          <template #default="{ row }">{{ row.fromName || '—' }}</template>
        </el-table-column>
        <el-table-column :label="t('character.topology.manage.relation')" width="132">
          <template #default="{ row }">
            <span class="rel-type" :style="{ color: colorForType(row.relationType) }">{{ row.relationType || t('character.topology.manage.unknown') }}</span>
            <div class="rel-state">{{ relStateText(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column :label="t('character.topology.manage.to')" min-width="90" show-overflow-tooltip>
          <template #default="{ row }">{{ row.toName || '—' }}</template>
        </el-table-column>
        <el-table-column :label="t('character.topology.manage.affinity')" width="64" align="center">
          <template #default="{ row }">
            <span class="rel-aff" :class="affinityTone(row.affinity)">{{ formatAffinity(row.affinity) }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="t('character.topology.manage.trust')" width="56" align="center">
          <template #default="{ row }">{{ row.trust ?? 0 }}</template>
        </el-table-column>
        <el-table-column :label="t('character.topology.manage.lastInteraction')" width="84" align="center">
          <template #default="{ row }">{{ freshnessLabel(row.lastInteractionAt) }}</template>
        </el-table-column>
        <el-table-column :label="t('character.topology.manage.actions')" width="172" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="emit('edit', row)">{{ t('character.topology.manage.edit') }}</el-button>
            <el-button link type="warning" size="small" :loading="refiningId === row.id" @click="emit('refine', row)">{{ t('character.topology.manage.refine') }}</el-button>
            <el-button link type="danger" size="small" @click="emit('remove', row)">{{ t('character.topology.manage.delete') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </el-drawer>
</template>

<script setup>
/**
 * Relationship management drawer. Presentational only: the workbench owns the
 * open state, rows and refinement state, and handles all writes.
 */
import { useI18n } from 'vue-i18n'
import { colorForType } from '../topology/lib/relationPalette.js'
import { formatAffinity, affinityTone } from '../topology/lib/relationFormat.js'
import { freshnessLabel as relativeFreshness, relationStateLabel } from '../topology/lib/topologyLabels.js'

const { t } = useI18n()
const freshnessLabel = (iso) => relativeFreshness(t, iso)

defineProps({
  /** Whether the drawer is open. */
  visible: { type: Boolean, default: false },
  /** Raw relationship rows from the backend. */
  rows: { type: Array, default: () => [] },
  /** Relationship id being refined. */
  refiningId: { type: [Number, String], default: null }
})

const emit = defineEmits(['update:visible', 'create', 'edit', 'refine', 'remove'])

/** State label for the relationship column. */
function relStateText(row) {
  if (row.affinity == null && row.trust == null) return t('character.topology.relationState.unformed')
  const localized = row.relationState ? relationStateLabel(t, row.relationState) : ''
  return localized || row.relationStateLabel || ''
}
</script>

<style scoped>
/* Relationship management drawer */
.rel-drawer { display: flex; flex-direction: column; gap: 10px; }
.rel-drawer-ops { display: flex; align-items: center; gap: 10px; flex-shrink: 0; }
.rel-drawer-hint { font-size: var(--fs-meta); color: var(--text-tertiary); }
.rel-type { font-weight: 600; font-size: var(--fs-body); }
.rel-state { font-size: var(--fs-meta); color: var(--text-tertiary); margin-top: 1px; }
.rel-aff { font-weight: 600; font-size: var(--fs-body-sm); }
.rel-aff.pos { color: #10b981; }
.rel-aff.neg { color: #ef4444; }
</style>
