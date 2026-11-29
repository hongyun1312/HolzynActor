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
  <div class="world-detail-view">
    <!-- 头部：名称 + 修改 + 版本标签 + worldgen 来源标记 -->
    <WorldHeaderBar
      :world="world"
      :char-gen-starting="charGenStarting"
      :story-gen-starting="storyGenStarting"
      @preview-worldgen="openWorldgenPreview"
      @generate-character="startCharacterGen"
      @generate-story="startStoryGen"
      @edit="router.push(`/world/${projectId}/world/edit`)"
    />

    <!-- 世界初始化状态横幅：没初始化完就在最显眼的位置给入口（用户不必自己找「初始化」在哪） -->
    <WorldInitBanner
      :init-status="initStatus"
      @refresh="loadInitStatus"
      @go-init="router.push(`/world/${projectId}/init`)"
    />

    <!-- 世界观全文区（只读，无输入框） -->
    <!-- 加载失败与「真的没有世界观」必须分开表达：以前把异常也渲染成空态，用户会以为 AI 生成的世界观丢了 -->
    <div v-if="loadError" class="empty-card tech-card">
      <EmptyState
        size="page"
        tone="warn"
        icon="ic_public_ring"
        title="世界观读取失败"
        :desc="loadError"
        primary-text="重新加载"
        @primary="loadAll"
      />
    </div>
    <div v-else-if="!world" class="empty-card tech-card">
      <EmptyState
        size="page"
        icon="ic_public_file"
        title="这个项目还没有世界观设定"
        desc="先写一段世界观，或者让 AI 依题材生成。"
        primary-text="创建世界观"
        @primary="router.push(`/world/${projectId}/world/edit`)"
      />
    </div>
    <div v-else class="world-body">
      <!-- 左侧导航分块查看：各部分不再平铺，避免页面过长 -->
      <PageTabs v-model="activeSection" position="left">
        <el-tab-pane label="基本信息" name="basic">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">名称</div>
              <div class="wc-value">{{ world.name }}</div>
            </div>
            <el-divider />
            <div class="wc-grid">
              <div class="wc-cell">
                <div class="wc-label">世界类别</div>
                <div
                  class="wc-md-value markdown-body"
                  v-html="renderMarkdown(world.genre || '未选择（请到「修改」里从固定八类中选一类）')"
                ></div>
              </div>
              <div class="wc-cell">
                <div class="wc-label">时代背景</div>
                <div class="wc-md-value markdown-body" v-html="renderMarkdown(world.era || '—')"></div>
              </div>
            </div>
            <el-divider />
            <div class="wc-section">
              <div class="wc-label">
                世界程度 <span class="wc-tone-chip">{{ toneLabel }}</span>
              </div>
              <div class="wc-text wc-tone-desc">{{ toneDesc }}</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane label="地理设定" name="geography">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">地理设定</div>
              <div v-if="world.geography" class="wc-md markdown-body" v-html="renderMarkdown(world.geography)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <!-- 地点详情：世界观地点表（地理设定下，AI 提取 + 修改增删改查） -->
        <el-tab-pane label="地点详情" name="locations">
          <WorldLocationsSection :project-id="projectId" />
        </el-tab-pane>

        <el-tab-pane label="势力阵营" name="factions">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">势力阵营</div>
              <div v-if="world.factions" class="wc-md markdown-body" v-html="renderMarkdown(world.factions)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane label="规则体系" name="magic">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">规则体系</div>
              <div
                v-if="world.magicSystem"
                class="wc-md markdown-body"
                v-html="renderMarkdown(world.magicSystem)"
              ></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane label="文化风俗" name="culture">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">文化风俗</div>
              <div v-if="world.culture" class="wc-md markdown-body" v-html="renderMarkdown(world.culture)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane label="历史背景" name="history">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">历史背景</div>
              <div v-if="world.history" class="wc-md markdown-body" v-html="renderMarkdown(world.history)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane label="完整世界观" name="freeText">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">自由文本（完整世界观）</div>
              <div v-if="world.freeText" class="wc-md markdown-body" v-html="renderMarkdown(world.freeText)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane label="项目大事记" name="memories">
          <div class="world-card tech-card">
            <div class="wc-title-row">
              <span class="wc-title">项目级记忆（世界大事记）</span>
              <el-tag size="small" type="info" effect="plain">{{ projectMemories.length }} 条</el-tag>
            </div>
            <div class="mem-hint">由对话抽取 + 世界模拟自动生成，所有角色知晓。此区与「知识库 · 项目大事记」同源。</div>
            <div v-loading="memLoading" class="mem-list">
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
                    @click="doDeleteMemory(m)"
                    title="删除该记忆"
                  >
                    <el-icon><HIcon name="Delete" /></el-icon>
                  </el-button>
                </div>
                <div class="mem-content">{{ m.content }}</div>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- story-plan 工作流：故事规划展示区（三层力学引擎 + 风格档案 + 历史版本切换） -->
        <el-tab-pane label="故事规划" name="storyPlan">
          <WorldStoryPlanSection
            :plans="storyPlans"
            :loading="storyLoading"
            :version-index="storyVersionIdx"
            :open-panels="storyOpen"
            @update:version-index="storyVersionIdx = $event"
            @update:open-panels="storyOpen = $event"
            @generate="startStoryGen"
          />
        </el-tab-pane>
      </PageTabs>
    </div>

    <!-- worldgen 生成产物只读预览 -->
    <WorldgenPreviewDialog v-model="wgDialog" :loading="wgLoading" :preview="wgPreview" />

    <!-- character 工作流「生成角色」任务进度弹窗（轮询任务状态 + 完成/失败提示） -->
    <WorldgenTaskDialog
      v-model="charGenDialog"
      title="角色生成任务"
      :loading="charGenStarting"
      :task="charGenTask"
      :nodes="charGenNodes"
      failure-title="角色生成失败"
      failure-fallback="任务失败，详见服务端日志"
      success-title="角色已生成并落库"
      success-desc="核心角色已按世界观自动生成并写入角色列表（骨架/信念/深层/声线已作为建档锚定）。如需补齐角色档案、关系拓扑与世界时钟，请运行「世界初始化」。"
      done-text="去世界初始化"
      @done="goWorldInit"
    />

    <!-- story-plan 工作流：「生成故事规划」任务进度弹窗（轮询任务状态 + 完成/失败提示） -->
    <WorldgenTaskDialog
      v-model="storyGenDialog"
      title="故事规划生成任务"
      :loading="storyGenStarting"
      :task="storyGenTask"
      :nodes="storyGenNodes"
      failure-title="故事规划生成失败"
      failure-fallback="任务失败，可在任务控制台重试/跳过节点后续跑"
      success-title="故事规划已生成并落库"
      success-desc="故事引擎（三层力学）+ 风格档案 + 世界氛围片段已写入档案（导演视角，角色不感知）。世界氛围将自动注入环境描述 / 宏观叙事 / 世界事件。"
      done-text="查看故事规划"
      @done="goStoryPlanTab"
    />
  </div>
</template>

<script setup>
/**
 * 世界详情页（视图装配层）。
 * <p>职责：完整呈现项目世界观设定（只读全文渲染，不使用输入框）+ 项目级记忆（世界大事记）；
 * 头部提供「修改」入口（跳专属修改页 /world/edit）。保存为覆盖更新（后端不产生历史版本记录），
 * 版本标签 v{version} 仅展示当前版本号；世界观版本化存取留待后续阶段。</p>
 * <p>数据来源：/api/worlds/{id}/world-setting、memories。</p>
 * <p>拆分后：取数与页面状态在 composables/useWorldDetail.js，工作流任务轮询在 composables/useWorldgenTask.js；
 * 本文件只做装配与事件接线，子组件一律 props 进、emit 出。</p>
 */
import { onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
// V2.0 批次二：空态统一走 EmptyState
import EmptyState from '@/shared/components/EmptyState.vue'
import PageTabs from '@/shared/layout/PageTabs.vue'
// 世界观设定文本 Markdown 渲染（MarkdownIt，配合全局 .markdown-body 排版）
import { renderMarkdown } from '@/shared/markdown'
import WorldHeaderBar from '../components/WorldHeaderBar.vue'
import WorldInitBanner from '../components/WorldInitBanner.vue'
import WorldLocationsSection from '../components/WorldLocationsSection.vue'
import WorldStoryPlanSection from '../components/WorldStoryPlanSection.vue'
import WorldgenPreviewDialog from '../components/WorldgenPreviewDialog.vue'
import WorldgenTaskDialog from '../components/WorldgenTaskDialog.vue'
import { useWorldDetail } from '../composables/useWorldDetail'
import { useWorldgenWorkflowDefs, useWorldgenTask } from '../composables/useWorldgenTask'

const router = useRouter()

const {
  projectId,
  world,
  projectMemories,
  memLoading,
  loadError,
  activeSection,
  toneLabel,
  toneDesc,
  wgDialog,
  wgLoading,
  wgPreview,
  openWorldgenPreview,
  initStatus,
  loadInitStatus,
  storyPlans,
  storyLoading,
  storyVersionIdx,
  storyOpen,
  loadStoryPlans,
  loadAll,
  doDeleteMemory
} = useWorldDetail()

const { loadWorkflowDefs, mergeNodes } = useWorldgenWorkflowDefs()

// ====================：character 工作流「生成角色」 ====================
const {
  dialogVisible: charGenDialog,
  starting: charGenStarting,
  task: charGenTask,
  nodes: charGenNodes,
  start: startCharacterGen,
  stop: stopCharPolling
} = useWorldgenTask({
  projectId,
  workflowCode: 'worldgen_character_v1',
  mergeNodes,
  confirmTitle: '生成角色',
  confirmMessage: `将按本项目世界观自动生成核心角色（角色阵容 + 逐角色深度档案：骨架/信念/深层/声线）并写入角色列表。\n\n生成后如需补齐角色档案、关系拓扑与世界时钟，请再运行「世界初始化」。`,
  startedMessage: '角色生成任务已启动',
  createFailedMessage: '角色生成任务创建失败'
})

// ==================== story-plan 工作流（_06）：「生成故事规划」 ====================
const {
  dialogVisible: storyGenDialog,
  starting: storyGenStarting,
  task: storyGenTask,
  nodes: storyGenNodes,
  start: startStoryGen,
  stop: stopStoryPolling
} = useWorldgenTask({
  projectId,
  workflowCode: 'worldgen_story_plan_v1',
  mergeNodes,
  confirmTitle: '生成故事规划',
  confirmMessage: `将按本项目世界观与核心角色自动生成「故事宏观规划」：三层力学引擎（显性层/引擎层/兑现层）+ 风格档案（世界风格宪法）。\n\n产出为导演视角档案（角色不感知，零 OOC），其「世界氛围片段」将注入环境描述 / 宏观叙事 / 世界事件。`,
  startedMessage: '故事规划生成任务已启动',
  createFailedMessage: '故事规划任务创建失败',
  // V2.0：重入保护（空态按钮不再带 loading 视觉禁用，连点会叠出多个确认框与任务）
  reentryGuard: true,
  onSucceeded: loadStoryPlans
})

/** 角色生成完成 → 去世界初始化 */
function goWorldInit() {
  stopCharPolling()
  charGenDialog.value = false
  router.push(`/world/${projectId}/init`)
}

/** 故事规划完成 → 切到「故事规划」分块查看 */
function goStoryPlanTab() {
  stopStoryPolling()
  storyGenDialog.value = false
  activeSection.value = 'storyPlan'
}

onMounted(() => {
  // 节点定义与页面数据并行加载：定义只影响「等待中节点的显示名」，不阻塞任何数据
  loadWorkflowDefs()
  loadAll()
})
onBeforeUnmount(() => {
  stopCharPolling()
  stopStoryPolling()
})
</script>

<style scoped>
/* 容器限宽改走统一令牌（--content-max-w 随「内容宽度」设置变化；此前写死 1200px）
   2026-11-27：整页改为「页头 + 左置标签工作区」两段式，页面不滚动，正文在标签内容区里滚。 */
.world-detail-view {
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: var(--space-3, 12px);
  height: 100%;
  min-height: 0;
}
.world-detail-view > .page-header {
  margin-bottom: 0;
  flex: none;
}
/* 页头与左置标签样式由全局类/PageTabs 提供，本页不再重复定义 */
.empty-card {
  padding: 40px 0;
  flex: 1 1 auto;
  display: flex;
  align-items: center;
  justify-content: center;
}
.world-body {
  flex: 1 1 auto;
  min-height: 0;
}
/* 左置标签：整块（导航列 + 内容列）收进一张卡片，导航列固定、内容列自己滚。
   旧形态导航列裸写在页面上、内容卡片只包住几行字，右侧与下方整片露出背景（参差感的主因）。 */
.world-body :deep(.page-tabs.is-left) {
  height: 100%;
  min-height: 0;
  background: var(--surface-content, var(--bg-layer-1));
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  padding: 10px 12px;
}
.world-body :deep(.page-tabs.is-left > .el-tabs__header) {
  padding-top: 4px;
}
.world-body :deep(.page-tabs.is-left > .el-tabs__content) {
  min-height: 0;
  overflow-y: auto;
  padding: 0 4px 8px 8px;
}
/* 内容里的卡片不再自绘外框（卡片套卡片会叠出两层 12px 圆角，规范 §4 要求内层退到 8px）：
   选择器带上 .world-detail-view 提高优先级，压过 global 的 `.glass-scene .tech-card` 底色与阴影。 */
.world-detail-view .world-card {
  padding: 4px 4px 12px;
  background: transparent;
  border: 0;
  box-shadow: none;
}
.world-body :deep(.tech-card) {
  border-radius: var(--radius-sm, 8px);
}
.wc-section {
  margin-bottom: 4px;
}
.wc-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}
.wc-cell {
  min-width: 0;
}
.wc-label {
  font-size: 0.78rem;
  color: var(--text-secondary);
  font-weight: 600;
  margin-bottom: 6px;
}
.wc-value {
  font-size: 0.95rem;
  color: var(--text-primary);
  font-weight: 600;
}
.wc-text {
  font-size: 0.92rem;
  color: var(--text-regular);
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}
/* 世界程度：标签与档位说明（说明比标签长，独占一行保证可读） */
.wc-tone-chip {
  margin-left: 8px;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 0.74rem;
  font-weight: 600;
  color: #1f6feb;
  background: #e8f1ff;
  border: 1px solid #cfe0ff;
}
.wc-tone-desc {
  font-size: 0.88rem;
  color: var(--text-regular);
}
/* 世界观设定 Markdown 渲染：复用全局 .markdown-body 排版；去掉 pre-wrap（换行由 MarkdownIt breaks 处理） */
.wc-md {
  font-size: 0.92rem;
  color: var(--text-regular);
  line-height: 1.8;
  word-break: break-word;
}
.wc-md :deep(h1) {
  font-size: 1.25rem;
}
.wc-md :deep(h2) {
  font-size: 1.1rem;
}
.wc-md :deep(h3) {
  font-size: 1rem;
}
.wc-md :deep(img) {
  max-width: 100%;
}
/* 基本信息（题材/时代背景）等短值字段：Markdown 渲染但保持单行块状观感 */
.wc-md-value {
  font-size: 0.95rem;
  color: var(--text-primary);
  font-weight: 600;
  word-break: break-word;
}
.wc-md-value :deep(p) {
  margin: 0;
}
.wc-md-value :deep(strong) {
  font-weight: 700;
}
/* 项目级记忆 */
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
.mem-hint {
  font-size: 0.8rem;
  color: var(--text-secondary);
  margin-bottom: 12px;
}
.mem-list {
  max-height: 420px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.mem-empty {
  color: var(--text-secondary);
  text-align: center;
  padding: 24px 0;
}
.mem-item {
  border: 1px solid var(--border-light);
  border-radius: 8px;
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
  color: var(--text-secondary);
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
</style>
