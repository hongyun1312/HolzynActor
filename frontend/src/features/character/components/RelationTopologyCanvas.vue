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

  RelationTopologyCanvas: canvas-area shell split out of RelationTopology.vue.
  Toolbar, legend and status bar float over the canvas; the parent receives the stage
  and canvas through defineExpose.
-->
<template>
  <div ref="stageEl" class="topo-stage">
    <TopologyCanvas
      ref="canvasEl"
      :nodes="nodes"
      :edges="edges"
      :positions="positions"
      :clusters="clusters"
      :cluster-of="clusterOf"
      :degree="degree"
      :theme="theme"
      :selected-node-id="selectedNodeId"
      :selected-edge-id="selectedEdgeId"
      :hover-edge-id="hoverEdgeId"
      :highlight-ids="highlightIds"
      :show-hulls="showHulls"
      :show-edge-labels="options.showEdgeLabels"
      :show-minimap="options.showMinimap"
      :show-grid="options.showGrid && !sky"
      :draggable="sky || options.draggable"
      :sky="sky"
      :clouds="clouds"
      :insets="insets"
      :min-fit-zoom="variant === 'tab' ? 0.7 : 0"
      :variant="variant"
      @node-click="(id) => emit('node-click', id)"
      @edge-click="(id) => emit('edge-click', id)"
      @blank-click="() => emit('blank-click')"
      @node-dblclick="(id) => emit('node-dblclick', id)"
      @node-menu="(id, ev) => emit('node-menu', id, ev)"
      @edge-menu="(id, ev) => emit('edge-menu', id, ev)"
      @blank-menu="(ev) => emit('blank-menu', ev)"
    >
      <template #empty>
        <EmptyState
          size="inline"
          icon="ic_public_search"
          :title="t('character.topology.canvas.emptyTitle')"
          :desc="t('character.topology.canvas.emptyDesc')"
          :primary-text="t('character.topology.toolbar.resetAll')"
          @primary="emit('reset-filters')"
        />
      </template>
    </TopologyCanvas>

    <!-- Floating toolbar (top left) -->
    <div class="float float-bar">
      <TopologyToolbar
        :layout="layout"
        :sky="sky"
        :search="search"
        :search-hit-count="searchHitCount"
        :filters="filters"
        :type-options="typeOptions"
        :state-options="stateOptions"
        :cluster-options="legendClusters"
        :options="options"
        :live-state="liveState"
        :ego-center-name="egoCenterName"
        :legend-open="legendOpen"
        :fullscreen="fullscreen"
        :generating="generating"
        :generate-text="generateText"
        :show-generate="showGenerate"
        :compact="variant === 'tab'"
        @update:layout="(v) => emit('update:layout', v)"
        @update:search="(v) => emit('update:search', v)"
        @patch-filters="(p) => emit('patch-filters', p)"
        @patch-options="(p) => emit('patch-options', p)"
        @action="(a) => emit('action', a)"
      />
    </div>

    <!-- Floating legend (bottom left) with live events above it -->
    <div class="float float-left">
      <transition-group v-if="liveEvents.length" name="el-fade-in" tag="div" class="live-list">
        <div v-for="ev in liveEvents" :key="ev.key" class="live-item">
          <span class="live-dot" :class="ev.delta >= 0 ? 'up' : 'down'"></span>
          <span class="live-text">
            <b>{{ ev.fromName }}</b> → <b>{{ ev.toName }}</b>
            <span class="live-type">{{ ev.relationStateLabel || t('character.topology.canvas.relationshipChange') }}</span>
            <span class="live-delta" :class="ev.delta >= 0 ? 'up' : 'down'"
              >{{ ev.delta >= 0 ? '+' : '' }}{{ ev.delta }}</span
            >
            <span v-if="ev.reason" class="live-reason" :title="ev.reason">{{ ev.reason }}</span>
          </span>
        </div>
      </transition-group>
      <TopologyLegend
        :clusters="legendClusters"
        :types="legendTypes"
        :more-types="moreTypeCount"
        :active-clusters="filters.clusterIds"
        :active-types="filters.types"
        :open="legendOpen"
        @action="(a) => emit('action', a)"
      />
    </div>

    <!-- Floating status bar (bottom right) -->
    <div class="float float-status">
      <span class="st-item">{{ countLabel }}</span>
      <span class="st-item">
        <el-icon><HIcon name="DataAnalysis" /></el-icon>&nbsp;{{ layoutLabel }}
      </span>
      <span class="st-item" :title="t('character.topology.canvas.clusterHint', { count: clusterCount })">
        <el-icon><HIcon name="Reading" /></el-icon>&nbsp;{{ t('character.topology.canvas.clusterCount', { count: clusterCount }) }}
      </span>
      <span v-if="search" class="st-item st-hit">{{ t('character.topology.canvas.searchHits', { count: searchHitCount }) }}</span>
      <span v-if="egoCenterName" class="st-item st-ego">
        {{
          t('character.topology.canvas.egoCenter', {
            name: egoCenterName,
            hops: filters.egoRadius === 0
              ? t('character.topology.canvas.hopsUnlimited')
              : t('character.topology.canvas.hops', { count: filters.egoRadius })
          })
        }}
        <button type="button" class="st-x" :title="t('character.topology.canvas.clear')" @click="emit('patch-filters', { egoCenter: null })">×</button>
      </span>
      <span class="st-item" :class="['st-live', liveState]">
        <span class="st-dot"></span>
        {{ liveText }}
      </span>
    </div>
  </div>
</template>

<script setup>
/**
 * Controlled canvas shell. All data and state arrive as props, and user intents are
 * emitted to the workbench. The root element is .topo-stage; the parent receives it
 * and the canvas instance through defineExpose.
 */
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import EmptyState from '@/shared/components/EmptyState.vue'
import TopologyCanvas from '../topology/components/TopologyCanvas.vue'
import TopologyToolbar from '../topology/components/TopologyToolbar.vue'
import TopologyLegend from '../topology/components/TopologyLegend.vue'

const { t } = useI18n()

defineProps({
  /** Visible nodes in relationGraphModel shape. */
  nodes: { type: Array, default: () => [] },
  /** Visible edges. */
  edges: { type: Array, default: () => [] },
  /** World positions from the deterministic layout or a restored cache. */
  positions: { type: Object, default: () => ({}) },
  /** Visible circles. */
  clusters: { type: Array, default: () => [] },
  /** Character id to circle id. */
  clusterOf: { type: Object, default: () => ({}) },
  /** Degree table used for node sizes. */
  degree: { type: Object, default: () => ({}) },
  /** Theme tokens for canvas colors. */
  theme: { type: Object, default: () => ({}) },
  /** Selected node. */
  selectedNodeId: { type: String, default: '' },
  /** Selected edge. */
  selectedEdgeId: { type: String, default: '' },
  /** Hovered edge. */
  hoverEdgeId: { type: String, default: '' },
  /** Nodes matching the search. */
  highlightIds: { type: Array, default: () => [] },
  /** Whether to draw circle hulls. */
  showHulls: { type: Boolean, default: true },
  /** Display options: grid, minimap, edge labels, dragging and live updates. */
  options: { type: Object, required: true },
  /** Nebula sky mode. */
  sky: { type: Boolean, default: false },
  /** Nebula cloud geometry. */
  clouds: { type: Array, default: () => [] },
  /** Canvas insets. */
  insets: { type: Object, default: () => ({}) },
  /** Variant: tab or page. */
  variant: { type: String, default: 'tab' },
  /** Current layout id. */
  layout: { type: String, default: 'community' },
  /** Search text. */
  search: { type: String, default: '' },
  /** Number of search hits. */
  searchHitCount: { type: Number, default: 0 },
  /** Filters in defaultFilters shape. */
  filters: { type: Object, required: true },
  /** Relationship type options. */
  typeOptions: { type: Array, default: () => [] },
  /** Relationship state options. */
  stateOptions: { type: Array, default: () => [] },
  /** Legend circles. */
  legendClusters: { type: Array, default: () => [] },
  /** Legend relationship types. */
  legendTypes: { type: Array, default: () => [] },
  /** Types hidden beyond the legend limit. */
  moreTypeCount: { type: Number, default: 0 },
  /** Live connection state. */
  liveState: { type: String, default: 'off' },
  /** Live event items. */
  liveEvents: { type: Array, default: () => [] },
  /** Localized live status text. */
  liveText: { type: String, default: '' },
  /** Ego center character name. */
  egoCenterName: { type: String, default: '' },
  /** Whether the legend is expanded. */
  legendOpen: { type: Boolean, default: false },
  /** Whether currently fullscreen. */
  fullscreen: { type: Boolean, default: false },
  /** Whether AI generation is running. */
  generating: { type: Boolean, default: false },
  /** Localized generate button label. */
  generateText: { type: String, default: '' },
  /** Whether the floating toolbar renders the generate button. */
  showGenerate: { type: Boolean, default: true },
  /** Circle count for the status bar. */
  clusterCount: { type: Number, default: 0 },
  /** Localized count text. */
  countLabel: { type: String, default: '' },
  /** Localized layout name. */
  layoutLabel: { type: String, default: '' }
})

const emit = defineEmits([
  'node-click',
  'edge-click',
  'blank-click',
  'node-dblclick',
  'node-menu',
  'edge-menu',
  'blank-menu',
  'update:layout',
  'update:search',
  'patch-filters',
  'patch-options',
  'action',
  'reset-filters'
])

/** Stage element used by the context menu. */
const stageEl = ref(null)
/** Canvas instance exposing the view methods. */
const canvasEl = ref(null)

defineExpose({ stage: stageEl, canvas: canvasEl })
</script>

<style scoped>
.topo-stage {
  position: relative;
  flex: 1;
  min-width: 0;
  min-height: 0;
}

/* Floating overlays */
.float {
  position: absolute;
  z-index: 8;
}
.float-bar {
  left: 10px;
  top: 10px;
  right: auto;
  max-width: calc(100% - 20px);
}
.float-left {
  left: 10px;
  bottom: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  align-items: flex-start;
  max-width: calc(100% - 20px);
}
.float-status {
  right: 10px;
  bottom: 10px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 5px 10px;
  border-radius: var(--radius-pill);
  background: color-mix(in srgb, var(--bg-layer-1) 90%, transparent);
  backdrop-filter: blur(10px);
  border: 1px solid var(--border-l2);
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  max-width: min(560px, calc(100% - 440px));
  flex-wrap: wrap;
}
/* Both minimap and status sit bottom-right; raise the status bar above the minimap. */
.topo-stage:has(.topo-canvas__minimap) .float-status {
  bottom: 148px;
}
.st-item {
  display: inline-flex;
  align-items: center;
  white-space: nowrap;
}
.st-hit {
  color: #f59e0b;
}
.st-ego {
  color: var(--accent);
}
.st-x {
  border: none;
  background: transparent;
  color: inherit;
  cursor: pointer;
  padding: 0 2px;
}
.st-live {
  gap: 4px;
}
.st-dot {
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  background: var(--text-placeholder);
}
.st-live.on .st-dot {
  background: #10b981;
  box-shadow: 0 0 0 3px color-mix(in srgb, #10b981 20%, transparent);
}
.st-live.connecting .st-dot {
  background: #f59e0b;
}

/* Live event stack above the legend */
.live-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: 380px;
}
.live-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  background: color-mix(in srgb, var(--bg-layer-1) 92%, transparent);
  backdrop-filter: blur(8px);
  border: 1px solid var(--border-l2);
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}
.live-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--text-placeholder);
}
.live-dot.up {
  background: #10b981;
}
.live-dot.down {
  background: #ef4444;
}
.live-type {
  margin-left: 4px;
  color: var(--text-tertiary);
}
.live-delta {
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.live-delta.up {
  color: #10b981;
}
.live-delta.down {
  color: #ef4444;
}
.live-reason {
  color: var(--text-placeholder);
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* Phone portrait: the status pill reserves 440px for the canvas beside it, which is more than the
   whole screen, so its nowrap items ran past the right edge. It gets the full width here and wraps. */
html[data-viewport='phone'] .float-status {
  left: 8px;
  right: 8px;
  bottom: 8px;
  max-width: none;
  gap: 6px 10px;
}
</style>
