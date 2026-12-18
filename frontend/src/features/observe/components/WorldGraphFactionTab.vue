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
  <WorkspaceSplit
    storage-key="wg.factions"
    :panes="panes"
    @close-pane="onClosePane"
  >
    <template #pane-list>
      <div
        v-for="f in factions"
        :key="f.id"
        class="wg-list-item"
        :class="{ 'is-active': activeFactionId === f.id }"
        @click="onOpenFaction(f.id)"
        @contextmenu.prevent="onNodeMenu($event, f)"
      >
        <span class="wg-list-name">{{ f.name }}</span>
        <span class="wg-list-tag">{{ t('observe.common.memberCount', { count: f.memberCount ?? 0 }) }}</span>
      </div>
      <div v-if="!factions.length && !loadingList" class="wg-empty">{{ t('observe.faction.listEmpty') }}</div>
    </template>

    <template #pane-detail>
      <div v-loading="loadingDetail" class="wg-main">
        <div v-if="!factionView" class="wg-empty">{{ t('observe.faction.detailEmpty') }}</div>
        <template v-else>
          <div class="wg-detail-head">
            <div class="wg-detail-title">{{ factionView.faction?.name }}</div>
            <div class="wg-detail-tags">
              <el-tag size="small" effect="plain">{{ factionView.faction?.type || '—' }}</el-tag>
              <el-tag size="small" effect="plain" :type="factionView.faction?.status === 'active' ? 'success' : 'info'">
                {{ factionView.faction?.status || '—' }}
              </el-tag>
              <el-tag size="small" effect="plain" type="warning">{{ t('observe.faction.influence', { value: fmtNum(factionView.faction?.influence) }) }}</el-tag>
            </div>
          </div>

          <div class="wg-section-title">{{ t('observe.faction.membersTitle', { count: factionView.members?.length || 0 }) }}</div>
          <el-table v-if="factionView.members?.length" :data="factionView.members" size="small" class="wg-table">
            <el-table-column :label="t('observe.faction.memberColumn')" min-width="120">
              <template #default="{ row }">
                <span
                  class="wg-link"
                  :title="t('observe.faction.openCharacterHint')"
                  @click="onOpenChild('character', row.actorId, row.actorName, 'factions')"
                >{{ row.actorName }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="actorRef" :label="t('observe.faction.columnRef')" width="120" />
            <el-table-column prop="role" :label="t('observe.faction.columnRole')" width="120" />
            <el-table-column prop="influence" :label="t('observe.faction.columnInfluence')" width="100" />
            <el-table-column prop="status" :label="t('observe.faction.columnStatus')" width="100" />
          </el-table>
          <div v-else class="wg-dim">{{ t('observe.common.none') }}</div>

          <div class="wg-section-title">{{ t('observe.faction.relationsTitle') }}</div>
          <div v-if="factionRelationRows.length" class="wg-chips">
            <el-tag v-for="r in factionRelationRows" :key="r.key" size="small" effect="plain" class="wg-chip is-static">
              {{ r.key }} · {{ r.value }}
            </el-tag>
          </div>
          <div v-else class="wg-dim">{{ t('observe.common.none') }}</div>
        </template>
      </div>
    </template>

    <template #pane-child>
      <GraphChildCard
        :target="childTarget"
        :character-view="childCharView"
        :faction-view="childFactionView"
        :loading="childLoading"
        @open-tab="onOpenTab"
      />
    </template>
  </WorkspaceSplit>
</template>

<script setup>
/**
 * Faction facet for the world graph page: list, details and related-object pane.
 *
 * Clicking a member row delegates to the page's side-pane logic instead of fetching here.
 */
import WorkspaceSplit from '@/shared/layout/WorkspaceSplit.vue'
import { useI18n } from 'vue-i18n'
import GraphChildCard from '@/features/observe/components/GraphChildCard.vue'

const { t } = useI18n()

const props = defineProps({
  /** WorkspaceSplit pane descriptors. */
  panes: { type: Array, default: () => [] },
  /** Faction list. */
  factions: { type: Array, default: () => [] },
  /** Selected faction id. */
  activeFactionId: { type: [Number, String], default: null },
  /** Faction view data. */
  factionView: { type: Object, default: null },
  /** Inter-faction relation scores flattened for rendering. */
  factionRelationRows: { type: Array, default: () => [] },
  /** List loading state. */
  loadingList: { type: Boolean, default: false },
  /** Detail loading state. */
  loadingDetail: { type: Boolean, default: false },
  /** Related-object pane target. */
  childTarget: { type: Object, default: null },
  /** Related-object character view data. */
  childCharView: { type: Object, default: null },
  /** Related-object faction view data. */
  childFactionView: { type: Object, default: null },
  /** Related-object pane loading state. */
  childLoading: { type: Boolean, default: false },
  /** Number formatter. */
  fmtNum: { type: Function, required: true },
  /** Row context menu handler shared with the page. */
  openNodeMenu: { type: Function, required: true }
})

const emit = defineEmits(['close-pane', 'open-faction', 'open-child', 'open-tab'])

/** Close the related-object pane. */
function onClosePane(key) {
  emit('close-pane', key)
}

/** Open faction details. */
function onOpenFaction(id) {
  emit('open-faction', id)
}

/** Row context menu; opening details matches the click behavior. */
function onNodeMenu(ev, node) {
  props.openNodeMenu(ev, t('observe.common.faction'), node, () => emit('open-faction', node.id))
}

/** Open a member in the related-object pane. */
function onOpenChild(kind, id, name, owner) {
  emit('open-child', kind, id, name, owner)
}

/** Jump from the related-object pane to the matching facet. */
function onOpenTab(tabKey, id) {
  emit('open-tab', tabKey, id)
}
</script>

<style scoped>
/* ===== List and detail columns (widths from global tokens) ===== */
.wg-main {
  /* Padding comes from WorkspaceSplit; keep only the height and shrink constraints. */
  min-width: 0;
  min-height: 200px;
}
.wg-list-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 7px 10px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  transition: background var(--duration-hover) var(--ease-standard);
}
.wg-list-item:hover {
  background: var(--bg-hover);
}
.wg-list-item.is-active {
  background: var(--el-color-primary-light-9);
  box-shadow: inset 2px 0 0 var(--el-color-primary);
}
.wg-list-name {
  font-size: var(--fs-body-sm);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wg-list-tag {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  white-space: nowrap;
}

/* ===== Details ===== */
.wg-detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.wg-detail-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
  display: flex;
  align-items: center;
  gap: 6px;
}
.wg-detail-tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.wg-section-title {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-primary);
  margin: 14px 0 8px;
  padding-left: 8px;
  border-left: 3px solid var(--el-color-primary);
}
.wg-table {
  width: 100%;
}
.wg-chips {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.wg-chip {
  cursor: pointer;
}
.wg-chip.is-static {
  cursor: default;
}
/* Clickable entity names inside tables. */
.wg-link {
  color: var(--color-primary, var(--el-color-primary));
  cursor: pointer;
}
.wg-link:hover {
  text-decoration: underline;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}
.wg-empty {
  padding: 22px 0;
  text-align: center;
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
}
</style>
