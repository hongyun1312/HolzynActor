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

  Crowd resident table and pager. Display only; selection, sorting, relations, editing,
  deletion and paging are emitted to the parent.
-->
<template>
  <!-- Vertical flex keeps the table in the remaining height and the pager at the bottom. -->
  <div class="crt">
    <el-table
      v-loading="loading"
      :data="list"
      height="100%"
      size="default"
      border
      stripe
      @selection-change="(sel) => emit('selection-change', sel)"
      @sort-change="(payload) => emit('sort-change', payload)"
      :empty-text="t('crowd.table.empty')"
    >
      <el-table-column type="selection" width="44" />
      <el-table-column prop="name" :label="t('crowd.fields.name')" width="92" sortable="custom" show-overflow-tooltip />
      <el-table-column prop="gender" :label="t('crowd.fields.gender')" width="68" sortable="custom" />
      <!-- Race and subrace share one column to leave room for character details. -->
      <el-table-column prop="race" :label="t('crowd.fields.race')" width="130" sortable="custom" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.race || '—' }}</span>
          <span v-if="row.subRace" class="cell-sub"> · {{ row.subRace }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="age" :label="t('crowd.fields.age')" width="68" sortable="custom" />
      <el-table-column prop="affiliation" :label="t('crowd.fields.affiliation')" width="100" sortable="custom" show-overflow-tooltip />
      <el-table-column prop="occupation" :label="t('crowd.fields.occupation')" width="96" sortable="custom" show-overflow-tooltip />
      <el-table-column :label="t('crowd.fields.location')" width="108" sortable="custom" prop="location" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.location">{{ row.location }}</span>
          <span v-else>—</span>
          <!-- Match marker; the explanation lives in the title attribute. -->
          <span v-if="row.locationId" class="loc-ok" :title="t('crowd.table.located')">✓</span>
        </template>
      </el-table-column>
      <!-- Character details wrap to two lines; hover shows the full text. -->
      <el-table-column :label="t('crowd.fields.detail')" min-width="176">
        <template #default="{ row }">
          <span v-if="row.detail" class="cell-detail" :title="row.detail">{{ row.detail }}</span>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column :label="t('crowd.fields.status')" width="72">
        <template #default="{ row }">
          <el-tag size="small" :type="stateType(row.state)" effect="plain">{{ stateText(row.state) }}</el-tag>
        </template>
      </el-table-column>
      <!-- Actions: relation and generate plus an overflow menu for edit and delete. -->
      <el-table-column :label="t('crowd.fields.actions')" width="144" fixed="right">
        <template #default="{ row }">
          <div class="row-ops">
            <el-button size="small" text type="primary" @click="emit('relation-view', row)">{{ t('crowd.fields.relation') }}</el-button>
            <el-button
              size="small"
              text
              type="warning"
              :loading="row._relLoading"
              @click="emit('relation-generate', row)"
            >
              {{ t('crowd.fields.generate') }}
            </el-button>
            <el-dropdown trigger="click" placement="bottom-end" class="row-more" @command="(c) => onRowCommand(c, row)">
              <el-button size="small" text class="row-more-btn" :title="t('crowd.fields.more')">⋯</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="edit">{{ t('crowd.fields.edit') }}</el-dropdown-item>
                  <el-dropdown-item command="delete" divided>{{ t('crowd.fields.delete') }}</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <!-- Pager -->
    <div class="pager">
      <el-pagination
        layout="total, sizes, prev, pager, next"
        :total="total"
        :page-size="size"
        :current-page="page"
        :page-sizes="[10, 20, 50, 100]"
        background
        @size-change="(s) => emit('size-change', s)"
        @current-change="(p) => emit('page-change', p)"
      />
    </div>
  </div>
</template>

<script setup>
/**
 * Resident table and pager.
 *
 * List data, loading state and paging cursors are props; actions are emitted.
 */
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Current page rows. */
  list: { type: Array, default: () => [] },
  /** Table loading state. */
  loading: { type: Boolean, default: false },
  /** Total row count. */
  total: { type: Number, default: 0 },
  /** Current page. */
  page: { type: Number, default: 1 },
  /** Page size. */
  size: { type: Number, default: 20 }
})

const emit = defineEmits([
  'selection-change',
  'sort-change',
  'edit',
  'delete',
  'relation-view',
  'relation-generate',
  'size-change',
  'page-change'
])

/**
 * Resident state label.
 *
 * Old codes such as work, eat and sleep are still present in stored data. Unknown
 * codes are shown raw; blank states fall back to idle instead of an empty tag.
 */
function stateText(s) {
  const map = {
    idle: 'crowd.status.idle',
    walk: 'crowd.status.walk',
    walking: 'crowd.status.walk',
    stop: 'crowd.status.stop',
    talk: 'crowd.status.talk',
    rest: 'crowd.status.rest',
    sleeping: 'crowd.status.sleeping',
    sleep: 'crowd.status.sleeping',
    work: 'crowd.status.work',
    working: 'crowd.status.work',
    eat: 'crowd.status.eat',
    eatting: 'crowd.status.eat',
    move: 'crowd.status.move'
  }
  const text = map[s]
  if (text) return t(text)
  return typeof s === 'string' && s.trim() ? s : t('crowd.status.idle')
}

/** Overflow menu actions. */
function onRowCommand(command, row) {
  if (command === 'edit') emit('edit', row)
  else if (command === 'delete') emit('delete', row)
}

/** Resident state tag type. */
function stateType(s) {
  return { idle: 'info', walk: 'primary', stop: 'success', talk: 'warning', rest: 'info' }[s] || 'info'
}
</script>

<style scoped>
.crt {
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  min-height: 0;
  flex: 1 1 auto;
}
.crt :deep(.el-table) {
  flex: 1 1 auto;
  min-height: 0;
}
/* Row actions stay on one line without the default button spacing. */
.row-ops {
  display: flex;
  align-items: center;
  gap: 2px;
  white-space: nowrap;
}
.row-ops :deep(.el-button + .el-button) {
  margin-left: 0;
}
.row-ops :deep(.el-button.is-text) {
  padding: 0 4px;
}
.cell-sub {
  color: var(--text-secondary);
}
.loc-ok {
  margin-left: 4px;
  font-size: var(--fs-meta);
  font-weight: 700;
  color: var(--el-color-success, #67c23a);
  cursor: help;
}
.cell-detail {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: var(--fs-body);
  line-height: 1.5;
  color: var(--text-secondary);
}
.row-more {
  margin-left: 2px;
}
.row-more-btn {
  padding: 0 4px !important;
  font-weight: 700;
  letter-spacing: 1px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  flex: none;
}
</style>
