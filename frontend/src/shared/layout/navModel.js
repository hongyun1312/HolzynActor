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
 * Frontend navigation model, the single source of truth for project-space
 * information architecture.
 *
 * It describes which entries exist, which domain they belong to, which icon and
 * position they use, and nothing about wording. Labels live in the message
 * catalog and are resolved by navLabels.js, which keeps this file dependency free
 * and safe to import from any environment, including plain Node scripts.
 *
 * Conventions:
 * - Paths are relative (no /world/:id prefix); itemPath() assembles the rest.
 * - aliases lets an entry absorb older routes while the sidebar highlight falls
 *   back to the primary entry.
 * - hiddenInSidebar entries stay reachable from the command palette and deep links.
 * - Icon names must exist in the registry, otherwise HIcon renders nothing.
 */

/**
 * Operating modes.
 *
 * A mode answers what this layer is running: whether the world clock advances,
 * where the write boundary sits, and who owns the per-tick AI budget. The
 * capability matrix behind these keys comes from GET /api/modes/capabilities; the
 * frontend never keeps a second copy of it.
 *
 * routeReady=false means the mode has no page to enter yet. The switcher still
 * lists it so users can see the mode exists and why it is unavailable, but the
 * entry is disabled instead of navigating nowhere.
 */
export const MODES = [
  {
    key: 'world',
    icon: 'ic_public_worldclock',
    landing: 'sandbox',
    routeReady: true
  },
  {
    key: 'chat',
    icon: 'ic_public_message',
    landing: 'chat',
    routeReady: true
  }
]

/** Metadata of one mode; unknown keys fall back to the world mode. */
export function modeInfo(key) {
  return MODES.find((m) => m.key === key) || MODES[0]
}

/**
 * The four functional domains, in sidebar order.
 *
 * Labels are single words by design: the sidebar is 232px wide and a two-word
 * label gets truncated before the collapse threshold is reached.
 */
export const DOMAINS = [
  { key: 'world', icon: 'ic_public_worldclock', order: 1 },
  { key: 'cast', icon: 'ic_public_contacts', order: 2 },
  { key: 'mind', icon: 'ic_public_folder', order: 3 },
  { key: 'settings', icon: 'ic_public_settings', order: 4 }
]

/** Kept for older callers: the project space no longer has a pinned layer. */
export const PINNED_ITEMS = []

/**
 * Project-space navigation entries, grouped by DOMAINS order when rendered.
 *
 * Fields: key identifies the entry; domain places it; path is relative; aliases
 * are equivalent paths; hiddenInSidebar keeps it out of the sidebar while leaving
 * the command palette and deep links working; capability trims it per mode.
 */
export const NAV_ITEMS = [
  // Domain 1: world
  {
    key: 'sandbox',
    domain: 'world',
    icon: 'ic_gallery_map_all',
    path: 'sandbox',
    capability: 'world.advance'
  },
  {
    key: 'live',
    domain: 'world',
    icon: 'ic_public_play',
    path: 'live',
    capability: 'world.advance'
  },
  {
    key: 'timeline',
    domain: 'world',
    icon: 'ic_public_clock',
    path: 'timeline',
    capability: 'world.advance'
  },
  {
    key: 'world-detail',
    domain: 'world',
    icon: 'ic_public_file',
    path: 'world',
    aliases: ['world/edit']
  },
  // Overview and graph are low-frequency read-only pages: routed and reachable
  // from the command palette, but they do not take a sidebar row.
  {
    key: 'dashboard',
    domain: 'world',
    icon: 'ic_public_home',
    path: 'dashboard',
    capability: 'world.advance',
    hiddenInSidebar: true
  },
  {
    key: 'world-graph',
    domain: 'world',
    icon: 'ic_public_connection',
    path: 'graph',
    capability: 'world.advance',
    hiddenInSidebar: true
  },

  // Domain 2: cast
  {
    key: 'characters',
    domain: 'cast',
    icon: 'ic_public_contacts',
    path: 'characters'
  },
  // Dialogue covers both the running world and the frozen world; they are two
  // states of the same thing, so they share one entry.
  {
    key: 'chat',
    domain: 'cast',
    icon: 'ic_public_message',
    path: 'chat',
    aliases: ['dialogue']
  },
  {
    key: 'crowds',
    domain: 'cast',
    icon: 'ic_public_comments',
    path: 'crowds'
  },
  {
    key: 'topology',
    domain: 'cast',
    icon: 'ic_public_connection',
    path: 'topology',
    capability: 'relation.multi-role'
  },
  {
    key: 'lineage',
    domain: 'cast',
    icon: 'ic_public_albums',
    path: 'lineage'
  },

  // Domain 3: records
  {
    key: 'world-memory',
    domain: 'mind',
    icon: 'ic_public_time',
    path: 'world-memory',
    capability: 'memory.tiered'
  },
  {
    key: 'knowledge',
    domain: 'mind',
    icon: 'ic_public_highlight',
    path: 'knowledge',
    capability: 'memory.tiered'
  },
  {
    key: 'archive',
    domain: 'mind',
    icon: 'ic_public_folder',
    path: 'archive',
    capability: 'memory.tiered'
  },

  // Domain 4: settings
  // One settings entry; the page switches sub-pages with its own tabs so the
  // sidebar is not flooded by eight settings rows.
  {
    key: 'settings-entry',
    domain: 'settings',
    icon: 'ic_public_settings',
    path: 'settings/general',
    aliases: [
      'settings/apis',
      'settings/decision-model',
      'settings/prompts',
      'settings/usage',
      'settings/appearance',
      'settings/assistant',
      'settings/player-profile',
      'settings/update',
      'dialogue/settings/general',
      'dialogue/settings/apis',
      'dialogue/settings/decision-model',
      'dialogue/settings/prompts',
      'dialogue/settings/usage',
      'dialogue/settings/appearance',
      'dialogue/settings/assistant',
      'dialogue/settings/update',
      'dialogue/player-profile'
    ]
  },
  {
    key: 'usage',
    domain: 'settings',
    icon: 'ic_public_view_list',
    path: 'settings/usage',
    hiddenInSidebar: true
  }
]

/**
 * Settings sub-pages, the single source for the in-page tabs, the embedded
 * dialog tabs and the command palette entries derived from them.
 *
 * rel is the path segment below `settings/`; callers prepend their own prefix.
 * dialog marks the pages that can also render inside the settings dialog, so
 * the dialog never restates its own tab list.
 */
export const SETTINGS_SUB_ITEMS = [
  { key: 'general', rel: 'general', icon: 'ic_public_settings', dialog: true },
  { key: 'apis', rel: 'apis', icon: 'ic_public_connection', dialog: true },
  { key: 'decision-model', rel: 'decision-model', icon: 'ic_public_security' },
  { key: 'prompts', rel: 'prompts', icon: 'ic_public_edit', dialog: true },
  { key: 'usage', rel: 'usage', icon: 'ic_public_view_list', dialog: true },
  { key: 'appearance', rel: 'appearance', icon: 'ic_public_highlight' },
  { key: 'assistant', rel: 'assistant', icon: 'ic_public_message' },
  { key: 'player-profile', rel: 'player-profile', icon: 'ic_public_contacts' },
  { key: 'update', rel: 'update', icon: 'ic_public_download' }
]

/** Settings sub-page by keyword: its rel path and its key are both accepted. */
export function settingsItemOf(key) {
  return SETTINGS_SUB_ITEMS.find((i) => i.rel === key || i.key === key) || null
}

/** Whether a settings sub-page can be shown inside the settings dialog. */
export function settingsItemEmbedsInDialog(key) {
  return !!settingsItemOf(key)?.dialog
}

/** Kept for older callers: the interface split no longer exists. */
export const DIALOGUE_ITEMS = []
export const DIALOGUE_SETTINGS_ITEMS = []
export const DIALOGUE_SECTIONS = []

/**
 * Drawer panels, the single source for both AppShell rendering and the topbar
 * panel dropdown, so the two cannot drift apart.
 */
export const DRAWER_PANELS = [
  { id: 'cast', icon: 'ic_public_contacts', side: 'left', width: 320 },
  { id: 'mind', icon: 'ic_public_folder', side: 'left', width: 320 },
  { id: 'world', icon: 'ic_public_worldclock', side: 'left', width: 320 },
  { id: 'ai-runtime', icon: 'ic_public_refresh', side: 'right', width: 380 },
  { id: 'help', icon: 'ic_public_file', side: 'right', width: 360 }
]

/**
 * Topbar "more" menu, the single source for everything that used to sit as its
 * own resident icon.
 *
 * The topbar keeps two controls (this menu, application menu);
 * everything here is one click deeper. Groups render in this order and a group
 * with no visible item is dropped, which is what hides the drawer panels on
 * pages outside a world.
 */
export const TOPBAR_MORE_GROUPS = ['panels', 'runtime', 'settings', 'support']

/**
 * Entries of the "more" menu.
 *
 * kind=drawer toggles the drawer whose id matches the key, so the panel glyph
 * and wording come from DRAWER_PANELS instead of being restated here;
 * kind=settings opens the unified settings surface at the given tab.
 */
export const TOPBAR_MORE_ITEMS = [
  { key: 'cast', kind: 'drawer', group: 'panels', projectOnly: true },
  { key: 'mind', kind: 'drawer', group: 'panels', projectOnly: true },
  { key: 'world', kind: 'drawer', group: 'panels', projectOnly: true },
  { key: 'ai-runtime', kind: 'drawer', group: 'runtime' },
  { key: 'appearance', kind: 'settings', group: 'settings', tab: 'appearance', icon: 'ic_public_brightness' },
  { key: 'settings', kind: 'settings', group: 'settings', tab: 'general', icon: 'ic_public_settings' },
  { key: 'help', kind: 'drawer', group: 'support', hotkey: '?' }
]

/** Metadata of one drawer panel. */
export function drawerPanelOf(id) {
  return DRAWER_PANELS.find((p) => p.id === id) || null
}

/** "More" menu entries visible in the current context. */
export function topbarMoreItems({ hasProject = false } = {}) {
  return TOPBAR_MORE_ITEMS.filter((item) => hasProject || !item.projectOnly)
}

/**
 * Convert a kebab-case identifier into the camelCase segment used in message
 * keys, so `world-detail` resolves as `nav.item.worldDetail.name`.
 */
export function navKey(key) {
  return String(key || '').replace(/-([a-z0-9])/g, (_, c) => c.toUpperCase())
}

/** Entries of one domain, in declaration order. */
export function itemsOfDomain(domain, { includeHidden = false, mode = 'normal' } = {}) {
  return navItemsForMode(mode).filter((i) => i.domain === domain && (includeHidden || !i.hiddenInSidebar))
}

/**
 * Entries that the daily world mode hides.
 *
 * These pages read the macro layer and faction slices; a daily world returns empty
 * sets for both, so leaving them in place would show a shell of a page and imply
 * the world still has a macro simulation running. The map itself is not removed,
 * it is relabelled: a daily world still needs places, homes and movement.
 */
const DAILY_HIDDEN_KEYS = new Set(['live', 'dashboard', 'world-graph'])

/** Entries whose wording changes in daily mode while the route stays the same. */
const DAILY_OVERRIDE_KEYS = new Set(['sandbox'])

/**
 * Entries for a world mode, as copies so callers may mutate them safely.
 *
 * Entries carrying an overrideKey are labelled from nav.override.<mode>.<key>
 * instead of nav.item.<key>.
 */
export function navItemsForMode(mode) {
  const daily = mode === 'daily'
  return NAV_ITEMS.filter((i) => !daily || !DAILY_HIDDEN_KEYS.has(i.key)).map((i) => {
    const copy = { ...i }
    if (daily && DAILY_OVERRIDE_KEYS.has(i.key)) copy.overrideKey = 'daily'
    return copy
  })
}

/** Whether an entry is visible in the given world mode. */
export function isItemVisibleInMode(item, mode) {
  return mode !== 'daily' || !DAILY_HIDDEN_KEYS.has(item?.key)
}

/** Whether an entry matches the current route, including aliases and children. */
export function isItemActive(item, currentPath, projectId) {
  const paths = [item.path, ...(item.aliases || [])]
  return paths.some((p) => {
    const full = itemPath(projectId, p)
    return currentPath === full || currentPath.startsWith(full + '/')
  })
}

/** Assemble an in-project absolute path; returns '#' when no project is set. */
export function itemPath(projectId, relPath) {
  if (projectId === null || projectId === undefined || projectId === '') return '#'
  return `/world/${projectId}/${relPath}`
}

/** Reverse lookup from the current route to the matching entry. */
export function findItemByPath(currentPath, projectId, mode = 'normal') {
  const hits = navItemsForMode(mode).filter((i) => isItemActive(i, currentPath, projectId))
  if (!hits.length) return null
  // Most specific match first, so a prefix cannot shadow a deeper entry.
  hits.sort((a, b) => matchPathLen(b, currentPath, projectId) - matchPathLen(a, currentPath, projectId))
  return hits[0]
}

/** Longest matched path length, used to order ambiguous matches. */
function matchPathLen(item, currentPath, projectId) {
  const paths = [item.path, ...(item.aliases || [])]
  let max = 0
  for (const p of paths) {
    const full = itemPath(projectId, p)
    if (full !== '#' && currentPath.startsWith(full)) max = Math.max(max, full.length)
  }
  return max
}

/** Metadata of one domain. */
export function domainOf(key) {
  return DOMAINS.find((d) => d.key === key) || null
}

/**
 * Sidebar sections.
 *
 * Single-entry sections such as settings are flattened by SideNav, which avoids
 * rendering a group header and a child with the same name.
 */
export function sectionsOfInterface(mode = 'normal') {
  return DOMAINS.map((d) => ({
    key: d.key,
    icon: d.icon,
    items: itemsOfDomain(d.key, { mode })
  })).filter((s) => s.items.length > 0)
}

/** Every entry, including the ones hidden from the sidebar. */
export function allNavItems(mode = 'normal') {
  return navItemsForMode(mode)
}

/** Kept for older callers: the interface layer is no longer a navigation level. */
export function interfaceOfPath() {
  return 'fusheng'
}

export function interfaceInfo() {
  return { key: 'fusheng' }
}

export function itemsOfInterface() {
  return allNavItems()
}
