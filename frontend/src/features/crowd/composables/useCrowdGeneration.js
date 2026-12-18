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
 * AI resident generation (SSE progress) and preview confirmation.
 *
 * SSE stays in this composable; the dialogs only render props and emit intents.
 */
import { ref, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import { t } from '@/i18n'
import { generateOrdinaryNpcsStream, batchSaveOrdinaryNpcs } from '@/shared/api'

/** Generation and preview dialog state plus actions. */
export function useCrowdGeneration(projectId, { hasFieldDict, openFieldDict, reloadPage, reloadStats, reloadEnv }) {
  // ===== AI generation (SSE progress and preview) =====
  const gen = reactive({
    visible: false,
    running: false,
    generating: false,
    count: 30,
    total: 0,
    generated: 0,
    failedBatches: 0,
    preview: []
  })
  const preview = reactive({ visible: false, items: [], failedBatches: 0 })
  const saving = ref(false)

  /** Open the generation dialog after checking for a saved field dictionary. */
  function openGen() {
    if (!hasFieldDict.value) {
      ElMessage.warning(t('crowd.messages.generation.needDict'))
      openFieldDict()
      return
    }
    gen.count = 30
    gen.preview = []
    gen.generated = 0
    gen.total = 0
    gen.failedBatches = 0
    gen.running = false
    gen.visible = true
  }

  /** Start AI generation over SSE. */
  async function startGen() {
    gen.generating = true
    gen.running = true
    gen.generated = 0
    gen.failedBatches = 0
    gen.preview = []
    gen.total = gen.count
    try {
      await generateOrdinaryNpcsStream(projectId, gen.count, {
        onStart: (d) => {
          gen.total = d?.count || gen.count
        },
        onNpc: (d) => {
          gen.generated++
          gen.preview.push({ ...d })
        },
        onDone: (d) => {
          gen.failedBatches = d?.failedBatches || 0
          if (gen.preview.length) {
            preview.items = gen.preview.map((x) => ({ ...x }))
            preview.failedBatches = gen.failedBatches
            preview.visible = true
          } else {
            ElMessage.warning(t('crowd.messages.generation.noneGenerated'))
          }
        },
        onError: (msg) => {
          ElMessage.error(msg || t('crowd.messages.generation.generateFailed'))
        }
      })
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.generation.generateFailed'))
    } finally {
      gen.running = false
      gen.generating = false
    }
  }

  /** Store the confirmed preview rows. */
  async function confirmGen(rows) {
    const items = (rows || []).map((r) => ({
      name: r.name,
      gender: r.gender || undefined,
      race: r.race || undefined,
      subRace: r.subRace || undefined,
      age: r.age,
      affiliation: r.affiliation || undefined,
      location: r.location || undefined,
      occupation: r.occupation || undefined,
      detail: r.detail || undefined
    }))
    if (!items.length) {
      ElMessage.warning(t('crowd.messages.generation.selectOne'))
      return
    }
    saving.value = true
    try {
      const res = await batchSaveOrdinaryNpcs(projectId, items)
      ElMessage.success(t('crowd.messages.generation.stored', { count: res.saved || 0 }))
      preview.visible = false
      gen.visible = false
      await reloadPage()
      await reloadStats()
      await reloadEnv()
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.generation.storeFailed'))
    } finally {
      saving.value = false
    }
  }

  return { gen, preview, saving, openGen, startGen, confirmGen }
}
