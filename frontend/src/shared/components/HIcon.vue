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
<template>
  <!-- Renders a HarmonyOS icon with fill=currentColor. `name` accepts either an
       Element Plus icon name or a raw HarmonyOS file name. -->
  <svg
    v-if="innerSvg"
    class="h-icon"
    :width="size"
    :height="size"
    :viewBox="viewBox"
    fill="currentColor"
    aria-hidden="true"
    v-html="innerSvg"
  />
</template>

<script>
// Module scoped id counter, deliberately placed in a plain <script> block so it runs
// once per module instead of once per component instance.
//
// A counter inside <script setup> would restart at zero for every instance, so every
// HIcon would emit the suffix h1 and every <use href="#path-1-h1"> would resolve to the
// first icon in the document. All icons would then render the same shape.
let uidSeed = 0
</script>

<script setup>
/**
 * Global icon component backed by the HarmonyOS icon set.
 *
 * Replaces Element Plus icons: `name` is either an Element Plus icon name such as
 * Plus or a HarmonyOS file name such as ic_public_add, and the SVG is looked up in the
 * harmonyIcons registry and rendered at 24x24 in currentColor, so it follows the text
 * colour and adapts to both themes.
 *
 * HarmonyOS SVGs use `<defs><path/><mask><use/></mask><use fill="currentColor"/></defs>`,
 * and their ids repeat across files. Each instance therefore gets a unique suffix.
 * Wrap in `<el-icon>` to reuse its sizing, centring and loading spin; standalone use
 * works too, with size defaulting to 1em.
 */
import { computed, ref } from 'vue'
import { ELEMENT_TO_HARMONY, HARMONY_ICONS } from './harmonyIcons'

const props = defineProps({
  /** Icon name: an Element Plus name such as Plus, or a HarmonyOS file such as ic_public_add */
  name: { type: String, default: '' },
  /** Size, defaults to 1em so the icon follows the font size */
  size: { type: [String, Number], default: '1em' }
})

// The unique suffix counter lives in the plain script block above.
// Do not declare uidSeed here: a setup scoped copy would shadow it and every instance
// would restart at zero, collapsing all icons into the first shape.

// Viewport defaults to 24x24 and is read from the source SVG, since a few icons use
// other ratios such as 12x24 for the spinner and would otherwise be stretched.
const viewBox = ref('0 0 24 24')

const innerSvg = computed(() => {
  const file = ELEMENT_TO_HARMONY[props.name] || props.name
  const raw = HARMONY_ICONS[file] || ''
  if (!raw) return ''
  // Keep everything between the svg tags, capturing the opening attributes for viewBox
  const m = raw.match(/<svg([^>]*)>([\s\S]*)<\/svg>/)
  if (!m) return ''
  // Follow the source viewBox so non-square icons keep their aspect ratio
  const vb = m[1].match(/viewBox="([^"]+)"/)
  viewBox.value = vb ? vb[1] : '0 0 24 24'
  const uid = `h${++uidSeed}`
  return (
    m[2]
      // Drop the source <title> and <desc> nodes. They carry path-like text such as
      // "Public/ic_public_xxx" which v-html turns into a native tooltip that would cover
      // the button's own title. The surrounding button owns the accessible name instead.
      .replace(/<title\b[^>]*>[\s\S]*?<\/title>/gi, '')
      .replace(/<desc\b[^>]*>[\s\S]*?<\/desc>/gi, '')
      // Suffix every id and reference so co-existing icons cannot cross-reference each other.
      // href and xlink:href must share one expression: a separate href pattern would also
      // match the href inside an already rewritten xlink:href, producing a double suffix
      // that points at a missing id and leaves the icon blank.
      .replace(/id="([^"]+)"/g, (_, id) => `id="${id}-${uid}"`)
      .replace(/(xlink:href|href)="#([^"]+)"/g, (_, attr, id) => `${attr}="#${id}-${uid}"`)
  )
})
</script>

<style scoped>
.h-icon {
  display: inline-block;
  flex-shrink: 0;
  fill: currentColor;
  vertical-align: -0.15em;
}
</style>
