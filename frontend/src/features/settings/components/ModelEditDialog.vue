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

  Model create and edit dialog: name, role, context window, default, enabled and note.
  Extracted from the settings page with no behaviour change. The form value and the
  visibility are owned by the page composable, so this component reads them and reports
  field changes upward; validation stays here and a valid form emits `save`.
-->
<template>
  <el-dialog
    v-model="visibleModel"
    :title="form.id ? t('settings.modelApi.modelDialog.editTitle') : t('settings.modelApi.modelDialog.addTitle')"
    width="900px"
    align-center
    append-to-body
    class="h-dialog h-dialog-fit"
    :close-on-click-modal="false"
  >
    <el-form ref="modelFormRef" :model="form" :rules="modelRules" label-width="96px">
      <el-form-item :label="t('settings.modelApi.modelDialog.name')" prop="name">
        <div class="model-name-row">
          <el-select
            :model-value="form.name"
            filterable
            allow-create
            default-first-option
            :placeholder="t('settings.modelApi.modelDialog.namePlaceholder')"
            class="model-name-select"
            @update:model-value="(value) => emit('update-field', 'name', value)"
          >
            <el-option v-for="m in nameOptions" :key="m" :label="m" :value="m" />
          </el-select>
          <el-button :loading="fetching" @click="emit('fetch-models')">
            <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('settings.modelApi.modelDialog.fetchList') }}
          </el-button>
        </div>
        <div class="form-hint muted">{{ t('settings.modelApi.modelDialog.nameHint') }}</div>
      </el-form-item>
      <el-form-item :label="t('settings.modelApi.modelDialog.role')" prop="role">
        <el-radio-group :model-value="form.role" @update:model-value="(value) => emit('update-field', 'role', value)">
          <el-radio v-for="r in roleOrder" :key="r" :value="r">{{ roleLabel(r) }}</el-radio>
        </el-radio-group>
        <div class="form-hint muted">{{ roleHint(form.role) }}</div>
      </el-form-item>
      <el-form-item :label="t('settings.modelApi.modelDialog.ctx')">
        <div class="ctx-row">
          <el-input
            :model-value="form.contextWindow"
            :placeholder="t('settings.modelApi.modelDialog.ctxPlaceholder')"
            maxlength="12"
            @update:model-value="(value) => emit('update-field', 'contextWindow', value)"
          />
          <span class="ctx-unit muted">tokens</span>
        </div>
        <div class="form-hint muted">{{ t('settings.modelApi.modelDialog.ctxHint') }}</div>
      </el-form-item>
      <el-form-item :label="t('settings.modelApi.modelDialog.defaultLabel')">
        <div class="switch-row">
          <el-switch
            :model-value="form.isDefault"
            @update:model-value="(value) => emit('update-field', 'isDefault', value)"
          />
          <span class="muted">{{ t('settings.modelApi.modelDialog.defaultHint') }}</span>
        </div>
        <div class="form-hint muted">{{ t('settings.modelApi.modelDialog.defaultNote') }}</div>
      </el-form-item>
      <el-form-item :label="t('settings.modelApi.modelDialog.enabled')">
        <div class="switch-row">
          <el-switch
            :model-value="form.enabled"
            @update:model-value="(value) => emit('update-field', 'enabled', value)"
          />
          <span class="muted">{{ t('settings.modelApi.modelDialog.enabledHint') }}</span>
        </div>
        <div class="form-hint muted">{{ t('settings.modelApi.modelDialog.enabledNote') }}</div>
      </el-form-item>
      <el-form-item :label="t('settings.modelApi.modelDialog.remark')">
        <el-input
          :model-value="form.remark"
          :placeholder="t('settings.modelApi.modelDialog.remarkPlaceholder')"
          maxlength="255"
          @update:model-value="(value) => emit('update-field', 'remark', value)"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visibleModel = false">{{ t('common.action.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" @click="handleSave">{{ t('common.action.save') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Model create and edit dialog.
 *
 * The form value and the visibility are owned by the page through useModelEditDialog, so
 * this component never holds a second copy of the form state. Field changes are emitted
 * as `update-field` and the el-form rules stay local.
 */
import { computed, ref } from 'vue'
import { t } from '@/i18n'
import { roleOrder, roleLabel, roleHint } from '../modelApiMeta'

const props = defineProps({
  /** Visibility, bound with v-model:visible */
  visible: { type: Boolean, default: false },
  /** Form value owned by the page and read only here */
  form: { type: Object, required: true },
  /** Save in flight */
  saving: { type: Boolean, default: false },
  /** Fetch list in flight inside the dialog */
  fetching: { type: Boolean, default: false },
  /** Candidate model names from the endpoint, excluding models this provider already has */
  nameOptions: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:visible', 'update-field', 'fetch-models', 'save'])

/** el-dialog v-model bridge; visibility stays owned by the page */
const visibleModel = computed({
  get: () => props.visible,
  set: (value) => emit('update:visible', value)
})

const modelFormRef = ref(null)

const modelRules = computed(() => ({
  name: [{ required: true, message: t('settings.modelApi.modelDialog.nameRequired'), trigger: 'change' }],
  role: [{ required: true, message: t('settings.modelApi.modelDialog.roleRequired'), trigger: 'change' }]
}))

/** Validate first, then let the page persist; this component issues no request */
async function handleSave() {
  await modelFormRef.value.validate()
  emit('save')
}
</script>

<style scoped>
/* Dialog internals */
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
/* A hint must take a full line: .el-form-item__content is a flex container, so an inline
   hint squeezes beside the control and overlaps the neighbouring field. */
.form-hint {
  flex: 1 0 100%;
  width: 100%;
  margin-top: 4px;
  line-height: 1.6;
}
.muted {
  color: var(--text-placeholder);
  font-size: var(--fs-body);
}
</style>
