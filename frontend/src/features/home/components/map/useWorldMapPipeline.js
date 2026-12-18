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

// Map data and side effects for the world map. The renderer is passed in by getter and its
// lifecycle stays with the component; this module never creates or destroys it.

import { computed, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  fetchLayoutOverrides,
  fetchMapActors,
  fetchMapBundle,
  fetchMapOverview,
  generateWorldMap,
  mapStreamUrl,
  saveLayoutEdits
} from '@/shared/api/worldMapPipeline'
import { getPlayer } from '@/shared/api/player'

/** Create the map data pipeline from getters so no stale values are captured. */
export function useWorldMapPipeline(options) {
  const { projectId, renderer, roadGrades, projectNpcs, onReady } = options
  const { t } = useI18n()

  const loading = ref(true)
  const starting = ref(false)
  const busy = ref(false)
  const stageIndex = ref(0)
  const stageName = ref('')
  const percent = ref(0)
  const logs = ref([])
  const error = ref('')
  const ambientText = ref('')
  const state = reactive({ overview: null, bundle: null })
  // ---- Layout editing (drag and rotate drafts) ----
  const editState = reactive({ on: false, drafts: [], selected: null })
  const editBusy = ref(false)
  const editMsg = ref('')
  const editErrors = ref([])
  const layoutRevision = ref(0)
  let source = null
  let actorTimer = null
  let disposed = false

  const overview = computed(() => state.overview)
  const bundle = computed(() => state.bundle)
  const stats = computed(() => state.overview?.stats || {})

  /** Player presence snapshot, or null before loading. */
  const player = ref(null)

  /** Weather, tide and temperature line; seasons stay in the macro snapshot. */
  function ambientLabel(a) {
    if (!a) return ''
    const bits = []
    if (a.weatherName) bits.push(a.weatherName)
    if (a.tideName) bits.push(t('home.map.ambient.tide', { tide: a.tideName }))
    if (Number.isFinite(Number(a.temperatureC))) bits.push(`${Math.round(Number(a.temperatureC))}℃`)
    return bits.join(' · ')
  }

  // ==================== Data ====================

  /** Load the overview and, when ready, the render bundle. */
  async function load() {
    loading.value = true
    error.value = ''
    try {
      const ov = await fetchMapOverview(projectId())
      state.overview = ov || null
      if (ov && ov.status === 'running') {
        busy.value = true
        openStream()
      }
      if (ov && ov.status === 'ready') await loadBundle()
    } catch (e) {
      error.value = e?.message || t('home.map.errors.loadFailed')
    } finally {
      loading.value = false
    }
  }

  /** Load the render bundle into the stage. */
  async function loadBundle() {
    const data = await fetchMapBundle(projectId())
    state.bundle = data || null
    const stage = renderer()
    if (!stage || !data) return
    stage.setBundle(data)
    await stage.setTerrain(data.overview?.terrainUrl || state.overview?.terrainUrl)
    // Debug grade filters survive regeneration.
    stage.setRoadGrades(roadGrades())
    stage.fitToSettlement()
    // Character positions come from schedules; only an empty schedule uses the old projection.
    if (!(data.characters || []).length) projectNpcs()
    ambientText.value = ambientLabel(data.ambient)
    // Poll actor snapshots every five seconds.
    startActorPolling()
    // Layout revision used as the optimistic lock when saving.
    try {
      const ov = await fetchLayoutOverrides(projectId())
      layoutRevision.value = Number(ov?.revision) || 0
    } catch {
      layoutRevision.value = 0
    }
    onReady?.(data.overview || state.overview)
  }

  // ==================== Actor snapshots ====================

  /** Poll character snapshots silently. */
  async function pollActors() {
    if (!renderer() || disposed) return
    try {
      const data = await fetchMapActors(projectId())
      if (data) renderer()?.applyActorSnapshot(data)
    } catch {
      // Retry on the next poll.
    }
    await pollPlayer()
  }

  /** Poll the player avatar; missing avatars clear the marker on the stage. */
  async function pollPlayer() {
    if (!renderer() || disposed) return
    try {
      const snapshot = await getPlayer(projectId())
      player.value = snapshot || null
      const avatar = snapshot?.present ? snapshot.avatar : null
      renderer()?.applyPlayer(avatar ? { x: avatar.x, z: avatar.y, name: avatar.name } : null)
    } catch {
      // A failed read does not affect the map.
    }
  }

  /** Refresh the player after an action. */
  async function refreshPlayer() {
    await pollPlayer()
  }

  /** Start actor polling once. */
  function startActorPolling() {
    if (actorTimer) return
    actorTimer = setInterval(pollActors, 5000)
    pollActors()
  }

  /** Stop actor polling. */
  function stopActorPolling() {
    if (actorTimer) {
      clearInterval(actorTimer)
      actorTimer = null
    }
  }

  // ==================== Layout editing ====================

  /** Mirror the stage's edit snapshot. */
  function applyEditSnapshot(snap) {
    editState.on = !!snap?.on
    editState.drafts = snap?.drafts || []
    editState.selected = snap?.selected || null
  }

  /** Toggle edit mode; turning it off discards drafts. */
  function toggleEdit() {
    if (!renderer()) return
    if (editState.on) {
      renderer()?.setEditMode(false)
      editMsg.value = ''
      editErrors.value = []
      return
    }
    editMsg.value = ''
    editErrors.value = []
    renderer()?.setEditMode(true)
  }

  /** Rotate the selected building. */
  function rotateSel(deg) {
    renderer()?.rotateSelected(deg)
  }

  /** Reset the selected building. */
  function resetSel() {
    renderer()?.resetSelected()
  }

  /** Discard all drafts and leave edit mode. */
  function discardEdits() {
    editMsg.value = ''
    editErrors.value = []
    renderer()?.setEditMode(false)
  }

  /** Submit all edits as one batch and show each rejection reason. */
  async function saveEdits() {
    if (!renderer()) return
    const edits = renderer()?.draftEdits() || []
    if (!edits.length) {
      editMsg.value = t('home.map.errors.noChanges')
      return
    }
    editBusy.value = true
    editMsg.value = ''
    editErrors.value = []
    try {
      const res = await saveLayoutEdits(projectId(), {
        baseRevision: layoutRevision.value,
        edits
      })
      if (res && res.ok) {
        editMsg.value = t('home.map.errors.saved', {
          count: (res.applied || []).length
        })
        layoutRevision.value = Number(res.revision) || layoutRevision.value
        editState.drafts = []
        editState.selected = null
        renderer()?.setEditMode(false)
        await loadBundle()
      } else {
        editErrors.value = res?.rejected || []
        editMsg.value = res?.error || t('home.map.errors.rejected')
      }
    } catch (e) {
      editMsg.value = e?.message || t('home.map.errors.saveFailed')
    } finally {
      editBusy.value = false
    }
  }

  // ==================== Generation ====================

  /** Trigger background generation; the same seed produces the same map. */
  async function generate(seed) {
    starting.value = true
    error.value = ''
    try {
      const body = Number.isFinite(Number(seed)) ? { seed: Number(seed) } : {}
      percent.value = 0
      stageIndex.value = 0
      logs.value = []
      busy.value = true
      openStream()
      await generateWorldMap(projectId(), body)
    } catch (e) {
      busy.value = false
      error.value = e?.message || t('home.map.errors.generateFailed')
    } finally {
      starting.value = false
    }
  }

  /** Regenerate with a new seed. */
  function regenerate() {
    const seed = 20260000 + Math.floor(Math.random() * 9999)
    generate(seed)
  }

  // ==================== SSE ====================

  /** Subscribe to generation progress. */
  function openStream() {
    closeStream()
    const es = new EventSource(mapStreamUrl(projectId()))
    source = es
    es.addEventListener('stage', (e) => {
      const d = parse(e)
      if (!d) return
      stageIndex.value = Math.max(0, (Number(d.index) || 1) - 1)
      stageName.value = d.name || d.stage || ''
      if (Number.isFinite(Number(d.percent))) percent.value = Number(d.percent)
    })
    es.addEventListener('progress', (e) => {
      const d = parse(e)
      if (!d) return
      if (Number.isFinite(Number(d.percent))) percent.value = Number(d.percent)
      if (d.message) pushLog(d.message)
    })
    es.addEventListener('log', (e) => {
      const d = parse(e)
      if (d?.message) pushLog(d.message)
    })
    es.addEventListener('result', async (e) => {
      const d = parse(e)
      percent.value = 100
      busy.value = false
      closeStream()
      if (d) state.overview = d
      try {
        await loadBundle()
      } catch (err) {
        error.value = err?.message || t('home.map.errors.bundleFailed')
      }
    })
    es.addEventListener('error', (e) => {
      // Transport errors carry no data; they are ignored after our own close.
      const d = parse(e)
      if (!d) return
      busy.value = false
      closeStream()
      error.value = d.message || t('home.map.errors.generationFailed')
    })
  }

  /** Close the stream explicitly because EventSource reconnects on server close. */
  function closeStream() {
    if (source) {
      source.close()
      source = null
    }
  }

  /** Parse an SSE payload, falling back to plain text. */
  function parse(e) {
    const raw = e?.data
    if (raw == null || raw === '') return null
    try {
      return JSON.parse(raw)
    } catch {
      return { message: String(raw) }
    }
  }

  /** Keep only the last four log lines. */
  function pushLog(msg) {
    const line = String(msg || '').trim()
    if (!line) return
    logs.value = [...logs.value.slice(-3), line]
  }

  // ==================== Project switch and disposal ====================

  /** Switch projects: drop streams and reset the previous map without loading. */
  function resetProject() {
    closeStream()
    stopActorPolling()
    busy.value = false
    state.bundle = null
    state.overview = null
    player.value = null
    editState.on = false
    editState.drafts = []
    editState.selected = null
  }

  /** Stop timers and streams; the component destroys the renderer. */
  function dispose() {
    disposed = true
    stopActorPolling()
    closeStream()
  }

  /** Whether this pipeline was disposed. */
  function isDisposed() {
    return disposed
  }

  return {
    loading,
    starting,
    busy,
    stageIndex,
    stageName,
    percent,
    logs,
    error,
    ambientText,
    overview,
    bundle,
    stats,
    player,
    refreshPlayer,
    editState,
    editBusy,
    editMsg,
    editErrors,
    load,
    applyEditSnapshot,
    toggleEdit,
    rotateSel,
    resetSel,
    discardEdits,
    saveEdits,
    generate,
    regenerate,
    resetProject,
    dispose,
    isDisposed
  }
}
