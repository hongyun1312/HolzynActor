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

  Map toolbar (zoom / view / layers / regenerate / layout edit).

  Ten stacked 28px buttons needed 325px of column height, which is more than the map band itself,
  so the strip covered the thing it controls. The four layer switches now live in one popover and
  the two low-frequency actions in another: six controls instead of ten.
-->
<template>
  <div class="wm-tools">
    <button
      type="button"
      class="wm-tool"
      :title="t('home.map.toolbar.zoomIn')"
      @click="emit('zoom', 1.35)"
    >
      ＋
    </button>
    <button
      type="button"
      class="wm-tool"
      :title="t('home.map.toolbar.zoomOut')"
      @click="emit('zoom', 1 / 1.35)"
    >
      －
    </button>
    <button
      type="button"
      class="wm-tool"
      :title="t('home.map.toolbar.fitSettlement')"
      @click="emit('fit-settlement')"
    >
      ⛶
    </button>
    <button
      type="button"
      class="wm-tool"
      :title="t('home.map.toolbar.fitMap')"
      @click="emit('fit-map')"
    >
      ▣
    </button>

    <!-- Layers: the trigger keeps a dot while any layer is switched off, so the state stays readable -->
    <el-popover placement="left-start" :width="176" trigger="click" popper-class="wm-pop">
      <template #reference>
        <button
          type="button"
          class="wm-tool"
          :class="{ on: !allLayersOn }"
          :title="t('home.map.toolbar.layers')"
        >
          {{ t('home.map.toolbar.layersShort') }}
        </button>
      </template>
      <div class="wm-pop-list">
        <div class="wm-pop-title">{{ t('home.map.toolbar.layersTitle') }}</div>
        <label v-for="l in LAYERS" :key="l.key" class="wm-pop-row">
          <input type="checkbox" :checked="layers[l.key]" @change="emit('toggle', l.key)" />
          <span>{{ t(`home.map.layers.${l.key}`) }}</span>
        </label>
      </div>
    </el-popover>

    <!-- Regenerate and layout edit: both change the map itself, both are rare -->
    <el-popover placement="left-start" :width="196" trigger="click" popper-class="wm-pop">
      <template #reference>
        <button
          type="button"
          class="wm-tool"
          :class="{ on: editOn }"
          :title="t('home.map.toolbar.more')"
        >
          ⋯
        </button>
      </template>
      <div class="wm-pop-list">
        <button type="button" class="wm-pop-item" :disabled="starting" @click="emit('regenerate')">
          {{ t('home.map.toolbar.regenerate') }}
        </button>
        <button type="button" class="wm-pop-item" :class="{ on: editOn }" @click="emit('toggle-edit')">
          {{ editOn ? t('home.map.toolbar.exitEdit') : t('home.map.toolbar.edit') }}
        </button>
      </div>
    </el-popover>
  </div>
</template>

<script setup>
/**
 * Map toolbar.
 *
 * Presentation only: every action is emitted back to the parent, which forwards it to the renderer.
 * That keeps "who creates Pixi destroys Pixi" in one place.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Layer switch state (base / roads / features / characters) */
  layers: { type: Object, required: true },
  /** A generation task is in flight, so regenerate is disabled */
  starting: { type: Boolean, default: false },
  /** Layout edit mode, highlighted on the menu trigger */
  editOn: { type: Boolean, default: false }
})

const emit = defineEmits(['zoom', 'fit-settlement', 'fit-map', 'toggle', 'regenerate', 'toggle-edit'])

/** Layer switches, in the order they stack under the base map */
const LAYERS = [
  { key: 'base' },
  { key: 'roads' },
  { key: 'features' },
  { key: 'characters' }
]

/** True when every layer is visible, so the trigger only shows its dot when something is hidden */
const allLayersOn = computed(() => LAYERS.every((l) => props.layers[l.key]))
</script>

<style scoped>
.wm-tools {
  position: absolute;
  right: 10px;
  top: 10px;
  display: flex;
  flex-direction: column;
  gap: 5px;
  z-index: 3;
}
.wm-tool {
  width: 28px;
  height: 28px;
  border-radius: var(--radius-sm);
  border: 1px solid rgba(140, 175, 255, 0.3);
  background: rgba(9, 16, 28, 0.66);
  color: #d8e6ff;
  font-size: var(--fs-body-sm);
  line-height: 1;
  cursor: pointer;
  backdrop-filter: blur(8px);
  transition: background var(--duration-hover) var(--ease-standard), color var(--duration-hover) var(--ease-standard), border-color var(--duration-hover) var(--ease-standard);
}
.wm-tool:hover {
  background: rgba(30, 48, 76, 0.9);
  color: #fff;
}
.wm-tool.on {
  border-color: rgba(255, 212, 92, 0.65);
  color: #ffe9a8;
}
.wm-tool:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

/* Phone portrait: six 28px buttons in one column still outrun the map band, so two columns */
html[data-viewport='phone'] .wm-tools {
  flex-direction: row;
  flex-wrap: wrap;
  width: 61px;
  right: 8px;
  top: 8px;
}
</style>

<style>
/* The popovers are teleported to body, so their rows cannot live in the scoped block above */
.wm-pop-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.wm-pop-title {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  padding: 2px 4px 4px;
}
.wm-pop-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px 4px;
  font-size: var(--fs-body);
  color: var(--text-regular);
  border-radius: var(--radius-xs);
  cursor: pointer;
}
.wm-pop-row:hover {
  background: var(--bg-hover);
}
.wm-pop-item {
  display: block;
  width: 100%;
  padding: 6px 8px;
  text-align: left;
  font-size: var(--fs-body);
  color: var(--text-regular);
  background: transparent;
  border: 0;
  border-radius: var(--radius-xs);
  cursor: pointer;
}
.wm-pop-item:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.wm-pop-item.on {
  color: var(--accent-text);
}
.wm-pop-item:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
</style>
