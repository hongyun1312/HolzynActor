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
    <!-- 统一页头：标题 + 说明 + 页面级操作（刷新） -->
    <PageHeader
      title="世界图谱"
      desc="把「世界」当成一张可查的图：时间、地点、角色、事件、关系、势力、宏观物资七个切面，全部只读查询。"
    >
      <template #actions>
        <el-button size="small" :loading="loading.overview" @click="refresh">
          <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <!-- 加载失败提示：单域失败只提示不阻断（其余切面仍可查） -->
    <el-alert
      v-if="error"
      class="wg-alert"
      type="warning"
      :closable="false"
      show-icon
      :title="error"
    >
      <template #default>
        <span>该切面暂时取不到数据，其余切面不受影响；点击右上「刷新」重试。</span>
      </template>
    </el-alert>

    <!-- 页内主导航（第二层）：七个切面 -->
    <PageTabs v-model="tab" position="top">
      <!-- ==================== ① 总览 ==================== -->
      <el-tab-pane label="总览" name="overview" lazy>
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

      <!-- ==================== ② 地点 ==================== -->
      <el-tab-pane label="地点" name="locations" lazy>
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

      <!-- ==================== ③ 角色 ==================== -->
      <el-tab-pane label="角色" name="characters" lazy>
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

      <!-- ==================== ④ 事件 ==================== -->
      <el-tab-pane label="事件" name="events" lazy>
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

      <!-- ==================== ⑤ 关系 ==================== -->
      <el-tab-pane label="关系" name="relations" lazy>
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

      <!-- ==================== ⑥ 势力 ==================== -->
      <el-tab-pane label="势力" name="factions" lazy>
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

      <!-- ==================== ⑦ 宏观 ==================== -->
      <el-tab-pane label="宏观" name="macro" lazy>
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
 * 世界图谱页（容器）。
 *
 * <p>R6-A4 拆分（施工图 §4.4.2）：纯提取，无行为改动——七个切面的模板与样式分别落在
 * `components/WorldGraph*Tab.vue`，取数、筛选态与并置面板在 `composables/useWorldGraphData.js`；
 * 本文件只保留 `el-tabs` 骨架、切面切换（`v-model="tab"`）、加载触发点（`onMounted` / `watch(tab)`
 * / `refresh`）与跨切面接线。</p>
 *
 * <p>`el-tab-pane` 的 `lazy` 原样保留：切面子组件仍包在 pane 的默认插槽里，Element Plus 在
 * 首次激活前不渲染插槽，因此隐藏面板的 DOM 依旧不会提前进入渲染树（AGENTS §8.3.5）。</p>
 */
import { onMounted, watch } from 'vue'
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

/** 首屏只取总览（切面懒加载，避免一次打 11 个接口） */
onMounted(async () => {
  await loadOverview()
})

/** 切面激活时按需加载（已加载过的不重复打；总览/地点/角色列表为公共依赖） */
watch(tab, async (t) => {
  if (t === 'locations' && !locations.value.length) await loadLocations()
  if (t === 'characters' && !characters.value.length) await loadCharacters()
  if (t === 'events' && !events.value.length) {
    if (!allCharacters.value.length) await loadCharacters()
    await loadEvents()
  }
  if (t === 'relations' && !relations.value.length) {
    if (!allCharacters.value.length) await loadCharacters()
    await loadRelations()
  }
  if (t === 'factions' && !factions.value.length) await loadFactions()
  if (t === 'macro' && !macro.value) await loadMacro()
})

/** 刷新：重取当前切面（总览另带时间条与计数，始终重取） */
async function refresh() {
  error.value = ''
  await loadOverview()
  const t = tab.value
  if (t === 'locations') {
    await loadLocations()
    if (activeLocationId.value) await openLocation(activeLocationId.value)
  } else if (t === 'characters') {
    await loadCharacters()
    if (activeCharacterId.value) await openCharacter(activeCharacterId.value)
  } else if (t === 'events') {
    await loadEvents()
  } else if (t === 'relations') {
    await loadRelations()
  } else if (t === 'factions') {
    await loadFactions()
    if (activeFactionId.value) await openFaction(activeFactionId.value)
  } else if (t === 'macro') {
    await loadMacro()
  }
}

/** 兼容旧入口：跨切面联动（清筛选后切到角色切面并打开） */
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
