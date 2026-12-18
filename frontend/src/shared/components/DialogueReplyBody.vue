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
  <div v-if="segments.length" class="drb">
    <template v-for="(seg, i) in segments" :key="i">
      <!-- Movement: its own line, muted, with a rule marking it apart from what was said. -->
      <div v-if="seg.kind === SEGMENT_ACTION" class="drb-action">{{ seg.text }}</div>
      <!-- Inner voice: folded by default so a long conversation does not turn into a monologue. -->
      <div v-else-if="seg.kind === SEGMENT_THOUGHT" class="drb-thought">
        <button
          type="button"
          class="drb-thought-toggle"
          :aria-expanded="isOpen(i) ? 'true' : 'false'"
          @click="toggle(i)"
        >
          <span class="drb-chevron" :class="{ 'is-open': isOpen(i) }" aria-hidden="true"></span>
          <span>{{ t('shared.dialogue.innerThought') }}</span>
        </button>
        <div v-if="isOpen(i)" class="drb-thought-text">{{ seg.text }}</div>
      </div>
      <!-- Speech keeps the Markdown rendering the bubbles already had. -->
      <div v-else class="markdown-body" v-html="renderMarkdown(seg.text)"></div>
    </template>
  </div>
</template>

<script setup>
/**
 * Renders one character reply as separate action, speech and inner-thought blocks.
 *
 * Used by both dialogue surfaces so a reply looks the same wherever it is shown. An unmarked
 * reply parses into a single speech segment, which keeps older messages rendering as before.
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { renderMarkdown } from '@/shared/markdown'
import { parseSegments, SEGMENT_ACTION, SEGMENT_THOUGHT } from '@/shared/dialogue/segments'

const props = defineProps({
  /** Reply text, either line-marked or a plain paragraph from before the contract. */
  content: { type: String, default: '' },
  /** True while tokens are still arriving: the thought stays open so it does not blink shut mid-turn. */
  streaming: { type: Boolean, default: false }
})
const { t } = useI18n()

/** Index of the thought the reader opened, or -1 for none. */
const expanded = ref(-1)

const segments = computed(() => parseSegments(props.content))

function isOpen(index) {
  return props.streaming || expanded.value === index
}

function toggle(index) {
  expanded.value = expanded.value === index ? -1 : index
}

watch(
  () => props.streaming,
  (now, before) => {
    if (before && !now) expanded.value = -1
  }
)
</script>

<style scoped>
.drb {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}

.drb-action {
  font-size: var(--fs-body);
  font-style: italic;
  color: var(--text-secondary);
  line-height: 1.5;
  padding-left: 8px;
  border-left: 2px solid var(--border-l1);
  white-space: pre-wrap;
  word-break: break-word;
}

.drb-thought {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.drb-thought-toggle {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  align-self: flex-start;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  font-size: var(--fs-body-sm);
  cursor: pointer;
  border-radius: var(--radius-xs);
}
.drb-thought-toggle:hover {
  color: var(--text-secondary);
}
.drb-thought-toggle:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

/* Chevron drawn in CSS: the icon set maps its arrows to the drawer glyph. */
.drb-chevron {
  width: 0;
  height: 0;
  border-left: 4px solid currentColor;
  border-top: 3px solid transparent;
  border-bottom: 3px solid transparent;
  transition: transform var(--duration-control) var(--ease-standard);
}
.drb-chevron.is-open {
  transform: rotate(90deg);
}

.drb-thought-text {
  font-size: var(--fs-body);
  font-style: italic;
  color: var(--text-secondary);
  opacity: 0.85;
  line-height: 1.55;
  padding-left: 8px;
  border-left: 1px dashed var(--border-l1);
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
