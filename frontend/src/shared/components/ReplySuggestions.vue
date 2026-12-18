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
  <div v-if="visible" class="reply-suggestions" role="group" :aria-label="t('shared.replySuggestions.ariaLabel')">
    <template v-if="loading">
      <span v-for="n in 3" :key="n" class="rs-chip is-skeleton" aria-hidden="true"></span>
    </template>
    <template v-else>
      <button
        v-for="(opt, i) in options"
        :key="`${i}-${opt.text}`"
        type="button"
        class="rs-chip"
        :title="opt.text"
        @click="emit('pick', opt.text)"
      >
        {{ opt.text }}
      </button>
    </template>
    <button
      type="button"
      class="rs-action"
      :disabled="loading"
      :title="
        loading
          ? t('shared.replySuggestions.loadingTitle')
          : options.length
            ? t('shared.replySuggestions.refreshTitle')
            : t('shared.replySuggestions.askTitle')
      "
      @click="emit('refresh')"
    >
      {{
        loading
          ? t('shared.replySuggestions.loading')
          : options.length
            ? t('shared.replySuggestions.refresh')
            : t('shared.replySuggestions.ask')
      }}
    </button>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

/**
 * Candidate reply row above the composer card.
 *
 * Dumb by design: it renders what the composable decided to show and never calls the API itself.
 * Picking only emits the text — filling the input and sending stay with the page, which is what
 * keeps a misplaced tap from sending a message.
 *
 * The three skeletons mirror the expected result size so the row does not change height when the
 * real options land; when generation fails the parent flips `loading` off and the row falls back to
 * the manual action instead of an error.
 */
defineProps({
  /** Candidates currently valid for the newest message. */
  options: { type: Array, default: () => [] },
  /** Generation in flight: skeletons instead of chips. */
  loading: { type: Boolean, default: false },
  /** Whether the row belongs on screen at all. */
  visible: { type: Boolean, default: true }
})
const emit = defineEmits(['pick', 'refresh'])
</script>

<style scoped>
.reply-suggestions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
}
.rs-chip {
  max-width: 100%;
  padding: 4px 12px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-l2);
  background: var(--bg-layer-2);
  color: var(--text-primary);
  font-family: inherit;
  font-size: var(--fs-body-sm);
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  cursor: pointer;
  transition:
    border-color var(--duration-control) var(--ease-standard),
    background-color var(--duration-control) var(--ease-standard);
}
.rs-chip:hover {
  border-color: var(--accent-border);
  background: var(--bg-hover);
}
.rs-chip:focus-visible {
  outline: 2px solid var(--accent-border);
  outline-offset: 1px;
}
.rs-chip.is-skeleton {
  width: 104px;
  height: 26px;
  padding: 0;
  border-color: transparent;
  background: var(--bg-layer-3);
  cursor: default;
  animation: rs-breathe var(--anim-breathe) var(--ease-standard) infinite;
}
@keyframes rs-breathe {
  0%,
  100% {
    opacity: 0.55;
  }
  50% {
    opacity: 1;
  }
}
@media (prefers-reduced-motion: reduce) {
  .rs-chip.is-skeleton {
    animation: none;
  }
}
.rs-action {
  margin-left: auto;
  padding: 4px 2px;
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  font-family: inherit;
  font-size: var(--fs-meta);
  cursor: pointer;
  transition: color var(--duration-control) var(--ease-standard);
}
.rs-action:hover:not(:disabled) {
  color: var(--text-secondary);
}
.rs-action:disabled {
  cursor: default;
  opacity: 0.7;
}
</style>
