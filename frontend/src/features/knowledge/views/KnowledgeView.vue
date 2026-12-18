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
  <div class="knowledge-view">
    <!-- Page header with title and description; primary actions sit on the right. -->
    <PageHeader :title="t('knowledge.header.title')" :desc="t('knowledge.header.desc')">
      <template #actions>
        <el-button type="primary" @click="openCreate">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('knowledge.header.newDoc') }}
        </el-button>
        <el-button @click="openUpload">
          <el-icon><HIcon name="Upload" /></el-icon>&nbsp;{{ t('knowledge.header.upload') }}
        </el-button>
      </template>
    </PageHeader>
    <el-alert
      v-if="!vectorAvailable"
      class="vec-alert"
      type="warning"
      :closable="false"
      show-icon
      :title="t('knowledge.header.embeddingAlert')"
    />

    <!-- Three tabs: knowledge documents, retrieval preview and project milestones. -->
    <PageTabs v-model="activeTab" class="kb-panel" @tab-change="onTabChange">
      <!-- Documents tab -->
      <el-tab-pane :label="t('knowledge.tabs.docs')" name="docs">
        <div class="kb-toolbar">
          <!-- Filter and highlight: the shortest path when a project has hundreds of documents. -->
          <el-input v-model="docKeyword" clearable class="doc-filter" :placeholder="t('knowledge.docs.filterPlaceholder')">
            <template #prefix
              ><el-icon><HIcon name="Search" /></el-icon
            ></template>
          </el-input>
          <span class="doc-count">{{ t('knowledge.docs.count', { shown: filteredDocs.length, total: docs.length }) }}</span>
        </div>
        <div v-loading="loading" class="kb-table">
          <el-table :data="filteredDocs" height="100%" :empty-text="t('knowledge.docs.empty')">
            <el-table-column :label="t('knowledge.docs.columns.title')" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <SpotlightPill :text="row.title" :keyword="docKeyword" />
              </template>
            </el-table-column>
            <!-- Summary column: the window centres on the first hit so matches are visible inline. -->
            <el-table-column :label="t('knowledge.docs.columns.summary')" min-width="260">
              <template #default="{ row }">
                <SpotlightPill class="doc-abstract" :text="row.content" :keyword="docKeyword" :max-length="96" />
              </template>
            </el-table-column>
            <el-table-column :label="t('knowledge.docs.columns.owner')" width="112">
              <template #default="{ row }">
                <el-tag size="small" :type="row.characterId ? 'primary' : 'info'" effect="plain">
                  {{ ownerLabel(row) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('knowledge.docs.columns.length')" width="76" align="right">
              <template #default="{ row }">{{ (row.content || '').length }}</template>
            </el-table-column>
            <el-table-column :label="t('knowledge.docs.columns.vector')" width="132" show-overflow-tooltip>
              <template #default="{ row }">
                <!-- Four store states reported by the backend vector store. -->
                <el-tag
                  size="small"
                  :type="vectorTag(row)"
                  :effect="row.storeState === 'VECTORIZED' ? 'light' : 'plain'"
                >
                  {{ vectorLabel(row) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="updatedAt" :label="t('knowledge.docs.columns.updated')" width="172">
              <template #default="{ row }"
                ><span class="cell-time">{{ formatTime(row.updatedAt) }}</span></template
              >
            </el-table-column>
            <!-- View stays visible; low-frequency actions go into the overflow menu. -->
            <el-table-column :label="t('knowledge.docs.columns.actions')" width="104" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openView(row)">{{ t('knowledge.docs.view') }}</el-button>
                <el-dropdown trigger="click" class="row-more" @command="(c) => onDocCommand(c, row)">
                  <el-button link class="row-more-btn" :title="t('knowledge.docs.more')">⋯</el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item command="reindex">{{ t('knowledge.docs.reindex') }}</el-dropdown-item>
                      <el-dropdown-item command="delete" divided>{{ t('knowledge.docs.delete') }}</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- Retrieval preview tab -->
      <el-tab-pane :label="t('knowledge.tabs.search')" name="search">
        <div class="search-panel">
          <div class="search-row">
            <el-input
              v-model="searchQuery"
              :placeholder="t('knowledge.search.placeholder')"
              @keyup.enter="doSearch"
            />
            <el-select v-model="searchCharacterId" clearable :placeholder="t('knowledge.search.characterFilter')" style="width: 160px">
              <el-option v-for="ch in characters" :key="ch.id" :label="ch.name" :value="ch.id" />
            </el-select>
            <el-button type="primary" :loading="searching" @click="doSearch">
              <el-icon><HIcon name="Search" /></el-icon>&nbsp;{{ t('knowledge.search.submit') }}
            </el-button>
          </div>
          <div v-if="searchMode" class="search-mode-tag">
            <el-tag size="small" :type="searchMode === 'vector' ? 'success' : 'warning'">
              {{ searchMode === 'vector' ? t('knowledge.search.modeVector') : t('knowledge.search.modeText') }}
            </el-tag>
          </div>
          <div v-if="searched && searchHits.length === 0" class="search-empty">{{ t('knowledge.search.empty') }}</div>
          <div class="hit-scroll">
            <div v-for="(h, i) in searchHits" :key="i" class="hit-card tech-card">
              <div class="hit-head">
                <span class="hit-title">{{ t('knowledge.search.hitTitle', { title: h.title }) }}</span>
                <el-tag size="small" type="info" effect="plain">{{
                  t('knowledge.search.relevance', { score: (h.score * 100).toFixed(1) })
                }}</el-tag>
              </div>
              <!-- Highlight hits so the reason a snippet matched is visible without reading it all. -->
              <SpotlightPill class="hit-text" :text="h.text" :keyword="searchQuery" :max-length="260" />
            </div>
          </div>
        </div>
      </el-tab-pane>

      <!-- Project milestones: project-level long-term memory -->
      <el-tab-pane :label="t('knowledge.tabs.memory')" name="memory">
        <div class="mem-list" v-loading="memLoading">
          <div v-if="projectMemories.length === 0" class="mem-empty">{{ t('knowledge.memory.empty') }}</div>
          <div v-for="m in projectMemories" :key="m.id" class="mem-item">
            <div class="mem-head">
              <el-tag size="small" :type="m.subtype === 'summary' ? 'primary' : 'info'" effect="plain">
                {{ m.subtype === 'summary' ? t('knowledge.memory.summary') : t('knowledge.memory.fact') }}
              </el-tag>
              <el-tag
                size="small"
                :type="m.importance >= 4 ? 'danger' : m.importance >= 3 ? 'warning' : 'info'"
                effect="light"
              >
                {{ t('knowledge.memory.importance', { value: m.importance }) }}
              </el-tag>
              <span class="mem-time">{{ (m.createdAt || '').slice(0, 16).replace('T', ' ') }}</span>
              <el-button
                class="mem-del"
                size="small"
                text
                type="danger"
                @click="doDeleteProjectMemory(m)"
                :title="t('knowledge.memory.deleteTitle')"
              >
                <el-icon><HIcon name="Delete" /></el-icon>
              </el-button>
            </div>
            <div class="mem-content">{{ m.content }}</div>
          </div>
        </div>
      </el-tab-pane>
    </PageTabs>

    <!-- Create or edit document dialog -->
    <el-dialog
      v-model="docDialog"
      :title="form.id ? t('knowledge.dialog.editTitle') : t('knowledge.dialog.createTitle')"
      width="640px"
      :close-on-click-modal="false"
    >
      <el-form ref="docFormRef" :model="form" :rules="docRules" label-width="90px">
        <el-form-item :label="t('knowledge.dialog.title')" prop="title">
          <el-input v-model="form.title" maxlength="100" />
        </el-form-item>
        <el-form-item :label="t('knowledge.dialog.owner')">
          <el-select
            v-model="form.characterId"
            clearable
            :placeholder="t('knowledge.dialog.ownerPlaceholder')"
            style="width: 100%"
          >
            <el-option v-for="ch in characters" :key="ch.id" :label="ownerOptionLabel(ch)" :value="ch.id" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('knowledge.dialog.content')" prop="content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="10"
            :placeholder="t('knowledge.dialog.contentPlaceholder')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="docDialog = false">{{ t('knowledge.dialog.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveDoc">{{ t('knowledge.dialog.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- View document dialog -->
    <el-dialog v-model="viewDialog" :title="viewDoc?.title" width="720px">
      <div class="doc-meta">
        <el-tag size="small" :type="viewDoc?.characterId ? 'primary' : 'info'" effect="plain">
          {{ ownerLabel(viewDoc) }}
        </el-tag>
        <el-tag
          v-if="viewDoc"
          size="small"
          :type="vectorTag(viewDoc)"
          :effect="viewDoc.storeState === 'VECTORIZED' ? 'light' : 'plain'"
          >{{ vectorLabel(viewDoc) }}</el-tag
        >
      </div>
      <pre class="doc-content"><SpotlightPill :text="viewDoc?.content || ''" :keyword="docKeyword" /></pre>
    </el-dialog>

    <!-- Upload dialog -->
    <el-dialog v-model="uploadDialog" :title="t('knowledge.upload.title')" width="520px">
      <el-form label-width="90px">
        <el-form-item :label="t('knowledge.upload.owner')">
          <el-select v-model="uploadCharacterId" clearable :placeholder="t('knowledge.upload.ownerPlaceholder')" style="width: 100%">
            <el-option v-for="ch in characters" :key="ch.id" :label="ownerOptionLabel(ch)" :value="ch.id" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('knowledge.upload.file')">
          <el-upload
            drag
            :auto-upload="false"
            :limit="1"
            accept=".txt,.md,.markdown"
            :on-change="onFileChange"
            :on-remove="() => (uploadFile = null)"
          >
            <el-icon class="el-icon--upload"><HIcon name="UploadFilled" /></el-icon>
            <div class="el-upload__text">{{ t('knowledge.upload.dropText') }}<em>{{ t('knowledge.upload.dropAction') }}</em></div>
            <template #tip
              ><div class="el-upload__tip">
                {{ t('knowledge.upload.tip') }}
              </div></template
            >
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialog = false">{{ t('knowledge.upload.cancel') }}</el-button>
        <el-button type="primary" :loading="uploading" :disabled="!uploadFile" @click="doUpload">{{
          t('knowledge.upload.submit')
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Knowledge base page.
 *
 * Three tabs: documents (list, create, upload), retrieval preview (query, character filter,
 * RAG hits) and project milestones (shared with the world detail page). Data comes from
 * /api/worlds/{id}/knowledge-docs and the memories endpoints.
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchKnowledgeDocs,
  createKnowledgeDoc,
  updateKnowledgeDoc,
  deleteKnowledgeDoc,
  reindexKnowledgeDoc,
  uploadKnowledgeDoc,
  searchKnowledgeDoc,
  fetchCharacters,
  fetchModelApis,
  fetchMemories,
  deleteMemory
} from '@/shared/api'
import PageHeader from '@/shared/layout/PageHeader.vue'
import PageTabs from '@/shared/layout/PageTabs.vue'
import SpotlightPill from '@/shared/components/SpotlightPill.vue'
import { matchesKeywords } from '@/shared/components/spotlight'

const route = useRoute()
const { t } = useI18n()
const projectId = Number(route.params.id)

// Tab state
const activeTab = ref('docs')

// Document list
const docs = ref([])
const loading = ref(false)
/** Filter keywords shared with the highlight logic so every match is highlighted. */
const docKeyword = ref('')
/** Documents after applying the filter. */
const filteredDocs = computed(() => {
  const kw = docKeyword.value.trim()
  if (!kw) return docs.value
  return docs.value.filter((d) => matchesKeywords(`${d.title || ''}\n${d.content || ''}`, kw))
})
const characters = ref([])
const vectorAvailable = ref(false)

// Create and edit dialog
const docDialog = ref(false)
const saving = ref(false)
const docFormRef = ref(null)
const form = reactive({ id: null, title: '', content: '', characterId: null })
const docRules = computed(() => ({
  title: [{ required: true, message: t('knowledge.validation.titleRequired'), trigger: 'blur' }],
  content: [{ required: true, message: t('knowledge.validation.contentRequired'), trigger: 'blur' }]
}))

// View dialog
const viewDialog = ref(false)
const viewDoc = ref(null)

// Upload dialog
const uploadDialog = ref(false)
const uploading = ref(false)
const uploadFile = ref(null)
const uploadCharacterId = ref(null)

// Retrieval
const searchQuery = ref('')
const searchCharacterId = ref(null)
const searching = ref(false)
const searched = ref(false)
const searchHits = ref([])
const searchMode = ref('')

// Project milestones
const memLoading = ref(false)
const projectMemories = ref([])

onMounted(async () => {
  await Promise.all([loadDocs(), loadCharacters(), loadVectorAvailable()])
})

/** Load the document list. */
async function loadDocs() {
  loading.value = true
  try {
    docs.value = await fetchKnowledgeDocs(projectId)
  } catch (e) {
    ElMessage.error(e.message || t('knowledge.messages.loadDocsFailed'))
  } finally {
    loading.value = false
  }
}

/** Load project characters for owner selection and filtering. */
async function loadCharacters() {
  try {
    characters.value = await fetchCharacters(projectId)
  } catch (_) {
    characters.value = []
  }
}

/** Detect an available embedding model; falls back to the legacy flags for old payloads. */
async function loadVectorAvailable() {
  try {
    const apis = await fetchModelApis(projectId)
    vectorAvailable.value = apis.some((a) => {
      if (Array.isArray(a.models)) {
        return a.models.some((m) => m.role === 'embedding' && m.enabled !== 0)
      }
      return a.embeddingEnabled === 1 && !!a.embeddingModel
    })
  } catch (_) {
    vectorAvailable.value = false
  }
}

/** Load project-level memories, which have no character id. */
async function loadProjectMemories() {
  memLoading.value = true
  try {
    const page = await fetchMemories(projectId, { page: 1, size: 100 })
    projectMemories.value = (page.list || []).filter((m) => !m.characterId)
  } catch (e) {
    ElMessage.error(e.message || t('knowledge.messages.loadMemoriesFailed'))
    projectMemories.value = []
  } finally {
    memLoading.value = false
  }
}

/**
 * Refresh project-level memories when entering their tab: they are generated asynchronously, so
 * a single load on mount would miss newer entries.
 */
function onTabChange(name) {
  if (name === 'memory') loadProjectMemories()
}

/** Soft-delete a project-level memory. */
async function doDeleteProjectMemory(m) {
  try {
    await ElMessageBox.confirm(t('knowledge.memory.deleteConfirm'), t('knowledge.memory.deleteBoxTitle'), {
      type: 'warning'
    })
    await deleteMemory(m.id)
    ElMessage.success(t('knowledge.memory.deleted'))
    projectMemories.value = projectMemories.value.filter((x) => x.id !== m.id)
  } catch (_) {
    /* Cancelled by the user */
  }
}

/** Open the create dialog. */
function openCreate() {
  Object.assign(form, { id: null, title: '', content: '', characterId: null })
  docDialog.value = true
}

/** Save a new or edited document. */
async function saveDoc() {
  await docFormRef.value.validate()
  saving.value = true
  try {
    if (form.id) {
      await updateKnowledgeDoc(form.id, { title: form.title, content: form.content, characterId: form.characterId })
      ElMessage.success(t('knowledge.messages.updatedAndVectorized'))
    } else {
      await createKnowledgeDoc(projectId, { title: form.title, content: form.content, characterId: form.characterId })
      ElMessage.success(t('knowledge.messages.savedAndVectorized'))
    }
    docDialog.value = false
    await loadDocs()
    await loadVectorAvailable()
  } catch (e) {
    ElMessage.error(e.message || t('knowledge.messages.saveFailed'))
  } finally {
    saving.value = false
  }
}

/** Open the view dialog. */
function openView(row) {
  viewDoc.value = row
  viewDialog.value = true
}

/** Route the overflow menu to the low-frequency actions. */
function onDocCommand(command, row) {
  if (command === 'reindex') doReindex(row)
  else if (command === 'delete') doDelete(row)
}

/** Re-vectorize a document. */
async function doReindex(row) {
  try {
    await reindexKnowledgeDoc(row.id)
    ElMessage.success(t('knowledge.messages.reindexed'))
    await loadDocs()
  } catch (e) {
    ElMessage.error(e.message || t('knowledge.messages.reindexFailed'))
  }
}

/** Delete a document. */
async function doDelete(row) {
  try {
    await ElMessageBox.confirm(t('knowledge.messages.deleteConfirm', { title: row.title }), t('knowledge.messages.deleteBoxTitle'), {
      type: 'warning'
    })
  } catch (_) {
    return
  }
  try {
    await deleteKnowledgeDoc(row.id)
    ElMessage.success(t('knowledge.messages.deleted'))
    await loadDocs()
  } catch (e) {
    ElMessage.error(e.message || t('knowledge.messages.deleteFailed'))
  }
}

/** Open the upload dialog. */
function openUpload() {
  uploadFile.value = null
  uploadCharacterId.value = null
  uploadDialog.value = true
}

/** File selection callback. */
function onFileChange(file) {
  uploadFile.value = file.raw
}

/** Upload the file and store the document. */
async function doUpload() {
  if (!uploadFile.value) return
  uploading.value = true
  try {
    const doc = await uploadKnowledgeDoc(projectId, uploadFile.value, uploadCharacterId.value || undefined)
    ElMessage.success(t('knowledge.messages.uploaded', { title: doc.title }))
    uploadDialog.value = false
    await loadDocs()
    await loadVectorAvailable()
  } catch (e) {
    ElMessage.error(e.message || t('knowledge.messages.uploadFailed'))
  } finally {
    uploading.value = false
  }
}

/** Run the retrieval preview. */
async function doSearch() {
  if (!searchQuery.value.trim()) {
    ElMessage.warning(t('knowledge.messages.searchRequired'))
    return
  }
  searching.value = true
  try {
    const hits = await searchKnowledgeDoc(projectId, {
      query: searchQuery.value,
      characterId: searchCharacterId.value || undefined,
      topK: 5
    })
    searchHits.value = hits
    searched.value = true
    searchMode.value = vectorAvailable.value ? 'vector' : 'text'
  } catch (e) {
    ElMessage.error(e.message || t('knowledge.messages.searchFailed'))
  } finally {
    searching.value = false
  }
}

function ownerLabel(doc) {
  if (!doc?.characterId) return t('knowledge.docs.ownerProject')
  return doc.characterName || t('knowledge.docs.ownerCharacter')
}

function ownerOptionLabel(character) {
  return t('knowledge.dialog.ownerOption', { name: character.name })
}

function vectorLabel(doc) {
  if (doc?.storeState === 'VECTORIZED') return t('knowledge.docs.chunks', { count: doc.chunkCount })
  if (doc?.storeState === 'NOT_CONFIGURED') return t('knowledge.docs.notConfigured')
  if (doc?.storeState === 'FAILED') return t('knowledge.docs.vectorFailed')
  if (doc?.storeState === 'EMPTY') return t('knowledge.docs.emptyDoc')
  return t('knowledge.docs.notVectorized')
}

function vectorTag(doc) {
  if (doc?.storeState === 'VECTORIZED') return 'success'
  if (doc?.storeState === 'FAILED') return 'warning'
  return 'info'
}

/** Date display helper. */
function formatTime(t) {
  if (!t) return ''
  return String(t).replace('T', ' ').slice(0, 19)
}
</script>

<style scoped>
/* Page skeleton: header, alert and a panel that fills the remaining height; the page itself does
   not scroll, and tables, hits and milestones scroll inside their own containers. */
.knowledge-view {
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  margin: 0 auto;
  height: 100%;
  min-height: 0;
}
.knowledge-view :deep(.page-header) {
  margin-bottom: 0;
  flex: none;
}
.vec-alert {
  flex: none;
  margin: 0;
}

/* In-page navigation panel: a card that fills the height, fixed tab bar and scrolling content. */
.kb-panel {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 16px 12px;
  background: var(--surface-content, var(--bg-layer-1));
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
}
.kb-panel :deep(> .el-tabs__header) {
  margin-bottom: var(--space-2, 8px);
  flex: none;
}
.kb-panel :deep(> .el-tabs__content) {
  flex: 1 1 auto;
  min-height: 0;
}
.kb-panel :deep(.el-tab-pane) {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
}

/* Documents tab: one toolbar row with the filter and count, then the table. */
.kb-toolbar {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  flex: none;
}
.doc-filter {
  width: 320px;
}
.doc-count {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}
.kb-table {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.kb-table :deep(.el-table) {
  flex: 1 1 auto;
  min-height: 0;
}
/* One-line summary truncation keeps row heights compact. */
.doc-abstract {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.5;
}
.row-more {
  margin-left: 2px;
  vertical-align: middle;
}
.row-more-btn {
  padding: 0 4px;
  font-weight: 700;
  letter-spacing: 1px;
}
/* Keep timestamps on one line inside the narrow column. */
.cell-time {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

/* Retrieval tab */
.search-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  flex: 1 1 auto;
  min-height: 0;
}
.search-row {
  display: flex;
  gap: var(--space-2, 8px);
  flex: none;
}
.search-mode-tag {
  flex: none;
}
.search-empty {
  color: var(--text-secondary);
  text-align: center;
  padding: 24px 0;
}
.hit-scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  padding-right: 4px;
}
.hit-card {
  padding: 12px 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-l1);
}
.hit-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.hit-title {
  font-weight: 600;
  font-size: var(--fs-subtitle);
}
.hit-text {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.6;
}

/* Document view dialog */
.doc-meta {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}
.doc-content {
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: var(--fs-subtitle);
  line-height: 1.7;
  max-height: 60vh;
  overflow-y: auto;
  background: var(--bg-layer-2);
  padding: 14px;
  border-radius: var(--radius-sm);
}

/* Milestones tab */
.mem-list {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  padding-right: 4px;
}
.mem-empty {
  color: var(--text-secondary);
  text-align: center;
  padding: 24px 0;
}
.mem-item {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 10px 12px;
  background: var(--bg-layer-2);
}
.mem-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.mem-time {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}
.mem-del {
  margin-left: auto;
  opacity: 0;
  transition: opacity var(--duration-hover) var(--ease-standard);
}
.mem-item:hover .mem-del {
  opacity: 1;
}
.mem-content {
  font-size: var(--fs-body);
  color: var(--text-primary);
  margin-top: 8px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

/* Narrow screens: the table scrolls with the page and toolbars wrap. */
@media (max-width: 900px) {
  .knowledge-view {
    height: auto;
  }
  .kb-panel {
    padding: 8px 12px 12px;
  }
  .kb-panel :deep(.el-tab-pane) {
    height: auto;
  }
  .kb-table {
    min-height: 320px;
  }
  .kb-toolbar {
    flex-wrap: wrap;
  }
  .doc-filter {
    width: 100%;
  }
  .search-row {
    flex-wrap: wrap;
  }
}
</style>
