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
  <span class="spot" :title="title || undefined"
    ><template v-for="(seg, i) in segments" :key="i"
      ><mark v-if="seg.hit" class="spot-hit" data-hit>{{ seg.text }}</mark
      ><template v-else>{{ seg.text }}</template></template
    ></span
  >
</template>

<script setup>
/**
 * Keyword highlight fragment.
 *
 * Single responsibility: given text and keywords, wrap the matches in mark.spot-hit. All semantics,
 * case insensitivity, multiple keywords, regex metacharacter safety, longest-overlap wins and windowed
 * truncation, belong to shared/components/spotlight. The component never builds strings and never
 * uses v-html, so a keyword containing an img onerror payload renders as plain text and cannot inject
 * markup.
 *
 * Used everywhere the question is where my search term landed: global search over commands and hits,
 * knowledge document filtering and retrieval previews. Pages must not write their own split plus
 * v-html highlighting.
 */
import { computed } from 'vue'
import { spotlight } from './spotlight'

const props = defineProps({
  /** Source text */
  text: { type: [String, Number], default: '' },
  /** Keywords, as a whitespace-separated string or an array */
  keyword: { type: [String, Array], default: '' },
  /** Maximum characters to show; above zero truncates around the first hit with an ellipsis, zero keeps everything */
  maxLength: { type: Number, default: 0 },
  /** Native title tooltip, for the case where the full text is longer than the display */
  title: { type: String, default: '' }
})

/** Rendered segments */
const segments = computed(() => spotlight(props.text, props.keyword, props.maxLength))
</script>

<style scoped>
.spot {
  word-break: break-word;
}
/* Highlight uses the theme accent rather than the browser default yellow on black, which also avoids glare in dark themes */
.spot-hit {
  background: transparent;
  color: var(--color-primary, var(--el-color-primary));
  font-weight: 600;
  padding: 0 1px;
  border-radius: var(--radius-xs);
}
</style>
