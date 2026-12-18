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

  RelationDetailDock: collapsible detail dock on the right of the relationship workbench.
  Shows the selected character's profile, relationship rows, or the influence ranking
  when nothing is selected, without leaving the canvas.
-->
<template>
  <aside class="rel-dock" :class="{ collapsed }">
    <!-- Collapsed rail: click to expand -->
    <button v-if="collapsed" type="button" class="dock-rail" :title="t('character.topology.dock.expand')" @click="$emit('toggle', false)">
      <el-icon><HIcon name="ArrowLeft" /></el-icon>
      <span class="rail-text">{{ t('character.topology.dock.details') }}</span>
    </button>

    <template v-else>
      <!-- Selected character -->
      <template v-if="node">
        <header class="dock-head">
          <span class="dock-avatar" :style="{ background: avatarBg }">{{ initial }}</span>
          <div class="dock-title">
            <div class="dock-name">
              {{ node.name || t('character.topology.dock.unnamed') }}
              <el-tag v-if="node.isProtagonist" size="small" type="danger" effect="dark">{{ t('character.topology.dock.protagonist') }}</el-tag>
              <el-tag v-else-if="node.kind === 'crowd'" size="small" type="info" effect="plain">{{ t('character.topology.dock.crowd') }}</el-tag>
              <el-tag v-else-if="node.kind === 'ghost'" size="small" type="warning" effect="plain">{{ t('character.topology.dock.ghost') }}</el-tag>
            </div>
            <div class="dock-sub">
              <span v-if="cluster" class="dock-cluster">
                <span class="dot" :style="{ background: clusterColor }"></span>{{ clusterLabel }}
              </span>
              <span v-else class="dock-cluster muted">{{ t('character.topology.dock.noCluster') }}</span>
              <span class="dock-degree">{{ t('character.topology.dock.relationCount', { count: relationCount }) }}</span>
            </div>
          </div>
          <button type="button" class="dock-icon-btn" :title="t('character.topology.dock.collapse')" @click="$emit('toggle', true)">
            <el-icon><HIcon name="ArrowRight" /></el-icon>
          </button>
        </header>

        <!-- Ghost node: expose the missing-profile entry instead of inventing data -->
        <div v-if="node.kind === 'ghost'" class="dock-body">
          <div class="dock-note">
            {{ t('character.topology.dock.ghostNote', { name: node.name }) }}
          </div>
          <el-button type="primary" size="small" @click="$emit('supplement', node.name)">
            <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('character.topology.dock.supplement') }}
          </el-button>
        </div>

        <div v-else class="dock-body">
          <!-- Profile -->
          <section class="dock-sec">
            <div class="sec-head">
              <span class="sec-title">{{ t('character.topology.dock.profile') }}</span>
              <button type="button" class="sec-act" :title="t('character.topology.dock.locateTitle')" @click="$emit('locate', node.id)">
                <el-icon><HIcon name="Aim" /></el-icon>&nbsp;{{ t('character.topology.dock.locate') }}
              </button>
            </div>
            <div class="meta-grid">
              <div v-for="m in metaRows" :key="m.k" class="meta-row">
                <span class="meta-k">{{ m.k }}</span>
                <span class="meta-v" :title="m.title || m.v">{{ m.v || '—' }}</span>
              </div>
            </div>
            <div v-if="node.detail" class="dock-detail">{{ node.detail }}</div>
            <div v-if="cluster" class="dock-source">
              {{ t('character.topology.dock.clusterSource', { source: sourceLabel }) }}<span v-if="cluster.size">{{ t('character.topology.dock.clusterSize', { count: cluster.size }) }}</span>
            </div>
          </section>

          <!-- Relationship list -->
          <section class="dock-sec dock-relations">
            <div class="sec-head">
              <span class="sec-title">{{ t('character.topology.dock.relations', { count: rows.length }) }}</span>
              <button type="button" class="sec-act" @click="$emit('add-relation', node.id)">
                <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('character.topology.dock.add') }}
              </button>
            </div>
            <div v-if="!rows.length" class="rel-empty">
              {{ t('character.topology.dock.empty') }}
            </div>
            <ul v-else class="rel-list">
              <li
                v-for="r in rows"
                :key="r.edgeId"
                class="rel-item"
                :class="{ active: r.edgeId === selectedEdgeId }"
                @mouseenter="$emit('hover-relation', r.edgeId)"
                @mouseleave="$emit('hover-relation', null)"
                @click="$emit('pick-relation', r)"
              >
                <span class="rel-dir" :title="dirTitle(r)">{{ dirGlyph(r) }}</span>
                <span class="rel-other">
                  <span class="dot" :style="{ background: r.otherColor }"></span>
                  <span class="rel-other-name" :class="{ ghost: r.otherKind === 'ghost' }">{{ r.otherName }}</span>
                </span>
                <span class="rel-types">
                  <span v-for="t in r.types" :key="t" class="type-chip" :style="{ borderColor: colorForType(t), color: colorForType(t) }">{{ t }}</span>
                </span>
                <span class="rel-nums">
                  <span class="rel-aff" :class="affinityTone(r.affinity)">{{ formatAffinity(r.affinity) }}</span>
                  <span class="rel-trust" :title="t('character.topology.dock.trust', { trust: r.trust })">{{ r.trust }}</span>
                </span>
                <span class="rel-bar" :title="t('character.topology.dock.strength', { strength: formatStrength(r.weight) })">
                  <span class="rel-bar-fill" :style="{ width: formatStrength(r.weight), background: colorForType(r.types[0]) }"></span>
                </span>
                <span class="rel-fresh">{{ freshnessLabel(r.lastInteractionAt) }}</span>
                <span class="rel-acts" @click.stop>
                  <button type="button" class="rel-act" :title="t('character.topology.dock.editTitle')" @click="$emit('edit', r)"><el-icon><HIcon name="Edit" /></el-icon></button>
                  <button type="button" class="rel-act" :title="t('character.topology.dock.refineTitle')"
                    :disabled="refiningId === mainItemId(r)" @click="$emit('refine', r)">
                    <el-icon><HIcon :name="refiningId === mainItemId(r) ? 'Loading' : 'MagicStick'" /></el-icon>
                  </button>
                  <button type="button" class="rel-act danger" :title="t('character.topology.dock.deleteTitle')" @click="$emit('remove', r)"><el-icon><HIcon name="Delete" /></el-icon></button>
                </span>
                <span v-if="r.items.length > 1" class="rel-badge" :title="t('character.topology.dock.bidirectional')">{{ t('character.topology.dock.bidirectionalCount', { count: r.items.length }) }}</span>
              </li>
            </ul>
          </section>
        </div>
      </template>

      <!-- Nothing selected: influence ranking keeps the dock useful -->
      <template v-else>
        <header class="dock-head">
          <span class="dock-avatar ghost-avatar"><el-icon><HIcon name="DataAnalysis" /></el-icon></span>
          <div class="dock-title">
            <div class="dock-name">{{ t('character.topology.dock.ranking') }}</div>
            <div class="dock-sub">{{ t('character.topology.dock.rankingSub') }}</div>
          </div>
          <button type="button" class="dock-icon-btn" :title="t('character.topology.dock.collapse')" @click="$emit('toggle', true)">
            <el-icon><HIcon name="ArrowRight" /></el-icon>
          </button>
        </header>
        <div class="dock-body">
          <!-- Slot for workbench-provided explanations when nothing is selected -->
          <slot name="notice"></slot>
          <div v-if="!ranking.length" class="rel-empty">{{ t('character.topology.dock.emptyWorld') }}</div>
          <ul v-else class="rank-list">
            <li v-for="(r, i) in ranking" :key="r.id" class="rank-item" @click="$emit('pick-node', r.id)">
              <span class="rank-no" :class="{ top: i < 3 }">{{ i + 1 }}</span>
              <span class="dot" :style="{ background: r.color }"></span>
              <span class="rank-name">{{ r.name }}</span>
              <span class="rank-cluster">{{ r.clusterLabel || t('character.topology.dock.unclustered') }}</span>
              <span class="rank-degree" :title="t('character.topology.dock.degree', { count: r.degree })">{{ r.degree }}</span>
            </li>
          </ul>
          <div class="dock-hint">
            {{ t('character.topology.dock.hint') }}
          </div>
        </div>
      </template>
    </template>
  </aside>
</template>

<script setup>
/**
 * Relationship detail dock.
 * Presentational only: the workbench passes the selected node, rows and ranking,
 * and this component emits user actions.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { colorForType, colorForCluster } from '../lib/relationPalette.js'
import { formatAffinity, affinityTone, formatStrength } from '../lib/relationFormat.js'
import { clusterFallbackLabel, freshnessLabel as relativeFreshness, groupRoleText } from '../lib/topologyLabels.js'

const { t } = useI18n()
const freshnessLabel = (iso) => relativeFreshness(t, iso)

const props = defineProps({
  /** Selected node; null when nothing is selected. */
  node: { type: Object, default: null },
  /** Circle containing the selected character. */
  cluster: { type: Object, default: null },
  /** Localized explanation of how the circle was formed. */
  sourceLabel: { type: String, default: '' },
  /** Relationship rows from relationRowsOf. */
  rows: { type: Array, default: () => [] },
  /** Influence ranking entries. */
  ranking: { type: Array, default: () => [] },
  /** Selected edge id. */
  selectedEdgeId: { type: String, default: '' },
  /** Relationship id currently being refined. */
  refiningId: { type: [Number, String], default: null },
  /** Whether the dock is collapsed. */
  collapsed: { type: Boolean, default: false },
  /** Total relationship count; rows may be fewer after ego filtering. */
  relationCount: { type: Number, default: 0 }
})

defineEmits([
  'toggle', 'locate', 'supplement', 'add-relation', 'edit', 'remove', 'refine',
  'pick-relation', 'hover-relation', 'pick-node'
])

const clusterLabel = computed(() => clusterFallbackLabel(t, props.cluster))

/** First character of the name for the avatar. */
const initial = computed(() => {
  const n = String(props.node?.name || '').trim()
  return n ? n.slice(0, 1) : '?'
})

/** Avatar background uses the circle color shared with the canvas. */
const avatarBg = computed(() => {
  const c = props.cluster ? colorForCluster(props.cluster) : null
  return c ? `linear-gradient(135deg, ${c} 0%, color-mix(in srgb, ${c} 70%, #4b5563) 100%)` : 'var(--brand-gradient)'
})

const clusterColor = computed(() => (props.cluster ? colorForCluster(props.cluster) : 'var(--text-placeholder)'))

/** Profile rows for fields that actually carry data. */
const metaRows = computed(() => {
  const n = props.node
  if (!n) return []
  const meta = n.meta || {}
  const rows = []
  if (meta.familyName) rows.push({ k: t('character.topology.dock.metaFamily'), v: meta.familyName })
  if (meta.groupName) rows.push({ k: t('character.topology.dock.metaGroup'), v: meta.groupName })
  if (meta.groupRole) rows.push({ k: t('character.topology.dock.metaRole'), v: groupRoleText(t, meta.groupRole) })
  if (meta.occupation) rows.push({ k: t('character.topology.dock.metaOccupation'), v: meta.occupation })
  if (n.title) rows.push({ k: t('character.topology.dock.metaTitle'), v: n.title })
  if (meta.location) rows.push({ k: t('character.topology.dock.metaLocation'), v: meta.location })
  if (meta.stage) rows.push({ k: t('character.topology.dock.metaStage'), v: meta.stage })
  if (meta.age != null) rows.push({ k: t('character.topology.dock.metaAge'), v: `${meta.age}` })
  if (n.importance != null) {
    rows.push({
      k: t('character.topology.dock.metaImportance'),
      v: '★'.repeat(Math.max(0, Math.min(5, Number(n.importance) || 0)))
    })
  }
  return rows
})

/** Direction glyph for a relationship row. */
function dirGlyph(r) {
  if (r.direction === 'both') return '⇄'
  return r.direction === 'out' ? '→' : '←'
}

/** Direction tooltip. */
function dirTitle(r) {
  if (r.direction === 'both') return t('character.topology.dock.dirBoth')
  return r.direction === 'out' ? t('character.topology.dock.dirOut') : t('character.topology.dock.dirIn')
}

/** Primary record id for a row. */
function mainItemId(r) {
  const main = r.items && r.items.length ? r.items[0] : null
  return main ? main.id : null
}

</script>

<style scoped>
.rel-dock {
  display: flex;
  flex-direction: column;
  width: 336px;
  flex-shrink: 0;
  min-height: 0;
  height: 100%;
  background: var(--bg-layer-1);
  border-left: 1px solid var(--border-light);
  overflow: hidden;
}
.rel-dock.collapsed { width: 40px; }

/* Collapsed rail */
.dock-rail {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  width: 100%;
  height: 100%;
  padding: 12px 0;
  border: none;
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
}
.dock-rail:hover { background: var(--bg-layer-2); color: var(--accent); }
.rail-text {
  writing-mode: vertical-rl;
  font-size: var(--fs-meta);
  letter-spacing: 2px;
}

/* Header */
.dock-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 12px 10px;
  border-bottom: 1px solid var(--border-light);
  flex-shrink: 0;
}
.dock-avatar {
  width: 42px;
  height: 42px;
  border-radius: var(--radius-md);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: var(--fs-title);
  font-weight: 700;
  flex-shrink: 0;
}
.ghost-avatar { background: var(--bg-layer-2); color: var(--text-tertiary); }
.dock-title { flex: 1; min-width: 0; }
.dock-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.dock-sub {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 2px;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.dock-cluster { display: inline-flex; align-items: center; gap: 4px; min-width: 0; }
.dock-cluster.muted { color: var(--text-placeholder); }
.dock-degree { margin-left: auto; }
.dock-icon-btn {
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  cursor: pointer;
  padding: 4px;
  border-radius: var(--radius-xs);
  flex-shrink: 0;
}
.dock-icon-btn:hover { background: var(--bg-layer-2); color: var(--accent); }

/* Scrollable body */
.dock-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 10px 12px 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.dock-sec { display: flex; flex-direction: column; gap: 8px; }
.sec-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.sec-title { font-size: var(--fs-body-sm); font-weight: 600; color: var(--text-secondary); }
.sec-act {
  border: none;
  background: transparent;
  color: var(--accent);
  font-size: var(--fs-meta);
  cursor: pointer;
  padding: 2px 4px;
  border-radius: var(--radius-xs);
  display: inline-flex;
  align-items: center;
}
.sec-act:hover { background: var(--bg-layer-2); }

/* Profile */
.meta-grid { display: flex; flex-direction: column; gap: 4px; }
.meta-row { display: flex; gap: 8px; font-size: var(--fs-body-sm); align-items: baseline; }
.meta-k { color: var(--text-tertiary); width: 56px; flex-shrink: 0; }
.meta-v { color: var(--text-regular); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.dock-detail {
  margin-top: 4px;
  padding: 8px 10px;
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  color: var(--text-regular);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 150px;
  overflow-y: auto;
}
.dock-source { font-size: var(--fs-meta); color: var(--text-placeholder); }
.dock-note {
  padding: 10px;
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  color: var(--text-secondary);
}

/* Relationship list */
.rel-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 4px; }
.rel-empty {
  padding: 10px;
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
}
.rel-item {
  display: grid;
  grid-template-columns: 16px minmax(58px, auto) 1fr auto 34px auto;
  grid-template-areas:
    'dir other types nums bar fresh'
    'dir other types nums bar acts';
  align-items: center;
  gap: 4px 6px;
  padding: 6px 6px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  cursor: pointer;
  position: relative;
  font-size: var(--fs-body-sm);
}
.rel-item:hover { background: var(--bg-layer-2); }
.rel-item.active { border-color: var(--accent); background: color-mix(in srgb, var(--accent) 8%, var(--bg-layer-1)); }
.rel-dir { grid-area: dir; color: var(--text-placeholder); text-align: center; }
.rel-other { grid-area: other; display: inline-flex; align-items: center; gap: 4px; min-width: 0; }
.rel-other-name { color: var(--text-primary); font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.rel-other-name.ghost { color: var(--text-placeholder); font-weight: 400; text-decoration: underline dotted; }
.rel-types { grid-area: types; display: inline-flex; gap: 3px; flex-wrap: wrap; min-width: 0; }
.type-chip {
  border: 1px solid;
  border-radius: var(--radius-pill);
  padding: 0 5px;
  font-size: var(--fs-caption);
  line-height: 15px;
  white-space: nowrap;
  opacity: 0.9;
}
.rel-nums { grid-area: nums; display: inline-flex; gap: 4px; align-items: baseline; font-variant-numeric: tabular-nums; }
.rel-aff { font-weight: 600; }
.rel-aff.pos { color: #10b981; }
.rel-aff.neg { color: #ef4444; }
.rel-trust { color: var(--text-tertiary); font-size: var(--fs-meta); }
.rel-bar {
  grid-area: bar;
  display: block;
  height: 4px;
  border-radius: var(--radius-xs);
  background: var(--bg-layer-3, var(--bg-layer-2));
  overflow: hidden;
}
.rel-bar-fill { display: block; height: 100%; border-radius: var(--radius-xs); }
.rel-fresh { grid-area: fresh; color: var(--text-placeholder); font-size: var(--fs-caption); white-space: nowrap; }
.rel-acts { grid-area: acts; display: none; gap: 1px; justify-content: flex-end; }
.rel-item:hover .rel-acts { display: inline-flex; }
.rel-item:hover .rel-fresh { display: none; }
.rel-act {
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  cursor: pointer;
  padding: 1px 3px;
  border-radius: var(--radius-xs);
  font-size: var(--fs-meta);
}
.rel-act:hover { background: var(--bg-layer-3, var(--bg-layer-2)); color: var(--accent); }
.rel-act.danger:hover { color: #ef4444; }
.rel-badge {
  position: absolute;
  left: 0;
  top: -4px;
  font-size: var(--fs-caption);
  color: var(--text-placeholder);
}

/* Influence ranking */
.rank-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 2px; }
.rank-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 6px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  font-size: var(--fs-body-sm);
}
.rank-item:hover { background: var(--bg-layer-2); }
.rank-no {
  width: 18px;
  text-align: center;
  color: var(--text-placeholder);
  font-size: var(--fs-meta);
  font-variant-numeric: tabular-nums;
}
.rank-no.top { color: var(--accent); font-weight: 700; }
.rank-name { color: var(--text-primary); font-weight: 600; }
.rank-cluster { color: var(--text-tertiary); font-size: var(--fs-meta); margin-left: auto; }
.rank-degree {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
  min-width: 20px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
.dock-hint { font-size: var(--fs-meta); color: var(--text-placeholder); line-height: 1.7; padding: 0 2px; }

.dot { width: 8px; height: 8px; border-radius: var(--radius-circle); display: inline-block; flex-shrink: 0; }
</style>
