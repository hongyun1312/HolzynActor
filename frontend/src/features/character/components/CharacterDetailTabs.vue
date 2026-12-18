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

  Character detail right-column tab container.

  It orders the tabs and wires their props and events. Selection and the active tab stay
  owned by the parent. Memory reuses CharacterMemoryPanel, and the personality-and-mask
  tab is a read-only view of shift logs and real versus expressed PAD.
-->
<template>
  <el-tabs v-model="activeTab" class="info-tabs" @tab-change="onTabChange">
    <!-- Tab 1 · Overview -->
    <el-tab-pane :label="t('character.tabs.labels.overview')" name="overview">
      <CharacterOverviewPanel
        :character="character"
        :growth="growthOf(character)"
        @edit="onOverviewEdit"
        @open-card="activeTab = 'card'"
      />
    </el-tab-pane>

    <!-- Tab 2 · Character profile (11 dimensions, read-only) -->
    <el-tab-pane :label="t('character.tabs.labels.card')" name="card">
      <CharacterProfileTab
        :character="character"
        :role-card="roleCard"
        @generate="onGenerateCard"
        @edit-persona="emit('edit-persona')"
        @open-versions="emit('open-versions')"
      />
    </el-tab-pane>

    <!-- Tab 4 · Memory -->
    <el-tab-pane :label="t('character.tabs.labels.memory')" name="memory">
      <CharacterMemoryPanel ref="memoryPanel" :character="character" :project-id="projectId" />
    </el-tab-pane>

    <!-- Tab 5 · Goals and plans -->
    <el-tab-pane :label="t('character.tabs.labels.goalplan')" name="goalplan">
      <CharacterGoalsTab :character="character" :project-id="projectId" :active="activeTab === 'goalplan'" />
    </el-tab-pane>

    <!-- Tab 6 · State -->
    <el-tab-pane :label="t('character.tabs.labels.state')" name="state" lazy>
      <CharacterPhysioPanel :character="character" :project-id="projectId" :active="activeTab === 'state'" />
    </el-tab-pane>

    <!-- Tab 7 · Relationship topology -->
    <el-tab-pane :label="t('character.tabs.labels.topology')" name="topology" lazy>
      <RelationTopology
        :project-id="projectId"
        :selected-character-id="character?.id ?? null"
        :active="activeTab === 'topology'"
        :refresh-key="charRefreshKey"
        variant="tab"
        @select-character="onSelectCharacterFromTopology"
        @clear-selection="emit('clear-selection')"
      />
    </el-tab-pane>

    <!-- Tab 8 · Personality and mask -->
    <el-tab-pane :label="t('character.tabs.labels.personamask')" name="personamask">
      <div v-if="!character" class="main-empty">
        <EmptyState
          size="inline"
          icon="ic_public_contacts"
          :title="t('character.tabs.selectCharacter')"
        />
      </div>
      <template v-else>
        <div class="personamask-ops">
          <span class="personamask-hint">{{ t('character.tabs.personaMask.hint') }}</span>
          <el-button size="small" text type="primary" :loading="pmLoading" @click="loadPersonaMask">{{
            t('character.tabs.personaMask.refresh')
          }}</el-button>
        </div>
        <div class="pm-sec">
          <div class="pm-sec-title">{{ t('character.tabs.personaMask.shiftTitle') }}</div>
          <el-table v-loading="pmLoading" :data="shiftLogs.slice(0, 20)" size="small" height="260">
            <el-table-column
              prop="triggerLabel"
              :label="t('character.tabs.personaMask.columns.trigger')"
              width="76"
            />
            <el-table-column
              prop="dimLabel"
              :label="t('character.tabs.personaMask.columns.dimension')"
              width="76"
            />
            <el-table-column
              prop="field"
              :label="t('character.tabs.personaMask.columns.field')"
              width="100"
              show-overflow-tooltip
            />
            <el-table-column :label="t('character.tabs.personaMask.columns.delta')" width="84">
              <template #default="{ row }">
                <span :class="pmDeltaClass(row.delta)">{{ pmFmtDelta(row.delta) }}</span>
              </template>
            </el-table-column>
            <el-table-column :label="t('character.tabs.personaMask.columns.change')" width="140">
              <template #default="{ row }">
                <span class="pm-sub">{{ row.oldValue }} → {{ row.newValue }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="source"
              :label="t('character.tabs.personaMask.columns.source')"
              width="80"
            >
              <template #default="{ row }">{{ pmSource(row.source) }}</template>
            </el-table-column>
            <el-table-column
              prop="aiReason"
              :label="t('character.tabs.personaMask.columns.reason')"
              min-width="180"
              show-overflow-tooltip
            />
          </el-table>
          <div v-if="!shiftLogs.length && !pmLoading" class="pm-empty">
            {{ t('character.tabs.personaMask.shiftsEmpty') }}
          </div>
        </div>
        <div class="pm-sec">
          <div class="pm-sec-title">{{ t('character.tabs.personaMask.maskTitle') }}</div>
          <div class="pm-pad-grid">
            <div class="pm-pad-box">
              <div class="pm-pad-label">{{ t('character.tabs.personaMask.realLabel') }}</div>
              <div class="pm-pad-value">{{
                t('character.tabs.personaMask.padValue', {
                  pleasure: pmFmt(maskStatus?.realPad?.pleasure),
                  arousal: pmFmt(maskStatus?.realPad?.arousal),
                  dominance: pmFmt(maskStatus?.realPad?.dominance)
                })
              }}</div>
            </div>
            <div class="pm-pad-box">
              <div class="pm-pad-label">{{ t('character.tabs.personaMask.expressedLabel') }}</div>
              <div class="pm-pad-value">{{
                t('character.tabs.personaMask.padValue', {
                  pleasure: pmFmt(maskStatus?.expressedPad?.pleasure),
                  arousal: pmFmt(maskStatus?.expressedPad?.arousal),
                  dominance: pmFmt(maskStatus?.expressedPad?.dominance)
                })
              }}</div>
            </div>
          </div>
          <el-table v-loading="pmLoading" :data="maskStatus?.rows || []" size="small" height="180">
            <el-table-column prop="contextLabel" :label="t('character.tabs.personaMask.maskColumns.context')" width="100" />
            <el-table-column
              :label="t('character.tabs.personaMask.maskColumns.suppression')"
              width="150"
            >
              <template #default="{ row }">
                <span class="pm-sub">{{ (row.presetSuppression ?? 0).toFixed(2) }} → {{ (row.effectiveSuppression ?? 0).toFixed(2) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              :label="t('character.tabs.personaMask.maskColumns.allowed')"
              min-width="150"
              show-overflow-tooltip
            >
              <template #default="{ row }">{{ pmMaskList(row.allowed) }}</template>
            </el-table-column>
            <el-table-column
              :label="t('character.tabs.personaMask.maskColumns.forbidden')"
              min-width="150"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="pm-forbid">{{ pmMaskList(row.forbidden) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!(maskStatus?.rows || []).length && !pmLoading" class="pm-empty">
            {{ t('character.tabs.personaMask.maskEmpty') }}
          </div>
        </div>
      </template>
    </el-tab-pane>
  </el-tabs>
</template>

<script setup>
/** Right-column tab container; each tab owns its own data and loading timing. */
import { computed, defineAsyncComponent, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { fetchGrowthShiftLogs, fetchGrowthMaskStatus } from '@/shared/api'
// Unified identity references.
import { npcRef } from '@/shared/npcRef'
import EmptyState from '@/shared/components/EmptyState.vue'
import CharacterOverviewPanel from './CharacterOverviewPanel.vue'
import CharacterProfileTab from './CharacterProfileTab.vue'
import CharacterMemoryPanel from './CharacterMemoryPanel.vue'
import CharacterGoalsTab from './CharacterGoalsTab.vue'
import CharacterPhysioPanel from './CharacterPhysioPanel.vue'
// Lazy-load the G6 topology so opening a character page does not fetch it up front.
const RelationTopology = defineAsyncComponent(() => import('./RelationTopology.vue'))

const { t } = useI18n()

const props = defineProps({
  /** Active tab */
  tab: { type: String, default: 'overview' },
  /** Selected character */
  character: { type: Object, default: null },
  /** Project id */
  projectId: { type: Number, required: true },
  /** Current profile view object */
  roleCard: { type: Object, default: null },
  /** Refresh key for the topology */
  charRefreshKey: { type: String, default: '' },
  /** Growth lookup from useCharacterSelection */
  growthOf: { type: Function, required: true }
})
const emit = defineEmits([
  'update:tab', 'edit-character', 'generate-card', 'edit-persona', 'open-versions',
  'select-character', 'clear-selection'
])

/** Two-way proxy for the active tab. */
const activeTab = computed({
  get: () => props.tab,
  set: (v) => emit('update:tab', v)
})

/** Memory panel reference for reload on tab change. */
const memoryPanel = ref(null)

// Personality evolution and social mask observations.
const shiftLogs = ref([])
const maskStatus = ref(null)
const pmLoading = ref(false)

/** Reload memory on its tab and persona-mask data on its own tab. */
function onTabChange(name) {
  if (name === 'memory') memoryPanel.value?.reload()
  if (name === 'personamask') loadPersonaMask()
}

/** Ask the parent to open the character dialog. */
function onOverviewEdit() {
  emit('edit-character', props.character)
}

/** Ask the parent to generate the profile. */
function onGenerateCard(ch) {
  emit('generate-card', ch)
}

/** Select a character from the topology. */
function onSelectCharacterFromTopology(id) {
  emit('select-character', id)
}

/** Load shift logs and mask status for the personality-and-mask tab. */
async function loadPersonaMask() {
  if (!props.character) { shiftLogs.value = []; maskStatus.value = null; return }
  pmLoading.value = true
  try {
    const ref = npcRef(props.character.id)
    const [logs, mask] = await Promise.all([
      fetchGrowthShiftLogs(props.projectId, ref).catch(() => ({ list: [] })),
      fetchGrowthMaskStatus(props.projectId, ref).catch(() => null)
    ])
    shiftLogs.value = Array.isArray(logs?.list) ? logs.list : []
    maskStatus.value = mask || null
  } catch (_) { shiftLogs.value = []; maskStatus.value = null }
  finally { pmLoading.value = false }
}

/** Format a shift delta with three decimals. */
function pmFmtDelta(v) {
  if (v == null) return '—'
  return (v > 0 ? '+' : '') + Number(v).toFixed(3)
}

function pmDeltaClass(v) {
  if (v == null) return ''
  if (v > 0) return 'pm-delta-up'
  if (v < 0) return 'pm-delta-down'
  return ''
}

function pmSource(s) {
  return ['ai', 'programmatic', 'breach'].includes(s)
    ? t(`character.tabs.personaMask.source.${s}`)
    : s || '—'
}

function pmMaskList(json) {
  if (!json || json === '[]') return '—'
  try { return JSON.parse(json).join(t('common.text.listSeparator')) } catch { return json }
}

function pmFmt(v) {
  if (v == null) return '—'
  return (v > 0 ? '+' : '') + Number(v).toFixed(2)
}
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
/* Tabs fill the available height while content scrolls inside each pane. */
.info-tabs { flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden; }
.info-tabs :deep(.el-tabs__content) { flex: 1; min-height: 0; overflow-y: auto; }
.info-tabs :deep(.el-tab-pane) { height: 100%; }

/* Personality and mask tab */
.personamask-ops { display: flex; align-items: center; justify-content: space-between; margin-bottom: 6px; }
.personamask-hint { font-size: var(--fs-meta); color: var(--text-secondary); }
.pm-sec { margin-top: 12px; }
.pm-sec-title { font-size: var(--fs-body-sm); font-weight: 600; color: var(--text-secondary); margin-bottom: 8px; }
.pm-pad-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin-bottom: 8px; }
.pm-pad-box { border: 1px solid var(--border-light); border-radius: var(--radius-sm); padding: 8px 10px; }
.pm-pad-label { font-size: var(--fs-meta); color: var(--text-secondary); }
.pm-pad-value { font-size: var(--fs-body); margin-top: 4px; }
.pm-sub { font-size: var(--fs-body-sm); color: var(--text-secondary); }
.pm-empty { font-size: var(--fs-body-sm); color: var(--text-secondary); padding: 8px 2px; }
.pm-delta-up { color: var(--state-success); }
.pm-delta-down { color: var(--state-danger); }
.pm-forbid { color: var(--state-danger); }
</style>
