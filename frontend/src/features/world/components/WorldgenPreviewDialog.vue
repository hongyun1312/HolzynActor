<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  You may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0

  Read only dialog for worldgen output, living in features/world/components.
  The parent useWorldDetail.openWorldgenPreview issues the request; this component only takes
  preview and loading and hands them to the shared WorldgenPreviewBody, so the dialog and the
  inline creative draft preview share one layout.
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="t('common.worldgenPreview.dialogTitle')"
    width="920px"
    top="6vh"
    @update:model-value="onUpdate"
  >
    <div class="wg-body">
      <WorldgenPreviewBody :preview="preview" :loading="loading" />
    </div>
    <template #footer>
      <el-button @click="onUpdate(false)">{{ t('common.action.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Read only preview dialog for worldgen output.
 *
 * Props are modelValue for visibility, loading for the in flight request and preview for the VO, where
 * null means unavailable. It re-emits update:modelValue so both the close button and the mask reach the
 * parent.
 */
import { useI18n } from 'vue-i18n'
import WorldgenPreviewBody from '@/shared/components/WorldgenPreviewBody.vue'

const { t } = useI18n()

defineProps({
  /** Dialog visibility, bound with v-model */
  modelValue: { type: Boolean, default: false },
  /** Preview request in flight */
  loading: { type: Boolean, default: false },
  /** Preview VO; null means not loaded yet or unavailable */
  preview: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue'])

function onUpdate(v) {
  emit('update:modelValue', v)
}
</script>

<style scoped>
.wg-body {
  min-height: 160px;
  max-height: 68vh;
  overflow-y: auto;
  padding-right: 4px;
}
</style>
