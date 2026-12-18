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
 * Label resolution for the navigation model.
 *
 * navModel.js stays free of i18n so it can be imported anywhere; this module owns
 * the key mapping. Keys are derived from the identifiers rather than stored beside
 * them, which means a renamed entry fails loudly as a missing message instead of
 * silently keeping a stale label.
 *
 * Lookups use the global translator, so a template calling these helpers re-renders
 * when the locale changes without any extra wiring.
 */

import { t } from '@/i18n'
import { navKey } from './navModel'

/** Name of a domain, by entry or by key. */
export function navDomainName(domain) {
  return t(`nav.domain.${domainKey(domain)}.name`)
}

/** Description of a domain, by entry or by key. */
export function navDomainDesc(domain) {
  return t(`nav.domain.${domainKey(domain)}.desc`)
}

/** Name of a navigation entry, honouring the current world mode override. */
export function navItemName(item) {
  return t(`${itemBase(item)}.name`)
}

/** Description of a navigation entry. */
export function navItemDesc(item) {
  return t(`${itemBase(item)}.desc`)
}

/** Name of an operating mode. */
export function navModeName(mode) {
  return t(`nav.mode.${modeKey(mode)}.name`)
}

/** Short label of an operating mode, used where the full name would not fit. */
export function navModeShort(mode) {
  return t(`nav.mode.${modeKey(mode)}.short`)
}

/** Description of an operating mode. */
export function navModeDesc(mode) {
  return t(`nav.mode.${modeKey(mode)}.desc`)
}

/** Name of a settings sub-page. */
export function navSettingsItemName(item) {
  return t(`nav.settingsItem.${navKey(item.key)}.name`)
}

/** Description of a settings sub-page. */
export function navSettingsItemDesc(item) {
  return t(`nav.settingsItem.${navKey(item.key)}.desc`)
}

/** Title of a drawer panel. */
export function navDrawerTitle(panel) {
  return t(`nav.drawer.${navKey(panel.id)}.title`)
}

/** Hint shown under a drawer panel title. */
export function navDrawerHint(panel) {
  return t(`nav.drawer.${navKey(panel.id)}.hint`)
}

/** Name of a topbar icon entry. */
export function navTopbarName(entry) {
  return t(`nav.topbar.${navKey(entry.key)}.name`)
}

/** Hint of a topbar icon entry. */
export function navTopbarHint(entry) {
  return t(`nav.topbar.${navKey(entry.key)}.hint`)
}

/** Name of the interface layer, kept for the single-shell compatibility shim. */
export function navInterfaceName() {
  return t('nav.interface.name')
}

/** Accepts either an entry object or a bare domain key. */
function domainKey(domain) {
  return typeof domain === 'string' ? domain : domain?.key
}

/** Accepts either a mode object or a bare mode key. */
function modeKey(mode) {
  return typeof mode === 'string' ? mode : mode?.key
}

/**
 * Base message path for one entry.
 *
 * Daily mode relabels a few entries without changing their route, so the override
 * namespace wins when the entry carries an overrideKey.
 */
function itemBase(item) {
  const key = navKey(item?.key)
  return item?.overrideKey ? `nav.override.${item.overrideKey}.${key}` : `nav.item.${key}`
}
