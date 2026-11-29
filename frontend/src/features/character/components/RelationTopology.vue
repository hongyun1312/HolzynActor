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

  角色关系工作台（UI V3.0 重做）。

  与重做前的根本差别（不是换皮，是换骨架）：
    ① 之前：G6 力导向现场算位置 → 同一世界每次进来节点位置都变，用户找不到刚才那个人；
       现在：deterministicLayout 用固定种子算位置并缓存 → 同一份数据永远同一张图，布局切换有位移动画。
    ② 之前：关系为 0 时满屏孤立散点，看上去像坏了；
       现在：先按世界内核真实归属（中观组织/血缘）分圈，图算法只在确实有关系时补充 →
       即使 0 条关系也能看出「这个世界分成哪几拨人」。
    ③ 之前：一圈图例 + 一圈工具栏横在画布上方，画布被挤成一条；
       现在：画布铺满，工具条/图例/状态条浮在画布上，右侧详情栏可收起。
    ④ 之前：点节点弹右上角小卡片，信息与操作都塞不下；
       现在：右侧详情栏承载档案 + 关系清单（可点、可编辑、可 AI 精修、可跳转到对方）。
    ⑤ 之前：全靠手点；现在：搜索定位、图例即筛选、点击筛选、ego 半径、影响力排行、键盘导航、
       小地图、LOD、PNG 导出、SSE 实时关系变迁。

  兼容性：组件对外接口（props/emits/defineExpose）保持不变 —— 角色页 Tab 与全局拓扑页
  两种用法（variant=tab/page）无需改动。

  R6-A4 拆分（施工图 §4.4.2，纯提取、零行为变更）：本文件只留容器与接线——
    · 画布区（工具条/图例/状态条/空态）→ RelationTopologyCanvas.vue
    · 右侧详情栏（含「还没有任何关系」说明）→ RelationDetailPanel.vue（复用 RelationDetailDock）
    · 关系管理抽屉 → RelationManageDrawer.vue
    · 新建/编辑弹窗 → RelationEditDialog.vue
    · 右键菜单 → RelationContextMenu.vue
    · 数据/状态/SSE/布局持久化/生成流程 → ../composables/useRelationTopology.js
  DOM 契约：rootRef（全屏）、stageRef（右键定位坐标系，取自画布外壳的 .topo-stage）、
  canvasRef（画布的 6 个视图方法）三者仍是同一批元素，行为未变。
-->
<template>
  <div ref="rootRef" class="relation-topology" :class="[variant, { fullscreen }]" tabindex="0" @keydown="onKeydown">
    <!-- 空态①：项目无任何角色/普通人群 -->
    <div v-if="state === 'no-characters'" class="topo-empty">
      <EmptyState
        size="page"
        icon="ic_public_contacts"
        title="这个项目还没有角色"
        desc="关系工作台至少需要一个角色才能画图。创建 NPC，或让 AI 依据世界观批量生成角色后回到本页。"
      />
    </div>

    <!-- 加载中 -->
    <div v-else-if="state === 'loading'" v-loading="true" class="topo-loading" />

    <!-- 加载失败（含重试） -->
    <div v-else-if="state === 'error'" class="topo-empty">
      <EmptyState
        size="page"
        tone="warn"
        icon="ic_public_ring"
        title="关系数据加载失败"
        :desc="errorMsg"
        primary-text="重试"
        @primary="load"
      />
    </div>

    <template v-else>
      <div class="topo-work">
        <!-- ==================== 画布区 ==================== -->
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

        <!-- ==================== 右侧详情栏 ==================== -->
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

    <!-- ==================== 生成结果预览确认弹窗（保留原有能力） ==================== -->
    <el-dialog v-model="preview.visible" title="AI 识别到的关系（预览确认后入库）" width="760px" top="6vh">
      <div class="preview-body">
        <div v-if="preview.items.length === 0" class="side-empty">
          AI 未识别到任何关系，可完善世界观/角色详细信息后重试。
        </div>
        <template v-else>
          <div class="preview-ops">
            <el-checkbox :model-value="allChecked" @change="toggleAll">全选 / 全不选</el-checkbox>
            <span class="preview-count">已选 {{ checkedCount }}/{{ preview.items.length }} 条</span>
          </div>
          <div class="preview-list">
            <div v-for="(it, i) in preview.items" :key="i" class="preview-item">
              <el-checkbox v-model="it.checked" />
              <span
                class="pv-from"
                :class="{ ghost: isGhostName(it.from) }"
                :title="isGhostName(it.from) ? '尚未创建该角色（待补充）' : ''"
                >{{ it.from }}</span
              >
              <span class="pv-arrow">→</span>
              <span
                class="pv-to"
                :class="{ ghost: isGhostName(it.to) }"
                :title="isGhostName(it.to) ? '尚未创建该角色（待补充）' : ''"
                >{{ it.to }}</span
              >
              <el-tag size="small" effect="plain" class="pv-type">{{ it.relationType }}</el-tag>
              <span class="pv-desc">{{ it.description || '' }}</span>
            </div>
          </div>
        </template>
      </div>
      <template #footer>
        <el-button @click="preview.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="checkedCount === 0" @click="confirmSave">
          确认入库（{{ checkedCount }} 条）
        </el-button>
      </template>
    </el-dialog>

    <!-- ==================== 关系管理抽屉（手工 CRUD） ==================== -->
    <RelationManageDrawer
      v-model:visible="drawerVisible"
      :rows="drawerRows"
      :refining-id="refiningId"
      @create="openCreate()"
      @edit="openEdit"
      @refine="handleAiRefine"
      @remove="handleDelete"
    />

    <!-- ==================== 关系编辑弹窗 ==================== -->
    <RelationEditDialog
      v-model:visible="formVisible"
      :mode="formMode"
      :seed="formSeed"
      :nodes="model.nodes"
      :saving="saving"
      @save="saveForm"
    />

    <!-- ==================== 右键菜单 ==================== -->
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
 * 角色关系工作台（容器）。
 *
 * <p>本文件只做三件事：① 声明对外契约（props/emits/defineExpose，逐字未变）；
 * ② 接线——把画布/详情栏/抽屉/弹窗/右键菜单的意图接到 composable 的动作上；
 * ③ 持有三个 DOM 引用（rootRef/stageRef/canvasRef），其中后两者来自画布外壳的 defineExpose。</p>
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
// 空态统一走 EmptyState（含失败态的重试 CTA）
import EmptyState from '@/shared/components/EmptyState.vue'
// 工作台子组件（均由本文件拆分而来）
import RelationTopologyCanvas from './RelationTopologyCanvas.vue'
import RelationDetailPanel from './RelationDetailPanel.vue'
import RelationManageDrawer from './RelationManageDrawer.vue'
import RelationEditDialog from './RelationEditDialog.vue'
import RelationContextMenu from './RelationContextMenu.vue'
// 数据/状态/SSE/布局持久化
import { useRelationTopology } from '../composables/useRelationTopology.js'

const props = defineProps({
  /** 项目 ID（数据源归属） */
  projectId: { type: Number, required: true },
  /** 当前选中角色 ID（tab 变体：左侧列表选中 → 高亮 + 生成目标；page 变体不用） */
  selectedCharacterId: { type: [Number, String], default: null },
  /** 当前 Tab/页面是否激活（激活时重算尺寸/重建，处理隐藏容器尺寸为 0 的问题） */
  active: { type: Boolean, default: false },
  /** 刷新键：角色集合变化时由父级改变该值触发重新拉取 */
  refreshKey: { type: String, default: '' },
  /** 变体：tab=角色页 Tab（生成当前角色关系）；page=全局拓扑页（一键生成全项目） */
  variant: { type: String, default: 'tab' },
  /** 隐藏工具条里的 AI 主按钮（整页变体把它挪到页头操作区，工具条收成一行不压画布） */
  hideGenerate: { type: Boolean, default: false }
})
const emit = defineEmits(['select-character', 'navigate-supplement', 'clear-selection'])

/** 根节点（requestFullscreen 用） */
const rootRef = ref(null)
/** 画布外壳组件（取回 stage / canvas） */
const canvasHostRef = ref(null)
/** 右键菜单定位坐标系：画布外壳暴露的 .topo-stage 元素（同一元素，未换） */
const stageRef = computed(() => canvasHostRef.value?.stage || null)
/** 画布实例：外壳暴露的 TopologyCanvas（6 个视图方法逐字未变） */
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

// ==================== 视图操作 ====================
/** 导出 PNG（含点位提示） */
async function exportPNG() {
  const url = await canvasRef.value?.exportPNG()
  if (!url) {
    ElMessage.warning('导出失败：画布尚未就绪')
    return
  }
  try {
    const a = document.createElement('a')
    a.href = url
    a.download = `关系拓扑-${Date.now()}.png`
    a.click()
    ElMessage.success('已导出 PNG')
  } catch (e) {
    ElMessage.error('导出失败：' + (e.message || '未知错误'))
  }
}

/** 全屏切换 */
async function toggleFullscreen() {
  try {
    if (!document.fullscreenElement) {
      await rootRef.value?.requestFullscreen?.()
    } else {
      await document.exitFullscreen?.()
    }
  } catch (e) {
    ElMessage.warning('当前环境不支持全屏')
  }
}

/** 全屏状态同步 */
function onFullscreenChange() {
  fullscreen.value = !!document.fullscreenElement
  nextTick(() => canvasRef.value?.fitView(false))
}

/** 工具条/图例动作分发 */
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
      // 「自适应视野（回到全图）」必须真的回到全图：不走默认的最小缩放下限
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

// ==================== 生命周期（DOM 监听） ====================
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

/**
 * 对外暴露：整页变体把「AI 补全关系」主按钮放到页头操作区，
 * 需要读生成态（按钮 loading / 文案）并触发同一条生成链路。
 */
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
/* page 变体：整高工作台（画布铺满，浮层压在画布上）
   2026-10 布局审计：page 变体已收进外壳标准内容列（不再 fullbleed），
   因此保留 .topo-work 的圆角/描边/底色——与本页之外的内容块（卡片）同材质。 */
.relation-topology.page {
  flex: 1;
  min-height: 0;
  height: 100%;
}
.relation-topology.fullscreen {
  background: var(--bg-layer-1);
}

/* 加载 / 空态 */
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

/* 工作台：画布 + 右侧详情栏 */
.topo-work {
  display: flex;
  flex: 1;
  min-height: 0;
  height: 100%;
  position: relative;
  border-radius: var(--radius-md);
  overflow: hidden;
  border: 1px solid var(--border-light);
  background: var(--bg-layer-1);
}
.relation-topology.page .topo-work {
  border-radius: var(--radius-md);
  border: 1px solid var(--border-light);
}

/* 内嵌（tab）变体：铺满可用高度——画布高度由父级（tab pane）决定，不再被 52vh 钉死；
   详情栏（height:100% + 内部滚动）与画布同高，杜绝「画布只占顶部一小块、下方大片空白、
   root 被详情栏撑出可视区被裁剪」的旧观感 */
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
/* .topo-stage 现在住在 RelationTopologyCanvas 里：用 :deep 补齐作用域，命中的仍是同一个元素 */
.relation-topology.tab :deep(.topo-stage) {
  min-height: 380px;
}

/* 预览确认弹窗 */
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
  font-size: 0.75rem;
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
  border-radius: 8px;
  font-size: 0.8rem;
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
  font-size: 0.74rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
