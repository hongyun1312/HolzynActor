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
 * Locale catalog and normalization.
 *
 * Only two locales ship today, so the list is static and small. Normalization is
 * deliberately forgiving: browsers and the desktop shell report values such as
 * `zh`, `zh-Hans-CN`, `en-GB` or `en_US`, and every one of them must map onto a
 * supported code instead of falling through to an empty UI.
 */

/** Supported locales, in the order the switcher renders them. */
export const SUPPORTED_LOCALES = [
  { code: 'zh-CN', label: '简体中文', shortLabel: '中' },
  { code: 'en-US', label: 'English', shortLabel: 'EN' }
]

/** Locale used when nothing else can be resolved. */
export const DEFAULT_LOCALE = 'zh-CN'

/**
 * Locale used when the active catalog has no entry for a key.
 *
 * English is the safe fallback for both interfaces: a missing Chinese entry must
 * never leak into an English screen, while a missing English entry should expose
 * the key path instead of a Chinese sentence that looks like a working page.
 */
export const FALLBACK_LOCALE = 'en-US'

/** Whether the code is one of the supported locales. */
export function isSupportedLocale(code) {
  return SUPPORTED_LOCALES.some((item) => item.code === code)
}

/**
 * Match a locale-like value against the shipped locales.
 *
 * Matching is prefix based because the platform may report a regional variant we
 * do not ship, such as `en-GB` or `zh-Hant`. Returns null when nothing matches so
 * callers can decide whether to fall back.
 */
function matchLocale(raw) {
  if (!raw) return null
  const value = String(raw).trim().toLowerCase()
  if (!value) return null
  if (value.startsWith('zh')) return 'zh-CN'
  if (value.startsWith('en')) return 'en-US'
  return null
}

/**
 * Normalize any locale-like input to a supported code.
 *
 * Unrecognized input falls back to the default rather than propagating a value
 * that has no messages behind it.
 */
export function normalizeLocale(raw) {
  return matchLocale(raw) || DEFAULT_LOCALE
}

/**
 * Resolve the locale to use on first launch.
 *
 * Reads the whole language list rather than `navigator.language` alone so a user
 * whose first choice is unavailable still gets their second choice. Runs outside
 * the browser too, where the default is returned.
 */
export function detectSystemLocale() {
  if (typeof navigator === 'undefined') return DEFAULT_LOCALE
  const languages =
    Array.isArray(navigator.languages) && navigator.languages.length ? navigator.languages : [navigator.language]
  for (const item of languages) {
    const matched = matchLocale(item)
    if (matched) return matched
  }
  return DEFAULT_LOCALE
}

/** Metadata of one supported locale, falling back to the first entry. */
export function localeInfo(code) {
  return SUPPORTED_LOCALES.find((item) => item.code === code) || SUPPORTED_LOCALES[0]
}

/** Output language codes understood by the backend world setting. */
export const CONTENT_LANGUAGES = [
  { code: 'zh-CN', label: '中文' },
  { code: 'en-US', label: 'English' }
]

/**
 * Language label handed to the model for a given interface locale.
 *
 * The backend resolves the same two words back to `zh-CN` / `en-US`, so a world created from an
 * English interface generates English content without the user having to pick anything.
 */
export function contentLanguageLabel(code) {
  return normalizeLocale(code) === 'en-US' ? 'English' : 'Simplified Chinese'
}
