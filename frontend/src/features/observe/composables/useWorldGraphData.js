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
 * Data layer for the world graph page.
 *
 * Owns page data and actions: the seven load functions, derived view state,
 * side panes and context menus. Facet components only render props and emit
 * actions; the parent still decides when each facet loads.
 */
import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  fetchWorldGraphOverview,
  fetchWorldGraphLocations,
  fetchWorldGraphCharacters,
  fetchWorldGraphEvents,
  fetchWorldGraphRelations,
  fetchWorldGraphFactions,
  fetchWorldGraphMacro,
  fetchWorldGraphCharacterView,
  fetchWorldGraphLocationView,
  fetchWorldGraphFactionView
} from '@/shared/api'
import { createPanelContext } from '@/shared/layout/usePanelContext'
import { openContextMenu } from '@/shared/layout/useContextMenu'

/**
 * @returns {object} 页面数据、视图态与动作（WorldGraphView 模板逐项绑定）
 */
export function useWorldGraphData() {
  const route = useRoute()
  const projectId = Number(route.params.id)
  const { t } = useI18n()

  /** Active facet (second-level navigation). */
  const tab = ref('overview')
  /** Shared error message; one domain failing must not block the others. */
  const error = ref('')
  /** Per-domain loading flags so one facet cannot lock the whole page. */
  const loading = ref({
    overview: false,
    locations: false,
    locationView: false,
    characters: false,
    characterView: false,
    events: false,
    relations: false,
    factions: false,
    factionView: false,
    macro: false
  })

  const overview = ref(null)
  const locations = ref([])
  const locationView = ref(null)
  const activeLocationId = ref(null)
  const characters = ref([])
  const allCharacters = ref([])
  const characterView = ref(null)
  const activeCharacterId = ref(null)
  const events = ref([])
  const relations = ref([])
  /** Causality drawer. */
  const causalityVisible = ref(false)
  const causalityEventId = ref(null)
  const factions = ref([])
  const factionView = ref(null)
  const activeFactionId = ref(null)
  const macro = ref(null)

  // ===== 可并置多面板工作区（WorkspaceSplit + usePanelContext）=====
  /** One panel-context set per list/detail facet so panes share state without leaking across panes. */
  const panels = {
    locations: {
      list: createPanelContext('wg.locations.list'),
      detail: createPanelContext('wg.locations.detail'),
      child: createPanelContext('wg.locations.child')
    },
    characters: {
      list: createPanelContext('wg.characters.list'),
      detail: createPanelContext('wg.characters.detail'),
      child: createPanelContext('wg.characters.child')
    },
    factions: {
      list: createPanelContext('wg.factions.list'),
      detail: createPanelContext('wg.factions.detail'),
      child: createPanelContext('wg.factions.child')
    }
  }

  /** Current related-object pane, or null when closed. */
  const childPane = ref(null)
  /** Side-pane data kept apart from the character and faction detail panes. */
  const childCharView = ref(null)
  const childFactionView = ref(null)
  const childLoading = ref(false)

  /** Open the third pane and load the clicked object's view data. */
  async function openChildPane(kind, id, name, owner) {
    childPane.value = { owner, kind, id, name }
    childLoading.value = true
    try {
      if (kind === 'character') {
        childCharView.value = null
        childFactionView.value = null
        childCharView.value = await fetchWorldGraphCharacterView(projectId, id)
      } else {
        childCharView.value = null
        childFactionView.value = null
        childFactionView.value = await fetchWorldGraphFactionView(projectId, id)
      }
    } catch (e) {
      ElMessage.warning(
        t('observe.guard.childFailed', { message: e?.message || t('common.text.unknownError') })
      )
    } finally {
      childLoading.value = false
    }
  }

  /** Close the side pane. */
  function closeChildPane() {
    childPane.value = null
    childCharView.value = null
    childFactionView.value = null
  }

  /** Build pane descriptors for a facet: list, detail, and optionally the related-object pane. */
  function panesFor(facet, listTitle, listCount, detailTitle) {
    const arr = [
      {
        key: 'list',
        title: listTitle,
        count: listCount,
        resizable: true,
        collapsible: true,
        min: 190,
        max: 480,
        context: panels[facet].list
      },
      { key: 'detail', title: detailTitle, flex: true, context: panels[facet].detail }
    ]
    if (childPane.value?.owner === facet) {
      arr.push({ key: 'child', title: t('observe.labels.child'), flex: true, closable: true, context: panels[facet].child })
    }
    return arr
  }

  /** Location panes; detail titles stay fixed so they do not repeat the object name. */
  const locationPanes = computed(() =>
    panesFor('locations', t('observe.labels.locations'), locations.value.length, t('observe.labels.locationsDetail'))
  )
  /** Character panes. */
  const characterPanes = computed(() =>
    panesFor('characters', t('observe.labels.characters'), characters.value.length, t('observe.labels.charactersDetail'))
  )
  /** Faction panes. */
  const factionPanes = computed(() =>
    panesFor('factions', t('observe.labels.factions'), factions.value.length, t('observe.labels.factionsDetail'))
  )

  /** Target rendered by GraphChildCard. */
  const childTarget = computed(() =>
    childPane.value ? { kind: childPane.value.kind, id: childPane.value.id, name: childPane.value.name } : null
  )

  /** Jump from the side pane to the matching facet for the full view. */
  function openFromChild(tabKey, id) {
    tab.value = tabKey
    if (tabKey === 'characters') {
      resetCharFilters()
      openCharacter(id)
    } else {
      openFaction(id)
    }
  }

  /** Character facet filters. */
  const charType = ref('')
  const charLocationId = ref(null)
  const charTypeOptions = computed(() => [
    { label: t('observe.common.all'), value: '' },
    { label: t('observe.common.specialType'), value: 'special' },
    { label: t('observe.common.commonType'), value: 'common' }
  ])

  /** Event and relation facet filters. */
  const eventKind = ref('')
  const eventCharacterId = ref(null)
  const eventLimit = ref(50)
  const relationCharacterId = ref(null)
  /** Relation row cap; 0 shows all. The graph can have thousands of edges. */
  const relationLimit = ref(100)
  /** Event kind filters; values come from real event rows, not the documented enum alone. */
  const kindOptions = computed(() => [
    { label: t('observe.filterKinds.relation'), value: 'relation' },
    { label: t('observe.filterKinds.roleplay'), value: 'roleplay' },
    { label: t('observe.filterKinds.action'), value: 'action' },
    { label: t('observe.filterKinds.event'), value: 'event' },
    { label: t('observe.filterKinds.world'), value: 'world' },
    { label: t('observe.filterKinds.crowd'), value: 'crowd' },
    { label: t('observe.filterKinds.evolution'), value: 'evolution' }
  ])

  /** Overview count cards. */
  const countCells = computed(() => {
    const c = overview.value?.counts || {}
    return [
      { key: 'locations', label: t('observe.counts.locations'), value: c.locations },
      { key: 'characters', label: t('observe.counts.characters'), value: c.characters },
      { key: 'events', label: t('observe.counts.events'), value: c.events },
      { key: 'relations', label: t('observe.counts.relations'), value: c.relations },
      { key: 'factions', label: t('observe.counts.factions'), value: c.factions }
    ]
  })

  /** Macro summary cards shown on the overview. */
  const macroCells = computed(() => {
    const m = macro.value || overview.value?.macro || {}
    return [
      { label: t('observe.macroCells.population'), value: m.population ?? '—' },
      { label: t('observe.macroCells.grainPrice'), value: fmtNum(m.grainPrice) },
      { label: t('observe.macroCells.grainStock'), value: fmtNum(m.grainStock) },
      { label: t('observe.macroCells.marketActivity'), value: fmtNum(m.marketActivity) },
      { label: t('observe.macroCells.grievance'), value: fmtNum(m.grievance) },
      { label: t('observe.macroCells.harvestFactor'), value: fmtNum(m.harvestFactor) }
    ]
  })

  /** Inter-faction relation scores flattened for rendering. */
  const factionRelationRows = computed(() => {
    const map = factionView.value?.relations || {}
    return Object.keys(map).map((k) => ({ key: k, value: map[k] }))
  })

  /** Rows actually rendered; relationLimit 0 means all. */
  const relationRows = computed(() => {
    const rows = relations.value || []
    return relationLimit.value > 0 ? rows.slice(0, relationLimit.value) : rows
  })

  /** Refs controlled by the player, used to highlight relation rows. */
  const playerRefs = computed(
    () =>
      new Set(
        (allCharacters.value || [])
          .filter((c) => c.controller === 'player')
          .map((c) => c.ref)
          .filter(Boolean)
      )
  )
  function isPlayerRef(ref) {
    return !!ref && playerRefs.value.has(ref)
  }

  /** Open the causality drawer from an event row or card. */
  function openCausality(event) {
    if (!event?.id) return
    causalityEventId.value = Number(event.id)
    causalityVisible.value = true
  }

  /** Format numbers with two decimals; empty values show a dash. */
  function fmtNum(v) {
    if (v === null || v === undefined || v === '') return '—'
    const n = Number(v)
    if (Number.isNaN(n)) return String(v)
    return Number.isInteger(n) ? String(n) : n.toFixed(2)
  }

  /** Game hour to "Day N HH:00", counted from the world start. */
  function fmtHour(h) {
    if (h === null || h === undefined) return '—'
    const day = Math.floor(Number(h) / 24) + 1
    const hour = String(Number(h) % 24).padStart(2, '0')
    return t('observe.time.dayHour', { day, hour })
  }

  /** Fallback time text when gameTimeText is missing. */
  function timeText(node) {
    if (!node) return '—'
    if (node.gameDay === null || node.gameDay === undefined) return '—'
    return t('observe.time.dayAndHour', { day: node.gameDay, hour: node.gameHour })
  }

  /** Localized event kind; unknown kinds stay raw so new ones remain visible. */
  function kindLabel(kind) {
    if (!kind) return t('observe.kinds.fallback')
    const hit = kindOptions.value.find((k) => k.value === kind)
    if (hit) return hit.label
    // The filter covers only the common kinds; recent events also include engine kinds.
    const map = {
      memory: 'observe.kinds.memory',
      system: 'observe.kinds.system',
      stimulus: 'observe.kinds.stimulus',
      scene: 'observe.kinds.scene',
      birth: 'observe.kinds.birth',
      death: 'observe.kinds.death',
      fact: 'observe.kinds.fact',
      relation: 'observe.kinds.relation',
      move_encounter: 'observe.kinds.moveEncounter',
      dialog: 'observe.kinds.dialog',
      roleplay: 'observe.kinds.npcRoleplay',
      world_frame: 'observe.kinds.worldFrame',
      evolution: 'observe.kinds.evolutionArchive',
      manual: 'observe.kinds.manual',
      crowd: 'observe.kinds.crowd',
      common: 'observe.kinds.crowd'
    }
    return map[kind] ? t(map[kind]) : kind
  }

  /** Localized character type label. */
  function charTypeLabel(type) {
    if (type === 'special') return t('observe.common.specialType')
    if (type === 'common') return t('observe.common.commonType')
    return type || '—'
  }

  /** Run a loader, surfacing errors without rejecting or blanking the page. */
  async function guard(key, fn, label) {
    loading.value[key] = true
    try {
      await fn()
      if (error.value && error.value.includes(label)) error.value = ''
    } catch (e) {
      error.value = t('observe.guard.failed', { label, message: e?.message || e })
    } finally {
      loading.value[key] = false
    }
  }

  /** Overview; the list response also seeds the location and character filters. */
  async function loadOverview() {
    await guard(
      'overview',
      async () => {
        overview.value = await fetchWorldGraphOverview(projectId)
      },
      t('observe.labels.overview')
    )
  }

  /** Location list. */
  async function loadLocations() {
    await guard(
      'locations',
      async () => {
        locations.value = (await fetchWorldGraphLocations(projectId)) || []
      },
      t('observe.labels.locations')
    )
  }

  /** Location view. */
  async function openLocation(id) {
    activeLocationId.value = id
    locationView.value = null
    await guard(
      'locationView',
      async () => {
        locationView.value = await fetchWorldGraphLocationView(projectId, id)
      },
      t('observe.labels.locationsDetail')
    )
  }

  /** Character list with facet filters. */
  async function loadCharacters() {
    const params = {}
    if (charType.value) params.type = charType.value
    if (charLocationId.value) params.locationId = charLocationId.value
    await guard(
      'characters',
      async () => {
        characters.value = (await fetchWorldGraphCharacters(projectId, params)) || []
        if (!charType.value && !charLocationId.value) allCharacters.value = characters.value
      },
      t('observe.labels.characters')
    )
  }

  /** Character view. */
  async function openCharacter(id) {
    activeCharacterId.value = id
    characterView.value = null
    await guard(
      'characterView',
      async () => {
        characterView.value = await fetchWorldGraphCharacterView(projectId, id)
      },
      t('observe.labels.charactersDetail')
    )
  }

  /** Open a present character beside the location instead of leaving the location context. */
  function openCharacterFrom(c) {
    openChildPane('character', c.id, c.name, 'locations')
  }

  /** Clear character filters so cross-facet navigation can always find its target. */
  function resetCharFilters() {
    charType.value = ''
    charLocationId.value = null
    loadCharacters()
  }

  /** Event list. */
  async function loadEvents() {
    const params = { limit: eventLimit.value }
    if (eventKind.value) params.kind = eventKind.value
    if (eventCharacterId.value) params.characterId = eventCharacterId.value
    await guard(
      'events',
      async () => {
        events.value = (await fetchWorldGraphEvents(projectId, params)) || []
      },
      t('observe.labels.events')
    )
  }

  /** Relation list. */
  async function loadRelations() {
    const params = {}
    if (relationCharacterId.value) params.characterId = relationCharacterId.value
    await guard(
      'relations',
      async () => {
        relations.value = (await fetchWorldGraphRelations(projectId, params)) || []
      },
      t('observe.labels.relations')
    )
  }

  /** Faction list. */
  async function loadFactions() {
    await guard(
      'factions',
      async () => {
        factions.value = (await fetchWorldGraphFactions(projectId)) || []
      },
      t('observe.labels.factions')
    )
  }

  /** Faction view. */
  async function openFaction(id) {
    activeFactionId.value = id
    factionView.value = null
    await guard(
      'factionView',
      async () => {
        factionView.value = await fetchWorldGraphFactionView(projectId, id)
      },
      t('observe.labels.factionsDetail')
    )
  }

  /** Row context menu: open details or copy the entity name or reference in one step. */
  function openNodeMenu(ev, kind, node, open) {
    const idText = node.ref || String(node.id)
    openContextMenu(ev, {
      title: t('observe.menu.title', { kind, name: node.name || idText }),
      context: { kind, node },
      items: [
        { key: 'open', label: t('observe.menu.openDetail'), icon: 'ic_public_arrow_right', run: open },
        {
          key: 'copy-name',
          label: t('observe.menu.copyName'),
          icon: 'ic_public_copy',
          run: () => copyText(node.name, t('observe.menu.nameWhat'))
        },
        {
          key: 'copy-id',
          label: t('observe.menu.copyId', { id: idText }),
          icon: 'ic_public_copy',
          run: () => copyText(idText, t('observe.menu.idWhat'))
        }
      ]
    })
  }

  /** Copy text to the clipboard, reporting failures instead of throwing. */
  async function copyText(text, what) {
    if (!text) {
      ElMessage.warning(t('observe.menu.nothingToCopy', { what }))
      return
    }
    try {
      await navigator.clipboard.writeText(String(text))
      ElMessage.success(t('observe.menu.copied', { what }))
    } catch (_) {
      ElMessage.warning(t('observe.menu.clipboardDenied'))
    }
  }

  /** Macro node. */
  async function loadMacro() {
    await guard(
      'macro',
      async () => {
        macro.value = await fetchWorldGraphMacro(projectId)
      },
      t('observe.labels.macro')
    )
  }

  return {
    projectId,
    tab,
    error,
    loading,
    overview,
    locations,
    locationView,
    activeLocationId,
    characters,
    allCharacters,
    characterView,
    activeCharacterId,
    events,
    relations,
    causalityVisible,
    causalityEventId,
    factions,
    factionView,
    activeFactionId,
    macro,
    locationPanes,
    characterPanes,
    factionPanes,
    childTarget,
    childCharView,
    childFactionView,
    childLoading,
    openChildPane,
    closeChildPane,
    openFromChild,
    charType,
    charLocationId,
    charTypeOptions,
    eventKind,
    eventCharacterId,
    eventLimit,
    relationCharacterId,
    relationLimit,
    kindOptions,
    countCells,
    macroCells,
    factionRelationRows,
    relationRows,
    isPlayerRef,
    openCausality,
    fmtNum,
    fmtHour,
    timeText,
    kindLabel,
    charTypeLabel,
    openNodeMenu,
    loadOverview,
    loadLocations,
    openLocation,
    loadCharacters,
    openCharacter,
    openCharacterFrom,
    resetCharFilters,
    loadEvents,
    loadRelations,
    loadFactions,
    openFaction,
    loadMacro
  }
}
