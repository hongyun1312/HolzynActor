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
  <div class="count-stepper">
    <div class="cs-head">
      <span class="cs-label">{{ label }}</span>
      <span v-if="hint" class="cs-hint">{{ hint }}</span>
    </div>
    <div class="cs-row">
      <button
        type="button"
        class="cs-btn"
        :disabled="modelValue <= min"
        :aria-label="t('common.stepper.decrease', { label })"
        @click="stepBy(-1)"
      >
        −
      </button>
      <div class="cs-value">
        <span class="cs-num">{{ modelValue }}</span>
        <span class="cs-unit">{{ unit }}</span>
      </div>
      <button
        type="button"
        class="cs-btn"
        :disabled="modelValue >= max"
        :aria-label="t('common.stepper.increase', { label })"
        @click="stepBy(1)"
      >
        +
      </button>
      <div v-if="presets.length" class="cs-presets">
        <button
          v-for="p in presets"
          :key="p"
          type="button"
          class="cs-preset"
          :class="{ 'is-on': modelValue === p }"
          @click="setValue(p)"
        >
          {{ p }}
        </button>
      </div>
    </div>
    <p v-if="tip" class="cs-tip">{{ tip }}</p>
  </div>
</template>

<script setup>
/**
 * Count stepper, used for world scale settings.
 *
 * Not el-input-number because this expresses a world-building decision such as how many people live
 * here, not a numeric form field. A large value, round side buttons and common presets read as a
 * slider you can feel, while keyboard access stays intact: the buttons are tabbable and the aria
 * label names what is being changed.
 */
import { watch } from 'vue'
import { t } from '@/i18n'

const props = defineProps({
  /** Current value, used with v-model */
  modelValue: { type: Number, default: 0 },
  /** Lower bound */
  min: { type: Number, default: 1 },
  /** Upper bound */
  max: { type: Number, default: 20 },
  /** Unit label, for example residents */
  unit: { type: String, default: '' },
  /** Name */
  label: { type: String, default: '' },
  /** Subtitle explaining what this number affects */
  hint: { type: String, default: '' },
  /** Footer note about cost or duration */
  tip: { type: String, default: '' },
  /** Common presets, set on click */
  presets: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:modelValue', 'change'])

/** Step by one, clamped to the range */
function stepBy(delta) {
  setValue(Number(props.modelValue || 0) + delta)
}

/** Set the value, clamping out-of-range input and returning illegal values to the lower bound */
function setValue(next) {
  const raw = Number(next)
  if (!Number.isFinite(raw)) return
  const clamped = Math.min(props.max, Math.max(props.min, Math.round(raw)))
  if (clamped === props.modelValue) return
  emit('update:modelValue', clamped)
  emit('change', clamped)
}

/**
 * Clamp an out-of-range value back into the range.
 *
 * Upstream values from defaults, draft restore or a changed bound can fall outside the range, and
 * clamping only on click would show an illegal number such as zero residents until the user presses
 * a button.
 */
watch(
  () => [props.modelValue, props.min, props.max],
  () => {
    const v = Number(props.modelValue)
    if (!Number.isFinite(v)) return
    if (v < props.min || v > props.max) setValue(v)
  },
  { immediate: true }
)
</script>

<style scoped>
.count-stepper {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
.cs-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.cs-label {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.cs-hint {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}

.cs-row {
  display: flex;
  align-items: center;
  gap: 12px;
}
.cs-btn {
  width: 36px;
  height: 36px;
  flex: 0 0 auto;
  display: inline-grid;
  place-items: center;
  border-radius: var(--radius-circle);
  border: 1px solid var(--border-l2);
  background: var(--bg-layer-1);
  color: var(--text-primary);
  font-size: var(--fs-title);
  line-height: 1;
  cursor: pointer;
  transition:
    background var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
}
.cs-btn:hover:not(:disabled) {
  border-color: var(--accent-border);
  background: var(--accent-softer);
}
.cs-btn:active:not(:disabled) {
  transform: scale(0.94);
}
.cs-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.cs-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.cs-value {
  display: flex;
  align-items: baseline;
  gap: 3px;
  min-width: 64px;
}
.cs-num {
  font-size: var(--fs-display);
  font-weight: 700;
  line-height: 1;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.cs-unit {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}

.cs-presets {
  margin-left: auto;
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.cs-preset {
  border: 1px solid var(--border-l1);
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  cursor: pointer;
  font-variant-numeric: tabular-nums;
  transition:
    color var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard),
    background var(--duration-control) var(--ease-standard);
}
.cs-preset:hover {
  color: var(--text-primary);
  border-color: var(--border-l2);
}
.cs-preset.is-on {
  color: var(--accent-text);
  border-color: var(--accent-border);
  background: var(--accent-soft);
}
.cs-preset:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

.cs-tip {
  margin: 0;
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  color: var(--text-tertiary);
}

@media (prefers-reduced-motion: reduce) {
  .cs-btn,
  .cs-preset {
    transition: none;
  }
  .cs-btn:active:not(:disabled) {
    transform: none;
  }
}
</style>
