<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  You may not use this file except in compliance with the License.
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
  <div class="wgp">
    <div v-if="loading && !preview" v-loading="true" class="wgp-loading" />
    <EmptyState
      v-else-if="!preview"
      size="page"
      tone="warn"
      icon="ic_public_ring"
      :title="t('common.worldgenPreview.unavailableTitle')"
      :desc="t('common.worldgenPreview.unavailableDesc')"
    />
    <template v-else>
      <!-- Lead with name, genre and era so the reader knows what world this is; details follow below -->
      <header class="wgp-meta">
        <div class="wgp-meta-main">
          <h2 class="wgp-name">{{ meta.name || t('common.worldgenPreview.unnamed') }}</h2>
          <div class="wgp-tags">
            <el-tag v-if="meta.genre" size="small" effect="plain">{{ genreLabel(meta.genre) }}</el-tag>
            <span v-if="meta.era" class="wgp-era" :title="meta.era">{{ meta.era }}</span>
          </div>
        </div>
        <div class="wgp-counts">
          <span v-if="chapters.length">{{ t('common.worldgenPreview.sectionCount', { count: chapters.length }) }}</span>
          <span v-if="locations.length">{{
            t('common.worldgenPreview.locationCount', { count: locations.length })
          }}</span>
        </div>
      </header>

      <!-- Section index first: the body is long, so give the outline before the prose -->
      <nav v-if="chapters.length > 1" class="wgp-toc">
        <button v-for="c in chapters" :key="c.key" type="button" class="wgp-toc-chip" @click="jumpTo(c.key)">
          {{ c.label }}
        </button>
      </nav>

      <!-- Body: sections chained in persist order, each rendered from Markdown -->
      <article class="wgp-doc wgp-card">
        <section v-for="c in chapters" :key="c.key" :ref="(el) => registerSection(c.key, el)" class="wgp-chapter">
          <div class="wgp-chapter-head">
            <h2 class="wgp-chapter-title">{{ c.label }}</h2>
            <button v-if="c.collapsible" type="button" class="wgp-toggle" @click="toggleChapter(c.key)">
              {{
                isOpen(c.key)
                  ? t('common.action.collapse')
                  : t('common.worldgenPreview.expandFull', { count: c.length })
              }}
            </button>
          </div>
          <div v-show="isOpen(c.key)" class="markdown-body wgp-prose" v-html="c.html"></div>
        </section>
      </article>

      <section v-if="locations.length" class="wgp-locations wgp-card">
        <h2 class="wgp-chapter-title">{{ t('common.worldgenPreview.locationsTitle', { count: locations.length }) }}</h2>
        <p class="wgp-hint">{{ t('common.worldgenPreview.locationsHint') }}</p>
        <el-table :data="locations" size="small" border class="wgp-table">
          <el-table-column prop="name" :label="t('common.worldgenPreview.columnName')" width="150" />
          <el-table-column prop="type" :label="t('common.worldgenPreview.columnType')" width="120" />
          <el-table-column :label="t('common.worldgenPreview.columnIntro')">
            <template #default="{ row }">
              <div v-for="(line, i) in introLines(row.intro)" :key="i" class="wgp-intro-line">{{ line }}</div>
            </template>
          </el-table-column>
        </el-table>
      </section>

      <!-- Raw output only helps when debugging, so it stays collapsed by default -->
      <el-collapse v-if="dimensions.length" v-model="rawOpen" class="wgp-raw">
        <el-collapse-item name="raw" :title="t('common.worldgenPreview.rawTitle', { count: dimensions.length })">
          <div v-for="d in dimensions" :key="d.key" class="wgp-raw-dim">
            <div class="wgp-raw-head">
              <span class="wgp-raw-name">{{ d.label || d.key }}</span>
              <span class="wgp-raw-key">{{ d.key }}</span>
            </div>
            <div v-if="d.essence" class="wgp-raw-essence">「{{ d.essence }}」</div>
            <pre class="wgp-raw-json">{{ prettyJson(d.data) }}</pre>
          </div>
        </el-collapse-item>
      </el-collapse>
    </template>
  </div>
</template>

<script setup>
/**
 * Renders a six-dimension worldgen output as a readable document, shared across features.
 *
 * It only displays the preview VO: no requests, no business state. Callers own the action buttons, so the
 * inline gallery preview and the read only dialog share one layout. Sections mirror what the world detail
 * page shows after persisting, while the raw per-dimension JSON is debugging material and stays collapsed.
 */
import { computed, nextTick, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import EmptyState from '@/shared/components/EmptyState.vue'
import { demoteHeadings, renderMarkdown } from '@/shared/markdown'
import { genreLabel } from '@/shared/worldGenres'

const { t } = useI18n()

const props = defineProps({
  /** Six dimension preview VO with dimensions, sections and locations */
  preview: { type: Object, default: null },
  /** Preview request in flight; the loading state shows only while there is no data yet */
  loading: { type: Boolean, default: false }
})

/**
 * Body sections in persist order. Short fields such as name, genre and era move into the header instead
 * of taking a chapter. Keys line up with the section assembly in WorldGenPersistService.
 *
 * Sections with openByDefault false stay collapsed: the full worldview restates the other sections, so
 * expanding it by default would double the page length.
 */
const CHAPTERS = [
  { key: 'magicSystem', labelKey: 'common.worldgenPreview.chapter.magicSystem' },
  { key: 'geography', labelKey: 'common.worldgenPreview.chapter.geography' },
  { key: 'factions', labelKey: 'common.worldgenPreview.chapter.factions' },
  { key: 'culture', labelKey: 'common.worldgenPreview.chapter.culture' },
  { key: 'history', labelKey: 'common.worldgenPreview.chapter.history' },
  { key: 'freeText', labelKey: 'common.worldgenPreview.chapter.freeText', openByDefault: false }
]

const rawOpen = ref([])

/** Chapters that started collapsed and have been expanded, keyed by section key */
const opened = reactive({})

/** Section anchors keyed by section key */
const sectionRefs = new Map()

function registerSection(key, el) {
  if (el) {
    sectionRefs.set(key, el)
  } else {
    sectionRefs.delete(key)
  }
}

/** Whether the section currently shows its body; collapsed ones render nothing until expanded */
function isOpen(key) {
  const spec = CHAPTERS.find((c) => c.key === key)
  return spec?.openByDefault !== false || opened[key] === true
}

function toggleChapter(key) {
  opened[key] = !isOpen(key)
}

/** Scroll to a section, expanding it first when it starts collapsed */
async function jumpTo(key) {
  if (!isOpen(key)) {
    opened[key] = true
    await nextTick()
  }
  const el = sectionRefs.get(key)
  if (el && typeof el.scrollIntoView === 'function') {
    el.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

const meta = computed(() => {
  const secs = props.preview?.sections || {}
  return {
    name: secs.name || '',
    genre: secs.genre || '',
    era: secs.era || ''
  }
})

/** Sections that carry text, in fixed order; empty ones take no space */
const chapters = computed(() => {
  const secs = props.preview?.sections || {}
  return CHAPTERS.filter(({ key }) => {
    const text = secs[key]
    return text != null && String(text).trim() !== ''
  }).map(({ key, labelKey, openByDefault }) => {
    const text = String(secs[key]).trim()
    return {
      key,
      label: t(labelKey),
      openByDefault,
      collapsible: openByDefault === false,
      length: text.length,
      // Section bodies bring their own # heading; demote one level so the outline stays correct
      html: renderMarkdown(demoteHeadings(text))
    }
  })
})

const locations = computed(() => props.preview?.locations || [])

const dimensions = computed(() => props.preview?.dimensions || [])

/** Split a place intro on semicolons so traits, risks and powers do not run together on one line */
function introLines(intro) {
  return String(intro || '')
    .split(/[；;]/)
    .map((s) => s.trim())
    .filter(Boolean)
}

function prettyJson(obj) {
  try {
    return JSON.stringify(obj, null, 2)
  } catch (_) {
    return String(obj)
  }
}
</script>

<style scoped>
.wgp {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}
.wgp-loading {
  min-height: 160px;
}

/* ===== Header ===== */
.wgp-meta {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}
.wgp-meta-main {
  min-width: 0;
}
.wgp-name {
  margin: 0;
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
  line-height: 1.4;
}
.wgp-tags {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-top: 4px;
  min-width: 0;
}
.wgp-era {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.6;
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.wgp-counts {
  display: flex;
  gap: 12px;
  flex: none;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  line-height: 1.8;
}

/* ===== Section index ===== */
.wgp-toc {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.wgp-toc-chip {
  padding: 3px 10px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  cursor: pointer;
  transition:
    color var(--duration-hover) var(--ease-standard),
    border-color var(--duration-hover) var(--ease-standard);
}
.wgp-toc-chip:hover {
  color: var(--accent-text);
  border-color: var(--accent-text);
}

/* ===== Body ===== */
/* Long-form regions get their own card style: the shared tech-card hover shadow and border shift
   make a full page height block flicker, so this only needs a steady background and border. */
.wgp-card {
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
}
.wgp-doc {
  padding: 6px 22px 14px;
}
.wgp-chapter {
  padding-top: 12px;
}
.wgp-chapter + .wgp-chapter {
  border-top: 1px solid var(--border-l1);
  margin-top: 6px;
}
.wgp-chapter-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.wgp-toggle {
  flex: none;
  padding: 2px 10px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  cursor: pointer;
}
.wgp-toggle:hover {
  color: var(--accent-text);
  border-color: var(--accent-text);
}
.wgp-chapter-title {
  margin: 0 0 8px;
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
  line-height: 1.5;
  display: flex;
  align-items: center;
  gap: 8px;
}
.wgp-chapter-title::before {
  content: '';
  width: 3px;
  height: 0.95em;
  background: var(--accent-text);
  border-radius: var(--radius-xs);
}

/* Prose typography mirrors the world detail page so the same content does not change look between views */
.wgp-prose {
  font-size: var(--fs-subtitle);
  line-height: 1.8;
  color: var(--text-regular);
}
.wgp-prose :deep(p) {
  margin: 0 0 8px;
}
.wgp-prose :deep(h3) {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  margin: 14px 0 6px;
  color: var(--text-primary);
}
.wgp-prose :deep(h4) {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  margin: 12px 0 4px;
  color: var(--text-primary);
}
.wgp-prose :deep(ul),
.wgp-prose :deep(ol) {
  margin: 0 0 8px;
  padding-left: 20px;
}
.wgp-prose :deep(li) {
  margin: 2px 0;
}
.wgp-prose :deep(table) {
  margin: 8px 0 12px;
  font-size: var(--fs-body);
}
.wgp-prose :deep(th),
.wgp-prose :deep(td) {
  padding: 5px 10px;
  vertical-align: top;
}
.wgp-prose :deep(blockquote) {
  margin: 8px 0;
}

/* ===== Places ===== */
.wgp-locations {
  padding: 14px 22px 18px;
}
.wgp-hint {
  margin: -2px 0 10px;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.wgp-table {
  width: 100%;
}
.wgp-intro-line {
  line-height: 1.6;
  font-size: var(--fs-body);
}

/* ===== Raw output ===== */
.wgp-raw {
  border-top: none;
}
.wgp-raw :deep(.el-collapse-item__header) {
  font-size: var(--fs-body);
  color: var(--text-secondary);
}
.wgp-raw-dim + .wgp-raw-dim {
  margin-top: 14px;
}
.wgp-raw-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.wgp-raw-name {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.wgp-raw-key {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-family: 'JetBrains Mono', Consolas, monospace;
}
.wgp-raw-essence {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin: 2px 0 6px;
}
.wgp-raw-json {
  margin: 0;
  background: var(--bg-layer-3);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 10px 12px;
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: var(--fs-meta);
  line-height: 1.6;
  color: var(--text-regular);
  overflow-x: auto;
  max-height: 260px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
