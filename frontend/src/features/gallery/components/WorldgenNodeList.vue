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
  <div class="nodes-card tech-card">
    <div class="nodes-title">
      {{ title }}<span class="nodes-tip">{{ tip }}</span>
    </div>
    <div class="node-grid">
      <div v-for="(n, i) in nodes" :key="i" class="node-item" :class="'st-' + (n.status || 'pending')">
        <span class="node-dot"></span>
        <span v-if="variant === 'pipeline'" class="node-label">{{ labelOf(n) }}</span>
        <span v-else class="node-label" :title="n.nodeId || ''">{{ labelOf(n) }}</span>
        <el-tag size="small" :type="tagType(n)" effect="light">{{ tagText(n) }}</el-tag>
        <span v-if="n.retryCount > 0" class="node-retry" :title="t('gallery.node.retryTip')">{{
          t('gallery.node.retryTimes', { count: n.retryCount })
        }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Worldgen node and stage list, extracted from the panel.
 *
 * It renders node cards only: the task console shows the six dimension nodes with a nodeId hint and
 * retry count, the full pipeline shows its five stages. Badge type and text depend on the variant.
 * The component sends no requests and opens no SSE connection; all node data arrives as props.
 */
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Card title, either node progress or the pipeline stages */
  title: { type: String, default: '' },
  /** Hint rendered after the title */
  tip: { type: String, default: '' },
  /** Nodes: task nodes {nodeId,label,status,retryCount} or pipeline steps {label,status} */
  nodes: { type: Array, default: () => [] },
  /** Render mode: task keeps a label fallback, title hint and retry count, pipeline shows stages */
  variant: { type: String, default: 'task' }
})

/** Node status to badge type */
function nodeTagType(n) {
  const s = n.status
  if (s === 'succeeded') return 'success'
  if (s === 'running') return 'primary'
  if (s === 'failed') return 'danger'
  if (s === 'skipped') return 'info'
  return 'info'
}
/** Node status to badge text */
function nodeTagText(n) {
  const s = n.status
  if (s === 'succeeded') return t('gallery.node.succeeded')
  if (s === 'running') return t('gallery.node.running')
  if (s === 'failed') return t('gallery.node.failed')
  if (s === 'skipped') return t('gallery.node.skipped')
  return t('gallery.node.pending')
}

/** Pipeline step badge type */
function pipelineStepTag(s) {
  if (s === 'succeeded') return 'success'
  if (s === 'running') return 'primary'
  if (s === 'warn') return 'warning'
  return 'info'
}
/** Pipeline step badge text */
function pipelineStepText(s) {
  if (s === 'succeeded') return t('gallery.node.succeeded')
  if (s === 'running') return t('gallery.node.pipelineRunning')
  if (s === 'warn') return t('gallery.node.pipelineWarn')
  return t('gallery.node.pipelinePending')
}

/** Node label: pipeline steps carry a message key, task nodes carry the backend label */
function labelOf(n) {
  if (n.labelKey) return t(n.labelKey)
  return n.label || n.nodeId || t('gallery.node.pending')
}

/** Badge type for the active variant */
function tagType(n) {
  return props.variant === 'pipeline' ? pipelineStepTag(n.status) : nodeTagType(n)
}
/** Badge text for the active variant */
function tagText(n) {
  return props.variant === 'pipeline' ? pipelineStepText(n.status) : nodeTagText(n)
}
</script>

<style scoped>
/* ===== 节点列表 ===== */
.nodes-card {
  padding: 14px 18px;
}
.nodes-title {
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 12px;
  font-size: var(--fs-subtitle);
}
.nodes-tip {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-weight: 400;
  margin-left: 8px;
}
.node-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 8px;
}
.node-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-2);
  min-width: 0;
}
.node-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  flex-shrink: 0;
}
.node-label {
  font-size: var(--fs-body);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}
.node-retry {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  flex-shrink: 0;
}
.node-item.st-succeeded {
  border-color: var(--success-border, #67c23a);
}
.node-item.st-succeeded .node-dot {
  background: #67c23a;
}
.node-item.st-running {
  border-color: var(--accent-border);
}
.node-item.st-running .node-dot {
  background: var(--accent);
  animation: wg-pulse var(--anim-pulse) infinite;
}
.node-item.st-failed {
  border-color: var(--danger-border, #f56c6c);
}
.node-item.st-failed .node-dot {
  background: #f56c6c;
}
.node-item.st-skipped {
  opacity: 0.7;
}
.node-item.st-skipped .node-dot {
  background: var(--text-tertiary);
}
.node-item.st-pending {
  opacity: 0.55;
}
.node-item.st-warn {
  border-color: var(--warning-border, #e6a23c);
}
.node-item.st-warn .node-dot {
  background: #e6a23c;
}
.node-item.st-pending .node-dot {
  background: var(--border-l2);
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
