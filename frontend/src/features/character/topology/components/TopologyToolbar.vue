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

  Floating toolbar for the relationship workspace, overlaid on the canvas so it never
  takes layout height.
-->
<template>
  <div class="topo-bar" :class="{ compact }">
    <!-- ==================== Layout ==================== -->
    <el-dropdown trigger="click" @command="(c) => $emit('update:layout', c)">
      <button
        type="button"
        class="bar-btn"
        :title="t('character.topology.toolbar.layoutTitle')"
      >
        <el-icon><HIcon name="DataAnalysis" /></el-icon>
        <span class="bar-btn-text">{{ layoutLabel }}</span>
        <span class="bar-caret">▾</span>
      </button>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item v-for="id in layouts" :key="id" :command="id" :class="{ active: id === layout }">
            <span class="dd-name">{{ t(`character.topology.layouts.${id}`) }}</span>
            <span class="dd-desc">{{ t(`character.topology.layoutDescriptions.${id}`) }}</span>
          </el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>

    <span class="bar-sep"></span>

    <!-- ==================== Search ==================== -->
    <div class="bar-search" :class="{ focus: searchFocused }">
      <el-icon class="bar-search-icon"><HIcon name="Search" /></el-icon>
      <input
        :value="search"
        class="bar-search-input"
        type="text"
        :placeholder="t('character.topology.toolbar.searchPlaceholder')"
        @input="$emit('update:search', $event.target.value)"
        @focus="searchFocused = true"
        @blur="searchFocused = false"
      />
      <button
        v-if="search"
        type="button"
        class="bar-search-clear"
        :title="t('common.action.clear')"
        @click="$emit('update:search', '')"
      >
        <el-icon><HIcon name="Close" /></el-icon>
      </button>
      <span v-if="search" class="bar-search-hit">{{
        t('character.topology.toolbar.searchHits', { count: searchHitCount })
      }}</span>
    </div>

    <span class="bar-sep"></span>

    <!-- ==================== Filters ==================== -->
    <el-popover placement="bottom-start" :width="348" trigger="click" popper-class="topo-filter-popper">
      <template #reference>
        <button
          type="button"
          class="bar-btn"
          :class="{ on: activeFilterCount > 0 }"
          :title="t('character.topology.toolbar.filterTitle')"
        >
          {{ t('character.topology.toolbar.filter') }}
          <span v-if="activeFilterCount" class="bar-badge">{{ activeFilterCount }}</span>
        </button>
      </template>
      <div class="filter">
        <div class="filter-head">
          <span class="filter-title">{{ t('character.topology.toolbar.filter') }}</span>
          <el-button link type="primary" size="small" @click="$emit('action', 'reset-filters')">{{
            t('character.topology.toolbar.resetAll')
          }}</el-button>
        </div>

        <div v-if="egoCenterName" class="filter-sec">
          <div class="filter-label">{{
            t('character.topology.toolbar.centeredOn', { name: egoCenterName })
          }}</div>
          <el-radio-group
            :model-value="filters.egoRadius"
            size="small"
            @update:model-value="(v) => $emit('patch-filters', { egoRadius: v })"
          >
            <el-radio-button :value="0">{{ t('character.topology.toolbar.unlimited') }}</el-radio-button>
            <el-radio-button :value="1">{{
              t('character.topology.toolbar.hops', { count: 1 })
            }}</el-radio-button>
            <el-radio-button :value="2">{{
              t('character.topology.toolbar.hops', { count: 2 })
            }}</el-radio-button>
            <el-radio-button :value="3">{{
              t('character.topology.toolbar.hops', { count: 3 })
            }}</el-radio-button>
          </el-radio-group>
        </div>

        <div class="filter-sec">
          <div class="filter-label">
            {{ t('character.topology.toolbar.relationType')
            }}<span v-if="filters.types.length" class="filter-count">{{ filters.types.length }}</span>
          </div>
          <el-select
            :model-value="filters.types"
            multiple
            collapse-tags
            collapse-tags-tooltip
            size="small"
            :placeholder="t('character.topology.toolbar.allTypes')"
            class="filter-wide"
            @update:model-value="(v) => $emit('patch-filters', { types: v })"
          >
            <el-option v-for="t in typeOptions" :key="t.value" :label="`${t.value}（${t.count}）`" :value="t.value">
              <span class="opt-dot" :style="{ background: t.color }"></span>{{ t.value }}（{{ t.count }}）
            </el-option>
          </el-select>
        </div>

        <div class="filter-sec">
          <div class="filter-label">{{ t('character.topology.toolbar.relationState') }}</div>
          <el-select
            :model-value="filters.states"
            multiple
            collapse-tags
            size="small"
            :placeholder="t('character.topology.toolbar.allStates')"
            class="filter-wide"
            @update:model-value="(v) => $emit('patch-filters', { states: v })"
          >
            <el-option v-for="s in stateOptions" :key="s.value" :label="`${s.label}（${s.count}）`" :value="s.value" />
          </el-select>
        </div>

        <div class="filter-sec">
          <div class="filter-label">
            {{ t('character.topology.toolbar.minStrength')
            }}<span class="filter-value">{{ Math.round(filters.minStrength * 100) }}%</span>
          </div>
          <el-slider
            :model-value="filters.minStrength"
            :min="0"
            :max="1"
            :step="0.05"
            size="small"
            @update:model-value="(v) => $emit('patch-filters', { minStrength: v })"
          />
          <div class="filter-hint">{{ t('character.topology.toolbar.strengthHint') }}</div>
        </div>

        <div class="filter-sec">
          <div class="filter-label">{{ t('character.topology.toolbar.characterType') }}</div>
          <el-checkbox-group
            :model-value="filters.kinds"
            size="small"
            @update:model-value="(v) => $emit('patch-filters', { kinds: v })"
          >
            <el-checkbox value="npc">{{ t('character.topology.toolbar.npc') }}</el-checkbox>
            <el-checkbox value="crowd">{{ t('character.topology.toolbar.crowd') }}</el-checkbox>
            <el-checkbox value="ghost">{{ t('character.topology.toolbar.ghost') }}</el-checkbox>
          </el-checkbox-group>
        </div>

        <div v-if="clusterOptions.length" class="filter-sec">
          <div class="filter-label">
            {{ t('character.topology.toolbar.circles')
            }}<span v-if="filters.clusterIds.length" class="filter-count">{{
              filters.clusterIds.length
            }}</span>
          </div>
          <div class="filter-clusters">
            <button
              v-for="c in clusterOptions"
              :key="c.id"
              type="button"
              class="cluster-chip"
              :class="{ on: filters.clusterIds.includes(c.id) }"
              :style="
                filters.clusterIds.includes(c.id)
                  ? {
                      borderColor: c.color,
                      color: c.color,
                      background: `color-mix(in srgb, ${c.color} 10%, transparent)`
                    }
                  : {}
              "
              @click="$emit('action', { name: 'toggle-cluster', id: c.id })"
            >
              <span class="dot" :style="{ background: c.color }"></span>{{ c.label }}（{{ c.size }}）
            </button>
          </div>
        </div>
      </div>
    </el-popover>

    <!-- ==================== Display options ==================== -->
    <el-popover placement="bottom-start" :width="286" trigger="click">
      <template #reference>
        <button type="button" class="bar-btn" :title="t('character.topology.toolbar.displayOptions')">
          {{ t('character.topology.toolbar.show') }}
          <span v-if="options.realtime" class="bar-live" :class="liveState"></span>
        </button>
      </template>
      <div class="filter">
        <div class="filter-head">
          <span class="filter-title">{{ t('character.topology.toolbar.displayOptions') }}</span>
        </div>
        <div class="switch-row">
          <span>{{ t('character.topology.toolbar.hulls') }}</span>
          <el-switch
            :model-value="options.showHulls"
            size="small"
            @update:model-value="(v) => $emit('patch-options', { showHulls: v })"
          />
        </div>
        <div class="switch-row">
          <span>{{ t('character.topology.toolbar.minimap') }}</span>
          <el-switch
            :model-value="options.showMinimap"
            size="small"
            @update:model-value="(v) => $emit('patch-options', { showMinimap: v })"
          />
        </div>
        <div class="switch-row">
          <span>{{ t('character.topology.toolbar.grid') }}</span>
          <el-switch
            :model-value="!sky && options.showGrid"
            :disabled="sky"
            size="small"
            @update:model-value="(v) => $emit('patch-options', { showGrid: v })"
          />
        </div>
        <div v-if="sky" class="filter-hint">{{ t('character.topology.toolbar.skyGridHint') }}</div>
        <div class="switch-row">
          <span>{{ t('character.topology.toolbar.draggable') }}</span>
          <el-switch
            :model-value="sky || options.draggable"
            :disabled="sky"
            size="small"
            @update:model-value="(v) => $emit('patch-options', { draggable: v })"
          />
        </div>
        <div v-if="sky" class="filter-hint">{{ t('character.topology.toolbar.skyDragHint') }}</div>
        <div class="filter-sec">
          <div class="filter-label">{{ t('character.topology.toolbar.edgeLabels') }}</div>
          <el-radio-group
            :model-value="options.showEdgeLabels"
            size="small"
            @update:model-value="(v) => $emit('patch-options', { showEdgeLabels: v })"
          >
            <el-radio-button value="smart">{{ t('character.topology.toolbar.smart') }}</el-radio-button>
            <el-radio-button value="all">{{ t('character.topology.toolbar.all') }}</el-radio-button>
            <el-radio-button value="selected">{{
              t('character.topology.toolbar.selected')
            }}</el-radio-button>
            <el-radio-button value="none">{{ t('character.topology.toolbar.none') }}</el-radio-button>
          </el-radio-group>
          <div class="filter-hint">{{ t('character.topology.toolbar.edgeLabelsHint') }}</div>
        </div>
        <div class="switch-row">
          <span>{{ t('character.topology.toolbar.legend') }}</span>
          <el-switch :model-value="legendOpen" size="small" @update:model-value="$emit('action', 'toggle-legend')" />
        </div>
        <div class="switch-row">
          <span>{{ t('character.topology.toolbar.realtime') }}</span>
          <el-switch
            :model-value="options.realtime"
            size="small"
            @update:model-value="(v) => $emit('patch-options', { realtime: v })"
          />
        </div>
      </div>
    </el-popover>

    <!-- ==================== View actions ==================== -->
    <el-dropdown trigger="click" @command="(c) => $emit('action', c)">
      <button type="button" class="bar-btn" :title="t('character.topology.toolbar.viewTitle')">
        <span class="bar-btn-text">{{ t('character.topology.toolbar.view') }}</span>
        <span class="bar-caret">▾</span>
      </button>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item command="fit">{{ t('character.topology.toolbar.fit') }}</el-dropdown-item>
          <el-dropdown-item command="fullscreen">{{
            fullscreen
              ? t('character.topology.toolbar.exitFullscreen')
              : t('character.topology.toolbar.fullscreen')
          }}</el-dropdown-item>
          <el-dropdown-item command="export" divided>{{
            t('character.topology.toolbar.exportPng')
          }}</el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>

    <button
      type="button"
      class="bar-btn icon-only"
      :title="t('character.topology.toolbar.manage')"
      @click="$emit('action', 'manage')"
    >
      <el-icon><HIcon name="Setting" /></el-icon>
    </button>

    <slot name="extra"></slot>

    <template v-if="showGenerate">
      <span class="bar-sep"></span>

      <!-- ==================== AI generation ==================== -->
      <el-button
        class="bar-primary"
        size="small"
        type="primary"
        :loading="generating"
        @click="$emit('action', 'generate')"
      >
        <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{
          generateText || t('character.topology.toolbar.defaultGenerate')
        }}
      </el-button>
    </template>
  </div>
</template>

<script setup>
/**
 * Floating toolbar over the graph canvas.
 *
 * A controlled component: layout, search, filters, display options and the live switch all come in
 * as props and go out as emits, so the workspace can restore and persist them across reloads.
 */
import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { LAYOUT_IDS } from '../lib/deterministicLayout.js'

const { t } = useI18n()

const props = defineProps({
  /** Active layout id */
  layout: { type: String, default: 'community' },
  /** Nebula layout: dragging is always on there, so the switch is locked */
  sky: { type: Boolean, default: false },
  /** Search term */
  search: { type: String, default: '' },
  /** Number of characters matching the search */
  searchHitCount: { type: Number, default: 0 },
  /** Filter state, shaped like `defaultFilters` */
  filters: { type: Object, required: true },
  /** Selectable relation types `[{value,count,color}]` */
  typeOptions: { type: Array, default: () => [] },
  /** Selectable relation states `[{value,label,count}]` */
  stateOptions: { type: Array, default: () => [] },
  /** Selectable clusters `[{id,label,color,size}]` */
  clusterOptions: { type: Array, default: () => [] },
  /** Display options */
  options: { type: Object, required: true },
  /** Live connection state: on, off or connecting */
  liveState: { type: String, default: 'off' },
  /** Ego centre name; the radius switch only shows when it is set */
  egoCenterName: { type: String, default: '' },
  /** Legend panel open */
  legendOpen: { type: Boolean, default: false },
  /** Fullscreen in progress */
  fullscreen: { type: Boolean, default: false },
  /** Label of the AI action */
  generateText: { type: String, default: '' },
  /** Generation in flight */
  generating: { type: Boolean, default: false },
  /** Draw the AI action here; the full-page variant moves it to the header so the bar fits one row */
  showGenerate: { type: Boolean, default: true },
  /** Compact variant: secondary actions are dropped */
  compact: { type: Boolean, default: false }
})

defineEmits(['update:layout', 'update:search', 'patch-filters', 'patch-options', 'action'])

const searchFocused = ref(false)

/** Layout ids */
const layouts = LAYOUT_IDS
const layoutLabel = computed(() =>
  t(`character.topology.layouts.${props.layout}`)
)

/** Active filter count for the badge; ego is excluded because the detail pane shows it */
const activeFilterCount = computed(() => {
  const f = props.filters || {}
  let n = 0
  if (f.types && f.types.length) n += f.types.length
  if (f.states && f.states.length) n += f.states.length
  if (f.kinds && f.kinds.length) n += f.kinds.length
  if (f.clusterIds && f.clusterIds.length) n += f.clusterIds.length
  if (f.minStrength > 0) n += 1
  if (f.egoCenter) n += 1
  return n
})
</script>

<style scoped>
.topo-bar {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 5px 8px;
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--bg-layer-1) 90%, transparent);
  backdrop-filter: blur(10px);
  border: 1px solid var(--border-l2);
  box-shadow: var(--shadow-lv2, 0 4px 16px rgba(15, 17, 21, 0.08));
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
  max-width: 100%;
  flex-wrap: wrap;
}
.bar-sep {
  width: 1px;
  height: 18px;
  background: var(--border-light);
  margin: 0 3px;
  flex-shrink: 0;
}

.bar-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-regular);
  font-size: var(--fs-body-sm);
  cursor: pointer;
  white-space: nowrap;
  transition:
    background var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard),
    border-color var(--duration-hover) var(--ease-standard);
}
.bar-btn:hover {
  background: var(--bg-layer-2);
  color: var(--text-primary);
}
.bar-btn.on {
  background: color-mix(in srgb, var(--accent) 12%, transparent);
  color: var(--accent);
  border-color: color-mix(in srgb, var(--accent) 30%, transparent);
}
.bar-btn.icon-only {
  padding: 0 7px;
}
.bar-btn-text {
  max-width: 92px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.bar-caret {
  font-size: var(--fs-caption);
  opacity: 0.6;
}
.bar-badge {
  min-width: 15px;
  height: 15px;
  padding: 0 4px;
  border-radius: var(--radius-pill);
  background: var(--accent);
  color: #fff;
  font-size: var(--fs-caption);
  line-height: 15px;
  text-align: center;
}
.fs-glyph {
  font-size: var(--fs-subtitle);
  line-height: 1;
}

/* Search */
.bar-search {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 8px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  background: var(--bg-layer-1);
  min-width: 190px;
}
.bar-search.focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--accent) 18%, transparent);
}
.bar-search-icon {
  color: var(--text-placeholder);
}
.bar-search-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  color: var(--text-primary);
  font-size: var(--fs-body-sm);
}
.bar-search-clear {
  border: none;
  background: transparent;
  color: var(--text-placeholder);
  cursor: pointer;
  padding: 0;
  display: inline-flex;
}
.bar-search-clear:hover {
  color: var(--text-secondary);
}
.bar-search-hit {
  color: var(--accent);
  font-size: var(--fs-meta);
  white-space: nowrap;
}

/* Live indicator */
.bar-live {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--text-placeholder);
}
.bar-live.on {
  background: #10b981;
  box-shadow: 0 0 0 3px color-mix(in srgb, #10b981 22%, transparent);
}
.bar-live.connecting {
  background: #f59e0b;
  animation: bar-pulse var(--anim-pulse) infinite;
}
@keyframes bar-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.3;
  }
}

.bar-primary {
  flex-shrink: 0;
}

/* Filter panel */
.filter {
  display: flex;
  flex-direction: column;
  gap: 12px;
  font-size: var(--fs-body-sm);
}
.filter-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.filter-title {
  font-weight: 600;
  color: var(--text-primary);
}
.filter-sec {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.filter-label {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
}
.filter-count {
  background: var(--accent);
  color: #fff;
  border-radius: var(--radius-pill);
  font-size: var(--fs-caption);
  padding: 0 5px;
  line-height: 14px;
}
.filter-value {
  margin-left: auto;
  color: var(--accent);
  font-variant-numeric: tabular-nums;
}
.filter-hint {
  font-size: var(--fs-meta);
  color: var(--text-placeholder);
  line-height: 1.6;
}
.filter-wide {
  width: 100%;
}
.filter-clusters {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  max-height: 132px;
  overflow-y: auto;
}
.cluster-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--fs-meta);
  cursor: pointer;
}
.cluster-chip:hover {
  border-color: var(--accent);
  color: var(--accent);
}
.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
}
.opt-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  display: inline-block;
  margin-right: 6px;
}
.dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  display: inline-block;
}
.dd-name {
  display: inline-block;
  min-width: 76px;
}
.dd-desc {
  color: var(--text-tertiary);
  font-size: var(--fs-meta);
}
</style>
