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

  RelationManageDrawer：关系管理抽屉（从 RelationTopology.vue 的「关系管理抽屉」区块整体提取）。

  抽屉是「手工 CRUD 的账本视图」：它列的是后端原始关系表（含未在图上合并的双向两条），
  与图上合并后的边不是一一对应——所以它直接吃 rawRelations，不从归一化模型反推。
-->
<template>
  <el-drawer
    :model-value="visible"
    title="角色关系管理"
    size="680px"
    @update:model-value="(v) => emit('update:visible', v)"
  >
    <div class="rel-drawer">
      <div class="rel-drawer-ops">
        <el-button type="primary" size="small" @click="emit('create')">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;新增关系
        </el-button>
        <span class="rel-drawer-hint">好感随互动自动增减 · 支持手动编辑与 AI 精修</span>
      </div>
      <el-table :data="rows" size="small" max-height="60vh" empty-text="暂无关系数据（可用「AI 识别关系」）">
        <el-table-column label="从" min-width="90" show-overflow-tooltip>
          <template #default="{ row }">{{ row.fromName || '—' }}</template>
        </el-table-column>
        <el-table-column label="关系" width="132">
          <template #default="{ row }">
            <span class="rel-type" :style="{ color: colorForType(row.relationType) }">{{ row.relationType || '未知' }}</span>
            <div class="rel-state">{{ relStateText(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="到" min-width="90" show-overflow-tooltip>
          <template #default="{ row }">{{ row.toName || '—' }}</template>
        </el-table-column>
        <el-table-column label="好感" width="64" align="center">
          <template #default="{ row }">
            <span class="rel-aff" :class="affinityTone(row.affinity)">{{ formatAffinity(row.affinity) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="信任" width="56" align="center">
          <template #default="{ row }">{{ row.trust ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="最近互动" width="84" align="center">
          <template #default="{ row }">{{ freshnessText(row.lastInteractionAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="172" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="emit('edit', row)">编辑</el-button>
            <el-button link type="warning" size="small" :loading="refiningId === row.id" @click="emit('refine', row)">AI精修</el-button>
            <el-button link type="danger" size="small" @click="emit('remove', row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </el-drawer>
</template>

<script setup>
/**
 * 关系管理抽屉：表格 + 行内操作，纯展示。
 *
 * <p>状态（是否打开、精修中的行、数据源）全由工作台持有；本组件只把「编辑/精修/删除/新增」
 * 上抛，真正的关系写入与刷新仍在 composable 里，保持单一数据源。</p>
 */
import { colorForType, relStateLabel } from '../topology/lib/relationPalette.js'
import { formatAffinity, affinityTone, freshnessText } from '../topology/lib/relationFormat.js'

defineProps({
  /** 是否打开（v-model:visible） */
  visible: { type: Boolean, default: false },
  /** 原始关系行（后端关系表原样） */
  rows: { type: Array, default: () => [] },
  /** AI 精修中的关系 id */
  refiningId: { type: [Number, String], default: null }
})

const emit = defineEmits(['update:visible', 'create', 'edit', 'refine', 'remove'])

/** 关系状态文案（抽屉「关系」列） */
function relStateText(row) {
  if (row.affinity == null && row.trust == null) return '未演化'
  return relStateLabel(row.relationState, row.relationStateLabel)
}
</script>

<style scoped>
/* 关系管理抽屉 */
.rel-drawer { display: flex; flex-direction: column; gap: 10px; }
.rel-drawer-ops { display: flex; align-items: center; gap: 10px; flex-shrink: 0; }
.rel-drawer-hint { font-size: 0.72rem; color: var(--text-tertiary); }
.rel-type { font-weight: 600; font-size: 0.8rem; }
.rel-state { font-size: 0.68rem; color: var(--text-tertiary); margin-top: 1px; }
.rel-aff { font-weight: 600; font-size: 0.78rem; }
.rel-aff.pos { color: #10b981; }
.rel-aff.neg { color: #ef4444; }
</style>
