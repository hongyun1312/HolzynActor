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
 * 模型供应商设置页的数据与动作（features/settings/composables）。
 *
 * <p><b>为什么抽出来</b>：ModelApiSettings 原本 1200+ 行，取数、批量导入、行内保存与模板混在一起。
 * 本 composable 只承担**页面数据与动作**：列表加载、供应商增删改与连通性测试、模型行内保存、
 * 「获取接口模型」→ 待导入面板 → 批量导入；视图只做渲染与装配，子组件用 props 拿数据、
 * 用 emit 上报动作，自身不发请求。</p>
 *
 * <p><b>纯提取</b>：函数体、默认值、提示文案与拆分前逐字一致；类别过滤、上下文容量草稿、折叠与
 * 待导入面板状态仍由本模块持有——它们与列表数据同生共死（每次重载都要重算/重置），
 * 拆到组件里会变成两份状态。</p>
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchModelApis,
  deleteModelApi,
  setDefaultModelApi,
  testSavedModelApi,
  addProviderModel,
  updateProviderModel,
  deleteProviderModel,
  setDefaultProviderModel,
  fetchRemoteProviderModels,
  testProviderModel
} from '@/shared/api'
import { ROLE_META, roleOrder, roleMeta, modelList, countByRole, formatCtx, parseCtx } from '../modelApiMeta'

/**
 * @param {object} props 页面 props（projectId / embedded / compact）
 * @param {(event: string) => void} emit 页面 emits（列表重载后 emit('changed')）
 * @returns {object} 列表数据、界面状态与动作（页面模板逐项绑定）
 */
export function useModelApiSettings(props, emit) {
  /** 是否项目空间模式（projectId 非空）：合并展示项目级 + 用户级 */
  const projectMode = computed(() => props.projectId != null && String(props.projectId) !== '')

  /** 按模型名猜类别（导入时给个合理默认，用户可当场改） */
  const EMBEDDING_NAME = /(embed|bge|gte-|m3e|jina|e5-|voyage|rerank)/i

  // ===== 列表状态 =====
  const list = ref([])
  const loading = ref(false)
  const testing = ref('')
  const fetching = ref('')
  const importing = ref('')

  /** 待导入面板：供应商 key -> { ids: string[], rows: [{name, checked, role, ctx}] } */
  const remote = reactive({})
  /** 折叠状态：供应商 key -> true 表示收起 */
  const collapsed = reactive({})
  /** 上下文容量输入草稿：`${供应商key}:${模型id}` -> 展示串（128K / 1M / 空） */
  const ctxDrafts = reactive({})
  /** 行内保存中的行：`${供应商key}:${模型id}` */
  const rowBusy = ref('')

  const providers = computed(() => list.value)

  /** 供应商稳定 key（项目级/用户级各用各的，避免 id 撞车） */
  function pkey(p) {
    return `${p?._scope || 'user'}:${p?.id}`
  }

  /** 组件模板里也直接用这个名字 */
  function providerKey(p) {
    return pkey(p)
  }

  /** 行（或当前页）对应的 projectId：项目级=项目 id，用户级/全局=null */
  function rowProjectId(row) {
    return row._projectId !== undefined ? row._projectId : props.projectId
  }

  // ===== 三类模型过滤（文本 / 向量 / 决策） =====

  /** 当前过滤类别；''=全部（默认）。点同一类别再次点击即取消过滤 */
  const roleFilter = ref('')

  /** 顶部类别条：全部 + 三类，各带当前可见总数 */
  const roleFilterOptions = computed(() => {
    const total = providers.value.reduce((n, p) => n + modelList(p).length, 0)
    const opts = [{ value: '', label: '全部模型', count: total, hint: '显示所有类别的模型行' }]
    for (const r of roleOrder) {
      opts.push({
        value: r,
        label: ROLE_META[r].label,
        count: providers.value.reduce((n, p) => n + countByRole(p, r), 0),
        hint: `${ROLE_META[r].label}：${ROLE_META[r].hint}`
      })
    }
    return opts
  })

  /** 类别条右侧提示：说明过滤状态 + 决策模型未配置时的回退行为 */
  const roleBarHint = computed(() => {
    if (!roleFilter.value) return '按类别过滤；决策模型未配置时判定层会回退到文本模型'
    return `仅显示「${roleMeta(roleFilter.value).label}」，再点一次取消过滤`
  })

  // ===== 上下文容量草稿 =====

  /** 某模型行的草稿 key */
  function ctxKey(p, m) {
    return `${pkey(p)}:${m?.id}`
  }

  /** 把服务端值同步进草稿（改完、拉完列表都调用；force=true 时覆盖用户正在输的内容） */
  function syncCtxDrafts() {
    for (const p of list.value) {
      for (const m of modelList(p)) {
        const k = ctxKey(p, m)
        ctxDrafts[k] = formatCtx(m.contextWindow)
      }
    }
  }

  /** 表格输入框回写草稿（子组件只上报按键，草稿仍由本模块持有） */
  function setCtxDraft(key, text) {
    ctxDrafts[key] = text
  }

  // ===== 折叠 / 待导入面板 =====

  function isCollapsed(p) {
    return !!collapsed[pkey(p)]
  }

  function toggleCollapsed(p) {
    collapsed[pkey(p)] = !collapsed[pkey(p)]
  }

  function remoteState(p) {
    return remote[pkey(p)]
  }

  /**
   * 待导入行：接口返回但该供应商下还没有的模型（同供应商同名模型不重复导入）。
   * @param {object} p 供应商
   * @returns {Array<object>} 行对象（与 remote[pkey].rows 同一引用，v-model 可直接改）
   */
  function remoteRows(p) {
    const st = remote[pkey(p)]
    if (!st) return []
    const existing = new Set(modelList(p).map((m) => m.name))
    return st.rows.filter((r) => !existing.has(r.name))
  }

  function remotePending(p) {
    return remoteRows(p).length
  }

  function remoteChecked(p) {
    return remoteRows(p).filter((r) => r.checked).length
  }

  function allChecked(p) {
    const rows = remoteRows(p)
    return rows.length > 0 && rows.every((r) => r.checked)
  }

  function toggleAll(p) {
    const next = !allChecked(p)
    for (const r of remoteRows(p)) r.checked = next
  }

  function closeRemote(p) {
    delete remote[pkey(p)]
  }

  // ===== 加载 =====

  /** 加载当前归属的供应商列表（项目模式并行加载项目级 + 用户级并合并）。 */
  async function loadList() {
    loading.value = true
    try {
      if (projectMode.value) {
        const [projectList, userList] = await Promise.all([fetchModelApis(props.projectId), fetchModelApis(null)])
        list.value = [
          ...(projectList || []).map((r) => ({ ...r, _scope: 'project', _projectId: props.projectId })),
          ...(userList || []).map((r) => ({ ...r, _scope: 'user', _projectId: null }))
        ]
      } else {
        list.value = (await fetchModelApis(null)) || []
      }
      syncCtxDrafts()
      emit('changed')
    } catch (e) {
      ElMessage.error(e.message || '加载失败')
    } finally {
      loading.value = false
    }
  }

  // ==================== 供应商动作 ====================

  /** 供应商整体连通性测试（用默认文本模型发一次最小对话） */
  async function handleTestProvider(row) {
    testing.value = pkey(row)
    try {
      const r = await testSavedModelApi(row.id, rowProjectId(row))
      if (r.connected) ElMessage.success(`连接成功（${r.method}，耗时 ${r.latencyMs}ms）`)
      else ElMessage.error(r.message || '连接失败')
    } catch (e) {
      ElMessage.error(e.message || '测试失败')
    } finally {
      testing.value = ''
    }
  }

  /** 设为默认供应商（同归属互斥） */
  async function handleSetDefault(row) {
    try {
      await setDefaultModelApi(row.id, rowProjectId(row))
      ElMessage.success(`已将「${row.name}」设为默认供应商`)
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || '设置失败')
    }
  }

  /** 删除供应商（二次确认；其下模型一并删除） */
  async function handleDeleteProvider(row) {
    try {
      await ElMessageBox.confirm(
        `确认删除供应商「${row.name}」？其下 ${(row.models || []).length} 个模型会一起删除，且不可恢复。`,
        '删除确认',
        { type: 'warning' }
      )
    } catch (_) {
      return
    }
    try {
      await deleteModelApi(row.id, rowProjectId(row))
      ElMessage.success('删除成功')
      delete remote[pkey(row)]
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || '删除失败')
    }
  }

  /** 供应商「⋯」菜单命令 */
  function handleProviderCommand(cmd, row) {
    if (cmd === 'default') handleSetDefault(row)
    else if (cmd === 'delete') handleDeleteProvider(row)
  }

  // ==================== 模型：行内编辑 ====================

  /**
   * 行内改参数（类别 / 上下文 / 启停）：整行回传，后端按"null=不改"合并。
   * @param {object} p 供应商
   * @param {object} m 模型行
   * @param {object} patch 要改的字段（role / contextWindow / enabled）
   */
  async function patchModel(p, m, patch) {
    const busyKey = ctxKey(p, m)
    if (rowBusy.value) return
    rowBusy.value = busyKey
    try {
      await updateProviderModel(
        p.id,
        m.id,
        {
          name: m.name,
          role: patch.role || m.role || 'text',
          isDefault: m.isDefault === 1,
          enabled: patch.enabled !== undefined ? patch.enabled : m.enabled !== 0,
          remark: m.remark || '',
          contextWindow: patch.contextWindow !== undefined ? patch.contextWindow : m.contextWindow || 0
        },
        rowProjectId(p)
      )
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || '保存失败')
      await loadList()
    } finally {
      rowBusy.value = ''
    }
  }

  /** 行内改类别 */
  async function handleRoleChange(p, m, role) {
    if (!role || role === (m.role || 'text')) return
    await patchModel(p, m, { role })
  }

  /** 行内改上下文容量（输入串 → tokens；非法输入回退原值并提示） */
  async function handleCtxChange(p, m, text) {
    const k = ctxKey(p, m)
    const n = parseCtx(text)
    if (n === null) {
      ElMessage.warning('上下文容量填数字即可，可用 128K / 1M 写法')
      ctxDrafts[k] = formatCtx(m.contextWindow)
      return
    }
    if ((m.contextWindow || 0) === n) {
      ctxDrafts[k] = formatCtx(n)
      return
    }
    await patchModel(p, m, { contextWindow: n })
  }

  /** 行内启用/停用 */
  async function handleToggleModel(p, m, enabled) {
    await patchModel(p, m, { enabled: !!enabled })
  }

  /** 模型「⋯」菜单命令（「编辑名称 / 备注」由页面先分派到弹窗） */
  function handleModelCommand(cmd, p, m) {
    if (cmd === 'test') handleTestModel(p, m)
    else if (cmd === 'default') handleSetDefaultModel(p, m)
    else if (cmd === 'delete') handleDeleteModel(p, m)
  }

  /** 设为该类别下的默认模型 */
  async function handleSetDefaultModel(p, m) {
    try {
      await setDefaultProviderModel(p.id, m.id, rowProjectId(p))
      ElMessage.success(`「${m.name}」已设为${roleMeta(m.role).label}的默认`)
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || '设置失败')
    }
  }

  /** 测试某个具体模型 */
  async function handleTestModel(p, m) {
    try {
      const r = await testProviderModel(p.id, m.id, rowProjectId(p))
      if (r.connected) ElMessage.success(`「${m.name}」连接成功（耗时 ${r.latencyMs}ms）`)
      else ElMessage.error(r.message || '连接失败')
    } catch (e) {
      ElMessage.error(e.message || '测试失败')
    }
  }

  /** 删除模型（二次确认） */
  async function handleDeleteModel(p, m) {
    try {
      await ElMessageBox.confirm(`确认删除模型「${m.name}」？`, '删除确认', { type: 'warning' })
    } catch (_) {
      return
    }
    try {
      await deleteProviderModel(p.id, m.id, rowProjectId(p))
      ElMessage.success('删除成功')
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || '删除失败')
    }
  }

  // ==================== 获取接口模型 → 待导入列表 ====================

  /**
   * 「获取接口模型」：拉到后在该供应商卡片里展开待导入列表（旧版是拉完直接弹"添加模型"窗，
   * 用户反馈"获取成功后还是会重复打开新增页面"——现在不再弹窗）。
   * @param {object} p 供应商
   */
  async function handleFetchRemote(p) {
    const key = pkey(p)
    fetching.value = key
    try {
      const ids = (await fetchRemoteProviderModels(p.id, rowProjectId(p))) || []
      const existing = new Set(modelList(p).map((m) => m.name))
      // 保留用户已经在这个面板里改过/勾过的行（重复点「获取」不重置选择）
      const prev = remote[key]
      const prevByName = new Map((prev?.rows || []).map((r) => [r.name, r]))
      remote[key] = {
        ids,
        rows: ids
          .filter((name) => !existing.has(name))
          .map(
            (name) =>
              prevByName.get(name) || {
                name,
                checked: true,
                role: guessRole(name),
                ctx: ''
              }
          )
      }
      if (!ids.length) {
        ElMessage.warning('该接口没有返回模型列表，可点「添加模型」手动填')
      } else if (!remotePending(p)) {
        ElMessage.info(`接口返回 ${ids.length} 个模型，都已在列表里了`)
      } else {
        ElMessage.success(`接口返回 ${ids.length} 个模型，其中 ${remotePending(p)} 个待添加`)
      }
    } catch (e) {
      ElMessage.error(e.message || '获取模型列表失败')
    } finally {
      fetching.value = ''
    }
  }

  /**
   * 按模型名猜类别（只用于导入时的默认值）。
   * @param {string} name 模型名
   * @returns {string} text / embedding
   */
  function guessRole(name) {
    return EMBEDDING_NAME.test(name || '') ? 'embedding' : 'text'
  }

  /**
   * 批量添加勾选的模型（逐个 POST；主键在服务端生成，没有批量端点）。
   * @param {object} p 供应商
   */
  async function handleImport(p) {
    const st = remote[pkey(p)]
    if (!st) return
    const picked = remoteRows(p).filter((r) => r.checked)
    if (!picked.length) {
      ElMessage.warning('请先勾选要添加的模型')
      return
    }
    importing.value = pkey(p)
    let ok = 0
    let lastError = ''
    for (const r of picked) {
      const ctx = parseCtx(r.ctx)
      if (ctx === null) {
        lastError = `「${r.name}」上下文容量格式不对`
        continue
      }
      try {
        await addProviderModel(
          p.id,
          {
            name: r.name,
            role: r.role || 'text',
            isDefault: false,
            enabled: true,
            remark: '',
            contextWindow: ctx
          },
          rowProjectId(p)
        )
        ok += 1
        st.rows = st.rows.filter((x) => x.name !== r.name)
      } catch (e) {
        lastError = e.message || '添加失败'
      }
    }
    importing.value = ''
    await loadList()
    if (ok) ElMessage.success(`已添加 ${ok} 个模型`)
    if (lastError) ElMessage.error(`部分未添加：${lastError}`)
    // 全部添加成功就收起待导入面板（列表里已经能看到这些模型了，留着只会占地方）；
    // 有失败项时保留面板，方便改完再试。
    if (ok && !lastError) closeRemote(p)
  }

  onMounted(loadList)

  return {
    // 列表 / 归属
    list,
    providers,
    loading,
    projectMode,
    rowProjectId,
    providerKey,
    // 类别过滤
    roleFilter,
    roleFilterOptions,
    roleBarHint,
    // 行内状态
    rowBusy,
    ctxDrafts,
    setCtxDraft,
    // 折叠 / 待导入面板
    isCollapsed,
    toggleCollapsed,
    remoteState,
    remoteRows,
    remotePending,
    remoteChecked,
    allChecked,
    toggleAll,
    closeRemote,
    // 供应商动作（loading 标记 + 动作）
    testing,
    fetching,
    importing,
    handleTestProvider,
    handleProviderCommand,
    handleFetchRemote,
    handleImport,
    // 模型行内动作
    handleRoleChange,
    handleCtxChange,
    handleToggleModel,
    handleModelCommand,
    // 重载（供应商弹窗保存后也要用）
    loadList
  }
}
