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

import { t } from '@/i18n'

/**
 * Shortcut table, the single authority shared by AppShell's key dispatch and the shortcut help panel.
 *
 * Global shortcuts all carry Ctrl or Alt. The tavern layout spreads its shortcuts over three scripts
 * and leans on bare keys such as Up or Enter, but this app has inputs everywhere (dialogue, prompt,
 * search) where a bare key is too easy to hit by accident. Keys that belong inside an input, like
 * Enter to send or Up to edit the last message, stay with the dialogue page and are listed here only
 * so the help panel can show them.
 *
 * The id matches the dispatch branch in AppShell; labels and conditions live in the message catalog
 * so the table stays language-neutral.
 */
export const SHORTCUTS = [
  { id: 'command', group: 'global', keys: ['Ctrl', 'K'] },
  { id: 'help', group: 'global', keys: ['?'] },
  { id: 'sidebar', group: 'global', keys: ['Ctrl', 'B'] },
  { id: 'theme', group: 'global', keys: ['Ctrl', 'Shift', 'L'] },
  { id: 'density', group: 'global', keys: ['Ctrl', 'Shift', 'D'] },
  { id: 'escape', group: 'global', keys: ['Esc'] },
  { id: 'domain', group: 'global', keys: ['Alt', '1–5'] },
  { id: 'tour', group: 'global', keys: ['Ctrl', 'Shift', 'T'] },
  { id: 'assistant', group: 'global', keys: ['Ctrl', 'Shift', 'A'] },

  // In-page keys owned by their pages; listed here only so the help panel can document them
  { id: 'chat-send', group: 'chat', keys: ['Enter'] },
  { id: 'chat-regen', group: 'chat', keys: ['Ctrl', 'Enter'] },
  { id: 'chat-continue', group: 'chat', keys: ['Alt', 'Enter'] },
  { id: 'chat-jump', group: 'chat', keys: ['Ctrl', 'Shift', '↑ / ↓'] },
  { id: 'chat-edit', group: 'chat', keys: ['↑ / Ctrl+↑'] }
]

/** Shortcut group order, used by the help panel to keep a stable section sequence */
export const SHORTCUT_GROUPS = [{ key: 'global' }, { key: 'chat' }]

/**
 * Convert a shortcut id into the camelCase segment used in message keys, so `chat-send`
 * resolves as `shell.shortcuts.chatSend.title`.
 */
export function shortcutKey(id) {
  return String(id || '').replace(/-([a-z0-9])/g, (_, c) => c.toUpperCase())
}

/**
 * Read one localized field of a shortcut: title, desc or when.
 */
export function shortcutText(id, field) {
  return t(`shell.shortcuts.${shortcutKey(id)}.${field}`)
}

/** Localized group label */
export function shortcutGroupName(groupKey) {
  return t(`shell.shortcutGroup.${groupKey}`)
}

/**
 * Map a keyboard event to a shortcut id.
 *
 * Returns null when nothing matches.
 */
export function matchShortcut(ev) {
  const ctrl = ev.ctrlKey || ev.metaKey
  const key = ev.key
  const lower = typeof key === 'string' ? key.toLowerCase() : ''

  // '?' comes from Shift+/ on most layouts
  if (!ctrl && !ev.altKey && key === '?') return 'help'
  if (ctrl && !ev.shiftKey && !ev.altKey && lower === 'k') return 'command'
  if (ctrl && !ev.shiftKey && !ev.altKey && lower === 'b') return 'sidebar'
  if (ctrl && ev.shiftKey && !ev.altKey && lower === 'l') return 'theme'
  if (ctrl && ev.shiftKey && !ev.altKey && lower === 'd') return 'density'
  if (ctrl && ev.shiftKey && !ev.altKey && lower === 't') return 'tour'
  if (ev.altKey && !ctrl && !ev.shiftKey && /^[1-5]$/.test(key)) return `domain-${key}`
  if (key === 'Escape') return 'escape'
  return null
}

/**
 * Whether the event came from an editable control (input, textarea, rich text).
 * Global shortcuts step aside while the user is typing, except the modified system keys.
 */
export function isEditableTarget(target) {
  if (!target || !target.tagName) return false
  const tag = target.tagName.toLowerCase()
  if (tag === 'input' || tag === 'textarea' || tag === 'select') return true
  return !!target.isContentEditable
}

/** Render a key array as the string shown in the help panel */
export function formatKeys(keys) {
  return (keys || []).join(' + ')
}
