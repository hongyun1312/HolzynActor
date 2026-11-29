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
      <el-select v-model="kindModel" size="small" clearable placeholder="事件类型（全部）" class="wg-select is-inline" @change="reloadEvents">
        <el-option v-for="k in kindOptions" :key="k.value" :label="k.label" :value="k.value" />
      </el-select>
      <el-select v-model="characterModel" size="small" clearable filterable placeholder="参与角色（全部）" class="wg-select is-inline" @change="reloadEvents">
        <el-option v-for="c in allCharacters" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-select v-model="limitModel" size="small" class="wg-select is-narrow" @change="reloadEvents">
        <el-option :value="50" label="最近 50 条" />
        <el-option :value="200" label="最近 200 条" />
        <el-option :value="500" label="最近 500 条" />
      </el-select>
      <span class="wg-dim">共 {{ events.length }} 条</span>
    </div>

    <div v-if="!events.length && !loading" class="wg-empty">无匹配事件</div>
    <div v-for="e in events" :key="e.id" class="wg-event tech-card">
      <div class="wg-event-head">
        <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
        <span class="wg-event-title">{{ e.title || '（无标题）' }}</span>
        <span class="wg-row-sub">{{ fmtHour(e.gameHour) }}<template v-if="e.locationName"> · {{ e.locationName }}</template></span>
        <el-tag v-if="e.visibility && e.visibility !== 'public'" size="small" type="info" effect="plain">{{ e.visibility }}</el-tag>
        <el-button size="small" text type="primary" @click="onCausality(e)">因果链</el-button>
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
 * 世界图谱 · 事件切面（类型/角色/条数筛选 + 事件卡列表）。
 *
 * <p>R6-A4 纯提取：工具栏、事件卡层级、class 名、v-if/v-for 条件与文案与拆分前逐字一致；
 * 筛选态仍由页面 composable 持有，本组件通过 v-model 契约读写并上报 `reload-events`。</p>
 */
import { computed } from 'vue'

const props = defineProps({
  /** 事件列表 */
  events: { type: Array, default: () => [] },
  /** 事件加载态 */
  loading: { type: Boolean, default: false },
  /** 事件类型筛选项 */
  kindOptions: { type: Array, default: () => [] },
  /** 全部角色（参与角色筛选下拉） */
  allCharacters: { type: Array, default: () => [] },
  /** 事件类型筛选（v-model:event-kind） */
  eventKind: { type: String, default: '' },
  /** 参与角色筛选（v-model:event-character-id） */
  eventCharacterId: { type: [Number, String], default: null },
  /** 取回条数（v-model:event-limit） */
  eventLimit: { type: Number, default: 50 },
  /** 事件类型中文名 */
  kindLabel: { type: Function, required: true },
  /** 游戏小时格式化 */
  fmtHour: { type: Function, required: true }
})

const emit = defineEmits([
  'update:eventKind',
  'update:eventCharacterId',
  'update:eventLimit',
  'reload-events',
  'open-causality'
])

/** 事件类型筛选（读写页面状态，不复制一份本地 ref） */
const kindModel = computed({
  get: () => props.eventKind,
  set: (v) => emit('update:eventKind', v)
})
/** 参与角色筛选 */
const characterModel = computed({
  get: () => props.eventCharacterId,
  set: (v) => emit('update:eventCharacterId', v)
})
/** 取回条数 */
const limitModel = computed({
  get: () => props.eventLimit,
  set: (v) => emit('update:eventLimit', v)
})

/** 筛选变化 → 重新取事件列表（与原来的 @change 同一时机） */
function reloadEvents() {
  emit('reload-events')
}

/** 打开因果链抽屉 */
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

/* ===== 工具栏 / 事件卡 ===== */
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
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}
.wg-event-content {
  font-size: 13px;
  line-height: 1.75;
  color: var(--text-regular);
  white-space: pre-wrap;
}

/* ===== 列表行 ===== */
.wg-row-sub {
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
}
.wg-kind {
  flex: none;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: 12px;
}
.wg-empty {
  padding: 22px 0;
  text-align: center;
  color: var(--text-secondary);
  font-size: 13px;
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
