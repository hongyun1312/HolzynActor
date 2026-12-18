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
  <!-- First-screen "next step" bar: one status line and one action.
       It sits under the clock row so the player sees what they can do right after
       seeing the time and running state. Hidden when there is no conclusion. -->
  <div v-if="move && !dismissed" class="nm" :class="[`is-${move.tone}`, { 'is-flat': flat }]">
    <span class="nm-kicker">{{ move.kicker }}</span>
    <span class="nm-title">{{ move.title }}</span>
    <span class="nm-detail">{{ move.detail }}</span>
    <span class="nm-spacer" />
    <button v-for="c in move.chips || []" :key="c.label" type="button" class="nm-chip" @click="emit('go', c.to)">
      {{ c.label }}
    </button>
    <button v-if="move.primary" type="button" class="nm-primary" @click="onPrimary">
      {{ move.primary.label }}
    </button>
    <button type="button" class="nm-close" :title="t('home.nextMove.dismiss')" @click="dismissed = true">×</button>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Conclusion from useNextMove; null hides the bar */
  move: { type: Object, default: null },
  /** Drop the card chrome: the bar then lives inside the page's single top container */
  flat: { type: Boolean, default: false }
})

const emit = defineEmits(['go', 'act'])

/** Dismissal lasts for this session. */
const dismissed = ref(false)

/**
 * Primary action: `act` asks the parent to run a world control, `to` navigates.
 * A missing target falls back to a no-op.
 */
function onPrimary() {
  const p = props.move?.primary
  if (!p) return
  if (p.act) emit('act', p.act)
  else if (p.to) emit('go', p.to)
}
</script>

<style scoped>
.nm {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 38px;
  padding: 0 12px;
  background: var(--hm-panel);
  border: 1px solid var(--hm-border-soft);
  border-left-width: 3px;
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lv1);
  font-size: var(--fs-body-sm);
  color: var(--hm-text);
}
.nm.is-warn {
  border-left-color: var(--el-color-warning, #e6a23c);
}
.nm.is-info {
  border-left-color: var(--el-color-primary, #409eff);
}
.nm.is-ok {
  border-left-color: var(--el-color-success, #67c23a);
}
/* Flat variant: the host card draws the panel and the tone already sits on the kicker pill, so the bar
   keeps only a dashed divider that separates it from the control row above */
.nm.is-flat {
  min-height: 0;
  padding: 8px 0 0;
  background: transparent;
  border: 0;
  border-top: 1px dashed var(--hm-border-soft);
  border-radius: 0;
  box-shadow: none;
}
.nm-kicker {
  flex: none;
  padding: 1px 8px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-caption);
  line-height: 18px;
  background: var(--el-fill-color-light, #f5f7fa);
  color: var(--hm-text-faint);
}
.nm.is-warn .nm-kicker {
  background: var(--el-color-warning-light-9, #fdf6ec);
  color: var(--el-color-warning, #e6a23c);
}
.nm.is-ok .nm-kicker {
  background: var(--el-color-success-light-9, #f0f9eb);
  color: var(--el-color-success, #67c23a);
}
.nm-title {
  flex: none;
  font-weight: 600;
}
.nm-detail {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--hm-text-faint);
}
.nm-spacer {
  flex: 1 1 auto;
}
.nm-chip,
.nm-primary {
  flex: none;
  height: 26px;
  padding: 0 12px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--hm-border-soft);
  background: transparent;
  color: var(--hm-text);
  font-size: var(--fs-meta);
  cursor: pointer;
  transition:
    background var(--duration-hover) var(--ease-standard),
    border-color var(--duration-hover) var(--ease-standard);
}
.nm-chip:hover {
  background: var(--el-fill-color-light, #f5f7fa);
  border-color: var(--el-color-primary, #409eff);
}
.nm-primary {
  background: var(--el-color-primary, #409eff);
  border-color: var(--el-color-primary, #409eff);
  color: #fff;
  font-weight: 600;
}
.nm-primary:hover {
  filter: brightness(1.06);
}
.nm-close {
  flex: none;
  width: 22px;
  height: 22px;
  border: none;
  background: transparent;
  color: var(--hm-text-faint);
  font-size: var(--fs-subtitle);
  line-height: 1;
  cursor: pointer;
  border-radius: var(--radius-xs);
}
.nm-close:hover {
  background: var(--el-fill-color-light, #f5f7fa);
  color: var(--hm-text);
}

/* Phone portrait: everything here is flex:none, so at 390px the title alone filled the row and the
   primary action was pushed past the right edge. The bar wraps into status, explanation, actions,
   and the action keeps the full row so it stays a comfortable touch target. */
html[data-viewport='phone'] .nm {
  flex-wrap: wrap;
  align-items: flex-start;
  row-gap: 6px;
  min-height: 0;
  font-size: var(--fs-body-sm);
}
html[data-viewport='phone'] .nm:not(.is-flat) {
  padding: 8px 10px;
}
html[data-viewport='phone'] .nm.is-flat {
  padding: 8px 0 0;
}
html[data-viewport='phone'] .nm-title {
  flex: 1 1 0;
  min-width: 0;
  white-space: normal;
  line-height: 1.45;
}
html[data-viewport='phone'] .nm-detail {
  order: 1;
  flex: 1 1 100%;
  white-space: normal;
  line-height: 1.45;
}
html[data-viewport='phone'] .nm-spacer {
  display: none;
}
html[data-viewport='phone'] .nm-chip,
html[data-viewport='phone'] .nm-primary {
  order: 2;
  flex: 1 1 auto;
  height: 36px;
  font-size: var(--fs-body-sm);
}
</style>
