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

  CrowdAiGenerateDialog：AI 批量生成居民弹窗 + 生成结果预览确认弹窗（features/crowd/components）。
  纯提取自 CrowdView.vue 的「AI 生成居民对话框（SSE 进度）」与「生成结果预览确认对话框」：
  两段弹窗在原模板中相邻，这里成对搬走以保持节点顺序；标题/宽度/关闭策略/文案逐字保留。
  SSE 在父级 composable（useCrowdGeneration），本组件只渲染进度、发 start/confirm 事件；
  预览表的勾选是本组件的局部状态。
-->
<template>
  <el-dialog
    :model-value="modelValue"
    title="AI 生成居民"
    width="560px"
    :close-on-click-modal="false"
    :close-on-press-escape="!running"
    :show-close="!running"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <template v-if="!running">
      <el-alert v-if="!hasFieldDict" type="warning" :closable="false" show-icon class="gen-tip">
        当前项目还没有保存的标准字段数据（字段字典），请先到「字段字典」中「AI 拟定」并确认保存，再生成居民。
      </el-alert>
      <el-form label-width="90px">
        <el-form-item label="生成数量">
          <el-input-number v-model="countModel" :min="1" :max="500" style="width: 160px" />
          <span class="muted form-hint">1~500 人，AI 分批生成（每批 30）</span>
        </el-form-item>
      </el-form>
      <div class="gen-note muted">
        生成结果仅作预览，确认后才会入库；AI
        严格从字段字典与地点表中选取种族/次级种族/归属/职业/所在地，符合世界观、避免 OOC。
      </div>
    </template>
    <template v-else>
      <div class="gen-progress">
        <el-progress :percentage="percent" :stroke-width="10" />
        <div class="gen-status">
          已生成 <b>{{ generated }}</b> / {{ total }} 名居民{{ failedBatches ? `（失败批次 ${failedBatches}）` : '' }}
        </div>
      </div>
      <div class="gen-list">
        <div v-for="(item, i) in genItems" :key="i" class="gen-item">
          <span class="gen-name">{{ item.name }}</span>
          <span class="muted"
            >{{ item.race }}<template v-if="item.subRace">·{{ item.subRace }}</template> · {{ item.occupation }} ·
            {{ item.affiliation }}</span
          >
        </div>
        <div v-if="!genItems.length" class="muted">AI 生成中…</div>
      </div>
    </template>
    <template #footer>
      <template v-if="!running">
        <el-button @click="emit('update:modelValue', false)">取消</el-button>
        <el-button type="primary" :disabled="!hasFieldDict" :loading="generating" @click="emit('start')"
          >开始生成</el-button
        >
      </template>
      <template v-else>
        <el-button disabled>生成中，请稍候…</el-button>
      </template>
    </template>
  </el-dialog>

  <!-- 生成结果预览确认对话框 -->
  <el-dialog
    :model-value="previewVisible"
    title="生成结果预览 · 确认入库"
    width="780px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:previewVisible', v)"
  >
    <el-alert type="success" :closable="false" show-icon class="gen-tip">
      已生成 {{ previewItems.length }} 名居民{{
        previewFailedBatches ? `（${previewFailedBatches} 批失败，可再次生成补齐）` : ''
      }}，勾选后确认入库。
    </el-alert>
    <div class="preview-ops">
      <span class="muted">已选 {{ selected.length }}/{{ previewItems.length }}（表头复选框可全选）</span>
    </div>
    <el-table :data="previewItems" size="small" max-height="400" @selection-change="onPreviewSelection">
      <el-table-column type="selection" width="40" />
      <el-table-column prop="name" label="名称" width="120" show-overflow-tooltip />
      <el-table-column prop="race" label="种族" width="90" show-overflow-tooltip />
      <el-table-column prop="subRace" label="次级种族" width="100" show-overflow-tooltip />
      <el-table-column prop="occupation" label="职业" width="110" show-overflow-tooltip />
      <el-table-column prop="affiliation" label="归属" width="140" show-overflow-tooltip />
      <el-table-column prop="location" label="所在地" width="140" show-overflow-tooltip />
      <el-table-column prop="detail" label="角色详情" min-width="180" show-overflow-tooltip />
    </el-table>
    <template #footer>
      <el-button @click="emit('update:previewVisible', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!selected.length" @click="emit('confirm', selected)"
        >确认入库（{{ selected.length }}）</el-button
      >
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * AI 生成居民 + 结果预览确认弹窗。
 * <p>props：modelValue（生成弹窗可见性）、count（生成数量，v-model:count）、running/generating（SSE 态）、
 * total/generated/failedBatches/genItems（流式进度）、hasFieldDict（前置校验）、previewVisible/previewItems/
 * previewFailedBatches/saving（预览确认弹窗）；emits：update:modelValue、update:count、update:previewVisible、
 * start（开始生成）、confirm（勾选行）。</p>
 * <p>进度百分比与预览勾选是本组件的展示/局部状态，故不上提父级。</p>
 */
import { computed, ref, watch } from 'vue'

const props = defineProps({
  /** 生成弹窗可见性（v-model） */
  modelValue: { type: Boolean, default: false },
  /** 生成数量（v-model:count） */
  count: { type: Number, default: 30 },
  /** SSE 进行中（决定进度视图与关闭策略） */
  running: { type: Boolean, default: false },
  /** 开始生成按钮 loading */
  generating: { type: Boolean, default: false },
  /** 本次目标总数（onStart 校准） */
  total: { type: Number, default: 0 },
  /** 已生成人数 */
  generated: { type: Number, default: 0 },
  /** 失败批次 */
  failedBatches: { type: Number, default: 0 },
  /** 流式已生成条目（进度列表） */
  genItems: { type: Array, default: () => [] },
  /** 已保存字段字典是否存在（前置校验） */
  hasFieldDict: { type: Boolean, default: false },
  /** 预览确认弹窗可见性 */
  previewVisible: { type: Boolean, default: false },
  /** 预览确认条目（表格数据） */
  previewItems: { type: Array, default: () => [] },
  /** 预览确认的失败批次数 */
  previewFailedBatches: { type: Number, default: 0 },
  /** 入库中 */
  saving: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'update:count', 'update:previewVisible', 'start', 'confirm'])

/** 生成数量：读写代理（父级 gen.count）。 */
const countModel = computed({
  get: () => props.count,
  set: (v) => emit('update:count', v)
})

/** 预览表当前勾选行。 */
const selected = ref([])

/** 生成进度百分比。 */
const percent = computed(() => {
  if (!props.total) return 0
  return Math.min(100, Math.round((props.generated / props.total) * 100))
})

/** 预览表勾选变化。 */
function onPreviewSelection(sel) {
  selected.value = sel
}

/** 预览弹窗每次打开时清空勾选（拆分前在 onDone 里 selected = []）。 */
watch(
  () => props.previewVisible,
  (v) => {
    if (v) selected.value = []
  }
)
</script>

<style scoped>
.gen-tip {
  margin-bottom: 12px;
}
.muted {
  color: var(--text-secondary);
  font-size: 0.8rem;
}
.form-hint {
  margin-left: 8px;
  font-size: 0.78rem;
}
.gen-note {
  margin-top: 6px;
}
.gen-progress {
  margin-bottom: 10px;
}
.gen-status {
  margin-top: 6px;
  font-size: 0.85rem;
}
.gen-list {
  max-height: 280px;
  overflow: auto;
  border: 1px solid var(--border-l1);
  border-radius: 8px;
  padding: 8px 12px;
}
.gen-item {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.gen-item:last-child {
  border-bottom: none;
}
.gen-name {
  font-weight: 600;
}
.preview-ops {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
</style>
