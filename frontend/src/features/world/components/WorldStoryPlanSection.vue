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

  WorldStoryPlanSection: macro story plan display with version switching and collapsible
  engine, style and atmosphere panels. The parent owns plans, selection and panels.
-->
<template>
  <div class="world-card tech-card">
    <div class="wc-title-row">
      <span class="wc-title">{{ t('worldDetail.story.title') }}</span>
      <el-tag v-if="plans.length" size="small" type="info" effect="plain">{{ t('worldDetail.story.versionCount', { count: plans.length }) }}</el-tag>
      <span class="story-tip"
        >{{ t('worldDetail.story.desc') }}</span
      >
    </div>
    <div v-loading="loading" class="story-body">
      <EmptyState
        v-if="plans.length === 0"
        size="page"
        icon="ic_public_albums"
        :title="t('worldDetail.story.emptyTitle')"
        :desc="t('worldDetail.story.emptyDesc')"
        :points="points"
        :primary-text="t('worldDetail.story.generate')"
        @primary="emit('generate')"
      />
      <template v-else>
        <div class="story-versions">
          <el-radio-group :model-value="versionIndex" size="small" @update:model-value="onVersionChange">
            <el-radio-button v-for="(p, i) in plans" :key="p.id" :value="i">
              v{{ p.version }}<template v-if="i === 0">{{ t('worldDetail.story.latest') }}</template>
            </el-radio-button>
          </el-radio-group>
          <span class="story-version-time">{{ (currentPlan?.createdAt || '').slice(0, 16).replace('T', ' ') }}</span>
        </div>
        <el-collapse :model-value="openPanels" class="story-collapse" @update:model-value="onOpenChange">
          <el-collapse-item name="engine" :title="t('worldDetail.story.engineTitle')">
            <div class="story-md" v-html="mdToHtml(currentPlan?.storyPlanMd || '')"></div>
          </el-collapse-item>
          <el-collapse-item name="style" :title="t('worldDetail.story.styleTitle')">
            <div class="story-md" v-html="mdToHtml(currentPlan?.styleProfileMd || t('worldDetail.story.styleEmpty'))"></div>
          </el-collapse-item>
          <el-collapse-item name="atmosphere" :title="t('worldDetail.story.atmosphereTitle')">
            <div class="story-atm">{{ currentPlan?.atmosphereSegment || t('worldDetail.story.atmosphereEmpty') }}</div>
          </el-collapse-item>
        </el-collapse>
      </template>
    </div>
  </div>
</template>

<script setup>
/**
 * Story plan display. The parent owns the version chain, selected version and open
 * panels, so reloads can reset them.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import EmptyState from '@/shared/components/EmptyState.vue'

const { t } = useI18n()
const points = computed(() => [
  t('worldDetail.story.point1'),
  t('worldDetail.story.point2'),
  t('worldDetail.story.point3')
])

const props = defineProps({
  /** Story plan versions, newest first. */
  plans: { type: Array, default: () => [] },
  /** Whether versions are loading. */
  loading: { type: Boolean, default: false },
  /** Selected version index. */
  versionIndex: { type: Number, default: 0 },
  /** Names of expanded panels. */
  openPanels: { type: Array, default: () => ['engine', 'style'] }
})

const emit = defineEmits(['update:versionIndex', 'update:openPanels', 'generate'])

/** Selected story plan version. */
const currentPlan = computed(() => props.plans[props.versionIndex] || null)

function onVersionChange(v) {
  emit('update:versionIndex', v)
}
function onOpenChange(v) {
  emit('update:openPanels', v)
}

/** Minimal Markdown rendering for headings, quotes, lists, bold and paragraphs. */
function mdToHtml(md) {
  if (!md) return ''
  const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  const lines = esc(md).split('\n')
  let html = ''
  let listOpen = false
  for (const raw of lines) {
    const line = raw.trimEnd()
    if (/^#{1,3} /.test(line)) {
      if (listOpen) {
        html += '</ul>'
        listOpen = false
      }
      const level = line.match(/^(#+) /)[1].length
      html += `<h${Math.min(level, 3)}>${line.replace(/^#+ /, '')}</h${Math.min(level, 3)}>`
    } else if (/^> /.test(line)) {
      if (listOpen) {
        html += '</ul>'
        listOpen = false
      }
      html += `<blockquote>${line.replace(/^> /, '')}</blockquote>`
    } else if (/^- /.test(line)) {
      if (!listOpen) {
        html += '<ul>'
        listOpen = true
      }
      html += `<li>${line.replace(/^- /, '')}</li>`
    } else if (/^\d+\. /.test(line)) {
      if (!listOpen) {
        html += '<ol>'
        listOpen = true
      }
      html += `<li>${line.replace(/^\d+\. /, '')}</li>`
    } else if (line.trim() === '') {
      if (listOpen) {
        html += '</ul>'
        listOpen = false
      }
    } else {
      if (listOpen) {
        html += '</ul>'
        listOpen = false
      }
      html += `<p>${line.replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')}</p>`
    }
  }
  if (listOpen) html += '</ul>'
  return html
}
</script>

<style scoped>
/* Match the parent card padding and title row because scoped styles do not cross components. */
.world-card {
  padding: 20px 24px;
}
.wc-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}
.wc-title {
  font-weight: 700;
  color: var(--text-primary);
}
/* Story plan section */
.story-tip {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  margin-left: 8px;
}
.story-body {
  min-height: 120px;
}
.story-versions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}
.story-version-time {
  font-size: var(--fs-body);
  color: var(--text-secondary);
}
.story-collapse {
  border: none;
}
.story-collapse :deep(.el-collapse-item__header) {
  font-weight: 600;
}
.story-md {
  line-height: 1.7;
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
}
.story-md :deep(h1) {
  font-size: var(--fs-title);
  margin: 8px 0;
}
.story-md :deep(h2) {
  font-size: var(--fs-subtitle);
  margin: 8px 0;
}
.story-md :deep(h3) {
  font-size: var(--fs-subtitle);
  margin: 6px 0;
}
.story-md :deep(blockquote) {
  border-left: 3px solid var(--el-color-primary);
  margin: 6px 0;
  padding: 2px 10px;
  color: var(--text-secondary);
}
.story-md :deep(ul),
.story-md :deep(ol) {
  padding-left: 20px;
  margin: 4px 0;
}
.story-md :deep(p) {
  margin: 6px 0;
}
.story-atm {
  line-height: 1.7;
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
  white-space: pre-wrap;
}
</style>
