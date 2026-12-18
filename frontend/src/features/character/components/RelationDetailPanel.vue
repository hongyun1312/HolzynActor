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

  RelationDetailPanel: right-side detail panel shell.
  Forwards props and events to RelationDetailDock and supplies the page-specific
  empty-relationship notice with its AI generation entry.
-->
<template>
  <RelationDetailDock
    :node="node"
    :cluster="cluster"
    :source-label="sourceLabel"
    :rows="rows"
    :ranking="ranking"
    :selected-edge-id="selectedEdgeId"
    :refining-id="refiningId"
    :collapsed="collapsed"
    :relation-count="relationCount"
    @toggle="(v) => emit('toggle', v)"
    @locate="(id) => emit('locate', id)"
    @supplement="(name) => emit('supplement', name)"
    @add-relation="(fromKey) => emit('add-relation', fromKey)"
    @edit="(row) => emit('edit', row)"
    @remove="(row) => emit('remove', row)"
    @refine="(row) => emit('refine', row)"
    @pick-relation="(row) => emit('pick-relation', row)"
    @hover-relation="(edgeId) => emit('hover-relation', edgeId)"
    @pick-node="(id) => emit('pick-node', id)"
  >
    <template #notice>
      <div v-if="edgeCount === 0 && !hintDismissed" class="dock-notice">
        <div class="notice-title">{{ t('character.topology.notice.title') }}</div>
        <div class="notice-text">
          {{ t('character.topology.notice.text', { count: clusterCount }) }}
        </div>
        <div class="notice-ops">
          <el-button size="small" type="primary" @click="emit('generate', variant === 'tab' ? 'character' : 'project')">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('character.topology.notice.generate') }}
          </el-button>
          <el-button size="small" link @click="emit('dismiss-hint')">{{ t('character.topology.notice.dismiss') }}</el-button>
        </div>
      </div>
    </template>
  </RelationDetailDock>
</template>

<script setup>
/**
 * Thin detail panel shell: forwards props and events unchanged. The notice picks
 * the generation scope from the variant.
 */
import RelationDetailDock from '../topology/components/RelationDetailDock.vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Selected node; null when nothing is selected. */
  node: { type: Object, default: null },
  /** Circle containing the selected character. */
  cluster: { type: Object, default: null },
  /** Explanation of how the circle was formed. */
  sourceLabel: { type: String, default: '' },
  /** Relationship rows from relationRowsOf. */
  rows: { type: Array, default: () => [] },
  /** Influence ranking. */
  ranking: { type: Array, default: () => [] },
  /** Selected edge id. */
  selectedEdgeId: { type: String, default: '' },
  /** Relationship id being refined. */
  refiningId: { type: [Number, String], default: null },
  /** Whether the panel is collapsed. */
  collapsed: { type: Boolean, default: false },
  /** Total relationship count for the header. */
  relationCount: { type: Number, default: 0 },
  /** Edge count; the notice shows only when it is zero. */
  edgeCount: { type: Number, default: 0 },
  /** Circle count used by the notice. */
  clusterCount: { type: Number, default: 0 },
  /** Whether the user dismissed the notice. */
  hintDismissed: { type: Boolean, default: false },
  /** Variant: tab generates for the selected character, page for the project. */
  variant: { type: String, default: 'tab' }
})

const emit = defineEmits([
  'toggle', 'locate', 'supplement', 'add-relation', 'edit', 'remove', 'refine',
  'pick-relation', 'hover-relation', 'pick-node', 'generate', 'dismiss-hint'
])
</script>

<style scoped>
/* Empty-relationship notice inside the dock rather than over the canvas. */
.dock-notice {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  border: 1px solid color-mix(in srgb, var(--accent) 26%, transparent);
  background: color-mix(in srgb, var(--accent) 7%, var(--bg-layer-1));
}
.notice-title { font-size: var(--fs-body); font-weight: 700; color: var(--text-primary); }
.notice-text { font-size: var(--fs-body-sm); line-height: 1.7; color: var(--text-secondary); }
.notice-ops { display: flex; align-items: center; gap: 6px; margin-top: 2px; }
</style>
