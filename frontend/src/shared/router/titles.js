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
 * Document titles driven by the route name.
 *
 * Titles are resolved from `route.<camelCaseName>` rather than from route meta, so
 * one table covers every route and a renamed route becomes a visible miss instead
 * of a stale label. The product suffix is appended once here.
 *
 * The installer is separate from the router module so the router stays free of
 * presentation concerns and this can be registered after it without a cycle.
 */

import { onLocaleChange, t } from '@/i18n'

/** Message key for a route, or null when the route has no name. */
export function routeTitleKey(route) {
  const name = route?.name
  if (!name) return null
  return `route.${String(name).replace(/-([a-z0-9])/g, (_, c) => c.toUpperCase())}`
}

/** Localized title of a route, empty when unknown. */
export function routeTitle(route) {
  const key = routeTitleKey(route)
  return key ? t(key) : ''
}

/** Write the current title to the document, including the product suffix. */
export function applyDocumentTitle(route) {
  if (typeof document === 'undefined') return
  const title = routeTitle(route)
  const brand = t('common.brand.app')
  document.title = title ? `${title} · ${brand}` : brand
}

/**
 * Keep the document title in sync with navigation and with language changes.
 *
 * Registered after the router's own hooks so it always has the last word; a
 * language switch re-applies the title for the route already on screen.
 */
export function installDocumentTitles(router) {
  router.afterEach((to) => applyDocumentTitle(to))
  onLocaleChange(() => applyDocumentTitle(router.currentRoute.value))
}
