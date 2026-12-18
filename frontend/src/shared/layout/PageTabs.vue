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

  PageTabs: the in-page primary navigation (interface layout rebuild V1.0, batch two).

  Position in the three navigation layers: domain sidebar, then in-page primary tabs, then tabs
  inside a panel. Difference from a plain el-tabs: primary navigation uses this component, which
  looks heavier (wider spacing, stronger selection, fixed rail width when placed on the left), while
  panel internals keep using el-tabs directly.

  This replaces a duplicated style block: WorldDetailView, WorldEditView and WorldSettingForm each
  copied the same .world-tabs :deep(...) rules (128px rail, no right margin, content not clipped).
  That now comes from this component plus the global .page-tabs styles.

  Usage:
  <PageTabs v-model="activeSection" position="left">
    <el-tab-pane label="Basics" name="basic">…</el-tab-pane>
  </PageTabs>
-->
<template>
  <el-tabs
    class="page-tabs"
    :class="`is-${position}`"
    :model-value="modelValue"
    :tab-position="position"
    :stretch="stretch"
    @update:model-value="onUpdate"
    @tab-change="onChange"
  >
    <slot></slot>
  </el-tabs>
</template>

<script setup>
/** In-page primary tab container: a thin wrapper unifying the look and the left rail width */
const props = defineProps({
  /** Currently selected tab, used with v-model */
  modelValue: { type: [String, Number], default: '' },
  /** Tab position: top for a horizontal row, left for a vertical navigation rail */
  position: { type: String, default: 'top' },
  /** Whether tabs stretch to equal width, passed through to Element Plus */
  stretch: { type: Boolean, default: false }
})
void props
const emit = defineEmits(['update:modelValue', 'tab-change'])

function onUpdate(v) {
  emit('update:modelValue', v)
}
function onChange(v) {
  emit('tab-change', v)
}
</script>
