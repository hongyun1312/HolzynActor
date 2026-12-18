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
  <div class="world-memory-page">
    <!-- Shared page header: title, description and actions on the right. -->
    <PageHeader :title="t('worldMemory.view.title')" :desc="t('worldMemory.view.desc')">
      <template #actions>
        <el-button type="primary" @click="openAddChronicle">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('worldMemory.view.actions.addChronicle') }}
        </el-button>
        <el-button @click="openUpdateEntity">
          <el-icon><HIcon name="EditPen" /></el-icon>&nbsp;{{ t('worldMemory.view.actions.updateEntity') }}
        </el-button>
      </template>
    </PageHeader>

    <!-- Overview cards -->
    <div v-if="overview" class="wm-cards">
      <div class="wm-card">
        <div class="wm-card-label">{{ t('worldMemory.view.cards.chronicleCount') }}</div>
        <div class="wm-card-value">{{ overview.chronicleCount }}</div>
      </div>
      <div class="wm-card">
        <div class="wm-card-label">{{ t('worldMemory.view.cards.activeEntityCount') }}</div>
        <div class="wm-card-value">{{ overview.activeEntityCount }}</div>
      </div>
      <div class="wm-card">
        <div class="wm-card-label">{{ t('worldMemory.view.cards.entityTotalCount') }}</div>
        <div class="wm-card-value">{{ overview.entityTotalCount }}</div>
      </div>
      <div class="wm-card">
        <div class="wm-card-label">{{ t('worldMemory.view.cards.archiveCount') }}</div>
        <div class="wm-card-value">{{ overview.archiveCount }}</div>
      </div>
      <div class="wm-card wm-card-wide">
        <div class="wm-card-label">{{ t('worldMemory.view.cards.latestChronicle') }}</div>
        <div class="wm-card-text" :title="overview.latestChronicle?.content">
          {{
            overview.latestChronicle
              ? `${dayText(overview.latestChronicle)} · ${overview.latestChronicle.title}`
              : t('worldMemory.view.cards.none')
          }}
        </div>
      </div>
      <div class="wm-card wm-card-wide">
        <div class="wm-card-label">{{ t('worldMemory.view.cards.recentEntityChanges') }}</div>
        <div class="wm-card-text">
          <span v-for="e in overview.latestEntityChanges" :key="e.id" class="wm-change-chip" :title="e.currentState">
            {{
              t('worldMemory.view.cards.changeChip', {
                type: typeLabel(e.entityType),
                name: e.name,
                change: e.recentChange
              })
            }}
          </span>
          <span v-if="!overview.latestEntityChanges?.length" class="wm-dim">{{
            t('worldMemory.view.cards.none')
          }}</span>
        </div>
      </div>
    </div>

    <!-- Tabs for chronicle, entity state, facts and items; the table scrolls inside the card. -->
    <PageTabs v-model="tab" class="wm-panel">
      <!-- Chronicle -->
      <el-tab-pane :label="t('worldMemory.view.tabs.chronicle')" name="chronicle">
        <div class="wm-filters">
          <el-input-number
            v-model="filters.fromDay"
            :min="0"
            :placeholder="t('worldMemory.view.filters.fromDay')"
            controls-position="right"
            class="wm-f-day"
            @change="reloadChronicle"
          />
          <span class="wm-f-sep">—</span>
          <el-input-number
            v-model="filters.toDay"
            :min="0"
            :placeholder="t('worldMemory.view.filters.toDay')"
            controls-position="right"
            class="wm-f-day"
            @change="reloadChronicle"
          />
          <el-input
            v-model="filters.entityKey"
            clearable
            :placeholder="t('worldMemory.view.filters.entityKey')"
            class="wm-f-kw"
            @clear="reloadChronicle"
            @keyup.enter="reloadChronicle"
          />
          <el-select
            v-model="filters.importance"
            clearable
            :placeholder="t('worldMemory.view.filters.importanceAtLeast')"
            class="wm-f-imp"
            @change="reloadChronicle"
          >
            <el-option
              v-for="n in [2, 3, 4, 5]"
              :key="n"
              :label="t('worldMemory.view.filters.importanceOption', { value: n })"
              :value="n"
            />
          </el-select>
          <el-button type="primary" @click="reloadChronicle">
            <el-icon><HIcon name="Search" /></el-icon>&nbsp;{{ t('worldMemory.view.filters.query') }}
          </el-button>
        </div>
        <div v-loading="loading" class="wm-body">
          <div class="wm-table-wrap">
            <el-table :data="chronicles" height="100%" :empty-text="t('worldMemory.view.empty.chronicle')" row-key="id">
              <el-table-column :label="t('worldMemory.view.columns.worldDate')" width="130" align="center">
                <template #default="{ row }"
                  ><span class="wm-day">{{ dayText(row) }}</span></template
                >
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.title')" min-width="190" show-overflow-tooltip>
                <template #default="{ row }">{{ row.title }}</template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.content')" min-width="235" show-overflow-tooltip>
                <template #default="{ row }">{{ row.content }}</template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.importance')" width="80" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="impTag(row.importance)" effect="light">{{ row.importance }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.entities')" width="150" show-overflow-tooltip>
                <template #default="{ row }">{{ entityNames(row.involvedEntities) }}</template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.source')" width="112" align="center">
                <template #default="{ row }">
                  <span class="wm-src-cell">
                    <el-tag size="small" effect="plain">{{ sourceLabel(row.source) }}</el-tag>
                    <!-- Macro tag for social evolution events (kind=macro). -->
                    <el-tag v-if="(row.tags || []).includes('macro')" size="small" type="warning" effect="light">{{
                      t('worldMemory.view.macro')
                    }}</el-tag>
                  </span>
                </template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.actions')" width="84" align="center" fixed="right">
                <template #default="{ row }">
                  <el-button size="small" link type="primary" @click="openDetail(row)">{{
                    t('worldMemory.view.detailButton')
                  }}</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <div class="wm-pager">
            <el-pagination
              v-model:current-page="page"
              v-model:page-size="size"
              :total="total"
              :page-sizes="[10, 20, 50, 100]"
              layout="total, sizes, prev, pager, next, jumper"
              @current-change="loadChronicle"
              @size-change="reloadChronicle"
            />
          </div>
        </div>
      </el-tab-pane>

      <!-- Entity state across the three domains -->
      <el-tab-pane :label="t('worldMemory.view.tabs.entity')" name="entity">
        <div class="wm-filters">
          <el-select
            v-model="filters.type"
            clearable
            :placeholder="t('worldMemory.view.filters.allTypes')"
            class="wm-f-imp"
            @change="reloadEntity"
          >
            <el-option :label="t('worldMemory.view.entityTypes.location')" value="location" />
            <el-option :label="t('worldMemory.view.entityTypes.person')" value="person" />
            <el-option :label="t('worldMemory.view.entityTypes.faction')" value="faction" />
          </el-select>
          <el-input-number
            v-model="filters.asOfGameDay"
            :min="0"
            :placeholder="t('worldMemory.view.filters.asOfGameDay')"
            controls-position="right"
            class="wm-f-day-lg"
            @change="reloadEntity"
          />
          <el-button type="primary" @click="reloadEntity">
            <el-icon><HIcon name="Search" /></el-icon>&nbsp;{{ t('worldMemory.view.filters.query') }}
          </el-button>
        </div>
        <div v-loading="loading" class="wm-body">
          <div class="wm-table-wrap">
            <el-table :data="entities" height="100%" :empty-text="t('worldMemory.view.empty.entity')" row-key="id">
              <el-table-column :label="t('worldMemory.view.columns.type')" width="70" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="typeTag(row.entityType)" effect="plain">{{
                    typeLabel(row.entityType)
                  }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.entityKey')" width="170" show-overflow-tooltip>
                <template #default="{ row }"
                  ><span class="wm-mono">{{ row.entityKey }}</span></template
                >
              </el-table-column>
              <el-table-column
                :label="t('worldMemory.view.columns.currentState')"
                min-width="240"
                show-overflow-tooltip
              >
                <template #default="{ row }">{{ row.currentState }}</template>
              </el-table-column>
              <el-table-column
                :label="t('worldMemory.view.columns.recentChange')"
                min-width="150"
                show-overflow-tooltip
              >
                <template #default="{ row }">{{ row.recentChange || '—' }}</template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.validWindow')" width="140" align="center">
                <template #default="{ row }">
                  <span class="wm-mono"
                    >{{ row.validFromGameDay }} → {{ row.validToGameDay ?? t('worldMemory.view.openEnded') }}</span
                  >
                </template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.source')" width="90" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain">{{ provLabel(row.provenance) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column :label="t('worldMemory.view.columns.actions')" width="88" align="center" fixed="right">
                <template #default="{ row }">
                  <el-button size="small" link type="primary" @click="openEntityHistory(row)">{{
                    t('worldMemory.view.historyButton')
                  }}</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <div class="wm-pager">
            <el-pagination
              v-model:current-page="page"
              v-model:page-size="size"
              :total="total"
              :page-sizes="[10, 20, 50, 100]"
              layout="total, sizes, prev, pager, next, jumper"
              @current-change="loadEntity"
              @size-change="reloadEntity"
            />
          </div>
        </div>
      </el-tab-pane>

      <!-- World facts -->
      <el-tab-pane :label="t('worldMemory.view.tabs.fact')" name="fact" lazy>
        <WorldFactLedgerTab :project-id="projectId" />
      </el-tab-pane>

      <!-- Items and equipment -->
      <el-tab-pane :label="t('worldMemory.view.tabs.item')" name="item" lazy>
        <ItemLedgerTab :project-id="projectId" />
      </el-tab-pane>
    </PageTabs>

    <!-- Chronicle detail drawer -->
    <el-drawer v-model="detailVisible" size="460px" :title="detail?.title || t('worldMemory.view.detail.title')">
      <div v-if="detail" class="wm-detail">
        <div class="wm-detail-row">
          <span class="wm-detail-label">{{ t('worldMemory.view.detail.worldDate') }}</span><span
            >{{ dayText(detail)
            }}{{
              detail.gameHour != null
                ? ` · ${t('worldMemory.view.detail.hourValue', {
                    hour: String(Math.floor(detail.gameHour % 24)).padStart(2, '0')
                  })}`
                : ''
            }}</span
          >
        </div>
        <div class="wm-detail-row">
          <span class="wm-detail-label">{{ t('worldMemory.view.detail.importance') }}</span><el-tag
            size="small"
            :type="impTag(detail.importance)"
            effect="light"
            >{{ detail.importance }}</el-tag
          >
        </div>
        <div class="wm-detail-row">
          <span class="wm-detail-label">{{ t('worldMemory.view.detail.source') }}</span>
          <el-tag size="small" effect="plain">{{ sourceLabel(detail.source) }}</el-tag>
          <el-tag v-if="(detail.tags || []).includes('macro')" size="small" type="warning" effect="light">{{
            t('worldMemory.view.macro')
          }}</el-tag>
        </div>
        <div class="wm-detail-block">
          <div class="wm-detail-label">{{ t('worldMemory.view.detail.content') }}</div>
          <div class="wm-detail-text">{{ detail.content }}</div>
        </div>
        <div class="wm-detail-block">
          <div class="wm-detail-label">{{ t('worldMemory.view.detail.entities') }}</div>
          <div class="wm-detail-text">
            {{ (detail.involvedEntities || []).join(t('common.text.listSeparator')) || '—' }}
          </div>
        </div>
        <div class="wm-detail-block">
          <div class="wm-detail-label">{{ t('worldMemory.view.detail.eventIds') }}</div>
          <div class="wm-detail-text wm-mono">
            {{ (detail.eventIds || []).join(t('common.text.listSeparator')) || '—' }}
          </div>
        </div>
        <div class="wm-detail-block">
          <div class="wm-detail-label">{{ t('worldMemory.view.detail.weatherSnapshot') }}</div>
          <div class="wm-detail-text wm-mono">
            {{ detail.weatherSnapshot || t('worldMemory.view.detail.weatherEmpty') }}
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- Entity version chain drawer -->
    <el-drawer
      v-model="historyVisible"
      size="520px"
      :title="t('worldMemory.view.history.title', { key: historyEntity?.entityKey || '' })"
    >
      <div v-if="historyEntity" class="wm-detail">
        <div class="wm-detail-block">
          <div class="wm-detail-label">{{ t('worldMemory.view.history.currentState') }}</div>
          <div class="wm-detail-text">{{ historyEntity.currentState }}</div>
        </div>
        <el-timeline class="wm-timeline">
          <el-timeline-item
            v-for="h in historyRows"
            :key="h.id"
            :timestamp="`${t('worldMemory.view.history.fromDay', { day: h.validFromGameDay + 1 })}${
              h.validToGameDay != null
                ? t('worldMemory.view.history.toDay', { day: h.validToGameDay + 1 })
                : t('worldMemory.view.history.present')
            }`"
            placement="top"
          >
            <div class="wm-tl-state">{{ h.currentState }}</div>
            <div class="wm-tl-meta">
              <el-tag size="small" effect="plain">{{ provLabel(h.provenance) }}</el-tag>
              <span class="wm-mono"
                >id={{ h.id }}{{ h.supersedesId != null ? ` · supersedes=${h.supersedesId}` : '' }}</span
              >
            </div>
          </el-timeline-item>
        </el-timeline>
      </div>
    </el-drawer>

    <!-- Add a chronicle entry manually -->
    <el-dialog v-model="addVisible" :title="t('worldMemory.view.add.title')" width="520px">
      <el-form label-width="90px">
        <el-form-item :label="t('worldMemory.view.add.gameDay')"
          ><el-input-number v-model="addForm.gameDay" :min="0" controls-position="right" style="width: 100%"
        /></el-form-item>
        <el-form-item :label="t('worldMemory.view.add.titleLabel')"
          ><el-input v-model="addForm.title" :placeholder="t('worldMemory.view.add.titlePlaceholder')"
        /></el-form-item>
        <el-form-item :label="t('worldMemory.view.add.content')" required
          ><el-input
            v-model="addForm.content"
            type="textarea"
            :rows="4"
            :placeholder="t('worldMemory.view.add.contentPlaceholder')"
        /></el-form-item>
        <el-form-item :label="t('worldMemory.view.add.importance')"
          ><el-rate v-model="addForm.importance" :max="5"
        /></el-form-item>
        <el-form-item :label="t('worldMemory.view.add.entities')"
          ><el-input v-model="addForm.involvedEntities" :placeholder="t('worldMemory.view.add.entitiesPlaceholder')"
        /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addVisible = false">{{ t('worldMemory.view.add.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="doAddChronicle">{{
          t('worldMemory.view.add.save')
        }}</el-button>
      </template>
    </el-dialog>

    <!-- Update entity state manually -->
    <el-dialog v-model="updateVisible" :title="t('worldMemory.view.update.title')" width="520px">
      <el-form label-width="90px">
        <el-form-item :label="t('worldMemory.view.update.entityKey')" required
          ><el-input v-model="entityForm.entityKey" :placeholder="t('worldMemory.view.update.entityKeyPlaceholder')"
        /></el-form-item>
        <el-form-item :label="t('worldMemory.view.update.currentState')" required
          ><el-input
            v-model="entityForm.currentState"
            type="textarea"
            :rows="3"
            :placeholder="t('worldMemory.view.update.currentStatePlaceholder')"
        /></el-form-item>
        <el-form-item :label="t('worldMemory.view.update.recentChange')"
          ><el-input
            v-model="entityForm.recentChange"
            :placeholder="t('worldMemory.view.update.recentChangePlaceholder')"
        /></el-form-item>
        <el-form-item :label="t('worldMemory.view.update.gameDay')"
          ><el-input-number v-model="entityForm.gameDay" :min="0" controls-position="right" style="width: 100%"
        /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="updateVisible = false">{{ t('worldMemory.view.update.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="doUpdateEntity">{{
          t('worldMemory.view.update.save')
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * World memory page.
 *
 * Shows the shared world-perspective memory alongside per-character memory: an overview, the
 * chronicle with filters and manual entries, and entity states with as-of queries and version
 * chains. Data comes from /api/worlds/{id}/world-memory/*.
 */
import { ref, reactive, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  fetchWorldMemoryOverview,
  fetchChronicles,
  fetchChronicleDetail,
  addChronicle,
  fetchEntities,
  fetchEntityHistory,
  updateEntity,
  fetchWorldClock
} from '@/shared/api'
import { formatWorldDateLabel, worldTimeParts, calendarNameOf } from '@/shared/worldClock'
import PageHeader from '@/shared/layout/PageHeader.vue'
import PageTabs from '@/shared/layout/PageTabs.vue'
import WorldFactLedgerTab from '@/features/worldmemory/components/WorldFactLedgerTab.vue'
import ItemLedgerTab from '@/features/worldmemory/components/ItemLedgerTab.vue'

const route = useRoute()
const { t } = useI18n()
const projectId = Number(route.params.id)

const tab = ref('chronicle')
const loading = ref(false)
const saving = ref(false)

// Overview
const overview = ref(null)
// Calendar name used to render day numbers as dates; empty falls back to the default calendar.
const calendarName = ref('')

// Chronicle list
const chronicles = ref([])
const page = ref(1)
const size = ref(20)
const total = ref(0)
const filters = reactive({ fromDay: null, toDay: null, entityKey: '', importance: null, type: null, asOfGameDay: null })

// Entity list
const entities = ref([])

// Detail and history
const detailVisible = ref(false)
const detail = ref(null)
const historyVisible = ref(false)
const historyEntity = ref(null)
const historyRows = ref([])

// Manual add and update dialogs
const addVisible = ref(false)
const addForm = reactive({ gameDay: null, title: '', content: '', importance: 3, involvedEntities: '' })
const updateVisible = ref(false)
const entityForm = reactive({ entityKey: '', currentState: '', recentChange: '', gameDay: null })

onMounted(() => {
  loadOverview()
  loadCalendarName()
  reloadChronicle()
})

/** Load the world calendar name once; failures fall back silently to the default name. */
async function loadCalendarName() {
  try {
    const clock = await fetchWorldClock(projectId)
    calendarName.value = clock?.calendarName || calendarNameOf(clock?.gameTimeText) || ''
  } catch {
    calendarName.value = ''
  }
}

/**
 * World date of a chronicle row.
 *
 * The stored game_day counts days since the epoch, so rendering it directly is unreadable; the
 * value is converted into the same calendar format as the top bar clock, falling back to the day
 * number only when no game time is available.
 */
function dayText(row) {
  const second =
    row?.gameSecond != null
      ? Number(row.gameSecond)
      : row?.gameHour != null
        ? Number(row.gameHour) * 3600
        : row?.gameDay != null
          ? Number(row.gameDay) * 86400
          : null
  if (second == null || !Number.isFinite(second)) {
    return row?.gameDay != null ? t('common.clock.dayNumber', { day: Number(row.gameDay) + 1 }) : '—'
  }
  return formatWorldDateLabel(worldTimeParts(second))
}

async function loadOverview() {
  try {
    overview.value = await fetchWorldMemoryOverview(projectId)
  } catch {
    overview.value = null
  }
}

async function loadChronicle() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (filters.fromDay != null) params.fromDay = filters.fromDay
    if (filters.toDay != null) params.toDay = filters.toDay
    if (filters.entityKey?.trim()) params.entityKey = filters.entityKey.trim()
    if (filters.importance != null) params.importance = filters.importance
    const res = await fetchChronicles(projectId, params)
    chronicles.value = res.list || []
    total.value = res.total || 0
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.view.messages.loadChronicleFailed'))
  } finally {
    loading.value = false
  }
}

function reloadChronicle() {
  page.value = 1
  loadChronicle()
}

async function loadEntity() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (filters.type) params.type = filters.type
    if (filters.asOfGameDay != null) params.asOfGameDay = filters.asOfGameDay
    const res = await fetchEntities(projectId, params)
    entities.value = res.list || []
    total.value = res.total || 0
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.view.messages.loadEntityFailed'))
  } finally {
    loading.value = false
  }
}

function reloadEntity() {
  page.value = 1
  loadEntity()
}

async function openDetail(row) {
  try {
    detail.value = await fetchChronicleDetail(projectId, row.id)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.view.messages.detailFailed'))
  }
}

async function openEntityHistory(row) {
  historyEntity.value = row
  historyVisible.value = true
  try {
    historyRows.value = await fetchEntityHistory(projectId, row.entityKey)
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.view.messages.historyFailed'))
  }
}

function openAddChronicle() {
  Object.assign(addForm, { gameDay: null, title: '', content: '', importance: 3, involvedEntities: '' })
  addVisible.value = true
}

async function doAddChronicle() {
  if (!addForm.content?.trim()) {
    ElMessage.warning(t('worldMemory.view.messages.contentRequired'))
    return
  }
  saving.value = true
  try {
    const body = { title: addForm.title || undefined, content: addForm.content, importance: addForm.importance || 3 }
    if (addForm.gameDay != null) body.gameDay = addForm.gameDay
    if (addForm.involvedEntities?.trim()) body.involvedEntities = addForm.involvedEntities.trim()
    await addChronicle(projectId, body)
    ElMessage.success(t('worldMemory.view.messages.chronicleAdded'))
    addVisible.value = false
    loadOverview()
    reloadChronicle()
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.view.messages.addFailed'))
  } finally {
    saving.value = false
  }
}

function openUpdateEntity() {
  Object.assign(entityForm, { entityKey: '', currentState: '', recentChange: '', gameDay: null })
  updateVisible.value = true
}

async function doUpdateEntity() {
  if (!entityForm.entityKey?.trim() || !entityForm.currentState?.trim()) {
    ElMessage.warning(t('worldMemory.view.messages.entityFieldsRequired'))
    return
  }
  saving.value = true
  try {
    const body = { entityKey: entityForm.entityKey.trim(), currentState: entityForm.currentState.trim() }
    if (entityForm.recentChange?.trim()) body.recentChange = entityForm.recentChange.trim()
    if (entityForm.gameDay != null) body.gameDay = entityForm.gameDay
    await updateEntity(projectId, body)
    ElMessage.success(t('worldMemory.view.messages.entityUpdated'))
    updateVisible.value = false
    loadOverview()
    reloadEntity()
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.view.messages.updateFailed'))
  } finally {
    saving.value = false
  }
}

// Display helpers
function typeLabel(type) {
  return ['location', 'person', 'faction'].includes(type)
    ? t(`worldMemory.view.entityTypes.${type}`)
    : type || t('worldMemory.view.entityTypes.fallback')
}
function typeTag(type) {
  return { location: 'primary', person: 'success', faction: 'warning' }[type] || 'info'
}
function impTag(i) {
  return i >= 4 ? 'danger' : i === 3 ? 'warning' : 'info'
}
function sourceLabel(s) {
  return ['instant', 'daily', 'consolidation', 'manual'].includes(s) ? t(`worldMemory.view.sources.${s}`) : s || '—'
}
function provLabel(p) {
  return ['chronicle', 'event', 'manual', 'consolidation', 'dialog'].includes(p)
    ? t(`worldMemory.view.provenance.${p}`)
    : p || '—'
}
/**
 * Involved entity column: stored keys carry a `person:` style prefix that would crowd out the
 * names in the column. Keep only the name; the type stays visible on the entity state tab.
 */
function entityNames(list) {
  if (!list || !list.length) return '—'
  return list.map((k) => String(k).replace(/^[a-z_]+:/i, '')).join(t('common.text.listSeparator'))
}
</script>

<style scoped>
/* Page container: width from the shared token, height from the shell content area so it adapts
   to header and density changes, and no gap stacked on the page header margin. */
.world-memory-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  height: 100%;
  min-height: 0;
  margin: 0 auto;
}
.world-memory-page > .page-header {
  margin-bottom: 0;
  flex: none;
}
/* The page header and description use the global classes. */
/* In-page navigation: a full-height card with a fixed tab bar and a table scrolling inside. */
.wm-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 16px 12px;
  background: var(--surface-content, var(--bg-layer-1));
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
}
.wm-panel :deep(> .el-tabs__header) {
  margin-bottom: var(--space-2, 8px);
  flex: none;
}
.wm-panel :deep(> .el-tabs__content) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.wm-panel :deep(.el-tab-pane) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
}
/* Overview surface: one shared container with thin internal rules instead of separate cards. */
.wm-cards {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1px;
  flex: none;
  background: var(--border-l1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  overflow: hidden;
}
.wm-card {
  background: var(--surface-content, var(--bg-layer-1));
  border: none;
  border-radius: 0;
  padding: 8px 12px;
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}
.wm-card-wide {
  grid-column: span 2;
  display: block;
}
.wm-card-label {
  color: var(--text-tertiary);
  font-size: var(--fs-body-sm);
  white-space: nowrap;
}
.wm-card-value {
  font-size: var(--fs-title);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--text-primary);
}
.wm-card-text {
  font-size: var(--fs-body);
  margin-top: 2px;
  line-height: 1.5;
  color: var(--text-regular);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.wm-change-chip {
  display: inline-block;
  background: var(--accent-softer);
  border-radius: var(--radius-xs);
  padding: 1px 6px;
  margin: 1px 6px 1px 0;
  font-size: var(--fs-body-sm);
}
.wm-dim {
  color: var(--text-placeholder);
  font-size: var(--fs-body-sm);
}
.wm-filters {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  flex-wrap: wrap;
  flex: none;
}
.wm-f-day {
  width: 120px;
}
.wm-f-day-lg {
  width: 200px;
}
.wm-f-kw {
  width: 260px;
  flex: 1 1 220px;
}
.wm-f-imp {
  width: 120px;
}
.wm-f-sep {
  color: var(--text-placeholder);
}
.wm-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  overflow: hidden;
}
.wm-table-wrap {
  flex: 1;
  min-height: 0;
}
.wm-pager {
  display: flex;
  justify-content: flex-end;
  flex: none;
}
.wm-mono {
  font-family: ui-monospace, Consolas, monospace;
  font-size: var(--fs-body-sm);
}
/* Long day numbers wrapped into three lines in the narrow column; keep them on one line. */
.wm-day {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.wm-detail {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.wm-detail-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: var(--fs-body);
}
.wm-src-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.wm-detail-label {
  color: var(--text-secondary, #888);
  font-size: var(--fs-body-sm);
  min-width: 70px;
}
.wm-detail-block {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.wm-detail-text {
  font-size: var(--fs-body);
  line-height: 1.6;
}
.wm-timeline {
  margin-top: 10px;
}
.wm-tl-state {
  font-size: var(--fs-body);
  line-height: 1.5;
}
.wm-tl-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}

/* Phone portrait: four stat cards in one row are 88px each, so the labels ran past the card edge
   and the latest-change chips could not wrap inside a nowrap line. */
html[data-viewport='phone'] .wm-cards {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
html[data-viewport='phone'] .wm-card-label {
  white-space: normal;
}
html[data-viewport='phone'] .wm-card-text {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 6px;
  white-space: normal;
}
html[data-viewport='phone'] .wm-change-chip {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
