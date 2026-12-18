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
  <div class="dlg-composer" data-tour="dlg-composer">
    <ReplySuggestions
      :options="suggestions"
      :loading="suggestionsLoading"
      :visible="suggestionsVisible"
      @pick="$emit('pick-suggestion', $event)"
      @refresh="$emit('refresh-suggestions')"
    />
    <div class="dlg-composer-card">
      <div class="dlg-composer-scroll">
        <textarea
          ref="taRef"
          v-model="text"
          class="dlg-composer-input"
          rows="1"
          :placeholder="placeholder"
          :disabled="streaming || disabled"
          @input="autoResize"
          @keydown.enter.exact.prevent="$emit('send')"
        ></textarea>
      </div>
      <div class="dlg-composer-row">
        <span class="dlg-hint">
          <template v-if="disabled">{{ t('dialogue.composer.opening') }}</template>
          <template v-else-if="streaming">{{ t('dialogue.composer.typing') }}</template>
          <template v-else-if="text.trim()">{{
            t('dialogue.composer.countHint', { count: text.trim().length })
          }}</template>
          <template v-else>{{ t('dialogue.composer.sendHint') }}</template>
        </span>
        <button
          v-if="streaming && !disabled"
          type="button"
          class="dlg-stop-btn"
          :title="t('dialogue.composer.stopTitle')"
          @click="$emit('stop')"
        >
          {{ t('dialogue.composer.stop') }}
        </button>
        <button
          v-else
          type="button"
          class="dlg-send-btn"
          :title="t('dialogue.composer.sendTitle')"
          :disabled="!text.trim() || disabled"
          @click="$emit('send')"
        >
          <HIcon name="Send" :size="15" />
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Dialogue composer.
 *
 * Owns the multiline input, auto height, Enter to send / Shift+Enter for a newline, the send/stop
 * button and the counter. The text stays in the parent through v-model; this component only forwards
 * the value and measures its own textarea, so clearing the input after send keeps the parent's timing.
 *
 * `disabled` blocks sending while the opening greeting is still being generated: two AI flows on one
 * session would interleave messages and sequence numbers.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import ReplySuggestions from '@/shared/components/ReplySuggestions.vue'

const props = defineProps({
  /** Input text (parent owns the ref, wired through v-model) */
  modelValue: { type: String, default: '' },
  /** Streaming reply in flight: input disabled and the stop button shown */
  streaming: { type: Boolean, default: false },
  /** Opening greeting in flight: input and send disabled, no stop button */
  disabled: { type: Boolean, default: false },
  /** Candidate replies for the newest character turn (parent owns the generation) */
  suggestions: { type: Array, default: () => [] },
  /** Candidate generation in flight: skeletons above the card */
  suggestionsLoading: { type: Boolean, default: false },
  /** Whether the candidate row belongs on screen */
  suggestionsVisible: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue', 'send', 'stop', 'pick-suggestion', 'refresh-suggestions'])
const { t } = useI18n()

/** Textarea element. */
const taRef = ref(null)

/** Two-way text proxy: the parent remains the single owner of the value. */
const text = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})

/** Placeholder reflects the current blocking state. */
const placeholder = computed(() => {
  if (props.disabled) return t('dialogue.composer.placeholderOpening')
  return props.streaming ? t('dialogue.composer.placeholderTyping') : t('dialogue.composer.placeholderIdle')
})

/**
 * Fits the textarea to its content.
 *
 * The parent calls it after clearing the input, through defineExpose, to preserve the original
 * synchronous order.
 */
function autoResize() {
  const ta = taRef.value
  if (!ta) return
  ta.style.height = 'auto'
  ta.style.height = Math.min(ta.scrollHeight, 160) + 'px'
}

defineExpose({ autoResize })
</script>

<style scoped>
/* ===== Composer ===== */
.dlg-composer {
  padding: 10px 14px 12px;
  border-top: 1px solid var(--border-l1);
}
.dlg-composer-card {
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-md);
  padding: 6px 10px 4px;
  transition:
    border-color var(--duration-control) var(--ease-standard),
    box-shadow var(--duration-control) var(--ease-standard);
}
.dlg-composer-card:focus-within {
  border-color: var(--accent-border);
  box-shadow: 0 0 0 3px var(--accent-softer);
}
.dlg-composer-scroll {
  max-height: 160px;
  overflow-y: auto;
}
.dlg-composer-input {
  /* No bare outline:none: keyboard focus draws the inset ring from global.css textarea:focus-visible */
  width: 100%;
  border: none;
  resize: none;
  background: transparent;
  color: var(--text-primary);
  font-size: var(--fs-body);
  line-height: 1.6;
  font-family: inherit;
  min-height: 24px;
  padding: 2px 0;
}
.dlg-composer-input::placeholder {
  color: var(--text-placeholder);
}
.dlg-composer-row {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 2px;
}
.dlg-hint {
  color: var(--text-tertiary);
  font-size: var(--fs-meta);
}
.dlg-send-btn,
.dlg-stop-btn {
  border: none;
  cursor: pointer;
  border-radius: var(--radius-sm);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 30px;
  padding: 0 14px;
  font-size: var(--fs-body-sm);
  transition:
    background-color var(--duration-control) var(--ease-standard),
    opacity var(--duration-control) var(--ease-standard);
}
.dlg-send-btn {
  background: var(--state-primary);
  color: var(--accent-contrast, #fff);
  width: 34px;
  padding: 0;
}
.dlg-send-btn:hover:not(:disabled) {
  background: var(--accent-strong);
}
.dlg-send-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
.dlg-stop-btn {
  background: var(--state-danger-bg);
  color: var(--state-error);
  border: 1px solid color-mix(in srgb, var(--state-error) 40%, transparent);
}
.dlg-stop-btn:hover {
  background: color-mix(in srgb, var(--state-error) 20%, transparent);
}
</style>
