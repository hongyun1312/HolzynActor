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

  TopologyLegend: collapsible legend floating at the canvas lower left.
  Chips act as filters: click a circle or relationship type to isolate it.
  Each circle shows its source so the grouping is explainable.
-->
<template>
  <div class="topo-legend" :class="{ open }">
    <button type="button" class="legend-toggle" @click="$emit('action', 'toggle-legend')">
      <el-icon><HIcon name="Reading" /></el-icon>
      <span>{{ t('character.topology.legend.title') }}</span>
      <span class="legend-caret">{{ open ? '▾' : '▴' }}</span>
    </button>

    <div v-show="open" class="legend-body">
      <!-- Circles: entry points into the social structure -->
      <section v-if="clusters.length" class="legend-sec">
        <div class="legend-title">{{ t('character.topology.legend.clusters') }}</div>
        <div class="legend-chips">
          <button
            v-for="c in clusters"
            :key="c.id"
            type="button"
            class="legend-chip"
            :class="{ on: activeClusters.includes(c.id) }"
            :style="{ '--chip': c.color }"
            :title="clusterTitle(c)"
            @click="$emit('action', { name: 'toggle-cluster', id: c.id })"
          >
            <span class="chip-dot" :style="{ background: c.color }"></span>
            <span class="chip-name">{{ c.label }}</span>
            <span class="chip-size">{{ c.size }}</span>
          </button>
        </div>
        <div class="legend-note">{{ t('character.topology.legend.clusterNote', { summary: clusterSourceSummary }) }}</div>
      </section>

      <!-- Relationship types: color and count -->
      <section v-if="types.length" class="legend-sec">
        <div class="legend-title">{{ t('character.topology.legend.types') }}</div>
        <div class="legend-chips">
          <button
            v-for="item in types"
            :key="item.value"
            type="button"
            class="legend-chip"
            :class="{ on: activeTypes.includes(item.value) }"
            @click="$emit('action', { name: 'toggle-type', value: item.value })"
          >
            <span class="chip-dot" :style="{ background: item.color }"></span>
            <span class="chip-name">{{ item.value }}</span>
            <span class="chip-size">{{ item.count }}</span>
          </button>
          <span v-if="moreTypes > 0" class="legend-more">
            {{ t('character.topology.legend.more', { count: moreTypes }) }}
          </span>
        </div>
      </section>

      <!-- Encoding reference -->
      <section class="legend-sec">
        <div class="legend-title">{{ t('character.topology.legend.howToRead') }}</div>
        <div class="legend-keys">
          <span class="key"><span class="k-node npc"></span>{{ t('character.topology.legend.npc') }}</span>
          <span class="key"><span class="k-node crowd"></span>{{ t('character.topology.legend.crowd') }}</span>
          <span class="key"><span class="k-node ghost"></span>{{ t('character.topology.legend.ghost') }}</span>
          <span class="key"><span class="k-size"></span>{{ t('character.topology.legend.size') }}</span>
          <span class="key"><span class="k-edge"></span>{{ t('character.topology.legend.edgeStrong') }}</span>
          <span class="key"><span class="k-edge faint"></span>{{ t('character.topology.legend.edgeFaint') }}</span>
          <span class="key"><span class="k-edge both"></span>{{ t('character.topology.legend.edgeBoth') }}</span>
        </div>
      </section>

      <section class="legend-sec legend-tips">
        {{ t('character.topology.legend.tips') }}
      </section>
    </div>
  </div>
</template>

<script setup>
/**
 * Legend plus quick filters.
 * Controlled component: filters come from the workbench and clicks emit actions.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Circles with label, type label, source label, size and color. */
  clusters: { type: Array, default: () => [] },
  /** Relationship types sorted by count. */
  types: { type: Array, default: () => [] },
  /** Number of types beyond the display limit. */
  moreTypes: { type: Number, default: 0 },
  /** Active circle ids. */
  activeClusters: { type: Array, default: () => [] },
  /** Active relationship types. */
  activeTypes: { type: Array, default: () => [] },
  /** Whether the legend is expanded. */
  open: { type: Boolean, default: true }
})

defineEmits(['action'])

/** Circle source summary, for example three from organizations and two from detection. */
const clusterSourceSummary = computed(() => {
  const by = new Map()
  for (const c of props.clusters) {
    const k = c.sourceLabel || t('character.topology.clusterSource.unknown')
    by.set(k, (by.get(k) || 0) + 1)
  }
  return (
    [...by.entries()]
      .map(([source, count]) => t('character.topology.legend.sourceItem', { count, source }))
      .join(' · ') || t('character.topology.legend.noData')
  )
})

function clusterTitle(c) {
  return t('character.topology.legend.clusterTitle', {
    label: c.label,
    type: c.typeLabel,
    source: c.sourceLabel,
    size: c.size ? t('character.topology.legend.people', { count: c.size }) : ''
  })
}
</script>

<style scoped>
.topo-legend {
  display: flex;
  flex-direction: column;
  gap: 0;
  width: 356px;
  max-width: min(356px, calc(100vw - 48px));
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--bg-layer-1) 92%, transparent);
  backdrop-filter: blur(10px);
  border: 1px solid var(--border-l2);
  box-shadow: var(--shadow-lv2, 0 4px 16px rgba(15, 17, 21, 0.08));
  overflow: hidden;
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}
.legend-toggle {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 7px 10px;
  border: none;
  background: transparent;
  color: var(--text-regular);
  font-size: var(--fs-body-sm);
  cursor: pointer;
}
.legend-toggle:hover { background: var(--bg-layer-2); }
.legend-caret { margin-left: auto; font-size: var(--fs-caption); opacity: 0.6; }

.legend-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 2px 10px 10px;
  max-height: min(46vh, 420px);
  overflow-y: auto;
}
.legend-sec { display: flex; flex-direction: column; gap: 6px; }
.legend-title { color: var(--text-tertiary); font-size: var(--fs-meta); }
.legend-chips { display: flex; flex-wrap: wrap; gap: 4px; }
.legend-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 7px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--fs-meta);
  cursor: pointer;
  max-width: 100%;
}
.legend-chip:hover { border-color: var(--accent); color: var(--accent); }
.legend-chip.on {
  border-color: var(--accent);
  color: var(--accent);
  background: color-mix(in srgb, var(--accent) 10%, transparent);
}
.chip-dot { width: 8px; height: 8px; border-radius: var(--radius-circle); flex-shrink: 0; }
.chip-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 108px; }
.chip-size { color: var(--text-placeholder); font-size: var(--fs-caption); }
.legend-more { color: var(--text-placeholder); font-size: var(--fs-meta); align-self: center; }
.legend-note { color: var(--text-placeholder); font-size: var(--fs-caption); line-height: 1.6; }

.legend-keys { display: flex; flex-direction: column; gap: 4px; }
.key { display: inline-flex; align-items: center; gap: 6px; font-size: var(--fs-meta); }
.k-node { width: 13px; height: 13px; border-radius: var(--radius-circle); flex-shrink: 0; }
.k-node.npc { background: color-mix(in srgb, var(--accent) 45%, var(--bg-layer-1)); border: 2px solid var(--accent); }
.k-node.crowd { background: color-mix(in srgb, #0d9488 45%, var(--bg-layer-1)); border: 1px solid #0f766e; }
.k-node.ghost { background: color-mix(in srgb, var(--text-secondary) 40%, var(--bg-layer-1)); border: 1px dashed var(--text-secondary); }
.k-size { width: 16px; height: 16px; border-radius: var(--radius-circle); background: color-mix(in srgb, var(--accent) 30%, var(--bg-layer-1)); border: 2px solid var(--accent); flex-shrink: 0; }
.k-edge { width: 22px; height: 0; border-top: 3px solid #8b5cf6; flex-shrink: 0; }
.k-edge.faint { border-top-width: 3px; opacity: 0.35; }
.k-edge.both { border-top-width: 2px; border-top-style: solid; }
.legend-tips { color: var(--text-placeholder); font-size: var(--fs-caption); line-height: 1.7; }
</style>
