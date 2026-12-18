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

import { computed, ref, watchEffect } from 'vue'
import { storeToRefs } from 'pinia'
import { useLayoutStore, SIDEBAR_COLLAPSED_WIDTH, SIDEBAR_MIN_WIDTH, SIDEBAR_MAX_WIDTH } from '@/shared/store/layout'

/**
 * Shell breakpoints. The authoritative values are the CSS tokens --bp-shell-rail and
 * --bp-shell-overlay in variables.css, and the two constants here must match them; change both
 * together and define breakpoints nowhere else.
 *
 * The desktop window always opens at 16:9 with a 1280x720 logical baseline, and at that baseline the
 * sidebar must stay expanded by default, so the auto-collapse threshold sits at 1120: the sidebar
 * only folds into an icon rail once the window is dragged clearly below the baseline. The previous
 * value of 1440 collapsed it at the baseline itself, contradicting that default.
 */
export const BREAKPOINT_MEDIUM = 1120 // = --bp-shell-rail: below this the sidebar folds to an icon rail
export const BREAKPOINT_SMALL = 960 // = --bp-shell-overlay: below this the sidebar becomes a slide-in overlay

/**
 * Phone tier, equal to the --bp-phone token.
 *
 * Calibrated on the two portrait canvases this product targets, 19.5:9 (390x844) and sqrt(2):1
 * (390x552 and 596x844): the widest edge is 596, so 700 leaves a margin and still sits far below the
 * desktop baseline of 1280 and the shell's own 960/1120 thresholds. The tier is written to
 * <html data-viewport="phone"> so tokens and pages switch from one attribute instead of a per-file
 * media query, which is how six different wild breakpoints appeared in the first place.
 */
export const BREAKPOINT_PHONE = 700

/**
 * Content narrowness threshold, equal to the --bp-content-narrow token.
 *
 * Pages cannot judge narrowness from the viewport: at the 1280 baseline the expanded sidebar takes
 * 288px, leaving about 992px of content. 1152 is the content width the old 1440 viewport produced
 * after the sidebar and margins, so pages reach the same conclusion they used to at every tier while
 * no longer depending on the shell shape: collapsing the sidebar widens the content and the page
 * returns to its wide layout by itself.
 */
export const BREAKPOINT_CONTENT = 1152

/** Gap between sidebar and content, one on each side; the sandbox 3D view needs the same value to extend left */
export const SIDEBAR_MARGIN = 12

/** Viewport width, a module-level singleton so the app binds one listener instead of one per component */
const viewportWidth = ref(typeof window === 'undefined' ? BREAKPOINT_MEDIUM : window.innerWidth)
let mediaBound = false

function bindViewport() {
  if (mediaBound || typeof window === 'undefined') return
  mediaBound = true
  window.addEventListener(
    'resize',
    () => {
      viewportWidth.value = window.innerWidth
    },
    { passive: true }
  )
}

/**
 * Shell layout composable.
 *
 * Collapses the chain from viewport breakpoint to sidebar shape to CSS variables into one place, so
 * pages and components read tokens instead of computing sizes. It also wraps drawer toggling with the
 * mutual exclusion and layered Escape rules.
 *
 * Three shapes, per design spec §3.3, with thresholds recalibrated for the 16:9 1280x720 baseline:
 * - wide (1120 and up): the sidebar stays expanded at the remembered width, which is where the 1280
 *   baseline lands, so every window opens with an expanded sidebar.
 * - medium (960 to 1119): once the window is dragged clearly below the baseline the sidebar narrows
 *   to the 56px icon rail, and a manual expand overrides that.
 * - overlay (below 960): the sidebar slides in over the content, which then takes the full width.
 *
 * Second key job: writing --shell-side-w and --sb-inset-left dynamically. The previous version
 * hard-coded --sb-inset-left: 264px in CSS, so any width change shifted the sandbox 3D canvas; the
 * values are now injected from measurement, which decouples the two.
 *
 * Call it once in any component that must follow the layout. The CSS variables update through a
 * watchEffect, so nothing needs to trigger them by hand.
 */
export function useShellLayout() {
  const layout = useLayoutStore()
  const { sidebarWidth, sidebarCollapsed, density, contentMode } = storeToRefs(layout)

  bindViewport()

  /** Current shape: wide, medium or overlay */
  const shellMode = computed(() => {
    if (viewportWidth.value < BREAKPOINT_SMALL) return 'overlay'
    if (viewportWidth.value < BREAKPOINT_MEDIUM) return 'medium'
    return 'wide'
  })

  /**
   * Effective sidebar width in px.
   * In overlay mode it only takes the remembered width while slid open and is 0 when closed; the old
   * implementation always returned the remembered width, so on narrow screens the sidebar kept its
   * slot, the content stayed squeezed and the scrim appeared over a sidebar that never moved.
   */
  const effectiveSidebarWidth = computed(() => {
    if (shellMode.value === 'overlay') return layout.overlaySidebarOpen ? sidebarWidth.value : 0
    if (shellMode.value === 'medium' && !layout.sidebarManualExpand) return SIDEBAR_COLLAPSED_WIDTH
    return sidebarCollapsed.value ? SIDEBAR_COLLAPSED_WIDTH : sidebarWidth.value
  })

  /** Whether the sidebar is in the narrow icon rail, which hides labels and switches to tooltips */
  const sidebarIsIconOnly = computed(
    () => shellMode.value !== 'overlay' && effectiveSidebarWidth.value <= SIDEBAR_COLLAPSED_WIDTH + 4
  )

  /** Usable content width, for pages that draw adaptively such as the relation topology */
  const contentAreaWidth = computed(() => {
    const sb = shellMode.value === 'overlay' ? 0 : effectiveSidebarWidth.value + SIDEBAR_MARGIN * 2
    return Math.max(320, viewportWidth.value - sb)
  })

  /** Whether the content area is narrow, the page-side signal for degrading a layout.
   *
   * Testing shellMode !== 'wide' would misjudge the 1280 baseline as wide, because the shell deciding
   * the sidebar should be expanded does not mean the page has room for three columns. This measures
   * the real content width and follows both the sidebar width and a manual collapse, which makes it
   * the only correct degradation signal on the page side.
   */
  const contentIsNarrow = computed(() => contentAreaWidth.value < BREAKPOINT_CONTENT)

  /**
   * Phone tier: portrait phones, where a page has no room for a side column at all.
   *
   * It is a separate signal rather than a fourth shellMode because the shell shape on a phone is
   * still "overlay"; what changes is that pages must stop drawing side columns and side-by-side
   * panels. Kept apart from contentIsNarrow as well: that one is measured on the content area and
   * stays true from 1152 down, so it cannot distinguish a squeezed desktop window from a phone.
   */
  const isPhone = computed(() => viewportWidth.value < BREAKPOINT_PHONE)

  /** Write layout values into CSS variables, the single source for styling; returns them for test assertions */
  function applyCssVars() {
    if (typeof document === 'undefined') return
    const root = document.documentElement
    root.style.setProperty('--shell-side-w', `${effectiveSidebarWidth.value}px`)
    root.style.setProperty('--shell-side-margin', `${SIDEBAR_MARGIN}px`)
    // How far the sandbox 3D canvas extends left equals the content's left edge distance from the
    // viewport edge: left margin plus sidebar plus right margin. Both margins count, so multiply by
    // two; the old version counted one only because the sidebar's right edge touched the content.
    root.style.setProperty('--sb-inset-left', `${effectiveSidebarWidth.value + SIDEBAR_MARGIN * 2}px`)
    root.setAttribute('data-density', density.value)
    root.setAttribute('data-content-mode', contentMode.value)
    root.setAttribute('data-shell-mode', shellMode.value)
    // Phone tier: a single attribute the tokens and pages hang off, so no component needs its own
    // breakpoint literal (which is how the six stray media queries in the pages came about).
    root.setAttribute('data-viewport', isPhone.value ? 'phone' : 'desktop')
  }

  // Reactive sync: any layout value change writes the CSS variables immediately
  watchEffect(() => {
    applyCssVars()
  })

  /** Drag to resize on PointerEvent; ignored while dragEnabled is off */
  function startResize(ev) {
    if (!layout.dragEnabled || typeof window === 'undefined') return
    const startX = ev.clientX
    const startW = effectiveSidebarWidth.value
    try {
      ev.currentTarget?.setPointerCapture?.(ev.pointerId)
    } catch (_) {
      /* Ignored where pointer capture is unsupported */
    }

    const onMove = (e) => {
      const next = Math.min(SIDEBAR_MAX_WIDTH, Math.max(SIDEBAR_MIN_WIDTH, startW + (e.clientX - startX)))
      layout.setSidebarWidth(next)
      // Dragging while auto-collapsed counts as a deliberate expand, and a collapsed sidebar opens first
      if (shellMode.value === 'medium') layout.setSidebarManualExpand(true)
      if (shellMode.value !== 'overlay' && sidebarCollapsed.value) layout.toggleSidebar(false)
    }
    const onUp = () => {
      window.removeEventListener('pointermove', onMove)
      window.removeEventListener('pointerup', onUp)
      window.removeEventListener('pointercancel', onUp)
      document.body.classList.remove('is-resizing')
    }
    document.body.classList.add('is-resizing')
    window.addEventListener('pointermove', onMove)
    window.addEventListener('pointerup', onUp)
    window.addEventListener('pointercancel', onUp)
  }

  /** Double-clicking the handle restores the default width and automatic behaviour */
  function resetWidth() {
    layout.resetSidebarWidth()
    layout.setSidebarManualExpand(false)
  }

  /** Toggle the sidebar, folding it or sliding it in depending on the current shape */
  function toggleSidebar() {
    if (shellMode.value === 'overlay') {
      layout.setOverlaySidebar(!layout.overlaySidebarOpen)
      return
    }
    if (shellMode.value === 'medium') {
      // In medium the sidebar auto-collapses to the icon rail and a manual expand overrides that.
      // Flipping sidebarCollapsed alone did nothing here because medium width is driven by
      // sidebarManualExpand, so the toggle now drives that flag: expanded toggles back to auto.
      const expanded = layout.sidebarManualExpand && !layout.sidebarCollapsed
      layout.setSidebarManualExpand(!expanded)
      layout.toggleSidebar(false)
      return
    }
    layout.toggleSidebar()
  }

  /** Close the overlay sidebar after a navigation, for the narrow-screen flow */
  function afterNavigate() {
    if (shellMode.value === 'overlay') layout.setOverlaySidebar(false)
  }

  return {
    // State
    shellMode,
    isPhone,
    effectiveSidebarWidth,
    sidebarIsIconOnly,
    contentAreaWidth,
    contentIsNarrow,
    sidebarWidth,
    sidebarCollapsed,
    // Actions
    applyCssVars,
    startResize,
    resetWidth,
    toggleSidebar,
    afterNavigate,
    layout
  }
}
