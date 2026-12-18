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
 * Resolution helpers for values that originate outside the message catalog.
 *
 * The backend is not localized, so enumerations it sends back (`daily`,
 * `world.advance`, `SWITCH_REQUIRED`) are mapped here. Unknown values are returned
 * verbatim: a Chinese enum inside an English page is acceptable, a raw key path
 * is not.
 */

import { i18n } from './index'

/**
 * Flatten an enum value into a key segment.
 *
 * Dots become underscores because vue-i18n treats a dot as a nesting separator, and
 * `world.advance` would otherwise look for a nested `world` object instead of one
 * flat entry.
 */
export function normalizeBackendValue(value) {
  return String(value ?? '')
    .trim()
    .toLowerCase()
    .replace(/[.\s-]+/g, '_')
}

/**
 * Translate a backend enumeration value.
 *
 * Returns the fallback, then the raw value, when no entry exists. Callers pass a
 * fallback only when the raw value would be meaningless to a user.
 */
export function tBackend(kind, value, fallback) {
  const raw = value ?? ''
  if (raw === '') return fallback ?? ''
  const key = `backend.${kind}.${normalizeBackendValue(raw)}`
  if (i18n.global.te(key)) return i18n.global.t(key)
  return fallback ?? String(raw)
}
