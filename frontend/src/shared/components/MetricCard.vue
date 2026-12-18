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

  MetricCard: the shared metric card (interface layout and IA rebuild V2.0, batch one).

  Why it exists, measured before the change: the project dashboard used to look like this.
  Character card: 7 10, knowledge card: 38 0, memory card: 18 0, AI usage card: 0 0, each with two
  same-sized large numbers side by side and an unclear meaning, whether a score, a comparison or two
  independent metrics. The numbers carried no unit and no definition, missing values appeared as a
  bare dash with no reason, the hint line was truncated with no tooltip, and the switch label on the
  right of the card was squeezed into four vertically stacked characters against the card edge, which
  simply reads as a broken interface.

  Rules, enforced through the API shape:
  One metric per card. Only value is a large number, and second and third figures go through
  breakdown as small rows, so two same-sized numbers cannot reappear structurally.
  Missing values are explainable: missing shows a dash plus missingReason rather than a bare dash.
  Definitions are discoverable: hint renders as an info marker with a tooltip and also supplies the
  full text for a truncated hint line.
  Text never stacks vertically: labels and hints are nowrap with ellipsis and a tooltip.

  Usage:
  <MetricCard label="..." :value="7" unit="..." hint="..."
    :breakdown="[{label:'...', value:10}]" action-text="..." @action="go" />
  <MetricCard label="..." missing missing-reason="..." />
-->
<template>
  <div class="mc" :class="{ 'is-missing': missing, 'is-clickable': clickable }" @click="onCardClick">
    <div class="mc-head">
      <span class="mc-label" :title="label">{{ label }}</span>
      <el-tooltip v-if="hint" :content="hint" placement="top" effect="dark">
        <span class="mc-info" aria-hidden="true">ⓘ</span>
      </el-tooltip>
    </div>

    <!-- Primary value: one metric per card -->
    <div class="mc-value-row">
      <template v-if="missing">
        <span class="mc-dash">—</span>
        <span class="mc-missing-reason" :title="missingReason">{{
          missingReason || t('common.state.notGenerated')
        }}</span>
      </template>
      <template v-else>
        <span class="mc-value">{{ displayValue }}</span>
        <span v-if="unit" class="mc-unit">{{ unit }}</span>
        <span v-if="trend" class="mc-trend" :class="`is-${trend.direction || 'flat'}`" :title="trend.label || ''"
          >{{ trend.direction === 'up' ? '▲' : trend.direction === 'down' ? '▼' : '—' }}{{ trend.value }}</span
        >
      </template>
    </div>

    <!-- Secondary figures as small rows, deliberately not large numbers to avoid confusing the reading -->
    <ul v-if="breakdown && breakdown.length" class="mc-breakdown">
      <li v-for="(b, i) in breakdown" :key="i" class="mc-bd-item">
        <span class="mc-bd-label" :title="b.label">{{ b.label }}</span>
        <span class="mc-bd-value">{{ b.value }}</span>
      </li>
    </ul>

    <div v-if="actionText" class="mc-foot">
      <button type="button" class="mc-action" @click.stop="emit('action')">{{ actionText }} →</button>
    </div>
  </div>
</template>

<script setup>
/**
 * Shared metric card: one metric, a unit, a definition tooltip, explainable missing values and small
 * secondary rows.
 *
 * See docs/设计文档/HolzynActor_界面布局与IA人性化重构_方案_V2.0.md §5.6 and §7
 */
import { computed } from 'vue'
import { currentLocale, t } from '@/i18n'

const props = defineProps({
  /** Metric name */
  label: { type: String, default: '' },
  /** Primary value, a number or text; empty counts as missing unless missing is false and value is given */
  value: { type: [Number, String], default: null },
  /** Unit, rendered as small type right after the value */
  unit: { type: String, default: '' },
  /** Definition shown in a tooltip, which also holds the full text of a truncated hint */
  hint: { type: String, default: '' },
  /** Whether the data is not generated yet, which shows a dash plus the reason */
  missing: { type: Boolean, default: false },
  /** Why the value is missing, phrased as a user-facing result such as generated after one world day */
  missingReason: { type: String, default: '' },
  /** Trend: [{ value: '8%', direction: 'up'|'down'|'flat', label: 'vs yesterday' }] */
  trend: { type: Object, default: null },
  /** Secondary small rows: [{ label, value }], never another large number */
  breakdown: { type: Array, default: () => [] },
  /** Footer action label; empty renders nothing */
  actionText: { type: String, default: '' }
})
const emit = defineEmits(['action'])

const clickable = computed(() => !!props.actionText)
const displayValue = computed(() => {
  const v = props.value
  if (v === null || v === undefined || v === '') return '—'
  return typeof v === 'number' ? v.toLocaleString(currentLocale()) : String(v)
})
function onCardClick() {
  if (clickable.value) emit('action')
}
</script>

<style scoped>
.mc {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: var(--density-card-pad, 16px);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lv1);
  min-width: 0;
}
.mc.is-clickable {
  cursor: pointer;
  transition:
    border-color var(--duration-hover) var(--ease-standard),
    box-shadow var(--duration-hover) var(--ease-standard);
}
.mc.is-clickable:hover {
  border-color: var(--accent-border);
  box-shadow: var(--shadow-lv2);
}

/* Label row: nowrap plus ellipsis, never allowed to wrap into a vertical stack */
.mc-head {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}
.mc-label {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.mc-info {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  cursor: help;
  flex-shrink: 0;
}

/* Primary value, the only large number */
.mc-value-row {
  display: flex;
  align-items: baseline;
  gap: 5px;
  min-width: 0;
}
.mc-value {
  font-size: var(--fs-headline);
  font-weight: 700;
  line-height: 1.2;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.mc-unit {
  font-size: var(--fs-body);
  color: var(--text-tertiary);
  white-space: nowrap;
}
.mc-trend {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  white-space: nowrap;
}
.mc-trend.is-up {
  color: var(--state-success, #22c55e);
}
.mc-trend.is-down {
  color: var(--state-error, #ef4444);
}

/* Missing state: a dash plus the reason, never an unexplained dash */
.mc-dash {
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--text-tertiary);
  line-height: 1.2;
}
.mc-missing-reason {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Secondary figures as small rows */
.mc-breakdown {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin: 0;
}
.mc-bd-item {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  min-width: 0;
}
.mc-bd-label {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.mc-bd-value {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}

.mc-foot {
  margin-top: 2px;
}
.mc-action {
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 0;
  color: var(--accent-text);
  font-size: var(--fs-body-sm);
}
.mc-action:hover {
  text-decoration: underline;
}
</style>
