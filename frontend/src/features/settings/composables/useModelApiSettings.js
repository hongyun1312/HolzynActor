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
 * Data and actions for the model provider page.
 *
 * Extracted because the page had grown past 1200 lines with fetching, bulk import,
 * inline saving and template mixed together. This composable owns page data and actions
 * only: list loading, provider create, update, delete and connectivity test, inline model
 * saving, and the fetch endpoint models, pending list and bulk import flow. Views render
 * and wire props and emits, and never issue requests themselves.
 *
 * The extraction kept behaviour identical. Role filtering, the context window drafts and
 * the pending panel state stay here because they live and die with the list data, since
 * every reload resets them; splitting them into components would create a second copy.
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { t } from '@/i18n'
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
import { roleOrder, roleLabel, roleHint, modelList, countByRole, formatCtx, parseCtx } from '../modelApiMeta'

/**
 * @param {object} props page props (projectId / embedded / compact)
 * @param {(event: string) => void} emit page emits, `changed` after every list reload
 * @returns {object} list data, view state and actions bound one by one by the template
 */
export function useModelApiSettings(props, emit) {
  /** Project mode when projectId is set: project level and user level are merged */
  const projectMode = computed(() => props.projectId != null && String(props.projectId) !== '')

  /** Guess a role from the model name so imports get a sensible default the user can change */
  const EMBEDDING_NAME = /(embed|bge|gte-|m3e|jina|e5-|voyage|rerank)/i

  // List state
  const list = ref([])
  const loading = ref(false)
  const testing = ref('')
  const fetching = ref('')
  const importing = ref('')

  /** Pending panel: provider key to `{ ids, rows: [{ name, checked, role, ctx }] }` */
  const remote = reactive({})
  /** Collapse state: provider key to true when collapsed */
  const collapsed = reactive({})
  /** Context window drafts: `${providerKey}:${modelId}` to the display string */
  const ctxDrafts = reactive({})
  /** Row currently saving inline: `${providerKey}:${modelId}` */
  const rowBusy = ref('')

  const providers = computed(() => list.value)

  /** Stable provider key, so project level and user level ids cannot collide */
  function pkey(p) {
    return `${p?._scope || 'user'}:${p?.id}`
  }

  /** Template facing alias for pkey */
  function providerKey(p) {
    return pkey(p)
  }

  /** Project id for a row: the project id for project rows, null for user level */
  function rowProjectId(row) {
    return row._projectId !== undefined ? row._projectId : props.projectId
  }

  // Role filter: text, embedding and decision

  /** Active role filter, empty means all; clicking the active role clears it */
  const roleFilter = ref('')

  /** Role chips: all plus one per role, each with its visible count */
  const roleFilterOptions = computed(() => {
    const total = providers.value.reduce((n, p) => n + modelList(p).length, 0)
    const opts = [
      {
        value: '',
        label: t('settings.modelApi.roleBar.all'),
        count: total,
        hint: t('settings.modelApi.roleBar.allHint')
      }
    ]
    for (const r of roleOrder) {
      opts.push({
        value: r,
        label: roleLabel(r),
        count: providers.value.reduce((n, p) => n + countByRole(p, r), 0),
        hint: t('settings.modelApi.roleBar.tip', { label: roleLabel(r), hint: roleHint(r) })
      })
    }
    return opts
  })

  /** Hint beside the chips: the active filter, or the fallback rule when unfiltered */
  const roleBarHint = computed(() => {
    if (!roleFilter.value) return t('settings.modelApi.roleBar.hint')
    return t('settings.modelApi.roleBar.only', { label: roleLabel(roleFilter.value) })
  })

  // Context window drafts

  /** Draft key for one model row */
  function ctxKey(p, m) {
    return `${pkey(p)}:${m?.id}`
  }

  /** Copy server values into the drafts, called after edits and reloads */
  function syncCtxDrafts() {
    for (const p of list.value) {
      for (const m of modelList(p)) {
        const k = ctxKey(p, m)
        ctxDrafts[k] = formatCtx(m.contextWindow)
      }
    }
  }

  /** Write a draft back from the table input; the draft stays owned by this module */
  function setCtxDraft(key, text) {
    ctxDrafts[key] = text
  }

  // Collapse and pending panel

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
   * Pending rows: models the endpoint returned that the provider does not have yet, since
   * a same-name model is never imported twice.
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

  // Loading

  /** Load the providers for the current scope; project mode loads both levels and merges */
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
      ElMessage.error(e.message || t('settings.modelApi.message.loadFailed'))
    } finally {
      loading.value = false
    }
  }

  // Provider actions

  /** Provider level connectivity test, one minimal exchange with the default text model */
  async function handleTestProvider(row) {
    testing.value = pkey(row)
    try {
      const r = await testSavedModelApi(row.id, rowProjectId(row))
      if (r.connected) ElMessage.success(t('settings.modelApi.message.testOk', { method: r.method, ms: r.latencyMs }))
      else ElMessage.error(r.message || t('settings.modelApi.message.connectFailed'))
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.testFailed'))
    } finally {
      testing.value = ''
    }
  }

  /** Set the default provider, mutually exclusive within one scope */
  async function handleSetDefault(row) {
    try {
      await setDefaultModelApi(row.id, rowProjectId(row))
      ElMessage.success(t('settings.modelApi.message.setDefaultOk', { name: row.name }))
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.setFailed'))
    }
  }

  /** Delete a provider after confirmation, taking its models with it */
  async function handleDeleteProvider(row) {
    try {
      await ElMessageBox.confirm(
        t('settings.modelApi.message.deleteProviderConfirm', { name: row.name, count: (row.models || []).length }),
        t('settings.modelApi.message.deleteConfirm'),
        { type: 'warning' }
      )
    } catch (_) {
      return
    }
    try {
      await deleteModelApi(row.id, rowProjectId(row))
      ElMessage.success(t('settings.modelApi.message.deleted'))
      delete remote[pkey(row)]
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.deleteFailed'))
    }
  }

  /** Provider overflow menu */
  function handleProviderCommand(cmd, row) {
    if (cmd === 'default') handleSetDefault(row)
    else if (cmd === 'delete') handleDeleteProvider(row)
  }

  // Models: inline editing

  /**
   * Inline patch of role, context window or enabled flag. The whole row is sent because
   * the backend merges on null, meaning "leave unchanged".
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
      ElMessage.error(e.message || t('settings.modelApi.message.saveFailed'))
      await loadList()
    } finally {
      rowBusy.value = ''
    }
  }

  /** Inline role change */
  async function handleRoleChange(p, m, role) {
    if (!role || role === (m.role || 'text')) return
    await patchModel(p, m, { role })
  }

  /** Inline context window change; invalid input reverts to the stored value with a warning */
  async function handleCtxChange(p, m, text) {
    const k = ctxKey(p, m)
    const n = parseCtx(text)
    if (n === null) {
      ElMessage.warning(t('settings.modelApi.message.ctxInvalid'))
      ctxDrafts[k] = formatCtx(m.contextWindow)
      return
    }
    if ((m.contextWindow || 0) === n) {
      ctxDrafts[k] = formatCtx(n)
      return
    }
    await patchModel(p, m, { contextWindow: n })
  }

  /** Inline enable or disable */
  async function handleToggleModel(p, m, enabled) {
    await patchModel(p, m, { enabled: !!enabled })
  }

  /** Model overflow menu; edit is dispatched to the dialog by the page first */
  function handleModelCommand(cmd, p, m) {
    if (cmd === 'test') handleTestModel(p, m)
    else if (cmd === 'default') handleSetDefaultModel(p, m)
    else if (cmd === 'delete') handleDeleteModel(p, m)
  }

  /** Set the default model for its role */
  async function handleSetDefaultModel(p, m) {
    try {
      await setDefaultProviderModel(p.id, m.id, rowProjectId(p))
      ElMessage.success(t('settings.modelApi.message.roleDefaultOk', { name: m.name, role: roleLabel(m.role) }))
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.setFailed'))
    }
  }

  /** Test one specific model */
  async function handleTestModel(p, m) {
    try {
      const r = await testProviderModel(p.id, m.id, rowProjectId(p))
      if (r.connected) ElMessage.success(t('settings.modelApi.message.modelTestOk', { name: m.name, ms: r.latencyMs }))
      else ElMessage.error(r.message || t('settings.modelApi.message.connectFailed'))
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.testFailed'))
    }
  }

  /** Delete a model after confirmation */
  async function handleDeleteModel(p, m) {
    try {
      await ElMessageBox.confirm(
        t('settings.modelApi.message.deleteModelConfirm', { name: m.name }),
        t('settings.modelApi.message.deleteConfirm'),
        { type: 'warning' }
      )
    } catch (_) {
      return
    }
    try {
      await deleteProviderModel(p.id, m.id, rowProjectId(p))
      ElMessage.success(t('settings.modelApi.message.deleted'))
      await loadList()
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.deleteFailed'))
    }
  }

  // Fetch endpoint models into the pending list

  /**
   * Fetch the models the endpoint advertises and expand them inside the provider card.
   * The old flow opened the add model dialog right after a successful fetch, which users
   * reported as being asked to add the same thing twice.
   */
  async function handleFetchRemote(p) {
    const key = pkey(p)
    fetching.value = key
    try {
      const ids = (await fetchRemoteProviderModels(p.id, rowProjectId(p))) || []
      const existing = new Set(modelList(p).map((m) => m.name))
      // Keep rows the user already edited or unticked in this panel, so a refetch keeps choices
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
        ElMessage.warning(t('settings.modelApi.message.fetchEmpty'))
      } else if (!remotePending(p)) {
        ElMessage.info(t('settings.modelApi.message.fetchAllListed', { count: ids.length }))
      } else {
        ElMessage.success(t('settings.modelApi.message.fetchSome', { count: ids.length, pending: remotePending(p) }))
      }
    } catch (e) {
      ElMessage.error(e.message || t('settings.modelApi.message.fetchFailed'))
    } finally {
      fetching.value = ''
    }
  }

  /** Guess a role from the model name, used only as the import default */
  function guessRole(name) {
    return EMBEDDING_NAME.test(name || '') ? 'embedding' : 'text'
  }

  /** Add the ticked models one by one, since the primary key is generated server side */
  async function handleImport(p) {
    const st = remote[pkey(p)]
    if (!st) return
    const picked = remoteRows(p).filter((r) => r.checked)
    if (!picked.length) {
      ElMessage.warning(t('settings.modelApi.message.pickFirst'))
      return
    }
    importing.value = pkey(p)
    let ok = 0
    let lastError = ''
    for (const r of picked) {
      const ctx = parseCtx(r.ctx)
      if (ctx === null) {
        lastError = t('settings.modelApi.message.ctxFormat', { name: r.name })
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
        lastError = e.message || t('settings.modelApi.message.addFailed')
      }
    }
    importing.value = ''
    await loadList()
    if (ok) ElMessage.success(t('settings.modelApi.message.imported', { count: ok }))
    if (lastError) ElMessage.error(t('settings.modelApi.message.importPartial', { error: lastError }))
    // Collapse the panel once everything landed, since the models are now in the list;
    // keep it open when something failed so the user can fix and retry.
    if (ok && !lastError) closeRemote(p)
  }

  onMounted(loadList)

  return {
    // List and scope
    list,
    providers,
    loading,
    projectMode,
    rowProjectId,
    providerKey,
    // Role filter
    roleFilter,
    roleFilterOptions,
    roleBarHint,
    // Inline state
    rowBusy,
    ctxDrafts,
    setCtxDraft,
    // Collapse and pending panel
    isCollapsed,
    toggleCollapsed,
    remoteState,
    remoteRows,
    remotePending,
    remoteChecked,
    allChecked,
    toggleAll,
    closeRemote,
    // Provider actions with their loading flags
    testing,
    fetching,
    importing,
    handleTestProvider,
    handleProviderCommand,
    handleFetchRemote,
    handleImport,
    // Model inline actions
    handleRoleChange,
    handleCtxChange,
    handleToggleModel,
    handleModelCommand,
    // Reload, also used after the provider dialog saves
    loadList
  }
}
