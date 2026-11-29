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

  WorldgenTaskDialog：worldgen 工作流任务进度弹窗（features/world/components）。
  纯提取自 WorldDetailView 里「角色生成任务」「故事规划生成任务」两个逐行复制的弹窗：
  结构、class 名、节点徽标、失败/完成提示完全一致，差异（标题/文案/完成按钮）全部走 props。
  任务轮询在父级 useWorldgenTask，本组件只展示，不发请求。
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
        工作流「{{ task.workflowName }}」· 任务 #{{ task.id }} · 状态
        <el-tag size="small" :type="statusTag" effect="light">{{ statusText }}</el-tag>
        <template v-if="task.tokenIn != null"> · Token {{ task.tokenIn }}/{{ task.tokenOut }}</template>
      </div>
      <div v-if="task" class="cg-nodes">
        <div v-for="(n, i) in nodes" :key="i" class="cg-node" :class="'st-' + (n.status || 'pending')">
          <span class="node-dot"></span>
          <span class="node-label">{{ n.label || n.nodeId || '等待执行' }}</span>
          <el-tag size="small" :type="nodeTag(n)" effect="light">{{ nodeText(n) }}</el-tag>
          <span v-if="n.retryCount > 0" class="node-retry">重试 {{ n.retryCount }} 次</span>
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
      <el-button @click="onUpdate(false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * worldgen 任务进度弹窗（生成角色 / 生成故事规划共用）。
 * <p>props：modelValue（可见性，v-model）、title、loading（启动/加载态）、task（任务 VO）、nodes（含未开始占位的节点列表）、
 * failureTitle/failureFallback（失败提示与兜底说明）、successTitle/successDesc（完成提示）、doneText（完成后的主按钮文案）。
 * emits：update:modelValue（关闭）、done（完成态主按钮，由父级决定跳初始化页还是切故事规划分栏）。</p>
 * <p>任务/节点状态 → 徽标与文案的映射是本组件的展示细节，只在模板里用，故收在这里，不再跨组件传函数。</p>
 */
import { computed } from 'vue'

const props = defineProps({
  /** 弹窗可见性（v-model） */
  modelValue: { type: Boolean, default: false },
  /** 弹窗标题 */
  title: { type: String, required: true },
  /** 弹窗体 loading（任务创建/首次拉取中） */
  loading: { type: Boolean, default: false },
  /** 任务 VO（null = 尚未创建/加载） */
  task: { type: Object, default: null },
  /** 展示用节点列表（已执行取任务产物，未执行取工作流定义的阶段名） */
  nodes: { type: Array, default: () => [] },
  /** 失败提示标题 */
  failureTitle: { type: String, default: '' },
  /** 失败提示兜底说明（无失败节点明细时展示） */
  failureFallback: { type: String, default: '' },
  /** 完成提示标题 */
  successTitle: { type: String, default: '' },
  /** 完成提示正文 */
  successDesc: { type: String, default: '' },
  /** 完成态主按钮文案 */
  doneText: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'done'])

/** 任务状态文案（运行中/已完成/已中断/已取消） */
const statusText = computed(() => {
  const s = props.task?.status
  if (s === 'running') return '运行中'
  if (s === 'succeeded') return '已完成'
  if (s === 'failed') return '已中断'
  if (s === 'canceled') return '已取消'
  return ''
})

/** 任务状态徽标 type（primary/success/danger） */
const statusTag = computed(() => {
  const s = props.task?.status
  if (s === 'succeeded') return 'success'
  if (s === 'failed') return 'danger'
  return 'primary'
})

/** 节点徽标（状态 → el-tag type） */
function nodeTag(n) {
  const s = n.status
  if (s === 'succeeded') return 'success'
  if (s === 'running') return 'primary'
  if (s === 'failed') return 'danger'
  return 'info'
}

/** 节点文案（状态 → 中文） */
function nodeText(n) {
  const s = n.status
  if (s === 'succeeded') return '已完成'
  if (s === 'running') return '执行中'
  if (s === 'failed') return '失败'
  if (s === 'skipped') return '已跳过'
  return '等待执行'
}

/** 失败节点明细（「节点名：错误」用分号串联；无明细时退回兜底说明） */
const failureDesc = computed(() => {
  const nodes = (props.task && props.task.nodes) || []
  return (
    nodes
      .filter((x) => x.status === 'failed')
      .map((x) => `${x.label}：${x.error || ''}`)
      .join('；') || props.failureFallback
  )
})

function onUpdate(v) {
  emit('update:modelValue', v)
}
</script>

<style scoped>
/* 角色生成任务弹窗 */
.cg-body {
  min-height: 120px;
}
.cg-desc {
  font-size: 0.82rem;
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
  border-radius: 8px;
  border: 1px solid var(--border-light);
  background: var(--bg-layer-2);
}
.cg-node .node-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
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
  animation: wg-pulse 1.2s infinite;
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
  font-size: 0.85rem;
  color: var(--text-primary);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cg-node .node-retry {
  font-size: 0.7rem;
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
