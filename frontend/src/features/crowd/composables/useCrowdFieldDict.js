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
 * 普通型人群页：标准字段数据（字段字典）的加载、AI 拟定与保存（features/crowd/composables）。
 *
 * <p>纯提取自 CrowdView.vue。行级增删与主/次分类字段的选择在 CrowdFieldDictDialog 内，
 * 本 composable 只负责「取数 / AI 拟定 / 保存」与给弹窗灌一次初始快照（seed）。
 * seed 每次打开、每次 AI 拟定都是新对象，弹窗据此重置行与模式，父级不直接改弹窗状态。</p>
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchFieldDict, generateFieldDict, saveFieldDict } from '@/shared/api'
import { fieldLabel } from '../crowdMeta'

/**
 * @param {string|number} projectId 项目 ID
 * @param {{ runtime: object, loadRuntime: Function, reloadStats: Function }} deps 运行时与统计刷新
 * @returns 字段字典状态、弹窗状态与动作
 */
export function useCrowdFieldDict(projectId, { runtime, loadRuntime, reloadStats }) {
  const fieldDict = ref({ race: [], affiliation: [], occupation: [] })

  // ===== 字段字典弹窗（行/主次字段在弹窗内；这里只存可见性、请求态与初始快照） =====
  const dictDialog = reactive({ visible: false, generating: false, saving: false, seed: null })

  /** 已保存字段字典是否存在（生成居民前置校验）。 */
  const hasFieldDict = computed(() => !!fieldDict.value.race?.length && !!fieldDict.value.affiliation?.length)

  /** 字段树原始条目（下拉选项由各展示组件按需派生，父级不预制函数）。 */
  const raceEntries = computed(() => fieldDict.value.race || [])
  const affiliationEntries = computed(() => fieldDict.value.affiliation || [])
  const occupationEntries = computed(() => fieldDict.value.occupation || [])

  /** 加载字段字典（筛选下拉/生成前置校验共用）。 */
  async function loadFieldDict() {
    try {
      fieldDict.value = (await fetchFieldDict(projectId)) || { race: [], affiliation: [], occupation: [] }
    } catch (_) {
      fieldDict.value = { race: [], affiliation: [], occupation: [] }
    }
  }

  /** 字典条目 → 可编辑行。 */
  function dictToRow(d) {
    return {
      _key: `${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      field: d.field,
      level1: d.level1,
      level2: d.level2,
      source: d.source
    }
  }

  /** 打开字段字典管理对话框（同步已保存字典 + 主次分类字段）。 */
  async function openFieldDict() {
    await loadFieldDict()
    dictDialog.seed = {
      mode: 'manage',
      rows: {
        race: (fieldDict.value.race || []).map(dictToRow),
        affiliation: (fieldDict.value.affiliation || []).map(dictToRow),
        occupation: (fieldDict.value.occupation || []).map(dictToRow)
      },
      primaryField: runtime.value.primaryField || 'race',
      secondaryField: runtime.value.secondaryField || 'affiliation'
    }
    dictDialog.visible = true
  }

  /** AI 一次性拟定全部字段字典 + 主/次分类字段（不落库，切到预览模式）。 */
  async function generateFieldDictAI() {
    dictDialog.generating = true
    try {
      const preview = await generateFieldDict(projectId)
      const rows = {
        race: (preview.fields?.race || []).map(dictToRow),
        affiliation: (preview.fields?.affiliation || []).map(dictToRow),
        occupation: (preview.fields?.occupation || []).map(dictToRow)
      }
      // 主/次分类字段的缺省与去重口径在弹窗 applySeed 里（那里才有「当前选择」）
      dictDialog.seed = {
        mode: 'preview',
        rows,
        primaryField: preview.primaryField || '',
        secondaryField: preview.secondaryField || ''
      }
      ElMessage.success(
        `AI 已拟定：种族 ${rows.race.length} 条、归属 ${rows.affiliation.length} 条、职业 ${rows.occupation.length} 条，请核对后确认保存`
      )
    } catch (e) {
      ElMessage.error(e.message || 'AI 拟定字段字典失败')
    } finally {
      dictDialog.generating = false
    }
  }

  /** 校验并保存字段字典（整体替换 + 主次分类字段）；payload 由弹窗按原口径校验后传入。 */
  async function saveFieldDictAll({ primaryField, secondaryField, fields }) {
    dictDialog.saving = true
    try {
      await saveFieldDict(projectId, { primaryField, secondaryField, fields })
      const valid = fields.race.length + fields.affiliation.length + fields.occupation.length
      ElMessage.success(
        `字段字典已保存（${valid} 条，主=${fieldLabel(primaryField)} 次=${fieldLabel(secondaryField)}）`
      )
      dictDialog.visible = false
      await loadFieldDict()
      await loadRuntime()
      await reloadStats()
    } catch (e) {
      ElMessage.error(e.message || '保存字段字典失败')
    } finally {
      dictDialog.saving = false
    }
  }

  return {
    fieldDict,
    hasFieldDict,
    raceEntries,
    affiliationEntries,
    occupationEntries,
    dictDialog,
    loadFieldDict,
    openFieldDict,
    generateFieldDictAI,
    saveFieldDictAll
  }
}
