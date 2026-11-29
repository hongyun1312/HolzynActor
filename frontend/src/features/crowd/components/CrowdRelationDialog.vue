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

  CrowdRelationDialog：单个普通 NPC 关系管理弹窗 + 为全部普通 NPC 生成关系的预览确认弹窗
  （features/crowd/components）。两段弹窗在原模板中相邻，成对搬走以保持节点顺序；
  标题/宽度/提示文案/表格列/按钮文案逐字保留。
  纯展示与局部编辑：现有关系、AI 结果预览都由父级给；草稿数组 drafts 由父级持有、本组件就地编辑行内
  字段（勾选/角色 A/B/类型/描述），增删走 add-draft/remove-draft、保存走 save，均不发请求。
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="`关系管理 · ${crowdName}`"
    width="760px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <el-alert type="info" :closable="false" show-icon class="cat-tip">
      关系写入 actor_character_relation（与角色拓扑共用）：可关联特殊 NPC / 普通 NPC / 未出现 NPC（按名幽灵）。
      入库方式可选「追加」或「重建」（重建将清空该普通 NPC 的相关关系后写入）。
    </el-alert>
    <div class="rel-ops">
      <el-button size="small" type="primary" :loading="generating" @click="emit('generate')">
        <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;AI 生成该 NPC 的关系
      </el-button>
      <el-button size="small" @click="emit('add-draft')">
        <el-icon><HIcon name="Plus" /></el-icon>&nbsp;手动新增关系
      </el-button>
      <el-radio-group v-model="modeModel" size="small">
        <el-radio-button value="supplement">追加</el-radio-button>
        <el-radio-button value="rebuild">重建</el-radio-button>
      </el-radio-group>
    </div>

    <div class="rel-sec-title">现有关系（{{ existing.length }}）</div>
    <div v-if="existing.length" class="rel-existing">
      <div v-for="(r, i) in existing" :key="i" class="rel-existing-row">
        <el-tag size="small" effect="plain" type="primary">{{ r.type }}</el-tag>
        <span class="rel-text">{{ r.from }} ↔ {{ r.to }}</span>
        <span class="muted rel-desc">{{ r.description || '' }}</span>
      </div>
    </div>
    <div v-else class="muted rel-empty">该普通 NPC 暂无关系（可「AI 生成」或「手动新增」）。</div>

    <div class="rel-sec-title">待保存草稿（{{ drafts.length }}）</div>
    <div v-if="drafts.length" class="rel-drafts">
      <div v-for="d in drafts" :key="d._key" class="rel-draft-row">
        <el-checkbox v-model="d.checked" />
        <el-input v-model="d.from" size="small" placeholder="角色 A（可空=本 NPC）" style="width: 130px" />
        <el-input v-model="d.to" size="small" placeholder="角色 B" style="width: 130px" />
        <el-input v-model="d.relationType" size="small" placeholder="关系类型" style="width: 110px" />
        <el-input v-model="d.description" size="small" placeholder="描述" style="flex: 1" />
        <el-button size="small" text type="danger" @click="emit('remove-draft', d._key)">
          <el-icon><HIcon name="Delete" /></el-icon>
        </el-button>
      </div>
    </div>
    <div v-else class="muted rel-empty">暂无草稿，点击「AI 生成该 NPC 的关系」或「手动新增关系」。</div>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
      <el-button type="primary" :loading="saving" :disabled="!drafts.length" @click="emit('save')"
        >保存关系（{{ checkedCount }}）</el-button
      >
    </template>
  </el-dialog>

  <!-- 为全部普通 NPC 生成关系 · 预览确认对话框（scope=project） -->
  <el-dialog
    :model-value="allVisible"
    title="AI 生成全部普通 NPC 关系 · 预览确认"
    width="760px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:allVisible', v)"
  >
    <el-alert type="warning" :closable="false" show-icon class="cat-tip">
      以下关系由 AI 依据世界观 + 全项目名单拟定（覆盖特殊 NPC / 普通 NPC / 幽灵），勾选后确认入库； 保存方式：{{
        allMode === 'rebuild' ? '重建（清空项目关系后写入）' : '追加（保留已有关系）'
      }}。
    </el-alert>
    <div class="preview-ops">
      <span class="muted">已选 {{ allSelected.length }}/{{ allItems.length }}（表头复选框可全选）</span>
    </div>
    <el-table :data="allItems" size="small" max-height="400" @selection-change="onAllSelection">
      <el-table-column type="selection" width="40" />
      <el-table-column prop="from" label="角色 A" width="140" show-overflow-tooltip />
      <el-table-column prop="to" label="角色 B" width="140" show-overflow-tooltip />
      <el-table-column prop="relationType" label="关系类型" width="120" show-overflow-tooltip />
      <el-table-column prop="description" label="描述" min-width="180" show-overflow-tooltip />
    </el-table>
    <template #footer>
      <el-button @click="emit('update:allVisible', false)">取消</el-button>
      <el-button
        type="primary"
        :loading="allSaving"
        :disabled="!allSelected.length"
        @click="emit('all-confirm', allSelected)"
        >确认入库（{{ allSelected.length }}）</el-button
      >
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 关系管理弹窗（单个 NPC）+ 全项目关系预览确认弹窗。
 * <p>props：modelValue、crowdName、existing（现有关系）、drafts（父级拥有的草稿数组，就地编辑）、
 * mode（追加/重建，v-model:mode）、generating/saving；allVisible/allItems/allMode/allSaving 为全部关系预览弹窗。
 * emits：update:modelValue、update:mode、update:allVisible、generate、add-draft、remove-draft、save、all-confirm。</p>
 * <p>草稿勾选数在本地算（纯展示），全部关系预览的勾选是本地状态。</p>
 */
import { computed, ref, watch } from 'vue'

const props = defineProps({
  /** 单 NPC 关系弹窗可见性（v-model） */
  modelValue: { type: Boolean, default: false },
  /** 当前普通 NPC 名称（标题与草稿预填） */
  crowdName: { type: String, default: '' },
  /** 现有关系（父级按名从拓扑图过滤） */
  existing: { type: Array, default: () => [] },
  /** 待保存草稿（父级持有；本组件就地编辑行内字段） */
  drafts: { type: Array, default: () => [] },
  /** 入库方式：supplement=追加 / rebuild=重建（v-model:mode） */
  mode: { type: String, default: 'supplement' },
  /** AI 生成中 */
  generating: { type: Boolean, default: false },
  /** 关系保存中 */
  saving: { type: Boolean, default: false },
  /** 全部关系预览弹窗可见性 */
  allVisible: { type: Boolean, default: false },
  /** 全部关系预览条目 */
  allItems: { type: Array, default: () => [] },
  /** 全部关系预览的保存方式（supplement/rebuild） */
  allMode: { type: String, default: 'supplement' },
  /** 全部关系入库中 */
  allSaving: { type: Boolean, default: false }
})

const emit = defineEmits([
  'update:modelValue',
  'update:mode',
  'update:allVisible',
  'generate',
  'add-draft',
  'remove-draft',
  'save',
  'all-confirm'
])

/** 入库方式：读写代理（父级 relationDialog.mode）。 */
const modeModel = computed({
  get: () => props.mode,
  set: (v) => emit('update:mode', v)
})

/** 草稿勾选数（关系保存按钮计数）。 */
const checkedCount = computed(() => props.drafts.filter((d) => d.checked).length)

/** 全部关系预览的勾选行（局部状态，切换弹窗时清空）。 */
const allSelected = ref([])

/** 全部关系预览勾选变化。 */
function onAllSelection(sel) {
  allSelected.value = sel
}

/** 预览弹窗每次打开时清空勾选（拆分前在 openAllRelations 里 selected = []）。 */
watch(
  () => props.allVisible,
  (v) => {
    if (v) allSelected.value = []
  }
)
</script>

<style scoped>
.cat-tip {
  margin-bottom: 12px;
}
.rel-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.rel-sec-title {
  font-weight: 600;
  margin: 10px 0 6px;
}
.rel-existing {
  max-height: 200px;
  overflow: auto;
  border: 1px solid var(--border-l1);
  border-radius: 8px;
  padding: 8px 12px;
}
.rel-existing-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.rel-existing-row:last-child {
  border-bottom: none;
}
.rel-text {
  font-size: 0.85rem;
}
.muted {
  color: var(--text-secondary);
  font-size: 0.8rem;
}
.rel-desc {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rel-empty {
  padding: 8px 0;
}
.rel-drafts {
  max-height: 260px;
  overflow: auto;
  border: 1px solid var(--border-l1);
  border-radius: 8px;
  padding: 8px 12px;
}
.rel-draft-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.rel-draft-row:last-child {
  margin-bottom: 0;
}
.preview-ops {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
</style>
