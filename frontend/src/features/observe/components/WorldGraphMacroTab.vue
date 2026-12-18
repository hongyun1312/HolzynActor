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
  <div v-loading="loading" class="wg-pane">
    <div class="wg-counts">
      <div v-for="m in macroCells" :key="m.label" class="wg-count tech-card">
        <div class="wg-count-num">{{ m.value }}</div>
        <div class="wg-count-label">{{ m.label }}</div>
      </div>
    </div>
    <div class="wg-card tech-card">
      <div class="wg-card-title">{{ t('observe.macro.title') }}</div>
      <div class="wg-kv is-two">
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.population') }}</span><span>{{ macro?.population ?? '—' }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.grainPrice') }}</span><span>{{ fmtNum(macro?.grainPrice) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.grainStock') }}</span><span>{{ fmtNum(macro?.grainStock) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.grainProduction') }}</span><span>{{ fmtNum(macro?.grainProduction) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.marketActivity') }}</span><span>{{ fmtNum(macro?.marketActivity) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.bankDeposit') }}</span><span>{{ fmtNum(macro?.bankDeposit) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.currencySupply') }}</span><span>{{ fmtNum(macro?.currencySupply) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.grievance') }}</span><span>{{ fmtNum(macro?.grievance) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.season') }}</span><span>{{ macro?.season || '—' }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">{{ t('observe.macro.harvestFactor') }}</span><span>{{ fmtNum(macro?.harvestFactor) }}</span></div>
      </div>
      <div v-if="macro?.summary" class="wg-summary">{{ macro.summary }}</div>
      <div class="wg-macro-top">
        <span v-if="macro?.topFaction">{{ t('observe.macro.topFaction') }}<b>{{ macro.topFaction }}</b></span>
        <span v-if="macro?.topIssue">{{ t('observe.macro.topIssue') }}<b>{{ macro.topIssue }}</b></span>
      </div>
    </div>
    <div class="wg-dim wg-note">{{ t('observe.macro.footnote') }}</div>
  </div>
</template>

<script setup>
/**
 * Macro facet for the world graph page: metric cards, supplies and public mood, and notes.
 *
 * Metric values are derived by the page composable.
 */
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Macro loading state. */
  loading: { type: Boolean, default: false },
  /** Macro payload. */
  macro: { type: Object, default: null },
  /** Macro metric cards. */
  macroCells: { type: Array, default: () => [] },
  /** Number formatter. */
  fmtNum: { type: Function, required: true }
})
</script>

<style scoped>
.wg-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}

/* ===== Metric cards ===== */
.wg-counts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  gap: 12px;
}
.wg-count {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.wg-count-num {
  font-size: var(--fs-headline);
  font-weight: 600;
  color: var(--text-primary);
}
.wg-count-label {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}

/* ===== Generic card ===== */
.wg-card {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}
.wg-card-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}

/* ===== Macro ===== */
.wg-summary {
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  color: var(--text-regular);
  background: var(--bg-hover);
  border-radius: var(--radius-sm);
  padding: 10px 12px;
}
.wg-macro-top {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
}
.wg-kv {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 18px;
}
.wg-kv.is-two {
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
}
.wg-kv-item {
  display: flex;
  gap: 8px;
  font-size: var(--fs-body-sm);
  color: var(--text-primary);
  min-width: 0;
}
.wg-kv-label {
  color: var(--text-secondary);
  flex: none;
  min-width: 56px;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}
.wg-note {
  line-height: 1.7;
}
</style>
