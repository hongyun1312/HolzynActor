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
    <!-- Header: name, edit action, version and worldgen source -->
    <WorldHeaderBar
      :world="world"
      :char-gen-starting="charGenStarting"
      :story-gen-starting="storyGenStarting"
      @preview-worldgen="openWorldgenPreview"
      @generate-character="startCharacterGen"
      @generate-story="startStoryGen"
      @edit="router.push(`/world/${projectId}/world/edit`)"
    />

    <!-- World initialisation banner -->
    <WorldInitBanner
      :init-status="initStatus"
      @refresh="loadInitStatus"
      @go-init="router.push(`/world/${projectId}/init`)"
    />

    <!-- Read-only worldview content -->
    <!-- Load failure and a genuinely missing worldview use different states -->
    <div v-if="loadError" class="empty-card tech-card">
      <EmptyState
        size="page"
        tone="warn"
        icon="ic_public_ring"
        :title="t('worldDetail.load.failedTitle')"
        :desc="loadError"
        :primary-text="t('worldDetail.load.reload')"
        @primary="loadAll"
      />
    </div>
    <div v-else-if="!world" class="empty-card tech-card">
      <EmptyState
        size="page"
        icon="ic_public_file"
        :title="t('worldDetail.load.emptyTitle')"
        :desc="t('worldDetail.load.emptyDesc')"
        :primary-text="t('worldDetail.load.create')"
        @primary="router.push(`/world/${projectId}/world/edit`)"
      />
    </div>
    <div v-else class="world-body">
      <!-- Left navigation keeps sections compact -->
      <PageTabs v-model="activeSection" position="left">
        <el-tab-pane :label="t('worldDetail.tabs.basic')" name="basic">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">{{ t('worldDetail.labels.name') }}</div>
              <div class="wc-value">{{ world.name }}</div>
            </div>
            <el-divider />
            <div class="wc-grid">
              <div class="wc-cell">
                <div class="wc-label">{{ t('worldDetail.labels.genre') }}</div>
                <div
                  class="wc-md-value markdown-body"
                  v-html="renderMarkdown(genreLabel(world.genre) || t('worldDetail.labels.noGenre'))"
                ></div>
              </div>
              <div class="wc-cell">
                <div class="wc-label">{{ t('worldDetail.labels.era') }}</div>
                <div class="wc-md-value markdown-body" v-html="renderMarkdown(world.era || '—')"></div>
              </div>
            </div>
            <el-divider />
            <div class="wc-section">
              <div class="wc-label">
                {{ t('worldDetail.labels.worldMode') }} <span class="wc-tone-chip" :class="`is-${modeKey}`">{{ modeLabel }}</span>
              </div>
              <div class="wc-text wc-tone-desc">{{ modeDesc }}</div>
              <div class="wc-text wc-tone-desc">{{ t('worldDetail.labels.immutable') }}</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('worldDetail.tabs.geography')" name="geography">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">{{ t('worldDetail.labels.geography') }}</div>
              <div v-if="world.geography" class="wc-md markdown-body" v-html="renderMarkdown(world.geography)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <!-- World location table -->
        <el-tab-pane :label="t('worldDetail.tabs.locations')" name="locations">
          <WorldLocationsSection :project-id="projectId" />
        </el-tab-pane>

        <!-- Daily worlds have no faction layer -->
        <el-tab-pane v-if="!isDaily" :label="t('worldDetail.tabs.factions')" name="factions">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">{{ t('worldDetail.labels.factions') }}</div>
              <div v-if="world.factions" class="wc-md markdown-body" v-html="renderMarkdown(world.factions)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('worldDetail.tabs.magic')" name="magic">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">{{ t('worldDetail.labels.magic') }}</div>
              <div
                v-if="world.magicSystem"
                class="wc-md markdown-body"
                v-html="renderMarkdown(world.magicSystem)"
              ></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('worldDetail.tabs.culture')" name="culture">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">{{ t('worldDetail.labels.culture') }}</div>
              <div v-if="world.culture" class="wc-md markdown-body" v-html="renderMarkdown(world.culture)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('worldDetail.tabs.history')" name="history">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">{{ t('worldDetail.labels.history') }}</div>
              <div v-if="world.history" class="wc-md markdown-body" v-html="renderMarkdown(world.history)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('worldDetail.tabs.freeText')" name="freeText">
          <div class="world-card tech-card">
            <div class="wc-section">
              <div class="wc-label">{{ t('worldDetail.labels.freeText') }}</div>
              <div v-if="world.freeText" class="wc-md markdown-body" v-html="renderMarkdown(world.freeText)"></div>
              <div v-else class="wc-text">—</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('worldDetail.tabs.memories')" name="memories">
          <div class="world-card tech-card">
            <div class="wc-title-row">
              <span class="wc-title">{{ t('worldDetail.memories.title') }}</span>
              <el-tag size="small" type="info" effect="plain">{{ t('worldDetail.memories.count', { count: projectMemories.length }) }}</el-tag>
            </div>
            <div class="mem-hint">{{ t('worldDetail.memories.hint') }}</div>
            <div v-loading="memLoading" class="mem-list">
              <div v-if="projectMemories.length === 0" class="mem-empty">{{ t('worldDetail.memories.empty') }}</div>
              <div v-for="m in projectMemories" :key="m.id" class="mem-item">
                <div class="mem-head">
                  <el-tag size="small" :type="m.subtype === 'summary' ? 'primary' : 'info'" effect="plain">
                    {{ m.subtype === 'summary' ? t('worldDetail.memories.summary') : t('worldDetail.memories.fact') }}
                  </el-tag>
                  <el-tag
                    size="small"
                    :type="m.importance >= 4 ? 'danger' : m.importance >= 3 ? 'warning' : 'info'"
                    effect="light"
                  >
                    {{ t('worldDetail.memories.importance', { value: m.importance }) }}
                  </el-tag>
                  <span class="mem-time">{{ (m.createdAt || '').slice(0, 16).replace('T', ' ') }}</span>
                  <el-button
                    class="mem-del"
                    size="small"
                    text
                    type="danger"
                    @click="doDeleteMemory(m)"
                    :title="t('worldDetail.memories.deleteTitle')"
                  >
                    <el-icon><HIcon name="Delete" /></el-icon>
                  </el-button>
                </div>
                <div class="mem-content">{{ m.content }}</div>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- Story plan section -->
        <el-tab-pane :label="t('worldDetail.tabs.storyPlan')" name="storyPlan">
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

    <!-- Read-only worldgen preview -->
    <WorldgenPreviewDialog v-model="wgDialog" :loading="wgLoading" :preview="wgPreview" />

    <!-- Character generation task dialog -->
    <WorldgenTaskDialog
      v-model="charGenDialog"
      :title="t('worldDetail.workflows.characterTaskTitle')"
      :loading="charGenStarting"
      :task="charGenTask"
      :nodes="charGenNodes"
      :failure-title="t('worldDetail.workflows.characterFailureTitle')"
      :failure-fallback="t('worldDetail.workflows.characterFailureFallback')"
      :success-title="t('worldDetail.workflows.characterSuccessTitle')"
      :success-desc="t('worldDetail.workflows.characterSuccessDesc')"
      :done-text="t('worldDetail.workflows.characterDone')"
      @done="goWorldInit"
    />

    <!-- Story plan generation task dialog -->
    <WorldgenTaskDialog
      v-model="storyGenDialog"
      :title="t('worldDetail.workflows.storyTaskTitle')"
      :loading="storyGenStarting"
      :task="storyGenTask"
      :nodes="storyGenNodes"
      :failure-title="t('worldDetail.workflows.storyFailureTitle')"
      :failure-fallback="t('worldDetail.workflows.storyFailureFallback')"
      :success-title="t('worldDetail.workflows.storySuccessTitle')"
      :success-desc="t('worldDetail.workflows.storySuccessDesc')"
      :done-text="t('worldDetail.workflows.storyDone')"
      @done="goStoryPlanTab"
    />
  </div>
</template>

<script setup>
/**
 * World detail page. Renders the worldview and project memory, and wires the
 * initialisation banner and worldgen workflow dialogs.
 */
import { onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
// Shared empty state
import EmptyState from '@/shared/components/EmptyState.vue'
import PageTabs from '@/shared/layout/PageTabs.vue'
// Markdown rendering for worldview text
import { renderMarkdown } from '@/shared/markdown'
import { genreLabel } from '@/shared/worldGenres'
import WorldHeaderBar from '../components/WorldHeaderBar.vue'
import WorldInitBanner from '../components/WorldInitBanner.vue'
import WorldLocationsSection from '../components/WorldLocationsSection.vue'
import WorldStoryPlanSection from '../components/WorldStoryPlanSection.vue'
import WorldgenPreviewDialog from '../components/WorldgenPreviewDialog.vue'
import WorldgenTaskDialog from '../components/WorldgenTaskDialog.vue'
import { useWorldDetail } from '../composables/useWorldDetail'
import { useWorldgenWorkflowDefs, useWorldgenTask } from '../composables/useWorldgenTask'

const { t } = useI18n()
const router = useRouter()

const {
  projectId,
  world,
  projectMemories,
  memLoading,
  loadError,
  activeSection,
  modeKey,
  modeLabel,
  modeDesc,
  isDaily,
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

// Character generation workflow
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
  confirmTitle: t('worldDetail.workflows.characterTitle'),
  confirmMessage: t('worldDetail.workflows.characterConfirm'),
  startedMessage: t('worldDetail.workflows.characterStarted'),
  createFailedMessage: t('worldDetail.workflows.characterCreateFailed')
})

// Story plan generation workflow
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
  confirmTitle: t('worldDetail.workflows.storyTitle'),
  confirmMessage: t('worldDetail.workflows.storyConfirm'),
  startedMessage: t('worldDetail.workflows.storyStarted'),
  createFailedMessage: t('worldDetail.workflows.storyCreateFailed'),
  // Prevent duplicate dialogs and tasks from repeated clicks.
  reentryGuard: true,
  onSucceeded: loadStoryPlans
})

/** Go to world initialisation after character generation. */
function goWorldInit() {
  stopCharPolling()
  charGenDialog.value = false
  router.push(`/world/${projectId}/init`)
}

/** Switch to the story plan section when generation finishes. */
function goStoryPlanTab() {
  stopStoryPolling()
  storyGenDialog.value = false
  activeSection.value = 'storyPlan'
}

onMounted(() => {
  // Load workflow definitions and page data in parallel.
  loadWorkflowDefs()
  loadAll()
})
onBeforeUnmount(() => {
  stopCharPolling()
  stopStoryPolling()
})
</script>

<style scoped>
/* Width follows the shared content token; only the tab body scrolls. */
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
/* Header and left tabs come from shared layout components. */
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
/* Left tabs live inside one card; the navigation stays fixed and the content scrolls. */
.world-body :deep(.page-tabs.is-left) {
  height: 100%;
  min-height: 0;
  background: var(--surface-content, var(--bg-layer-1));
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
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
/* Inner cards do not draw their own frame. */
.world-detail-view .world-card {
  padding: 4px 4px 12px;
  background: transparent;
  border: 0;
  box-shadow: none;
}
.world-body :deep(.tech-card) {
  border-radius: var(--radius-sm);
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
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  font-weight: 600;
  margin-bottom: 6px;
}
.wc-value {
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
  font-weight: 600;
}
.wc-text {
  font-size: var(--fs-subtitle);
  color: var(--text-regular);
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}
/* World mode label and description. */
.wc-tone-chip {
  margin-left: 8px;
  padding: 1px 8px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: #1f6feb;
  background: #e8f1ff;
  border: 1px solid #cfe0ff;
}
.wc-tone-desc {
  font-size: var(--fs-body);
  color: var(--text-regular);
}
/* Worldview Markdown uses global markdown-body styles. */
.wc-md {
  font-size: var(--fs-subtitle);
  color: var(--text-regular);
  line-height: 1.8;
  word-break: break-word;
}
.wc-md :deep(h1) {
  font-size: var(--fs-title);
}
.wc-md :deep(h2) {
  font-size: var(--fs-title);
}
.wc-md :deep(h3) {
  font-size: var(--fs-subtitle);
}
.wc-md :deep(img) {
  max-width: 100%;
}
/* Short fields still render Markdown as a single block. */
.wc-md-value {
  font-size: var(--fs-subtitle);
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
/* Project memory */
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
  font-size: var(--fs-body);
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
  color: var(--text-secondary);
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
</style>
