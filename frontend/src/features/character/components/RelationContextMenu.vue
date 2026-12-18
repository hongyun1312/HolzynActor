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

  RelationContextMenu: context menu for edges, nodes and blank canvas.
  Coordinates are computed and clamped to the viewport by the workbench; this component
  only renders and emits actions.
-->
<template>
  <div v-if="visible" class="rel-ctxmenu" :style="{ left: x + 'px', top: y + 'px' }" @contextmenu.prevent>
    <template v-if="type === 'edge'">
      <div class="rel-ctx-title">{{ edgeLabel }}</div>
      <div class="rel-ctx-item" @click="emit('edit')"><el-icon><HIcon name="Edit" /></el-icon>&nbsp;{{ t('character.topology.contextMenu.edit') }}</div>
      <div class="rel-ctx-item" @click="emit('refine')"><el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('character.topology.contextMenu.refine') }}</div>
      <div class="rel-ctx-item danger" @click="emit('remove')"><el-icon><HIcon name="Delete" /></el-icon>&nbsp;{{ t('character.topology.contextMenu.remove') }}</div>
    </template>
    <template v-else>
      <div class="rel-ctx-item" @click="emit('add-relation')">
        <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ type === 'node' ? t('character.topology.contextMenu.addFrom', { name: nodeName }) : t('character.topology.contextMenu.add') }}
      </div>
      <div v-if="type === 'node'" class="rel-ctx-item" @click="emit('focus-node')">
        <el-icon><HIcon name="DataAnalysis" /></el-icon>&nbsp;{{ t('character.topology.contextMenu.centerOn', { name: nodeName }) }}
      </div>
    </template>
  </div>
</template>

<script setup>
/**
 * Context menu overlay. Fixed positioning uses viewport coordinates; the workbench's
 * document click and scroll listeners close the menu.
 */
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Whether the menu is visible. */
  visible: { type: Boolean, default: false },
  /** Viewport X coordinate. */
  x: { type: Number, default: 0 },
  /** Viewport Y coordinate. */
  y: { type: Number, default: 0 },
  /** Menu type: canvas, node or edge. */
  type: { type: String, default: 'canvas' },
  /** Edge title such as “A → B (relationship)”. */
  edgeLabel: { type: String, default: '' },
  /** Character name for the node menu. */
  nodeName: { type: String, default: '' }
})

const emit = defineEmits(['edit', 'refine', 'remove', 'add-relation', 'focus-node'])
</script>

<style scoped>
/* Context menu */
.rel-ctxmenu {
  position: fixed;
  z-index: 3000;
  min-width: 190px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lv3);
  padding: 5px;
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.rel-ctx-title {
  padding: 5px 10px;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  border-bottom: 1px solid var(--border-light);
  margin-bottom: 4px;
  white-space: nowrap;
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rel-ctx-item {
  display: flex;
  align-items: center;
  padding: 7px 10px;
  border-radius: var(--radius-xs);
  cursor: pointer;
  color: var(--text-regular);
  white-space: nowrap;
}
.rel-ctx-item:hover { background: var(--bg-layer-2); }
.rel-ctx-item.danger { color: #ef4444; }
.rel-ctx-item.danger:hover { background: color-mix(in srgb, #ef4444 10%, var(--bg-layer-1)); }
</style>
