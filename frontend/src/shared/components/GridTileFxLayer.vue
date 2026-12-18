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
  Grid tile burst layer, stacked at `z-index: var(--z-fx)`.

  It only does three things: fill the viewport with a transparent host, register that
  host with the `gridFx` singleton on mount, and unregister on unmount. The tiles
  themselves come from `gridTileFx.js` with `mode:'overlay'`, and their styles reuse
  `.gtb-tile` from global.css.

  The layer is independent of the background choice: it stays mounted in AppShell for
  the solid, cloud train and grid tile backgrounds alike. It reports stage completion
  rather than decorating the background, so the appearance toggle does not affect it.

  Stacking: above page content, below sidebar, drawers and topbar, so tiles light up
  over panels and progress bars without covering navigation chrome. `pointer-events:
  none` keeps the layer from ever swallowing a click.
-->
<template>
  <div ref="hostEl" class="gfx" aria-hidden="true" />
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { gridFx } from './gridFx'

const hostEl = ref(null)

onMounted(() => gridFx.mountOverlay(hostEl.value))

onBeforeUnmount(() => gridFx.unmount())
</script>

<style scoped>
/* Pinned to the viewport: burst positions use viewport coordinates taken from each
   element's bounding box centre, so container scrolling cannot shift them */
.gfx {
  position: fixed;
  inset: 0;
  z-index: var(--z-fx, 25);
  overflow: hidden;
  pointer-events: none;
  /* Confine layout and paint work to this layer; 200+ inserted nodes must not reflow the page */
  contain: layout style paint;
}
</style>
