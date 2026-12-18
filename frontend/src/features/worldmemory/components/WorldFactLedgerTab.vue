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
  <div class="wf-tab">
    <div class="wf-filters">
      <el-select v-model="filters.status" size="default" class="wf-f-status" @change="reload">
        <el-option :label="t('worldMemory.fact.status.active')" value="active" />
        <el-option :label="t('worldMemory.fact.status.expired')" value="expired" />
        <el-option :label="t('worldMemory.fact.status.void')" value="void" />
        <el-option :label="t('worldMemory.fact.status.all')" value="" />
      </el-select>
      <el-select v-model="filters.factType" size="default" clearable :placeholder="t('worldMemory.fact.filters.allTypes')"
        class="wf-f-type" @change="reload">
        <el-option v-for="type in factTypes" :key="type" :label="typeLabel(type)" :value="type" />
      </el-select>
      <el-input v-model="filters.keyword" clearable :placeholder="t('worldMemory.fact.filters.keyword')"
        class="wf-f-kw" @clear="reload" @keyup.enter="reload" />
      <el-button type="primary" @click="reload">
        <el-icon><HIcon name="Search" /></el-icon>&nbsp;{{ t('worldMemory.fact.filters.query') }}
      </el-button>
      <span class="wf-spacer"></span>
      <span class="wf-count">{{ t('worldMemory.fact.filters.count', { count: rows.length }) }}</span>
    </div>

    <div v-loading="loading" class="wf-body">
      <el-table :data="rows" row-key="id" height="100%" :empty-text="t('worldMemory.fact.empty')"
        @row-click="openFact">
        <el-table-column :label="t('worldMemory.fact.columns.fact')" min-width="250">
          <template #default="{ row }">
            <div class="wf-name">{{ row.name || t('worldMemory.fact.unnamed') }}</div>
            <div class="wf-mono wf-key">{{ row.factKey }}</div>
          </template>
        </el-table-column>
        <el-table-column :label="t('worldMemory.fact.columns.type')" width="92" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ typeLabel(row.factType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('worldMemory.fact.columns.status')" width="82" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTag(row.status)" effect="light">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('worldMemory.fact.columns.visibility')" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="visTag(row.visibility)" effect="plain">{{ visLabel(row.visibility) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('worldMemory.fact.columns.authority')" width="82" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.authority === 'engine' ? 'warning' : 'info'" effect="plain">
              {{ row.authority === 'engine' ? t('worldMemory.fact.authorities.engine') : t('worldMemory.fact.authorities.brain') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="version" :label="t('worldMemory.fact.columns.version')" width="62" align="center" />
        <el-table-column :label="t('worldMemory.fact.columns.location')" width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ row.locationName || '—' }}</template>
        </el-table-column>
        <el-table-column :label="t('worldMemory.fact.columns.updated')" width="132" align="center">
          <template #default="{ row }">{{ fmtTime(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column :label="t('worldMemory.fact.columns.actions')" width="72" align="center" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click.stop="openFact(row)">{{
              t('worldMemory.fact.actions.detail')
            }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-drawer v-model="detailVisible" size="580px" :with-header="false" class="wf-drawer">
      <template v-if="current">
        <div class="wf-drawer-head">
          <div>
            <div class="wf-eyebrow">WORLD FACT</div>
            <h2 class="wf-drawer-title">{{ current.name || t('worldMemory.fact.drawer.unnamed') }}</h2>
            <div class="wf-mono wf-drawer-key">{{ current.factKey }}</div>
          </div>
          <el-button text size="small" @click="detailVisible = false">{{ t('worldMemory.fact.actions.close') }}</el-button>
        </div>

        <div class="wf-tags">
          <el-tag size="small" effect="plain">{{ typeLabel(current.factType) }}</el-tag>
          <el-tag size="small" :type="statusTag(current.status)" effect="light">{{ statusLabel(current.status) }}</el-tag>
          <el-tag size="small" :type="visTag(current.visibility)" effect="plain">{{
            t('worldMemory.fact.drawer.visibility', { value: visLabel(current.visibility) })
          }}</el-tag>
          <el-tag size="small" :type="current.authority === 'engine' ? 'warning' : 'info'" effect="plain">
            {{
              t('worldMemory.fact.drawer.authority', {
                value:
                  current.authority === 'engine'
                    ? t('worldMemory.fact.authorities.engine')
                    : t('worldMemory.fact.authorities.brain')
              })
            }}
          </el-tag>
          <el-tag size="small" effect="plain">v{{ current.version }}</el-tag>
        </div>

        <div class="wf-detail-grid">
          <div class="wf-detail-item"><span class="wf-detail-label">{{ t('worldMemory.fact.drawer.location') }}</span><span>{{ current.locationName || '—' }}</span></div>
          <div class="wf-detail-item"><span class="wf-detail-label">{{ t('worldMemory.fact.drawer.sourceEvent') }}</span><span class="wf-mono">{{ current.sourceEventId ?? '—' }}</span></div>
          <div class="wf-detail-item"><span class="wf-detail-label">{{ t('worldMemory.fact.drawer.validFrom') }}</span><span class="wf-mono">{{ current.validFromGameSecond ?? '—' }}</span></div>
          <div class="wf-detail-item"><span class="wf-detail-label">{{ t('worldMemory.fact.drawer.validTo') }}</span><span class="wf-mono">{{ current.validToGameSecond ?? t('worldMemory.fact.drawer.permanent') }}</span></div>
          <div class="wf-detail-item"><span class="wf-detail-label">{{ t('worldMemory.fact.drawer.updatedAt') }}</span><span>{{ fmtTime(current.updatedAt) }}</span></div>
        </div>

        <div class="wf-block">
          <div class="wf-block-title">{{ t('worldMemory.fact.drawer.currentState') }}</div>
          <div class="wf-state-text">{{ current.stateText || '—' }}</div>
        </div>

        <div v-if="prettyAttrs" class="wf-block">
          <div class="wf-block-title">{{ t('worldMemory.fact.drawer.attributes') }}</div>
          <pre class="wf-pre">{{ prettyAttrs }}</pre>
        </div>

        <div class="wf-block">
          <div class="wf-block-title">{{ t('worldMemory.fact.drawer.versions') }} <span class="wf-dim">{{ t('worldMemory.fact.drawer.versionCount', { count: versions.length }) }}</span></div>
          <div v-if="versionsLoading" class="wf-dim">{{ t('worldMemory.fact.drawer.loading') }}</div>
          <div v-else-if="!versions.length" class="wf-dim">{{ t('worldMemory.fact.drawer.noVersions') }}</div>
          <el-timeline v-else class="wf-timeline">
            <el-timeline-item v-for="v in versions" :key="v.id"
              :timestamp="`v${v.version} · ${opLabel(v.op)} · ${v.writer === 'engine' ? t('worldMemory.fact.authorities.engine') : t('worldMemory.fact.authorities.brain')}`" placement="top">
              <div v-if="v.afterJson" class="wf-version-row"><span class="wf-version-label">{{ t('worldMemory.fact.drawer.after') }}</span><pre class="wf-pre is-inline">{{ pretty(v.afterJson) }}</pre></div>
              <div v-if="v.beforeJson" class="wf-version-row"><span class="wf-version-label">{{ t('worldMemory.fact.drawer.before') }}</span><pre class="wf-pre is-inline">{{ pretty(v.beforeJson) }}</pre></div>
              <div v-if="v.deltaJson" class="wf-version-row"><span class="wf-version-label">{{ t('worldMemory.fact.drawer.delta') }}</span><pre class="wf-pre is-inline">{{ pretty(v.deltaJson) }}</pre></div>
              <div class="wf-version-meta">
                <span v-if="v.gameSecond != null" class="wf-mono">gs {{ v.gameSecond }}</span>
                <span v-if="v.eventId != null" class="wf-mono">event #{{ v.eventId }}</span>
                <span v-if="v.idempotencyKey" class="wf-mono wf-idem">{{ v.idempotencyKey }}</span>
              </div>
            </el-timeline-item>
          </el-timeline>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
/**
 * World fact ledger.
 *
 * Read-only browsing with status, type and keyword filters; a row opens the current state,
 * attributes and full version chain. The authority column keeps brain and engine distinct.
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchWorldFacts, fetchWorldFactVersions } from '@/shared/api/worldMemory'

const props = defineProps({
  projectId: { type: Number, required: true }
})

const { t } = useI18n()

const factTypes = ['facility', 'route', 'stock', 'prop', 'land', 'contract', 'reputation', 'office', 'secret']

const loading = ref(false)
const rows = ref([])
const filters = reactive({ status: 'active', factType: '', keyword: '' })

const detailVisible = ref(false)
const current = ref(null)
const versions = ref([])
const versionsLoading = ref(false)

const prettyAttrs = computed(() => pretty(current.value?.attributesJson))

onMounted(reload)

async function reload() {
  loading.value = true
  try {
    const params = { limit: 200 }
    if (filters.status) params.status = filters.status
    if (filters.factType) params.factType = filters.factType
    if (filters.keyword?.trim()) params.keyword = filters.keyword.trim()
    rows.value = (await fetchWorldFacts(props.projectId, params)) || []
  } catch (e) {
    ElMessage.error(e?.message || t('worldMemory.fact.messages.loadFailed'))
    rows.value = []
  } finally {
    loading.value = false
  }
}

async function openFact(row) {
  current.value = row
  detailVisible.value = true
  versions.value = []
  versionsLoading.value = true
  try {
    versions.value = (await fetchWorldFactVersions(props.projectId, row.id)) || []
  } catch (e) {
    ElMessage.error(e?.message || t('worldMemory.fact.messages.versionsFailed'))
  } finally {
    versionsLoading.value = false
  }
}

function typeLabel(type) {
  return factTypes.includes(type) ? t(`worldMemory.fact.types.${type}`) : type || t('worldMemory.fact.types.fallback')
}
function statusLabel(s) { return ['active', 'expired', 'void'].includes(s) ? t(`worldMemory.fact.labels.${s}`) : s || '—' }
function statusTag(s) { return { active: 'success', expired: 'info', void: 'danger' }[s] || 'info' }
function visLabel(v) { return ['public', 'location', 'private'].includes(v) ? t(`worldMemory.fact.visibilities.${v}`) : v || '—' }
function visTag(v) { return { public: 'success', location: 'warning', private: 'danger' }[v] || 'info' }
function opLabel(op) { return ['create', 'update', 'expire', 'void'].includes(op) ? t(`worldMemory.fact.operations.${op}`) : op || '—' }

function fmtTime(v) {
  if (!v) return '—'
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return String(v)
  const p = n => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

function pretty(text) {
  if (!text) return ''
  try { return JSON.stringify(JSON.parse(text), null, 2) } catch { return String(text) }
}
</script>

<style scoped>
.wf-tab { display: flex; flex-direction: column; gap: 10px; height: 100%; min-height: 0; }
.wf-filters { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.wf-f-status { width: 120px; }
.wf-f-type { width: 124px; }
.wf-f-kw { width: 280px; }
.wf-spacer { flex: 1; }
.wf-count { font-size: var(--fs-meta); color: var(--text-tertiary, #9ca3af); }
.wf-body { flex: 1; min-height: 0; background: var(--bg-layer-1, #fff); border: 1px solid var(--border-l1, #e5e7eb); border-radius: var(--radius-lg); padding: 8px; overflow: hidden; }
.wf-name { font-size: var(--fs-body-sm); color: var(--text-primary, #111827); line-height: 1.4; }
.wf-key { color: var(--text-tertiary, #9ca3af); margin-top: 2px; }
.wf-mono { font-family: ui-monospace, Consolas, monospace; font-size: var(--fs-caption); }
.wf-drawer :deep(.el-drawer__body) { padding: 0; overflow-y: auto; }
.wf-drawer-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; padding: 20px 22px 12px; border-bottom: 1px solid var(--border-l1, #e5e7eb); }
.wf-eyebrow { font-size: var(--fs-caption); letter-spacing: .16em; color: var(--text-tertiary, #9ca3af); }
.wf-drawer-title { margin: 4px 0 4px; font-size: var(--fs-title); line-height: 1.4; color: var(--text-primary, #111827); }
.wf-drawer-key { color: var(--text-secondary, #6b7280); }
.wf-tags { display: flex; gap: 6px; flex-wrap: wrap; padding: 14px 22px 0; }
.wf-detail-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 16px; padding: 14px 22px 0; }
.wf-detail-item { display: flex; gap: 8px; font-size: var(--fs-body-sm); color: var(--text-primary, #111827); min-width: 0; }
.wf-detail-label { color: var(--text-secondary, #6b7280); flex: none; min-width: 64px; }
.wf-block { padding: 18px 22px 0; }
.wf-block-title { font-size: var(--fs-body-sm); font-weight: 700; color: var(--text-primary, #111827); margin-bottom: 6px; }
.wf-state-text { font-size: var(--fs-body-sm); line-height: 1.65; color: var(--text-regular, #374151); white-space: pre-wrap; }
.wf-pre { margin: 6px 0 0; padding: 10px 12px; background: var(--bg-hover, #f9fafb); border-radius: var(--radius-sm); font-family: ui-monospace, Consolas, monospace; font-size: var(--fs-meta); line-height: 1.55; color: var(--text-regular, #374151); white-space: pre-wrap; word-break: break-word; max-height: 220px; overflow: auto; }
.wf-pre.is-inline { margin-top: 4px; max-height: 140px; }
.wf-dim { font-size: var(--fs-caption); font-weight: 400; color: var(--text-tertiary, #9ca3af); }
.wf-timeline { padding-top: 4px; }
.wf-version-row { display: flex; gap: 6px; align-items: flex-start; }
.wf-version-label { flex: none; font-size: var(--fs-caption); color: var(--text-tertiary, #9ca3af); padding-top: 8px; }
.wf-version-row .wf-pre { flex: 1; min-width: 0; }
.wf-version-meta { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 4px; font-size: var(--fs-caption); color: var(--text-tertiary, #9ca3af); }
.wf-idem { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 100%; }
</style>
