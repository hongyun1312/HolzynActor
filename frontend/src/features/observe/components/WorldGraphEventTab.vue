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
    <div class="wg-toolbar tech-card">
      <el-select v-model="kindModel" size="small" clearable :placeholder="t('observe.event.kindPlaceholder')" class="wg-select is-inline" @change="reloadEvents">
        <el-option v-for="k in kindOptions" :key="k.value" :label="k.label" :value="k.value" />
      </el-select>
      <el-select v-model="characterModel" size="small" clearable filterable :placeholder="t('observe.event.characterPlaceholder')" class="wg-select is-inline" @change="reloadEvents">
        <el-option v-for="c in allCharacters" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-select v-model="limitModel" size="small" class="wg-select is-narrow" @change="reloadEvents">
        <el-option :value="50" :label="t('observe.event.limit', { count: 50 })" />
        <el-option :value="200" :label="t('observe.event.limit', { count: 200 })" />
        <el-option :value="500" :label="t('observe.event.limit', { count: 500 })" />
      </el-select>
      <span class="wg-dim">{{ t('observe.event.count', { count: events.length }) }}</span>
    </div>

    <div v-if="!events.length && !loading" class="wg-empty">{{ t('observe.event.empty') }}</div>
    <div v-for="e in events" :key="e.id" class="wg-event tech-card">
      <div class="wg-event-head">
        <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
        <span class="wg-event-title">{{ e.title || t('observe.event.untitled') }}</span>
        <span class="wg-row-sub">{{ fmtHour(e.gameHour) }}<template v-if="e.locationName"> · {{ e.locationName }}</template></span>
        <el-tag v-if="e.visibility && e.visibility !== 'public'" size="small" type="info" effect="plain">{{ e.visibility }}</el-tag>
        <el-button size="small" text type="primary" @click="onCausality(e)">{{ t('observe.event.causality') }}</el-button>
      </div>
      <div v-if="e.content" class="wg-event-content">{{ e.content }}</div>
      <div v-if="e.characterNames?.length" class="wg-chips">
        <el-tag v-for="n in e.characterNames" :key="n" size="small" effect="plain" class="wg-chip is-static">{{ n }}</el-tag>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Event facet for the world graph page: type, character and limit filters plus event cards.
 *
 * Filter state lives in the page composable and is read and written through v-model.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Event list. */
  events: { type: Array, default: () => [] },
  /** Loading state. */
  loading: { type: Boolean, default: false },
  /** Event kind filter options. */
  kindOptions: { type: Array, default: () => [] },
  /** All characters for the character filter. */
  allCharacters: { type: Array, default: () => [] },
  /** Event kind filter. */
  eventKind: { type: String, default: '' },
  /** Character filter. */
  eventCharacterId: { type: [Number, String], default: null },
  /** Row limit. */
  eventLimit: { type: Number, default: 50 },
  /** Event kind label resolver. */
  kindLabel: { type: Function, required: true },
  /** Game hour formatter. */
  fmtHour: { type: Function, required: true }
})

const emit = defineEmits([
  'update:eventKind',
  'update:eventCharacterId',
  'update:eventLimit',
  'reload-events',
  'open-causality'
])

/** Event kind filter backed directly by page state. */
const kindModel = computed({
  get: () => props.eventKind,
  set: (v) => emit('update:eventKind', v)
})
/** Character filter. */
const characterModel = computed({
  get: () => props.eventCharacterId,
  set: (v) => emit('update:eventCharacterId', v)
})
/** Row limit. */
const limitModel = computed({
  get: () => props.eventLimit,
  set: (v) => emit('update:eventLimit', v)
})

/** Reload events when a filter changes. */
function reloadEvents() {
  emit('reload-events')
}

/** Open the causality drawer. */
function onCausality(event) {
  emit('open-causality', event)
}
</script>

<style scoped>
.wg-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}

/* ===== Toolbar and event cards ===== */
.wg-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  flex-wrap: wrap;
}
.wg-select {
  width: 100%;
}
.wg-select.is-inline {
  width: 200px;
}
.wg-select.is-narrow {
  width: 140px;
}
.wg-event {
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}
.wg-event-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.wg-event-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.wg-event-content {
  font-size: var(--fs-body-sm);
  line-height: 1.75;
  color: var(--text-regular);
  white-space: pre-wrap;
}

/* ===== List rows ===== */
.wg-row-sub {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  white-space: nowrap;
}
.wg-kind {
  flex: none;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}
.wg-empty {
  padding: 22px 0;
  text-align: center;
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
}
.wg-chips {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.wg-chip {
  cursor: pointer;
}
.wg-chip.is-static {
  cursor: default;
}
</style>
