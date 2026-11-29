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

  ModelEditDialog：模型新增/编辑弹窗（features/settings/components）。
  纯提取自 ModelApiSettings 的同名弹窗：名称、类别、上下文容量、默认、启用、备注。
  表单值与弹窗可见性由页面/composable 持有（本组件只读 props、改动走 update-field 上报）；
  表单校验规则留在本组件内，校验通过后 emit('save')，保存请求由 composable 发出。
-->
<template>
  <el-dialog
    v-model="visibleModel"
    :title="form.id ? '编辑模型' : '添加模型'"
    width="900px"
    align-center
    append-to-body
    class="h-dialog h-dialog-fit"
    :close-on-click-modal="false"
  >
    <el-form ref="modelFormRef" :model="form" :rules="modelRules" label-width="96px">
      <el-form-item label="模型名" prop="name">
        <div class="model-name-row">
          <el-select
            :model-value="form.name"
            filterable
            allow-create
            default-first-option
            placeholder="选择接口返回的模型，或直接输入模型名"
            class="model-name-select"
            @update:model-value="(value) => emit('update-field', 'name', value)"
          >
            <el-option v-for="m in nameOptions" :key="m" :label="m" :value="m" />
          </el-select>
          <el-button :loading="fetching" @click="emit('fetch-models')">
            <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;获取列表
          </el-button>
        </div>
        <div class="form-hint muted">「获取列表」读取该供应商接口的 /models；也可以手动输入接口未列出的模型名。</div>
      </el-form-item>
      <el-form-item label="类别" prop="role">
        <el-radio-group :model-value="form.role" @update:model-value="(value) => emit('update-field', 'role', value)">
          <el-radio v-for="r in roleOrder" :key="r" :value="r">{{ ROLE_META[r].label }}</el-radio>
        </el-radio-group>
        <div class="form-hint muted">{{ roleMeta(form.role).hint }}</div>
      </el-form-item>
      <el-form-item label="上下文容量">
        <div class="ctx-row">
          <el-input
            :model-value="form.contextWindow"
            placeholder="如 128K / 1M"
            maxlength="12"
            @update:model-value="(value) => emit('update-field', 'contextWindow', value)"
          />
          <span class="ctx-unit muted">tokens</span>
        </div>
        <div class="form-hint muted">
          留空表示未知。仅展示与记录，不参与运行时上下文裁剪——输入预算仍由各场景的 inject / budget 配置决定。
        </div>
      </el-form-item>
      <el-form-item label="默认模型">
        <div class="switch-row">
          <el-switch
            :model-value="form.isDefault"
            @update:model-value="(value) => emit('update-field', 'isDefault', value)"
          />
          <span class="muted">设为该类别下的默认模型</span>
        </div>
        <div class="form-hint muted">同类别只能有一个默认；不设则自动用第一个启用的。</div>
      </el-form-item>
      <el-form-item label="启用">
        <div class="switch-row">
          <el-switch
            :model-value="form.enabled"
            @update:model-value="(value) => emit('update-field', 'enabled', value)"
          />
          <span class="muted">参与运行时选择</span>
        </div>
        <div class="form-hint muted">停用后配置保留，但不会被运行时选中。</div>
      </el-form-item>
      <el-form-item label="备注">
        <el-input
          :model-value="form.remark"
          placeholder="如：主力对话 / 便宜快速（选填）"
          maxlength="255"
          @update:model-value="(value) => emit('update-field', 'remark', value)"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visibleModel = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 模型新增 / 编辑弹窗。
 *
 * <p>表单值 `form` 与可见性 `visible` 都由页面（useModelEditDialog）持有：本组件只读，
 * 字段改动通过 `update-field` 上报，因此不会出现两份表单状态；`el-form` 的校验规则留在这里。</p>
 */
import { computed, ref } from 'vue'
import { ROLE_META, roleOrder, roleMeta } from '../modelApiMeta'

const props = defineProps({
  /** 是否显示（v-model:visible） */
  visible: { type: Boolean, default: false },
  /** 表单值（页面持有；本组件只读） */
  form: { type: Object, required: true },
  /** 保存中 */
  saving: { type: Boolean, default: false },
  /** 弹窗内「获取列表」进行中 */
  fetching: { type: Boolean, default: false },
  /** 「获取列表」拿到的候选模型名（已排除该供应商下已有的模型） */
  nameOptions: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:visible', 'update-field', 'fetch-models', 'save'])

/** el-dialog 的 v-model：可见性归页面，这里只做桥接（不改 prop） */
const visibleModel = computed({
  get: () => props.visible,
  set: (value) => emit('update:visible', value)
})

const modelFormRef = ref(null)

const modelRules = {
  name: [{ required: true, message: '请选择或输入模型名', trigger: 'change' }],
  role: [{ required: true, message: '请选择类别', trigger: 'change' }]
}

/** 保存前先过表单校验；通过后交给页面/composable 落库（本组件不发请求） */
async function handleSave() {
  await modelFormRef.value.validate()
  emit('save')
}
</script>

<style scoped>
/* ===== 弹窗内小件 ===== */
.model-name-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
.model-name-select {
  flex: 1;
  min-width: 0;
}
.ctx-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}
.ctx-row :deep(.el-input) {
  width: 220px;
  flex-shrink: 0;
}
.ctx-unit {
  flex-shrink: 0;
}
.switch-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
/* 表单说明必须独占一行：.el-form-item__content 是 flex 容器，行内 hint 会挤在控件右侧，
   实测「决策模型」radio 与类别说明、上下文输入与其说明会重叠成一条。 */
.form-hint {
  flex: 1 0 100%;
  width: 100%;
  margin-top: 4px;
  line-height: 1.6;
}
.muted {
  color: var(--text-placeholder);
  font-size: var(--density-font-sm, 0.82rem);
}
</style>
