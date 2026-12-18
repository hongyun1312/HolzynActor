/* * Copyright (c) 2026 HONGYUN * * Licensed under the Apache License, Version 2.0 (the "License"); * you may not use
this file except in compliance with the License. * You may obtain a copy of the License at *
http://www.apache.org/licenses/LICENSE-2.0 * * Unless required by applicable law or agreed to in writing, software *
distributed under the License is distributed on an "AS IS" BASIS, * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
express or implied. * See the License for the specific language governing permissions and * limitations under the
License. * * SPDX-License-Identifier: Apache-2.0 */
<!--
  CompactStepper: compact segmented step indicator, presentation only.

  Why not `el-steps`: it reserves at least 72px even without descriptions, and its
  `simple` form is a filled bar with arrow separators, which neither compresses nor
  reads as a thin segmented line inside glass cards. The first-run wizard and the
  world initialization page need the same single-line spec, so both share this one
  component instead of diverging into two copies.

  Usage: render inside a page header or card top row, for example
  "1 Connect model - 2 My avatar". Long titles are ellipsized; the full text stays
  in the native `title` attribute.
-->
<template>
  <ol class="cstep" :aria-label="labelText">
    <li
      v-for="(item, i) in items"
      :key="item.key ?? i"
      class="cstep__item"
      :class="[stateClass(i), { 'is-clickable': clickable && i !== active }]"
      :aria-current="i === active ? 'step' : undefined"
      :title="item.desc || item.title"
      @click="pick(i)"
    >
      <span class="cstep__dot" aria-hidden="true">{{ i + 1 }}</span>
      <span class="cstep__label">{{ item.title }}</span>
      <span v-if="i < items.length - 1" class="cstep__line" aria-hidden="true" />
    </li>
  </ol>
</template>

<script setup>
import { computed } from 'vue'
import { t } from '@/i18n'

/**
 * Step state is derived from `active`: index below it is done, equal is current,
 * above is upcoming. When `error` is true the current step renders the failure tone.
 *
 * The component never mutates `active`; clicks only emit `select`. Step state must
 * have a single owner, otherwise the page and the indicator drift apart.
 */
const props = defineProps({
  /** Step items as `[{ key, title, desc? }]`; `desc` only feeds the hover tooltip */
  items: { type: Array, required: true },
  /** Zero-based index of the current step */
  active: { type: Number, default: 0 },
  /** Allow click selection; a click only emits `select` and never changes state */
  clickable: { type: Boolean, default: false },
  /** Render the current step as failed, used when world initialization breaks */
  error: { type: Boolean, default: false },
  /** Accessible name for the ordered list; empty falls back to the generic label */
  label: { type: String, default: '' }
})

const emit = defineEmits(['select'])

const labelText = computed(() => props.label || t('common.stepper.steps'))

/** Class name for a single step */
function stateClass(i) {
  if (i === props.active) return props.error ? 'is-error' : 'is-active'
  return i < props.active ? 'is-done' : 'is-todo'
}

/** Emit a step change; the current step and non-clickable mode are no-ops */
function pick(i) {
  if (!props.clickable || i === props.active) return
  emit('select', i)
}
</script>

<style scoped>
.cstep {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
  min-width: 0;
}
.cstep__item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  font-size: var(--fs-body);
  line-height: 1;
  color: var(--text-tertiary);
  transition: color var(--duration-control) var(--ease-standard);
}
.cstep__dot {
  flex: 0 0 auto;
  width: 18px;
  height: 18px;
  border-radius: var(--radius-circle);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: var(--fs-body-sm);
  font-variant-numeric: tabular-nums;
  border: 1px solid var(--border-l2, rgba(255, 255, 255, 0.18));
  color: var(--text-tertiary);
  transition:
    background var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard),
    color var(--duration-control) var(--ease-standard);
}
.cstep__label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* Thin connecting segment: the only separator, no arrows competing with the accent */
.cstep__line {
  flex: 0 0 auto;
  width: 26px;
  height: 1px;
  margin: 0 2px;
  background: var(--border-l2, rgba(255, 255, 255, 0.18));
}
/* Current step: solid accent dot plus bold primary text */
.is-active .cstep__dot {
  background: var(--accent);
  border-color: var(--accent);
  color: var(--accent-contrast, #fff);
}
.is-active .cstep__label {
  color: var(--text-primary);
  font-weight: 600;
}
.is-active .cstep__line {
  background: var(--accent-border);
}
/* Done step: accent outline, keeps the number because HIcon renders blank on unknown names */
.is-done .cstep__dot {
  border-color: var(--accent-border);
  color: var(--accent-text);
}
.is-done .cstep__label {
  color: var(--text-secondary);
}
.is-done .cstep__line {
  background: var(--accent-border);
}
/* Failed current step */
.is-error .cstep__dot {
  background: var(--state-danger, #e5484d);
  border-color: var(--state-danger, #e5484d);
  color: #fff;
}
.is-error .cstep__label {
  color: var(--state-danger, #e5484d);
  font-weight: 600;
}
/* Clickable step: pointer and hover lift; keyboard users rely on page buttons instead */
.is-clickable {
  cursor: pointer;
}
.is-clickable:hover .cstep__label {
  color: var(--accent-text);
}
.is-clickable:hover .cstep__dot {
  border-color: var(--accent-border);
}

/* Narrow screens: hide the labels of inactive steps so the current one keeps its text.
   Cramming every label in only yields ellipsized stubs such as "Wo..." and "Cr...". */
@media (max-width: 560px) {
  .cstep {
    gap: 4px;
  }
  .cstep__item:not(.is-active) .cstep__label {
    display: none;
  }
  .cstep__line {
    width: 14px;
    margin: 0;
  }
  .cstep__label {
    max-width: 12ch;
  }
}
</style>
