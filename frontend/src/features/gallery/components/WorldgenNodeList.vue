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
        <span v-if="variant === 'pipeline'" class="node-label">{{ n.label }}</span>
        <span v-else class="node-label" :title="n.nodeId || ''">{{ n.label || n.nodeId || '等待执行' }}</span>
        <el-tag size="small" :type="tagType(n)" effect="light">{{ tagText(n) }}</el-tag>
        <span v-if="n.retryCount > 0" class="node-retry" title="该节点失败后的尝试次数"
          >重试 {{ n.retryCount }} 次</span
        >
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Worldgen 生成节点 / 阶段列表（从 WorldgenPanel.vue 纯提取）。
 * <p>职责：只渲染节点卡片——任务控制台的「节点进度」（6 维 + checkpoint/render/persist，带 nodeId 提示与重试次数）
 * 与完整项目流水线的「生成链路」（5 步阶段）。状态徽标的类型与文案由本组件按 variant 决定；
 * 组件内不发任何请求、不建 SSE 连接，节点数据全部由父级 props 传入。</p>
 */
const props = defineProps({
  /** 卡片标题（节点进度 / 生成链路） */
  title: { type: String, default: '' },
  /** 标题后的补充说明（含全角括号，原样渲染） */
  tip: { type: String, default: '' },
  /** 节点列表：任务节点 {nodeId,label,status,retryCount} / 流水线步骤 {label,status} */
  nodes: { type: Array, default: () => [] },
  /** 渲染口径：task=任务节点（label 兜底 + title 提示 + 重试次数）/ pipeline=流水线阶段 */
  variant: { type: String, default: 'task' }
})

/** 节点状态 → 徽标类型 */
function nodeTagType(n) {
  const s = n.status
  if (s === 'succeeded') return 'success'
  if (s === 'running') return 'primary'
  if (s === 'failed') return 'danger'
  if (s === 'skipped') return 'info'
  return 'info'
}
/** 节点状态 → 徽标文本 */
function nodeTagText(n) {
  const s = n.status
  if (s === 'succeeded') return '已完成'
  if (s === 'running') return '执行中'
  if (s === 'failed') return '失败'
  if (s === 'skipped') return '已跳过'
  return '等待执行'
}

/** 流水线步骤徽标类型 */
function pipelineStepTag(s) {
  if (s === 'succeeded') return 'success'
  if (s === 'running') return 'primary'
  if (s === 'warn') return 'warning'
  return 'info'
}
/** 流水线步骤徽标文本 */
function pipelineStepText(s) {
  if (s === 'succeeded') return '已完成'
  if (s === 'running') return '进行中'
  if (s === 'warn') return '未完成'
  return '等待'
}

/** 徽标类型（按 variant 取任务节点口径或流水线阶段口径） */
function tagType(n) {
  return props.variant === 'pipeline' ? pipelineStepTag(n.status) : nodeTagType(n)
}
/** 徽标文本（按 variant 取任务节点口径或流水线阶段口径） */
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
  font-size: 0.9rem;
}
.nodes-tip {
  font-size: 0.72rem;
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
  border-radius: 10px;
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-2);
  min-width: 0;
}
.node-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}
.node-label {
  font-size: 0.85rem;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}
.node-retry {
  font-size: 0.7rem;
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
  animation: wg-pulse 1.2s infinite;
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
