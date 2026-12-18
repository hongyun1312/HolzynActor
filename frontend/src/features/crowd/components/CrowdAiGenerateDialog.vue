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

  AI resident generation dialog and result preview dialog.
  SSE stays in useCrowdGeneration; this component renders progress and emits start/confirm.
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="t('crowd.ai.title')"
    width="560px"
    :close-on-click-modal="false"
    :close-on-press-escape="!running"
    :show-close="!running"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <template v-if="!running">
      <el-alert v-if="!hasFieldDict" type="warning" :closable="false" show-icon class="gen-tip">
        {{ t('crowd.ai.noFieldDict') }}
      </el-alert>
      <el-form label-width="90px">
        <el-form-item :label="t('crowd.ai.countLabel')">
          <el-input-number v-model="countModel" :min="1" :max="500" style="width: 160px" />
          <span class="muted form-hint">{{ t('crowd.ai.countHint') }}</span>
        </el-form-item>
      </el-form>
      <div class="gen-note muted">{{ t('crowd.ai.previewHint') }}</div>
    </template>
    <template v-else>
      <div class="gen-progress">
        <el-progress :percentage="percent" :stroke-width="10" />
        <div class="gen-status">
          {{ t('crowd.ai.generated', { generated, total })
          }}{{ failedBatches ? t('crowd.ai.failedBatches', { count: failedBatches }) : '' }}
        </div>
      </div>
      <div class="gen-list">
        <div v-for="(item, i) in genItems" :key="i" class="gen-item">
          <span class="gen-name">{{ item.name }}</span>
          <span class="muted"
            >{{ item.race }}<template v-if="item.subRace">·{{ item.subRace }}</template> · {{ item.occupation }} ·
            {{ item.affiliation }}</span
          >
        </div>
        <div v-if="!genItems.length" class="muted">{{ t('crowd.ai.generating') }}</div>
      </div>
    </template>
    <template #footer>
      <template v-if="!running">
        <el-button @click="emit('update:modelValue', false)">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :disabled="!hasFieldDict" :loading="generating" @click="emit('start')"
          >{{ t('crowd.ai.start') }}</el-button
        >
      </template>
      <template v-else>
        <el-button disabled>{{ t('crowd.ai.generatingButton') }}</el-button>
      </template>
    </template>
  </el-dialog>

  <!-- Preview and confirmation dialog -->
  <el-dialog
    :model-value="previewVisible"
    :title="t('crowd.ai.previewTitle')"
    width="780px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:previewVisible', v)"
  >
    <el-alert type="success" :closable="false" show-icon class="gen-tip">
      {{ t('crowd.ai.previewSummary', { count: previewItems.length })
      }}{{ previewFailedBatches ? t('crowd.ai.previewSummaryFailed', { count: previewFailedBatches }) : ''
      }}{{ t('crowd.ai.previewConfirmHint') }}
    </el-alert>
    <div class="preview-ops">
      <span class="muted">{{
        t('crowd.ai.selected', { selected: selected.length, total: previewItems.length })
      }}</span>
    </div>
    <el-table :data="previewItems" size="small" max-height="400" @selection-change="onPreviewSelection">
      <el-table-column type="selection" width="40" />
      <el-table-column prop="name" :label="t('crowd.fields.name')" width="120" show-overflow-tooltip />
      <el-table-column prop="race" :label="t('crowd.fields.race')" width="90" show-overflow-tooltip />
      <el-table-column prop="subRace" :label="t('crowd.fields.subRace')" width="100" show-overflow-tooltip />
      <el-table-column prop="occupation" :label="t('crowd.fields.occupation')" width="110" show-overflow-tooltip />
      <el-table-column prop="affiliation" :label="t('crowd.fields.affiliation')" width="140" show-overflow-tooltip />
      <el-table-column prop="location" :label="t('crowd.fields.location')" width="140" show-overflow-tooltip />
      <el-table-column prop="detail" :label="t('crowd.fields.detail')" min-width="180" show-overflow-tooltip />
    </el-table>
    <template #footer>
      <el-button @click="emit('update:previewVisible', false)">{{ t('common.action.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" :disabled="!selected.length" @click="emit('confirm', selected)"
        >{{ t('crowd.ai.confirm', { count: selected.length }) }}</el-button
      >
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * AI resident generation and result confirmation dialogs.
 *
 * Progress percent and preview selection are local display state.
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Generation dialog visibility. */
  modelValue: { type: Boolean, default: false },
  /** Requested count. */
  count: { type: Number, default: 30 },
  /** SSE running state. */
  running: { type: Boolean, default: false },
  /** Start button loading state. */
  generating: { type: Boolean, default: false },
  /** Target total for this run. */
  total: { type: Number, default: 0 },
  /** Generated count. */
  generated: { type: Number, default: 0 },
  /** Failed batch count. */
  failedBatches: { type: Number, default: 0 },
  /** Streamed items shown in the progress list. */
  genItems: { type: Array, default: () => [] },
  /** Whether a saved field dictionary exists. */
  hasFieldDict: { type: Boolean, default: false },
  /** Preview dialog visibility. */
  previewVisible: { type: Boolean, default: false },
  /** Items shown in the preview table. */
  previewItems: { type: Array, default: () => [] },
  /** Failed batch count in the preview. */
  previewFailedBatches: { type: Number, default: 0 },
  /** Saving state. */
  saving: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'update:count', 'update:previewVisible', 'start', 'confirm'])

/** Writable count proxy backed by the parent. */
const countModel = computed({
  get: () => props.count,
  set: (v) => emit('update:count', v)
})

/** Selected preview rows. */
const selected = ref([])

/** Generation progress percentage. */
const percent = computed(() => {
  if (!props.total) return 0
  return Math.min(100, Math.round((props.generated / props.total) * 100))
})

/** Preview selection change. */
function onPreviewSelection(sel) {
  selected.value = sel
}

/** Clear the selection each time the preview opens. */
watch(
  () => props.previewVisible,
  (v) => {
    if (v) selected.value = []
  }
)
</script>

<style scoped>
.gen-tip {
  margin-bottom: 12px;
}
.muted {
  color: var(--text-secondary);
  font-size: var(--fs-body);
}
.form-hint {
  margin-left: 8px;
  font-size: var(--fs-body-sm);
}
.gen-note {
  margin-top: 6px;
}
.gen-progress {
  margin-bottom: 10px;
}
.gen-status {
  margin-top: 6px;
  font-size: var(--fs-body);
}
.gen-list {
  max-height: 280px;
  overflow: auto;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 8px 12px;
}
.gen-item {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.gen-item:last-child {
  border-bottom: none;
}
.gen-name {
  font-weight: 600;
}
.preview-ops {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
</style>
