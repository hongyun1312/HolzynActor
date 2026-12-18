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
  <WorkspaceSplit storage-key="wg.characters" :panes="panes" @close-pane="onClosePane">
    <template #pane-list>
      <el-segmented v-model="typeModel" :options="charTypeOptions" size="small" class="wg-seg" @change="reloadCharacters" />
      <el-select
        v-model="locationModel"
        size="small"
        clearable
        :placeholder="t('observe.filters.locationPlaceholder')"
        class="wg-select"
        @change="reloadCharacters"
      >
        <el-option v-for="l in locations" :key="l.id" :label="l.name" :value="l.id" />
      </el-select>
      <div class="wg-scroll">
        <div
          v-for="c in characters"
          :key="c.id"
          class="wg-list-item"
          :class="{ 'is-active': activeCharacterId === c.id }"
          @click="onOpenCharacter(c.id)"
          @contextmenu.prevent="onNodeMenu($event, c)"
        >
          <span class="wg-list-name">{{ c.name }}</span>
          <span class="wg-list-tag">{{ charTypeLabel(c.type) }}</span>
          <el-tag v-if="c.controller === 'player'" size="small" type="success" effect="light">{{ t('observe.common.player') }}</el-tag>
        </div>
        <div v-if="!characters.length && !loadingList" class="wg-empty">{{ t('observe.character.listEmpty') }}</div>
      </div>
    </template>

    <template #pane-detail>
      <div v-loading="loadingDetail" class="wg-main">
        <div v-if="!characterView" class="wg-empty">{{ t('observe.character.detailEmpty') }}</div>
        <template v-else>
          <div class="wg-detail-head">
            <div class="wg-detail-title">
              {{ characterView.character?.name }}
              <el-tag v-if="characterView.character?.controller === 'player'" size="small" type="success" effect="light" class="wg-mini">{{ t('observe.common.player') }}</el-tag>
              <el-tag v-if="characterView.character?.isProtagonist" size="small" type="danger" effect="light" class="wg-mini">{{ t('observe.common.protagonist') }}</el-tag>
              <el-tag v-if="characterView.character?.stage" size="small" type="warning" effect="plain" class="wg-mini">{{ characterView.character.stage }}</el-tag>
            </div>
            <div class="wg-detail-tags">
              <el-tag size="small" effect="plain">{{ characterView.character?.ref }}</el-tag>
              <el-tag size="small" effect="plain" type="info">{{ charTypeLabel(characterView.character?.type) }}</el-tag>
            </div>
          </div>

          <div class="wg-kv">
            <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.character.titleLabel') }}</span><span>{{ characterView.character?.title || '—' }}</span></div>
            <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.character.occupation') }}</span><span>{{ characterView.character?.occupation || '—' }}</span></div>
            <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.character.affiliation') }}</span><span>{{ characterView.character?.affiliation || '—' }}</span></div>
            <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.character.location') }}</span><span>{{ characterView.location?.name || characterView.character?.location || t('observe.common.unknown') }}</span></div>
          </div>

          <div class="wg-section-title">{{ t('observe.character.relationsCount', { count: characterView.relations?.length || 0 }) }}</div>
          <el-table v-if="characterView.relations?.length" :data="characterView.relations" size="small" class="wg-table">
            <el-table-column :label="t('observe.character.columnOther')" min-width="110">
              <template #default="{ row }">
                {{ row.fromRef === characterView.character?.ref ? row.toName : row.fromName }}
              </template>
            </el-table-column>
            <el-table-column prop="relationType" :label="t('observe.character.columnRelation')" width="110" />
            <el-table-column prop="affinity" :label="t('observe.character.columnAffinity')" width="80" />
            <el-table-column prop="trust" :label="t('observe.character.columnTrust')" width="80" />
            <el-table-column prop="relationState" :label="t('observe.character.columnStatus')" min-width="100" show-overflow-tooltip />
            <el-table-column prop="description" :label="t('observe.character.columnDescription')" min-width="180" show-overflow-tooltip />
          </el-table>
          <div v-else class="wg-dim">{{ t('observe.common.none') }}</div>

          <div class="wg-section-title">{{ t('observe.character.factionsCount', { count: characterView.factions?.length || 0 }) }}</div>
          <div class="wg-chips">
            <el-tag
              v-for="f in characterView.factions || []" :key="f.id" size="small" effect="light" class="wg-chip"
              :title="t('observe.character.openFactionHint')" @click="onOpenChild('faction', f.id, f.name, 'characters')"
            >{{ f.name }}<template v-if="f.memberCount != null">{{ t('observe.character.memberSuffix', { count: f.memberCount }) }}</template></el-tag>
            <span v-if="!characterView.factions?.length" class="wg-dim">{{ t('observe.common.none') }}</span>
          </div>

          <div class="wg-section-title">{{ t('observe.character.eventsCount', { count: characterView.events?.length || 0 }) }}</div>
          <div v-if="!characterView.events?.length" class="wg-dim">{{ t('observe.common.none') }}</div>
          <div v-for="e in characterView.events || []" :key="e.id" class="wg-row">
            <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
            <span class="wg-row-main">{{ e.title }}</span>
            <span class="wg-row-sub">{{ fmtHour(e.gameHour) }}</span>
          </div>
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
 * Character facet for the world graph page: filters, list, details and related-object pane.
 *
 * Filter state lives in the page composable and is read and written through v-model.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import WorkspaceSplit from '@/shared/layout/WorkspaceSplit.vue'
import GraphChildCard from '@/features/observe/components/GraphChildCard.vue'

const { t } = useI18n()

const props = defineProps({
  /** WorkspaceSplit pane descriptors. */
  panes: { type: Array, default: () => [] },
  /** All locations for the filter. */
  locations: { type: Array, default: () => [] },
  /** Filtered character list. */
  characters: { type: Array, default: () => [] },
  /** Selected character id. */
  activeCharacterId: { type: [Number, String], default: null },
  /** Character view data. */
  characterView: { type: Object, default: null },
  /** List loading state. */
  loadingList: { type: Boolean, default: false },
  /** Detail loading state. */
  loadingDetail: { type: Boolean, default: false },
  /** Character type filter. */
  charType: { type: String, default: '' },
  /** Character location filter. */
  charLocationId: { type: [Number, String], default: null },
  /** Character type options. */
  charTypeOptions: { type: Array, default: () => [] },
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
  /** Character type label resolver. */
  charTypeLabel: { type: Function, required: true },
  /** Game hour formatter. */
  fmtHour: { type: Function, required: true },
  /** Row context menu handler shared with the page. */
  openNodeMenu: { type: Function, required: true }
})

const emit = defineEmits([
  'close-pane', 'update:charType', 'update:charLocationId', 'reload-characters', 'open-character', 'open-child', 'open-tab'
])

/** Character type filter backed directly by page state. */
const typeModel = computed({
  get: () => props.charType,
  set: (v) => emit('update:charType', v)
})
/** Character location filter. */
const locationModel = computed({
  get: () => props.charLocationId,
  set: (v) => emit('update:charLocationId', v)
})

/** Close the related-object pane. */
function onClosePane(key) {
  emit('close-pane', key)
}

/** Reload the character list when a filter changes. */
function reloadCharacters() {
  emit('reload-characters')
}

/** Open character details. */
function onOpenCharacter(id) {
  emit('open-character', id)
}

/** Row context menu; opening details matches the click behavior. */
function onNodeMenu(ev, node) {
  props.openNodeMenu(ev, t('observe.common.character'), node, () => emit('open-character', node.id))
}

/** Open a faction in the related-object pane. */
function onOpenChild(kind, id, name, owner) {
  emit('open-child', kind, id, name, owner)
}

/** Jump from the related-object pane to the matching facet. */
function onOpenTab(tabKey, id) {
  emit('open-tab', tabKey, id)
}
</script>

<style scoped>
/* Compact declarations keep this file under 300 lines. */
/* ===== List and detail columns (widths from global tokens) ===== */
.wg-seg { margin-bottom: 8px; }
.wg-select { width: 100%; }
/* Self-contained scroll box capped so long lists do not stretch the full page. */
.wg-scroll { max-height: min(560px, 60vh); overflow-y: auto; }
.wg-list-item {
  display: flex; align-items: center; justify-content: space-between;
  gap: 8px; padding: 7px 10px; border-radius: var(--radius-sm); cursor: pointer; transition: background var(--duration-hover) var(--ease-standard);
}
.wg-list-item:hover { background: var(--bg-hover); }
.wg-list-item.is-active { background: var(--el-color-primary-light-9); box-shadow: inset 2px 0 0 var(--el-color-primary); }
.wg-list-name { font-size: var(--fs-body-sm); color: var(--text-primary); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.wg-list-tag { font-size: var(--fs-body-sm); color: var(--text-secondary); white-space: nowrap; }
.wg-main {
  /* Padding comes from WorkspaceSplit; keep only the height and shrink constraints. */
  min-width: 0; min-height: 200px;
}

/* ===== Details ===== */
.wg-detail-head {
  display: flex; align-items: center; justify-content: space-between;
  gap: 12px; flex-wrap: wrap; margin-bottom: 10px;
}
.wg-detail-title {
  font-size: var(--fs-subtitle); font-weight: 600; color: var(--text-primary);
  display: flex; align-items: center; gap: 6px;
}
.wg-mini { transform: scale(0.9); }
.wg-detail-tags { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-section-title {
  font-size: var(--fs-body-sm); font-weight: 600; color: var(--text-primary);
  margin: 14px 0 8px; padding-left: 8px; border-left: 3px solid var(--el-color-primary);
}
.wg-chips { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-chip { cursor: pointer; }
.wg-kv { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px 18px; }
.wg-kv-item { display: flex; gap: 8px; font-size: var(--fs-body-sm); color: var(--text-primary); min-width: 0; }
.wg-kv-label { color: var(--text-secondary); flex: none; min-width: 56px; }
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
