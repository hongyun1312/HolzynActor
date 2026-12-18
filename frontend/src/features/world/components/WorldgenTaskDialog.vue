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

  WorldgenTaskDialog: shared workflow progress dialog for character and story generation.
  The parent polls the task; this component only renders it.
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="title"
    width="640px"
    :close-on-click-modal="false"
    @update:model-value="onUpdate"
  >
    <div v-loading="loading" class="cg-body">
      <div v-if="task" class="cg-desc">
        {{ t('worldDetail.task.workflowLine', { name: task.workflowName, id: task.id }) }}
        <el-tag size="small" :type="statusTag" effect="light">{{ statusText }}</el-tag>
        <template v-if="task.tokenIn != null"> · Token {{ task.tokenIn }}/{{ task.tokenOut }}</template>
      </div>
      <div v-if="task" class="cg-nodes">
        <div v-for="(n, i) in nodes" :key="i" class="cg-node" :class="'st-' + (n.status || 'pending')">
          <span class="node-dot"></span>
          <span class="node-label">{{ n.label || n.nodeId || t('worldDetail.task.waiting') }}</span>
          <el-tag size="small" :type="nodeTag(n)" effect="light">{{ nodeText(n) }}</el-tag>
          <span v-if="n.retryCount > 0" class="node-retry">{{ t('worldDetail.task.retryCount', { count: n.retryCount }) }}</span>
        </div>
      </div>
      <div v-if="task && task.status === 'failed'" class="cg-fail">
        <el-alert type="error" :closable="false" show-icon :title="failureTitle" :description="failureDesc" />
      </div>
      <div v-if="task && task.status === 'succeeded'" class="cg-done">
        <el-alert type="success" :closable="false" show-icon :title="successTitle" :description="successDesc" />
      </div>
    </div>
    <template #footer>
      <el-button v-if="task && task.status === 'succeeded'" type="primary" @click="emit('done')">
        {{ doneText }}
      </el-button>
      <el-button @click="onUpdate(false)">{{ t('worldDetail.task.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Worldgen task progress dialog. The parent supplies all wording and decides where the
 * completion action navigates. Status-to-label mapping is local to this component.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Dialog visibility. */
  modelValue: { type: Boolean, default: false },
  /** Dialog title. */
  title: { type: String, required: true },
  /** Whether the task is being created or first loaded. */
  loading: { type: Boolean, default: false },
  /** Task object; null before creation. */
  task: { type: Object, default: null },
  /** Nodes to show, from task output or workflow definitions. */
  nodes: { type: Array, default: () => [] },
  /** Failure title. */
  failureTitle: { type: String, default: '' },
  /** Fallback failure detail. */
  failureFallback: { type: String, default: '' },
  /** Success title. */
  successTitle: { type: String, default: '' },
  /** Success description. */
  successDesc: { type: String, default: '' },
  /** Completion button label. */
  doneText: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'done'])

/** Task status label. */
const statusText = computed(() => {
  const s = props.task?.status
  if (s === 'running') return t('worldDetail.task.status.running')
  if (s === 'succeeded') return t('worldDetail.task.status.succeeded')
  if (s === 'failed') return t('worldDetail.task.status.failed')
  if (s === 'canceled') return t('worldDetail.task.status.canceled')
  return ''
})

/** Task status tag type. */
const statusTag = computed(() => {
  const s = props.task?.status
  if (s === 'succeeded') return 'success'
  if (s === 'failed') return 'danger'
  return 'primary'
})

/** Node status tag type. */
function nodeTag(n) {
  const s = n.status
  if (s === 'succeeded') return 'success'
  if (s === 'running') return 'primary'
  if (s === 'failed') return 'danger'
  return 'info'
}

/** Node status label. */
function nodeText(n) {
  const s = n.status
  if (s === 'succeeded') return t('worldDetail.task.node.succeeded')
  if (s === 'running') return t('worldDetail.task.node.running')
  if (s === 'failed') return t('worldDetail.task.node.failed')
  if (s === 'skipped') return t('worldDetail.task.node.skipped')
  return t('worldDetail.task.node.waiting')
}

/** Failed node details joined by the locale separator, or the fallback text. */
const failureDesc = computed(() => {
  const nodes = (props.task && props.task.nodes) || []
  return (
    nodes
      .filter((x) => x.status === 'failed')
      .map((x) => t('worldDetail.task.nodeError', { label: x.label, error: x.error || '' }))
      .join(t('worldDetail.task.failureSeparator')) || props.failureFallback
  )
})

function onUpdate(v) {
  emit('update:modelValue', v)
}
</script>

<style scoped>
/* Character generation task dialog */
.cg-body {
  min-height: 120px;
}
.cg-desc {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  margin-bottom: 12px;
  line-height: 1.7;
}
.cg-nodes {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 12px;
}
.cg-node {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-light);
  background: var(--bg-layer-2);
}
.cg-node .node-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  flex-shrink: 0;
}
.cg-node.st-succeeded {
  border-color: var(--success-border, #67c23a);
}
.cg-node.st-succeeded .node-dot {
  background: #67c23a;
}
.cg-node.st-running {
  border-color: var(--accent-border);
}
.cg-node.st-running .node-dot {
  background: var(--accent);
  animation: wg-pulse var(--anim-pulse) infinite;
}
.cg-node.st-failed {
  border-color: var(--danger-border, #f56c6c);
}
.cg-node.st-failed .node-dot {
  background: #f56c6c;
}
.cg-node.st-pending {
  opacity: 0.55;
}
.cg-node.st-pending .node-dot {
  background: var(--border-l2);
}
.cg-node .node-label {
  font-size: var(--fs-body);
  color: var(--text-primary);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cg-node .node-retry {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.cg-fail {
  margin-bottom: 12px;
}
.cg-done {
  margin-top: 4px;
}
@keyframes wg-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.35;
  }
}
</style>
