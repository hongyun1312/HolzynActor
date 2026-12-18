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

  Crowd stats bar: total residents, primary/secondary field distributions and affiliation
  distribution. Labels are resolved inside this component.
-->
<template>
  <div class="stats-row">
    <div class="stat-total">
      <span class="stat-total-label">{{ t('crowd.stats.total') }}</span>
      <span class="stat-total-value">{{ stats.total || 0 }}</span>
    </div>
    <span class="stat-sep"></span>
    <div class="stats-block">
      <span class="stats-label">{{ t('crowd.stats.distribution', { label: primaryFieldLabel }) }}</span>
      <span v-for="[v, cnt] in primaryEntries" :key="'p-' + v" class="stat-chip">
        {{ v }}<b>{{ cnt }}</b>
      </span>
      <span v-if="!primaryEntries.length" class="muted">{{ t('crowd.stats.noPrimary') }}</span>
    </div>
    <div class="stats-block">
      <span class="stats-label">{{ t('crowd.stats.distribution', { label: secondaryFieldLabel }) }}</span>
      <span v-for="[v, cnt] in secondaryEntries" :key="'s-' + v" class="stat-chip">
        {{ v }}<b>{{ cnt }}</b>
      </span>
      <span v-if="!secondaryEntries.length" class="muted">{{ t('crowd.stats.noSecondary') }}</span>
    </div>
    <!-- Affiliation distribution is hidden when affiliation is already the primary field. -->
    <div v-if="showAffiliation" class="stats-block">
      <span class="stats-label">{{ t('crowd.stats.affiliationDistribution') }}</span>
      <span v-for="[v, cnt] in affiliationEntries" :key="'a-' + v" class="stat-chip">
        {{ v }}<b>{{ cnt }}</b>
      </span>
    </div>
  </div>
</template>

<script setup>
/** Stats bar; display only, with data supplied by the page composable. */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { fieldLabel } from '../crowdMeta'

const { t } = useI18n()

const props = defineProps({
  /** Stats payload. */
  stats: { type: Object, default: () => ({}) },
  /** Top five affiliations as name/count pairs. */
  topAffiliations: { type: Array, default: () => [] }
})

/** Primary field label; unknown codes stay raw. */
const primaryFieldLabel = computed(() => fieldLabel(props.stats.primaryField))
/** Secondary field label; unknown codes stay raw. */
const secondaryFieldLabel = computed(() => fieldLabel(props.stats.secondaryField))

/** Turn a distribution into non-empty name/count pairs sorted by count. */
function entriesOf(by) {
  return Object.entries(by || {})
    .filter(([name, cnt]) => name != null && String(name).trim() && Number(cnt) > 0)
    .sort((a, b) => b[1] - a[1])
}

const primaryEntries = computed(() => entriesOf(props.stats.byPrimary))
const secondaryEntries = computed(() => entriesOf(props.stats.bySecondary))

/** Affiliation distribution: top five when present, otherwise the full distribution. */
const affiliationEntries = computed(() =>
  props.topAffiliations && props.topAffiliations.length
    ? entriesOf(Object.fromEntries(props.topAffiliations))
    : entriesOf(props.stats.byAffiliation)
)
const showAffiliation = computed(
  () => props.stats.primaryField !== 'affiliation' && affiliationEntries.value.length > 0
)
</script>

<style scoped>
/* Self-contained chips avoid el-tag background blending into the glass theme. */
.stats-row {
  display: flex;
  align-items: center;
  gap: var(--space-4, 16px);
  padding: 10px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--surface-content, var(--bg-layer-1));
  flex-wrap: wrap;
}
.stat-total {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex: none;
}
.stat-total-label {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.stat-total-value {
  font-size: var(--fs-title);
  font-weight: 600;
  line-height: 1.1;
  color: var(--text-primary);
}
.stat-sep {
  width: 1px;
  align-self: stretch;
  background: var(--border-l1);
  flex: none;
}
.stats-block {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  min-width: 0;
}
.stats-label {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.stat-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 8px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  background: var(--surface-content-2, var(--bg-layer-2));
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  color: var(--text-primary);
  white-space: nowrap;
}
.stat-chip b {
  font-weight: 600;
  color: var(--text-secondary);
}
.muted {
  color: var(--text-secondary);
  font-size: var(--fs-body);
}
</style>
