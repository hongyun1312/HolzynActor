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
 * Field dictionary loading, AI drafting and saving.
 *
 * Row edits and classification selections live in CrowdFieldDictDialog; this composable
 * supplies a fresh initial snapshot each time it opens or a new draft arrives.
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { t } from '@/i18n'
import { fetchFieldDict, generateFieldDict, saveFieldDict } from '@/shared/api'
import { fieldLabel } from '../crowdMeta'

/** Field dictionary and dialog state plus actions. */
export function useCrowdFieldDict(projectId, { runtime, loadRuntime, reloadStats }) {
  const fieldDict = ref({ race: [], affiliation: [], occupation: [] })

  // ===== Dialog visibility, request state and initial snapshot =====
  const dictDialog = reactive({ visible: false, generating: false, saving: false, seed: null })

  /** Whether a saved dictionary exists. */
  const hasFieldDict = computed(() => !!fieldDict.value.race?.length && !!fieldDict.value.affiliation?.length)

  /** Raw entries; display components derive their own options. */
  const raceEntries = computed(() => fieldDict.value.race || [])
  const affiliationEntries = computed(() => fieldDict.value.affiliation || [])
  const occupationEntries = computed(() => fieldDict.value.occupation || [])

  /** Load the dictionary shared by filters and the generation guard. */
  async function loadFieldDict() {
    try {
      fieldDict.value = (await fetchFieldDict(projectId)) || { race: [], affiliation: [], occupation: [] }
    } catch (_) {
      fieldDict.value = { race: [], affiliation: [], occupation: [] }
    }
  }

  /** Convert an entry into an editable row. */
  function dictToRow(d) {
    return {
      _key: `${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      field: d.field,
      level1: d.level1,
      level2: d.level2,
      source: d.source
    }
  }

  /** Open the dictionary dialog with the saved entries and classification fields. */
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

  /** Draft the whole dictionary and classification fields without saving. */
  async function generateFieldDictAI() {
    dictDialog.generating = true
    try {
      const preview = await generateFieldDict(projectId)
      const rows = {
        race: (preview.fields?.race || []).map(dictToRow),
        affiliation: (preview.fields?.affiliation || []).map(dictToRow),
        occupation: (preview.fields?.occupation || []).map(dictToRow)
      }
      // Defaults and deduplication live in the dialog's applySeed, where the current choices are known.
      dictDialog.seed = {
        mode: 'preview',
        rows,
        primaryField: preview.primaryField || '',
        secondaryField: preview.secondaryField || ''
      }
      ElMessage.success(
        t('crowd.messages.fieldDict.generated', {
          race: rows.race.length,
          affiliation: rows.affiliation.length,
          occupation: rows.occupation.length
        })
      )
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.fieldDict.generateFailed'))
    } finally {
      dictDialog.generating = false
    }
  }

  /** Save the validated dictionary; the dialog validates the payload first. */
  async function saveFieldDictAll({ primaryField, secondaryField, fields }) {
    dictDialog.saving = true
    try {
      await saveFieldDict(projectId, { primaryField, secondaryField, fields })
      const valid = fields.race.length + fields.affiliation.length + fields.occupation.length
      ElMessage.success(
        t('crowd.messages.fieldDict.saved', {
          count: valid,
          primary: fieldLabel(primaryField),
          secondary: fieldLabel(secondaryField)
        })
      )
      dictDialog.visible = false
      await loadFieldDict()
      await loadRuntime()
      await reloadStats()
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.fieldDict.saveFailed'))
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
