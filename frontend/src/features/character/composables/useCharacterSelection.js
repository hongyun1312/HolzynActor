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
 * Selection, list loading and AI cast polling for the character page.
 *
 * Selection is shared across the left list, detail tabs and topology, so this module is
 * its single owner. Cast polling has one start point and one timer; panels load their
 * own data when active instead of loading everything on mount.
 */
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchCharacters,
  deleteCharacter,
  generateCharacterCard,
  fetchCharacterCard,
  fetchWorldLocations,
  // Growth overview for all NPCs in the project.
  fetchGrowthOverview,
  // AI cast generations reuse the worldgen character workflow.
  createWorldgenTask,
  fetchWorldgenTask
} from '@/shared/api'

/** Selection, list data, loaders, cast task state and polling control. */
export function useCharacterSelection(projectId) {
  const { t } = useI18n()
  // ===== Character list =====
  const characters = ref([])
  const currentChar = ref(null)
  const typeFilter = ref(null)
  const generatingMap = reactive({})
  const generatingAll = ref(false)

  // Characters after the type filter.
  const filteredChars = computed(() => {
    if (!typeFilter.value) return characters.value
    return characters.value.filter((c) => c.type === typeFilter.value)
  })

  // Refresh key that changes when the set of characters changes.
  const charRefreshKey = computed(() => characters.value.map((c) => c.id).join(','))

  // ===== Detail tabs =====
  const infoTab = ref('overview')
  const roleCard = ref(null)
  // Growth overview by character id.
  const growthMap = ref({})

  /** Load the character list. */
  async function loadChars() {
    try {
      characters.value = await fetchCharacters(projectId)
      if (currentChar.value) {
        currentChar.value = characters.value.find((c) => c.id === currentChar.value.id) || null
        if (currentChar.value) await loadRoleCard()
      } else if (characters.value.length > 0) {
        await selectChar(characters.value[0])
      }
    } catch (e) {
      ElMessage.error(e.message || t('character.view.messages.loadCharsFailed'))
    }
  }

  /** Select a character and load its profile and growth overview. */
  async function selectChar(ch, keepTab = false) {
    currentChar.value = ch
    if (!keepTab) infoTab.value = 'overview'
    // The overview panel resets its own expanded state when the character changes.
    await loadRoleCard()
    await loadGrowthOverview()
  }

  /** Select a character from a topology node while staying on the topology tab. */
  async function selectCharFromTopology(id) {
    const ch = characters.value.find((c) => c.id === id)
    if (!ch) return
    // Also updates the left list selection; keepTab stays on topology.
    await selectChar(ch, true)
  }

  /** Clear the selection when the topology canvas background is clicked. */
  function clearSelectionFromTopology() {
    currentChar.value = null
    roleCard.value = null
  }

  /** Load the selected character's latest profile. */
  async function loadRoleCard() {
    roleCard.value = null
    if (!currentChar.value) return
    try {
      roleCard.value = await fetchCharacterCard(currentChar.value.id)
    } catch (_) {
      roleCard.value = null
    }
    // The list's hasCard flag is a snapshot; align it with the authoritative profile call.
    if (currentChar.value) currentChar.value.hasCard = !!roleCard.value
  }

  /** Load the growth overview; a missing endpoint falls back to dashes. */
  async function loadGrowthOverview() {
    try {
      const r = await fetchGrowthOverview(projectId)
      const npcs = Array.isArray(r?.npcs) ? r.npcs : []
      const m = {}
      for (const n of npcs) {
        if (n && n.id != null) m[n.id] = n
      }
      growthMap.value = m
    } catch (_) {
      growthMap.value = {}
    }
  }

  /** Growth entry for a character, or null. */
  function growthOf(ch) {
    return (ch && growthMap.value[ch.id]) || null
  }

  /** Generate a profile by character id and refresh the list and selection. */
  async function generateOneById(id, label) {
    // Re-entry guard: every entry path can trigger a paid AI call.
    if (generatingMap[id]) return
    generatingMap[id] = true
    try {
      await generateCharacterCard(id)
      if (label) ElMessage.success(t('character.view.messages.generatedProfile', { label }))
      await loadChars()
      if (currentChar.value?.id === id) await loadRoleCard()
    } catch (e) {
      ElMessage.error(e.message || t('character.view.messages.generateFailed'))
    } finally {
      generatingMap[id] = false
    }
  }

  /** Generate one character's profile. */
  async function generateOne(row) {
    await generateOneById(
      row.id,
      t('character.view.quotedName', { name: row.name })
    )
  }

  /** Generate missing profiles serially, skipping characters that already have one. */
  async function generateAll() {
    // hasCard comes from the list endpoint.
    const pending = characters.value.filter((c) => !c.hasCard)
    const skipped = characters.value.length - pending.length
    // Nothing missing: stop before any AI call.
    if (pending.length === 0) {
      ElMessage.info(t('character.view.messages.allProfilesReady'))
      return
    }
    generatingAll.value = true
    let ok = 0
    for (const c of pending) {
      generatingMap[c.id] = true
      try {
        await generateCharacterCard(c.id)
        ok++
      } catch (e) {
        ElMessage.warning(
          t('character.view.messages.generateAllItemFailed', {
            name: t('character.view.quotedName', { name: c.name }),
            message: e.message
          })
        )
      } finally {
        generatingMap[c.id] = false
      }
    }
    generatingAll.value = false
    // Summarize successes and skipped characters.
    ElMessage.success(
      skipped > 0
        ? t('character.view.messages.generateAllDoneSkipped', {
            ok,
            total: pending.length,
            skipped
          })
        : t('character.view.messages.generateAllDone', {
            ok,
            total: pending.length
          })
    )
    await loadChars()
  }

  /** Delete a character after confirmation. */
  async function removeCharacter(row) {
    try {
      await ElMessageBox.confirm(
        t('character.view.messages.deleteCharacterConfirm', { name: row.name }),
        t('character.view.messages.deleteTitle'),
        { type: 'warning' }
      )
      await deleteCharacter(row.id)
      ElMessage.success(t('character.view.messages.deleted'))
      if (currentChar.value?.id === row.id) {
        currentChar.value = null
        roleCard.value = null
      }
      await loadChars()
    } catch (_) {
      /* Cancelled or failed. */
    }
  }

  // Location candidates come from the world's place table; free entry stays available.
  const locationOptions = ref([])
  async function loadLocationOptions() {
    try {
      const locs = await fetchWorldLocations(projectId)
      locationOptions.value = (locs || []).map((l) => l.name).filter(Boolean)
    } catch (_) {
      locationOptions.value = []
    }
  }

  // ===== AI cast generation =====
  /**
   * Prompts, roster design and idempotent persistence belong to worldgen_character_v1;
   * this side only creates the task, shows progress and refreshes the list.
   */
  const castDialog = ref(false)
  const castStarting = ref(false)
  const castTask = ref(null)
  const castError = ref('')
  let castPollTimer = null

  const castTaskStatus = computed(() => castTask.value?.status || '')
  /** Running, including task creation: disable every action except closing. */
  const castTaskRunning = computed(() => castStarting.value || castTaskStatus.value === 'running')
  const castNodes = computed(() => castTask.value?.nodes || [])
  const castDoneCount = computed(() => castNodes.value.filter((n) => n.status === 'succeeded').length)
  const castTotalCount = computed(() => castTask.value?.workflowNodeCount || castNodes.value.length)
  const castPercent = computed(() => {
    const total = castTotalCount.value
    if (!total) return castTaskRunning.value ? 5 : 0
    return Math.min(100, Math.round((castDoneCount.value / total) * 100))
  })
  const castCurrentLabel = computed(() => {
    const running = castNodes.value.find((n) => n.status === 'running')
    if (running) {
      return running.label
        ? t('character.view.cast.current.generatingWithLabel', { label: running.label })
        : t('character.view.cast.current.generating')
    }
    if (castTaskStatus.value === 'succeeded') return t('character.view.cast.current.done')
    if (castTaskStatus.value === 'failed') return t('character.view.cast.current.interrupted')
    if (castTaskStatus.value === 'canceled') return t('character.view.cast.current.canceled')
    if (castError.value) return t('character.view.cast.current.taskFailed')
    return castStarting.value
      ? t('character.view.cast.current.creating')
      : t('character.view.cast.current.ready')
  })
  const castStatusText = computed(() => {
    const s = castTaskStatus.value
    if (s === 'running') return t('character.view.cast.status.running')
    if (s === 'succeeded') return t('character.view.cast.status.succeeded')
    if (s === 'failed') return t('character.view.cast.status.failed')
    if (s === 'canceled') return t('character.view.cast.status.canceled')
    return castError.value
      ? t('character.view.cast.status.notStarted')
      : t('character.view.cast.status.pending')
  })
  const castErrorText = computed(() => {
    if (castError.value) return castError.value
    const failed = castNodes.value.find((n) => n.status === 'failed')
    return failed?.error || ''
  })

  /** Open the dialog and start immediately unless a task is already running. */
  function openAiCast() {
    castDialog.value = true
    if (!castTaskRunning.value && castTaskStatus.value !== 'succeeded') {
      startAiCast()
    }
  }

  /** Create the character workflow task and start polling. */
  async function startAiCast() {
    if (castTaskRunning.value) return
    castError.value = ''
    castTask.value = null
    castStarting.value = true
    try {
      const res = await createWorldgenTask({
        projectId,
        workflowCode: 'worldgen_character_v1',
        inputs: {},
        mode: 'worldview_only'
      })
      await refreshCastTask(res.taskId)
      startCastPolling(res.taskId)
    } catch (e) {
      castError.value = e.message || t('character.view.messages.castCreateFailed')
      ElMessage.error(castError.value)
    } finally {
      castStarting.value = false
    }
  }

  /** Start polling after stopping any previous timer. */
  function startCastPolling(taskId) {
    stopCastPolling()
    castPollTimer = setInterval(() => refreshCastTask(taskId), 2000)
  }
  /** Stop polling; terminal state, restart and unmount share this path. */
  function stopCastPolling() {
    if (castPollTimer) {
      clearInterval(castPollTimer)
      castPollTimer = null
    }
  }
  async function refreshCastTask(taskId) {
    try {
      const t = await fetchWorldgenTask(taskId)
      castTask.value = t
      if (t && (t.status === 'succeeded' || t.status === 'failed' || t.status === 'canceled')) {
        stopCastPolling()
        if (t.status === 'succeeded') {
          await loadChars()
          ElMessage.success(t('character.view.messages.castDone'))
        }
      }
      return t
    } catch (_) {
      return castTask.value
    }
  }

  // Always stop polling on unmount.
  onBeforeUnmount(stopCastPolling)

  return {
    // Selection and list
    characters,
    currentChar,
    typeFilter,
    filteredChars,
    charRefreshKey,
    generatingMap,
    generatingAll,
    infoTab,
    roleCard,
    growthMap,
    growthOf,
    // Loading and actions
    loadChars,
    selectChar,
    selectCharFromTopology,
    clearSelectionFromTopology,
    loadRoleCard,
    loadGrowthOverview,
    generateOne,
    generateOneById,
    generateAll,
    removeCharacter,
    locationOptions,
    loadLocationOptions,
    // AI cast (task state and the single poller)
    castDialog,
    castTaskStatus,
    castTaskRunning,
    castPercent,
    castDoneCount,
    castTotalCount,
    castCurrentLabel,
    castStatusText,
    castErrorText,
    openAiCast,
    startAiCast
  }
}
