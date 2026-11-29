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
      title="预览暂不可用"
      desc="可能某个维度被跳过导致产物不完整，或该任务的数据已被清理。"
    />
    <template v-else>
      <!-- 一眼看清"这是什么世界"：名称 + 题材 + 时代，其余细节留给正文 -->
      <header class="wgp-meta">
        <div class="wgp-meta-main">
          <h2 class="wgp-name">{{ meta.name || '未命名世界' }}</h2>
          <div class="wgp-tags">
            <el-tag v-if="meta.genre" size="small" effect="plain">{{ meta.genre }}</el-tag>
            <span v-if="meta.era" class="wgp-era" :title="meta.era">{{ meta.era }}</span>
          </div>
        </div>
        <div class="wgp-counts">
          <span v-if="chapters.length">{{ chapters.length }} 个分节</span>
          <span v-if="locations.length">{{ locations.length }} 处地点</span>
        </div>
      </header>

      <!-- 分节目录：正文较长，先给出结构再阅读 -->
      <nav v-if="chapters.length > 1" class="wgp-toc">
        <button v-for="c in chapters" :key="c.key" type="button" class="wgp-toc-chip" @click="jumpTo(c.key)">
          {{ c.label }}
        </button>
      </nav>

      <!-- 正文：按落库顺序串成一篇文档，分节内容按 Markdown 渲染 -->
      <article class="wgp-doc wgp-card">
        <section v-for="c in chapters" :key="c.key" :ref="(el) => registerSection(c.key, el)" class="wgp-chapter">
          <div class="wgp-chapter-head">
            <h2 class="wgp-chapter-title">{{ c.label }}</h2>
            <button v-if="c.collapsible" type="button" class="wgp-toggle" @click="toggleChapter(c.key)">
              {{ isOpen(c.key) ? '收起' : `展开全文（${c.length} 字）` }}
            </button>
          </div>
          <div v-show="isOpen(c.key)" class="markdown-body wgp-prose" v-html="c.html"></div>
        </section>
      </article>

      <section v-if="locations.length" class="wgp-locations wgp-card">
        <h2 class="wgp-chapter-title">关键地点（{{ locations.length }} 处）</h2>
        <p class="wgp-hint">确认后按名称去重合并写入地点表。</p>
        <el-table :data="locations" size="small" border class="wgp-table">
          <el-table-column prop="name" label="名称" width="150" />
          <el-table-column prop="type" label="地形" width="120" />
          <el-table-column label="特征 · 风险 · 势力">
            <template #default="{ row }">
              <div v-for="(line, i) in introLines(row.intro)" :key="i" class="wgp-intro-line">{{ line }}</div>
            </template>
          </el-table-column>
        </el-table>
      </section>

      <!-- 原始产物只对排障有用，默认收起，不干扰阅读 -->
      <el-collapse v-if="dimensions.length" v-model="rawOpen" class="wgp-raw">
        <el-collapse-item name="raw" :title="`生成原始数据（${dimensions.length} 个维度，排障用）`">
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
 * worldgen 6 维产物预览的正文渲染体（跨功能复用）。
 *
 * <p>职责：把 WorldGenPreviewVO 渲染成一篇可通读的文档——元信息、分节目录、Markdown 正文、
 * 关键地点表、原始数据折叠。只读、不发请求、不持有业务状态；操作按钮由调用方放在自己的
 * 容器里，因此面板内联预览与只读弹窗能共用同一套排版。</p>
 *
 * <p>为什么正文按分节而不是按维度组织：分节就是确认落库后世界详情页展示的内容，用户在这里
 * 看到的样子应与落库后一致；6 个维度的原始 JSON 属于排障信息，默认收起。</p>
 */
import { computed, nextTick, reactive, ref } from 'vue'
import EmptyState from '@/shared/components/EmptyState.vue'
import { demoteHeadings, renderMarkdown } from '@/shared/markdown'

const props = defineProps({
  /** 6 维产物预览 VO（WorldGenPreviewVO：dimensions / sections / locations） */
  preview: { type: Object, default: null },
  /** 预览加载中（尚无数据时展示加载态） */
  loading: { type: Boolean, default: false }
})

/**
 * 正文分节：按落库语义排序，短字段（名称/题材/时代）归入页头元信息，不占正文章节。
 * 标签与 {@code WorldGenPersistService} 的分节组装口径一一对应。
 *
 * <p>{@code defaultOpen=false} 的分节默认收起：完整世界观是同一批内容的整篇复述，
 * 与前面分节重复度高，展开会把这页撑长一倍，因此改为按需展开。</p>
 */
const CHAPTERS = [
  { key: 'magicSystem', label: '规则体系' },
  { key: 'geography', label: '地理设定' },
  { key: 'factions', label: '势力阵营' },
  { key: 'culture', label: '文化风俗' },
  { key: 'history', label: '历史背景' },
  { key: 'freeText', label: '完整世界观', defaultOpen: false }
]

const rawOpen = ref([])

/** 默认收起的分节是否已展开（键 = 分节键） */
const opened = reactive({})

/** 正文锚点引用（分节键 → 元素） */
const sectionRefs = new Map()

function registerSection(key, el) {
  if (el) {
    sectionRefs.set(key, el)
  } else {
    sectionRefs.delete(key)
  }
}

/** 该分节当前是否展示（默认收起的章节未点开前不渲染正文） */
function isOpen(key) {
  const spec = CHAPTERS.find((c) => c.key === key)
  return spec?.defaultOpen !== false || opened[key] === true
}

function toggleChapter(key) {
  opened[key] = !isOpen(key)
}

/** 滚动到指定分节；目标若默认收起，先展开再定位 */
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

/** 有内容的分节（顺序固定；空分节不占版面） */
const chapters = computed(() => {
  const secs = props.preview?.sections || {}
  return CHAPTERS.filter(({ key }) => {
    const text = secs[key]
    return text != null && String(text).trim() !== ''
  }).map(({ key, label, defaultOpen }) => {
    const text = String(secs[key]).trim()
    return {
      key,
      label,
      defaultOpen,
      collapsible: defaultOpen === false,
      length: text.length,
      // 分节正文自带 # 标题，整体下沉一级后挂在章节标题之下，保持大纲正确
      html: renderMarkdown(demoteHeadings(text))
    }
  })
})

const locations = computed(() => props.preview?.locations || [])

const dimensions = computed(() => props.preview?.dimensions || [])

/** 地点简介按中文分号拆行，避免"特征·风险·势力"挤成一行 */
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

/* ===== 元信息 ===== */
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
  font-size: 1.05rem;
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
  font-size: 0.78rem;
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
  font-size: 0.75rem;
  color: var(--text-tertiary);
  line-height: 1.8;
}

/* ===== 分节目录 ===== */
.wgp-toc {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.wgp-toc-chip {
  padding: 3px 10px;
  font-size: 0.75rem;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: 999px;
  cursor: pointer;
  transition:
    color 0.15s,
    border-color 0.15s;
}
.wgp-toc-chip:hover {
  color: var(--accent-text);
  border-color: var(--accent-text);
}

/* ===== 正文 ===== */
/* 大块内容用自己的卡片样式：通用 tech-card 的悬停阴影与描边变化用在这类整页高度
   的区域上会显得整页都在闪，这里只要稳定的底色与边框。 */
.wgp-card {
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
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
  font-size: 0.75rem;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: 999px;
  cursor: pointer;
}
.wgp-toggle:hover {
  color: var(--accent-text);
  border-color: var(--accent-text);
}
.wgp-chapter-title {
  margin: 0 0 8px;
  font-size: 1rem;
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
  border-radius: 2px;
}

/* 正文排版：字号与行高向世界详情页看齐，减少同一份内容在两处的观感落差 */
.wgp-prose {
  font-size: 0.9rem;
  line-height: 1.8;
  color: var(--text-regular);
}
.wgp-prose :deep(p) {
  margin: 0 0 8px;
}
.wgp-prose :deep(h3) {
  font-size: 1rem;
  font-weight: 600;
  margin: 14px 0 6px;
  color: var(--text-primary);
}
.wgp-prose :deep(h4) {
  font-size: 0.9rem;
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
  font-size: 0.84rem;
}
.wgp-prose :deep(th),
.wgp-prose :deep(td) {
  padding: 5px 10px;
  vertical-align: top;
}
.wgp-prose :deep(blockquote) {
  margin: 8px 0;
}

/* ===== 地点 ===== */
.wgp-locations {
  padding: 14px 22px 18px;
}
.wgp-hint {
  margin: -2px 0 10px;
  font-size: 0.75rem;
  color: var(--text-tertiary);
}
.wgp-table {
  width: 100%;
}
.wgp-intro-line {
  line-height: 1.6;
  font-size: 0.8rem;
}

/* ===== 原始数据 ===== */
.wgp-raw {
  border-top: none;
}
.wgp-raw :deep(.el-collapse-item__header) {
  font-size: 0.82rem;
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
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--text-primary);
}
.wgp-raw-key {
  font-size: 0.72rem;
  color: var(--text-tertiary);
  font-family: 'JetBrains Mono', Consolas, monospace;
}
.wgp-raw-essence {
  font-size: 0.78rem;
  color: var(--text-secondary);
  margin: 2px 0 6px;
}
.wgp-raw-json {
  margin: 0;
  background: var(--bg-layer-3);
  border: 1px solid var(--border-l1);
  border-radius: 8px;
  padding: 10px 12px;
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  color: var(--text-regular);
  overflow-x: auto;
  max-height: 260px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
