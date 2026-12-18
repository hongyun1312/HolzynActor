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
 * i18n runtime.
 *
 * One module owns the locale: components read it through `useI18n`, non-component
 * code reads it through the exported `t`. `setLocale` is the only writer, which
 * keeps persistence, the DOM attribute and every downstream bridge in one place.
 */

import { createI18n } from 'vue-i18n'
import {
  DEFAULT_LOCALE,
  FALLBACK_LOCALE,
  SUPPORTED_LOCALES,
  detectSystemLocale,
  isSupportedLocale,
  localeInfo,
  normalizeLocale
} from './locale'
import { loadStoredLocale, persistLocale } from './storage'
import zhCN from './locales/zh-CN'
import enUS from './locales/en-US'

export { DEFAULT_LOCALE, FALLBACK_LOCALE, SUPPORTED_LOCALES, isSupportedLocale, localeInfo, normalizeLocale }

/** Message trees keyed by locale code. */
const messages = {
  'zh-CN': zhCN,
  'en-US': enUS
}

/** Shared vue-i18n instance. Composition API mode, so `global.locale` is writable. */
export const i18n = createI18n({
  legacy: false,
  globalInjection: true,
  locale: DEFAULT_LOCALE,
  fallbackLocale: FALLBACK_LOCALE,
  messages,
  missingWarn: import.meta.env.DEV,
  fallbackWarn: false
})

/** Subscribers notified after a successful switch. */
const listeners = new Set()

/** Current locale code. */
export function currentLocale() {
  return i18n.global.locale.value
}

/** Translate outside a component. */
export function t(key, params) {
  return i18n.global.t(key, params)
}

/** Whether a key exists in the active locale. */
export function te(key) {
  return i18n.global.te(key)
}

/**
 * Subscribe to locale changes.
 *
 * Returns an unsubscribe function. Bridges use this instead of watching the ref
 * so they can be installed before mount and stay independent of Vue's scheduler.
 */
export function onLocaleChange(fn) {
  if (typeof fn !== 'function') return () => {}
  listeners.add(fn)
  return () => listeners.delete(fn)
}

/**
 * Apply a locale without notifying subscribers.
 *
 * Used during boot: bridges are installed afterwards and read the value directly,
 * so notifying here would only produce calls into half-initialised modules.
 */
function applyLocale(raw) {
  const code = normalizeLocale(raw)
  i18n.global.locale.value = code
  persistLocale(code)
  if (typeof document !== 'undefined') document.documentElement.setAttribute('lang', code)
  return code
}

/**
 * Switch the active locale.
 *
 * The single supported entry point: persists the choice, updates the document
 * language and notifies every registered bridge.
 */
export function setLocale(raw) {
  const code = applyLocale(raw)
  for (const fn of listeners) {
    try {
      fn(code)
    } catch (_) {
      /* A failing bridge must not block the switch itself. */
    }
  }
  return code
}

/**
 * Resolve the boot locale and apply it before the app mounts.
 *
 * Precedence is desktop main process, then stored choice, then system language.
 * The main process wins because it also drives the native shell: letting the two
 * disagree would show an English window frame around a Chinese splash screen.
 */
export async function initI18n() {
  let code = loadStoredLocale() || detectSystemLocale()
  const bridge = typeof window !== 'undefined' ? window.holzynDesktop?.i18n : null
  if (bridge?.getLocale) {
    try {
      const fromMain = await bridge.getLocale()
      if (isSupportedLocale(fromMain)) code = fromMain
    } catch (_) {
      /* Desktop bridge unavailable: the renderer choice still applies. */
    }
  }
  return applyLocale(code)
}
