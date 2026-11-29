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

  CrowdFieldDictDialog：标准字段数据（字段字典）管理弹窗（features/crowd/components）。
  纯提取自 CrowdView.vue 的「字段字典管理对话框（AI 一次性拟定 → 预览确认 → 整体保存；手动增删）」：
  提示文案、字段树分组、placeholder、空态与按钮文案逐字保留。
  行/主次字段是本组件的编辑态；AI 拟定与保存由父级请求，父级通过 seed（每次新对象）灌初始快照，
  「AI 生成」「保存」只发事件，因此弹窗内零请求。
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="mode === 'preview' ? 'AI 拟定字段字典 · 预览确认' : '标准字段数据（字段字典）管理'"
    width="820px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <el-alert type="info" :closable="false" show-icon class="cat-tip">
      标准字段数据由 AI 依据世界观一次性拟定（种族含次级种族 / 归属 / 职业，每条含出处、禁止编造），
      供居民生成时选取；同时选出主/次分类字段（一主一次，供人群分组与调度）。
    </el-alert>
    <el-alert v-if="mode === 'preview'" type="warning" :closable="false" show-icon class="cat-tip">
      以下为 AI 拟定预览，请核对出处与主/次分类字段；「确认并保存」将<strong>整体替换</strong>当前字段字典。
    </el-alert>
    <div class="cat-ops">
      <el-button type="primary" :loading="generating" @click="emit('generate')">
        <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;{{ mode === 'preview' ? '重新生成' : 'AI 拟定 / 重新生成' }}
      </el-button>
      <el-button :loading="saving" @click="submitSave">
        <el-icon><HIcon name="FolderOpened" /></el-icon>&nbsp;{{ mode === 'preview' ? '确认并保存' : '保存当前' }}
      </el-button>
      <span class="muted">当前 {{ fieldDictTotal }} 条</span>
    </div>
    <div class="classify-row">
      <span class="classify-label">主分类字段</span>
      <el-select v-model="primaryField" style="width: 150px">
        <el-option v-for="o in CLASSIFY_FIELD_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <span class="classify-label">次分类字段</span>
      <el-select v-model="secondaryField" style="width: 150px">
        <el-option v-for="o in CLASSIFY_FIELD_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
    </div>
    <!-- 字段树：种族（含次级种族）/ 归属 / 职业 -->
    <div class="dict-group" v-for="grp in DICT_GROUPS" :key="grp.field">
      <div class="dict-group-title">
        {{ grp.title }}
        <span class="muted dict-count">{{ rows[grp.field].length }} 条</span>
        <el-button size="small" text type="primary" @click="addDictRow(grp.field)">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;新增
        </el-button>
      </div>
      <div class="dict-table">
        <div v-for="row in rows[grp.field]" :key="row._key" class="dict-row">
          <el-input
            v-model="row.level1"
            size="small"
            maxlength="50"
            :placeholder="
              grp.field === 'race'
                ? '种族大类（如 人族）'
                : grp.field === 'affiliation'
                  ? '归属名（如 会馆）'
                  : '职业名（如 渔夫）'
            "
            style="width: 180px"
          />
          <el-input
            v-if="grp.field === 'race'"
            v-model="row.level2"
            size="small"
            maxlength="50"
            placeholder="次级种族（如 汉族/猫妖）"
            style="width: 170px"
          />
          <el-input
            v-model="row.source"
            size="small"
            maxlength="1000"
            placeholder="出处（引用世界观具体字段/段落）"
            style="flex: 1"
          />
          <el-button size="small" text type="danger" @click="removeDictRow(grp.field, row)">
            <el-icon><HIcon name="Delete" /></el-icon>
          </el-button>
        </div>
        <EmptyState v-if="!rows[grp.field].length" size="inline" title="这一组还没有词条——可「新增」或让 AI 拟定" />
      </div>
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 字段字典管理弹窗。
 * <p>props：modelValue（可见性）、seed（父级给的初始快照 { mode, rows, primaryField, secondaryField }，每次新对象）、
 * generating/saving（父级请求态）；emits：update:modelValue（关闭）、generate（AI 拟定）、save（校验后的整体保存 payload）。</p>
 * <p>主/次分类字段的缺省与去重口径跟着「当前选择」走，所以放在本组件 applySeed；管理态快照已由父级补齐，原样采用。</p>
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import EmptyState from '@/shared/components/EmptyState.vue'
import { CLASSIFY_FIELD_OPTIONS, DICT_GROUPS } from '../crowdMeta'

const props = defineProps({
  /** 弹窗可见性（v-model） */
  modelValue: { type: Boolean, default: false },
  /** 初始快照：{ mode: 'manage'|'preview', rows, primaryField, secondaryField }；每次打开/AI 拟定都是新对象 */
  seed: { type: Object, default: null },
  /** AI 拟定中（父级请求态） */
  generating: { type: Boolean, default: false },
  /** 保存中（父级请求态） */
  saving: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'generate', 'save'])

/** manage=当前已保存；preview=AI 拟定预览待确认 */
const mode = ref('manage')
const primaryField = ref('')
const secondaryField = ref('')
const rows = ref({ race: [], affiliation: [], occupation: [] })

/** 字段字典总条数。 */
const fieldDictTotal = computed(() => DICT_GROUPS.reduce((n, g) => n + rows.value[g.field].length, 0))

/** seed 变化（打开 / AI 拟定完成）时重置编辑态。 */
watch(
  () => [props.modelValue, props.seed],
  () => {
    if (props.modelValue && props.seed) applySeed(props.seed)
  }
)

/** 应用父级快照（行做浅拷贝，避免编辑动作改到父级对象）。 */
function applySeed(seed) {
  mode.value = seed.mode || 'manage'
  rows.value = {
    race: cloneRows(seed.rows?.race),
    affiliation: cloneRows(seed.rows?.affiliation),
    occupation: cloneRows(seed.rows?.occupation)
  }
  if (mode.value === 'preview') {
    // AI 预览：AI 未给出的字段回落到当前选择，再保证主/次分类字段不同（与拆分前逐字一致）
    primaryField.value = seed.primaryField || primaryField.value || 'race'
    secondaryField.value = seed.secondaryField || secondaryField.value || 'affiliation'
    if (primaryField.value === secondaryField.value) {
      secondaryField.value = CLASSIFY_FIELD_OPTIONS.find((o) => o.value !== primaryField.value)?.value || 'affiliation'
    }
  } else {
    // 管理态：父级已按 runtime 补齐默认值，原样采用（拆分前此处不做去重）
    primaryField.value = seed.primaryField || 'race'
    secondaryField.value = seed.secondaryField || 'affiliation'
  }
}

/** 行列表浅拷贝。 */
function cloneRows(list) {
  return (list || []).map((r) => ({ ...r }))
}

/** 新增一行（field 由分组决定）。 */
function addDictRow(field) {
  rows.value[field].push({
    _key: `new-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    field,
    level1: '',
    level2: '',
    source: ''
  })
}

/** 删除一行。 */
function removeDictRow(field, row) {
  rows.value[field] = rows.value[field].filter((r) => r._key !== row._key)
}

/** 校验并 emit 保存 payload（校验口径与提示文案与拆分前 saveFieldDictAll 一致）。 */
function submitSave() {
  const primary = primaryField.value
  const secondary = secondaryField.value
  if (!primary || !secondary) {
    ElMessage.warning('请选择主/次分类字段（从 种族/归属/职业 中各选一个）')
    return
  }
  if (primary === secondary) {
    ElMessage.warning('主分类字段与次分类字段不能相同')
    return
  }
  const fields = { race: [], affiliation: [], occupation: [] }
  for (const grp of DICT_GROUPS) {
    for (const row of rows.value[grp.field]) {
      const level1 = String(row.level1 || '').trim()
      if (!level1) continue
      fields[grp.field].push({
        field: grp.field,
        level1,
        level2: grp.field === 'race' ? String(row.level2 || '').trim() || null : null,
        source: String(row.source || '').trim() || undefined
      })
    }
  }
  if (!fields.race.length || !fields.affiliation.length) {
    ElMessage.warning('至少需要种族（含次级种族）与归属各一条标准值')
    return
  }
  emit('save', { primaryField: primary, secondaryField: secondary, fields })
}
</script>

<style scoped>
.cat-tip {
  margin-bottom: 12px;
}
.cat-ops {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.muted {
  color: var(--text-secondary);
  font-size: 0.8rem;
}
.classify-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.classify-label {
  color: var(--text-secondary);
  font-size: 0.82rem;
}
.dict-group {
  margin-bottom: 14px;
}
.dict-group-title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-weight: 600;
  margin-bottom: 6px;
}
.dict-count {
  font-weight: 400;
}
.dict-table {
  border: 1px solid var(--border-l1);
  border-radius: 8px;
  padding: 8px;
}
.dict-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.dict-row:last-child {
  margin-bottom: 0;
}
</style>
