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
 * 普通型人群页：单个普通 NPC 的关系生成/保存 + 全项目关系预览确认（features/crowd/composables）。
 *
 * <p>纯提取自 CrowdView.vue。关系写入 actor_character_relation（与角色拓扑共用），
 * 故读现有关系走 fetchCharacterRelations 按名过滤、全部关系入库走 batchSaveCharacterRelations。
 * 草稿数组由父级持有（CrowdRelationDialog 就地编辑行内字段，增删与保存走事件），
 * 「重建/追加」询问与 AI 调用留在本 composable。</p>
 */
import { ref, reactive } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchCharacterRelations,
  generateCrowdRelations,
  generateAllCrowdRelations,
  batchSaveCrowdRelations,
  batchSaveCharacterRelations
} from '@/shared/api'

/**
 * @param {string|number} projectId 项目 ID
 * @returns 关系弹窗状态与动作
 */
export function useCrowdRelations(projectId) {
  // ===== 关系 =====
  const relationDialog = reactive({
    visible: false,
    crowdId: null,
    crowdName: '',
    existing: [], // 现有关系（来自拓扑图，按名过滤）
    drafts: [], // 待保存草稿（AI 生成 + 手动新增）
    mode: 'supplement',
    generating: false,
    saving: false
  })
  const allRelPreview = reactive({ visible: false, items: [], mode: 'supplement', saving: false })
  const relationAllLoading = ref(false)

  /**
   * 打开单普通 NPC 关系管理对话框。
   *
   * @param {object} row 表格行（普通 NPC）
   * @param {boolean} autoGenerate 是否自动发起 AI 生成（「生成」按钮）
   */
  async function openRelation(row, autoGenerate) {
    relationDialog.crowdId = row.id
    relationDialog.crowdName = row.name
    relationDialog.mode = 'supplement'
    relationDialog.drafts = []
    relationDialog.existing = []
    relationDialog.visible = true
    await loadRelationExisting(row.name)
    if (autoGenerate) await runRelationAi()
  }

  /** 加载该普通 NPC 的现有关系（从项目拓扑图数据按名称过滤；普通 NPC 关系以名称兜底存储）。 */
  async function loadRelationExisting(name) {
    try {
      const graph = await fetchCharacterRelations(projectId)
      relationDialog.existing = (graph.relations || [])
        .filter((r) => r.fromName === name || r.toName === name)
        .map((r) => ({
          type: r.relationType || '未知关系',
          from: r.fromName,
          to: r.toName,
          description: r.description || ''
        }))
    } catch (_) {
      relationDialog.existing = []
    }
  }

  /** 手动新增关系草稿行（from 预填本 NPC，可改）。 */
  function addRelDraft() {
    relationDialog.drafts.push({
      _key: `d-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      from: relationDialog.crowdName,
      to: '',
      relationType: '',
      description: '',
      checked: true
    })
  }

  /** 删除一条草稿（弹窗 emit 的是行 _key）。 */
  function removeRelDraft(key) {
    relationDialog.drafts = relationDialog.drafts.filter((x) => x._key !== key)
  }

  /** AI 为该普通 NPC 生成关系（scope=crowd，合并进草稿）。 */
  async function runRelationAi() {
    relationDialog.generating = true
    try {
      // 已有关系时先让用户选「重建/追加」
      let mode = relationDialog.mode
      if (relationDialog.existing.length) {
        try {
          await ElMessageBox.confirm(
            `「${relationDialog.crowdName}」已存在 ${relationDialog.existing.length} 条关系，请选择生成方式：\n「重建」将清空该 NPC 的相关关系后重新生成；\n「补充」保留已有关系，仅追加新识别到的。`,
            '生成方式',
            {
              confirmButtonText: '重建并生成',
              cancelButtonText: '补充生成',
              type: 'warning',
              distinguishCancelAndClose: true
            }
          )
          mode = 'rebuild'
        } catch (action) {
          if (action === 'cancel') mode = 'supplement'
          else return // 点右上角 X 关闭：取消整个操作
        }
      }
      const drafts = await generateCrowdRelations(projectId, relationDialog.crowdId, mode)
      relationDialog.mode = mode
      if (!drafts.length) {
        ElMessage.info('AI 未识别到该普通 NPC 的关系，可完善世界观与角色信息后重试')
        return
      }
      // 合并进草稿（去重：from|to|type）
      const seen = new Set(relationDialog.drafts.map((d) => `${d.from}|${d.to}|${d.relationType}`))
      for (const d of drafts) {
        const key = `${d.from}|${d.to}|${d.relationType}`
        if (seen.has(key)) continue
        seen.add(key)
        relationDialog.drafts.push({
          _key: `ai-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
          ...d,
          checked: true
        })
      }
      ElMessage.success(`AI 生成 ${drafts.length} 条关系，已加入待保存草稿，请核对后保存`)
    } catch (e) {
      ElMessage.error(e.message || '关系生成失败')
    } finally {
      relationDialog.generating = false
    }
  }

  /** 保存该普通 NPC 的关系草稿（batchSave，按 crowdId 重建/追加）。 */
  async function saveCrowdRelations() {
    const items = relationDialog.drafts
      .filter((d) => d.checked && d.from && String(d.from).trim() && d.to && String(d.to).trim())
      .map((d) => ({
        from: String(d.from).trim(),
        to: String(d.to).trim(),
        relationType: d.relationType,
        description: d.description
      }))
    if (!items.length) {
      ElMessage.warning('请至少勾选并填写一条完整的关系（A 与 B 均非空）')
      return
    }
    relationDialog.saving = true
    try {
      const res = await batchSaveCrowdRelations(projectId, relationDialog.crowdId, relationDialog.mode, items)
      ElMessage.success(`已保存 ${res?.added ?? items.length} 条关系`)
      relationDialog.visible = false
    } catch (e) {
      ElMessage.error(e.message || '关系保存失败')
    } finally {
      relationDialog.saving = false
    }
  }

  /** 为全部普通 NPC（全项目范围）生成关系：先选重建/追加 → AI 预览 → 确认入库。 */
  async function openAllRelations() {
    relationAllLoading.value = true
    try {
      let mode = 'supplement'
      const graph = await fetchCharacterRelations(projectId)
      if ((graph.relations || []).length) {
        try {
          await ElMessageBox.confirm(
            '项目已存在关系数据，请选择生成方式：\n「重建」将清空整个项目的关系表后重新生成；\n「补充」保留已有关系，仅追加新识别到的。',
            '生成方式',
            {
              confirmButtonText: '重建并生成',
              cancelButtonText: '补充生成',
              type: 'warning',
              distinguishCancelAndClose: true
            }
          )
          mode = 'rebuild'
        } catch (action) {
          if (action === 'cancel') mode = 'supplement'
          else return // 点右上角 X 关闭：取消整个操作
        }
      }
      const drafts = await generateAllCrowdRelations(projectId, mode)
      allRelPreview.items = (drafts || []).map((d) => ({ ...d }))
      allRelPreview.mode = mode
      if (!allRelPreview.items.length) {
        ElMessage.info('AI 未识别到任何关系，可先完善世界观与角色信息后重试')
      } else {
        allRelPreview.visible = true
      }
    } catch (e) {
      ElMessage.error(e.message || '关系生成失败')
    } finally {
      relationAllLoading.value = false
    }
  }

  /** 全部普通 NPC 关系预览确认入库（scope=project，mode 重建/追加）。 */
  async function confirmAllRelations(rows) {
    const items = (rows || []).map(({ from, to, relationType, description }) => ({
      from,
      to,
      relationType,
      description
    }))
    if (!items.length) {
      ElMessage.warning('请至少勾选一条关系')
      return
    }
    allRelPreview.saving = true
    try {
      const res = await batchSaveCharacterRelations(projectId, { mode: allRelPreview.mode, items })
      ElMessage.success(`已入库 ${res?.added ?? items.length} 条关系（可在「角色关系拓扑」中查看）`)
      allRelPreview.visible = false
    } catch (e) {
      ElMessage.error(e.message || '入库失败')
    } finally {
      allRelPreview.saving = false
    }
  }

  return {
    relationDialog,
    allRelPreview,
    relationAllLoading,
    openRelation,
    addRelDraft,
    removeRelDraft,
    runRelationAi,
    saveCrowdRelations,
    openAllRelations,
    confirmAllRelations
  }
}
