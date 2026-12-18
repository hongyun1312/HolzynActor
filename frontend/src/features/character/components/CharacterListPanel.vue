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

  Character page left column: type filter, list and AI cast entry.

  Filter and selection state stay in useCharacterSelection; this component is presentational
  and emits its intents.
-->
<template>
  <div class="char-side">
    <div class="side-header">
      <span>{{ t('character.list.title', { count: characters.length }) }}</span>
      <div class="side-header-actions">
        <el-button size="small" type="primary" plain @click="emit('open-cast')">
          <el-icon><HIcon name="MagicStick" /></el-icon>{{ t('character.list.generate') }}
        </el-button>
        <el-button size="small" type="primary" text @click="emit('open-char-dialog')"
          ><el-icon><HIcon name="Plus" /></el-icon>{{ t('character.list.add') }}</el-button
        >
      </div>
    </div>
    <div class="side-filter">
      <el-select
        v-model="typeFilter"
        size="small"
        clearable
        :placeholder="t('character.list.filterPlaceholder')"
        style="width: 100%"
      >
        <el-option :label="t('character.list.specialNpc')" value="special" />
        <el-option :label="t('character.list.commonType')" value="common" />
      </el-select>
    </div>
    <div v-if="filteredChars.length === 0" class="side-empty">{{ t('character.list.empty') }}</div>
    <div v-else class="char-list">
      <div
        v-for="ch in filteredChars"
        :key="ch.id"
        class="char-item"
        :class="{ active: currentChar?.id === ch.id }"
        @click="emit('select-character', ch)"
      >
        <el-avatar :size="34" class="char-avatar">{{ ch.name?.charAt(0) }}</el-avatar>
        <div class="char-meta">
          <div class="char-name" :title="ch.name">
            <span class="char-name-text">{{ ch.name }}</span>
            <el-tag v-if="ch.isProtagonist === 1" size="small" type="danger">{{
              t('character.list.protagonist')
            }}</el-tag>
          </div>
          <div class="char-title" :title="ch.title || '—'">
            <span class="char-name-text">{{ ch.title || '—' }}</span>
            <el-tag v-if="ch.type === 'common'" size="small" type="info">{{
              t('character.list.commonType')
            }}</el-tag>
          </div>
        </div>
        <div class="char-ops" @click.stop>
          <el-button size="small" text type="primary" @click="emit('open-char-dialog', ch)">{{
            t('character.list.edit')
          }}</el-button>
          <el-button size="small" text type="danger" @click="emit('remove-character', ch)">{{
            t('character.list.delete')
          }}</el-button>
        </div>
      </div>
    </div>
    <div class="side-foot">
      <el-button
        type="primary"
        :loading="generatingAll"
        :disabled="characters.length === 0"
        size="small"
        style="width: 100%"
        @click="emit('generate-all')"
      >
        <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('character.list.generateAll') }}
      </el-button>
    </div>
  </div>
</template>

<script setup>
/** Character list panel. It only emits intents and holds no data of its own. */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** All characters, used for the count and disable state */
  characters: { type: Array, default: () => [] },
  /** Type-filtered characters */
  filteredChars: { type: Array, default: () => [] },
  /** Selected character */
  currentChar: { type: Object, default: null },
  /** Type filter value */
  typeFilter: { type: String, default: null },
  /** Bulk generation in flight */
  generatingAll: { type: Boolean, default: false }
})
const emit = defineEmits([
  'update:typeFilter',
  'select-character',
  'open-char-dialog',
  'remove-character',
  'generate-all',
  'open-cast'
])

/** Two-way proxy for the type filter. */
const typeFilter = computed({
  get: () => props.typeFilter,
  set: (v) => emit('update:typeFilter', v)
})
</script>

<style scoped>
/* Left column */
/* Width uses the shared two-column aside token. */
.char-side {
  width: var(--page-aside-w, 260px);
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-light);
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
  flex-shrink: 0;
}
.side-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
  color: var(--text-primary);
  padding: 4px 2px 8px;
}
.side-filter {
  margin-bottom: 8px;
}
.side-empty {
  color: var(--text-secondary);
  font-size: var(--fs-body);
  padding: 12px 4px;
}
.char-list {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
  overflow-y: auto;
}
.char-item {
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 10px;
  transition: background var(--duration-hover) var(--ease-standard);
}
.char-item:hover {
  background: var(--bg-hover, var(--bg-layer-2));
}
.char-item.active {
  background: var(--primary-bg, #ecf5ff);
}
.char-avatar {
  flex-shrink: 0;
  background: var(--brand-gradient);
  color: #fff;
}
.char-meta {
  flex: 1;
  min-width: 0;
}
.char-name {
  font-size: var(--fs-body);
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}
/* The ellipsis belongs on the text node: on a flex container it never applies, which is how the
   name used to be clipped mid word while the tag stayed whole. */
.char-name-text {
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.char-title {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}
.char-ops {
  display: flex;
  gap: 2px;
  opacity: 0;
  transition: opacity var(--duration-hover) var(--ease-standard);
  flex-shrink: 0;
}
.char-item:hover .char-ops {
  opacity: 1;
}
.side-foot {
  border-top: 1px solid var(--border-light);
  padding-top: 10px;
}
/* ==================== AI cast entry row ==================== */
.side-header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

/* Phone portrait: a fixed 260px rail leaves the detail column too narrow to read, so the rail
   spans the page and caps its own height. The row actions are always visible here because a touch
   screen has no hover, which used to leave them unreachable. */
html[data-viewport='phone'] .char-side {
  width: 100%;
  max-height: 38vh;
}
html[data-viewport='phone'] .char-ops {
  opacity: 1;
}
</style>
