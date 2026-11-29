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
    <div class="fail-title">任务中断：以下节点执行失败</div>
    <div v-for="fn in nodes" :key="fn.nodeId" class="fail-item">
      <div class="fail-head">
        <el-tag size="small" type="danger" effect="light">{{ fn.label }}</el-tag>
        <span class="fail-node-id">（{{ fn.nodeId }}）</span>
        <span class="fail-attempt">已尝试 {{ fn.attemptCount }} 次</span>
        <div class="fail-ops">
          <el-button size="small" type="primary" :loading="busy" :disabled="busy" @click="emit('retry', fn)"
            >重试本节点</el-button
          >
          <el-button size="small" :disabled="busy" @click="emit('skip', fn)">跳过</el-button>
        </div>
      </div>
      <div class="fail-error">{{ fn.error || '未知错误' }}</div>
    </div>
    <div class="fail-tip">
      重试将重新执行该失败节点及其后续节点（已生成产物保留）；跳过将标记该节点后从下一节点继续——注意：跳过某维度后 6
      维产物不完整，将无法预览 / 确认落库。
    </div>
  </div>
</template>

<script setup>
/**
 * Worldgen 失败卡片（从 WorldgenPanel.vue 纯提取）。
 * <p>职责：只渲染失败节点列表与「重试本节点 / 跳过」两个入口；确认对话框、CAS 期望尝试数、
 * 重新订阅 SSE 等动作留在父级（父级 emits 回来后统一处理），组件内不发请求。</p>
 */
defineProps({
  /** 失败节点：{nodeId,label,attemptCount,error} */
  nodes: { type: Array, default: () => [] },
  /** 节点操作进行中（防连点，两处按钮同款禁用/加载态） */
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
  font-size: 0.9rem;
}
.fail-item {
  border: 1px solid var(--danger-border, #f56c6c);
  border-radius: 10px;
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
  font-size: 0.75rem;
  color: var(--text-tertiary);
}
.fail-attempt {
  font-size: 0.75rem;
  color: var(--text-secondary);
}
.fail-ops {
  margin-left: auto;
  display: flex;
  gap: 8px;
}
.fail-error {
  font-size: 0.82rem;
  color: var(--danger-text, #f56c6c);
  margin-top: 8px;
  line-height: 1.6;
  word-break: break-all;
  white-space: pre-wrap;
}
.fail-tip {
  font-size: 0.75rem;
  color: var(--text-secondary);
  line-height: 1.6;
}
</style>
