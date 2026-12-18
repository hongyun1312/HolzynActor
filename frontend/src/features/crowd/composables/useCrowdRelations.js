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
 * Relation generation and saving for one ordinary NPC and for the whole project.
 *
 * Relations share actor_character_relation with the character topology. Draft rows are
 * owned by the page; this composable keeps the rebuild/supplement prompts and AI calls.
 */
import { ref, reactive } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { t } from '@/i18n'
import {
  fetchCharacterRelations,
  generateCrowdRelations,
  generateAllCrowdRelations,
  batchSaveCrowdRelations,
  batchSaveCharacterRelations
} from '@/shared/api'

/** Relation dialog state and actions for one project. */
export function useCrowdRelations(projectId) {
  // ===== Relations =====
  const relationDialog = reactive({
    visible: false,
    crowdId: null,
    crowdName: '',
    existing: [], // existing relations, filtered by name
    drafts: [], // saved drafts from AI and manual entries
    mode: 'supplement',
    generating: false,
    saving: false
  })
  const allRelPreview = reactive({ visible: false, items: [], mode: 'supplement', saving: false })
  const relationAllLoading = ref(false)

  /** Open relation management for one ordinary NPC. */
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

  /** Load existing relations for this NPC, filtered by name. */
  async function loadRelationExisting(name) {
    try {
      const graph = await fetchCharacterRelations(projectId)
      relationDialog.existing = (graph.relations || [])
        .filter((r) => r.fromName === name || r.toName === name)
        .map((r) => ({
          type: r.relationType || t('crowd.messages.relations.unknownType'),
          from: r.fromName,
          to: r.toName,
          description: r.description || ''
        }))
    } catch (_) {
      relationDialog.existing = []
    }
  }

  /** Add a manual draft row prefilled with this NPC. */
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

  /** Remove a draft row by key. */
  function removeRelDraft(key) {
    relationDialog.drafts = relationDialog.drafts.filter((x) => x._key !== key)
  }

  /** Generate relations for this NPC and merge them into the drafts. */
  async function runRelationAi() {
    relationDialog.generating = true
    try {
      // Ask rebuild or supplement when relations already exist.
      let mode = relationDialog.mode
      if (relationDialog.existing.length) {
        try {
          await ElMessageBox.confirm(
            t('crowd.messages.relations.existingPrompt', {
              name: relationDialog.crowdName,
              count: relationDialog.existing.length
            }),
            t('crowd.messages.relations.modeTitle'),
            {
              confirmButtonText: t('crowd.messages.relations.rebuildAndGenerate'),
              cancelButtonText: t('crowd.messages.relations.supplementAndGenerate'),
              type: 'warning',
              distinguishCancelAndClose: true
            }
          )
          mode = 'rebuild'
        } catch (action) {
          if (action === 'cancel') mode = 'supplement'
          else return // Closing with X cancels the whole action.
        }
      }
      const drafts = await generateCrowdRelations(projectId, relationDialog.crowdId, mode)
      relationDialog.mode = mode
      if (!drafts.length) {
        ElMessage.info(t('crowd.messages.relations.noneForNpc'))
        return
      }
      // Merge into drafts, deduplicated by from|to|type.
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
      ElMessage.success(t('crowd.messages.relations.generatedDrafts', { count: drafts.length }))
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.relations.generateFailed'))
    } finally {
      relationDialog.generating = false
    }
  }

  /** Save this NPC's draft relations, rebuilding or supplementing by crowdId. */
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
      ElMessage.warning(t('crowd.messages.relations.validation'))
      return
    }
    relationDialog.saving = true
    try {
      const res = await batchSaveCrowdRelations(projectId, relationDialog.crowdId, relationDialog.mode, items)
      ElMessage.success(t('crowd.messages.relations.saved', { count: res?.added ?? items.length }))
      relationDialog.visible = false
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.relations.saveFailed'))
    } finally {
      relationDialog.saving = false
    }
  }

  /** Generate relations for all ordinary NPCs, then preview and confirm. */
  async function openAllRelations() {
    relationAllLoading.value = true
    try {
      let mode = 'supplement'
      const graph = await fetchCharacterRelations(projectId)
      if ((graph.relations || []).length) {
        try {
          await ElMessageBox.confirm(
            t('crowd.messages.relations.projectPrompt'),
            t('crowd.messages.relations.modeTitle'),
            {
              confirmButtonText: t('crowd.messages.relations.rebuildAndGenerate'),
              cancelButtonText: t('crowd.messages.relations.supplementAndGenerate'),
              type: 'warning',
              distinguishCancelAndClose: true
            }
          )
          mode = 'rebuild'
        } catch (action) {
          if (action === 'cancel') mode = 'supplement'
          else return // Closing with X cancels the whole action.
        }
      }
      const drafts = await generateAllCrowdRelations(projectId, mode)
      allRelPreview.items = (drafts || []).map((d) => ({ ...d }))
      allRelPreview.mode = mode
      if (!allRelPreview.items.length) {
        ElMessage.info(t('crowd.messages.relations.noneForProject'))
      } else {
        allRelPreview.visible = true
      }
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.relations.generateFailed'))
    } finally {
      relationAllLoading.value = false
    }
  }

  /** Store the confirmed project-wide relations. */
  async function confirmAllRelations(rows) {
    const items = (rows || []).map(({ from, to, relationType, description }) => ({
      from,
      to,
      relationType,
      description
    }))
    if (!items.length) {
      ElMessage.warning(t('crowd.messages.relations.selectOne'))
      return
    }
    allRelPreview.saving = true
    try {
      const res = await batchSaveCharacterRelations(projectId, { mode: allRelPreview.mode, items })
      ElMessage.success(t('crowd.messages.relations.stored', { count: res?.added ?? items.length }))
      allRelPreview.visible = false
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.relations.storeFailed'))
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
