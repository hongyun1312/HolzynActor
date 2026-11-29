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
 * 普通型人群页：列表 / 筛选 / 排序 / 分页 / 统计 / 环境摘要 / 增删改（features/crowd/composables）。
 *
 * <p>纯提取自 CrowdView.vue：请求参数、刷新顺序（列表→统计→环境）与提示文案逐字保留。</p>
 *
 * <p>弹窗的表单状态不在这里：编辑表单由 CrowdResidentDialog 自持，本 composable 只保留「打开哪一行」
 * （editDialog.resident / editingId）与保存态；保存动作接收子组件 emit 的已清洗 payload。</p>
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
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

/**
 * @param {string|number} projectId 项目 ID
 * @returns 列表/筛选/分页/统计/环境的响应式状态与动作
 */
export function useCrowdResidents(projectId) {
  // ===== 列表 / 筛选 / 排序 / 分页 =====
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

  // ===== 统计 / 环境 =====
  const stats = ref({})
  const envSummary = ref('')
  /** 世界观地点表（所在地候选的一半；另一半是既有居民的自由文本） */
  const worldLocationNames = ref([])

  // ===== 编辑弹窗（只存打开哪一行；表单状态在 CrowdResidentDialog 内） =====
  const editDialog = reactive({ visible: false, mode: 'create', resident: null, editingId: null })
  const editSaving = ref(false)

  /** 归属分布 Top 5（剔除空归属：未填这一栏的居民不该占一个没有文字的空 chip）。 */
  const topAffiliations = computed(() => {
    const by = stats.value.byAffiliation || {}
    return Object.entries(by)
      .filter(([name, cnt]) => name != null && String(name).trim() && Number(cnt) > 0)
      .sort((a, b) => b[1] - a[1])
      .slice(0, 5)
  })

  // ：所在地候选 = 世界观地点表优先 + 既有居民自由文本兜底（可自由输入；保存时后端归一到地点表）
  const locationOptions = computed(() =>
    unique([...worldLocationNames.value, ...list.value.map((r) => r.location).filter(Boolean)])
  )

  /** 加载世界观地点表作为所在地候选（失败静默，回退既有居民地点）。 */
  async function loadWorldLocations() {
    try {
      const locs = await fetchWorldLocations(projectId)
      worldLocationNames.value = (locs || []).map((l) => l.name).filter(Boolean)
    } catch (_) {
      worldLocationNames.value = []
    }
  }

  // ==================== 列表 ====================

  /** 加载分页列表（带筛选 + 排序）。 */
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
      ElMessage.error(e.message || '加载居民失败')
    } finally {
      loading.value = false
    }
  }

  /** 加载统计（总数/主次分类字段分布/归属分布）。 */
  async function loadStats() {
    try {
      stats.value = (await fetchOrdinaryNpcStats(projectId)) || {}
    } catch (_) {
      stats.value = {}
    }
  }

  /** 加载环境摘要。 */
  async function loadEnv() {
    try {
      const res = await fetchOrdinaryNpcEnvSummary(projectId)
      envSummary.value = res?.summary || ''
    } catch (_) {
      envSummary.value = ''
    }
  }

  // ==================== 筛选 / 排序 ====================

  /** 切换种族筛选：清空次级种族后查询。 */
  function onRaceFilterChange() {
    if (!filters.race) filters.subRace = ''
    search()
  }

  /** 查询（回到第一页）。 */
  function search() {
    page.value = 1
    loadPage()
  }

  /** 重置筛选与排序。 */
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

  /** 筛选栏回写：整份替换（子组件只读 props.filters，不就地改 props）。 */
  function updateFilters(next) {
    Object.assign(filters, next)
  }

  /** 表格勾选变化（批量删除按钮的计数与目标行）。 */
  function onSelectionChange(sel) {
    selection.value = sel
  }

  /** 列排序（el-table sortable="custom"）：映射到后端 sortBy/sortDir 白名单。 */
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

  // ==================== 增删改 ====================

  /** 打开新增居民对话框（当前页无入口，保留供后续工具栏使用）。 */
  function openCreate() {
    editDialog.mode = 'create'
    editDialog.resident = null
    editDialog.editingId = null
    editDialog.visible = true
  }

  /** 打开编辑居民对话框（回显含次级种族）。 */
  function openEdit(row) {
    editDialog.mode = 'edit'
    editDialog.resident = row
    editDialog.editingId = row.id
    editDialog.visible = true
  }

  /** 新增/编辑保存（payload 由 CrowdResidentDialog 按原口径清洗后传入）。 */
  async function saveEdit(data) {
    editSaving.value = true
    try {
      if (editDialog.mode === 'create') {
        await createOrdinaryNpc(projectId, data)
        ElMessage.success('居民已新增')
      } else {
        await updateOrdinaryNpc(editDialog.editingId, data)
        ElMessage.success('居民已更新')
      }
      editDialog.visible = false
      await loadPage()
      await loadStats()
      await loadEnv()
    } catch (e) {
      ElMessage.error(e.message || '保存失败')
    } finally {
      editSaving.value = false
    }
  }

  /** 删除单个居民。 */
  async function doDelete(row) {
    try {
      await ElMessageBox.confirm(`确认删除居民「${row.name}」？`, '删除确认', { type: 'warning' })
    } catch (_) {
      return
    }
    try {
      await deleteOrdinaryNpc(row.id)
      ElMessage.success('已删除')
      await loadPage()
      await loadStats()
      await loadEnv()
    } catch (e) {
      ElMessage.error(e.message || '删除失败')
    }
  }

  /** 批量删除。 */
  async function doBatchDelete() {
    const names = selection.value.map((r) => r.name).join('、')
    try {
      await ElMessageBox.confirm(`确认删除选中的 ${selection.value.length} 名居民（${names}）？`, '批量删除确认', {
        type: 'warning'
      })
    } catch (_) {
      return
    }
    try {
      const res = await batchDeleteOrdinaryNpcs(
        projectId,
        selection.value.map((r) => r.id)
      )
      ElMessage.success(`已删除 ${res.deleted || 0} 名居民`)
      await loadPage()
      await loadStats()
      await loadEnv()
    } catch (e) {
      ElMessage.error(e.message || '批量删除失败')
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
