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
 * State and data for the relationship workbench.
 * Data lives here; the canvas, toolbar, legend and detail dock are controlled views.
 * Relations come from GET /api/worlds/{id}/character-relations; kind=relation world
 * events flash edges and refresh details. The canvas instance arrives through deps.canvasRef.
 */
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchCharacterRelations,
  generateCharacterRelations,
  batchSaveCharacterRelations,
  createCharacterRelation,
  updateCharacterRelation,
  deleteCharacterRelation,
  aiRefineCharacterRelation,
  worldEventsStreamUrl
} from '@/shared/api'
import { createSubscription, SSE_EVENTS } from '@/shared/sse/sseClient'
// Shared identity references
import { npcRef } from '@/shared/npcRef'
// Pure logic shared with the topology page
import { buildTheme, themeKey, readTokens } from '../topology/lib/topologyTheme.js'
import { buildClusters } from '../topology/lib/communities.js'
import { computeLayout, LAYOUT_LABEL, HULL_LAYOUTS } from '../topology/lib/deterministicLayout.js'
import {
  normalizeGraph,
  applyFilters,
  defaultFilters,
  computeCentrality,
  relationRowsOf,
  datasetKey
} from '../topology/lib/relationGraphModel.js'
import {
  colorForCluster,
  colorForType,
  relStateColor
} from '../topology/lib/relationPalette.js'
import { useShellLayout } from '@/shared/layout/useShellLayout'
import {
  clusterFallbackLabel,
  clusterSourceText,
  clusterTypeText,
  relationStateLabel
} from '../topology/lib/topologyLabels.js'

/**
 * Relationship workbench state, derived values and actions.
 * deps.canvasRef exposes the canvas view methods; deps.stageRef anchors context menus;
 * deps.emit forwards selection changes to the parent.
 */
export function useRelationTopology(props, deps = {}) {
  const { t } = useI18n()
  const canvasRef = deps.canvasRef || ref(null)
  /** The .topo-stage element that anchors context menus. */
  const stageRef = deps.stageRef || ref(null)
  const emit = deps.emit || (() => {})

  const stateLabel = (value) => relationStateLabel(t, value)
  const typeLabel = (value) => clusterTypeText(t, value)
  const sourceLabel = (value) => clusterSourceText(t, value)

  // Data state
  const state = ref('loading')
  const errorMsg = ref('')
  const rawNodes = ref([])
  const rawRelations = ref([])

  const generating = ref(false)
  const saving = ref(false)
  const hintDismissed = ref(false)
  const preview = reactive({ visible: false, mode: 'supplement', scope: 'character', characterId: null, items: [] })

  // Workbench state
  /** Page variant defaults to nebula; the narrow tab canvas defaults to clusters. */
  const layoutId = ref(props.variant === 'page' ? 'nebula' : 'community')
  /** Search text. */
  const search = ref('')
  /** Active filters. */
  const filters = reactive(defaultFilters())
  /** Display options. */
  const options = reactive({
    showHulls: true,
    showMinimap: true,
    showGrid: true,
    /** Edge labels: smart / all / selected / none. */
    showEdgeLabels: 'smart',
    /** Free node dragging stays off by default to keep layouts deterministic. */
    draggable: false,
    /** Live relationship updates over SSE. */
    realtime: true
  })
  /** Selection. */
  const selectedNodeId = ref('')
  const selectedEdgeId = ref('')
  /** Hovered row lights its edge without changing selection. */
  const hoverEdgeId = ref('')
  /** The dock starts collapsed on phones so the canvas keeps usable width. */
  const dockCollapsed = ref(useShellLayout().isPhone.value)
  /** Legend starts collapsed to leave room for the graph. */
  const legendOpen = ref(false)
  /** Fullscreen state, kept in sync by the parent's fullscreenchange listener. */
  const fullscreen = ref(false)

  // Relationship CRUD state
  const drawerVisible = ref(false)
  const formVisible = ref(false)
  const formMode = ref('create')
  const editingId = ref(null)
  const refiningId = ref(null)
  /** Initial values for the edit dialog; each open gets a fresh object. */
  const formSeed = ref(emptySeed())

  // Theme
  /** Theme tokens; the single source of canvas colors. */
  const theme = ref(buildTheme())
  /** Theme fingerprint; changes rebuild the canvas. */
  const currentThemeKey = ref(themeKey())
  let themeObserver = null

  /** Reload design tokens after theme or accent changes. */
  function refreshTheme() {
    const t = readTokens()
    const k = themeKey(t)
    if (k === currentThemeKey.value) return
    currentThemeKey.value = k
    theme.value = buildTheme(t)
  }

  // Normalized model and derived structures
  /** Normalized graph: bidirectional merging, weights and freshness. */
  const model = computed(() => normalizeGraph({ nodes: rawNodes.value, relations: rawRelations.value }))

  /** All clusters with display labels resolved in the interface language. */
  const clusterInfo = computed(() => {
    const info = buildClusters({ nodes: model.value.nodes, edges: model.value.edges })
    return {
      ...info,
      clusters: info.clusters.map((c) => ({
        ...c,
        label: clusterFallbackLabel(t, c),
        typeLabel: typeLabel(c.type),
        sourceLabel: sourceLabel(c.source)
      }))
    }
  })
  const clusters = computed(() => clusterInfo.value.clusters)
  const clusterOf = computed(() => clusterInfo.value.clusterOf)
  /** Character id to cluster lookup. */
  const clusterById = computed(() => new Map(clusters.value.map((c) => [c.id, c])))

  /** Centrality (PageRank plus degree) for ranking and radial focus. */
  const centrality = computed(() => computeCentrality(model.value.nodes, model.value.edges))

  /** Relationship type counts for the legend and filters. */
  const typeStats = computed(() => {
    const map = new Map()
    for (const e of model.value.edges) {
      for (const t of e.relationTypes.length ? e.relationTypes : [e.relationType]) {
        map.set(t, (map.get(t) || 0) + 1)
      }
    }
    return [...map.entries()]
      .map(([value, count]) => ({ value, count, color: colorForType(value) }))
      .sort((a, b) => b.count - a.count || a.value.localeCompare(b.value))
  })

  /** Relationship state counts for filters. */
  const stateStats = computed(() => {
    const map = new Map()
    for (const e of model.value.edges) {
      const k = e.relationState || ''
      map.set(k, (map.get(k) || 0) + 1)
    }
    return [...map.entries()]
      .map(([value, count]) => ({
        value,
        count,
        label: stateLabel(value),
        color: relStateColor(value)
      }))
      .sort((a, b) => b.count - a.count)
  })

  /** Radial layout center. */
  const radialCenterId = computed(() => centrality.value.top[0]?.id || '')

  /** Search hits for canvas highlights and the status count. */
  const searchResult = computed(() =>
    applyFilters(model.value, filters, {
      clusterOf: clusterOf.value,
      search: search.value,
      clusterLabelOf: (id) => clusterById.value.get(clusterOf.value[id])?.label || ''
    })
  )
  const highlightIds = computed(() => [...searchResult.value.matchedBySearch])
  const searchHitCount = computed(() => highlightIds.value.length)

  /** Nodes and edges after filters, search and ego radius. */
  const visibleNodes = computed(() => searchResult.value.nodes)
  const visibleEdges = computed(() => searchResult.value.edges)
  const visibleIds = computed(() => new Set(visibleNodes.value.map((n) => n.id)))

  /** All clusters projected onto visible members. */
  const visibleClusters = computed(() =>
    clusters.value
      .map((c) => {
        const members = c.members.filter((id) => visibleIds.value.has(id))
        return { ...c, members, size: members.length }
      })
      .filter((c) => c.members.length > 0)
      .sort((a, b) => b.size - a.size || String(a.label).localeCompare(String(b.label)))
  )

  // Deterministic layout cache
  /** Layout positions keyed by layout, visible set and focus. */
  const layoutCache = new Map()
  const LAYOUT_CACHE_MAX = 16
  let storageKey = ''

  /** Compute or reuse the current layout. */
  const layoutResult = computed(() => {
    const nodes = visibleNodes.value
    const edges = visibleEdges.value
    if (!nodes.length) return { positions: {}, clusters: [], size: { width: 0, height: 0 } }
    const focusId = layoutId.value === 'radial' ? selectedNodeId.value || radialCenterId.value : null
    const key = datasetKey({ nodes, edges }, `${layoutId.value}|${focusId || ''}`)
    const hit = layoutCache.get(key)
    if (hit) return hit
    const res = computeLayout({
      nodes,
      edges,
      clusters: visibleClusters.value,
      layout: layoutId.value,
      options: { focusId }
    })
    layoutCache.set(key, res)
    if (layoutCache.size > LAYOUT_CACHE_MAX) {
      // Evict the oldest entry; Map preserves insertion order.
      const first = layoutCache.keys().next().value
      layoutCache.delete(first)
    }
    persistLayout(key, res.positions)
    return res
  })

  const positions = computed(() => layoutResult.value.positions)

  /** Nebula mode enables the night-sky backdrop and drag attraction. */
  const skyMode = computed(() => layoutId.value === 'nebula')

  /**
   * Nebula cloud geometry: each visible cluster's centroid and radius in world coordinates.
   * Derived from member positions so restored position caches still render clouds.
   */
  const clouds = computed(() => {
    if (!skyMode.value) return []
    const pos = positions.value
    const out = []
    for (const c of visibleClusters.value) {
      let sx = 0
      let sy = 0
      let n = 0
      for (const id of c.members) {
        const p = pos[id]
        if (!p) continue
        sx += p.x
        sy += p.y
        n += 1
      }
      if (!n) continue
      const cx = sx / n
      const cy = sy / n
      let far = 0
      for (const id of c.members) {
        const p = pos[id]
        if (!p) continue
        far = Math.max(far, Math.hypot(p.x - cx, p.y - cy))
      }
      out.push({ id: c.id, x: cx, y: cy, radius: Math.max(46, far * 1.18), color: colorForCluster(c) })
    }
    return out
  })

  /** Persist positions so the same world renders the same graph across sessions. */
  function persistLayout(key, pos) {
    if (!storageKey) return
    try {
      const raw = window.localStorage.getItem(storageKey)
      const store = raw ? JSON.parse(raw) : {}
      store[key] = pos
      const keys = Object.keys(store)
      // Keep at most eight entries.
      while (keys.length > 8) {
        const k = keys.shift()
        delete store[k]
      }
      window.localStorage.setItem(storageKey, JSON.stringify(store))
    } catch (_) {
      /* Private mode or quota errors silently disable caching. */
    }
  }

  /** Load persisted positions into the cache. */
  function restoreLayouts() {
    storageKey = `holzyn:topo:pos:${props.projectId}`
    try {
      const raw = window.localStorage.getItem(storageKey)
      if (!raw) return
      const store = JSON.parse(raw)
      for (const [k, v] of Object.entries(store || {}))
        layoutCache.set(k, { positions: v, clusters: [], size: { width: 0, height: 0 } })
    } catch (_) {
      /* Ignore corrupt cache entries. */
    }
  }

  /** Localized layout name shown in the status bar. */
  const layoutLabel = computed(() => {
    const key = `character.topology.layouts.${layoutId.value}`
    const label = t(key)
    return label === key ? LAYOUT_LABEL[layoutId.value] || layoutId.value : label
  })

  // Selection and details
  const selectedNode = computed(() => model.value.nodes.find((n) => n.id === selectedNodeId.value) || null)
  const selectedCluster = computed(() => {
    const cid = clusterOf.value[selectedNodeId.value]
    const c = cid ? clusterById.value.get(cid) || null : null
    return c ? { ...c, label: clusterFallbackLabel(t, c) } : null
  })
  const selectedClusterSource = computed(() =>
    selectedCluster.value ? sourceLabel(selectedCluster.value.source) : ''
  )
  const selectedDegree = computed(() => centrality.value.degree[selectedNodeId.value] || 0)

  /** The selected character's relation rows, built from all edges. */
  const selectedRows = computed(() => {
    if (!selectedNodeId.value) return []
    const nodeById = new Map(model.value.nodes.map((n) => [n.id, n]))
    return relationRowsOf(selectedNodeId.value, model.value.edges, nodeById, (id) => {
      const c = clusterById.value.get(clusterOf.value[id])
      return c ? colorForCluster(c) : '#94a3b8'
    })
  })

  /** Influence ranking shown when nothing is selected. */
  const ranking = computed(() =>
    centrality.value.top.slice(0, 30).map((n) => {
      const c = clusterById.value.get(clusterOf.value[n.id])
      return {
        id: n.id,
        name: n.name,
        degree: centrality.value.degree[n.id] || 0,
        color: c ? colorForCluster(c) : '#94a3b8',
        clusterLabel: c ? clusterFallbackLabel(t, c) : ''
      }
    })
  )

  /** Selected character name in the tab variant. */
  const selectedName = computed(() => {
    const id = props.selectedCharacterId
    if (id == null) return ''
    const n = model.value.nodes.find((x) => x.id === `npc-${id}`)
    return n ? n.name : ''
  })

  /** Labels the generate button by scope and existing data. */
  const generateText = computed(() => {
    if (props.variant === 'tab') {
      return selectedName.value
        ? t('character.topology.generate.character', { name: selectedName.value })
        : t('character.topology.generate.characterFallback')
    }
    return model.value.edges.length
      ? t('character.topology.generate.projectAdd')
      : t('character.topology.generate.projectIdentify')
  })

  /** Ego center character name. */
  const egoCenterName = computed(() => {
    if (!filters.egoCenter) return ''
    const n = model.value.nodes.find((x) => x.id === filters.egoCenter)
    return n ? n.name : ''
  })

  /** Legend circles (all circles; colors share the canvas palette). */
  const legendClusters = computed(() =>
    clusters.value.map((c) => ({
      id: c.id,
      label: clusterFallbackLabel(t, c),
      typeLabel: typeLabel(c.type),
      sourceLabel: sourceLabel(c.source),
      size: c.size,
      color: colorForCluster(c)
    }))
  )

  /** Up to twelve legend types; the filter panel covers the rest. */
  const legendTypes = computed(() => typeStats.value.slice(0, 12))
  const moreTypeCount = computed(() => Math.max(0, typeStats.value.length - 12))
  /** Type and state options for the filter panel. */
  const typeOptions = computed(() => typeStats.value)
  const stateOptions = computed(() => stateStats.value)

  /** Status-bar counts, localized. */
  const countLabel = computed(() => {
    const base = t('character.topology.count', {
      nodes: visibleNodes.value.length,
      edges: visibleEdges.value.length
    })
    const filtered =
      visibleNodes.value.length !== model.value.nodes.length ||
      visibleEdges.value.length !== model.value.edges.length
    return filtered
      ? t('character.topology.countWithTotal', {
          base,
          nodes: model.value.nodes.length,
          edges: model.value.edges.length
        })
      : base
  })

  /**
   * Canvas insets that keep the fitted graph clear of floating panels.
   * Only overlays that occupy a full edge count; the expanded legend reserves its width.
   */
  const canvasInsets = computed(() => ({
    // Top: toolbar plus cluster labels floating above nodes.
    top: 100,
    left: legendOpen.value ? 372 : 24,
    right: 24,
    // Bottom: clear the tallest overlay, which is the raised status bar.
    bottom: options.showMinimap ? 196 : 92
  }))

  /**
   * Whether the current layout draws cluster hulls.
   * Concentric and radial layouts always disable hulls because they split clusters across rings.
   */
  const hullsEnabled = computed(() => options.showHulls && HULL_LAYOUTS.includes(layoutId.value))

  /** Raw relationship rows for the management drawer, before bidirectional merging. */
  const drawerRows = computed(() => rawRelations.value)

  // Data loading
  /** Fetch relationship data and rebuild the graph. */
  async function load() {
    state.value = 'loading'
    errorMsg.value = ''
    try {
      const data = await fetchCharacterRelations(props.projectId)
      const list = data?.nodes || []
      if (list.length === 0) {
        state.value = 'no-characters'
        return
      }
      rawNodes.value = list
      rawRelations.value = data?.relations || []
      // Clear selection when the selected character disappeared.
      if (selectedNodeId.value && !list.some((n) => n.id === selectedNodeId.value)) {
        selectedNodeId.value = ''
        selectedEdgeId.value = ''
      }
      state.value = 'ready'
      lastLoadedKey = props.refreshKey
      await nextTick()
      refreshTheme()
    } catch (e) {
      state.value = 'error'
      errorMsg.value = e.message || t('character.topology.messages.loadFailed')
    }
  }

  // Interaction
  /** Select a character and clear any selected edge. */
  function selectNode(id) {
    selectedNodeId.value = id || ''
    selectedEdgeId.value = ''
    if (id) dockCollapsed.value = false
  }

  /** Focus a character on the canvas. */
  function locateNode(id) {
    if (!id) return
    selectNode(id)
    canvasRef.value?.focusNode(id)
  }

  /** Canvas node click. */
  function onNodeClick(id) {
    if (!id) return
    const node = model.value.nodes.find((n) => n.id === id)
    if (!node) return
    // Tab variant: node clicks notify the character list.
    if (props.variant === 'tab' && node.kind === 'npc') {
      const numId = Number(String(id).replace('npc-', ''))
      if (!Number.isNaN(numId)) emit('select-character', numId)
    }
    selectNode(id)
  }

  /** Canvas edge click selects the edge and its better-connected endpoint. */
  function onEdgeClick(id) {
    const edge = model.value.edges.find((e) => e.id === id)
    if (!edge) return
    selectedEdgeId.value = id
    const a = centrality.value.degree[edge.source] || 0
    const b = centrality.value.degree[edge.target] || 0
    selectNode(a >= b ? edge.source : edge.target)
  }

  /** Canvas blank click. */
  function onBlankClick() {
    selectedNodeId.value = ''
    selectedEdgeId.value = ''
    if (props.variant === 'tab') emit('clear-selection')
  }

  /** Double-click focuses a node. */
  function onNodeDblClick(id) {
    if (!id) return
    selectNode(id)
    canvasRef.value?.focusNode(id)
  }

  /** Detail row click selects its edge and focuses the other endpoint. */
  function onPickRelation(row) {
    selectedEdgeId.value = row.edgeId
    canvasRef.value?.focusNode(row.otherId)
  }

  /** Hovering a detail row temporarily highlights its edge. */
  function onHoverRelation(edgeId) {
    hoverEdgeId.value = edgeId || ''
  }

  /** Esc clears selection, f fits, +/- zoom, and arrow keys walk adjacent characters. */
  function onKeydown(e) {
    if (e.target && ['INPUT', 'TEXTAREA'].includes(e.target.tagName)) return
    const key = e.key
    if (key === 'Escape') {
      onBlankClick()
      return
    }
    if (key === 'f' || key === 'F') {
      canvasRef.value?.fitAll(true)
      return
    }
    if (key === '+' || key === '=') {
      canvasRef.value?.zoomBy(1.25)
      return
    }
    if (key === '-' || key === '_') {
      canvasRef.value?.zoomBy(0.8)
      return
    }
    if (['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(key)) {
      e.preventDefault()
      walkSelection(key)
    }
  }

  /** Cycle through the selected character's relation rows with arrow keys. */
  function walkSelection(key) {
    const rows = selectedRows.value
    if (!rows.length) {
      // Nothing selected yet: focus the top-ranked character.
      if (ranking.value.length) locateNode(ranking.value[0].id)
      return
    }
    const idx = rows.findIndex((r) => r.otherId === lastWalkId)
    const step = key === 'ArrowRight' || key === 'ArrowDown' ? 1 : -1
    const next = rows[(((idx < 0 ? 0 : idx + step) % rows.length) + rows.length) % rows.length]
    lastWalkId = next.otherId
    locateNode(next.otherId)
  }
  let lastWalkId = ''

  /** Patch active filters. */
  function patchFilters(patch) {
    Object.assign(filters, patch)
    if (patch && patch.egoCenter !== undefined && patch.egoCenter) dockCollapsed.value = false
  }

  /** Patch display options. */
  function patchOptions(patch) {
    Object.assign(options, patch)
  }

  /** Reset filters to the full graph. */
  function resetFilters() {
    Object.assign(filters, defaultFilters())
    search.value = ''
  }

  // AI relationship generation with preview before saving
  /**
   * Generate drafts for the given scope; existing data prompts a rebuild/supplement choice.
   */
  async function handleGenerate(scope) {
    if (scope === 'character' && props.selectedCharacterId == null) {
      ElMessage.warning(t('character.topology.messages.selectCharacter'))
      return
    }
    const hasData = scope === 'project' ? model.value.edges.length > 0 : charHasRelations()
    let mode = 'supplement'
    if (hasData) {
      try {
        await ElMessageBox.confirm(
          scope === 'project'
            ? t('character.topology.messages.confirmProject')
            : t('character.topology.messages.confirmCharacter', { name: selectedName.value }),
          t('character.topology.messages.modeTitle'),
          {
            confirmButtonText: t('character.topology.messages.rebuild'),
            cancelButtonText: t('character.topology.messages.supplement'),
            type: 'warning',
            distinguishCancelAndClose: true
          }
        )
        mode = 'rebuild'
      } catch (action) {
        if (action === 'cancel') mode = 'supplement'
        else return // Closing the dialog cancels the operation.
      }
    }
    generating.value = true
    try {
      const drafts = await generateCharacterRelations(props.projectId, {
        scope,
        characterId: scope === 'character' ? Number(props.selectedCharacterId) : null,
        mode
      })
      preview.items = (drafts || []).map((d) => ({ ...d, checked: true }))
      preview.mode = mode
      preview.scope = scope
      preview.characterId = scope === 'character' ? Number(props.selectedCharacterId) : null
      if (preview.items.length === 0) {
        ElMessage.info(t('character.topology.messages.noRelationsFound'))
        preview.visible = false
      } else {
        preview.visible = true
      }
    } catch (e) {
      ElMessage.error(e.message || t('character.topology.messages.generateFailed'))
    } finally {
      generating.value = false
    }
  }

  /** Whether the selected character already has relationships. */
  function charHasRelations() {
    const id = props.selectedCharacterId
    if (id == null) return false
    const key = `npc-${id}`
    return model.value.edges.some((e) => e.source === key || e.target === key)
  }

  const checkedCount = computed(() => preview.items.filter((i) => i.checked).length)
  const allChecked = computed(() => preview.items.length > 0 && checkedCount.value === preview.items.length)

  /** Check or uncheck all drafts. */
  function toggleAll(v) {
    preview.items.forEach((i) => {
      i.checked = !!v
    })
  }

  /** Whether a name has no real character or crowd node behind it. */
  function isGhostName(name) {
    return !model.value.nodes.some((n) => n.name === name && n.kind !== 'ghost')
  }

  /** Save checked drafts. */
  async function confirmSave() {
    const checked = preview.items.filter((i) => i.checked)
    if (checked.length === 0) return
    saving.value = true
    try {
      const res = await batchSaveCharacterRelations(props.projectId, {
        mode: preview.mode,
        characterId: preview.characterId,
        items: checked.map(({ from, to, relationType, description }) => ({ from, to, relationType, description }))
      })
      ElMessage.success(t('character.topology.messages.saved', { count: res?.added ?? checked.length }))
      preview.visible = false
      await load()
      canvasRef.value?.fitView(true)
    } catch (e) {
      ElMessage.error(e.message || t('character.topology.messages.saveFailed'))
    } finally {
      saving.value = false
    }
  }

  // Relationship CRUD
  /** Initial values for a new relationship form. */
  function emptySeed() {
    return {
      fromKey: '',
      toKey: '',
      relationType: '',
      description: '',
      affinity: 0,
      trust: 0,
      relationState: 'auto'
    }
  }

  /** Node key to identity reference and name; ghost nodes only have names. */
  function refOfNodeKey(key) {
    const n = model.value.nodes.find((x) => x.id === key)
    if (!n) return { ref: null, name: '' }
    if (key.startsWith('npc-')) return { ref: npcRef(key.slice(4)), name: n.name }
    if (key.startsWith('crowd-')) return { ref: npcRef(key.slice(6)), name: n.name }
    return { ref: null, name: n.name }
  }

  /** Open the create dialog, optionally prefilled with a source node. */
  function openCreate(preFromKey) {
    formMode.value = 'create'
    editingId.value = null
    formSeed.value = { ...emptySeed(), fromKey: preFromKey || '' }
    formVisible.value = true
  }

  /** Open the edit dialog prefilled from a row. */
  function openEdit(row) {
    const edge = model.value.edges.find((e) => (e.items || []).some((i) => i.id === row.id))
    formMode.value = 'edit'
    editingId.value = row.id
    formSeed.value = {
      fromKey: row.fromKey || (edge ? edge.source : ''),
      toKey: row.toKey || (edge ? edge.target : ''),
      relationType: row.relationType || '',
      description: row.description || '',
      affinity: row.affinity ?? 0,
      trust: row.trust ?? 0,
      relationState: row.relationState || 'auto'
    }
    formVisible.value = true
  }

  /** Edit the primary record of a detail row. */
  function openEditRow(row) {
    const main = row.items && row.items.length ? row.items[0] : null
    if (main) openEdit(main)
  }

  /** Save a create or edit payload emitted by RelationEditDialog. */
  async function saveForm(values) {
    if (!values.fromKey || !values.toKey) return
    saving.value = true
    try {
      const f = refOfNodeKey(values.fromKey)
      const t = refOfNodeKey(values.toKey)
      const isEdit = formMode.value === 'edit'
      const editing = rawRelations.value.find((r) => r.id === editingId.value)
      const fChanged = !isEdit || !sameRef(f.ref, editing && editing.fromRef)
      const tChanged = !isEdit || !sameRef(t.ref, editing && editing.toRef)
      const payload = {
        relationType: values.relationType || null,
        description: values.description || null,
        affinity: values.affinity,
        trust: values.trust,
        relationState: values.relationState === 'auto' ? null : values.relationState
      }
      if (fChanged) {
        payload.fromRef = f.ref
        payload.fromName = f.name || null
      }
      if (tChanged) {
        payload.toRef = t.ref
        payload.toName = t.name || null
      }
      if (isEdit) {
        await updateCharacterRelation(editingId.value, payload)
        ElMessage.success(t('character.topology.messages.relationUpdated'))
      } else {
        await createCharacterRelation(props.projectId, payload)
        ElMessage.success(t('character.topology.messages.relationAdded'))
      }
      formVisible.value = false
      await load()
    } catch (e) {
      ElMessage.error(e.message || t('character.topology.messages.saveRelationFailed'))
    } finally {
      saving.value = false
    }
  }

  /** Compare endpoint references, treating two empty references as equal. */
  function sameRef(a, b) {
    return (a || '') === (b || '')
  }

  /** Delete one relationship after confirmation. */
  async function handleDelete(row) {
    try {
      await ElMessageBox.confirm(
        t('character.topology.messages.deleteConfirm', {
          from: row.fromName || '?',
          to: row.toName || '?',
          type: row.relationType || t('character.topology.messages.unknown')
        }),
        t('character.topology.messages.deleteTitle'),
        {
          type: 'warning',
          confirmButtonText: t('character.topology.messages.delete'),
          cancelButtonText: t('character.topology.messages.cancel')
        }
      )
    } catch (_) {
      return
    }
    try {
      await deleteCharacterRelation(row.id)
      ElMessage.success(t('character.topology.messages.deleted'))
      await load()
    } catch (e) {
      ElMessage.error(e.message || t('character.topology.messages.deleteFailed'))
    }
  }

  /** Delete a row; bidirectional rows remove every record after confirmation. */
  async function handleDeleteRow(row) {
    if (!row.items || row.items.length <= 1) {
      if (row.items && row.items[0]) handleDelete(row.items[0])
      return
    }
    try {
      await ElMessageBox.confirm(
        t('character.topology.messages.bidirectionalConfirm', {
          count: row.items.length,
          items: row.items
            .map((i) =>
              t('character.topology.messages.edgeLabel', {
                from: i.fromName,
                to: i.toName,
                type: i.relationType || t('character.topology.messages.unknown')
              })
            )
            .join(t('common.text.listSeparator'))
        }),
        t('character.topology.messages.bidirectionalTitle'),
        {
          type: 'warning',
          confirmButtonText: t('character.topology.messages.deleteAll'),
          cancelButtonText: t('character.topology.messages.cancel')
        }
      )
    } catch (_) {
      return
    }
    try {
      for (const item of row.items) await deleteCharacterRelation(item.id)
      ElMessage.success(t('character.topology.messages.deletedCount', { count: row.items.length }))
      await load()
    } catch (e) {
      ElMessage.error(e.message || t('character.topology.messages.deleteFailed'))
    }
  }

  /** Refine one relationship with AI. */
  async function handleAiRefine(row) {
    refiningId.value = row.id
    try {
      const res = await aiRefineCharacterRelation(props.projectId, row.id)
      ElMessage.success(
        t('character.topology.messages.refineDone', {
          affinity: res?.affinity ?? row.affinity ?? 0,
          trust: res?.trust ?? row.trust ?? 0,
          state: stateLabel(res?.relationState || row.relationState)
        })
      )
      await load()
    } catch (e) {
      ElMessage.error(e.message || t('character.topology.messages.refineFailed'))
    } finally {
      refiningId.value = null
    }
  }

  /** Refine the primary record of a detail row. */
  function handleAiRefineRow(row) {
    const main = row.items && row.items.length ? row.items[0] : null
    if (main) handleAiRefine(main)
  }

  // Context menu
  const ctxMenu = reactive({ visible: false, x: 0, y: 0, type: 'canvas', edgeLabel: '', edgeId: '', nodeKey: '' })

  const ctxNodeName = computed(() => {
    const n = model.value.nodes.find((x) => x.id === ctxMenu.nodeKey)
    return n ? n.name : ''
  })

  /** Node context menu. */
  function onNodeMenu(id, ev) {
    if (!id) return
    ctxMenu.edgeId = ''
    ctxMenu.edgeLabel = ''
    ctxMenu.nodeKey = id
    ctxMenu.type = 'node'
    openCtxAt(ev)
  }

  /** Edge context menu. */
  function onEdgeMenu(id, ev) {
    const edge = model.value.edges.find((e) => e.id === id)
    if (!edge) return
    const main = edge.items && edge.items.length ? edge.items[0] : null
    ctxMenu.nodeKey = ''
    ctxMenu.edgeId = main ? main.id : ''
    ctxMenu.edgeLabel = main
      ? t('character.topology.messages.edgeLabel', {
          from: main.fromName,
          to: main.toName,
          type: main.relationType || t('character.topology.messages.unknown')
        })
      : t('character.topology.messages.edgeFallback')
    ctxMenu.type = 'edge'
    openCtxAt(ev)
  }

  /** Blank-canvas context menu. */
  function onBlankMenu(ev) {
    ctxMenu.edgeId = ''
    ctxMenu.edgeLabel = ''
    ctxMenu.nodeKey = ''
    ctxMenu.type = 'canvas'
    openCtxAt(ev)
  }

  /** Position the menu inside the viewport using stage-relative coordinates. */
  function openCtxAt(ev) {
    let px = 0
    let py = 0
    const c = ev && ev.client
    if (c && (c.x != null || c[0] != null)) {
      px = c.x ?? c[0]
      py = c.y ?? c[1]
    } else if (ev && ev.clientX != null) {
      px = ev.clientX
      py = ev.clientY
    } else if (stageRef.value) {
      const rect = stageRef.value.getBoundingClientRect()
      px = rect.left + ((ev && ev.x) || 0)
      py = rect.top + ((ev && ev.y) || 0)
    }
    ctxMenu.x = Math.max(4, Math.min(px, window.innerWidth - 240))
    ctxMenu.y = Math.max(4, Math.min(py, window.innerHeight - 160))
    ctxMenu.visible = true
  }

  function closeCtxMenu() {
    ctxMenu.visible = false
    ctxMenu.edgeId = ''
    ctxMenu.edgeLabel = ''
    ctxMenu.nodeKey = ''
  }

  function ctxEditEdge() {
    const id = ctxMenu.edgeId
    closeCtxMenu()
    const row = rawRelations.value.find((r) => r.id === id)
    if (row) openEdit(row)
  }

  function ctxRefineEdge() {
    const id = ctxMenu.edgeId
    closeCtxMenu()
    const row = rawRelations.value.find((r) => r.id === id)
    if (row) handleAiRefine(row)
  }

  function ctxDeleteEdge() {
    const id = ctxMenu.edgeId
    closeCtxMenu()
    const row = rawRelations.value.find((r) => r.id === id)
    if (row) handleDelete(row)
  }

  function ctxAddRelation() {
    const fromKey = ctxMenu.nodeKey || ''
    closeCtxMenu()
    openCreate(fromKey)
  }

  /** Centre the ego filter on the context node. */
  function ctxFocusNode() {
    const id = ctxMenu.nodeKey
    closeCtxMenu()
    if (!id) return
    patchFilters({ egoCenter: id, egoRadius: 1 })
    locateNode(id)
  }

  // Live relationship updates over SSE
  const liveState = ref('off')
  const liveEvents = ref([])
  let subscription = null
  let reloadTimer = null
  let lastLoadedKey = ''

  /** Localized live-update state. */
  const liveText = computed(() => {
    if (!options.realtime) return t('character.topology.live.off')
    if (liveState.value === 'on') return t('character.topology.live.on')
    if (liveState.value === 'connecting') return t('character.topology.live.connecting')
    return t('character.topology.live.disconnected')
  })

  /** Subscribe to the world event stream. */
  function connectLive() {
    if (subscription || !options.realtime) return
    liveState.value = 'connecting'
    subscription = createSubscription({
      url: worldEventsStreamUrl(props.projectId),
      events: [SSE_EVENTS.WORLD_EVENT, SSE_EVENTS.ERROR],
      onConnected: () => {
        liveState.value = 'on'
      },
      onEvent: (name, data) => {
        if (name !== SSE_EVENTS.WORLD_EVENT || !data) return
        handleLiveEvent(data)
      },
      onError: () => {
        liveState.value = 'off'
      },
      onGiveUp: () => {
        liveState.value = 'off'
      }
    })
  }

  /** Close the subscription; also called on unmount. */
  function disconnectLive() {
    if (subscription) {
      try {
        subscription.close()
      } catch (_) {
        /* Ignore close errors. */
      }
      subscription = null
    }
    liveState.value = 'off'
  }

  /** Handle kind=relation events: flash the matching edge and refresh details. */
  function handleLiveEvent(ev) {
    if (ev.kind !== 'relation') return
    let payload = null
    try {
      payload = typeof ev.payloadJson === 'string' ? JSON.parse(ev.payloadJson) : ev.payloadJson
    } catch (_) {
      payload = null
    }
    if (!payload) return
    const fromName = payload.fromName || '?'
    const toName = payload.toName || '?'
    const delta = Number(payload.delta) || 0
    // Match by relation id, falling back to the endpoint names.
    const hit =
      model.value.edges.find((e) => (e.items || []).some((i) => i.id === payload.relationId)) ||
      model.value.edges.find((e) => {
        const names = new Set([fromName, toName])
        const a = model.value.nodes.find((n) => n.id === e.source)
        const b = model.value.nodes.find((n) => n.id === e.target)
        return a && b && names.has(a.name) && names.has(b.name)
      })
    const key = `${ev.id || ev.eventId || Date.now()}-${Math.random().toString(36).slice(2, 7)}`
    liveEvents.value.unshift({
      key,
      fromName,
      toName,
      delta,
      reason: payload.reason || '',
      relationStateLabel: relationStateLabel(t, payload.relationState)
    })
    if (liveEvents.value.length > 4) liveEvents.value = liveEvents.value.slice(0, 4)
    // Refresh the graph after flashing the edge.
    if (hit) void canvasRef.value?.flashEdges([hit.id])
    scheduleReload()
    window.setTimeout(() => {
      liveEvents.value = liveEvents.value.filter((e) => e.key !== key)
    }, 9000)
  }

  /** Coalesce bursts of events into one reload. */
  function scheduleReload() {
    if (reloadTimer) return
    reloadTimer = window.setTimeout(async () => {
      reloadTimer = null
      await load()
    }, 900)
  }

  // Lifecycle
  onMounted(async () => {
    restoreLayouts()
    await load()
    themeObserver = new MutationObserver(() => refreshTheme())
    themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme', 'style'] })
    if (props.active) connectLive()
  })

  onBeforeUnmount(() => {
    disconnectLive()
    if (reloadTimer) {
      window.clearTimeout(reloadTimer)
      reloadTimer = null
    }
    if (themeObserver) {
      themeObserver.disconnect()
      themeObserver = null
    }
  })

  /** Tab variant: parent selection changes highlight the matching node. */
  watch(
    () => props.selectedCharacterId,
    (id) => {
      const key = id == null ? '' : `npc-${id}`
      if (key) selectNode(key)
      else if (selectedNodeId.value.startsWith('npc-')) selectNode('')
    }
  )

  /** Refresh key changes trigger a reload. */
  watch(
    () => props.refreshKey,
    () => {
      if (props.active || props.variant === 'page') load()
    }
  )

  /** Activation changes reconnect live updates and refit the view. */
  watch(
    () => props.active,
    (v) => {
      if (v) {
        if (props.refreshKey !== lastLoadedKey) {
          load()
          return
        }
        nextTick(() => canvasRef.value?.fitView(false))
        connectLive()
      } else {
        disconnectLive()
      }
    }
  )

  /** Live update toggle. */
  watch(
    () => options.realtime,
    (on) => {
      if (on && (props.active || props.variant === 'page')) connectLive()
      else disconnectLive()
    }
  )

  /** Clear selection when filters hide the selected character. */
  watch(visibleIds, (ids) => {
    if (selectedNodeId.value && !ids.has(selectedNodeId.value)) {
      // Keep an ego-center selection visible.
      if (!filters.egoCenter || selectedNodeId.value !== filters.egoCenter) selectNode('')
    }
  })

  /** Focus the first search hit. */
  watch(searchHitCount, (n) => {
    if (!search.value || n === 0) return
    const first = highlightIds.value[0]
    if (first) canvasRef.value?.focusNode(first)
  })

  /** Recompute the radial layout when the selection center changes. */
  watch(selectedNodeId, () => {
    if (layoutId.value === 'radial') void nextTick(() => canvasRef.value?.fitView(true))
  })

  return {
    // Data state
    state,
    errorMsg,
    load,
    generating,
    saving,
    hintDismissed,
    preview,
    // Workbench state
    layoutId,
    search,
    filters,
    options,
    selectedNodeId,
    selectedEdgeId,
    hoverEdgeId,
    dockCollapsed,
    legendOpen,
    fullscreen,
    theme,
    // Derived graph structures
    model,
    clusters,
    clusterOf,
    centrality,
    visibleNodes,
    visibleEdges,
    visibleClusters,
    positions,
    clouds,
    canvasInsets,
    hullsEnabled,
    layoutLabel,
    countLabel,
    searchHitCount,
    highlightIds,
    skyMode,
    typeOptions,
    stateOptions,
    legendClusters,
    legendTypes,
    moreTypeCount,
    egoCenterName,
    generateText,
    // Selection and details
    selectedNode,
    selectedCluster,
    selectedClusterSource,
    selectedRows,
    selectedDegree,
    ranking,
    selectNode,
    locateNode,
    onNodeClick,
    onEdgeClick,
    onBlankClick,
    onNodeDblClick,
    onPickRelation,
    onHoverRelation,
    onKeydown,
    // Filters
    patchFilters,
    patchOptions,
    resetFilters,
    // Generation flow
    handleGenerate,
    checkedCount,
    allChecked,
    toggleAll,
    isGhostName,
    confirmSave,
    // CRUD
    drawerVisible,
    drawerRows,
    refiningId,
    formMode,
    formSeed,
    openCreate,
    openEdit,
    openEditRow,
    saveForm,
    handleDelete,
    handleDeleteRow,
    handleAiRefine,
    handleAiRefineRow,
    // Context menu
    ctxMenu,
    ctxNodeName,
    onNodeMenu,
    onEdgeMenu,
    onBlankMenu,
    closeCtxMenu,
    ctxEditEdge,
    ctxRefineEdge,
    ctxDeleteEdge,
    ctxAddRelation,
    ctxFocusNode,
    // SSE
    liveState,
    liveEvents,
    liveText
  }
}
