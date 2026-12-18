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
  <WorkspaceSplit storage-key="wg.locations" :panes="panes" @close-pane="onClosePane">
    <template #pane-list>
      <div
        v-for="l in locations"
        :key="l.id"
        class="wg-list-item"
        :class="{ 'is-active': activeLocationId === l.id }"
        @click="onOpenLocation(l.id)"
        @contextmenu.prevent="onNodeMenu($event, l)"
      >
        <span class="wg-list-name">{{ l.name }}</span>
        <span class="wg-list-tag">{{ l.type || '—' }}</span>
      </div>
      <div v-if="!locations.length && !loadingList" class="wg-empty">{{ t('observe.location.listEmpty') }}</div>
    </template>

    <template #pane-detail>
      <div v-loading="loadingDetail" class="wg-main">
        <div v-if="!locationView" class="wg-empty">{{ t('observe.location.detailEmpty') }}</div>
        <template v-else>
          <div class="wg-detail-head">
            <div class="wg-detail-title">{{ locationView.location?.name }}</div>
            <div class="wg-detail-tags">
              <el-tag size="small" effect="plain">{{ locationView.location?.type || '—' }}</el-tag>
              <el-tag size="small" effect="plain" type="info">{{
                t('observe.location.importance', { value: locationView.location?.importance ?? '—' })
              }}</el-tag>
            </div>
          </div>
          <div v-if="locationView.location?.intro" class="wg-detail-desc">{{ locationView.location.intro }}</div>

          <div class="wg-section-title">{{
            t('observe.location.charactersTitle', { count: locationView.characters?.length || 0 })
          }}</div>
          <div class="wg-chips">
            <el-tag
              v-for="c in locationView.characters || []"
              :key="c.id"
              size="small"
              effect="light"
              class="wg-chip"
              :title="t('observe.location.openCharacterHint')"
              @click="onOpenCharacter(c)"
            >{{ c.name }}</el-tag>
            <span v-if="!locationView.characters?.length" class="wg-dim">{{ t('observe.common.none') }}</span>
          </div>

          <div class="wg-section-title">{{
            t('observe.location.eventsTitle', { count: locationView.events?.length || 0 })
          }}</div>
          <div v-if="!locationView.events?.length" class="wg-dim">{{ t('observe.common.none') }}</div>
          <div v-for="e in locationView.events || []" :key="e.id" class="wg-row">
            <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
            <span class="wg-row-main">{{ e.title }}</span>
            <span class="wg-row-sub">{{ fmtHour(e.gameHour) }}</span>
          </div>

          <div class="wg-section-title">{{
            t('observe.location.entitiesTitle', { count: locationView.entities?.length || 0 })
          }}</div>
          <el-table v-if="locationView.entities?.length" :data="locationView.entities" size="small" class="wg-table">
            <el-table-column prop="name" :label="t('observe.location.columnEntity')" min-width="120" />
            <el-table-column prop="entityType" :label="t('observe.location.columnType')" width="110" />
            <el-table-column prop="currentState" :label="t('observe.location.columnState')" min-width="160" show-overflow-tooltip />
            <el-table-column prop="recentChange" :label="t('observe.location.columnChange')" min-width="160" show-overflow-tooltip />
          </el-table>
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
 * Location facet for the world graph page: list, details and related-object pane.
 *
 * Data comes from the page composable; this component only renders and emits actions.
 */
import WorkspaceSplit from '@/shared/layout/WorkspaceSplit.vue'
import { useI18n } from 'vue-i18n'
import GraphChildCard from '@/features/observe/components/GraphChildCard.vue'

const { t } = useI18n()

const props = defineProps({
  /** WorkspaceSplit pane descriptors. */
  panes: { type: Array, default: () => [] },
  /** Location list. */
  locations: { type: Array, default: () => [] },
  /** Selected location id. */
  activeLocationId: { type: [Number, String], default: null },
  /** Location view data. */
  locationView: { type: Object, default: null },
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
  /** Event kind label resolver. */
  kindLabel: { type: Function, required: true },
  /** Game hour formatter. */
  fmtHour: { type: Function, required: true },
  /** Row context menu handler shared with the page. */
  openNodeMenu: { type: Function, required: true }
})

const emit = defineEmits(['close-pane', 'open-location', 'open-character', 'open-tab'])

/** Close the related-object pane. */
function onClosePane(key) {
  emit('close-pane', key)
}

/** Open location details. */
function onOpenLocation(id) {
  emit('open-location', id)
}

/** Row context menu; opening details matches the click behavior. */
function onNodeMenu(ev, node) {
  props.openNodeMenu(ev, t('observe.common.location'), node, () => emit('open-location', node.id))
}

/** Open a present character in the related-object pane. */
function onOpenCharacter(c) {
  emit('open-character', c)
}

/** Jump from the related-object pane to the matching facet. */
function onOpenTab(tabKey, id) {
  emit('open-tab', tabKey, id)
}
</script>

<style scoped>
/* Compact declarations keep this file under 300 lines. */
/* ===== List and detail columns (widths from global tokens) ===== */
.wg-main {
  /* Padding comes from WorkspaceSplit; keep only the height and shrink constraints. */
  min-width: 0; min-height: 200px;
}
.wg-list-item {
  display: flex; align-items: center; justify-content: space-between;
  gap: 8px; padding: 7px 10px; border-radius: var(--radius-sm); cursor: pointer; transition: background var(--duration-hover) var(--ease-standard);
}
.wg-list-item:hover { background: var(--bg-hover); }
.wg-list-item.is-active { background: var(--el-color-primary-light-9); box-shadow: inset 2px 0 0 var(--el-color-primary); }
.wg-list-name { font-size: var(--fs-body-sm); color: var(--text-primary); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.wg-list-tag { font-size: var(--fs-body-sm); color: var(--text-secondary); white-space: nowrap; }

/* ===== Details ===== */
.wg-detail-head {
  display: flex; align-items: center; justify-content: space-between;
  gap: 12px; flex-wrap: wrap; margin-bottom: 10px;
}
.wg-detail-title {
  font-size: var(--fs-subtitle); font-weight: 600; color: var(--text-primary);
  display: flex; align-items: center; gap: 6px;
}
.wg-detail-tags { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-detail-desc {
  font-size: var(--fs-body-sm); line-height: 1.75; color: var(--text-regular);
  margin-bottom: 10px; white-space: pre-wrap;
}
.wg-section-title {
  font-size: var(--fs-body-sm); font-weight: 600; color: var(--text-primary);
  margin: 14px 0 8px; padding-left: 8px; border-left: 3px solid var(--el-color-primary);
}
.wg-chips { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-chip { cursor: pointer; }
.wg-table { width: 100%; }

/* ===== List rows ===== */
.wg-row {
  display: flex; align-items: center; gap: 10px; padding: 6px 0;
  border-bottom: 1px dashed var(--border-color); min-width: 0;
}
.wg-row:last-child { border-bottom: none; }
.wg-row-main {
  flex: 1; min-width: 0; font-size: var(--fs-body-sm); color: var(--text-primary);
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.wg-row-sub { font-size: var(--fs-meta); color: var(--text-secondary); white-space: nowrap; }
.wg-kind { flex: none; }
.wg-dim { color: var(--text-secondary); font-size: var(--fs-meta); }
.wg-empty { padding: 22px 0; text-align: center; color: var(--text-secondary); font-size: var(--fs-body-sm); }
</style>
