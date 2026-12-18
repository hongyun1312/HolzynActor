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
 * World detail data: worldview, project memory, initialisation status, story plans and
 * the worldgen preview. Views only render and assemble.
 */
import { ref, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { t } from '@/i18n'
import {
  fetchWorldSetting,
  fetchMemories,
  deleteMemory,
  fetchWorldgenPreview,
  fetchStoryPlans,
  fetchWorldInitStatus
} from '@/shared/api'

/**
 * World modes are display-only here; the backend enforces the real gate. Legacy
 * casual/light and standard/hard codes map to daily and normal like the backend.
 */
const LEGACY_MODE = { casual: 'daily', light: 'daily', standard: 'normal', hard: 'normal' }

/** Normalize any mode code; empty or unknown values use normal. */
function modeKeyOf(raw) {
  const code = String(raw || '').trim()
  if (!code) return 'normal'
  if (code === 'daily' || code === 'normal') return code
  return LEGACY_MODE[code] || 'normal'
}

export function useWorldDetail() {
  const route = useRoute()
  const projectId = Number(route.params.id)

  const world = ref(null)
  const projectMemories = ref([])
  const memLoading = ref(false)
  /** Load failure message, distinct from the no-worldview empty state. */
  const loadError = ref('')
  // Active section in the left navigation
  const activeSection = ref('basic')

  const modeKey = computed(() => modeKeyOf(world.value?.worldMode ?? world.value?.tone))
  const modeLabel = computed(() => t(`worldDetail.modes.${modeKey.value}.label`))
  const modeDesc = computed(() => t(`worldDetail.modes.${modeKey.value}.desc`))
  const isDaily = computed(() => modeKey.value === 'daily')

  // Read-only worldgen preview dialog
  const wgDialog = ref(false)
  const wgLoading = ref(false)
  const wgPreview = ref(null)

  /** Open the read-only worldgen output preview. */
  async function openWorldgenPreview() {
    const taskId = world.value?.worldgenTaskId
    if (!taskId) return
    wgDialog.value = true
    wgLoading.value = true
    wgPreview.value = null
    try {
      wgPreview.value = await fetchWorldgenPreview(taskId)
    } catch (e) {
      wgPreview.value = null
      ElMessage.warning(e.message || t('worldDetail.messages.previewFailed'))
    } finally {
      wgLoading.value = false
    }
  }

  /** Load worldview, project memory and story plans. */
  async function loadAll() {
    loadError.value = ''
    try {
      world.value = await fetchWorldSetting(projectId)
    } catch (e) {
      // Distinguish a missing worldview from a load failure.
      world.value = null
      loadError.value = e?.message || t('worldDetail.load.fallbackError')
    }
    memLoading.value = true
    try {
      const page = await fetchMemories(projectId, { page: 1, size: 100 })
      projectMemories.value = (page.list || []).filter((m) => !m.characterId)
    } catch (_) {
      projectMemories.value = []
    } finally {
      memLoading.value = false
    }
    loadStoryPlans()
    loadInitStatus()
  }

  // World initialisation status
  const initStatus = ref(null)

  /** Read initialisation status; failures stay silent because this is optional information. */
  async function loadInitStatus() {
    try {
      initStatus.value = await fetchWorldInitStatus(projectId)
    } catch (_) {
      initStatus.value = null
    }
  }

  /** Delete a project memory. */
  async function doDeleteMemory(m) {
    try {
      await ElMessageBox.confirm(
        t('worldDetail.memories.deleteConfirm'),
        t('worldDetail.memories.deleteConfirmTitle'),
        { type: 'warning' }
      )
      await deleteMemory(m.id)
      ElMessage.success(t('worldDetail.memories.deleted'))
      projectMemories.value = projectMemories.value.filter((x) => x.id !== m.id)
    } catch (_) {
      /* Cancelled. */
    }
  }

  // Story plan data
  const storyPlans = ref([])
  const storyLoading = ref(false)
  const storyVersionIdx = ref(0)
  const storyOpen = ref(['engine', 'style'])

  /** Load the story plan version chain. */
  async function loadStoryPlans() {
    storyLoading.value = true
    try {
      storyPlans.value = await fetchStoryPlans(projectId)
      storyVersionIdx.value = 0
    } catch (_) {
      storyPlans.value = []
    } finally {
      storyLoading.value = false
    }
  }

  return {
    projectId,
    world,
    projectMemories,
    memLoading,
    loadError,
    activeSection,
    modeKey,
    modeLabel,
    modeDesc,
    isDaily,
    wgDialog,
    wgLoading,
    wgPreview,
    openWorldgenPreview,
    initStatus,
    loadInitStatus,
    storyPlans,
    storyLoading,
    storyVersionIdx,
    storyOpen,
    loadStoryPlans,
    loadAll,
    doDeleteMemory
  }
}
