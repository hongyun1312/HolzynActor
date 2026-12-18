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

  One row per model: name, role, context, enabled and actions, plus the header and the two
  empty states. Extracted from the settings page with no behaviour change. The component
  issues no requests; role changes, context edits, toggles and menu commands are emitted.
-->
<template>
  <div class="pm-legend">
    <span>{{ t('settings.modelApi.table.colModel') }}</span>
    <span>{{ t('settings.modelApi.table.colRole') }}</span>
    <span>{{ t('settings.modelApi.table.colCtx') }}</span>
    <span class="pm-enable">{{ t('settings.modelApi.table.colEnabled') }}</span>
    <span></span>
  </div>
  <div class="pm-rows">
    <div v-for="m in visibleModels" :key="m.id" class="pm-row">
      <span class="pm-name-cell">
        <span class="pm-name mono" :title="m.remark ? m.name + ' (' + m.remark + ')' : m.name">{{ m.name }}</span>
        <el-tag v-if="m.isDefault === 1" size="small" type="primary" effect="light" class="pm-def">
          {{ t('settings.modelApi.default') }}
        </el-tag>
        <span v-if="isBusy(m)" class="pm-saving">{{ t('settings.modelApi.table.saving') }}</span>
      </span>
      <el-select
        :model-value="m.role || 'text'"
        size="small"
        class="pm-role"
        :disabled="!!isBusy(m)"
        @change="(role) => emit('role-change', m, role)"
      >
        <el-option v-for="role in roleOrder" :key="role" :label="roleLabel(role)" :value="role" />
      </el-select>
      <el-input
        :model-value="drafts[modelKey(m)]"
        size="small"
        class="pm-ctx"
        :placeholder="t('settings.modelApi.table.ctxPlaceholder')"
        :disabled="!!isBusy(m)"
        @update:model-value="(text) => emit('ctx-input', modelKey(m), text)"
        @change="(text) => emit('ctx-change', m, text)"
      />
      <el-switch
        :model-value="m.enabled === 1"
        size="small"
        :disabled="!!isBusy(m)"
        @change="(val) => emit('model-toggle', m, val)"
      />
      <el-dropdown trigger="click" @command="(cmd) => emit('model-command', cmd, m)">
        <button type="button" class="icon-btn" :title="t('settings.modelApi.more')">
          <span class="dots">···</span>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="test">{{ t('settings.modelApi.table.testConnection') }}</el-dropdown-item>
            <el-dropdown-item v-if="m.isDefault !== 1" command="default">
              {{ t('settings.modelApi.table.setRoleDefault') }}
            </el-dropdown-item>
            <el-dropdown-item command="edit" divided>{{
              t('settings.modelApi.table.editNameRemark')
            }}</el-dropdown-item>
            <el-dropdown-item command="delete" divided>{{ t('settings.modelApi.table.deleteModel') }}</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
    <div v-if="!models.length" class="pm-empty muted">{{ t('settings.modelApi.table.empty') }}</div>
    <div v-else-if="!visibleModels.length" class="pm-empty muted">
      {{ t('settings.modelApi.table.filteredEmpty', { label: roleLabel(roleFilter) }) }}
    </div>
  </div>
</template>

<script setup>
/**
 * One row per model, showing role, context window, enabled state and an overflow menu.
 *
 * Every prop is read only; role changes, context edits, toggles and menu commands are all
 * emitted. The context drafts are owned by the page because a reload resets them, so this
 * component only displays and reports them.
 */
import { computed } from 'vue'
import { t } from '@/i18n'
import { roleOrder, roleLabel } from '../modelApiMeta'

const props = defineProps({
  /** Stable provider key, used for draft keys and the row busy flag */
  providerKey: { type: String, default: '' },
  /** Every model under the provider, before filtering */
  models: { type: Array, default: () => [] },
  /** Active role filter, empty for all */
  roleFilter: { type: String, default: '' },
  /** Context window drafts keyed by `providerKey:modelId` */
  drafts: { type: Object, default: () => ({}) },
  /** Key of the row currently saving; only a matching key counts as busy */
  busyKey: { type: String, default: '' }
})

const emit = defineEmits(['role-change', 'ctx-input', 'ctx-change', 'model-toggle', 'model-command'])

/** Rows to display, narrowed by the role filter */
const visibleModels = computed(() => {
  if (!props.roleFilter) return props.models
  return props.models.filter((m) => (m.role || 'text') === props.roleFilter)
})

/** Draft key for one row, matching the page's ctxKey */
function modelKey(m) {
  return `${props.providerKey}:${m?.id}`
}

/** Whether this row is saving */
function isBusy(m) {
  return !!props.busyKey && props.busyKey === modelKey(m)
}
</script>

<style scoped>
/* Single row model table */
.pm-legend,
.pm-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 104px 112px 46px 30px;
  align-items: center;
  gap: 8px;
}
.pm-legend {
  padding: 6px 6px 4px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  border-bottom: 1px solid var(--border-l1);
}
.pm-enable {
  text-align: center;
}
.pm-rows {
  display: flex;
  flex-direction: column;
}
.pm-row {
  padding: 4px 6px;
  border-radius: var(--radius-md);
  min-height: 38px;
}
.pm-row:hover {
  background: var(--bg-layer-2, rgba(0, 0, 0, 0.03));
}
.pm-name-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.pm-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.pm-def {
  flex-shrink: 0;
}
.pm-saving {
  flex-shrink: 0;
  font-size: var(--fs-meta);
  color: var(--text-placeholder);
}
.pm-role,
.pm-ctx {
  width: 100%;
}
.pm-empty {
  padding: 10px 6px 6px;
}

/* Overflow button, duplicated here because scoped styles do not cross components */
.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  padding: 0;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  line-height: 1;
}
.icon-btn:hover {
  color: var(--brand-primary, #165dff);
  border-color: var(--brand-primary, #165dff);
}
.icon-btn .dots {
  font-size: var(--fs-subtitle);
  letter-spacing: 1px;
}

.muted {
  color: var(--text-placeholder);
  font-size: var(--fs-body);
}
.mono {
  font-family: var(--font-mono, ui-monospace, SFMono-Regular, Consolas, monospace);
}
</style>
