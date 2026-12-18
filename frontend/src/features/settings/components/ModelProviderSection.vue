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

  One card per provider: head, pending import panel, model rows and footer. Extracted from
  the settings page with no behaviour change. The component issues no requests; testing,
  fetching endpoint models, bulk import and provider edit or delete are all emitted upward.
-->
<template>
  <section class="pv-card">
    <header class="pv-head">
      <button
        type="button"
        class="pv-chev-btn"
        :title="collapsed ? t('settings.modelApi.expand') : t('settings.modelApi.collapse')"
        @click="emit('collapse-toggle')"
      >
        <span class="pv-chev" :class="{ open: !collapsed }"></span>
      </button>
      <div class="pv-id">
        <span class="pv-name">{{ provider.name }}</span>
        <el-tag v-if="provider.isDefault === 1" size="small" type="primary" effect="light">
          {{ t('settings.modelApi.default') }}
        </el-tag>
        <el-tag v-if="isUserScope && projectMode" size="small" type="info" effect="plain">
          {{ t('settings.modelApi.userScope') }}
        </el-tag>
        <el-tag v-if="provider.enabled !== 1" size="small" type="warning" effect="plain">
          {{ t('settings.modelApi.disabled') }}
        </el-tag>
      </div>
      <div class="pv-meta">
        <span class="mono">{{ hostOf(provider.baseUrl) }}</span>
        <span class="sep">·</span>
        <span>{{
          t('settings.modelApi.keyValue', { value: provider.apiKeyMasked || t('settings.modelApi.keyUnset') })
        }}</span>
        <span class="sep">·</span>
        <span>{{ t('settings.modelApi.modelCount', { count: models.length }) }}</span>
      </div>
      <div class="pv-actions">
        <el-button size="small" :loading="testing" @click="emit('test')">
          <el-icon><HIcon name="Connection" /></el-icon>&nbsp;{{ t('settings.modelApi.test') }}
        </el-button>
        <el-button size="small" @click="emit('edit')">{{ t('settings.modelApi.edit') }}</el-button>
        <el-dropdown trigger="click" @command="(cmd) => emit('provider-command', cmd)">
          <button type="button" class="icon-btn" :title="t('settings.modelApi.more')">
            <el-icon><HIcon name="MoreFilled" /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-if="canSetDefault" command="default">
                {{ t('settings.modelApi.setDefault') }}
              </el-dropdown-item>
              <el-dropdown-item command="delete" divided>{{ t('settings.modelApi.deleteProvider') }}</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>

    <div v-show="!collapsed" class="pv-body">
      <!-- Pending import panel: expands here after a successful fetch instead of opening
           another dialog. Each row carries a role guessed from the name and a context
           window, and the ticked rows are added in one go. -->
      <div v-if="remote" class="imp">
        <div class="imp-head">
          <span class="imp-title">
            {{
              pendingCount
                ? t('settings.modelApi.import.titlePending', { count: remote.ids.length, pending: pendingCount })
                : t('settings.modelApi.import.title', { count: remote.ids.length })
            }}
          </span>
          <span class="imp-hint muted">{{ t('settings.modelApi.import.hint') }}</span>
          <div class="imp-actions">
            <el-button link size="small" @click="emit('toggle-all')">
              {{ allChecked ? t('settings.modelApi.import.clearAll') : t('settings.modelApi.import.selectAll') }}
            </el-button>
            <el-button size="small" @click="emit('close-remote')">
              {{ t('settings.modelApi.import.collapse') }}
            </el-button>
            <el-button
              size="small"
              type="primary"
              :loading="importing"
              :disabled="!checkedCount"
              @click="emit('import')"
            >
              {{
                checkedCount
                  ? t('settings.modelApi.import.addSelectedCount', { count: checkedCount })
                  : t('settings.modelApi.import.addSelected')
              }}
            </el-button>
          </div>
        </div>
        <div class="imp-rows">
          <div v-for="r in remoteRows" :key="r.name" class="imp-row">
            <el-checkbox v-model="r.checked" />
            <span class="imp-name mono" :title="r.name">{{ r.name }}</span>
            <el-select v-model="r.role" size="small" class="imp-role">
              <el-option v-for="role in roleOrder" :key="role" :label="roleLabel(role)" :value="role" />
            </el-select>
            <el-input
              v-model="r.ctx"
              size="small"
              class="imp-ctx"
              :placeholder="t('settings.modelApi.import.ctxPlaceholder')"
            />
          </div>
          <div v-if="!pendingCount" class="imp-none muted">{{ t('settings.modelApi.import.none') }}</div>
        </div>
      </div>

      <!-- One row per model: name, role, context, enabled and actions, with the actions
           folded into an overflow menu so they never overlap the information -->
      <ModelTable
        :provider-key="providerKey"
        :models="models"
        :role-filter="roleFilter"
        :drafts="drafts"
        :busy-key="busyKey"
        @role-change="(m, role) => emit('role-change', m, role)"
        @ctx-input="(key, text) => emit('ctx-input', key, text)"
        @ctx-change="(m, text) => emit('ctx-change', m, text)"
        @model-toggle="(m, enabled) => emit('model-toggle', m, enabled)"
        @model-command="(cmd, m) => emit('model-command', cmd, m)"
      />

      <footer class="pv-foot">
        <el-button size="small" :loading="fetching" @click="emit('fetch')">
          <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('settings.modelApi.footer.fetchRemote') }}
        </el-button>
        <el-button size="small" type="primary" @click="emit('add-model')">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('settings.modelApi.footer.addModel') }}
        </el-button>
        <span class="pv-foot-hint muted">{{ roleSummary }}</span>
      </footer>
    </div>
  </section>
</template>

<script setup>
/**
 * Provider card, one per provider.
 *
 * Every prop is read only: the provider itself, the pending panel state, the per action
 * loading flags and the context drafts all come from the page. Collapse, the role summary,
 * host parsing and the user level check are pure display mapping and stay local. Requests
 * are always emitted upward, so this component imports no api module.
 */
import { computed } from 'vue'
import { t } from '@/i18n'
import { roleOrder, roleLabel, roleShort, modelList, countByRole } from '../modelApiMeta'
import ModelTable from './ModelTable.vue'

const props = defineProps({
  /** Provider list row, including _scope, _projectId and models */
  provider: { type: Object, required: true },
  /** Stable provider key such as `user:1` or `project:3`, used for draft keys and busy checks */
  providerKey: { type: String, default: '' },
  /** Project mode, where the default of a user level row belongs to global settings */
  projectMode: { type: Boolean, default: false },
  /** Active role filter, empty for all, passed through to the model table */
  roleFilter: { type: String, default: '' },
  /** Whether the model area is collapsed */
  collapsed: { type: Boolean, default: false },
  /** Pending panel state, null when collapsed */
  remote: { type: Object, default: null },
  /** Pending rows, already excluding same-name models of this provider */
  remoteRows: { type: Array, default: () => [] },
  /** Pending row count */
  pendingCount: { type: Number, default: 0 },
  /** Ticked pending row count */
  checkedCount: { type: Number, default: 0 },
  /** Whether every pending row is ticked */
  allChecked: { type: Boolean, default: false },
  /** Connectivity test in flight */
  testing: { type: Boolean, default: false },
  /** Endpoint model fetch in flight */
  fetching: { type: Boolean, default: false },
  /** Bulk import in flight */
  importing: { type: Boolean, default: false },
  /** Key of the row currently saving inline */
  busyKey: { type: String, default: '' },
  /** Context window drafts keyed by `providerKey:modelId` */
  drafts: { type: Object, default: () => ({}) }
})

const emit = defineEmits([
  'collapse-toggle',
  'test',
  'edit',
  'provider-command',
  'fetch',
  'close-remote',
  'toggle-all',
  'import',
  'add-model',
  'role-change',
  'ctx-input',
  'ctx-change',
  'model-toggle',
  'model-command'
])

/** Models under this provider; the API may omit them */
const models = computed(() => modelList(props.provider))

/** Row scope: user or project */
function scopeOfRow(row) {
  return row._scope === 'user' ? 'user' : 'project'
}

/** Whether this row is user level, which never carries a default and is tagged as such */
const isUserScope = computed(() => scopeOfRow(props.provider) === 'user')

/** Host of the Base URL for the card summary, falling back to the raw value */
function hostOf(baseUrl) {
  if (!baseUrl) return '—'
  try {
    return new URL(baseUrl).host
  } catch (_) {
    return baseUrl
  }
}

/** Default can only be set on a non-default row, and never on a user level row in project mode */
const canSetDefault = computed(() => props.provider.isDefault !== 1 && !(props.projectMode && isUserScope.value))

/** Footer summary, for example "Text 2 · Embedding 1 · Decision 0" */
const roleSummary = computed(() =>
  roleOrder.map((r) => `${roleShort(r)} ${countByRole(props.provider, r)}`).join(' · ')
)
</script>

<style scoped>
/* Provider card */
.pv-card {
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  overflow: hidden;
}
.pv-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 12px;
  flex-wrap: wrap;
}
.pv-chev-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: pointer;
  color: var(--text-secondary);
}
/* CSS chevron because HIcon maps ArrowDown and ArrowUp to the drawer glyph */
.pv-chev {
  display: inline-block;
  width: 7px;
  height: 7px;
  border-right: 1.6px solid currentColor;
  border-bottom: 1.6px solid currentColor;
  transform: rotate(-45deg);
  transition: transform var(--duration-hover) var(--ease-standard);
  margin-bottom: 2px;
}
.pv-chev.open {
  transform: rotate(45deg);
  margin-bottom: -2px;
}
.pv-id {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.pv-name {
  font-weight: 600;
  color: var(--text-primary);
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pv-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex: 1 1 220px;
  font-size: var(--fs-body);
  color: var(--text-secondary);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.pv-meta .sep {
  opacity: 0.5;
}
.pv-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: auto;
  flex-shrink: 0;
}
.pv-body {
  padding: 0 12px 12px;
}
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

/* Pending list */
/* The panel uses a more solid surface than the card plus an accent dashed border, because
   rows of inputs over a light glass background lose contrast against the scene behind. */
.imp {
  margin: 2px 0 10px;
  padding: 8px 10px 6px;
  border: 1px dashed var(--brand-primary, #165dff);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
.imp-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.imp-title {
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.imp-hint {
  flex: 1 1 200px;
}
.imp-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: auto;
}
.imp-rows {
  max-height: 232px;
  overflow: auto;
  margin-top: 6px;
}
.imp-row {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr) 108px 132px;
  align-items: center;
  gap: 8px;
  padding: 2px 0;
}
.imp-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--fs-body);
}
.imp-none {
  padding: 4px 0 2px;
}

/* Footer */
.pv-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--border-l1);
  flex-wrap: wrap;
}
.pv-foot-hint {
  margin-left: auto;
  color: var(--text-secondary);
}

.muted {
  color: var(--text-placeholder);
  font-size: var(--fs-body);
}
.mono {
  font-family: var(--font-mono, ui-monospace, SFMono-Regular, Consolas, monospace);
}

/* Phone portrait: the header line is host, key mask and model count in one nowrap row, which ran
   a couple of pixels past the card and cut the last item. It wraps here instead. */
html[data-viewport='phone'] .pv-meta {
  flex: 1 1 100%;
  flex-wrap: wrap;
  white-space: normal;
  overflow: visible;
}
html[data-viewport='phone'] .pv-name {
  max-width: 100%;
}
</style>
