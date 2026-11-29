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

  WorldStoryPlanSection：故事宏观规划展示区（features/world/components）。
  纯提取自 WorldDetailView 的「故事规划」标签页：版本切换 + 三层力学/风格档案/世界氛围折叠面板。
  数据（plans/loading）、选中版本、折叠项全部由父级传入，切换以事件回传；生成入口也上报父级。
-->
<template>
  <div class="world-card tech-card">
    <div class="wc-title-row">
      <span class="wc-title">故事宏观规划（导演视角档案）</span>
      <el-tag v-if="plans.length" size="small" type="info" effect="plain">{{ plans.length }} 个版本</el-tag>
      <span class="story-tip"
        >世界叙事力学与风格档案——只定义「力的性质与规律」，不定义具体事件；角色不感知此档案（零
        OOC）。其「世界氛围」已注入环境描述 / 宏观叙事 / 世界事件。</span
      >
    </div>
    <div v-loading="loading" class="story-body">
      <EmptyState
        v-if="plans.length === 0"
        size="page"
        icon="ic_public_albums"
        title="还没有故事宏观规划"
        desc="它定义世界叙事「力的性质与规律」（世界氛围、冲突倾向），不定义具体事件——角色不感知，因此不会造成 OOC。"
        :points="['按世界观 + 现有角色自动生成', '只影响世界氛围与事件倾向', '可保留多个版本对比']"
        primary-text="生成故事规划"
        @primary="emit('generate')"
      />
      <template v-else>
        <div class="story-versions">
          <el-radio-group :model-value="versionIndex" size="small" @update:model-value="onVersionChange">
            <el-radio-button v-for="(p, i) in plans" :key="p.id" :value="i">
              v{{ p.version }}<template v-if="i === 0">（最新）</template>
            </el-radio-button>
          </el-radio-group>
          <span class="story-version-time">{{ (currentPlan?.createdAt || '').slice(0, 16).replace('T', ' ') }}</span>
        </div>
        <el-collapse :model-value="openPanels" class="story-collapse" @update:model-value="onOpenChange">
          <el-collapse-item name="engine" title="故事引擎（三层力学）">
            <div class="story-md" v-html="mdToHtml(currentPlan?.storyPlanMd || '')"></div>
          </el-collapse-item>
          <el-collapse-item name="style" title="风格档案（世界风格宪法）">
            <div class="story-md" v-html="mdToHtml(currentPlan?.styleProfileMd || '（风格档案未生成）')"></div>
          </el-collapse-item>
          <el-collapse-item name="atmosphere" title="世界氛围片段（已注入运行）">
            <div class="story-atm">{{ currentPlan?.atmosphereSegment || '（无氛围片段）' }}</div>
          </el-collapse-item>
        </el-collapse>
      </template>
    </div>
  </div>
</template>

<script setup>
/**
 * 故事规划展示区（story-plan 工作流 _06 产物）。
 * <p>props：plans（版本链，索引 0 = 最新）、loading（版本链加载中）、versionIndex（当前选中版本）、
 * openPanels（展开的折叠项，默认 engine+style）。
 * emits：update:versionIndex / update:openPanels（父级持有状态，保证重新加载版本链时能复位）、generate（空态主 CTA）。</p>
 */
import { computed } from 'vue'
import EmptyState from '@/shared/components/EmptyState.vue'

const props = defineProps({
  /** 故事规划版本链（索引 0 = 最新版本） */
  plans: { type: Array, default: () => [] },
  /** 版本链加载中（v-loading） */
  loading: { type: Boolean, default: false },
  /** 当前选中的版本索引 */
  versionIndex: { type: Number, default: 0 },
  /** 展开的折叠项 name 列表 */
  openPanels: { type: Array, default: () => ['engine', 'style'] }
})

const emit = defineEmits(['update:versionIndex', 'update:openPanels', 'generate'])

/** 当前选中的故事规划版本（默认最新=索引 0） */
const currentPlan = computed(() => props.plans[props.versionIndex] || null)

function onVersionChange(v) {
  emit('update:versionIndex', v)
}
function onOpenChange(v) {
  emit('update:openPanels', v)
}

/** Markdown 极简渲染（标题/引用/列表/粗体/段落 → HTML，防注入转义） */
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
/* 与父视图同值（scoped 样式不跨组件继承）：卡片内边距 + 标题行 */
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
/* story-plan 工作流（_06）：故事规划展示区 */
.story-tip {
  font-size: 0.8rem;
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
  font-size: 0.8rem;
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
  font-size: 0.9rem;
  color: var(--text-primary);
}
.story-md :deep(h1) {
  font-size: 1.1rem;
  margin: 8px 0;
}
.story-md :deep(h2) {
  font-size: 1rem;
  margin: 8px 0;
}
.story-md :deep(h3) {
  font-size: 0.95rem;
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
  font-size: 0.9rem;
  color: var(--text-primary);
  white-space: pre-wrap;
}
</style>
