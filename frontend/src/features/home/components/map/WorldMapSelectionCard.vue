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
-->
<template>
  <!-- Selected feature card; the parent controls visibility. -->
  <div class="wm-pick">
    <div class="wm-pick-head">
      <span class="wm-pick-name">{{ picked.name || picked.code }}</span>
      <el-tag size="small" effect="plain">{{ kindLabel(picked) }}</el-tag>
      <button type="button" class="wm-pick-close" @click="emit('close')">✕</button>
    </div>
    <div class="wm-pick-body">
      <span v-if="picked.category">{{ mapCategoryLabel(picked.category, t) }}</span>
      <span v-if="picked.floors">{{
        t('home.map.floors', { count: picked.floors })
      }}</span>
      <span v-if="picked.w && picked.d">{{
        t('home.map.sizeMeters', {
          width: Math.round(picked.w),
          height: Math.round(picked.d)
        })
      }}</span>
      <span v-if="picked.locationCode">{{
        t('home.map.selection.belongs', { code: picked.locationCode })
      }}</span>
    </div>
  </div>
</template>

<script setup>
/** Selected feature card: name, type, size and owning location. */
import { ElTag } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { mapCategoryLabel } from '../../homeLabels'

const { t } = useI18n()

defineProps({
  /** Feature picked from the stage */
  picked: { type: Object, required: true }
})

const emit = defineEmits(['close'])

/** Display a feature kind. */
const kindLabel = (f) => {
  const key = {
    building: 'building',
    field: 'field',
    forest: 'forest',
    plaza: 'plaza',
    pier: 'pier',
    bridge: 'bridge',
    wall: 'wall'
  }[f?.kind]
  return key ? t(`home.map.selection.kinds.${key}`) : f?.kind || t('home.map.selection.kinds.fallback')
}
</script>

<style scoped>
/* 选中卡 */
.wm-pick {
  position: absolute;
  right: 10px;
  bottom: 10px;
  min-width: 180px;
  max-width: 260px;
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  background: rgba(9, 16, 28, 0.86);
  border: 1px solid rgba(140, 175, 255, 0.3);
  backdrop-filter: blur(10px);
  z-index: 3;
}
.wm-pick-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.wm-pick-name {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: #f2f7ff;
}
.wm-pick-close {
  margin-left: auto;
  border: none;
  background: transparent;
  color: #8fa8cc;
  cursor: pointer;
  font-size: var(--fs-meta);
}
.wm-pick-body {
  margin-top: 5px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  font-size: var(--fs-body-sm);
  color: #a8bcda;
}
</style>
