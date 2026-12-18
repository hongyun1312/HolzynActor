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
  <div class="world-graph-view project-col">
    <!-- Page header: title, description and refresh action. -->
    <PageHeader
      :title="t('observe.header.title')"
      :desc="t('observe.header.desc')"
    >
      <template #actions>
        <el-button size="small" :loading="loading.overview" @click="refresh">
          <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('observe.header.refresh') }}
        </el-button>
      </template>
    </PageHeader>

    <!-- Load failure notice: one facet failing does not block the others. -->
    <el-alert
      v-if="error"
      class="wg-alert"
      type="warning"
      :closable="false"
      show-icon
      :title="error"
    >
      <template #default>
        <span>{{ t('observe.header.errorHint') }}</span>
      </template>
    </el-alert>

    <!-- Second-level navigation: the seven facets. -->
    <PageTabs v-model="tab" position="top">
      <!-- ==================== 1. Overview ==================== -->
      <el-tab-pane :label="t('observe.header.tabs.overview')" name="overview" lazy>
        <WorldGraphOverviewTab
          :loading="loading.overview"
          :overview="overview"
          :count-cells="countCells"
          :macro-cells="macroCells"
          :kind-label="kindLabel"
          :fmt-hour="fmtHour"
          :time-text="timeText"
        />
      </el-tab-pane>

      <!-- ==================== 2. Locations ==================== -->
      <el-tab-pane :label="t('observe.header.tabs.locations')" name="locations" lazy>
        <WorldGraphLocationTab
          :panes="locationPanes"
          :locations="locations"
          :active-location-id="activeLocationId"
          :location-view="locationView"
          :loading-list="loading.locations"
          :loading-detail="loading.locationView"
          :child-target="childTarget"
          :child-char-view="childCharView"
          :child-faction-view="childFactionView"
          :child-loading="childLoading"
          :kind-label="kindLabel"
          :fmt-hour="fmtHour"
          :open-node-menu="openNodeMenu"
          @open-location="openLocation"
          @open-character="openCharacterFrom"
          @close-pane="closeChildPane"
          @open-tab="openFromChild"
        />
      </el-tab-pane>

      <!-- ==================== 3. Characters ==================== -->
      <el-tab-pane :label="t('observe.header.tabs.characters')" name="characters" lazy>
        <WorldGraphCharacterTab
          v-model:char-type="charType"
          v-model:char-location-id="charLocationId"
          :panes="characterPanes"
          :locations="locations"
          :characters="characters"
          :active-character-id="activeCharacterId"
          :character-view="characterView"
          :loading-list="loading.characters"
          :loading-detail="loading.characterView"
          :char-type-options="charTypeOptions"
          :child-target="childTarget"
          :child-char-view="childCharView"
          :child-faction-view="childFactionView"
          :child-loading="childLoading"
          :kind-label="kindLabel"
          :char-type-label="charTypeLabel"
          :fmt-hour="fmtHour"
          :open-node-menu="openNodeMenu"
          @reload-characters="loadCharacters"
          @open-character="openCharacter"
          @open-child="openChildPane"
          @close-pane="closeChildPane"
          @open-tab="openFromChild"
        />
      </el-tab-pane>

      <!-- ==================== 4. Events ==================== -->
      <el-tab-pane :label="t('observe.header.tabs.events')" name="events" lazy>
        <WorldGraphEventTab
          v-model:event-kind="eventKind"
          v-model:event-character-id="eventCharacterId"
          v-model:event-limit="eventLimit"
          :events="events"
          :loading="loading.events"
          :kind-options="kindOptions"
          :all-characters="allCharacters"
          :kind-label="kindLabel"
          :fmt-hour="fmtHour"
          @reload-events="loadEvents"
          @open-causality="openCausality"
        />
      </el-tab-pane>

      <!-- ==================== 5. Relations ==================== -->
      <el-tab-pane :label="t('observe.header.tabs.relations')" name="relations" lazy>
        <WorldGraphRelationTab
          v-model:relation-character-id="relationCharacterId"
          v-model:relation-limit="relationLimit"
          :all-characters="allCharacters"
          :relations-count="relations.length"
          :relation-rows="relationRows"
          :loading="loading.relations"
          :is-player-ref="isPlayerRef"
          @reload-relations="loadRelations"
        />
      </el-tab-pane>

      <!-- ==================== 6. Factions ==================== -->
      <el-tab-pane :label="t('observe.header.tabs.factions')" name="factions" lazy>
        <WorldGraphFactionTab
          :panes="factionPanes"
          :factions="factions"
          :active-faction-id="activeFactionId"
          :faction-view="factionView"
          :faction-relation-rows="factionRelationRows"
          :loading-list="loading.factions"
          :loading-detail="loading.factionView"
          :child-target="childTarget"
          :child-char-view="childCharView"
          :child-faction-view="childFactionView"
          :child-loading="childLoading"
          :fmt-num="fmtNum"
          :open-node-menu="openNodeMenu"
          @open-faction="openFaction"
          @open-child="openChildPane"
          @close-pane="closeChildPane"
          @open-tab="openFromChild"
        />
      </el-tab-pane>

      <!-- ==================== 7. Macro ==================== -->
      <el-tab-pane :label="t('observe.header.tabs.macro')" name="macro" lazy>
        <WorldGraphMacroTab
          :loading="loading.macro"
          :macro="macro"
          :macro-cells="macroCells"
          :fmt-num="fmtNum"
        />
      </el-tab-pane>
    </PageTabs>

    <CausalityDrawer v-model="causalityVisible" :project-id="projectId" :event-id="causalityEventId" />
  </div>
</template>

<script setup>
/**
 * World graph page container.
 *
 * Facet templates live in `WorldGraph*Tab.vue`, and data, filters and side panes live
 * in `useWorldGraphData`. This file owns the tab shell, load triggers and cross-facet wiring.
 */
import { onMounted, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import PageHeader from '@/shared/layout/PageHeader.vue'
import PageTabs from '@/shared/layout/PageTabs.vue'
import CausalityDrawer from '@/features/causality/CausalityDrawer.vue'
import WorldGraphOverviewTab from '@/features/observe/components/WorldGraphOverviewTab.vue'
import WorldGraphLocationTab from '@/features/observe/components/WorldGraphLocationTab.vue'
import WorldGraphCharacterTab from '@/features/observe/components/WorldGraphCharacterTab.vue'
import WorldGraphEventTab from '@/features/observe/components/WorldGraphEventTab.vue'
import WorldGraphRelationTab from '@/features/observe/components/WorldGraphRelationTab.vue'
import WorldGraphFactionTab from '@/features/observe/components/WorldGraphFactionTab.vue'
import WorldGraphMacroTab from '@/features/observe/components/WorldGraphMacroTab.vue'
import { useWorldGraphData } from '@/features/observe/composables/useWorldGraphData'

const { t } = useI18n()

const {
  projectId,
  tab,
  error,
  loading,
  overview,
  locations,
  locationView,
  activeLocationId,
  characters,
  allCharacters,
  characterView,
  activeCharacterId,
  events,
  relations,
  causalityVisible,
  causalityEventId,
  factions,
  factionView,
  activeFactionId,
  macro,
  locationPanes,
  characterPanes,
  factionPanes,
  childTarget,
  childCharView,
  childFactionView,
  childLoading,
  openChildPane,
  closeChildPane,
  openFromChild,
  charType,
  charLocationId,
  charTypeOptions,
  eventKind,
  eventCharacterId,
  eventLimit,
  relationCharacterId,
  relationLimit,
  kindOptions,
  countCells,
  macroCells,
  factionRelationRows,
  relationRows,
  isPlayerRef,
  openCausality,
  fmtNum,
  fmtHour,
  timeText,
  kindLabel,
  charTypeLabel,
  openNodeMenu,
  loadOverview,
  loadLocations,
  loadCharacters,
  loadEvents,
  loadRelations,
  loadFactions,
  loadMacro,
  openLocation,
  openCharacter,
  openCharacterFrom,
  resetCharFilters,
  openFaction
} = useWorldGraphData()

/** First paint loads only the overview; other facets load lazily. */
onMounted(async () => {
  await loadOverview()
})

/** Load a facet on first activation; the overview, locations and characters are shared dependencies. */
watch(tab, async (tabKey) => {
  if (tabKey === 'locations' && !locations.value.length) await loadLocations()
  if (tabKey === 'characters' && !characters.value.length) await loadCharacters()
  if (tabKey === 'events' && !events.value.length) {
    if (!allCharacters.value.length) await loadCharacters()
    await loadEvents()
  }
  if (tabKey === 'relations' && !relations.value.length) {
    if (!allCharacters.value.length) await loadCharacters()
    await loadRelations()
  }
  if (tabKey === 'factions' && !factions.value.length) await loadFactions()
  if (tabKey === 'macro' && !macro.value) await loadMacro()
})

/** Refresh reloads the current facet; the overview is always reloaded first. */
async function refresh() {
  error.value = ''
  await loadOverview()
  const tabKey = tab.value
  if (tabKey === 'locations') {
    await loadLocations()
    if (activeLocationId.value) await openLocation(activeLocationId.value)
  } else if (tabKey === 'characters') {
    await loadCharacters()
    if (activeCharacterId.value) await openCharacter(activeCharacterId.value)
  } else if (tabKey === 'events') {
    await loadEvents()
  } else if (tabKey === 'relations') {
    await loadRelations()
  } else if (tabKey === 'factions') {
    await loadFactions()
    if (activeFactionId.value) await openFaction(activeFactionId.value)
  } else if (tabKey === 'macro') {
    await loadMacro()
  }
}

/** Legacy entry: clear filters, switch to the character facet and open the character. */
function goCharacterTab(c) {
  tab.value = 'characters'
  resetCharFilters()
  openCharacter(c.id)
}
</script>

<style scoped>
.world-graph-view {
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.wg-alert {
  margin-bottom: 12px;
}
</style>
