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
-->
<template>
  <div class="preview-block">
    <div class="preview-head">
      <div class="preview-title">
        {{ t('gallery.preview.title') }}<span class="preview-tip">{{ t('gallery.preview.tip') }}</span>
      </div>
      <div class="preview-ops">
        <el-button size="small" :loading="loading" @click="emit('refresh')">
          <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('gallery.preview.refresh') }}
        </el-button>
        <template v-if="!embedded">
          <el-button size="small" type="primary" :loading="confirming" :disabled="!preview" @click="emit('confirm')">
            <el-icon><HIcon name="Check" /></el-icon>&nbsp;{{ t('gallery.preview.confirm') }}
          </el-button>
        </template>
        <el-button v-else size="small" type="primary" :disabled="!preview" @click="emit('adopt')">
          <el-icon><HIcon name="Back" /></el-icon>&nbsp;{{ t('gallery.preview.adopt') }}
        </el-button>
      </div>
    </div>

    <WorldgenPreviewBody :preview="preview" :loading="loading" />

    <!-- The body is long, so the confirm action repeats here instead of scrolling back up -->
    <div v-if="preview" class="preview-foot">
      <span class="preview-foot-hint">{{ t('gallery.preview.footHint') }}</span>
      <div class="preview-ops">
        <el-button size="small" :loading="loading" @click="emit('refresh')">{{
          t('gallery.preview.refresh')
        }}</el-button>
        <el-button v-if="!embedded" size="small" type="primary" :loading="confirming" @click="emit('confirm')">
          {{ t('gallery.preview.confirm') }}
        </el-button>
        <el-button v-else size="small" type="primary" @click="emit('adopt')">
          {{ t('gallery.preview.adoptShort') }}
        </el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Six part worldgen output preview, inline in the panel.
 *
 * It owns the action shell only: the title and the wording that explains what confirming does, plus
 * the refresh and confirm or adopt actions. The body is rendered by WorldgenPreviewBody. No request
 * is sent here and no task state is changed; actions leave as events.
 */
import { useI18n } from 'vue-i18n'
import WorldgenPreviewBody from '@/shared/components/WorldgenPreviewBody.vue'

const { t } = useI18n()

defineProps({
  /** Preview VO with dimensions, sections and locations */
  preview: { type: Object, default: null },
  /** Preview is loading, which spins the refresh button */
  loading: { type: Boolean, default: false },
  /** Confirm is in flight, which spins the confirm button */
  confirming: { type: Boolean, default: false },
  /** Embedded in the wizard: hide confirm and offer adopt instead */
  embedded: { type: Boolean, default: false }
})

const emit = defineEmits(['refresh', 'confirm', 'adopt'])
</script>

<style scoped>
.preview-block {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.preview-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.preview-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: var(--fs-subtitle);
}
.preview-tip {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-weight: 400;
  margin-left: 8px;
}
.preview-ops {
  display: flex;
  gap: 8px;
  flex: none;
}
.preview-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--border-l1);
}
.preview-foot-hint {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
</style>
