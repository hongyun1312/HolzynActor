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
    <!-- 页头：标题 + 一句说明；主动作收到右上角（规范 §2 页面内标题区 + §4 内容容器） -->
    <PageHeader title="知识库" desc="知识文档与大事记">
      <template #actions>
        <el-button type="primary" @click="openCreate">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;新建文档
        </el-button>
        <el-button @click="openUpload">
          <el-icon><HIcon name="Upload" /></el-icon>&nbsp;上传 txt/md
        </el-button>
      </template>
    </PageHeader>
    <el-alert
      v-if="!vectorAvailable"
      class="vec-alert"
      type="warning"
      :closable="false"
      show-icon
      title="未配置 embedding 供应商：当前按文本关键词检索。在「设置 · API 配置」启用 embedding 后，可对文档「重新向量化」。"
    />

    <!-- 三 Tab：知识文档 / 检索预览 / 项目大事记 -->
    <PageTabs v-model="activeTab" class="kb-panel" @tab-change="onTabChange">
      <!-- ============ Tab 1 · 知识文档 ============ -->
      <el-tab-pane label="知识文档" name="docs">
        <div class="kb-toolbar">
          <!-- 文档数可达上百条（角色级 + 项目级 + 经历沉淀），筛 + 高亮是"我知道我要找哪份"的最短路径 -->
          <el-input v-model="docKeyword" clearable class="doc-filter" placeholder="筛选文档（标题或内容，支持多词）">
            <template #prefix
              ><el-icon><HIcon name="Search" /></el-icon
            ></template>
          </el-input>
          <span class="doc-count">{{ filteredDocs.length }} / {{ docs.length }} 篇</span>
        </div>
        <div v-loading="loading" class="kb-table">
          <el-table :data="filteredDocs" height="100%" empty-text="还没有知识文档，新建或上传 txt/md 开始建立知识库">
            <el-table-column label="标题" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <SpotlightPill :text="row.title" :keyword="docKeyword" />
              </template>
            </el-table-column>
            <!-- 摘要列：默认显示正文开头；输入筛选词后**以命中为中心**截取窗口，
                 这样"为什么这份文档被筛出来"在列表里直接可见（不用点开详情翻全文）。
                 单行截断靠 .doc-abstract 的 line-clamp，列宽不再被两行文本撑高。 -->
            <el-table-column label="摘要" min-width="260">
              <template #default="{ row }">
                <SpotlightPill class="doc-abstract" :text="row.content" :keyword="docKeyword" :max-length="96" />
              </template>
            </el-table-column>
            <el-table-column label="归属" width="112">
              <template #default="{ row }">
                <el-tag size="small" :type="row.characterId ? 'primary' : 'info'" effect="plain">
                  {{ row.characterId ? row.characterName || '角色级' : '项目级' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="字数" width="76" align="right">
              <template #default="{ row }">{{ (row.content || '').length }}</template>
            </el-table-column>
            <el-table-column label="向量化" width="132" show-overflow-tooltip>
              <template #default="{ row }">
                <!-- 四态 storeState（VECTORIZED/NOT_CONFIGURED/FAILED/EMPTY，后端向量库判定） -->
                <el-tag v-if="row.storeState === 'VECTORIZED'" size="small" type="success" effect="light">
                  {{ row.chunkCount }} 块
                </el-tag>
                <el-tag v-else-if="row.storeState === 'NOT_CONFIGURED'" size="small" type="info" effect="plain">
                  未配置
                </el-tag>
                <el-tag v-else-if="row.storeState === 'FAILED'" size="small" type="warning" effect="plain">
                  向量化失败
                </el-tag>
                <el-tag v-else-if="row.storeState === 'EMPTY'" size="small" type="info" effect="plain"> 空文档 </el-tag>
                <el-tag v-else size="small" type="info" effect="plain">未向量化</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="updatedAt" label="更新时间" width="172">
              <template #default="{ row }"
                ><span class="cell-time">{{ formatTime(row.updatedAt) }}</span></template
              >
            </el-table-column>
            <!-- 操作：主操作「查看」常驻，低频动作收进「⋯」（同一行不再挤三个链接三行高） -->
            <el-table-column label="操作" width="104" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openView(row)">查看</el-button>
                <el-dropdown trigger="click" class="row-more" @command="(c) => onDocCommand(c, row)">
                  <el-button link class="row-more-btn" title="更多操作">⋯</el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item command="reindex">重新向量化</el-dropdown-item>
                      <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- ============ Tab 2 · 检索预览 ============ -->
      <el-tab-pane label="检索预览" name="search">
        <div class="search-panel">
          <div class="search-row">
            <el-input
              v-model="searchQuery"
              placeholder="输入要检索的内容（将注入对话的知识片段）"
              @keyup.enter="doSearch"
            />
            <el-select v-model="searchCharacterId" clearable placeholder="角色级过滤" style="width: 160px">
              <el-option v-for="ch in characters" :key="ch.id" :label="ch.name" :value="ch.id" />
            </el-select>
            <el-button type="primary" :loading="searching" @click="doSearch">
              <el-icon><HIcon name="Search" /></el-icon>&nbsp;检索
            </el-button>
          </div>
          <div v-if="searchMode" class="search-mode-tag">
            <el-tag size="small" :type="searchMode === 'vector' ? 'success' : 'warning'">
              {{ searchMode === 'vector' ? '向量检索' : '文本关键词降级' }}
            </el-tag>
          </div>
          <div v-if="searched && searchHits.length === 0" class="search-empty">无命中结果</div>
          <div class="hit-scroll">
            <div v-for="(h, i) in searchHits" :key="i" class="hit-card tech-card">
              <div class="hit-head">
                <span class="hit-title">【{{ h.title }}】</span>
                <el-tag size="small" type="info" effect="plain">相关度 {{ (h.score * 100).toFixed(1) }}</el-tag>
              </div>
              <!-- 命中片段高亮：不亮的话用户得通读整段才知道"为什么这条相关" -->
              <SpotlightPill class="hit-text" :text="h.text" :keyword="searchQuery" :max-length="260" />
            </div>
          </div>
        </div>
      </el-tab-pane>

      <!-- ============ Tab 3 · 项目大事记（项目级长期记忆集中展示） ============ -->
      <el-tab-pane label="项目大事记" name="memory">
        <div class="mem-list" v-loading="memLoading">
          <div v-if="projectMemories.length === 0" class="mem-empty">暂无项目级记忆</div>
          <div v-for="m in projectMemories" :key="m.id" class="mem-item">
            <div class="mem-head">
              <el-tag size="small" :type="m.subtype === 'summary' ? 'primary' : 'info'" effect="plain">
                {{ m.subtype === 'summary' ? '摘要' : '事实' }}
              </el-tag>
              <el-tag
                size="small"
                :type="m.importance >= 4 ? 'danger' : m.importance >= 3 ? 'warning' : 'info'"
                effect="light"
              >
                重要度 {{ m.importance }}
              </el-tag>
              <span class="mem-time">{{ (m.createdAt || '').slice(0, 16).replace('T', ' ') }}</span>
              <el-button
                class="mem-del"
                size="small"
                text
                type="danger"
                @click="doDeleteProjectMemory(m)"
                title="删除该记忆"
              >
                <el-icon><HIcon name="Delete" /></el-icon>
              </el-button>
            </div>
            <div class="mem-content">{{ m.content }}</div>
          </div>
        </div>
      </el-tab-pane>
    </PageTabs>

    <!-- 新建/编辑文档对话框 -->
    <el-dialog
      v-model="docDialog"
      :title="form.id ? '编辑文档' : '新建知识文档'"
      width="640px"
      :close-on-click-modal="false"
    >
      <el-form ref="docFormRef" :model="form" :rules="docRules" label-width="90px">
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" maxlength="100" />
        </el-form-item>
        <el-form-item label="归属角色">
          <el-select
            v-model="form.characterId"
            clearable
            placeholder="不选 = 项目级（所有角色可检索）"
            style="width: 100%"
          >
            <el-option v-for="ch in characters" :key="ch.id" :label="`${ch.name}（角色级）`" :value="ch.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="内容" prop="content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="10"
            placeholder="粘贴知识内容（世界设定、事件记录、角色资料等），保存时自动分块向量化"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="docDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveDoc">保存</el-button>
      </template>
    </el-dialog>

    <!-- 查看文档对话框 -->
    <el-dialog v-model="viewDialog" :title="viewDoc?.title" width="720px">
      <div class="doc-meta">
        <el-tag size="small" :type="viewDoc?.characterId ? 'primary' : 'info'" effect="plain">
          {{ viewDoc?.characterId ? viewDoc.characterName || '角色级' : '项目级' }}
        </el-tag>
        <!-- 四态 storeState 查看对话框展示 -->
        <el-tag v-if="viewDoc?.storeState === 'VECTORIZED'" size="small" type="success" effect="light"
          >{{ viewDoc.chunkCount }} 块</el-tag
        >
        <el-tag v-else-if="viewDoc?.storeState === 'NOT_CONFIGURED'" size="small" type="info" effect="plain"
          >未配置</el-tag
        >
        <el-tag v-else-if="viewDoc?.storeState === 'FAILED'" size="small" type="warning" effect="plain"
          >向量化失败</el-tag
        >
        <el-tag v-else-if="viewDoc?.storeState === 'EMPTY'" size="small" type="info" effect="plain">空文档</el-tag>
        <el-tag v-else size="small" type="info" effect="plain">未向量化</el-tag>
      </div>
      <pre class="doc-content"><SpotlightPill :text="viewDoc?.content || ''" :keyword="docKeyword" /></pre>
    </el-dialog>

    <!-- 上传文件对话框 -->
    <el-dialog v-model="uploadDialog" title="上传知识文档（txt / md）" width="520px">
      <el-form label-width="90px">
        <el-form-item label="归属角色">
          <el-select v-model="uploadCharacterId" clearable placeholder="不选 = 项目级" style="width: 100%">
            <el-option v-for="ch in characters" :key="ch.id" :label="`${ch.name}（角色级）`" :value="ch.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="选择文件">
          <el-upload
            drag
            :auto-upload="false"
            :limit="1"
            accept=".txt,.md,.markdown"
            :on-change="onFileChange"
            :on-remove="() => (uploadFile = null)"
          >
            <el-icon class="el-icon--upload"><HIcon name="UploadFilled" /></el-icon>
            <div class="el-upload__text">拖拽文件到此处，或 <em>点击选择</em></div>
            <template #tip
              ><div class="el-upload__tip">
                仅支持 txt / md / markdown 文本文件（≤5MB），文件名作为文档标题
              </div></template
            >
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialog = false">取消</el-button>
        <el-button type="primary" :loading="uploading" :disabled="!uploadFile" @click="doUpload">上传并入库</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * 知识库页。
 * <p>职责：以三个 Tab 组织知识库全部能力——
 * ① 知识文档：文档列表（归属/字数/向量化状态/更新时间/操作）+ 新建/上传；
 * ② 检索预览：检索输入 + 角色级过滤 + RAG 命中片段（向量/文本降级标记）；
 * ③ 项目大事记：项目级长期记忆集中展示（与世界详情页项目级记忆同源）。</p>
 * <p>数据来源：/api/worlds/{id}/knowledge-docs、memories 系列接口。</p>
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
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
const projectId = Number(route.params.id)

// ===== Tab 状态 =====
const activeTab = ref('docs')

// ===== 列表 =====
const docs = ref([])
const loading = ref(false)
/** 文档列表筛选关键词（标题或内容命中；与高亮同一口径，避免"筛出来了但一个都不亮"） */
const docKeyword = ref('')
/** 筛选后的文档列表 */
const filteredDocs = computed(() => {
  const kw = docKeyword.value.trim()
  if (!kw) return docs.value
  return docs.value.filter((d) => matchesKeywords(`${d.title || ''}\n${d.content || ''}`, kw))
})
const characters = ref([])
const vectorAvailable = ref(false)

// ===== 新建/编辑 =====
const docDialog = ref(false)
const saving = ref(false)
const docFormRef = ref(null)
const form = reactive({ id: null, title: '', content: '', characterId: null })
const docRules = {
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入内容', trigger: 'blur' }]
}

// ===== 查看 =====
const viewDialog = ref(false)
const viewDoc = ref(null)

// ===== 上传 =====
const uploadDialog = ref(false)
const uploading = ref(false)
const uploadFile = ref(null)
const uploadCharacterId = ref(null)

// ===== 检索 =====
const searchQuery = ref('')
const searchCharacterId = ref(null)
const searching = ref(false)
const searched = ref(false)
const searchHits = ref([])
const searchMode = ref('')

// ===== 项目大事记 =====
const memLoading = ref(false)
const projectMemories = ref([])

onMounted(async () => {
  await Promise.all([loadDocs(), loadCharacters(), loadVectorAvailable()])
})

/** 加载文档列表 */
async function loadDocs() {
  loading.value = true
  try {
    docs.value = await fetchKnowledgeDocs(projectId)
  } catch (e) {
    ElMessage.error(e.message || '加载知识库失败')
  } finally {
    loading.value = false
  }
}

/** 加载项目角色（归属选择/过滤用） */
async function loadCharacters() {
  try {
    characters.value = await fetchCharacters(projectId)
  } catch (_) {
    characters.value = []
  }
}

/** 探测是否配置了可用的向量模型（新结构看 models 角色，旧结构回退 embeddingEnabled/embeddingModel） */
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

/** 进入大事记 Tab 并加载项目级记忆（角色为空） */
async function loadProjectMemories() {
  memLoading.value = true
  try {
    const page = await fetchMemories(projectId, { page: 1, size: 100 })
    projectMemories.value = (page.list || []).filter((m) => !m.characterId)
  } catch (e) {
    ElMessage.error(e.message || '加载大事记失败')
    projectMemories.value = []
  } finally {
    memLoading.value = false
  }
}

/**
 * Tab 切换回调：切到「项目大事记」Tab 时重新拉取项目级记忆。
 * <p>背景：项目级记忆由对话抽取/世界模拟异步生成，若仅在页面挂载时加载一次，
 * 后续新增的大记事不会自动出现。切 Tab 时重新拉取保证所见即最新。</p>
 *
 * @param name 切换到的 Tab 名称（docs/search/memory）
 */
function onTabChange(name) {
  if (name === 'memory') loadProjectMemories()
}

/** 删除项目级记忆（软删） */
async function doDeleteProjectMemory(m) {
  try {
    await ElMessageBox.confirm(`确认删除该条记忆？删除后不再注入所有角色对话。`, '删除确认', { type: 'warning' })
    await deleteMemory(m.id)
    ElMessage.success('已删除')
    projectMemories.value = projectMemories.value.filter((x) => x.id !== m.id)
  } catch (_) {
    /* 用户取消 */
  }
}

/** 打开新建对话框 */
function openCreate() {
  Object.assign(form, { id: null, title: '', content: '', characterId: null })
  docDialog.value = true
}

/** 保存（新建/编辑） */
async function saveDoc() {
  await docFormRef.value.validate()
  saving.value = true
  try {
    if (form.id) {
      await updateKnowledgeDoc(form.id, { title: form.title, content: form.content, characterId: form.characterId })
      ElMessage.success('已更新（正文变化已重新向量化）')
    } else {
      await createKnowledgeDoc(projectId, { title: form.title, content: form.content, characterId: form.characterId })
      ElMessage.success('已保存并向量化')
    }
    docDialog.value = false
    await loadDocs()
    await loadVectorAvailable()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

/** 打开查看对话框 */
function openView(row) {
  viewDoc.value = row
  viewDialog.value = true
}

/**
 * 行内「⋯」菜单分发：把低频动作（重新向量化 / 删除）从行内常驻链接收进菜单，
 * 让「查看」成为唯一常驻动作——同一行三个链接会把行高撑到两行（实测）。
 *
 * @param {string} command reindex | delete
 * @param {object} row 文档行
 */
function onDocCommand(command, row) {
  if (command === 'reindex') doReindex(row)
  else if (command === 'delete') doDelete(row)
}

/** 重新向量化 */
async function doReindex(row) {
  try {
    await reindexKnowledgeDoc(row.id)
    ElMessage.success('已重新向量化')
    await loadDocs()
  } catch (e) {
    ElMessage.error(e.message || '重新向量化失败')
  }
}

/** 删除文档 */
async function doDelete(row) {
  try {
    await ElMessageBox.confirm(`确认删除知识文档「${row.title}」？`, '删除确认', { type: 'warning' })
  } catch (_) {
    return
  }
  try {
    await deleteKnowledgeDoc(row.id)
    ElMessage.success('已删除')
    await loadDocs()
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  }
}

/** 打开上传对话框 */
function openUpload() {
  uploadFile.value = null
  uploadCharacterId.value = null
  uploadDialog.value = true
}

/** 选择文件回调 */
function onFileChange(file) {
  uploadFile.value = file.raw
}

/** 上传并入库 */
async function doUpload() {
  if (!uploadFile.value) return
  uploading.value = true
  try {
    const doc = await uploadKnowledgeDoc(projectId, uploadFile.value, uploadCharacterId.value || undefined)
    ElMessage.success(`已上传「${doc.title}」并向量化`)
    uploadDialog.value = false
    await loadDocs()
    await loadVectorAvailable()
  } catch (e) {
    ElMessage.error(e.message || '上传失败')
  } finally {
    uploading.value = false
  }
}

/** 执行检索 */
async function doSearch() {
  if (!searchQuery.value.trim()) {
    ElMessage.warning('请输入检索内容')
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
    ElMessage.error(e.message || '检索失败')
  } finally {
    searching.value = false
  }
}

/** 时间格式化 */
function formatTime(t) {
  if (!t) return ''
  return String(t).replace('T', ' ').slice(0, 19)
}
</script>

<style scoped>
/* 整页骨架：标题 → 提示 → 面板（吃掉剩余高度），页面本身不滚动（规范 §4 + 上一轮「容器铺到底边」的要求）。
   内容器（表格 / 命中片段 / 大事记）各自在面板内滚动，翻到哪页都不改变外壳高度。 */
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

/* 页内主导航面板：卡片化 + 整高；标签栏固定，内容区自己滚 */
.kb-panel {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 16px 12px;
  background: var(--surface-content, var(--bg-layer-1));
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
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

/* 文档 Tab：一行工具（筛选 + 计数），其余交给表格 */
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
  font-size: 0.78rem;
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
/* 摘要单行截断：旧实现让它换行到两行，行高被撑到 ~95px，一屏只看得到 5 行 */
.doc-abstract {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 0.78rem;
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
/* 时间戳单行：16 字符在窄列里会折成两行，把行高从 56 顶到 68（实测） */
.cell-time {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

/* 检索 Tab */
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
  border-radius: var(--radius-sm, 8px);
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
  font-size: 0.9rem;
}
.hit-text {
  font-size: 0.84rem;
  color: var(--text-secondary);
  line-height: 1.6;
}

/* 文档查看对话框 */
.doc-meta {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}
.doc-content {
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 0.9rem;
  line-height: 1.7;
  max-height: 60vh;
  overflow-y: auto;
  background: var(--bg-layer-2);
  padding: 14px;
  border-radius: 8px;
}

/* 大事记 Tab */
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
  border-radius: var(--radius-sm, 8px);
  padding: 10px 12px;
  background: var(--bg-layer-2);
}
.mem-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.mem-time {
  font-size: 0.72rem;
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}
.mem-del {
  margin-left: auto;
  opacity: 0;
  transition: opacity 0.15s;
}
.mem-item:hover .mem-del {
  opacity: 1;
}
.mem-content {
  font-size: 0.86rem;
  color: var(--text-primary);
  margin-top: 8px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

/* 窄屏：表格改为页面内滚动（面板不再强行整高），工具条允许折行 */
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
