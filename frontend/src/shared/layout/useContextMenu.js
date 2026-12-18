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

import { reactive } from 'vue'

/**
 * Global right-click context menu, module-level singleton state.
 *
 * It collapses the idea of right-clicking somewhere to get the actions for that place into one
 * renderer plus one action array, so pages stop writing their own floating menus. An earlier
 * version had three separate right-click and long-press menus with different labels and styling.
 *
 * Design points:
 * - The caller supplies the actions. The menu presets no business action and only renders and
 *   handles interaction: icon, label, disabled, danger color, divider and shortcut hint.
 * - Coordinates are already clamped. Near the right or bottom edge the menu folds back so it is
 *   never clipped, and its size is estimated from the item count rather than measured from the DOM.
 * - It closes on selection, Escape, outside click, scroll, resize and route change.
 * - No third-party menu library, and styling follows the theme tokens.
 *
 * Usage:
 * import { openContextMenu } from '@/shared/layout/useContextMenu'
 * openContextMenu(event, {
 *   title: 'NPC',
 *   items: [
 *     { key: 'a', label: 'Open details', icon: 'ic_public_arrow_right', run: () => ... },
 *     { divider: true },
 *     { key: 'b', label: 'Delete', danger: true, run: () => ... }
 *   ]
 * })
 */

/** Estimated row height in px, used for clamping and matching the CSS value */
const ITEM_H = 32
/** Estimated padding plus title height */
const CHROME_H = 26
/** Menu width, matching the CSS */
const MENU_W = 210
/** Minimum gap to the viewport edge */
const EDGE = 8

/** Singleton state rendered by ContextMenu.vue */
const state = reactive({
  /** Whether the menu is open */
  open: false,
  /** Clamped viewport coordinates */
  x: 0,
  y: 0,
  /** Optional menu title */
  title: '',
  /** Action array, described at the top of this file */
  items: [],
  /** Caller context, passed back untouched and never rendered */
  context: null
})

/**
 * Open the menu at the pointer position.
 *
 * The event supplies clientX and clientY; options carries items, an optional title and an optional
 * caller context.
 */
export function openContextMenu(event, options = {}) {
  const items = Array.isArray(options.items) ? options.items.filter(Boolean) : []
  if (!items.length) return
  const rows = items.filter((i) => !i.divider).length
  const height = rows * ITEM_H + CHROME_H + 12
  const vw = window.innerWidth || 1280
  const vh = window.innerHeight || 800
  let x = Number(event?.clientX) || 0
  let y = Number(event?.clientY) || 0
  if (x + MENU_W + EDGE > vw) x = Math.max(EDGE, vw - MENU_W - EDGE)
  if (y + height + EDGE > vh) y = Math.max(EDGE, vh - height - EDGE)
  state.x = x
  state.y = y
  state.title = options.title || ''
  state.items = items
  state.context = options.context ?? null
  state.open = true
}

/** Close the menu; items are kept so the fade-out animation has content and the render does not flash empty */
export function closeContextMenu() {
  state.open = false
}

/**
 * Read the menu state from a component.
 *
 * Returns the singleton state.
 */
export function useContextMenu() {
  return state
}
