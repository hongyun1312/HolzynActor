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
  <div class="pa-panel" :class="{ 'is-compact': compact }">
    <!-- With no profile, show the empty state; the caller owns the generation entry. -->
    <EmptyState
      v-if="!card"
      size="inline"
      :title="t('character.persona.archive.ui.noProfile')"
    />

    <template v-else>
      <!-- Header: name, version and source. Generation metadata stays out of the reading flow. -->
      <div class="pa-head">
        <div class="pa-head-main">
          <span class="pa-name">{{ displayName }}</span>
          <el-tag size="small" effect="plain">{{
            t('character.persona.archive.ui.versionBadge', {
              version: view.meta.version ?? '—'
            })
          }}</el-tag>
          <el-tag size="small" type="success" effect="plain">{{
            t('character.persona.archive.ui.sourceBadge', {
              source: sourceLabel(view.meta.source)
            })
          }}</el-tag>
        </div>
        <div class="pa-head-side">
          <el-button size="small" text type="primary" :disabled="!view.hasRenderText" @click="copyRenderText">
            {{ t('character.persona.archive.ui.copyText') }}
          </el-button>
        </div>
      </div>

      <!-- Degraded notice when rendered text is missing. -->
      <el-alert
        v-if="!view.hasRenderText"
        type="warning"
        :closable="false"
        class="pa-alert"
        :title="t('character.persona.archive.ui.renderMissingTitle')"
        :description="t('character.persona.archive.ui.renderMissingDesc')"
      />

      <!-- Dimension index; clicking scrolls to the section. -->
      <div class="pa-index">
        <button
          v-for="d in view.dims"
          :key="d.key"
          type="button"
          class="pa-index-item"
          :class="{ 'is-empty': !d.hasContent }"
          @click="scrollToDim(d.key)"
        >
          {{ d.no }}{{ t(d.titleKey) }}
        </button>
      </div>

      <!-- The 11 dimension sections; empty ones show a placeholder rather than blank space. -->
      <div class="pa-dims">
        <section
          v-for="d in view.dims"
          :key="d.key"
          :ref="(el) => setDimRef(d.key, el)"
          class="pa-dim"
          :class="{ 'is-empty': !d.hasContent }"
        >
          <header class="pa-dim-head">
            <span class="pa-dim-no">{{ d.no }}</span>
            <span class="pa-dim-title">{{ t(d.titleKey) }}</span>
            <span class="pa-dim-meta" :title="KIND_NOTES[d.kind] ? t(KIND_NOTES[d.kind]) : ''"
              >{{ d.shards }} · {{ d.kind }}</span
            >
          </header>
          <div class="pa-dim-body">
            <!-- Shared DefinitionList keeps label width, value alignment and reading width
                 consistent with the other overview panels. -->
            <DefinitionList
              v-if="d.hasContent"
              :items="d.rows"
              :label-width="compact ? '56px' : '88px'"
              prose
              :clamp-lines="8"
            />
            <div v-else class="pa-empty">{{ t('character.persona.archive.emptyDimension') }}</div>

            <!-- Degraded mode shows the raw JSON for this dimension instead of re-rendering it. -->
            <details v-if="!view.hasRenderText && d.rawDimJson" class="pa-raw-dim">
              <summary>{{ t('character.persona.archive.ui.rawDimTitle') }}</summary>
              <pre class="pa-pre">{{ d.rawDimJson }}</pre>
            </details>
          </div>
        </section>
      </div>

      <!-- Raw JSON panel, collapsed by default. -->
      <el-collapse v-if="view.rawJson" class="pa-collapse">
        <el-collapse-item name="raw">
          <template #title>
            <span class="pa-collapse-title"
              >{{
                t('character.persona.archive.ui.rawJsonTitle', {
                  version: view.meta.schemaVersion ?? 2
                })
              }}</span
            >
          </template>
          <pre class="pa-pre pa-pre-raw">{{ view.rawJson }}</pre>
        </el-collapse-item>
      </el-collapse>
    </template>
  </div>
</template>

<script setup>
/** Read-only 11-dimension profile panel. Rendering rules stay in the backend. */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
// Shared definition list for labels and values.
import DefinitionList from '@/shared/components/DefinitionList.vue'
// Shared empty state.
import EmptyState from '@/shared/components/EmptyState.vue'
import { buildArchive, sourceLabel, splitDimLine } from '../personaArchive'

const { t } = useI18n()

const props = defineProps({
  /** Profile view object; null means no profile has been generated yet */
  card: { type: Object, default: null },
  /** Character name fallback when the view object has none */
  characterName: { type: String, default: '' },
  /** Compact mode for narrow containers */
  compact: { type: Boolean, default: false }
})

/** Source ownership notes shown on hover. */
const KIND_NOTES = {
  PERSONA: 'character.persona.archive.ui.kindNotes.persona',
  MODULE: 'character.persona.archive.ui.kindNotes.module',
  MIXED: 'character.persona.archive.ui.kindNotes.mixed'
}

/** Display structure for the 11 dimensions. */
const view = computed(() => {
  const archive = buildArchive(props.card)
  return {
    ...archive,
    dims: archive.dims.map((d) => ({ ...d, rows: d.lines.map(splitDimLine) }))
  }
})

const displayName = computed(
  () =>
    view.value.meta.characterName ||
    props.characterName ||
    t('character.persona.archive.ui.unnamed')
)

/** Section DOM references for the dimension index. */
const dimRefs = ref({})
function setDimRef(key, el) {
  if (el) dimRefs.value[key] = el
}

/** Scroll to a dimension section. */
function scrollToDim(key) {
  const el = dimRefs.value[key]
  if (el && typeof el.scrollIntoView === 'function') {
    el.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }
}

/** Copy the full rendered profile text. */
async function copyRenderText() {
  const text = props.card?.personaRenderText || ''
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(t('character.persona.archive.ui.copied'))
  } catch (_) {
    ElMessage.info(t('character.persona.archive.ui.copyFailed'))
  }
}
</script>

<style scoped>
.pa-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

/* ===== Header ===== */
.pa-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.pa-head-main {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.pa-name {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.pa-head-side {
  display: flex;
  align-items: center;
  gap: 10px;
}
.pa-time {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
}
.pa-alert {
  margin: 0;
}

/* ===== Dimension index ===== */
.pa-index {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.pa-index-item {
  cursor: pointer;
  font-size: var(--fs-meta);
  line-height: 1.4;
  padding: 3px 10px;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  transition:
    color var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard),
    background-color var(--duration-control) var(--ease-standard);
}
.pa-index-item:hover {
  color: var(--accent-text);
  border-color: var(--accent-border);
  background: var(--accent-softer);
}
.pa-index-item.is-empty {
  color: var(--text-placeholder);
}

/* ===== Dimension sections ===== */
/* min(100%, 360px) keeps narrow sidebars single-column and avoids horizontal overflow. */
.pa-dims {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 360px), 1fr));
  gap: 12px;
  align-items: start;
}
.pa-dim {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
  box-shadow: var(--shadow-lv1);
  overflow: hidden;
}
.pa-dim.is-empty {
  background: var(--bg-layer-2);
  box-shadow: none;
}
.pa-dim-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--border-l1);
  background: var(--accent-softer);
}
.pa-dim-no {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--accent-text);
}
.pa-dim-title {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--text-primary);
}
.pa-dim-meta {
  margin-left: auto;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
  cursor: help;
}
.pa-dim-body {
  padding: 8px 12px 10px;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.pa-line {
  display: flex;
  gap: 8px;
  font-size: var(--fs-body-sm);
  line-height: 1.75;
}
.pa-line-label {
  flex: 0 0 auto;
  min-width: 62px;
  color: var(--text-tertiary);
  font-size: var(--fs-meta);
  padding-top: 1px;
}
.pa-line-value {
  flex: 1;
  color: var(--text-regular);
  word-break: break-word;
}
.pa-empty {
  font-size: var(--fs-meta);
  color: var(--text-placeholder);
  padding: 2px 0;
}

/* ===== Raw JSON ===== */
.pa-collapse {
  border-top: 1px solid var(--border-l1);
}
.pa-collapse-title {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.pa-pre {
  margin: 0;
  padding: 10px 12px;
  background: var(--bg-base);
  border: 1px dashed var(--border-l1);
  border-radius: var(--radius-sm);
  font-family: var(--font-mono);
  font-size: var(--fs-meta);
  line-height: 1.65;
  color: var(--text-regular);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 420px;
  overflow: auto;
}
.pa-pre-raw {
  max-height: 520px;
}
.pa-raw-dim {
  margin-top: 4px;
}
.pa-raw-dim summary {
  cursor: pointer;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  margin-bottom: 4px;
}
.pa-raw-dim .pa-pre {
  max-height: 240px;
}

/* ===== Compact mode for narrow containers =====
   The dimension index stays visible with a sticky position, and developer metadata hides. */
.is-compact.pa-panel {
  gap: 8px;
}
.is-compact .pa-dims {
  grid-template-columns: 1fr;
  gap: 8px;
}
.is-compact .pa-name {
  flex: 0 0 auto;
  font-size: var(--fs-body);
}
.is-compact .pa-head {
  gap: 8px;
}
.is-compact .pa-head-main {
  row-gap: 4px;
}
/* Tags and the name must not shrink to a single character. */
.is-compact .pa-head-main :deep(.el-tag) {
  flex: 0 0 auto;
}
.is-compact .pa-head-side {
  margin-left: auto;
}
/* The compact index wraps all 11 dimensions and sticks while the profile scrolls. */
.is-compact .pa-index {
  flex-wrap: wrap;
  gap: 4px;
  position: sticky;
  top: 0;
  z-index: 2;
  padding: 4px 0 6px;
  background: var(--bg-layer-1);
}
.is-compact .pa-index-item {
  flex: 0 0 auto;
  white-space: nowrap;
  font-size: var(--fs-caption);
  padding: 1px 7px;
}
.is-compact .pa-dim-head {
  padding: 6px 10px;
}
.is-compact .pa-dim-body {
  padding: 6px 10px 8px;
}
.is-compact .pa-dim-meta {
  display: none;
}
.is-compact .pa-line {
  font-size: var(--fs-meta);
  line-height: 1.7;
}
.is-compact .pa-line-label {
  min-width: 56px;
  font-size: var(--fs-body-sm);
}
</style>
