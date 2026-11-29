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
  <div v-loading="loading" class="wg-pane">
    <div class="wg-toolbar tech-card">
      <el-select v-model="characterModel" size="small" clearable filterable placeholder="只看某角色的关系" class="wg-select is-inline" @change="reloadRelations">
        <el-option v-for="c in allCharacters" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-select v-model="limitModel" size="small" class="wg-select is-narrow">
        <el-option :value="100" label="前 100 条" />
        <el-option :value="300" label="前 300 条" />
        <el-option :value="0" label="全部" />
      </el-select>
      <span class="wg-dim">共 {{ relationsCount }} 条关系边（from → to，显示 {{ relationRows.length }} 条）</span>
    </div>
    <el-table v-if="relationRows.length" :data="relationRows" size="small" class="wg-table is-page">
      <el-table-column label="起点" min-width="120">
        <template #default="{ row }">
          {{ row.fromName }}<span class="wg-dim"> · {{ row.fromRef }}</span>
          <el-tag v-if="isPlayerRef(row.fromRef)" size="small" type="success" effect="light" class="wg-player-tag">玩家</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="" width="46" align="center">
        <template #default>→</template>
      </el-table-column>
      <el-table-column label="终点" min-width="120">
        <template #default="{ row }">
          {{ row.toName }}<span class="wg-dim"> · {{ row.toRef }}</span>
          <el-tag v-if="isPlayerRef(row.toRef)" size="small" type="success" effect="light" class="wg-player-tag">玩家</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="relationType" label="关系" width="120" />
      <el-table-column prop="affinity" label="好感" width="90" sortable />
      <el-table-column prop="trust" label="信任" width="90" sortable />
      <el-table-column prop="relationState" label="状态" width="120" show-overflow-tooltip />
      <el-table-column prop="description" label="说明" min-width="200" show-overflow-tooltip />
    </el-table>
    <div v-else class="wg-empty">无关系数据</div>
  </div>
</template>

<script setup>
/**
 * 世界图谱 · 关系切面（角色过滤 + 关系边表格）。
 *
 * <p>R6-A4 纯提取：工具栏、表格列定义、class 名与文案与拆分前逐字一致；关系边总数与
 * 实际渲染行（关系条数上限截断后）都由页面 composable 派生，本组件不再自算。</p>
 */
import { computed } from 'vue'

const props = defineProps({
  /** 全部角色（只过滤下拉） */
  allCharacters: { type: Array, default: () => [] },
  /** 关系边总数 */
  relationsCount: { type: Number, default: 0 },
  /** 实际渲染的关系行（已按条数上限截断） */
  relationRows: { type: Array, default: () => [] },
  /** 关系加载态 */
  loading: { type: Boolean, default: false },
  /** 只看某角色的关系（v-model:relation-character-id） */
  relationCharacterId: { type: [Number, String], default: null },
  /** 关系表显示条数上限，0 = 全部（v-model:relation-limit） */
  relationLimit: { type: Number, default: 100 },
  /** 玩家 ref 判定（关系表高亮用） */
  isPlayerRef: { type: Function, required: true }
})

const emit = defineEmits(['update:relationCharacterId', 'update:relationLimit', 'reload-relations'])

/** 角色过滤（读写页面状态，不复制一份本地 ref） */
const characterModel = computed({
  get: () => props.relationCharacterId,
  set: (v) => emit('update:relationCharacterId', v)
})
/** 显示条数上限 */
const limitModel = computed({
  get: () => props.relationLimit,
  set: (v) => emit('update:relationLimit', v)
})

/** 角色过滤变化 → 重新取关系列表（与原来的 @change 同一时机） */
function reloadRelations() {
  emit('reload-relations')
}
</script>

<style scoped>
.wg-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}

/* ===== 工具栏 ===== */
.wg-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  flex-wrap: wrap;
}
.wg-select {
  width: 100%;
}
.wg-select.is-inline {
  width: 200px;
}
.wg-select.is-narrow {
  width: 140px;
}

/* ===== 关系表 ===== */
.wg-table {
  width: 100%;
}
.wg-table.is-page {
  background: var(--bg-layer-1);
  border-radius: 10px;
  padding: 4px;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: 12px;
}
.wg-player-tag {
  margin-left: 6px;
}
.wg-empty {
  padding: 22px 0;
  text-align: center;
  color: var(--text-secondary);
  font-size: 13px;
}
</style>
