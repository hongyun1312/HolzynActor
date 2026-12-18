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
 * Locale persistence.
 *
 * Uses its own storage key rather than folding the locale into the theme or
 * layout records: those are per-machine presentation preferences and resetting
 * one must not silently change the reading language.
 */

import { isSupportedLocale } from './locale'

/** Storage key for the selected locale. */
export const LOCALE_STORAGE_KEY = 'holzyn.i18n.locale.v1'

/** Read the stored locale, or null when absent or corrupt. */
export function loadStoredLocale() {
  try {
    const raw = localStorage.getItem(LOCALE_STORAGE_KEY)
    return isSupportedLocale(raw) ? raw : null
  } catch (_) {
    return null
  }
}

/** Persist the selected locale; storage failures must never break switching. */
export function persistLocale(code) {
  try {
    localStorage.setItem(LOCALE_STORAGE_KEY, code)
  } catch (_) {
    /* Private mode or full quota: the in-memory choice still applies. */
  }
}
