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
  <div class="fail-card tech-card">
    <div class="fail-title">{{ t('gallery.failure.title') }}</div>
    <div v-for="fn in nodes" :key="fn.nodeId" class="fail-item">
      <div class="fail-head">
        <el-tag size="small" type="danger" effect="light">{{ fn.label }}</el-tag>
        <span class="fail-node-id">{{ t('gallery.failure.nodeId', { id: fn.nodeId }) }}</span>
        <span class="fail-attempt">{{ t('gallery.failure.attempts', { count: fn.attemptCount }) }}</span>
        <div class="fail-ops">
          <el-button size="small" type="primary" :loading="busy" :disabled="busy" @click="emit('retry', fn)">{{
            t('gallery.failure.retry')
          }}</el-button>
          <el-button size="small" :disabled="busy" @click="emit('skip', fn)">{{ t('gallery.failure.skip') }}</el-button>
        </div>
      </div>
      <div class="fail-error">{{ fn.error || t('gallery.failure.unknown') }}</div>
    </div>
    <div class="fail-tip">{{ t('gallery.failure.tip') }}</div>
  </div>
</template>

<script setup>
/**
 * Worldgen failure card, extracted from the panel.
 *
 * It renders the failed nodes and the retry and skip entries only. Confirmation dialogs, the
 * expected attempt count for the compare and set and the SSE resubscribe stay in the parent, which
 * handles the emitted events; the component sends no requests.
 */
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Failed nodes: {nodeId,label,attemptCount,error} */
  nodes: { type: Array, default: () => [] },
  /** A node action is in flight, which disables and spins both buttons */
  busy: { type: Boolean, default: false }
})

const emit = defineEmits(['retry', 'skip'])
</script>

<style scoped>
/* ===== 失败卡片 ===== */
.fail-card {
  padding: 14px 18px;
  border-color: var(--danger-border, #f56c6c);
}
.fail-title {
  font-weight: 700;
  color: var(--danger-text, #f56c6c);
  margin-bottom: 10px;
  font-size: var(--fs-subtitle);
}
.fail-item {
  border: 1px solid var(--danger-border, #f56c6c);
  border-radius: var(--radius-md);
  padding: 10px 12px;
  margin-bottom: 10px;
  background: var(--bg-layer-2);
}
.fail-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.fail-node-id {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.fail-attempt {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.fail-ops {
  margin-left: auto;
  display: flex;
  gap: 8px;
}
.fail-error {
  font-size: var(--fs-body);
  color: var(--danger-text, #f56c6c);
  margin-top: 8px;
  line-height: 1.6;
  word-break: break-all;
  white-space: pre-wrap;
}
.fail-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.6;
}
</style>
