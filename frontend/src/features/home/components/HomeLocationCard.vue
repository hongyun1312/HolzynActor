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
  <!-- Location card shown after picking a map feature, area or home.
       It renders names, type, intro, counts and nearby characters, and only emits events. -->
  <div class="hm-loc-card">
    <div class="hm-loc-head">
      <span class="hm-loc-name">{{ detail.name }}</span>
      <el-tag v-if="detail.type" size="small" effect="plain">{{ detail.type }}</el-tag>
      <el-button text size="small" class="hm-loc-close" @click="emit('close')">✕</el-button>
    </div>
    <div v-if="detail.intro" class="hm-loc-intro">{{ detail.intro }}</div>
    <div class="hm-loc-stats">
      <span class="hm-loc-stat">{{
        t('home.location.nearby', { count: detail.nearby?.length ?? 0 })
      }}</span>
      <span class="hm-loc-stat">{{
        t('home.location.homes', { count: (detail.homes || []).length })
      }}</span>
      <span class="hm-loc-stat">{{
        t('home.location.placements', { count: (detail.placements || []).length })
      }}</span>
    </div>
    <div v-if="detail.nearby?.length" class="hm-loc-nearby">
      <div class="hm-loc-sub">{{ t('home.location.nearbyNpc') }}</div>
      <div v-for="n in detail.nearby" :key="n" class="hm-loc-npc" @click="emit('select-npc', n)">
        <i class="hm-loc-dot" />{{ n }}
      </div>
    </div>
  </div>
</template>

<script setup>
/** Location detail card extracted from the home view. */
import { useI18n } from 'vue-i18n'

defineProps({
  /** { name, type, intro, nearby, homes, placements } */
  detail: { type: Object, required: true }
})
const emit = defineEmits(['close', 'select-npc'])

const { t } = useI18n()
</script>

<style scoped>
.hm-loc-card {
  position: absolute;
  left: 12px;
  top: 12px;
  z-index: 4;
  width: 280px;
  max-height: 62%;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: var(--hm-panel-strong);
  backdrop-filter: blur(8px);
  border: 1px solid var(--hm-border);
  border-radius: var(--radius-md);
  padding: 12px 14px;
  color: var(--hm-text);
  box-shadow: var(--shadow-lv2);
}
.hm-loc-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.hm-loc-name {
  font-size: var(--fs-body);
  font-weight: 700;
  color: var(--hm-text);
}
.hm-loc-close {
  margin-left: 0;
  color: var(--hm-text-faint);
}
.hm-loc-intro {
  font-size: var(--fs-body-sm);
  color: var(--hm-text-soft);
  line-height: 1.7;
}
.hm-loc-stats {
  display: flex;
  gap: 10px;
  font-size: var(--fs-body-sm);
  color: var(--hm-text-dim);
}
.hm-loc-stat {
  font-variant-numeric: tabular-nums;
}
.hm-loc-nearby {
  border-top: 1px solid var(--hm-border-soft);
  padding-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.hm-loc-sub {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--hm-text-dim);
}
.hm-loc-npc {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: var(--fs-meta);
  color: var(--hm-text-soft);
  padding: 3px 6px;
  border-radius: var(--radius-xs);
  cursor: pointer;
}
.hm-loc-npc:hover {
  background: var(--accent-soft);
}
.hm-loc-dot {
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  background: var(--hm-blue);
  flex-shrink: 0;
}
.hm-loc-card::-webkit-scrollbar {
  width: 5px;
}
.hm-loc-card::-webkit-scrollbar-thumb {
  background: var(--hm-border);
  border-radius: var(--radius-xs);
}
</style>
