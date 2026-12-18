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
 * Shared metadata and pure helpers for the model provider page.
 *
 * Role labels and the context window notation are used by the provider card, the model
 * table, the model dialog and the composable messages. Keeping one copy prevents the
 * drift that already happened once, when a role label was updated in one place and
 * missed in two others. This module holds data and pure functions only.
 *
 * Labels resolve through the i18n catalog on every access, so a locale switch re-renders
 * them without rebuilding anything.
 */
import { t } from '@/i18n'

/** Tag colour per role; the display text lives in the catalog */
export const ROLE_META = {
  text: { tag: 'primary' },
  embedding: { tag: 'warning' },
  decision: { tag: 'success' }
}

/** Role order used by chips, selects and radio groups */
export const roleOrder = ['text', 'embedding', 'decision']

/** Normalise an unknown role to text so callers never see a missing catalog key */
function roleKey(role) {
  return ROLE_META[role] ? role : 'text'
}

/** Role metadata (unknown roles fall back to text) */
export function roleMeta(role) {
  return ROLE_META[roleKey(role)]
}

/** Full role label, for example the text model entry in a select */
export function roleLabel(role) {
  return t(`settings.modelApi.role.${roleKey(role)}.label`)
}

/** Short role label, for example the footer summary */
export function roleShort(role) {
  return t(`settings.modelApi.role.${roleKey(role)}.short`)
}

/** One line explanation of what a role is used for */
export function roleHint(role) {
  return t(`settings.modelApi.role.${roleKey(role)}.hint`)
}

/** Models under a provider; the API may omit them */
export function modelList(p) {
  return p?.models || []
}

/** Count of models with a given role, shared by the chips and the card footer */
export function countByRole(p, role) {
  return modelList(p).filter((m) => (m.role || 'text') === role).length
}

// Context window: display string and token count

/** Tokens to display string: 128000 to 128K, 1048576 to 1M, zero or empty to empty */
export function formatCtx(n) {
  if (!n || n <= 0) return ''
  if (n >= 1000000) {
    const v = n / 1000000
    return `${Number.isInteger(v) ? v : v.toFixed(1)}M`
  }
  if (n >= 1000) {
    const v = n / 1000
    return `${Number.isInteger(v) ? v : v.toFixed(1)}K`
  }
  return String(n)
}

/** Display string to tokens, accepting 128K, 1M or a plain number; null means invalid */
export function parseCtx(text) {
  if (text === null || text === undefined) return 0
  const raw = String(text).trim()
  if (!raw) return 0
  const m = raw.match(/^([0-9]+(?:\.[0-9]+)?)\s*([kKmM]?)$/)
  if (!m) return null
  const unit = m[2].toLowerCase()
  const mul = unit === 'k' ? 1000 : unit === 'm' ? 1000000 : 1
  const n = Math.round(Number(m[1]) * mul)
  if (!Number.isFinite(n) || n < 0) return null
  return n
}
