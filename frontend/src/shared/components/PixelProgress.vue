<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0
-->
<!--
  Pixel block progress bar: a matrix of pixels, four rows by however many columns fit, each pixel 6px and
  butted against its neighbours, lighting up column by column as the percentage grows.

  A matrix reads as a pixel screen filling up, which shares the 10px grid language of the rest of the site,
  where a row of large blocks would read as a segmented meter and jump a whole block at a time.

  Columns come from container width divided by pixel size through a ResizeObserver, and the bar is exactly
  rows times pixel height with no gaps. Lighting is column first, so the right edge is always one growing
  vertical line rather than a line that fills across before starting the next row. Colours come from eight
  shades of the accent, scattered per pixel by a deterministic hash so a pixel never changes colour on
  re-render. Unlit pixels stay empty and the whole bar sits on a very faint track, because outlining hundreds
  of 6px cells turns the bar into a grid at a glance. Only the current column animates in, so lighting
  hundreds of pixels never starts hundreds of animations. The host exposes role progressbar with
  aria-valuenow and drops animation and transitions under prefers-reduced-motion.

  Device pixel alignment matters on Windows at 125 and 150 percent: a boundary landing on half a device pixel
  makes both neighbours cover the same physical pixel at 50 percent and leaks a 1px seam. The matrix is
  therefore nudged with translateX so its left edge lands on a whole device pixel, which is exact at 100 and
  150 percent. At 125 percent a cell is 7.5 device pixels and CSS layout units only go down to 1/64px, so
  every other boundary keeps a one device pixel softening, visible at 8x zoom but not at native scale.
-->
<template>
  <div
    ref="hostRef"
    class="pixel-progress"
    role="progressbar"
    :aria-valuenow="Math.round(safePercent)"
    aria-valuemin="0"
    aria-valuemax="100"
    :aria-label="label || t('common.text.progress')"
    :style="{ '--pp-pixel': `${pixelSize}px`, '--pp-cols': columns }"
  >
    <div
      ref="gridRef"
      class="pp-grid"
      aria-hidden="true"
      :style="shift ? { transform: `translateX(${shift}px)` } : null"
    >
      <span
        v-for="cell in cells"
        :key="cell.i"
        class="pp-pixel"
        :class="{ 'is-filled': cell.filled, 'is-front': cell.front }"
        :style="cell.filled ? { backgroundColor: cell.color } : null"
      />
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { DEFAULT_ACCENT, useTheme } from '@/shared/theme'
import { buildAccentShades } from './gridTileFx'

const { t } = useI18n()

const props = defineProps({
  /** Progress percentage from 0 to 100 */
  percentage: { type: Number, default: 0 },
  /** Accessible name for screen readers, such as the init progress label; falls back to a generic one */
  label: { type: String, default: '' },
  /** Edge length of one pixel in px; pixels are butted together with no gap */
  pixel: { type: Number, default: 6 },
  /** Matrix rows; three or four rows is the sweet spot for reading as a pixel strip */
  rows: { type: Number, default: 4 }
})

const themeApi = useTheme()

const hostRef = ref(null)
const gridRef = ref(null)
const hostWidth = ref(0)
let resizeObserver = null

/** Device pixel ratio, tracked for snapping only; it changes with browser zoom and monitors */
const dpr = ref(typeof window === 'undefined' ? 1 : window.devicePixelRatio || 1)
/** Horizontal compensation in CSS px that puts the left edge on a whole device pixel */
const shift = ref(0)

/**
 * Snap the matrix left edge to a whole device pixel.
 *
 * Two neighbouring background colours each cover half a device pixel and the blend leaks the base through,
 * which shows as a 1px seam; it only disappears when both the origin and the whole edge length sit on the
 * device pixel grid. getBoundingClientRect already includes the current transform, so subtract shift to
 * recover the layout position before measuring, which keeps repeated calls idempotent.
 */
function syncShift() {
  const el = gridRef.value
  if (!el) return
  const ratio = dpr.value || 1
  const layoutLeft = el.getBoundingClientRect().left - shift.value
  const deviceLeft = layoutLeft * ratio
  const next = (Math.round(deviceLeft) - deviceLeft) / ratio
  if (Math.abs(next - shift.value) > 0.01) shift.value = next
}

function readDpr() {
  const next = window.devicePixelRatio || 1
  if (next !== dpr.value) {
    dpr.value = next
    nextTick(syncShift)
  }
}

onMounted(() => {
  window.addEventListener('resize', readDpr)
  if (!hostRef.value || typeof ResizeObserver === 'undefined') return
  resizeObserver = new ResizeObserver((entries) => {
    hostWidth.value = entries[0]?.contentRect?.width || 0
    syncShift()
  })
  resizeObserver.observe(hostRef.value)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', readDpr)
  resizeObserver?.disconnect()
  resizeObserver = null
})

/** The theme lives on html[data-theme] with no reactive dependency, so an observer bumps a version instead */
const themeVersion = ref(0)
let themeObserver = null

onMounted(() => {
  themeObserver = new MutationObserver(() => {
    themeVersion.value += 1
  })
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] })
})

onBeforeUnmount(() => {
  themeObserver?.disconnect()
  themeObserver = null
})

const safePercent = computed(() => Math.max(0, Math.min(100, Number(props.percentage) || 0)))
const rowCount = computed(() => Math.max(1, Math.min(8, Math.round(props.rows) || 4)))
const pixelSize = computed(() => Math.max(2, Math.min(24, Number(props.pixel) || 6)))

/** Columns that fit the current width, dropping any remainder too narrow for a whole pixel */
const columns = computed(() => {
  const width = hostWidth.value
  if (!width) return 1
  return Math.max(1, Math.floor(width / pixelSize.value))
})

/** A column count change relays out the whole matrix, so snap the left edge again afterwards */
watch(columns, () => nextTick(syncShift))

/** Total pixels to light, rounded so one percent still lights the first pixel instead of looking idle */
const filledPixels = computed(() => {
  const percent = safePercent.value
  const total = columns.value * rowCount.value
  if (percent <= 0) return 0
  if (percent >= 100) return total
  return Math.max(1, Math.min(total, Math.round((percent / 100) * total)))
})

/** Eight shades that all read as the accent, scattered per pixel: hue within 24 degrees plus alternating
    lightness and saturation */
const palette = computed(() => {
  // Depends on themeVersion so a theme flip recomputes; the accent itself is already reactive
  themeVersion.value
  const dark = document.documentElement.hasAttribute('data-theme')
  return buildAccentShades(themeApi.effectiveAccent.value, { dark, fallback: DEFAULT_ACCENT, count: 8 })
})

/**
 * Stable pseudo random value in [0,1) that stays the same for a coordinate.
 *
 * An integer hash rather than Math.random, because colours and jitter must look random yet survive a
 * re-render; reshuffling on every render makes the bar look broken.
 */
function hash01(a, b) {
  let h = (a * 73856093) ^ (b * 19349663)
  h = (h ^ (h >>> 13)) >>> 0
  return (h % 1024) / 1024
}

/**
 * Column each row lights up to.
 *
 * Rows must fill continuously from the left with no gaps, and their right ends may differ by at most two
 * columns. Each row therefore gets a phase offset within 0.6 of a column, which after rounding leaves one to
 * two columns of raggedness without turning into a slope. The phase moves slowly with the edge so the steps
 * reshape as progress advances.
 */
const rowEnds = computed(() => {
  const cols = columns.value
  const rows = rowCount.value
  const filled = filledPixels.value
  const total = cols * rows
  const edge = (filled / total) * cols
  const allFilled = filled >= total
  const ends = new Array(rows)
  for (let row = 0; row < rows; row++) {
    if (allFilled) {
      ends[row] = cols
    } else if (filled <= 0) {
      ends[row] = 0
    } else {
      const phase = 0.6 * Math.sin(row * 2.1 + edge * 1.3)
      ends[row] = Math.min(cols, Math.max(0, Math.round(edge + phase)))
    }
  }
  return ends
})

/**
 * Colour rotation phase, bumped roughly every half second so lit pixels pick a fresh shade.
 *
 * A timer rather than a CSS animation: making every pixel shift colour on its own would need one animation per
 * pixel, hundreds of them, while recomputing the whole bar every half second and letting
 * transition background-color interpolate reads as a gentle drift at the cost of one style write per frame.
 * The bar only appears on the init page.
 */
const colorPhase = ref(0)
let colorTimer = null
const reducedQuery = typeof window !== 'undefined' ? window.matchMedia('(prefers-reduced-motion: reduce)') : null

function tickColor() {
  if (reducedQuery?.matches) return
  colorPhase.value = (colorPhase.value + 1) % 997
}

onMounted(() => {
  colorTimer = setInterval(tickColor, 520)
})

onBeforeUnmount(() => {
  if (colorTimer) clearInterval(colorTimer)
  colorTimer = null
})

/**
 * Build the pixel matrix, laid out row first.
 *
 * Colour is picked per pixel rather than per block, choosing a shade at random from the accent family, so the
 * bar reads as one hue drifting in lightness without turning busy.
 */
const cells = computed(() => {
  const cols = columns.value
  const rows = rowCount.value
  const total = cols * rows
  const shades = palette.value
  const ends = rowEnds.value
  const phase = colorPhase.value
  const list = new Array(total)
  for (let row = 0; row < rows; row++) {
    const end = ends[row]
    for (let col = 0; col < cols; col++) {
      const i = row * cols + col
      const isFilled = col < end
      // Only the last pixel of a row pops in, so at most four animate at once instead of hundreds
      const isFront = isFilled && col === end - 1 && end < cols
      // A new phase resamples every pixel, and the CSS transition turns the jump into a gradual shift
      const seed = hash01(col + 11 + phase * 37, row * 5 + 3 + phase * 13)
      const color = shades[Math.floor(seed * shades.length) % shades.length]
      list[i] = { i, filled: isFilled, front: isFront, color }
    }
  }
  return list
})
</script>

<style scoped>
.pixel-progress {
  width: 100%;
  padding: 2px 0;
}

/* Pixel matrix: fixed pixel size butted together with no gap, so height is rows times pixel edge. JS writes
   the column count into --pp-cols because repeat(var()) is not reliable, and the faint background is the
   track that shows how long the bar is, with lit pixels covering it opaquely. */
.pp-grid {
  display: flex;
  flex-wrap: wrap;
  width: calc(var(--pp-cols) * var(--pp-pixel));
  max-width: 100%;
  border-radius: var(--radius-xs);
  overflow: hidden;
  position: relative;
  /* No outline anywhere: a 1px border would push the first cell off the device pixel grid and reopen the seam */
  background: rgba(15, 17, 21, 0.055);
}

.pp-pixel {
  display: block;
  width: var(--pp-pixel);
  height: var(--pp-pixel);
  flex: 0 0 auto;
  /* Unlit means empty: transparent and unbordered, since outlines would turn the bar into a grid of cells */
  background: transparent;
  /* Colours are resampled every half second and this transition turns the jump into a breathing fade */
  transition: background-color var(--duration-page) var(--ease-standard);
}

/* The leading column pops in using transform and opacity only, so it stays on the compositor */
.pp-pixel.is-front {
  animation: pp-fill var(--duration-panel) var(--ease-enter);
}

@keyframes pp-fill {
  0% {
    transform: scale(0.55);
    opacity: 0.4;
  }
  65% {
    transform: scale(1.18);
    opacity: 1;
  }
  100% {
    transform: scale(1);
    opacity: 1;
  }
}

/* Reduced motion: drop the colour drift and the pop, keeping only static progress */
@media (prefers-reduced-motion: reduce) {
  .pp-pixel {
    transition: none;
  }
  .pp-pixel.is-front {
    animation: none;
  }
}
</style>
