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
  <section class="hn-card" :class="{ 'is-compact': compact }" :data-source="source">
    <header class="hn-head">
      <h2>{{ t('home.daily.storyTitle') }}</h2>
      <span class="hn-meta">
        <span v-if="hasStory && sourceLabel" class="hn-src" :data-src="source">{{ sourceLabel }}</span>
        <button type="button" class="hn-threads" @click="emit('view-threads')">
          {{ t('home.daily.storyThreads') }}
        </button>
      </span>
    </header>
    <template v-if="hasStory">
      <p class="hn-text" :class="{ 'is-clamped': !expanded }">{{ story }}</p>
    </template>
    <p v-else class="hn-hint">
      {{ failed ? t('home.daily.storyUnavailable') : t('home.daily.storyEmpty') }}
    </p>
    <p v-if="mainLine" class="hn-main">{{ t('home.daily.mainLine', { title: mainLine.title }) }}</p>
    <button v-if="hasToggle" type="button" class="hn-more" @click="expanded = !expanded">
      {{ expanded ? t('home.daily.storyCollapse') : t('home.daily.storyExpand') }}
    </button>
    <div v-if="hooks.length && showDetails" class="hn-hooks">
      <span class="hn-hooks-label">{{ t('home.daily.hooksTitle') }}</span>
      <ul class="hn-hook-list">
        <li v-for="hook in hooks" :key="hook.threadId" class="hn-hook-row">
          <span class="hn-hook-title" :title="hook.title">{{ hook.title }}</span>
        </li>
      </ul>
    </div>
    <p v-if="todayStakes && showDetails" class="hn-stake">
      {{ t('home.daily.stakes', { stakes: todayStakes }) }}
    </p>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'

const props = defineProps({
  story: { type: String, default: '' },
  hasStory: { type: Boolean, default: false },
  source: { type: String, default: 'none' },
  hooks: { type: Array, default: () => [] },
  mainLine: { type: Object, default: null },
  todayBeat: { type: Object, default: null },
  failed: { type: Boolean, default: false },
  compact: { type: Boolean, default: false }
})
const emit = defineEmits(['view-threads'])
const { t } = useI18n()

const expanded = ref(false)
const storyLong = computed(() => props.story.length > (props.compact ? 60 : 140))
const sourceLabel = computed(() =>
  props.source === 'ai' ? t('home.daily.sourceAi') : props.source === 'template' ? t('home.daily.sourceTemplate') : ''
)
const todayStakes = computed(() => {
  const beat = props.todayBeat
  if (!beat) return ''
  const intent = String(beat.intent || '').trim()
  const obstacle = String(beat.obstacle || '').trim()
  if (!intent && !obstacle) return ''
  if (intent && obstacle) return t('home.daily.stakesBoth', { intent, obstacle })
  return intent || obstacle
})
const showDetails = computed(() => !props.compact || expanded.value)
const hasToggle = computed(() =>
  props.compact ? storyLong.value || props.hooks.length > 0 || !!todayStakes.value : storyLong.value
)
</script>

<style scoped>
.hn-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 0 0 auto;
  padding: 10px 12px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--fill-quaternary, rgba(120, 120, 140, 0.08));
  box-sizing: border-box;
}
.hn-card.is-compact {
  gap: 4px;
  padding: 8px 12px;
}
.hn-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}
.hn-head h2 {
  margin: 0;
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.hn-card.is-compact .hn-head h2 {
  font-size: var(--fs-body-sm);
}
.hn-meta {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-left: auto;
  min-width: 0;
}
.hn-src {
  padding: 1px 6px;
  font-size: var(--fs-meta);
  border-radius: var(--radius-pill);
  color: var(--text-secondary);
  background: var(--bg-layer-1);
  white-space: nowrap;
}
.hn-src[data-src='template'] {
  color: var(--text-tertiary);
}
.hn-threads {
  padding: 0;
  font-size: var(--fs-meta);
  color: var(--accent-text);
  border: 0;
  background: transparent;
  cursor: pointer;
  white-space: nowrap;
}
.hn-text {
  margin: 0;
  font-size: var(--fs-body);
  line-height: 1.75;
  color: var(--text-regular);
}
.hn-card.is-compact .hn-text {
  font-size: var(--fs-body-sm);
  line-height: 1.6;
}
.hn-text.is-clamped {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 5;
  overflow: hidden;
}
.hn-card.is-compact .hn-text.is-clamped {
  -webkit-line-clamp: 2;
}
.hn-text:not(.is-clamped) {
  max-height: 40vh;
  overflow-y: auto;
}
.hn-card.is-compact .hn-text:not(.is-clamped) {
  max-height: 24vh;
}
.hn-more {
  align-self: flex-start;
  padding: 0;
  font-size: var(--fs-body-sm);
  color: var(--accent-text);
  border: 0;
  background: transparent;
  cursor: pointer;
}
.hn-card.is-compact .hn-more {
  font-size: var(--fs-meta);
}
.hn-hint {
  margin: 0;
  font-size: var(--fs-body);
  line-height: 1.7;
  color: var(--text-tertiary);
}
.hn-card.is-compact .hn-hint {
  font-size: var(--fs-body-sm);
  line-height: 1.5;
}
.hn-main {
  margin: 0;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.hn-hooks {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-top: 6px;
  border-top: 1px dashed var(--border-l1);
}
.hn-hooks-label {
  font-size: var(--fs-meta);
  letter-spacing: 0.06em;
  color: var(--text-tertiary);
}
.hn-hook-list {
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.hn-hook-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
}
.hn-hook-title {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.hn-stake {
  margin: 0;
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  color: var(--text-secondary);
}
html[data-viewport='phone'] .hn-text:not(.is-clamped) {
  max-height: none;
}
</style>
