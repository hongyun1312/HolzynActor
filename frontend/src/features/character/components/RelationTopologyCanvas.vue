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

  RelationTopologyCanvas：画布区外壳（从 RelationTopology.vue 的「画布区」区块整体提取）。

  工具条/图例/状态条是**浮在画布上**的（不占布局高度），它们与空态、实时事件条一起构成「画布这一格」；
  画布实例（TopologyCanvas）的 DOM 由它管，父组件经 defineExpose 拿回 stage（右键定位坐标系）与 canvas（视图方法）。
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
          title="当前筛选下没有可显示的角色"
          desc="放宽筛选条件或清空搜索词即可看到关系网络。"
          primary-text="重置筛选"
          @primary="emit('reset-filters')"
        />
      </template>
    </TopologyCanvas>

    <!-- 浮动：工具条（左上） -->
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

    <!-- 浮动：图例（左下）+ 实时事件（图例上方） -->
    <div class="float float-left">
      <transition-group v-if="liveEvents.length" name="el-fade-in" tag="div" class="live-list">
        <div v-for="ev in liveEvents" :key="ev.key" class="live-item">
          <span class="live-dot" :class="ev.delta >= 0 ? 'up' : 'down'"></span>
          <span class="live-text">
            <b>{{ ev.fromName }}</b> → <b>{{ ev.toName }}</b>
            <span class="live-type">{{ ev.relationStateLabel || '关系变化' }}</span>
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

    <!-- 浮动：状态条（右下） -->
    <div class="float float-status">
      <span class="st-item">{{ countLabel }}</span>
      <span class="st-item">
        <el-icon><HIcon name="DataAnalysis" /></el-icon>&nbsp;{{ layoutLabel }}
      </span>
      <span class="st-item" :title="`圈子 ${clusterCount} 个 · 按世界内核真实归属优先判定`">
        <el-icon><HIcon name="Reading" /></el-icon>&nbsp;{{ clusterCount }} 个圈子
      </span>
      <span v-if="search" class="st-item st-hit">搜索命中 {{ searchHitCount }} 人</span>
      <span v-if="egoCenterName" class="st-item st-ego">
        以「{{ egoCenterName }}」为中心 {{ filters.egoRadius === 0 ? '（不限跳数）' : `${filters.egoRadius} 跳` }}
        <button type="button" class="st-x" title="取消" @click="emit('patch-filters', { egoCenter: null })">×</button>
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
 * 画布区外壳：受控组件。
 *
 * <p>它不认识数据源，也不持有业务状态：节点/边/位置/选中/筛选/实时状态全部 props 进，
 * 用户的每一个意图（点节点、切布局、点图例、重置筛选）都以事件上抛给工作台。</p>
 *
 * <p>DOM 契约：根节点就是 {@code .topo-stage}（右键菜单的定位坐标系），
 * 通过 {@code defineExpose({ stage, canvas })} 交回父组件——坐标元素与画布实例都没有换。</p>
 */
import { ref } from 'vue'
import EmptyState from '@/shared/components/EmptyState.vue'
import TopologyCanvas from '../topology/components/TopologyCanvas.vue'
import TopologyToolbar from '../topology/components/TopologyToolbar.vue'
import TopologyLegend from '../topology/components/TopologyLegend.vue'

defineProps({
  /** 可见节点（relationGraphModel 形状） */
  nodes: { type: Array, default: () => [] },
  /** 可见边 */
  edges: { type: Array, default: () => [] },
  /** 世界坐标位置（确定性布局/缓存还原） */
  positions: { type: Object, default: () => ({}) },
  /** 可见圈子 */
  clusters: { type: Array, default: () => [] },
  /** 角色 ID → 圈子 ID */
  clusterOf: { type: Object, default: () => ({}) },
  /** 度数表（节点大小） */
  degree: { type: Object, default: () => ({}) },
  /** 主题包（画布配色唯一来源） */
  theme: { type: Object, default: () => ({}) },
  /** 选中节点 */
  selectedNodeId: { type: String, default: '' },
  /** 选中边 */
  selectedEdgeId: { type: String, default: '' },
  /** 悬停边（详情栏悬停） */
  hoverEdgeId: { type: String, default: '' },
  /** 搜索命中节点 */
  highlightIds: { type: Array, default: () => [] },
  /** 是否画圈子外框（布局/开关共同决定，由工作台算好） */
  showHulls: { type: Boolean, default: true },
  /** 显示选项（showGrid/showMinimap/showEdgeLabels/draggable/realtime） */
  options: { type: Object, required: true },
  /** 星海模式 */
  sky: { type: Boolean, default: false },
  /** 星云团几何 */
  clouds: { type: Array, default: () => [] },
  /** 画布安全边距 */
  insets: { type: Object, default: () => ({}) },
  /** 变体：tab / page */
  variant: { type: String, default: 'tab' },
  /** 当前布局 ID */
  layout: { type: String, default: 'community' },
  /** 搜索词 */
  search: { type: String, default: '' },
  /** 搜索命中人数 */
  searchHitCount: { type: Number, default: 0 },
  /** 筛选条件（defaultFilters 形状） */
  filters: { type: Object, required: true },
  /** 关系类型选项 */
  typeOptions: { type: Array, default: () => [] },
  /** 关系状态选项 */
  stateOptions: { type: Array, default: () => [] },
  /** 图例圈子 */
  legendClusters: { type: Array, default: () => [] },
  /** 图例关系类型 */
  legendTypes: { type: Array, default: () => [] },
  /** 未在图例展示的类型数 */
  moreTypeCount: { type: Number, default: 0 },
  /** 实时连接状态 */
  liveState: { type: String, default: 'off' },
  /** 实时事件条 */
  liveEvents: { type: Array, default: () => [] },
  /** 实时状态文案 */
  liveText: { type: String, default: '' },
  /** ego 中心角色名 */
  egoCenterName: { type: String, default: '' },
  /** 图例是否展开 */
  legendOpen: { type: Boolean, default: false },
  /** 是否全屏中 */
  fullscreen: { type: Boolean, default: false },
  /** AI 生成中 */
  generating: { type: Boolean, default: false },
  /** AI 生成按钮文案 */
  generateText: { type: String, default: 'AI 识别关系' },
  /** 是否在浮动工具条里画 AI 主按钮（整页变体挪到页头，工具条只剩视图控制） */
  showGenerate: { type: Boolean, default: true },
  /** 圈子总数（状态条） */
  clusterCount: { type: Number, default: 0 },
  /** 计数文案（状态条） */
  countLabel: { type: String, default: '' },
  /** 布局中文名（状态条） */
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

/** 右键菜单定位坐标系（父组件经 defineExpose 取回） */
const stageEl = ref(null)
/** 画布实例（父组件经 defineExpose 取回，调用 focusNode/fitAll/... 6 个方法） */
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

/* 浮层 */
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
  border-radius: 999px;
  background: color-mix(in srgb, var(--bg-layer-1) 90%, transparent);
  backdrop-filter: blur(10px);
  border: 1px solid var(--border-l2);
  font-size: 0.72rem;
  color: var(--text-secondary);
  max-width: min(560px, calc(100% - 440px));
  flex-wrap: wrap;
}
/* 小地图与状态条都在右下：把状态条抬到小地图上方（:has 不可用时状态条会盖住小地图边缘，不影响功能） */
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
  border-radius: 50%;
  background: var(--text-placeholder);
}
.st-live.on .st-dot {
  background: #10b981;
  box-shadow: 0 0 0 3px color-mix(in srgb, #10b981 20%, transparent);
}
.st-live.connecting .st-dot {
  background: #f59e0b;
}

/* 实时事件条（图例上方） */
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
  border-radius: 999px;
  background: color-mix(in srgb, var(--bg-layer-1) 92%, transparent);
  backdrop-filter: blur(8px);
  border: 1px solid var(--border-l2);
  font-size: 0.72rem;
  color: var(--text-secondary);
}
.live-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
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
</style>
