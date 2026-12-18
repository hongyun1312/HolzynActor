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
 * Resident list, filters, sorting, paging, stats, environment summary and CRUD.
 *
 * The edit form lives in CrowdResidentDialog; this composable only tracks which row is
 * open and the saving state, and accepts the cleaned save payload.
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { t } from '@/i18n'
import {
  fetchOrdinaryNpcs,
  createOrdinaryNpc,
  updateOrdinaryNpc,
  deleteOrdinaryNpc,
  batchDeleteOrdinaryNpcs,
  fetchOrdinaryNpcStats,
  fetchOrdinaryNpcEnvSummary,
  fetchWorldLocations
} from '@/shared/api'
import { unique } from '../crowdMeta'

/** Resident state and actions for one project. */
export function useCrowdResidents(projectId) {
  // ===== List, filters, sorting and paging =====
  const list = ref([])
  const loading = ref(false)
  const total = ref(0)
  const page = ref(1)
  const size = ref(20)
  const selection = ref([])
  const filters = reactive({
    gender: '',
    race: '',
    subRace: '',
    affiliation: '',
    occupation: '',
    location: '',
    ageMin: null,
    ageMax: null,
    keyword: ''
  })
  const sortState = reactive({ sortBy: '', sortDir: 'asc' })

  // ===== Stats and environment =====
  const stats = ref({})
  const envSummary = ref('')
  /** World location names; existing resident locations supply the other half of the filter. */
  const worldLocationNames = ref([])

  // ===== Edit dialog; form state lives in CrowdResidentDialog =====
  const editDialog = reactive({ visible: false, mode: 'create', resident: null, editingId: null })
  const editSaving = ref(false)

  /** Top five affiliations, excluding blank values. */
  const topAffiliations = computed(() => {
    const by = stats.value.byAffiliation || {}
    return Object.entries(by)
      .filter(([name, cnt]) => name != null && String(name).trim() && Number(cnt) > 0)
      .sort((a, b) => b[1] - a[1])
      .slice(0, 5)
  })

  // Location candidates: world locations first, then existing resident locations.
  const locationOptions = computed(() =>
    unique([...worldLocationNames.value, ...list.value.map((r) => r.location).filter(Boolean)])
  )

  /** Load world locations; failures fall back to existing resident locations. */
  async function loadWorldLocations() {
    try {
      const locs = await fetchWorldLocations(projectId)
      worldLocationNames.value = (locs || []).map((l) => l.name).filter(Boolean)
    } catch (_) {
      worldLocationNames.value = []
    }
  }

  // ==================== List ====================

  /** Load one page with filters and sorting. */
  async function loadPage() {
    loading.value = true
    try {
      const params = { page: page.value, size: size.value }
      for (const [k, v] of Object.entries(filters)) {
        if (v !== '' && v !== null && v !== undefined) params[k] = v
      }
      if (sortState.sortBy) {
        params.sortBy = sortState.sortBy
        params.sortDir = sortState.sortDir
      }
      const res = await fetchOrdinaryNpcs(projectId, params)
      list.value = res.list || []
      total.value = res.total || 0
      page.value = res.page || 1
      selection.value = []
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.residents.loadFailed'))
    } finally {
      loading.value = false
    }
  }

  /** Load stats. */
  async function loadStats() {
    try {
      stats.value = (await fetchOrdinaryNpcStats(projectId)) || {}
    } catch (_) {
      stats.value = {}
    }
  }

  /** Load the environment summary. */
  async function loadEnv() {
    try {
      const res = await fetchOrdinaryNpcEnvSummary(projectId)
      envSummary.value = res?.summary || ''
    } catch (_) {
      envSummary.value = ''
    }
  }

  // ==================== Filters and sorting ====================

  /** Clear the subrace when the race filter changes, then query. */
  function onRaceFilterChange() {
    if (!filters.race) filters.subRace = ''
    search()
  }

  /** Query from the first page. */
  function search() {
    page.value = 1
    loadPage()
  }

  /** Reset filters and sorting. */
  function resetFilter() {
    Object.assign(filters, {
      gender: '',
      race: '',
      subRace: '',
      affiliation: '',
      occupation: '',
      location: '',
      ageMin: null,
      ageMax: null,
      keyword: ''
    })
    sortState.sortBy = ''
    sortState.sortDir = 'asc'
    page.value = 1
    loadPage()
  }

  function onSizeChange(s) {
    size.value = s
    page.value = 1
    loadPage()
  }

  function onPageChange(p) {
    page.value = p
    loadPage()
  }

  /** Replace the whole filter object. */
  function updateFilters(next) {
    Object.assign(filters, next)
  }

  /** Table selection changed. */
  function onSelectionChange(sel) {
    selection.value = sel
  }

  /** Map column sorting to the backend sortBy/sortDir whitelist. */
  function onSortChange({ prop, order }) {
    if (!prop || !order) {
      sortState.sortBy = ''
      sortState.sortDir = 'asc'
    } else {
      sortState.sortBy = prop
      sortState.sortDir = order === 'descending' ? 'desc' : 'asc'
    }
    search()
  }

  // ==================== CRUD ====================

  /** Open the create dialog. */
  function openCreate() {
    editDialog.mode = 'create'
    editDialog.resident = null
    editDialog.editingId = null
    editDialog.visible = true
  }

  /** Open the edit dialog for a row. */
  function openEdit(row) {
    editDialog.mode = 'edit'
    editDialog.resident = row
    editDialog.editingId = row.id
    editDialog.visible = true
  }

  /** Save a create or edit payload from CrowdResidentDialog. */
  async function saveEdit(data) {
    editSaving.value = true
    try {
      if (editDialog.mode === 'create') {
        await createOrdinaryNpc(projectId, data)
        ElMessage.success(t('crowd.messages.residents.added'))
      } else {
        await updateOrdinaryNpc(editDialog.editingId, data)
        ElMessage.success(t('crowd.messages.residents.updated'))
      }
      editDialog.visible = false
      await loadPage()
      await loadStats()
      await loadEnv()
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.residents.saveFailed'))
    } finally {
      editSaving.value = false
    }
  }

  /** Delete one resident. */
  async function doDelete(row) {
    try {
      await ElMessageBox.confirm(
        t('crowd.messages.residents.deleteConfirm', { name: row.name }),
        t('crowd.messages.residents.deleteTitle'),
        { type: 'warning' }
      )
    } catch (_) {
      return
    }
    try {
      await deleteOrdinaryNpc(row.id)
      ElMessage.success(t('crowd.messages.residents.deleted'))
      await loadPage()
      await loadStats()
      await loadEnv()
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.residents.deleteFailed'))
    }
  }

  /** Delete the selected residents. */
  async function doBatchDelete() {
    const names = selection.value.map((r) => r.name).join(t('common.text.listSeparator'))
    try {
      await ElMessageBox.confirm(
        t('crowd.messages.residents.batchDeleteConfirm', { count: selection.value.length, names }),
        t('crowd.messages.residents.batchDeleteTitle'),
        { type: 'warning' }
      )
    } catch (_) {
      return
    }
    try {
      const res = await batchDeleteOrdinaryNpcs(
        projectId,
        selection.value.map((r) => r.id)
      )
      ElMessage.success(t('crowd.messages.residents.batchDeleted', { count: res.deleted || 0 }))
      await loadPage()
      await loadStats()
      await loadEnv()
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.residents.batchDeleteFailed'))
    }
  }

  return {
    list,
    loading,
    total,
    page,
    size,
    selection,
    filters,
    stats,
    envSummary,
    topAffiliations,
    locationOptions,
    editDialog,
    editSaving,
    loadWorldLocations,
    loadPage,
    loadStats,
    loadEnv,
    onRaceFilterChange,
    search,
    resetFilter,
    onSizeChange,
    onPageChange,
    updateFilters,
    onSelectionChange,
    onSortChange,
    openCreate,
    openEdit,
    saveEdit,
    doDelete,
    doBatchDelete
  }
}
