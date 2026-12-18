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

  Character relationship workbench container.
  Owns the public contract and wires the canvas, detail panel, drawer, dialog and
  context menu to the useRelationTopology composable. Both tab and page variants use
  this same container; DOM references stay stable for fullscreen and context menus.
-->
<template>
  <div ref="rootRef" class="relation-topology" :class="[variant, { fullscreen }]" tabindex="0" @keydown="onKeydown">
    <!-- Empty state: no characters or residents -->
    <div v-if="state === 'no-characters'" class="topo-empty">
      <EmptyState
        size="page"
        icon="ic_public_contacts"
        :title="t('character.topology.page.noCharactersTitle')"
        :desc="t('character.topology.page.noCharactersDesc')"
      />
    </div>

    <!-- Loading -->
    <div v-else-if="state === 'loading'" v-loading="true" class="topo-loading" />

    <!-- Load failure with retry -->
    <div v-else-if="state === 'error'" class="topo-empty">
      <EmptyState
        size="page"
        tone="warn"
        icon="ic_public_ring"
        :title="t('character.topology.page.loadFailedTitle')"
        :desc="errorMsg"
        :primary-text="t('common.action.retry')"
        @primary="load"
      />
    </div>

    <template v-else>
      <div class="topo-work">
        <!-- Canvas -->
        <RelationTopologyCanvas
          ref="canvasHostRef"
          :nodes="visibleNodes"
          :edges="visibleEdges"
          :positions="positions"
          :clusters="visibleClusters"
          :cluster-of="clusterOf"
          :degree="centrality.degree"
          :theme="theme"
          :selected-node-id="selectedNodeId"
          :selected-edge-id="selectedEdgeId"
          :hover-edge-id="hoverEdgeId"
          :highlight-ids="highlightIds"
          :show-hulls="hullsEnabled"
          :options="options"
          :sky="skyMode"
          :clouds="clouds"
          :insets="canvasInsets"
          :variant="variant"
          :layout="layoutId"
          :search="search"
          :search-hit-count="searchHitCount"
          :filters="filters"
          :type-options="typeOptions"
          :state-options="stateOptions"
          :legend-clusters="legendClusters"
          :legend-types="legendTypes"
          :more-type-count="moreTypeCount"
          :live-state="liveState"
          :live-events="liveEvents"
          :live-text="liveText"
          :ego-center-name="egoCenterName"
          :legend-open="legendOpen"
          :fullscreen="fullscreen"
          :generating="generating"
          :generate-text="generateText"
          :show-generate="!hideGenerate"
          :cluster-count="clusters.length"
          :count-label="countLabel"
          :layout-label="layoutLabel"
          @node-click="onNodeClick"
          @edge-click="onEdgeClick"
          @blank-click="onBlankClick"
          @node-dblclick="onNodeDblClick"
          @node-menu="onNodeMenu"
          @edge-menu="onEdgeMenu"
          @blank-menu="onBlankMenu"
          @update:layout="(v) => (layoutId = v)"
          @update:search="(v) => (search = v)"
          @patch-filters="patchFilters"
          @patch-options="patchOptions"
          @action="onToolbarAction"
          @reset-filters="resetFilters"
        />

        <!-- Detail panel -->
        <RelationDetailPanel
          :node="selectedNode"
          :cluster="selectedCluster"
          :source-label="selectedClusterSource"
          :rows="selectedRows"
          :ranking="ranking"
          :selected-edge-id="selectedEdgeId"
          :refining-id="refiningId"
          :collapsed="dockCollapsed"
          :relation-count="selectedDegree"
          :edge-count="model.edges.length"
          :cluster-count="clusters.length"
          :hint-dismissed="hintDismissed"
          :variant="variant"
          @toggle="(v) => (dockCollapsed = v)"
          @locate="locateNode"
          @supplement="(name) => emit('navigate-supplement', name)"
          @add-relation="(fromKey) => openCreate(fromKey)"
          @edit="(row) => openEditRow(row)"
          @remove="(row) => handleDeleteRow(row)"
          @refine="(row) => handleAiRefineRow(row)"
          @pick-relation="onPickRelation"
          @hover-relation="onHoverRelation"
          @pick-node="locateNode"
          @generate="handleGenerate"
          @dismiss-hint="hintDismissed = true"
        />
      </div>
    </template>

    <!-- Generated relationship preview -->
    <el-dialog v-model="preview.visible" :title="t('character.topology.page.previewTitle')" width="760px" top="6vh">
      <div class="preview-body">
        <div v-if="preview.items.length === 0" class="side-empty">
          {{ t('character.topology.page.previewEmpty') }}
        </div>
        <template v-else>
          <div class="preview-ops">
            <el-checkbox :model-value="allChecked" @change="toggleAll">{{ t('character.topology.page.selectAll') }}</el-checkbox>
            <span class="preview-count">{{ t('character.topology.page.selectedCount', { checked: checkedCount, total: preview.items.length }) }}</span>
          </div>
          <div class="preview-list">
            <div v-for="(it, i) in preview.items" :key="i" class="preview-item">
              <el-checkbox v-model="it.checked" />
              <span
                class="pv-from"
                :class="{ ghost: isGhostName(it.from) }"
                :title="isGhostName(it.from) ? t('character.topology.page.ghostHint') : ''"
                >{{ it.from }}</span
              >
              <span class="pv-arrow">→</span>
              <span
                class="pv-to"
                :class="{ ghost: isGhostName(it.to) }"
                :title="isGhostName(it.to) ? t('character.topology.page.ghostHint') : ''"
                >{{ it.to }}</span
              >
              <el-tag size="small" effect="plain" class="pv-type">{{ it.relationType }}</el-tag>
              <span class="pv-desc">{{ it.description || '' }}</span>
            </div>
          </div>
        </template>
      </div>
      <template #footer>
        <el-button @click="preview.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="checkedCount === 0" @click="confirmSave">
          {{ t('character.topology.page.confirmSave', { count: checkedCount }) }}
        </el-button>
      </template>
    </el-dialog>

    <!-- Relationship management drawer -->
    <RelationManageDrawer
      v-model:visible="drawerVisible"
      :rows="drawerRows"
      :refining-id="refiningId"
      @create="openCreate()"
      @edit="openEdit"
      @refine="handleAiRefine"
      @remove="handleDelete"
    />

    <!-- Relationship editor dialog -->
    <RelationEditDialog
      v-model:visible="formVisible"
      :mode="formMode"
      :seed="formSeed"
      :nodes="model.nodes"
      :saving="saving"
      @save="saveForm"
    />

    <!-- Context menu -->
    <RelationContextMenu
      :visible="ctxMenu.visible"
      :x="ctxMenu.x"
      :y="ctxMenu.y"
      :type="ctxMenu.type"
      :edge-label="ctxMenu.edgeLabel"
      :node-name="ctxNodeName"
      @edit="ctxEditEdge"
      @refine="ctxRefineEdge"
      @remove="ctxDeleteEdge"
      @add-relation="ctxAddRelation"
      @focus-node="ctxFocusNode"
    />
  </div>
</template>

<script setup>
/**
 * Relationship workbench container: declares the public contract, wires child intents
 * to composable actions, and holds the DOM references exposed by the canvas host.
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
// Shared empty state, including the retry action
import EmptyState from '@/shared/components/EmptyState.vue'
// Workbench child components
import RelationTopologyCanvas from './RelationTopologyCanvas.vue'
import RelationDetailPanel from './RelationDetailPanel.vue'
import RelationManageDrawer from './RelationManageDrawer.vue'
import RelationEditDialog from './RelationEditDialog.vue'
import RelationContextMenu from './RelationContextMenu.vue'
// Data, SSE and layout persistence
import { useRelationTopology } from '../composables/useRelationTopology.js'

const { t } = useI18n()
const props = defineProps({
  /** Project whose relationships are shown. */
  projectId: { type: Number, required: true },
  /** Selected character id for the tab variant. */
  selectedCharacterId: { type: [Number, String], default: null },
  /** Whether the tab or page is active; drives resize and live updates. */
  active: { type: Boolean, default: false },
  /** Changing this key reloads the graph when the character set changes. */
  refreshKey: { type: String, default: '' },
  /** Variant: tab generates for the selected character; page uses the whole project. */
  variant: { type: String, default: 'tab' },
  /** Hide the toolbar generate button when the page header owns it. */
  hideGenerate: { type: Boolean, default: false }
})
const emit = defineEmits(['select-character', 'navigate-supplement', 'clear-selection'])

/** Root element used for fullscreen. */
const rootRef = ref(null)
/** Canvas host exposing the stage and canvas instances. */
const canvasHostRef = ref(null)
/** Stage element that anchors the context menu. */
const stageRef = computed(() => canvasHostRef.value?.stage || null)
/** TopologyCanvas instance with its view methods. */
const canvasRef = computed(() => canvasHostRef.value?.canvas || null)

const {
  state,
  errorMsg,
  load,
  generating,
  saving,
  hintDismissed,
  preview,
  layoutId,
  search,
  filters,
  options,
  selectedNodeId,
  selectedEdgeId,
  hoverEdgeId,
  dockCollapsed,
  legendOpen,
  fullscreen,
  theme,
  model,
  clusters,
  clusterOf,
  centrality,
  visibleNodes,
  visibleEdges,
  visibleClusters,
  positions,
  clouds,
  canvasInsets,
  hullsEnabled,
  layoutLabel,
  countLabel,
  searchHitCount,
  highlightIds,
  skyMode,
  typeOptions,
  stateOptions,
  legendClusters,
  legendTypes,
  moreTypeCount,
  egoCenterName,
  generateText,
  selectedNode,
  selectedCluster,
  selectedClusterSource,
  selectedRows,
  selectedDegree,
  ranking,
  selectNode,
  locateNode,
  onNodeClick,
  onEdgeClick,
  onBlankClick,
  onNodeDblClick,
  onPickRelation,
  onHoverRelation,
  onKeydown,
  patchFilters,
  patchOptions,
  resetFilters,
  handleGenerate,
  checkedCount,
  allChecked,
  toggleAll,
  isGhostName,
  confirmSave,
  drawerVisible,
  drawerRows,
  refiningId,
  formMode,
  formSeed,
  formVisible,
  openCreate,
  openEdit,
  openEditRow,
  saveForm,
  handleDelete,
  handleDeleteRow,
  handleAiRefine,
  handleAiRefineRow,
  ctxMenu,
  ctxNodeName,
  onNodeMenu,
  onEdgeMenu,
  onBlankMenu,
  closeCtxMenu,
  ctxEditEdge,
  ctxRefineEdge,
  ctxDeleteEdge,
  ctxAddRelation,
  ctxFocusNode,
  liveState,
  liveEvents,
  liveText
} = useRelationTopology(props, { canvasRef, stageRef, emit })

// View actions
/** Export the canvas as PNG. */
async function exportPNG() {
  const url = await canvasRef.value?.exportPNG()
  if (!url) {
    ElMessage.warning(t('character.topology.page.exportNotReady'))
    return
  }
  try {
    const a = document.createElement('a')
    a.href = url
    a.download = t('character.topology.page.fileName', { timestamp: Date.now() })
    a.click()
    ElMessage.success(t('character.topology.page.exported'))
  } catch (e) {
    ElMessage.error(
      t('character.topology.page.exportFailed', { error: e.message || t('character.topology.page.unknownError') })
    )
  }
}

/** Toggle fullscreen. */
async function toggleFullscreen() {
  try {
    if (!document.fullscreenElement) {
      await rootRef.value?.requestFullscreen?.()
    } else {
      await document.exitFullscreen?.()
    }
  } catch (e) {
    ElMessage.warning(t('character.topology.page.fullscreenUnsupported'))
  }
}

/** Keep the fullscreen flag in sync. */
function onFullscreenChange() {
  fullscreen.value = !!document.fullscreenElement
  nextTick(() => canvasRef.value?.fitView(false))
}

/** Dispatch toolbar and legend actions. */
function onToolbarAction(action) {
  if (typeof action === 'object' && action) {
    if (action.name === 'toggle-cluster') {
      const list = filters.clusterIds.slice()
      const i = list.indexOf(action.id)
      if (i >= 0) list.splice(i, 1)
      else list.push(action.id)
      patchFilters({ clusterIds: list })
      return
    }
    if (action.name === 'toggle-type') {
      const list = filters.types.slice()
      const i = list.indexOf(action.value)
      if (i >= 0) list.splice(i, 1)
      else list.push(action.value)
      patchFilters({ types: list })
      return
    }
    return
  }
  switch (action) {
    case 'reset-filters':
      resetFilters()
      break
    case 'toggle-legend':
      legendOpen.value = !legendOpen.value
      break
    case 'fit':
      // Fit to the whole graph instead of applying the minimum zoom limit.
      canvasRef.value?.fitAll(true)
      break
    case 'export':
      void exportPNG()
      break
    case 'fullscreen':
      void toggleFullscreen()
      break
    case 'manage':
      drawerVisible.value = true
      break
    case 'generate':
      void handleGenerate(props.variant === 'tab' ? 'character' : 'project')
      break
    default:
      break
  }
}

// DOM listeners
onMounted(() => {
  document.addEventListener('click', closeCtxMenu)
  document.addEventListener('scroll', closeCtxMenu, true)
  document.addEventListener('fullscreenchange', onFullscreenChange)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', closeCtxMenu)
  document.removeEventListener('scroll', closeCtxMenu, true)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
})

/** Page variant moves the generate button into the header and reads its state here. */
defineExpose({
  reload: load,
  selectNode,
  setLayout: (v) => {
    layoutId.value = v
  },
  generating,
  generateText,
  runGenerate: () => onToolbarAction('generate')
})
</script>

<style scoped>
.relation-topology {
  display: flex;
  flex-direction: column;
  min-height: 420px;
  outline: none;
}
/* Page variant fills the height; overlays sit on top of the canvas. */
.relation-topology.page {
  flex: 1;
  min-height: 0;
  height: 100%;
}
.relation-topology.fullscreen {
  background: var(--bg-layer-1);
}

/* Loading and empty states */
.topo-loading {
  height: 100%;
  min-height: 300px;
}
.topo-empty {
  height: 100%;
  min-height: 300px;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* Workbench: canvas plus detail panel */
.topo-work {
  display: flex;
  flex: 1;
  min-height: 0;
  height: 100%;
  position: relative;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid var(--border-light);
  background: var(--bg-layer-1);
}
.relation-topology.page .topo-work {
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-light);
}

/* Tab variant fills its pane; the detail dock shares the same height. */
.relation-topology.tab {
  height: 100%;
}
.relation-topology.tab .topo-work {
  min-height: 0;
  height: 100%;
}
.relation-topology.tab :deep(.topo-canvas.tab) {
  max-height: none;
  border: none;
  border-radius: 0;
}
/* .topo-stage lives in RelationTopologyCanvas; :deep reaches the same element. */
.relation-topology.tab :deep(.topo-stage) {
  min-height: 380px;
}

/* Phone portrait: the detail dock is a fixed 336px column, which left the canvas about 54px wide
   and squeezed the floating toolbar into a one-button-per-row stack. The dock floats over the
   canvas instead, so the graph keeps the full width and its collapse rail still works as a handle. */
html[data-viewport='phone'] .rel-dock {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: min(320px, 88%);
  z-index: 9;
}
html[data-viewport='phone'] .rel-dock.collapsed {
  width: 40px;
}

/* Preview dialog */
.preview-body {
  min-height: 120px;
}
.preview-ops {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
.preview-count {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.preview-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 46vh;
  overflow-y: auto;
}
.preview-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  font-size: var(--fs-body);
}
.pv-from,
.pv-to {
  font-weight: 600;
  white-space: nowrap;
}
.pv-from.ghost,
.pv-to.ghost {
  color: var(--text-placeholder);
  font-weight: 400;
  text-decoration: underline dotted;
}
.pv-arrow {
  color: var(--text-placeholder);
  flex-shrink: 0;
}
.pv-type {
  flex-shrink: 0;
}
.pv-desc {
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
