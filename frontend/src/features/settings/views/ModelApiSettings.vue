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
  <div class="model-api-view" :class="{ embedded, compact }">
    <!-- Embedded in a settings dialog or used as a sub page, the title area is hidden
         because the dialog title or page header owns it. The add action stays visible. -->
    <PageHeader
      :class="{ 'is-embedded-ops': embedded || compact }"
      :title="t('settings.modelApi.title')"
      :desc="embedded ? '' : pageDesc"
    >
      <template #actions>
        <el-button type="primary" @click="openProviderDialog()">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('settings.modelApi.addProvider') }}
        </el-button>
      </template>
    </PageHeader>

    <!-- Three roles at a glance: text, embedding and decision. One click filters in place,
         so a large provider does not need scrolling to find one kind of model. Decision
         models are not the same call as text models: they emit a probability distribution
         rather than prose, and mixing the two is the easiest way to configure the wrong one. -->
    <div class="role-bar">
      <button
        v-for="opt in roleFilterOptions"
        :key="opt.value || 'all'"
        type="button"
        class="role-chip"
        :class="[{ 'is-active': roleFilter === opt.value }, `is-${opt.value || 'all'}`]"
        :title="opt.hint"
        @click="roleFilter = roleFilter === opt.value ? '' : opt.value"
      >
        <span class="role-chip-name">{{ opt.label }}</span>
        <b class="role-chip-count">{{ opt.count }}</b>
      </button>
      <span class="role-bar-hint">{{ roleBarHint }}</span>
    </div>

    <!-- One card per provider: the head is the provider and its own models follow
         immediately, one per row. The old layout put provider navigation on the left and a
         detail table on the right, and at a 900px dialog width the action column overlapped
         the model table, so the two were replaced by a single column of cards. -->
    <div class="provider-list" v-loading="loading">
      <ModelProviderSection
        v-for="p in providers"
        :key="providerKey(p)"
        :provider="p"
        :provider-key="providerKey(p)"
        :project-mode="projectMode"
        :role-filter="roleFilter"
        :collapsed="isCollapsed(p)"
        :remote="remoteState(p)"
        :remote-rows="remoteRows(p)"
        :pending-count="remotePending(p)"
        :checked-count="remoteChecked(p)"
        :all-checked="allChecked(p)"
        :testing="testing === providerKey(p)"
        :fetching="fetching === providerKey(p)"
        :importing="importing === providerKey(p)"
        :busy-key="rowBusy"
        :drafts="ctxDrafts"
        @collapse-toggle="toggleCollapsed(p)"
        @test="handleTestProvider(p)"
        @edit="openProviderDialog(p)"
        @provider-command="(cmd) => handleProviderCommand(cmd, p)"
        @fetch="handleFetchRemote(p)"
        @close-remote="closeRemote(p)"
        @toggle-all="toggleAll(p)"
        @import="handleImport(p)"
        @add-model="openModelDialog(null, p)"
        @role-change="(m, role) => handleRoleChange(p, m, role)"
        @ctx-input="(key, text) => setCtxDraft(key, text)"
        @ctx-change="(m, text) => handleCtxChange(p, m, text)"
        @model-toggle="(m, enabled) => handleToggleModel(p, m, enabled)"
        @model-command="(cmd, m) => onModelCommand(cmd, p, m)"
      />

      <div v-if="!providers.length && !loading" class="pv-empty">
        <p class="emp-title">{{ t('settings.modelApi.empty.title') }}</p>
        <p class="muted">{{ t('settings.modelApi.empty.desc') }}</p>
        <el-button type="primary" @click="openProviderDialog()">
          {{ t('settings.modelApi.empty.action') }}
        </el-button>
      </div>
    </div>

    <!-- Provider create and edit. append-to-body matters: this component is embedded in
         the settings dialog body, which clips overflowing content. -->
    <el-dialog
      v-model="providerDialog.visible"
      :title="providerDialog.form.id ? t('settings.modelApi.dialog.editTitle') : t('settings.modelApi.dialog.addTitle')"
      width="900px"
      align-center
      append-to-body
      class="h-dialog h-dialog-fit"
      :close-on-click-modal="false"
    >
      <el-form ref="providerFormRef" :model="providerDialog.form" :rules="providerRules" label-width="96px">
        <el-form-item :label="t('settings.modelApi.dialog.name')" prop="name">
          <el-input
            v-model="providerDialog.form.name"
            :placeholder="t('settings.modelApi.dialog.namePlaceholder')"
            maxlength="50"
          />
        </el-form-item>
        <el-form-item :label="t('settings.modelApi.dialog.baseUrl')" prop="baseUrl">
          <el-input
            v-model="providerDialog.form.baseUrl"
            :placeholder="t('settings.modelApi.dialog.baseUrlPlaceholder')"
            maxlength="255"
          />
          <div class="form-hint muted">{{ t('settings.modelApi.dialog.baseUrlHint') }}</div>
        </el-form-item>
        <el-form-item :label="t('settings.modelApi.dialog.apiKey')" prop="apiKey">
          <el-input
            v-model="providerDialog.form.apiKey"
            type="password"
            show-password
            :placeholder="
              providerDialog.form.id
                ? t('settings.modelApi.dialog.keyKeepPlaceholder')
                : t('settings.modelApi.dialog.keyPlaceholder')
            "
            maxlength="512"
          />
        </el-form-item>
        <el-form-item :label="t('settings.modelApi.dialog.stream')">
          <el-switch v-model="providerDialog.form.supportsStream" />
          <span class="form-hint muted">{{ t('settings.modelApi.dialog.streamHint') }}</span>
        </el-form-item>
        <el-form-item :label="t('settings.modelApi.dialog.remark')">
          <el-input
            v-model="providerDialog.form.remark"
            :placeholder="t('settings.modelApi.dialog.remarkPlaceholder')"
            maxlength="255"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="providerDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="providerDialog.saving" @click="handleSaveProvider">
          {{ t('common.action.save') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- Model create and edit: name, role, context window, default, enabled and note -->
    <ModelEditDialog
      v-model:visible="modelDialog.visible"
      :form="modelDialog.form"
      :saving="modelDialog.saving"
      :fetching="dialogFetching"
      :name-options="selectableDialogModels"
      @update-field="(key, value) => (modelDialog.form[key] = value)"
      @fetch-models="handleFetchInDialog"
      @save="handleSaveModel"
    />
  </div>
</template>

<script setup>
/**
 * Model provider settings page, organised as provider, then models, then role.
 *
 * Covers listing, creating, editing, deleting and defaulting user level and project level
 * AI providers, connectivity tests, and per provider model management: add, update,
 * delete, role assignment across text, embedding and decision, context window metadata,
 * default model, enable and disable, and importing every model the endpoint advertises
 * into an in place selection list instead of a second dialog.
 *
 * Scope: passing projectId selects project level, which travels inside the project
 * package, while omitting it selects the user level default. A project space shows both
 * and marks the source with `_scope`; the user level default still belongs to global
 * settings. At runtime project level wins and user level is the fallback.
 *
 * Layout: a single column of provider cards. The head shows the provider with its default
 * and user level markers, host, masked key and model count plus test, edit and more, and
 * its models follow immediately with role, context, enabled and a single overflow menu.
 * The old split view with a fixed right action column overlapped model details at a 900px
 * dialog width, so both the table and the split were dropped.
 *
 * The context window is metadata only and never trims runtime context, because the OpenAI
 * compatible `GET /models` endpoint does not report it, so it can only be filled by hand.
 *
 * Data and actions live in useModelApiSettings and useModelEditDialog, the provider card
 * in ModelProviderSection, the model rows in ModelTable and the model dialog in
 * ModelEditDialog. This file keeps page assembly, the role filter bar and the provider
 * dialog, which is page level orchestration because it opens the model dialog right after
 * creating a provider.
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { createModelApi, updateModelApi } from '@/shared/api'
import { t } from '@/i18n'
import PageHeader from '@/shared/layout/PageHeader.vue'
import ModelProviderSection from '../components/ModelProviderSection.vue'
import ModelEditDialog from '../components/ModelEditDialog.vue'
import { useModelApiSettings } from '../composables/useModelApiSettings'
import { useModelEditDialog } from '../composables/useModelEditDialog'

const props = defineProps({
  projectId: { type: [String, Number], default: null },
  embedded: { type: Boolean, default: false },
  compact: { type: Boolean, default: false }
})

/**
 * Notify the host after every list reload.
 *
 * The first-run wizard embeds this whole page in its model connection stage and uses the
 * event to refresh its configured provider count and the availability of the AI fill-in.
 * Without it the wizard keeps showing "not configured" right after a successful save.
 */
const emit = defineEmits(['changed'])

const {
  list,
  providers,
  loading,
  projectMode,
  rowProjectId,
  providerKey,
  roleFilter,
  roleFilterOptions,
  roleBarHint,
  rowBusy,
  ctxDrafts,
  setCtxDraft,
  isCollapsed,
  toggleCollapsed,
  remoteState,
  remoteRows,
  remotePending,
  remoteChecked,
  allChecked,
  toggleAll,
  closeRemote,
  testing,
  fetching,
  importing,
  handleTestProvider,
  handleProviderCommand,
  handleFetchRemote,
  handleImport,
  handleRoleChange,
  handleCtxChange,
  handleToggleModel,
  handleModelCommand,
  loadList
} = useModelApiSettings(props, emit)

const { modelDialog, dialogFetching, selectableDialogModels, openModelDialog, handleFetchInDialog, handleSaveModel } =
  useModelEditDialog({ rowProjectId, onSaved: loadList })

/** Page description, hidden when embedded in a dialog */
const pageDesc = computed(() =>
  projectMode.value ? t('settings.modelApi.descProject') : t('settings.modelApi.descUser')
)

/** Model overflow menu: edit opens the dialog, the rest is handled by the composable */
function onModelCommand(cmd, p, m) {
  if (cmd === 'edit') openModelDialog(m, p)
  else handleModelCommand(cmd, p, m)
}

// Provider dialog
const providerFormRef = ref(null)
const providerDialog = reactive({
  visible: false,
  saving: false,
  form: { id: null, name: '', baseUrl: '', apiKey: '', supportsStream: true, remark: '' }
})
let providerScope = props.projectId ?? null

const providerRules = computed(() => ({
  name: [{ required: true, message: t('settings.modelApi.dialog.nameRequired'), trigger: 'blur' }],
  baseUrl: [{ required: true, message: t('settings.modelApi.dialog.baseUrlRequired'), trigger: 'blur' }]
}))

/** Open the dialog for a new provider, or for the one passed in */
function openProviderDialog(row) {
  Object.assign(
    providerDialog.form,
    row
      ? {
          id: row.id,
          name: row.name,
          baseUrl: row.baseUrl,
          apiKey: '',
          supportsStream: row.supportsStream === 1,
          remark: row.remark || ''
        }
      : { id: null, name: '', baseUrl: '', apiKey: '', supportsStream: true, remark: '' }
  )
  providerScope = row ? rowProjectId(row) : (props.projectId ?? null)
  providerDialog.visible = true
}

/** Save a provider; an empty key keeps the stored one */
async function handleSaveProvider() {
  await providerFormRef.value.validate()
  if (!providerDialog.form.id && !providerDialog.form.apiKey.trim()) {
    ElMessage.warning(t('settings.modelApi.dialog.keyRequired'))
    return
  }
  providerDialog.saving = true
  try {
    const payload = {
      name: providerDialog.form.name,
      baseUrl: providerDialog.form.baseUrl,
      apiKey: providerDialog.form.apiKey,
      supportsStream: providerDialog.form.supportsStream,
      remark: providerDialog.form.remark
    }
    if (providerDialog.form.id) {
      await updateModelApi(providerDialog.form.id, payload, providerScope)
      ElMessage.success(t('settings.modelApi.message.saved'))
      providerDialog.visible = false
      await loadList()
      return
    }
    const created = await createModelApi(payload, providerScope)
    ElMessage.success(t('settings.modelApi.message.providerCreated'))
    providerDialog.visible = false
    await loadList()
    const fresh =
      list.value.find((x) => x._scope === (providerScope == null ? 'user' : 'project') && x.id === created?.id) ||
      list.value.find((x) => x.id === created?.id)
    if (fresh) openModelDialog(null, fresh)
  } catch (e) {
    ElMessage.error(e.message || t('settings.modelApi.message.saveFailed'))
  } finally {
    providerDialog.saving = false
  }
}
</script>

<style scoped>
  .model-api-view {
    width: 100%;
    max-width: var(--content-max-w, 1440px);
    margin: 0 auto;
  }
.model-api-view.embedded,
.model-api-view.compact {
  max-width: none;
}
.model-api-view.embedded .page-header,
.model-api-view.compact .page-header {
  margin-bottom: 0;
}
.model-api-view.embedded .page-header.is-embedded-ops :deep(.ph-main),
.model-api-view.compact .page-header.is-embedded-ops :deep(.ph-main) {
  display: none;
}
.model-api-view.embedded .page-header.is-embedded-ops,
.model-api-view.compact .page-header.is-embedded-ops {
  justify-content: flex-end;
}

/* Provider cards */
.provider-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 12px;
  min-height: 120px;
}

/* Empty state */
.pv-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 40px 16px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
}
.emp-title {
  margin: 0;
  font-weight: 600;
  color: var(--text-primary);
}

/* Role filter bar */
.role-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin: 2px 0 10px;
}
.role-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  font-size: var(--fs-body);
  color: var(--text-secondary);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  cursor: pointer;
  transition:
    border-color var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard),
    background var(--duration-hover) var(--ease-standard);
}
.role-chip:hover {
  border-color: var(--border-l2, var(--border-l1));
  color: var(--text-primary);
}
.role-chip.is-active {
  color: var(--brand-primary, var(--text-primary));
  border-color: var(--brand-primary, var(--border-l2));
  background: var(--bg-layer-2, var(--bg-layer-1));
}
.role-chip-count {
  min-width: 1.2em;
  text-align: center;
  font-weight: 600;
  color: var(--text-primary);
}
.role-chip.is-active .role-chip-count {
  color: var(--brand-primary, var(--text-primary));
}
/* Hint beside the filter bar: plain text is unreadable over the wallpaper, so it gets a
   light capsule background */
.role-bar-hint {
  margin-left: auto;
  padding: 3px 10px;
  color: var(--text-secondary);
  background: var(--bg-layer-1);
  border: 1px dashed var(--border-l1);
  border-radius: var(--radius-pill);
  font-size: var(--fs-body);
}

/* Dialog internals for the provider dialog; the model dialog carries its own copies */
/* A hint must take a full line: .el-form-item__content is a flex container, so an inline
   hint squeezes beside the control and overlaps the label or the neighbouring field. */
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
