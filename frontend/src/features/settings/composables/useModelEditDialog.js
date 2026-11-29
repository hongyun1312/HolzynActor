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
 * 模型新增 / 编辑弹窗的状态与动作（features/settings/composables）。
 *
 * <p><b>为什么抽出来</b>：弹窗的表单状态、下拉候选与保存请求原本和页面列表逻辑挤在一个文件里，
 * 拆分后由本模块持有；ModelEditDialog 只负责渲染 + 表单校验（`el-form` 的规则留在组件内），
 * 保存与「获取列表」两个请求仍走这里——子组件自身不发请求。</p>
 *
 * <p><b>纯提取</b>：默认值、提示文案、保存顺序（先解析上下文容量再提交）与拆分前一致。</p>
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { addProviderModel, updateProviderModel, fetchRemoteProviderModels } from '@/shared/api'
import { formatCtx, parseCtx, modelList } from '../modelApiMeta'

/**
 * @param {object} deps 依赖（由页面注入，避免两个 composable 互相 import）
 * @param {(row: object) => (string|number|null)} deps.rowProjectId 行归属解析（项目级=项目 id，用户级/全局=null）
 * @param {() => Promise<void>} deps.onSaved 保存成功后重载列表
 * @returns {object} 弹窗状态与动作
 */
export function useModelEditDialog({ rowProjectId, onSaved }) {
  const modelDialog = reactive({
    visible: false,
    saving: false,
    provider: null,
    form: { id: null, name: '', role: 'text', contextWindow: '', isDefault: false, enabled: true, remark: '' }
  })
  /** 弹窗内「获取列表」拉到的模型名（只做下拉候选，不自动下单） */
  const dialogRemote = ref([])
  const dialogFetching = ref(false)

  const selectableDialogModels = computed(() => {
    const own = modelList(modelDialog.provider).map((m) => m.name)
    return dialogRemote.value.filter((n) => !own.includes(n) && n !== modelDialog.form.name)
  })

  /**
   * 打开新增（row=null）或编辑（传模型行）弹窗。
   * @param {object|null} row 模型行
   * @param {object} provider 所属供应商（必须显式传：不再有"当前选中供应商"）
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

  /** 弹窗内「获取列表」：只刷新下拉，不重开弹窗、不自动建模型 */
  async function handleFetchInDialog() {
    const provider = modelDialog.provider
    if (!provider) return
    dialogFetching.value = true
    try {
      const ids = (await fetchRemoteProviderModels(provider.id, rowProjectId(provider))) || []
      dialogRemote.value = ids
      if (!ids.length) ElMessage.warning('该接口没有返回模型列表，可手动输入模型名')
      else if (!modelDialog.form.name) modelDialog.form.name = ids[0]
      else ElMessage.success(`已获取 ${ids.length} 个模型`)
    } catch (e) {
      ElMessage.error(e.message || '获取模型列表失败')
    } finally {
      dialogFetching.value = false
    }
  }

  /** 保存模型（新增/编辑）：表单校验已由 ModelEditDialog 在 emit 前完成 */
  async function handleSaveModel() {
    const provider = modelDialog.provider
    if (!provider) return
    const ctx = parseCtx(modelDialog.form.contextWindow)
    if (ctx === null) {
      ElMessage.warning('上下文容量填数字即可，可用 128K / 1M 写法')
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
        ElMessage.success('保存成功')
      } else {
        await addProviderModel(provider.id, payload, rowProjectId(provider))
        ElMessage.success('模型已添加')
      }
      modelDialog.visible = false
      await onSaved()
    } catch (e) {
      ElMessage.error(e.message || '保存失败')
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
