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
  <div class="worldgen-panel">
    <!-- One: the creative input -->
    <template v-if="mode === 'form'">
      <div v-if="apiReady === false" class="wg-api">
        <div class="wg-api-text">
          <strong>{{ t('gallery.worldgen.api.title') }}</strong>
          <span>{{ t('gallery.worldgen.api.desc') }}</span>
        </div>
        <div class="wg-api-ops">
          <el-button size="small" type="primary" @click="goConfigApi">{{
            t('gallery.worldgen.api.configure')
          }}</el-button>
          <el-button size="small" :loading="apiChecking" @click="checkApiReady">{{
            t('gallery.worldgen.api.recheck')
          }}</el-button>
        </div>
      </div>

      <div class="wg-form">
        <div class="wg-field">
          <div class="wg-label">
            <span>{{ t(`gallery.worldgen.field.${isDaily ? 'premiseDaily' : 'premise'}`) }}</span>
            <span class="wg-label-tip">{{
              t(`gallery.worldgen.field.${isDaily ? 'premiseTipDaily' : 'premiseTip'}`)
            }}</span>
          </div>
          <el-input
            v-model="form.premise"
            type="textarea"
            :rows="6"
            :autosize="{ minRows: 5, maxRows: 14 }"
            maxlength="2000"
            show-word-limit
            resize="none"
            :placeholder="premisePlaceholder"
          />
        </div>

        <div class="wg-field">
          <div class="wg-label">
            <span>{{ t('gallery.worldgen.field.genre') }}</span>
            <span class="wg-label-tip">{{
              t(`gallery.worldgen.field.${isDaily ? 'genreTipDaily' : 'genreTip'}`)
            }}</span>
          </div>
          <div class="wg-chips" role="radiogroup" :aria-label="t('gallery.worldgen.field.genreAria')">
            <button
              v-for="c in categories"
              :key="c.code"
              type="button"
              class="wg-chip"
              :class="{ 'is-on': form.genre === c.code }"
              role="radio"
              :aria-checked="form.genre === c.code"
              @click="form.genre = c.code"
            >
              {{ genreLabel(c.code) }}
            </button>
          </div>
        </div>

        <div class="wg-field">
          <div class="wg-label">
            <span>{{ t('gallery.worldgen.field.name') }}</span>
            <span class="wg-label-tip">{{ t('gallery.worldgen.field.nameTip', { max: WORLD_NAME_MAX }) }}</span>
          </div>
          <el-input
            v-model="form.projectName"
            :maxlength="WORLD_NAME_MAX"
            show-word-limit
            clearable
            :placeholder="t('gallery.worldgen.field.namePlaceholder')"
          />
        </div>

        <button type="button" class="wg-advanced-toggle" @click="showAdvanced = !showAdvanced">
          <HIcon :name="showAdvanced ? 'Fold' : 'Expand'" />
          <span>{{ t('gallery.worldgen.field.advanced') }}</span>
          <span class="wg-advanced-hint">
            {{ showAdvanced ? t('gallery.worldgen.field.collapse') : t('gallery.worldgen.field.advancedHint') }}
          </span>
        </button>
        <div v-if="showAdvanced" class="wg-advanced">
          <div class="wg-field">
            <div class="wg-label">
              <span>{{ t('gallery.worldgen.field.language') }}</span>
            </div>
            <el-input
              v-model="form.language"
              :placeholder="t('gallery.worldgen.field.languagePlaceholder')"
              maxlength="20"
              style="width: 220px"
            />
          </div>
          <div class="wg-field">
            <div class="wg-label">
              <span>{{ t('gallery.worldgen.field.workflow') }}</span>
              <span v-if="isDaily" class="wg-label-tip">{{ t('gallery.worldgen.field.workflowTipDaily') }}</span>
            </div>
            <el-select
              v-model="form.workflowCode"
              class="wg-workflow"
              :disabled="selectableWorkflows.length === 0"
              :placeholder="t('gallery.worldgen.field.workflowPlaceholder')"
            >
              <el-option
                v-for="w in selectableWorkflows"
                :key="w.code"
                :value="w.code"
                :label="t('gallery.worldgen.field.workflowOption', { name: w.name, count: w.nodeCount })"
              />
            </el-select>
          </div>
        </div>
      </div>

      <!-- The submit button stays at the end of the form, and the wizard does not draw its own -->
      <div class="wg-submit">
        <el-button type="primary" size="large" :loading="submitting" :disabled="!canSubmit" @click="doSubmit">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{
            t(`gallery.worldgen.field.${isDaily ? 'submitDaily' : 'submit'}`)
          }}
        </el-button>
      </div>
    </template>

    <!-- Two: generation progress -->
    <template v-else-if="mode === 'console'">
      <div class="wg-progress">
        <div class="wg-progress-head">
          <div class="wg-progress-title">
            <span class="wg-progress-dot" :class="{ 'is-live': !taskSettled }" />
            <strong>{{ taskStatusText || t('gallery.worldgen.progress.generating') }}</strong>
            <span v-if="taskSettled && preview" class="wg-progress-done">{{
              t('gallery.worldgen.progress.generated')
            }}</span>
          </div>
          <div class="wg-progress-meta">
            <span v-if="task">{{
              t('gallery.worldgen.progress.tokens', { input: task.tokenIn || 0, output: task.tokenOut || 0 })
            }}</span>
            <span v-if="task">{{ t('gallery.worldgen.progress.duration', { time: fmtMs(task.durationMs) }) }}</span>
          </div>
          <el-button v-if="!busy && taskSettled && !props.embedded" size="small" @click="backToForm">{{
            t('gallery.worldgen.progress.backToForm')
          }}</el-button>
        </div>

        <WorldgenNodeList
          :title="t('gallery.worldgen.progress.nodesTitle')"
          :tip="t('gallery.worldgen.progress.nodesTip')"
          :nodes="displayNodes"
        />

        <WorldgenFailureCard
          v-if="failedNodes.length"
          :nodes="failedNodes"
          :busy="busy"
          @retry="doRetry"
          @skip="doSkip"
        />

        <div class="wg-console">
          <WorkflowConsole ref="consoleRef" />
        </div>

        <WorldgenArtifactsPreview
          v-if="taskDone && !props.embedded"
          :preview="preview"
          :loading="previewLoading"
          :confirming="confirming"
          :embedded="false"
          @refresh="loadPreview"
          @confirm="doConfirm"
          @adopt="emitGenerated"
        />

        <div v-if="props.embedded && taskDone" class="wg-auto">
          <span class="wg-auto-dot" />
          <span>{{ t(`gallery.worldgen.progress.${preview ? 'entering' : 'packing'}`) }}</span>
        </div>
      </div>
    </template>

    <!-- Three: the full project pipeline, used standalone -->
    <template v-else>
      <div class="wg-progress-head">
        <div class="wg-progress-title">
          <strong>{{ t('gallery.worldgen.progress.pipelineName') }}</strong>
          <span class="wg-progress-done">{{ pipelineStatusText }}</span>
        </div>
      </div>
      <WorldgenNodeList
        :title="t('gallery.worldgen.progress.pipelineTitle')"
        :tip="t('gallery.worldgen.progress.pipelineTip')"
        variant="pipeline"
        data-fx-anchor="worldgen-pipeline"
        :nodes="pipelineSteps"
      />
      <div class="wg-console">
        <WorkflowConsole ref="pipelineConsoleRef" />
      </div>
    </template>
  </div>
</template>

<script setup>
/**
 * Creative draft panel.
 *
 * Turns one premise into an editable six part setting: submitting creates a draft world, starts the
 * generation workflow and streams node progress and backend logs inside the panel. When generation
 * finishes the output goes back to the parent, and the new world wizard fills it into the setting
 * form so the user can edit every section before it is saved.
 *
 * Embedded mode has no confirm action of its own, because saving is the parent's job once the user
 * has edited the setting; the panel hands the result over automatically and the parent moves on.
 */
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchModelApis,
  createProject,
  fetchWorldgenWorkflows,
  createWorldgenTask,
  fetchWorldgenPreview,
  confirmWorldgenTask,
  retryWorldgenNode,
  skipWorldgenNode,
  fetchWorldOptions,
  WORLD_NAME_MAX
} from '@/shared/api'
import { ensureWorldOpen } from '@/shared/worldSession'
import { setWorldMode } from '@/shared/store/worldMode'
import { WORLD_GENRES, genreLabel } from '@/shared/worldGenres'
import { deriveWorldName } from '@/shared/worldName'
import { contentLanguageLabel } from '@/i18n/locale'
import WorkflowConsole from './WorkflowConsole.vue'
import WorldgenNodeList from './WorldgenNodeList.vue'
import WorldgenFailureCard from './WorldgenFailureCard.vue'
import WorldgenArtifactsPreview from './WorldgenArtifactsPreview.vue'
import { useWorldgenSSE } from './useWorldgenSSE'

const { t, locale } = useI18n()
const router = useRouter()

const props = defineProps({
  /** true means the parent takes over: the preview confirm is hidden and the result is handed back */
  embedded: { type: Boolean, default: false },
  /** World mode, daily or normal. It selects the workflow and the wording, and a daily world may
   *  not run the full six dimension workflow because that writes factions into a life only world */
  worldMode: { type: String, default: 'normal' }
})

const emit = defineEmits(['open-settings', 'generated'])

// ==================== Form ====================
const mode = ref('form')
const form = reactive({
  projectName: '',
  premise: '',
  genre: '',
  language: contentLanguageLabel(locale.value),
  workflowCode: '',
  mode: 'worldview_only'
})
const workflows = ref([])
const showAdvanced = ref(false)

/** Codes of the two world setting workflows, matching the backend WorldMode workflowCode */
const WORLDVIEW_WORKFLOWS = ['worldgen_build_daily_v1', 'worldgen_build_v1']

/** A daily world only runs the life oriented dimensions */
const isDaily = computed(() => props.worldMode === 'daily')

/** World setting workflow for the active mode */
const modeWorkflow = computed(() => (isDaily.value ? 'worldgen_build_daily_v1' : 'worldgen_build_v1'))

/** Selectable workflows: the other mode's setting workflow is hidden, character and story stay */
const selectableWorkflows = computed(() =>
  workflows.value.filter((w) => !WORLDVIEW_WORKFLOWS.includes(w.code) || w.code === modeWorkflow.value)
)

/** Premise guidance: a daily world asks who lives here rather than where the conflict is */
const premisePlaceholder = computed(() =>
  t(`gallery.worldgen.field.${isDaily.value ? 'premisePlaceholderDaily' : 'premisePlaceholder'}`)
)

/** Genre options, replaced by the backend catalog and kept local so the picker is never empty */
const categories = ref(WORLD_GENRES)
const apiReady = ref(null)
const apiChecking = ref(false)
const submitting = ref(false)

// ==================== Console state ====================
const consoleRef = ref(null)
const pipelineConsoleRef = ref(null)
const {
  taskId,
  projectId,
  projectName,
  workflowName,
  workflowNodeCount,
  workflowNodes,
  task,
  taskDone,
  displayNodes,
  failedNodes,
  startConsole,
  stopConsole,
  resetRun,
  startPolling,
  subscribeStream,
  pushLog,
  pipelineStatusText,
  pipelineSteps,
  resetPipeline
} = useWorldgenSSE({ consoleRef, pipelineConsoleRef, onTaskSucceeded: () => loadPreview() })

const busy = ref(false)
const preview = ref(null)
const previewLoading = ref(false)
const confirming = ref(false)

/** Whether the task already settled, which drives the header wording and the generated badge */
const taskSettled = computed(() => ['succeeded', 'failed', 'canceled'].includes(task.value?.status))
/** Guard so the automatic hand over to the parent fires only once */
let adopted = false

const canSubmit = computed(() => !!(form.premise.trim() && form.genre.trim()) && !submitting.value)

const taskStatusText = computed(() => {
  const s = task.value?.status
  if (s === 'succeeded') return t('gallery.worldgen.status.succeeded')
  if (s === 'failed') return t('gallery.worldgen.status.failed')
  if (s === 'canceled') return t('gallery.worldgen.status.canceled')
  return t('gallery.worldgen.status.running')
})

// ==================== Lifecycle ====================
onMounted(() => {
  loadWorkflows()
  checkApiReady()
  loadWorldOptions()
})
onBeforeUnmount(() => {
  stopConsole()
  stopAdoptWatch()
})

async function loadWorldOptions() {
  try {
    const opt = await fetchWorldOptions()
    if (opt && Array.isArray(opt.categories) && opt.categories.length) categories.value = opt.categories
  } catch (_) {
    /* Keep the local list */
  }
}

function isChatCapableApi(a) {
  if (!a) return false
  if (Array.isArray(a.models)) return a.models.some((m) => (m.role || 'text') === 'text' && m.enabled !== 0)
  const p = a.purpose
  if (!p) return a.embeddingEnabled !== 1
  return p === 'chat' || p === 'both'
}

async function checkApiReady() {
  apiChecking.value = true
  try {
    const apis = await fetchModelApis()
    apiReady.value = (apis || []).some(isChatCapableApi)
  } catch (_) {
    apiReady.value = false
  } finally {
    apiChecking.value = false
  }
}

function goConfigApi() {
  emit('open-settings', 'apis')
}

function handleApiError(e, fallback) {
  const msg = e?.message || fallback
  // The backend answers in Chinese, so a missing API is detected from its wording
  if (/未配置|没有可用的|请先.*API/.test(msg)) {
    apiReady.value = false
    ElMessageBox.confirm(
      t('gallery.worldgen.message.apiNeededBody', { message: msg }),
      t('gallery.worldgen.message.apiNeededTitle'),
      {
        confirmButtonText: t('gallery.worldgen.message.apiGo'),
        cancelButtonText: t('gallery.worldgen.message.apiLater'),
        type: 'warning'
      }
    )
      .then(() => goConfigApi())
      .catch(() => {})
  } else {
    ElMessage.error(msg)
  }
}

async function loadWorkflows() {
  try {
    const list = await fetchWorldgenWorkflows()
    workflows.value = list || []
  } catch (_) {
    workflows.value = []
  }
  // The selection must belong to this mode's setting workflow, since the other one uses different
  // dimensions and the server rejects the mismatch
  const available = selectableWorkflows.value
  if (!available.some((w) => w.code === form.workflowCode)) {
    const preferred = available.find((w) => w.code === modeWorkflow.value)
    form.workflowCode = preferred?.code || available[0]?.code || ''
  }
}

// The mode is chosen in step one of the wizard, so the selection has to follow when it changes
watch(
  () => props.worldMode,
  () => loadWorkflows()
)

// ==================== Submit ====================
async function doSubmit() {
  if (!form.premise.trim()) return ElMessage.warning(t('gallery.worldgen.message.premiseRequired'))
  if (!form.genre.trim()) return ElMessage.warning(t('gallery.worldgen.message.genreRequired'))
  if (!form.workflowCode) return ElMessage.warning(t('gallery.worldgen.message.workflowRequired'))
  submitting.value = true
  // A new run starts from a clean console, otherwise the previous task and log look like this one
  resetRun()
  adopted = false
  preview.value = null
  previewLoading.value = false
  try {
    const name = form.projectName.trim() || deriveProjectName()
    const proj = await createProject({
      name,
      code: null,
      // The gallery strips this generated prefix, so it stays Chinese in both languages
      summary: `由「创意发散」创建：${genreLabel(form.genre.trim())} · ${form.premise.trim().slice(0, 60)}`,
      // The mode is stored with the world, and every later step follows it
      worldMode: props.worldMode
    })
    projectId.value = proj?.id
    projectName.value = proj?.name || name
    setWorldMode(proj?.id, props.worldMode)
    await ensureWorldOpen(proj.id)
    const res = await createWorldgenTask({
      projectId: proj.id,
      workflowCode: form.workflowCode,
      inputs: {
        premise: form.premise.trim(),
        genre: form.genre.trim(),
        language: form.language.trim() || contentLanguageLabel(locale.value)
      },
      mode: 'worldview_only'
    })
    taskId.value = res.taskId
    const wf = workflows.value.find((w) => w.code === form.workflowCode)
    workflowName.value = wf?.name || form.workflowCode
    // Node definitions give the pending placeholders their real stage names
    workflowNodeCount.value = wf?.nodeCount || 0
    workflowNodes.value = wf?.nodes || []
    mode.value = 'console'
    await nextTick()
    startConsole()
    startAdoptWatch()
  } catch (e) {
    handleApiError(e, t('gallery.worldgen.message.submitFailed'))
  } finally {
    submitting.value = false
  }
}

/** Temporary name when the user left it empty: genre plus the opening words of the premise */
function deriveProjectName() {
  return deriveWorldName(genreLabel(form.genre.trim()), form.premise, {
    genre: t('gallery.worldgen.field.formTitleFallback'),
    headline: t('gallery.worldgen.field.draftFallback')
  })
}

// ==================== Failed nodes ====================
async function doRetry(node) {
  try {
    await ElMessageBox.confirm(
      t('gallery.worldgen.message.retryConfirm', { label: node.label }),
      t('gallery.worldgen.message.retryTitle'),
      {
        confirmButtonText: t('gallery.worldgen.message.retryOk'),
        cancelButtonText: t('gallery.worldgen.message.cancel'),
        type: 'warning'
      }
    )
  } catch (_) {
    return
  }
  busy.value = true
  try {
    task.value = await retryWorldgenNode(taskId.value, node.nodeId, node.attemptCount)
    taskDone.value = false
    preview.value = null
    pushLog(t('gallery.worldgen.message.retryLog', { label: node.label }))
    startPolling()
    subscribeStream()
  } catch (e) {
    handleApiError(e, t('gallery.worldgen.message.retryFailed'))
  } finally {
    busy.value = false
  }
}

async function doSkip(node) {
  try {
    await ElMessageBox.confirm(
      t('gallery.worldgen.message.skipConfirm', { label: node.label }),
      t('gallery.worldgen.message.skipTitle'),
      {
        confirmButtonText: t('gallery.worldgen.message.skipOk'),
        cancelButtonText: t('gallery.worldgen.message.cancel'),
        type: 'warning'
      }
    )
  } catch (_) {
    return
  }
  busy.value = true
  try {
    task.value = await skipWorldgenNode(taskId.value, node.nodeId, node.attemptCount)
    taskDone.value = false
    preview.value = null
    pushLog(t('gallery.worldgen.message.skipLog', { label: node.label }))
    startPolling()
    subscribeStream()
  } catch (e) {
    handleApiError(e, t('gallery.worldgen.message.skipFailed'))
  } finally {
    busy.value = false
  }
}

// ==================== Preview and save ====================
async function loadPreview() {
  if (!taskId.value) return
  previewLoading.value = true
  try {
    preview.value = await fetchWorldgenPreview(taskId.value)
    // Try to hand over as soon as the preview lands, independent of which of the two sources wins
    maybeAutoAdopt()
  } catch (e) {
    preview.value = null
    // Tell the user why: an incomplete preview usually means a dimension was skipped
    ElMessage.warning(e.message || t('gallery.worldgen.message.previewFailed'))
  } finally {
    previewLoading.value = false
  }
}

/**
 * Hand the output back to the parent in embedded mode, where the parent moves to the review stage.
 *
 * It is idempotent rather than a bare watcher because the preview may arrive before or after the
 * terminal task state, and both orders must fire exactly once, which the adopted flag guarantees.
 */
function maybeAutoAdopt() {
  if (!props.embedded || adopted || !preview.value || !taskDone.value) return
  setTimeout(() => {
    if (!adopted && preview.value) emitGenerated()
  }, 400)
}

async function doConfirm() {
  try {
    await ElMessageBox.confirm(
      t('gallery.worldgen.message.confirmBody', {
        name: projectName.value,
        count: preview.value?.locations?.length || 0
      }),
      t('gallery.worldgen.message.confirmTitle'),
      {
        confirmButtonText: t('gallery.worldgen.message.confirmOk'),
        cancelButtonText: t('gallery.worldgen.message.confirmCancel'),
        type: 'info'
      }
    )
  } catch (_) {
    return
  }
  confirming.value = true
  try {
    const out = await confirmWorldgenTask(taskId.value)
    ElMessage.success(t('gallery.worldgen.message.confirmed', { count: out.locationAdded }))
    router.push(`/world/${projectId.value}/world`)
  } catch (e) {
    handleApiError(e, t('gallery.worldgen.message.confirmFailed'))
  } finally {
    confirming.value = false
  }
}

/**
 * Hand the generated six part output back to the parent.
 *
 * Embedded mode triggers it from the watcher below; standalone use triggers it from the preview
 * card, through the adopt action.
 */
function emitGenerated() {
  if (!preview.value) {
    ElMessage.warning(t('gallery.worldgen.message.previewNotReady'))
    return
  }
  adopted = true
  emit('generated', {
    taskId: taskId.value,
    projectId: projectId.value,
    projectName: projectName.value,
    // A name typed by the user wins, and the parent decides whether the AI still names the world
    preferredName: form.projectName.trim(),
    preview: preview.value,
    sections: preview.value?.sections || {}
  })
}

// Embedded mode: task done, preview loaded, handed back without a second confirmation
watch([taskDone, preview], () => {
  maybeAutoAdopt()
})

// Fallback poll: every two seconds, in case no callback reached the preview after a reconnect, so
// the panel never stays stuck on a finished task
let adoptTimer = null
function startAdoptWatch() {
  stopAdoptWatch()
  if (!props.embedded) return
  adoptTimer = setInterval(() => {
    if (adopted || preview.value || previewLoading.value) return
    if (task.value?.status === 'succeeded') loadPreview()
  }, 2000)
}
function stopAdoptWatch() {
  if (adoptTimer) clearInterval(adoptTimer)
  adoptTimer = null
}

function backToForm() {
  stopConsole()
  stopAdoptWatch()
  adopted = false
  mode.value = 'form'
  task.value = null
  taskId.value = null
  projectId.value = null
  projectName.value = ''
  workflowName.value = ''
  taskDone.value = false
  preview.value = null
  resetPipeline()
}

function fmtMs(ms) {
  if (ms == null) return ''
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`
}

/** Reset the panel when the parent starts a regeneration */
defineExpose({ reset: backToForm })
</script>

<style scoped>
.worldgen-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
  width: 100%;
}

/* Missing AI banner */
.wg-api {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border: 1px solid color-mix(in srgb, var(--state-warn) 32%, transparent);
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--state-warn) 8%, var(--bg-layer-1));
}
.wg-api-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.wg-api-text strong {
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.wg-api-text span {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.wg-api-ops {
  margin-left: auto;
  display: flex;
  gap: 8px;
}

/* Form */
.wg-form {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.wg-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.wg-label {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.wg-label > span:first-child {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.wg-label-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}

/* Genre chips: faster than a dropdown and they read as options rather than form fields */
.wg-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.wg-chip {
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  color: var(--text-secondary);
  font-size: var(--fs-body);
  padding: 6px 16px;
  border-radius: var(--radius-pill);
  cursor: pointer;
  transition:
    color var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard),
    background var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
}
.wg-chip:hover {
  color: var(--text-primary);
  border-color: var(--border-l2);
}
.wg-chip:active {
  transform: scale(0.96);
}
.wg-chip.is-on {
  color: var(--accent-text);
  border-color: var(--accent-border);
  background: var(--accent-soft);
  font-weight: 600;
}
.wg-chip:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

/* Advanced options */
.wg-advanced-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  border: 0;
  background: transparent;
  padding: 2px 0;
  color: var(--text-secondary);
  font-size: var(--fs-body);
  cursor: pointer;
}
.wg-advanced-toggle:hover {
  color: var(--accent-text);
}
.wg-advanced-toggle :deep(svg) {
  width: 13px;
  height: 13px;
}
.wg-advanced-hint {
  color: var(--text-tertiary);
  font-size: var(--fs-body-sm);
}
.wg-advanced {
  display: flex;
  flex-wrap: wrap;
  gap: 18px;
  padding: 4px 0 2px;
}
/* Workflow select: a fixed 320px on desktop so a long selection cannot shift the layout, and a
   full row on narrow screens */
.wg-workflow {
  width: 320px;
  max-width: 100%;
}

/* Submit bar sits at the panel bottom so the button lands on the card edge instead of floating */
.wg-submit {
  display: flex;
  justify-content: flex-end;
  margin-top: auto;
}

/* Phone portrait: the primary button fills the row, which is easier to hit with a thumb */
@media (max-width: 560px) {
  .wg-advanced {
    gap: 12px;
  }
  .wg-workflow {
    width: 100%;
  }
  .wg-submit :deep(.el-button) {
    width: 100%;
  }
  .wg-console {
    height: 240px;
  }
}

/* Progress view */
.wg-progress {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.wg-progress-head {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.wg-progress-title {
  display: flex;
  align-items: center;
  gap: 8px;
}
.wg-progress-title strong {
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
}
.wg-progress-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  background: var(--text-tertiary);
}
.wg-progress-dot.is-live {
  background: var(--accent);
  animation: wg-breathe var(--anim-breathe) var(--ease-enter) infinite;
}
.wg-progress-done {
  font-size: var(--fs-meta);
  color: var(--state-success);
  background: var(--state-success-bg);
  border-radius: var(--radius-pill);
  padding: 2px 8px;
}
.wg-progress-meta {
  margin-left: auto;
  display: flex;
  gap: 12px;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}

.wg-console {
  height: 320px;
}
.wg-console :deep(.wf-console) {
  background: var(--bg-layer-1);
}

.wg-auto {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-body);
  color: var(--text-secondary);
}
.wg-auto-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--accent);
  animation: wg-breathe var(--anim-breathe) var(--ease-enter) infinite;
}

@keyframes wg-breathe {
  0% {
    box-shadow: 0 0 0 0 color-mix(in srgb, var(--accent) 45%, transparent);
  }
  70% {
    box-shadow: 0 0 0 6px color-mix(in srgb, var(--accent) 0%, transparent);
  }
  100% {
    box-shadow: 0 0 0 0 transparent;
  }
}

@media (prefers-reduced-motion: reduce) {
  .wg-chip,
  .wg-progress-dot,
  .wg-auto-dot {
    transition: none;
    animation: none;
  }
}
</style>
