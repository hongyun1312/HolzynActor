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

  DefinitionList: the shared label to value list (interface layout and IA rebuild V2.0, batch one).

  Why it exists, measured before the change: the label and value grid on the character overview tab
  and the label and value rows in the eleven-dimension archive were two separate implementations of
  the same thing. Long values of 400 to 900 characters had no reading width at all, so at 1920 a
  single line could run past 100 CJK characters, while WCAG 1.4.8 caps CJK lines at 40. And the value
  column start position depended on hand-written widths in each page, so columns did not line up
  across pages, which the audit recorded as misaligned label-value pairs.

  Rules, enforced by structure:
  the label column has a fixed width (--dl-label-w) with a right-aligned colon and the value column
  takes 1fr; prose mode constrains values to --prose-measure, 40 CJK characters per line, with looser
  leading; emphasis rows get an accent bar on the left for high-value dimensions such as secret, fear
  and desire.

  Usage:
  <DefinitionList :items="[{label:'...', value:'...'}, {label:'...', value:'...', emphasis:true}]" />
  <DefinitionList :items="items" :columns="2" :clamp-lines="4" prose />
-->
<template>
  <dl class="dl" :class="[`is-${columns}col`, { 'is-prose': prose }]" :style="{ '--dl-label-w': labelWidth }">
    <template v-for="(it, i) in items" :key="i">
      <div class="dl-row" :class="{ 'is-emphasis': it.emphasis }">
        <dt class="dl-label" :title="it.label">{{ it.label }}</dt>
        <dd
          class="dl-value"
          :class="{
            'is-mono': it.mono,
            'is-clamped': isClamped(it, i),
            'is-muted': it.value === '' || it.value === '—'
          }"
        >
          <slot name="value" :item="it">
            <span class="dl-value-text">{{ it.value === '' || it.value == null ? '—' : it.value }}</span>
          </slot>
          <button v-if="clampLines > 0 && isLong(it)" type="button" class="dl-more" @click="toggle(i)">
            {{ expanded[i] ? t('common.action.collapse') : t('common.action.expandFull') }}
          </button>
        </dd>
      </div>
    </template>
  </dl>
</template>

<script setup>
/**
 * Shared label to value definition list.
 *
 * It solves three things: a fixed-width right-aligned label column, aligned value columns, and a
 * reading width for long values of 40 CJK characters per line. The semantics stay with native dl, dt
 * and dd, and display:contents lets those cells participate in the grid so multi-column layouts work.
 *
 * See docs/设计文档/HolzynActor_界面布局与IA人性化重构_方案_V2.0.md §5.2 and §5.6
 */
import { reactive } from 'vue'
import { t } from '@/i18n'

const props = defineProps({
  /** Rows: [{ label, value, emphasis?, mono? }] */
  items: { type: Array, default: () => [] },
  /** Label column width, any CSS length, 96px by default */
  labelWidth: { type: String, default: '96px' },
  /** Column groups: 1 by default, or 2 side by side for archives with many dimensions */
  columns: { type: Number, default: 1 },
  /** Whether long values get the reading width (--prose-measure) and looser leading */
  prose: { type: Boolean, default: false },
  /** Clamp beyond this many lines behind an expand control; 0 disables clamping */
  clampLines: { type: Number, default: 0 }
})

/** Character threshold for clamping, roughly clampLines times 44 CJK characters */
const LONG_CHARS = 60
const expanded = reactive({})

function isLong(it) {
  return String(it?.value ?? '').length > LONG_CHARS
}
function isClamped(it, i) {
  return props.clampLines > 0 && isLong(it) && !expanded[i]
}
function toggle(i) {
  expanded[i] = !expanded[i]
}
</script>

<style scoped>
.dl {
  display: grid;
  grid-template-columns: var(--dl-label-w, 96px) minmax(0, 1fr);
  gap: var(--density-gap, 10px) 12px;
  margin: 0;
}
/* Two columns side by side: each row occupies label, value, label, value */
.dl.is-2col {
  grid-template-columns: var(--dl-label-w, 96px) minmax(0, 1fr) var(--dl-label-w, 96px) minmax(0, 1fr);
}

/* The row container does not participate in layout, so dt and dd land directly in grid cells while the list semantics stay */
.dl-row {
  display: contents;
}

.dl-label {
  font-size: var(--fs-body);
  color: var(--text-tertiary);
  text-align: right;
  line-height: 1.7;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dl-value {
  margin: 0;
  min-width: 0;
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
  line-height: 1.7;
  word-break: break-word;
  white-space: pre-wrap;
}
.dl-value.is-muted {
  color: var(--text-tertiary);
}
.dl-value.is-mono {
  font-family: var(--font-mono, monospace);
  font-size: var(--fs-body);
}

/* Prose reading column: 40 CJK characters per line, per WCAG 1.4.8 */
.dl.is-prose .dl-value {
  max-width: var(--prose-measure, 40em);
  line-height: var(--prose-leading, 1.75);
}

/* Clamping needs the webkit box because line-clamp depends on it */
.dl-value.is-clamped .dl-value-text {
  display: -webkit-box;
  -webkit-line-clamp: v-bind('props.clampLines');
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.dl-more {
  display: inline-block;
  margin-top: 2px;
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--accent-text);
  font-size: var(--fs-body-sm);
  padding: 0;
}
.dl-more:hover {
  text-decoration: underline;
}

/* High-value rows get an accent bar on the left, for secret, fear, desire and core values */
.dl-row.is-emphasis .dl-label {
  color: var(--text-secondary);
  font-weight: 600;
}
.dl-row.is-emphasis .dl-label::before {
  content: '';
  display: inline-block;
  width: 3px;
  height: 12px;
  margin-right: 6px;
  vertical-align: -1px;
  border-radius: var(--radius-xs);
  background: var(--accent);
}
</style>
