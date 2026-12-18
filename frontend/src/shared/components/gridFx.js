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
 * Singleton entry point for grid tile bursts.
 *
 * The background layer owns its own engine and never routes through here. This module
 * only manages the burst layer on `--z-fx`: `GridTileFxLayer.vue` registers its host
 * through `mountOverlay(el)` on mount, and any caller can then use
 * `gridFx.burstAt(target, n)` without holding a component reference or an event bus.
 *
 * Bursts are triggered from the initialization page, the world generation pipeline and
 * future long-running tasks. Letting each of those build its own engine would mean two
 * tile layers, two sets of listeners and two palettes, which breaks the one-entry-per-
 * capability rule. So this module does exactly three things: mount and unmount the
 * host, resolve the anchor, and forward `burstAt`.
 *
 * Colours come from the same source as the background layer, the accent plus five
 * neighbours with lightness following `data-theme`, so a burst reads as the background
 * tiles lighting up rather than as a second colour scheme.
 */
import { DEFAULT_ACCENT, useTheme } from '@/shared/theme'
import { buildAccentPalette, createGridTileFx } from './gridTileFx'

const themeApi = useTheme()

/** Resolved per tile so theme and mode switches need no rebuild, as in the background layer */
function palette() {
  const dark = document.documentElement.hasAttribute('data-theme')
  return buildAccentPalette(themeApi.effectiveAccent.value, { dark, fallback: DEFAULT_ACCENT })
}

/** Currently mounted burst engine; at most one exists per document */
let layer = null

export const gridFx = {
  /**
   * Register the burst layer host, called by `GridTileFxLayer` on mount.
   *
   * Returns the existing handle when called again, so a second engine is never built.
   */
  mountOverlay(el) {
    if (!el) return null
    if (layer) return layer
    layer = createGridTileFx(el, { mode: 'overlay', palette })
    layer.start()
    return layer
  },

  /** Unregister, called by `GridTileFxLayer` on unmount: stop listeners and clear tiles */
  unmount() {
    if (!layer) return
    layer.destroy()
    layer = null
  },

  /**
   * Scatter `count` tiles around an anchor.
   *
   * The anchor is an element, whose bounding box centre is used, an `{x, y}` point, or a
   * selector string. A selector that matches nothing returns 0 instead of falling back to
   * the viewport centre, because tiles lighting up in the middle of an unrelated page
   * look more like a bug than like missing feedback.
   *
   * Returns the number of tiles actually created; 0 means the layer is not mounted, the
   * selector missed, or reduced motion is requested.
   */
  burstAt(target, count = 12) {
    if (!layer) return 0
    let anchor = target
    if (typeof target === 'string') {
      anchor = document.querySelector(target)
      if (!anchor) return 0
    }
    return layer.burstAt(anchor, count)
  },

  /** Whether the burst layer is ready; used by checks and debugging */
  isReady() {
    return !!layer
  }
}
