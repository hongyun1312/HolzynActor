/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * State and actions for the model create and edit dialog.
 *
 * Extracted because the dialog form state, the candidate list and the save request used to
 * share one file with the page list logic. ModelEditDialog now only renders and validates,
 * keeping the el-form rules, while saving and fetching stay here so the child issues no
 * requests.
 *
 * Defaults, messages and the save order, which parses the context window before sending,
 * are unchanged by the extraction.
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { t } from '@/i18n'
import { addProviderModel, updateProviderModel, fetchRemoteProviderModels } from '@/shared/api'
import { formatCtx, parseCtx, modelList } from '../modelApiMeta'

/**
 * @param {object} deps injected by the page so the two composables never import each other
 * @param {(row: object) => (string|number|null)} deps.rowProjectId resolves a row scope
 * @param {() => Promise<void>} deps.onSaved reloads the list after a successful save
 * @returns {object} dialog state and actions
 */
export function useModelEditDialog({ rowProjectId, onSaved }) {
  const modelDialog = reactive({
    visible: false,
    saving: false,
    provider: null,
    form: { id: null, name: '', role: 'text', contextWindow: '', isDefault: false, enabled: true, remark: '' }
  })
  /** Names fetched inside the dialog; candidates only, never created automatically */
  const dialogRemote = ref([])
  const dialogFetching = ref(false)

  const selectableDialogModels = computed(() => {
    const own = modelList(modelDialog.provider).map((m) => m.name)
    return dialogRemote.value.filter((n) => !own.includes(n) && n !== modelDialog.form.name)
  })

  /**
   * Open the dialog for a new model when row is null, or for the row passed in.
   *
   * The provider must be passed explicitly because there is no "currently selected
   * provider" state to fall back on.
   */
  function openModelDialog(row, provider) {
    modelDialog.provider = provider || null
    if (row) {
      Object.assign(modelDialog.form, {
        id: row.id,
        name: row.name,
        role: row.role || 'text',
        contextWindow: formatCtx(row.contextWindow),
        isDefault: row.isDefault === 1,
        enabled: row.enabled !== 0,
        remark: row.remark || ''
      })
    } else {
      Object.assign(modelDialog.form, {
        id: null,
        name: '',
        role: 'text',
        contextWindow: '',
        isDefault: false,
        enabled: true,
        remark: ''
      })
      dialogRemote.value = []
    }
    modelDialog.visible = true
  }

  /** Refresh the candidates only: no reopen, no automatic model creation */
  async function handleFetchInDialog() {
    const provider = modelDialog.provider
    if (!provider) return
    dialogFetching.value = true
    try {
      const ids = (await fetchRemoteProviderModels(provider.id, rowProjectId(provider))) || []
      dialogRemote.value = ids
      if (!ids.length) ElMessage.warning(t('settings.modelApi.message.fetchEmptyManual'))
      else if (!modelDialog.form.name) modelDialog.form.name = ids[0]
      else ElMessage.success(t('settings.modelApi.message.fetchedCount', { count: ids.length }))
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.fetchFailed'))
    } finally {
      dialogFetching.value = false
    }
  }

  /** Save the model; ModelEditDialog already validated the form before emitting */
  async function handleSaveModel() {
    const provider = modelDialog.provider
    if (!provider) return
    const ctx = parseCtx(modelDialog.form.contextWindow)
    if (ctx === null) {
      ElMessage.warning(t('settings.modelApi.message.ctxInvalid'))
      return
    }
    modelDialog.saving = true
    try {
      const payload = {
        name: modelDialog.form.name,
        role: modelDialog.form.role,
        isDefault: modelDialog.form.isDefault,
        enabled: modelDialog.form.enabled,
        remark: modelDialog.form.remark,
        contextWindow: ctx
      }
      if (modelDialog.form.id) {
        await updateProviderModel(provider.id, modelDialog.form.id, payload, rowProjectId(provider))
        ElMessage.success(t('settings.modelApi.message.saved'))
      } else {
        await addProviderModel(provider.id, payload, rowProjectId(provider))
        ElMessage.success(t('settings.modelApi.message.modelAdded'))
      }
      modelDialog.visible = false
      await onSaved()
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.saveFailed'))
    } finally {
      modelDialog.saving = false
    }
  }

  return {
    modelDialog,
    dialogFetching,
    selectableDialogModels,
    openModelDialog,
    handleFetchInDialog,
    handleSaveModel
  }
}
