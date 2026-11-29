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

  WorldLocationsSection：世界观地点表区块（features/world/components）。
  纯提取自 WorldDetailView 的「地点详情」标签页：标题行 + 提示 + 共享的地点表格（可编辑/可 AI 提取）。
  表格自身负责取数与保存，本组件只传 projectId——这里不再发任何请求。
-->
<template>
  <div class="world-card tech-card">
    <div class="wc-title-row">
      <span class="wc-title">世界观地点表</span>
      <el-tag size="small" type="info" effect="plain">从地理设定提取 · 对话所在地候选</el-tag>
    </div>
    <div class="loc-hint">
      由 AI 从「地理设定」文本识别地点并生成简介（也可在「新建项目解析」时自动提取）；
      点击「修改」进入增删改查；此处地点将作为对话创建「对话所在地」的候选下拉来源。
    </div>
    <WorldLocationTable :project-id="projectId" editable extractable />
  </div>
</template>

<script setup>
/**
 * 世界观地点表区块。
 * <p>props：projectId（项目 ID）。无 emits——增删改查全部由 WorldLocationTable 自行负责。</p>
 * <p>`.world-card` 与父视图取值一致（padding: 20px 24px），scoped 样式无法跨组件继承，故在此重复声明。</p>
 */
import WorldLocationTable from '@/shared/components/WorldLocationTable.vue'

defineProps({
  /** 项目 ID（地点表按项目加载/保存） */
  projectId: { type: [String, Number], required: true }
})
</script>

<style scoped>
.world-card {
  padding: 20px 24px;
}
.wc-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}
.wc-title {
  font-weight: 700;
  color: var(--text-primary);
}
.loc-hint {
  font-size: 0.8rem;
  color: var(--text-secondary);
  margin-bottom: 12px;
  line-height: 1.6;
}
</style>
