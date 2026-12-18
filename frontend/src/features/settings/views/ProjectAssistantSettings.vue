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
  <div class="settings-stack">
    <!-- One header per page, drawn by the sub page rather than by the parent shell -->
    <PageHeader :title="t('settings.assistant.title')" :desc="t('settings.assistant.desc')" />

    <!-- Assistant overview -->
    <div class="set-card">
      <div class="set-card-title">{{ t('settings.assistant.introTitle') }}</div>
      <div class="set-card-desc">
        <b>{{ t('settings.assistant.introRoleLabel') }}</b>{{ t('settings.assistant.introRole') }} <br /><b>{{
          t('settings.assistant.introEntryLabel')
        }}</b
        >{{ t('settings.assistant.introEntry', { shortcut: 'Ctrl+Shift+A', esc: 'Esc' }) }} <br /><b>{{
          t('settings.assistant.introAbilityLabel')
        }}</b
        >{{ t('settings.assistant.introAbility') }} <br /><b>{{ t('settings.assistant.introModeLabel') }}</b
        >{{ t('settings.assistant.introMode') }}
      </div>
    </div>

    <!-- docs index -->
    <div class="set-card">
      <div class="set-card-title">{{ t('settings.assistant.docsTitle') }}</div>
      <div class="set-card-desc">{{ t('settings.assistant.docsDesc') }}</div>
      <div v-if="indexStatus" class="as-index-grid">
        <span class="as-index-item">
          <b>{{ indexStatus.enabled ? t('settings.assistant.enabled') : t('settings.assistant.disabled') }}</b>
        </span>
        <span class="as-index-item">{{
          t('settings.assistant.docCount', { count: indexStatus.docCount ?? '—' })
        }}</span>
        <span class="as-index-item">{{
          t('settings.assistant.chunkCount', { count: indexStatus.chunkCount ?? '—' })
        }}</span>
        <span class="as-index-item">{{
          t('settings.assistant.vectorChunks', { count: indexStatus.vectorStoreChunks ?? '—' })
        }}</span>
      </div>
      <div v-if="indexStatus && indexStatus.lastError" class="as-index-error">
        {{ t('settings.assistant.lastError', { message: indexStatus.lastError }) }}
      </div>
      <el-button type="primary" plain :loading="rebuilding" @click="rebuildIndex">
        {{ rebuilding ? t('settings.assistant.rebuilding') : t('settings.assistant.rebuild') }}
      </el-button>
    </div>

    <!-- Tool list -->
    <div class="set-card">
      <div class="set-card-title">{{ t('settings.assistant.toolsTitle') }}</div>
      <div class="set-card-desc">{{ t('settings.assistant.toolsDesc') }}</div>
      <div class="as-tools">
        <span v-for="tool in tools" :key="tool.name" class="as-tool-chip" :title="tool.description">{{
          tool.name
        }}</span>
        <span v-if="!tools.length" class="set-card-desc">{{ t('settings.assistant.toolsLoading') }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Assistant settings page, shared by project and global mode.
 *
 * It explains what the assistant can do, shows the docs index status with a rebuild action, and lists the
 * conversation tools as read only chips.
 */
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import PageHeader from '@/shared/layout/PageHeader.vue'
import { getAssistantDocsIndexStatus, rebuildAssistantDocsIndex, listAssistantTools } from '@/shared/api/assistant'

const { t } = useI18n()
const route = useRoute()
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))

const indexStatus = ref(null)
const tools = ref([])
const rebuilding = ref(false)

onMounted(async () => {
  try {
    indexStatus.value = await getAssistantDocsIndexStatus()
  } catch (_) {
    indexStatus.value = null
  }
  try {
    tools.value = (await listAssistantTools()) || []
  } catch (_) {
    tools.value = []
  }
})

async function rebuildIndex() {
  rebuilding.value = true
  try {
    indexStatus.value = await rebuildAssistantDocsIndex(projectId.value || 1)
  } finally {
    rebuilding.value = false
  }
}
</script>

<style scoped>
/* Card, title and description follow the global settings page rules (.settings-stack, .set-card and friends),
   so only the index counters and the tool chips are specific to this page; colours come from tokens */
.set-card-desc code {
  background: var(--bg-layer-3);
  padding: 1px 6px;
  border-radius: var(--radius-xs);
  font-size: var(--fs-body-sm);
  color: var(--accent-text);
}
.as-index-grid {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3, 12px);
  margin: var(--space-3, 12px) 0;
}
.as-index-item {
  font-size: var(--fs-body);
  padding: 4px 12px;
  border-radius: var(--radius-sm);
  background: var(--bg-layer-2);
  color: var(--text-regular);
}
.as-index-error {
  color: var(--state-error, #e5484d);
  font-size: var(--fs-body);
  margin-bottom: var(--space-2, 8px);
}
.as-tools {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: var(--space-2, 8px);
}
.as-tool-chip {
  font-size: var(--fs-body);
  font-family: ui-monospace, monospace;
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-l2);
  color: var(--text-regular);
  background: var(--bg-layer-1);
}
</style>
