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
  <!-- Composer: rounded card, auto-growing input, Enter sends -->
  <div class="composer-wrap">
    <ReplySuggestions
      :options="suggestions"
      :loading="suggestionsLoading"
      :visible="suggestionsVisible"
      @pick="$emit('pick-suggestion', $event)"
      @refresh="$emit('refresh-suggestions')"
    />
    <div class="composer-card">
      <div class="composer-scroll">
        <textarea
          ref="taRef"
          v-model="text"
          class="composer-input"
          rows="2"
          :placeholder="streaming ? t('chat.composer.thinkingPlaceholder') : t('chat.composer.inputPlaceholder')"
          :disabled="streaming"
          @input="autoResize"
          @keydown.enter.exact.prevent="$emit('send')"
        ></textarea>
      </div>
      <div class="composer-row">
        <div class="composer-tools">
          <el-tooltip :content="t('chat.composer.injectEvent')" placement="top" :show-after="500">
            <button class="tool-btn" type="button" :title="t('chat.composer.injectEvent')" @click="$emit('inject-event')">
              <el-icon :size="15"><HIcon name="AlarmClock" /></el-icon>
            </button>
          </el-tooltip>
        </div>
        <div class="composer-trailing">
          <span class="hint">{{ streaming ? t('chat.composer.generating') : t('chat.composer.enterToSend') }}</span>
          <!-- Streaming: the same slot turns into a stop button, so the player can always cut a turn -->
          <el-tooltip v-if="streaming" :content="t('chat.composer.stop')" placement="top" :show-after="500">
            <button class="send-btn stop-btn" type="button" :title="t('chat.composer.stop')" @click="$emit('stop')">
              <span class="stop-glyph" aria-hidden="true"></span>
            </button>
          </el-tooltip>
          <el-tooltip v-else :content="t('chat.composer.send')" placement="top" :show-after="500">
            <button
              class="send-btn"
              type="button"
              :title="t('chat.composer.sendTitle')"
              :disabled="!text.trim()"
              @click="$emit('send')"
            >
              <HIcon name="Send" :size="16" />
            </button>
          </el-tooltip>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Chat composer: v-model input, auto-resize, send and stop actions, and the world event
 * entry. The parent scrolls the message stream after a resize.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import ReplySuggestions from '@/shared/components/ReplySuggestions.vue'

const { t } = useI18n()

const props = defineProps({
  /** Input text. */
  modelValue: { type: String, default: '' },
  /** Streaming disables the input and changes the placeholder. */
  streaming: { type: Boolean, default: false },
  /** Reply suggestions above the composer. */
  suggestions: { type: Array, default: () => [] },
  /** Whether suggestions are loading. */
  suggestionsLoading: { type: Boolean, default: false },
  /** Whether the suggestion row is visible. */
  suggestionsVisible: { type: Boolean, default: false }
})
const emit = defineEmits([
  'update:modelValue',
  'send',
  'stop',
  'inject-event',
  'resized',
  'pick-suggestion',
  'refresh-suggestions'
])

const taRef = ref(null)

/** Two-way input proxy; the parent still owns the value. */
const text = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

/** Grow the textarea up to the composer maximum height. */
function autoResize() {
  const el = taRef.value
  if (!el) return
  el.style.height = 'auto'
  const max = 336 // --composer-text-max-height
  el.style.height = Math.min(el.scrollHeight, max) + 'px'
  emit('resized')
}
</script>

<style scoped>
/* Composer: centered card */
.composer-wrap {
  flex-shrink: 0;
  padding: 10px var(--composer-side-clearance) 14px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  position: relative;
  z-index: 2;
  background: linear-gradient(180deg, transparent 0px, var(--bg-layer-1) 36px);
}
.composer-card {
  width: 100%;
  max-width: var(--composer-max-width);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-md);
  padding: 12px 14px 8px;
  box-shadow: var(--shadow-lv2);
  display: flex;
  flex-direction: column;
  gap: 6px;
  transition:
    border-color var(--duration-hover) var(--ease-standard),
    box-shadow var(--duration-hover) var(--ease-standard);
}
.composer-card:focus-within {
  border-color: var(--accent-border);
  box-shadow: var(--shadow-lv3);
}
.composer-scroll {
  max-height: var(--composer-text-max-height);
  overflow-y: auto;
}
.composer-input {
  /* Focus rings come from global textarea:focus-visible. */
  width: 100%;
  border: none;
  resize: none;
  background: transparent;
  color: var(--text-primary);
  font-size: var(--fs-subtitle);
  line-height: 24px;
  font-family: inherit;
  padding: 2px 2px 4px;
}
.composer-input::placeholder {
  color: var(--text-placeholder);
}
.composer-input:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
.composer-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.composer-tools {
  display: flex;
  align-items: center;
  gap: 4px;
}
.tool-btn {
  width: 30px;
  height: 30px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--text-tertiary);
  background: transparent;
  border: none;
  border-radius: var(--radius-pill);
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
}
.tool-btn:hover {
  background: var(--bg-hover);
  color: var(--text-secondary);
}
.composer-trailing {
  display: flex;
  align-items: center;
  gap: 8px;
}
.hint {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.send-btn {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--accent);
  color: var(--accent-contrast);
  border: none;
  border-radius: var(--radius-pill);
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
  box-shadow: var(--shadow-lv1);
}
.send-btn:hover:not(:disabled) {
  background: var(--accent-strong);
  transform: translateY(-1px);
}
.send-btn:disabled {
  background: var(--bg-layer-3);
  color: var(--text-placeholder);
  cursor: not-allowed;
}
/* Stop: a quiet square in the same slot, so the player never has to hunt for it while a turn runs */
.stop-btn {
  background: var(--bg-layer-3);
  color: var(--text-secondary);
  border: 1px solid var(--border-l2);
  box-shadow: none;
}
.stop-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
  transform: none;
}
.stop-glyph {
  width: 11px;
  height: 11px;
  border-radius: var(--radius-xs);
  background: currentColor;
}

/* Phone portrait: the card runs full width, so its send button lands under the assistant bubble that
   floats in the bottom-right corner of every project page. The action row is inset instead, which
   keeps both controls reachable. */
html[data-viewport='phone'] .composer-row {
  padding-right: 46px;
}
html[data-viewport='phone'] .hint {
  display: none;
}
</style>
