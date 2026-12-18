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

import { ref, computed } from 'vue'

/**
 * Command registry, the shared base for the palette, shortcuts and the context menu.
 *
 * Any page can register an executable action as a globally searchable command instead of hard-coding
 * it into the palette. The shell registers navigation, theme, density and drawer commands; feature
 * pages register their own on mount (add character, rerun world init) and unregister on unmount.
 *
 * A command looks like this:
 * {
 *   id: 'nav.sandbox',          unique across the app
 *   title: 'Go to the sandbox', shown in the palette
 *   group: 'Navigation',        the palette clusters by this label
 *   icon: 'ic_gallery_map_all', a HIcon name
 *   keywords: ['sandbox', '3d'], extra search terms, matched case-insensitively
 *   hotkey: 'Ctrl+K',           optional, shown on the right of the row
 *   run: (ctx) => {},           the action, ctx is injected by the caller
 *   enabled: () => true         optional, hides the command while it returns false
 * }
 *
 * The registry is a module-level singleton shared across components but holds metadata only, never
 * component state, so a page must unregister its commands on unmount or they keep pointing at a
 * destroyed component.
 */

/** Reactive command list; re-registering an id replaces the previous entry */
const commands = ref([])

/** Register a command, replacing any existing command with the same id */
export function registerCommand(cmd) {
  if (!cmd || !cmd.id) return
  const idx = commands.value.findIndex((c) => c.id === cmd.id)
  if (idx >= 0) {
    const next = commands.value.slice()
    next[idx] = cmd
    commands.value = next
  } else {
    commands.value = [...commands.value, cmd]
  }
}

/** Register a batch, as pages do on mount */
export function registerCommands(list) {
  ;(list || []).forEach(registerCommand)
}

/** Remove one command */
export function unregisterCommand(id) {
  commands.value = commands.value.filter((c) => c.id !== id)
}

/** Remove every command whose id starts with the prefix, so a page can clean up in one call */
export function unregisterCommandsByPrefix(prefix) {
  commands.value = commands.value.filter((c) => !c.id.startsWith(prefix))
}

/** All currently available commands, with those whose enabled() returns false filtered out */
export const allCommands = computed(() => commands.value.filter((c) => !c.enabled || c.enabled()))

/**
 * Filter by keyword with a small deterministic score: exact title, then title prefix, then title
 * substring, then keyword match, then group match. Kept dependency-free so ordering stays stable.
 */
export function filterCommands(keyword, limit = 40) {
  const kw = String(keyword || '')
    .trim()
    .toLowerCase()
  const list = allCommands.value
  if (!kw) return list.slice(0, limit)
  const scored = []
  for (const c of list) {
    const title = (c.title || '').toLowerCase()
    const group = (c.group || '').toLowerCase()
    const keys = (c.keywords || []).map((k) => String(k).toLowerCase())
    let score = -1
    if (title === kw) score = 100
    else if (title.startsWith(kw)) score = 80
    else if (title.includes(kw)) score = 60
    else if (keys.some((k) => k === kw)) score = 55
    else if (keys.some((k) => k.includes(kw))) score = 40
    else if (group.includes(kw)) score = 20
    else if ((c.id || '').toLowerCase().includes(kw)) score = 10
    if (score >= 0) scored.push({ c, score })
  }
  return scored
    .sort((a, b) => b.score - a.score)
    .map((s) => s.c)
    .slice(0, limit)
}

/** Look a command up by id */
export function findCommand(id) {
  return allCommands.value.find((c) => c.id === id) || null
}

/**
 * Run a command through one guarded entry shared by the palette, shortcuts and the context menu,
 * so a throwing command cannot break the other callers.
 *
 * Returns whether the command ran.
 */
export function executeCommand(id, ctx) {
  const cmd = findCommand(id)
  if (!cmd || typeof cmd.run !== 'function') return false
  try {
    cmd.run(ctx)
    return true
  } catch (e) {
    console.error('[commandRegistry] 命令执行失败:', id, e)
    return false
  }
}
