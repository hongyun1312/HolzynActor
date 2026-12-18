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
    <!-- Shared page header; the settings dialog header carries it when embedded -->
    <PageHeader
      v-if="!embedded"
      :title="t('promptSettings.header.title')"
      :desc="projectId ? t('promptSettings.header.descProject') : t('promptSettings.header.descGlobal')"
    />
    <!-- Project or user scope note; the dialog explains the scope when embedded -->
    <el-alert
      v-if="!embedded && projectId"
      type="success"
      :closable="false"
      show-icon
      :title="t('promptSettings.alerts.projectTitle')"
      :description="t('promptSettings.alerts.projectDesc')"
    />
    <el-alert
      v-else-if="!embedded"
      type="success"
      :closable="false"
      show-icon
      :title="t('promptSettings.alerts.userTitle')"
      :description="t('promptSettings.alerts.userDesc')"
    />

    <div class="set-card">
      <!-- Category tabs group templates by the feature they belong to -->
      <div class="tpl-tabs" role="tablist" :aria-label="t('promptSettings.table.tabsAria')">
        <button
          v-for="c in categories"
          :key="c.key"
          class="tpl-tab"
          :class="{ active: activeCategory === c.key }"
          role="tab"
          :aria-selected="activeCategory === c.key"
          @click="activeCategory = c.key"
        >
          {{ c.label }}<span v-if="c.count" class="tpl-tab-count">{{ c.count }}</span>
        </button>
      </div>

      <el-table :data="filteredTemplates" border size="small" style="width: 100%" :key="activeCategory">
        <el-table-column prop="categoryLabel" :label="t('promptSettings.table.category')" width="110">
          <template #default="{ row }">
            <span class="tpl-cat">{{ row.categoryLabel }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" :label="t('promptSettings.table.name')" min-width="130" />
        <el-table-column prop="code" :label="t('promptSettings.table.code')" min-width="150" />
        <el-table-column prop="version" :label="t('promptSettings.table.version')" width="70" />
        <el-table-column :label="t('promptSettings.table.source')" width="150">
          <template #default="{ row }">
            <el-tag v-if="row.projectScope" size="small" type="success" effect="plain">{{ t('promptSettings.table.sourceProject') }}</el-tag>
            <el-tag v-else-if="row.isOverride" size="small" type="warning" effect="plain">{{ t('promptSettings.table.sourceUser') }}</el-tag>
            <el-tag v-else size="small" type="info" effect="plain">{{ t('promptSettings.table.sourceBuiltin') }}</el-tag>
            <el-tag v-if="row.legacyChinese" size="small" type="danger" effect="plain" class="legacy-tag"
              >{{ t('promptSettings.table.legacy') }}</el-tag
            >
          </template>
        </el-table-column>
        <el-table-column :label="t('promptSettings.table.actions')" width="190">
          <template #default="{ row }">
            <el-button size="small" type="primary" text @click="openTemplateEdit(row)">{{ t('promptSettings.table.edit') }}</el-button>
            <el-button
              v-if="row.isOverride || row.projectScope"
              size="small"
              type="danger"
              text
              @click="doResetTemplate(row)"
            >
              {{ row.legacyChinese ? t('promptSettings.table.resetLegacy') : t('promptSettings.table.reset') }}
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="set-tip">{{ t('promptSettings.table.empty') }}</div>
        </template>
      </el-table>
    </div>

    <!-- Template edit dialog; appended to body so the settings dialog does not clip it -->
    <el-dialog
      v-model="tplDialog.visible"
      :title="t('promptSettings.dialog.title')"
      width="900px"
      align-center
      append-to-body
      class="h-dialog settings-dialog"
      :close-on-click-modal="false"
    >
      <el-form label-width="70px">
        <el-form-item :label="t('promptSettings.dialog.name')">
          <el-input v-model="tplDialog.name" maxlength="100" />
        </el-form-item>
        <el-form-item :label="t('promptSettings.dialog.content')">
          <el-input
            v-model="tplDialog.template"
            type="textarea"
            :rows="14"
            :placeholder="t('promptSettings.dialog.contentPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('promptSettings.dialog.systemMessage')">
          <el-input
            v-model="tplDialog.systemMessage"
            type="textarea"
            :rows="2"
            :placeholder="t('promptSettings.dialog.systemPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('promptSettings.dialog.placeholders')">
          <div class="tpl-placeholders">
            <el-tag v-for="p in placeholders" :key="p" size="small" effect="plain" class="ph-tag">{{ p }}</el-tag>
          </div>
          <div class="set-tip" v-if="projectId">
            {{ t('promptSettings.dialog.saveProjectHint') }}
          </div>
          <div class="set-tip" v-else>
            {{ t('promptSettings.dialog.saveUserHint') }}
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="tplDialog.visible = false">{{ t('promptSettings.dialog.cancel') }}</el-button>
        <el-button type="primary" :loading="tplDialog.loading" @click="saveTemplate">{{ t('promptSettings.dialog.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Prompt template settings shared by project and global scopes. Templates are grouped into
 * category tabs and can be edited, saved as overrides and reset one level. Data comes from
 * /api/prompt-templates and /api/prompt-templates/categories.
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchPromptTemplates,
  fetchPromptTemplateCategories,
  savePromptTemplate,
  resetPromptTemplate
} from '@/shared/api'
import PageHeader from '@/shared/layout/PageHeader.vue'

const route = useRoute()
const { t } = useI18n()
// Project id inside a project; null in global settings, which means user-level overrides.
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))

// Hide the scope note when the component is embedded in the settings dialog.
defineProps({ embedded: { type: Boolean, default: false } })

const templates = ref([])
/** Ordered categories from the backend: {key, label, count}. */
const categories = ref([])
/** Active category tab; null means all. */
const activeCategory = ref(null)
const tplDialog = reactive({ visible: false, loading: false, code: '', name: '', template: '', systemMessage: '' })

/** Templates in the active category; null means all. */
const filteredTemplates = computed(() =>
  activeCategory.value == null
    ? templates.value
    : templates.value.filter((t) => (t.category || 'other') === activeCategory.value)
)

/**
 * Legacy Chinese override detection. Built-in templates are English, so a large run of CJK text in
 * an override only comes from an old saved template; 20 characters avoids flagging stray quotes.
 */
const CJK_CHAR = /[\u3400-\u4dbf\u4e00-\u9fff]/g
const LEGACY_CJK_THRESHOLD = 20

function isLegacyChinese(t) {
  // Built-in rows are maintained in code and never count as legacy.
  if (!(t.isOverride || t.projectScope)) return false
  const text = `${t.template || ''}\n${t.systemMessage || ''}`
  const hits = text.match(CJK_CHAR)
  return hits != null && hits.length >= LEGACY_CJK_THRESHOLD
}

/** Placeholders aligned with PromptTemplateService. */
const placeholders = [
  '{{world_setting}}',
  '{{character_input}}',
  '{{recent_dialog}}',
  '{{character_card}}',
  '{{personality}}',
  '{{values}}',
  '{{quirks}}',
  '{{goals}}',
  '{{wounds}}',
  '{{crowd_snapshot}}',
  '{{environment_summary}}',
  '{{memory}}',
  '{{knowledge}}'
]

/** Load templates and categories for the active scope. */
async function loadTemplates() {
  try {
    const rows = await fetchPromptTemplates(projectId.value)
    // Compute once here; templates can be tens of thousands of characters and tabs switch often.
    templates.value = (rows || []).map((t) => ({ ...t, legacyChinese: isLegacyChinese(t) }))
  } catch (e) {
    ElMessage.error(e.message || t('promptSettings.messages.loadFailed'))
  }
  try {
    const cats = await fetchPromptTemplateCategories(projectId.value)
    categories.value = (cats || []).filter((c) => c.count > 0)
  } catch (_) {
    // When the categories request fails, aggregate from template rows by categoryLabel.
    const seen = new Map()
    for (const tpl of templates.value) {
      const key = tpl.category || 'other'
      if (!seen.has(key)) {
        seen.set(key, { key, label: tpl.categoryLabel || t('promptSettings.table.other'), count: 0 })
      }
      seen.get(key).count++
    }
    categories.value = [...seen.values()]
  }
  // Select the first populated category instead of showing one long list.
  if (activeCategory.value == null && categories.value.length) {
    activeCategory.value = categories.value[0].key
  }
}

/** Open the template editor. */
function openTemplateEdit(row) {
  tplDialog.code = row.code
  tplDialog.name = row.name
  tplDialog.template = row.template
  tplDialog.systemMessage = row.systemMessage || ''
  tplDialog.visible = true
}

/** Save the template as an override at the current scope. */
async function saveTemplate() {
  if (!tplDialog.template || !tplDialog.template.trim()) {
    return ElMessage.warning(t('promptSettings.messages.contentRequired'))
  }
  tplDialog.loading = true
  try {
    await savePromptTemplate(
      tplDialog.code,
      {
        name: tplDialog.name,
        template: tplDialog.template,
        systemMessage: tplDialog.systemMessage || undefined
      },
      projectId.value
    )
    ElMessage.success(
      projectId.value ? t('promptSettings.messages.savedProject') : t('promptSettings.messages.savedUser')
    )
    tplDialog.visible = false
    await loadTemplates()
  } catch (e) {
    ElMessage.error(e.message || t('promptSettings.messages.saveFailed'))
  } finally {
    tplDialog.loading = false
  }
}

/**
 * Reset removes the override at this scope and falls back one level. A legacy button promises
 * English built-in, but the fallback can still be a Chinese override, so the box states the
 * actual target.
 */
async function doResetTemplate(row) {
  const scope = row.projectScope
    ? t('promptSettings.messages.scopeProject')
    : t('promptSettings.messages.scopeUser')
  const message = row.legacyChinese
    ? t('promptSettings.messages.resetLegacyMessage', { name: row.name, scope })
    : t('promptSettings.messages.resetMessage', { name: row.name, scope })
  try {
    await ElMessageBox.confirm(message, t('promptSettings.messages.resetTitle'), { type: 'warning' })
    await resetPromptTemplate(row.code, projectId.value)
    ElMessage.success(
      row.legacyChinese ? t('promptSettings.messages.resetLegacyDone') : t('promptSettings.messages.resetDone')
    )
    await loadTemplates()
  } catch (_) {
    /* Cancelled or failed */
  }
}

onMounted(loadTemplates)
</script>

<style scoped>
/* Cards, descriptions and tips follow the shared settings page classes. */
.tpl-placeholders {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 8px;
}
.ph-tag {
  margin: 0;
  font-family: var(--font-mono, monospace);
}

/* Horizontal category tabs */
.tpl-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding-bottom: 12px;
  margin-bottom: 4px;
  border-bottom: 1px solid var(--border-l1);
}
.tpl-tab {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 12px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  font-size: var(--fs-body);
  cursor: pointer;
  transition:
    color var(--duration-hover) var(--ease-standard),
    background var(--duration-hover) var(--ease-standard),
    border-color var(--duration-hover) var(--ease-standard);
}
.tpl-tab:hover {
  color: var(--text-primary);
  border-color: var(--border-l2);
}
.tpl-tab.active {
  color: var(--accent-text, var(--accent));
  background: var(--accent-soft);
  border-color: var(--accent-border, var(--accent));
  font-weight: 600;
}
.tpl-tab-count {
  min-width: 16px;
  height: 16px;
  padding: 0 5px;
  border-radius: var(--radius-pill);
  background: var(--bg-layer-3);
  color: var(--text-tertiary);
  font-size: var(--fs-meta);
  line-height: 16px;
  text-align: center;
}
.tpl-tab.active .tpl-tab-count {
  background: var(--accent);
  color: #fff;
}
.tpl-cat {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
/* The second source tag sits on its own row so a 150px column does not squeeze it. */
.legacy-tag {
  margin: 3px 0 0;
}
</style>
