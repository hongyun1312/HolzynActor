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
    <!-- ==================== 一、创意输入 ==================== -->
    <template v-if="mode === 'form'">
      <div v-if="apiReady === false" class="wg-api">
        <div class="wg-api-text">
          <strong>还没接入 AI</strong>
          <span>创意发散需要文本模型，接入后即可开始。</span>
        </div>
        <div class="wg-api-ops">
          <el-button size="small" type="primary" @click="goConfigApi">去配置 API</el-button>
          <el-button size="small" :loading="apiChecking" @click="checkApiReady">我已配置</el-button>
        </div>
      </div>

      <div class="wg-form">
        <div class="wg-field">
          <div class="wg-label">
            <span>题材创意</span>
            <span class="wg-label-tip">一段话说明世界与冲突</span>
          </div>
          <el-input
            v-model="form.premise"
            type="textarea"
            :rows="6"
            :autosize="{ minRows: 5, maxRows: 14 }"
            maxlength="2000"
            show-word-limit
            resize="none"
            placeholder="例：灵气循雾脉流转的架空大陆，宗门垄断修炼资源，凡人在雾海中挣扎求生。帝国与宗门维持着脆弱的同盟，而雾脉正在枯竭……"
          />
        </div>

        <div class="wg-field">
          <div class="wg-label">
            <span>题材类型</span>
            <span class="wg-label-tip">影响生成口径</span>
          </div>
          <div class="wg-chips" role="radiogroup" aria-label="题材类型">
            <button
              v-for="c in categories"
              :key="c.code"
              type="button"
              class="wg-chip"
              :class="{ 'is-on': form.genre === c.label }"
              role="radio"
              :aria-checked="form.genre === c.label"
              @click="form.genre = c.label"
            >
              {{ c.label }}
            </button>
          </div>
        </div>

        <div class="wg-field">
          <div class="wg-label">
            <span>世界名</span>
            <span class="wg-label-tip">{{ WORLD_NAME_MAX }} 字以内</span>
          </div>
          <el-input
            v-model="form.projectName"
            :maxlength="WORLD_NAME_MAX"
            show-word-limit
            clearable
            placeholder="留空由 AI 起名"
          />
        </div>

        <button type="button" class="wg-advanced-toggle" @click="showAdvanced = !showAdvanced">
          <HIcon :name="showAdvanced ? 'Fold' : 'Expand'" />
          <span>高级选项</span>
          <span class="wg-advanced-hint">{{ showAdvanced ? '收起' : '输出语言 / 工作流模板' }}</span>
        </button>
        <div v-if="showAdvanced" class="wg-advanced">
          <div class="wg-field">
            <div class="wg-label"><span>输出语言</span></div>
            <el-input v-model="form.language" placeholder="默认中文" maxlength="20" style="width: 220px" />
          </div>
          <div class="wg-field">
            <div class="wg-label"><span>工作流模板</span></div>
            <el-select
              v-model="form.workflowCode"
              class="wg-workflow"
              :disabled="workflows.length === 0"
              placeholder="选择生成工作流"
            >
              <el-option
                v-for="w in workflows"
                :key="w.code"
                :label="`${w.name}（${w.nodeCount} 节点）`"
                :value="w.code"
              />
            </el-select>
          </div>
        </div>
      </div>

      <!-- 提交入口固定放在表单末尾：嵌入向导时也保留（向导不再重复画一颗主按钮） -->
      <div class="wg-submit">
        <el-button type="primary" size="large" :loading="submitting" :disabled="!canSubmit" @click="doSubmit">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;生成世界观
        </el-button>
      </div>
    </template>

    <!-- ==================== 二、生成进度 ==================== -->
    <template v-else-if="mode === 'console'">
      <div class="wg-progress">
        <div class="wg-progress-head">
          <div class="wg-progress-title">
            <span class="wg-progress-dot" :class="{ 'is-live': !taskSettled }" />
            <strong>{{ taskStatusText || '正在生成' }}</strong>
            <span v-if="taskSettled && preview" class="wg-progress-done">世界观已生成</span>
          </div>
          <div class="wg-progress-meta">
            <span v-if="task">Token {{ task.tokenIn || 0 }}/{{ task.tokenOut || 0 }}</span>
            <span v-if="task">耗时 {{ fmtMs(task.durationMs) }}</span>
          </div>
          <el-button v-if="!busy && taskSettled && !props.embedded" size="small" @click="backToForm">
            返回修改
          </el-button>
        </div>

        <WorldgenNodeList title="生成步骤" tip="按顺序执行" :nodes="displayNodes" />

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
          <span>{{ preview ? '正在进入设定确认…' : '正在整理结果…' }}</span>
        </div>
      </div>
    </template>

    <!-- ==================== 三、完整项目流水线（独立使用） ==================== -->
    <template v-else>
      <div class="wg-progress-head">
        <div class="wg-progress-title">
          <strong>完整项目生成</strong>
          <span class="wg-progress-done">{{ pipelineStatusText }}</span>
        </div>
      </div>
      <WorldgenNodeList
        title="生成链路"
        tip="按顺序自动执行"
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
 * 创意发散生成面板。
 *
 * <p>职责：把「一段创意」变成「可编辑的 6 维世界观」——提交时自动建一个草稿世界，
 * 再创建工作流任务，并在面板内实时展示节点进度与后端日志；生成完成后把产物交回父级
 * （新建世界向导会把分节回填到世界设定表单，让用户逐节修改后统一落库）。</p>
 *
 * <p><b>交互口径</b>：嵌入模式下不出现「确认落库」——落库由父级在用户改完设定后统一触发，
 * 避免 AI 产物覆盖用户手改。生成完成后面板会自动把结果交出去（父级负责切换阶段），
 * 用户不需要再点一次「用这份世界观继续」。</p>
 */
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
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
import WorkflowConsole from './WorkflowConsole.vue'
import WorldgenNodeList from './WorldgenNodeList.vue'
import WorldgenFailureCard from './WorldgenFailureCard.vue'
import WorldgenArtifactsPreview from './WorldgenArtifactsPreview.vue'
import { useWorldgenSSE } from './useWorldgenSSE'

const router = useRouter()

const props = defineProps({
  /** true=由父级向导接管后续（隐藏预览确认，产出后自动交回父级） */
  embedded: { type: Boolean, default: false }
})

const emit = defineEmits(['open-settings', 'generated'])

// ==================== 表单 ====================
const mode = ref('form')
const form = reactive({
  projectName: '',
  premise: '',
  genre: '',
  language: '中文',
  workflowCode: '',
  mode: 'worldview_only'
})
const workflows = ref([])
const showAdvanced = ref(false)

/** 题材类型兜底清单（接口不可用时仍能选，避免下拉空白） */
const CATEGORY_FALLBACK = [
  { code: 'qihuan', label: '奇幻' },
  { code: 'kehuan', label: '科幻' },
  { code: 'dushi', label: '都市' },
  { code: 'lishi', label: '历史' },
  { code: 'moshi', label: '末世' },
  { code: 'xianxia', label: '仙侠' },
  { code: 'richang', label: '日常' },
  { code: 'xuanyi', label: '悬疑' }
]
const categories = ref(CATEGORY_FALLBACK)
const apiReady = ref(null)
const apiChecking = ref(false)
const submitting = ref(false)

// ==================== 控制台状态 ====================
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

/** 任务是否已经有终态（成功/中断/取消），用于头部文案与「已生成」徽标 */
const taskSettled = computed(() => ['succeeded', 'failed', 'canceled'].includes(task.value?.status))
/** 已自动交回父级过一次（防止 watch 抖动重复 emit） */
let adopted = false

const canSubmit = computed(() => !!(form.premise.trim() && form.genre.trim()) && !submitting.value)

const taskStatusText = computed(() => {
  const s = task.value?.status
  if (s === 'succeeded') return '生成完成'
  if (s === 'failed') return '生成中断'
  if (s === 'canceled') return '已取消'
  return '正在生成世界观'
})

// ==================== 生命周期 ====================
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
    /* 保留兜底清单 */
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
  if (/未配置|没有可用的|请先.*API/.test(msg)) {
    apiReady.value = false
    ElMessageBox.confirm(
      `${msg}\n\n是否现在去「设置 → API 配置」添加用户级 API？配置后可返回本页继续。`,
      '需要配置 AI API',
      {
        confirmButtonText: '去配置 API',
        cancelButtonText: '稍后再说',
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
    if (!form.workflowCode && workflows.value.length) form.workflowCode = workflows.value[0].code
  } catch (_) {
    workflows.value = []
  }
}

// ==================== 提交生成 ====================
async function doSubmit() {
  if (!form.premise.trim()) return ElMessage.warning('请先写下这个世界的创意')
  if (!form.genre.trim()) return ElMessage.warning('请选择题材类型')
  if (!form.workflowCode) return ElMessage.warning('请选择工作流模板')
  submitting.value = true
  try {
    const name = form.projectName.trim() || deriveProjectName()
    const proj = await createProject({
      name,
      code: null,
      summary: `由「创意发散」创建：${form.genre.trim()} · ${form.premise.trim().slice(0, 60)}`
    })
    projectId.value = proj?.id
    projectName.value = proj?.name || name
    await ensureWorldOpen(proj.id)
    const res = await createWorldgenTask({
      projectId: proj.id,
      workflowCode: form.workflowCode,
      inputs: {
        premise: form.premise.trim(),
        genre: form.genre.trim(),
        language: form.language.trim() || '中文'
      },
      mode: 'worldview_only'
    })
    taskId.value = res.taskId
    const wf = workflows.value.find((w) => w.code === form.workflowCode)
    workflowName.value = wf?.name || form.workflowCode
    // 节点定义用于「尚未执行的节点」占位显示真实阶段名，缺了会退化成一排「等待执行」
    workflowNodeCount.value = wf?.nodeCount || 0
    workflowNodes.value = wf?.nodes || []
    mode.value = 'console'
    await nextTick()
    startConsole()
    startAdoptWatch()
  } catch (e) {
    handleApiError(e, '提交失败')
  } finally {
    submitting.value = false
  }
}

/** 未填世界名时的临时名：{题材}·{创意前 20 字}（AI 起名后会被覆盖） */
function deriveProjectName() {
  const g = (form.genre.trim() || '世界观').slice(0, 50)
  const p = form.premise.trim().replace(/\s+/g, '')
  const head = Array.from(p).slice(0, 20).join('') || '创意发散'
  return `${g}·${head}`
}

// ==================== 失败节点 ====================
async function doRetry(node) {
  try {
    await ElMessageBox.confirm(
      `确认重试「${node.label}」？\n\n将重新执行该节点及其后续节点；已生成的产物会保留。`,
      '重试本节点',
      { confirmButtonText: '重试', cancelButtonText: '取消', type: 'warning' }
    )
  } catch (_) {
    return
  }
  busy.value = true
  try {
    task.value = await retryWorldgenNode(taskId.value, node.nodeId, node.attemptCount)
    taskDone.value = false
    preview.value = null
    pushLog(`[世界观生成] 已发起重试：${node.label}`)
    startPolling()
    subscribeStream()
  } catch (e) {
    handleApiError(e, '重试失败')
  } finally {
    busy.value = false
  }
}

async function doSkip(node) {
  try {
    await ElMessageBox.confirm(
      `确认跳过「${node.label}」？\n\n跳过的若是某个维度，产物将不完整，可能无法预览与落库。`,
      '跳过节点',
      { confirmButtonText: '跳过', cancelButtonText: '取消', type: 'warning' }
    )
  } catch (_) {
    return
  }
  busy.value = true
  try {
    task.value = await skipWorldgenNode(taskId.value, node.nodeId, node.attemptCount)
    taskDone.value = false
    preview.value = null
    pushLog(`[世界观生成] 已跳过：${node.label}`)
    startPolling()
    subscribeStream()
  } catch (e) {
    handleApiError(e, '跳过失败')
  } finally {
    busy.value = false
  }
}

// ==================== 预览 / 落库 ====================
async function loadPreview() {
  if (!taskId.value) return
  previewLoading.value = true
  try {
    preview.value = await fetchWorldgenPreview(taskId.value)
    // 预览一到就尝试交回父级：不依赖「任务状态」与「预览」两个响应式源同时到位的时机
    maybeAutoAdopt()
  } catch (e) {
    preview.value = null
    // 预览失败时也要把「为什么」留给用户：通常是某维度被跳过导致不完整
    ElMessage.warning(e.message || '预览加载失败（可能因某维度被跳过而不完整）')
  } finally {
    previewLoading.value = false
  }
}

/**
 * 嵌入模式下自动把产物交回父级（父级负责切换到「世界观确认」阶段）。
 *
 * <p>做成幂等函数而不是只靠 watcher：预览可能先于任务终态到达、也可能晚于它，
 * 两条时序都要能触发一次且只触发一次（`adopted` 去重）。</p>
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
      `确认把这套世界观写入项目「${projectName.value}」？\n\n会覆盖该项目现有世界观分节（保留历史版本），并合并 ${preview.value?.locations?.length || 0} 处地点。`,
      '确认落库',
      { confirmButtonText: '确认落库', cancelButtonText: '再想想', type: 'info' }
    )
  } catch (_) {
    return
  }
  confirming.value = true
  try {
    const out = await confirmWorldgenTask(taskId.value)
    ElMessage.success(`已落库：地点新增 ${out.locationAdded} 处`)
    router.push(`/world/${projectId.value}/world`)
  } catch (e) {
    handleApiError(e, '落库失败')
  } finally {
    confirming.value = false
  }
}

/**
 * 把已生成的 6 维产物交回父级。
 *
 * <p>嵌入模式下由 watch 自动触发（见下方），独立使用时由预览卡片的「用这份世界观继续」触发。</p>
 */
function emitGenerated() {
  if (!preview.value) {
    ElMessage.warning('预览尚未就绪，请稍等')
    return
  }
  adopted = true
  emit('generated', {
    taskId: taskId.value,
    projectId: projectId.value,
    projectName: projectName.value,
    // 用户手填的世界名优先：父级据此决定是否还要让 AI 起名
    preferredName: form.projectName.trim(),
    preview: preview.value,
    sections: preview.value?.sections || {}
  })
}

// 嵌入模式：任务完成 → 拉预览 → 自动交回父级（用户不必再点一次确认）
watch([taskDone, preview], () => {
  maybeAutoAdopt()
})

// 兜底轮询：万一 SSE/轮询回调没有触达预览（断线重连、回调时序变化），
// 这里每 2 秒补一次「任务成功但还没拉到预览」的情况，保证不会卡在生成界面。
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

/** 供父级在「重新生成」时复位面板 */
defineExpose({ reset: backToForm })
</script>

<style scoped>
.worldgen-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
  width: 100%;
}

/* AI 未接入提示 */
.wg-api {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border: 1px solid color-mix(in srgb, var(--state-warn) 32%, transparent);
  border-radius: var(--radius-md, 12px);
  background: color-mix(in srgb, var(--state-warn) 8%, var(--bg-layer-1));
}
.wg-api-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.wg-api-text strong {
  font-size: 0.86rem;
  color: var(--text-primary);
}
.wg-api-text span {
  font-size: 0.78rem;
  color: var(--text-secondary);
}
.wg-api-ops {
  margin-left: auto;
  display: flex;
  gap: 8px;
}

/* 表单 */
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
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-primary);
}
.wg-label-tip {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

/* 题材胶囊：比下拉更快、更像「选项」而不是「表单字段」 */
.wg-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.wg-chip {
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  color: var(--text-secondary);
  font-size: 0.84rem;
  padding: 6px 16px;
  border-radius: 999px;
  cursor: pointer;
  transition:
    color 0.16s ease,
    border-color 0.16s ease,
    background 0.16s ease,
    transform 0.16s ease;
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

/* 高级选项 */
.wg-advanced-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  border: 0;
  background: transparent;
  padding: 2px 0;
  color: var(--text-secondary);
  font-size: 0.8rem;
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
  font-size: 0.74rem;
}
.wg-advanced {
  display: flex;
  flex-wrap: wrap;
  gap: 18px;
  padding: 4px 0 2px;
}
/* 工作流下拉：桌面固定 320px（避免选中项长短导致跳动），窄屏吃满一行 */
.wg-workflow {
  width: 320px;
  max-width: 100%;
}

/* 提交条贴到面板底部：嵌在撑满的卡片里时按钮落在卡底，不悬在表单中间 */
.wg-submit {
  display: flex;
  justify-content: flex-end;
  margin-top: auto;
}

/* 手机竖屏：主按钮铺满一行，拇指更好点 */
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

/* 进度视图 */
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
  font-size: 0.9rem;
  color: var(--text-primary);
}
.wg-progress-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--text-tertiary);
}
.wg-progress-dot.is-live {
  background: var(--accent);
  animation: wg-breathe 1.6s ease-out infinite;
}
.wg-progress-done {
  font-size: 0.72rem;
  color: var(--state-success);
  background: var(--state-success-bg);
  border-radius: 999px;
  padding: 2px 8px;
}
.wg-progress-meta {
  margin-left: auto;
  display: flex;
  gap: 12px;
  font-size: 0.74rem;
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
  font-size: 0.8rem;
  color: var(--text-secondary);
}
.wg-auto-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--accent);
  animation: wg-breathe 1.6s ease-out infinite;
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
