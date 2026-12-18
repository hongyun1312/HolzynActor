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
  Cloud Train animated WebGL background.
  The renderer comes from docs/参考文档/云间列车参考网页.html, whose source project is Rice-dog/code-codex
  with shaders by mdb and no redistribution license, so it stays internal to this project. This component
  only handles mount and unmount, parameter injection and theme linkage.
  Theme linkage covers light and dark plus the personalised accent, watching html[data-theme] and the accent
  colour. Light keeps the sunset palette, dark swaps to a night sky with lower exposure and saturation and a
  cooler temperature, and both mix the accent into sky and smoke at about 30 percent so skins take effect
  immediately without replacing the original look.
  The overrides prop injects parameters under the same keys as CLOUD_TRAIN_DEFAULTS and outranks the night
  palette. The renderer shares one state object, so changing a property and waking it updates uniforms
  without restarting the GL context.
  It is fixed and full viewport at z-index -1, above the root background and below page content, so
  translucent page layers and card backdrop filters can stack on top of it.
  Performance: adaptive noise detail from 8 down to 4, an internal pixel budget near 1080p and a DPR cap,
  no drawing at all while the window is hidden or unfocused, and a prefers-reduced-motion fallback.
-->
<template>
  <Teleport to="body">
    <canvas ref="canvasRef" class="ctbg-canvas" aria-hidden="true"></canvas>
  </Teleport>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useTheme } from '@/shared/theme'
import { CLOUD_TRAIN_DEFAULTS, startCloudTrain } from './cloudTrainRenderer'

const props = defineProps({
  /** Render parameter overrides under CLOUD_TRAIN_DEFAULTS keys; changes hot update the renderer */
  overrides: { type: Object, default: () => ({}) }
})

const canvasRef = ref(null)
const wakeRef = { current: () => {} }
let cleanup = null
let themeObserver = null

/** Night palette: deep blue sky, lower exposure and saturation, cooler temperature, moonlight cloud sea */
const NIGHT_OVERRIDES = {
  skyTint: '#0d1f3c',
  smokeTint: '#b9c8e0',
  trainTint: '#5c2a30',
  exposure: 0.7,
  saturation: 0.78,
  temperature: -0.22
}

/* How far the accent tints sky and smoke.
   Following is not replacing: both keep most of their base colour, so the background stays in harmony with
   the active skin without losing the sunset or night sky look. */
const ACCENT_SKY_MIX = 0.3
const ACCENT_SMOKE_MIX = 0.3

/** Whether dark mode is active; the theme system writes it to html[data-theme] */
const isDark = ref(document.documentElement.hasAttribute('data-theme'))

/** Active accent colour, reactive to skins, genre linkage and colour picking */
const themeApi = useTheme()
const effectiveAccent = themeApi.effectiveAccent

/** Blend ratio of accent into base, where 0 keeps the base and 1 follows the accent completely */
function mixHex(base, accent, ratio) {
  const rgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16))
  const toHex = (arr) =>
    '#' +
    arr
      .map((x) =>
        Math.max(0, Math.min(255, Math.round(x)))
          .toString(16)
          .padStart(2, '0')
      )
      .join('')
  const b = rgb(base)
  const a = rgb(accent)
  return toHex(b.map((v, i) => v * (1 - ratio) + a[i] * ratio))
}

/** Effective settings: defaults, then the night palette, then explicit overrides, then the accent tint */
function buildSettings() {
  const merged = { ...CLOUD_TRAIN_DEFAULTS }
  if (isDark.value) Object.assign(merged, NIGHT_OVERRIDES)
  Object.assign(merged, props.overrides)
  const accent = String(effectiveAccent.value || '')
  if (/^#[0-9a-f]{6}$/i.test(accent)) {
    merged.skyTint = mixHex(merged.skyTint, accent, ACCENT_SKY_MIX)
    merged.smokeTint = mixHex(merged.smokeTint, accent, ACCENT_SMOKE_MIX)
  }
  return merged
}

/** Renderer shared state; it reads state.current every frame, so assigning and waking updates uniforms */
const state = { current: buildSettings() }

function applyState() {
  Object.assign(state.current, buildSettings())
  wakeRef.current()
}

onMounted(() => {
  const canvas = canvasRef.value
  if (!canvas) return
  try {
    cleanup = startCloudTrain(canvas, state, wakeRef, {})
  } catch (e) {
    console.error('[CloudTrainBackground] render failed:', e)
  }
  // A data-theme flip swaps the night and sunset palettes, and applyState wakes the renderer
  themeObserver = new MutationObserver(() => {
    const dark = document.documentElement.hasAttribute('data-theme')
    if (dark !== isDark.value) {
      isDark.value = dark
      applyState()
    }
  })
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] })
})

watch(
  () => props.overrides,
  () => applyState(),
  { deep: true }
)
// Accent changes from a skin, genre linkage or colour picking retint the sky and smoke
watch(effectiveAccent, () => applyState())

onBeforeUnmount(() => {
  if (themeObserver) {
    themeObserver.disconnect()
    themeObserver = null
  }
  if (cleanup) {
    try {
      cleanup()
    } catch (_) {
      /* Ignore cleanup failures during unmount */
    }
    cleanup = null
  }
})
</script>

<style scoped>
/* Full viewport and bottom of the stack: z-index -1 sits above the root background and below page content,
   where backdrop-filter can still sample it */
.ctbg-canvas {
  position: fixed;
  inset: 0;
  width: 100vw;
  height: 100vh;
  display: block;
  z-index: -1;
  pointer-events: none;
  background: #05090c;
}
</style>
