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
  <div class="init-console">
    <!-- ===== 顶部工具卡：世界名 + 结论 + 总进度 + 操作 ===== -->
    <section class="ic-toolbar">
      <header class="ic-hero">
        <div class="ic-hero-main">
          <p class="ic-eyebrow">{{ eyebrow }}</p>
          <h2 class="ic-title">{{ worldName || '这个世界' }}</h2>
          <p class="ic-sub">{{ statusText }}</p>
        </div>
        <div class="ic-hero-side">
          <div class="ic-percent" :class="{ 'is-done': complete }">
            <span class="ic-percent-num">{{ percent }}</span><span class="ic-percent-unit">%</span>
          </div>
          <div class="ic-hero-progress">
            <PixelProgress :percentage="percent" :rows="3" :pixel="5" label="世界初始化进度" />
            <p class="ic-hero-meta">
              必需步骤 {{ requiredDone }}/{{ requiredTotal }}
              <template v-if="state.running.value && state.runElapsedText.value">
                · 已用 {{ state.runElapsedText.value }}</template
              >
            </p>
          </div>
        </div>
      </header>

      <!-- ===== 操作条：开始 / 暂停 / 继续 / 进入世界 ===== -->
      <div class="ic-actions">
        <div class="ic-actions-left">
          <el-button
            v-if="!state.running.value && !complete"
            type="primary"
            size="large"
            :loading="starting"
            @click="startOrResume"
          >
            <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;{{ primaryActionLabel }}
          </el-button>
          <el-button v-if="state.running.value" size="large" :disabled="state.paused.value" @click="onPause">
            <el-icon><HIcon name="VideoPause" /></el-icon>&nbsp;{{ state.paused.value ? '正在暂停…' : '暂停' }}
          </el-button>
          <el-button v-if="!state.running.value" size="large" :loading="state.loading.value" @click="onRefresh">
            <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;刷新状态
          </el-button>
        </div>
        <div class="ic-actions-right">
          <label v-if="state.started.value && !state.running.value" class="ic-rebuild">
            <el-switch v-model="state.options.rebuild" size="small" />
            <span>全量重建</span>
          </label>
          <span v-if="state.running.value" class="ic-hint"> 当前步骤跑完才会暂停 </span>
        </div>
      </div>
    </section>

    <!-- ===== 主体：阶段轴 + 当前段详情 + 日志 ===== -->
    <div class="ic-body">
      <aside class="ic-rail">
        <h3 class="ic-rail-title">创建流程</h3>
        <p class="ic-rail-tip">5 段 11 步，按顺序执行</p>
        <InitStageRail
          :stages="INIT_STAGES"
          :states="state.stageStates.value"
          :active-key="state.activeStageKey.value"
          @select="onSelectStage"
        />
      </aside>

      <section class="ic-main">
        <!-- 完成摘要 -->
        <div v-if="complete && !state.running.value && !inspecting" class="ic-card ic-finish">
          <div class="ic-finish-head">
            <span class="ic-finish-badge"><HIcon name="Check" /></span>
            <div>
              <h3>世界已就绪</h3>
              <p>必需步骤已完成{{ degraded ? '，部分可选内容未生成（不影响世界运行）' : '' }}</p>
            </div>
          </div>
          <ul class="ic-summary">
            <li v-for="item in summaryItems" :key="item.label">
              <span class="ic-summary-num">{{ item.value }}</span>
              <span class="ic-summary-label">{{ item.label }}</span>
            </li>
          </ul>
          <div class="ic-finish-ops">
            <el-button type="primary" size="large" @click="emit('enter-world')">
              进入世界&nbsp;<el-icon><HIcon name="ArrowRight" /></el-icon>
            </el-button>
            <el-button size="large" @click="inspectStage(INIT_STAGES[INIT_STAGES.length - 1].key)"
              >查看生成结果</el-button
            >
          </div>
        </div>

        <!-- 当前段详情 -->
        <div v-else class="ic-card ic-stage">
          <header class="ic-stage-head">
            <div class="ic-stage-title">
              <span class="ic-stage-idx">{{ activeStageIndex + 1 }}</span>
              <div>
                <h3>{{ state.activeStage.value.name }}</h3>
                <p>{{ state.activeStage.value.subtitle }}</p>
              </div>
            </div>
            <span class="ic-stage-state" :class="`is-${activeStageState}`">{{
              STAGE_STATE_TEXT[activeStageState] || ''
            }}</span>
            <el-button v-if="complete" size="small" text class="ic-back-summary" @click="inspecting = false">
              返回摘要
            </el-button>
          </header>

          <ol class="ic-steps">
            <li v-for="step in activeSteps" :key="step.code" class="ic-step" :class="`is-${stepState(step.code)}`">
              <span class="ic-step-dot" aria-hidden="true">
                <HIcon v-if="stepState(step.code) === 'done'" name="Check" />
                <span v-else-if="stepState(step.code) === 'running'" class="ic-step-spin" />
              </span>
              <div class="ic-step-main">
                <div class="ic-step-line">
                  <span class="ic-step-label">{{ step.label }}</span>
                  <span v-if="step.optional" class="ic-step-tag">可选</span>
                  <span class="ic-step-state">{{ STEP_STATE_TEXT[stepState(step.code)] }}</span>
                  <span v-if="stepCount(step.code)" class="ic-step-count">{{ stepCount(step.code) }}</span>
                </div>
                <p class="ic-step-hint">{{ step.hint }}</p>
                <!-- 当前步骤的子进度：AI 长任务靠它证明「还在动」 -->
                <div v-if="stepState(step.code) === 'running' && subProgress" class="ic-sub">
                  <div class="ic-sub-bar">
                    <span :style="{ width: subPercent + '%' }" />
                  </div>
                  <span class="ic-sub-text"
                    >{{ subProgress.label }} {{ subProgress.current
                    }}<template v-if="subProgress.total">/{{ subProgress.total }}</template></span
                  >
                </div>
                <p v-if="stepMessage(step.code)" class="ic-step-msg">{{ stepMessage(step.code) }}</p>
              </div>
              <div class="ic-step-ops">
                <button
                  v-if="!state.running.value && stepState(step.code) !== 'running'"
                  type="button"
                  class="ic-mini-btn"
                  :disabled="state.running.value"
                  @click="onRerun(step.code)"
                >
                  {{ stepState(step.code) === 'done' ? '重做' : '执行' }}
                </button>
                <button
                  v-if="
                    !state.running.value &&
                    step.optional &&
                    stepState(step.code) !== 'done' &&
                    stepState(step.code) !== 'skipped'
                  "
                  type="button"
                  class="ic-mini-btn is-ghost"
                  @click="onSkip(step.code)"
                >
                  跳过
                </button>
              </div>
            </li>
          </ol>
        </div>

        <!-- 日志：没有日志又不在运行时整块不渲染（回到已完成的世界时不该留一块空面板） -->
        <InitLogPanel
          v-if="state.running.value || state.logs.value.length"
          class="ic-log"
          :logs="state.logs.value"
          :running="state.running.value"
          :elapsed="state.runElapsedText.value"
          @clear="state.clearLogs"
        />
      </section>
    </div>
  </div>
</template>

<script setup>
/**
 * 世界初始化控制台（新建世界的收尾阶段与「继续初始化」页共用的唯一视图）。
 *
 * <p><b>它解决什么问题</b>：改前初始化页是「10 步竖排清单 + 每步一颗执行按钮」，
 * 用户必须理解 11 个内部步骤的含义与前后依赖，还要反复点按钮；而真正的用户问题只有三个——
 * 「现在到哪了」「还要多久」「好了没有」。这里把 11 步合并成 5 段、把逐点点按钮换成
 * 一键串行（可暂停），并把日志做成可筛选的明细，用户只需要看进度和结果。</p>
 *
 * <p><b>为什么不把执行逻辑写在组件里</b>：运行编排在 {@link useWorldInitRun}，
 * 本组件只做「显示 + 把用户操作转成调用」。新建世界页与初始化页因此共享同一套
 * 行为，不会出现两个入口的暂停/跳过语义不一致。</p>
 */
import { computed, onMounted, ref } from 'vue'
import { gridFx } from '@/shared/components/gridFx'
import PixelProgress from '@/shared/components/PixelProgress.vue'
import InitStageRail from './InitStageRail.vue'
import InitLogPanel from './InitLogPanel.vue'
import { INIT_STAGES, INIT_STEP_META, stepsOfStage } from './stages'
import { useWorldInitRun } from './useWorldInitRun'

const props = defineProps({
  /** 项目（世界）ID */
  projectId: { type: Number, required: true },
  /** 世界名（页头展示） */
  worldName: { type: String, default: '' },
  /** 头部小标题（新建完成 vs 继续初始化） */
  eyebrow: { type: String, default: '世界创建' },
  /** 是否挂载后立即开始 */
  autoStart: { type: Boolean, default: false },
  /** 世界规模与可选步骤的初始值 */
  initialOptions: { type: Object, default: null },
  /** 未开始时的主按钮文案 */
  startLabel: { type: String, default: '开始创建世界' },
  /** 已有部分结果时的主按钮文案 */
  resumeLabel: { type: String, default: '继续创建世界' }
})

const emit = defineEmits(['enter-world', 'completed'])

const state = useWorldInitRun({
  projectId: () => props.projectId,
  onComplete: () => emit('completed')
})

/** 开始按钮的加载态（只覆盖「点击 → 状态读取完成」这一小段） */
const starting = ref(false)

/** 完成态下是否正在「回看某一段的产物」（false = 展示完成摘要） */
const inspecting = ref(false)

// 把外部传入的规模参数灌进编排（存在才覆盖，避免把默认值冲成 undefined）
if (props.initialOptions) {
  Object.keys(state.options).forEach((key) => {
    if (props.initialOptions[key] !== undefined) state.options[key] = props.initialOptions[key]
  })
}

// ==================== 派生显示 ====================

/** 步骤状态文案 */
const STEP_STATE_TEXT = {
  done: '已完成',
  skipped: '已跳过',
  failed: '失败',
  running: '进行中',
  ready: '待执行',
  pending: '未开始'
}

/** 阶段状态文案 */
const STAGE_STATE_TEXT = {
  done: '已完成',
  running: '进行中',
  failed: '有失败',
  ready: '部分完成',
  pending: '未开始'
}

/** 当前阶段的序号（0 基） */
const activeStageIndex = computed(() => INIT_STAGES.findIndex((s) => s.key === state.activeStageKey.value))

/** 当前阶段的状态 */
const activeStageState = computed(
  () => state.stageStates.value.find((s) => s.key === state.activeStageKey.value)?.state || 'pending'
)

/** 当前阶段的步骤清单（带文案） */
const activeSteps = computed(() => stepsOfStage(state.activeStage.value))

/** 当前步骤的子进度（后端 progress 事件：如「普通居民 3/5」） */
const subProgress = computed(() => state.subProgress.value)

/** 子进度百分比 */
const subPercent = computed(() => {
  const p = subProgress.value
  if (!p || !p.total) return 0
  return Math.min(100, Math.round((p.current / p.total) * 100))
})

/** 是否全部完成 */
const complete = computed(() => state.complete.value)

/** 总进度百分比（必需步骤口径） */
const percent = computed(() => state.percent.value)

/** 是否「降级完成」（必需齐了、可选没齐） */
const degraded = computed(() => !!state.status.value?.degraded)

/** 状态结论文案 */
const statusText = computed(() => {
  const s = state.status.value
  if (!s) return '正在读取世界状态…'
  if (state.running.value && state.currentStep.value) {
    return `正在执行「${state.currentStep.value.label}」${state.activeStage.value ? ` · ${state.activeStage.value.name}` : ''}`
  }
  if (s.complete) return degraded.value ? '初始化已完成（部分可选内容未生成）' : '初始化已完成'
  if (state.paused.value) return `已暂停 · 下一步是「${nextStepLabel.value}」`
  if (s.initialized) return `进行中 · 下一步是「${nextStepLabel.value}」`
  return '还没有开始，点按钮一次跑完'
})

/** 下一步的步骤名（空闲时告诉用户「按下去会发生什么」） */
const nextStepLabel = computed(() => {
  for (const stage of INIT_STAGES) {
    for (const code of stage.steps) {
      const step = state.stepMap.value.get(code)
      const settled = step && (step.status === 'DONE' || step.status === 'SKIPPED' || step.satisfied === true)
      if (!settled) return INIT_STEP_META[code]?.label || stage.name
    }
  }
  return '进入世界'
})

/** 主按钮文案：未开始=开始创建；部分完成=继续创建 */
const primaryActionLabel = computed(() => (state.started.value ? props.resumeLabel : props.startLabel))

/** 完成摘要条目（只列真正有数的项，避免一排 0 打击用户） */
const summaryItems = computed(() => {
  const s = state.summary.value
  return [
    { label: '地点', value: s.locations },
    { label: '核心角色', value: s.cast },
    { label: '角色档案', value: s.cards },
    { label: '普通居民', value: s.npcs },
    { label: '关系', value: s.relations }
  ].filter((item) => Number(item.value) > 0)
})

/** 必需步骤完成数（页头计数） */
const requiredDone = computed(() => state.status.value?.requiredDoneCount || 0)
const requiredTotal = computed(() => state.status.value?.requiredTotalCount || 6)

// ==================== 交互 ====================

function stepState(code) {
  const step = state.stepMap.value.get(code)
  if (!step) return 'pending'
  if (state.currentStepCode.value === code) return 'running'
  if (step.status === 'FAILED') return 'failed'
  if (step.status === 'SKIPPED') return 'skipped'
  if (step.status === 'DONE' || step.satisfied === true) return 'done'
  return 'pending'
}

function stepMessage(code) {
  const step = state.stepMap.value.get(code)
  const msg = step?.message
  if (!msg) return ''
  // 后端把耗时拼在消息末尾，这里只显示面向用户的结论，避免一行里两个括号
  return String(msg).replace(/（\d+ms）$/, '')
}

function stepCount(code) {
  const n = Number(state.stepMap.value.get(code)?.itemCount || 0)
  return n > 0 ? `${n} 项` : ''
}

/** 点击阶段轴：只切换查看，不改变执行顺序 */
function onSelectStage(key) {
  state.activeStageKey.value = key
  // 完成态默认展示「世界已就绪」摘要；点阶段轴即表示想看这一段生成了什么
  if (complete.value) inspecting.value = true
}

/** 完成卡里的「看看生成了什么」：跳到指定阶段并切到明细 */
function inspectStage(key) {
  onSelectStage(key)
}

/**
 * 开始 / 继续。
 *
 * <p>「继续」从第一个未完成的阶段开始跑：已完成阶段不会重跑，省掉重复的 AI 花费；
 * 用户想重来某段，可以在该步骤行上点「重做」或打开「全量重建」。</p>
 */
async function startOrResume() {
  if (state.running.value) return
  starting.value = true
  // 不 await 整轮运行：run() 会同步立起「运行中」，按钮随即可切换成暂停视图；
  // 这里只等状态读取与第一个步骤发起，避免按钮在十几分钟里一直转圈。
  const running$ = state.run({ fromStage: state.complete.value ? INIT_STAGES[0].key : state.nextStageKey.value })
  starting.value = false
  await running$
  // 单步完成的落点反馈：在「刚刚完成的那一段」上撒一小片方块
  gridFx.burstAt('.rail-item.is-done', 10)
}

function onPause() {
  state.pause()
}

async function onRefresh() {
  await state.load()
}

/** 重做某一步（强制重建该步数据） */
async function onRerun(code) {
  await state.rerunStep(code)
}

/** 跳过可选步骤 */
async function onSkip(code) {
  await state.skip(code)
}

onMounted(async () => {
  await state.load(true)
  if (props.autoStart && !state.complete.value) {
    await startOrResume()
  }
})

defineExpose({
  /** 运行编排的全部状态与方法（父级据此在阶段之外控制） */
  state,
  /** 主动开始（新建世界页在第 3 步点「开始创建」时调用） */
  start: startOrResume,
  pause: onPause
})
</script>

<style scoped>
/* 控制台撑满所在页面：顶部工具卡按内容高度，主体栅格吃满剩余高度，
   卡片底边贴到可用最低处；超高内容在卡内滚动，页面本身不滚动 */
.init-console {
  display: flex;
  flex-direction: column;
  gap: 14px;
  width: 100%;
  flex: 1 1 auto;
  min-height: 0;
}

/* ===== 顶部工具卡（标题 + 进度 + 操作）：单独成卡，避免正文压在动态背景上 ===== */
.ic-toolbar {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 18px 14px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
}

/* ===== 头部 ===== */
.ic-hero {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--border-l1);
}
.ic-hero-main {
  min-width: 0;
}
.ic-eyebrow {
  margin: 0 0 6px;
  font-size: 0.74rem;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--text-tertiary);
}
.ic-title {
  margin: 0;
  font-size: 1.5rem;
  line-height: 1.25;
  font-weight: 700;
  color: var(--text-primary);
}
.ic-sub {
  margin: 6px 0 0;
  font-size: 0.86rem;
  color: var(--text-regular);
  line-height: 1.6;
}
.ic-hero-side {
  display: flex;
  align-items: center;
  gap: 16px;
  flex: 0 0 auto;
}
.ic-percent {
  display: flex;
  align-items: baseline;
  gap: 2px;
  color: var(--accent-text);
  font-variant-numeric: tabular-nums;
}
.ic-percent.is-done {
  color: var(--state-success);
}
.ic-percent-num {
  font-size: 2rem;
  font-weight: 700;
  line-height: 1;
}
.ic-percent-unit {
  font-size: 0.9rem;
  font-weight: 600;
}
.ic-hero-progress {
  width: 220px;
}
.ic-hero-meta {
  margin: 8px 0 0;
  font-size: 0.74rem;
  color: var(--text-tertiary);
  text-align: right;
  font-variant-numeric: tabular-nums;
}

/* ===== 操作条 ===== */
.ic-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.ic-actions-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.ic-actions-right {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 14px;
}
.ic-rebuild {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 0.78rem;
  color: var(--text-secondary);
  cursor: pointer;
}
.ic-hint {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

/* ===== 主体栅格：左右两列同高，底部对齐 ===== */
.ic-body {
  display: grid;
  grid-template-columns: 248px minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  gap: 16px;
  align-items: stretch;
  flex: 1 1 auto;
  min-height: 0;
}
.ic-rail {
  min-width: 0;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 12px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
}
.ic-rail-title {
  margin: 0;
  font-size: 0.86rem;
  font-weight: 700;
  color: var(--text-primary);
}
.ic-rail-tip {
  margin: 4px 0 10px;
  font-size: 0.72rem;
  color: var(--text-tertiary);
}
.ic-main {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
  min-height: 0;
}

/* ===== 卡片通用 ===== */
.ic-card {
  padding: 16px 18px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
}
/* 当前段 / 完成摘要吃满剩余高度：内容短就留白在卡内，不缩边 */
.ic-stage,
.ic-finish {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}

/* ===== 当前段 ===== */
.ic-stage-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--border-l1);
}
.ic-stage-title {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}
.ic-stage-title h3 {
  margin: 0;
  font-size: 1rem;
  color: var(--text-primary);
}
.ic-stage-title p {
  margin: 2px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
}
.ic-stage-idx {
  flex: 0 0 auto;
  width: 26px;
  height: 26px;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: 0.78rem;
  font-weight: 700;
}
.ic-stage-state {
  flex: 0 0 auto;
  font-size: 0.74rem;
  padding: 2px 9px;
  border-radius: 999px;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
}
.ic-stage-state.is-done {
  color: var(--state-success);
  background: var(--state-success-bg);
}
.ic-stage-state.is-running {
  color: var(--accent-text);
  background: var(--accent-soft);
}
.ic-stage-state.is-failed {
  color: var(--state-error);
  background: var(--state-danger-bg);
}
.ic-back-summary {
  margin-left: 6px;
}

/* 步骤行 */
.ic-steps {
  list-style: none;
  margin: 12px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.ic-step {
  display: grid;
  grid-template-columns: 20px minmax(0, 1fr) auto;
  gap: 10px;
  padding: 10px 8px;
  border-radius: 8px;
  transition: background 0.16s ease;
}
.ic-step:hover {
  background: var(--bg-hover);
}
.ic-step.is-done .ic-step-label {
  color: var(--text-regular);
}
.ic-step.is-running {
  background: var(--accent-softer);
}
.ic-step-dot {
  width: 18px;
  height: 18px;
  margin-top: 1px;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid var(--border-l2);
  color: #fff;
}
.ic-step.is-done .ic-step-dot {
  background: var(--state-success);
  border-color: var(--state-success);
}
.ic-step.is-failed .ic-step-dot {
  background: var(--state-error);
  border-color: var(--state-error);
}
.ic-step.is-skipped .ic-step-dot {
  border-color: var(--state-warn);
}
.ic-step-dot :deep(svg) {
  width: 11px;
  height: 11px;
}
.ic-step-spin {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  border: 2px solid var(--accent);
  border-top-color: transparent;
  animation: ic-spin 0.9s linear infinite;
}
.ic-step-main {
  min-width: 0;
}
.ic-step-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.ic-step-label {
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-primary);
}
.ic-step-tag {
  font-size: 0.68rem;
  color: var(--text-secondary);
  background: var(--bg-layer-3);
  border-radius: 4px;
  padding: 0 5px;
}
.ic-step-state {
  font-size: 0.72rem;
  color: var(--text-tertiary);
}
.ic-step.is-done .ic-step-state {
  color: var(--state-success);
}
.ic-step.is-failed .ic-step-state {
  color: var(--state-error);
}
.ic-step-count {
  margin-left: auto;
  font-size: 0.72rem;
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}
.ic-step-hint {
  margin: 3px 0 0;
  font-size: 0.78rem;
  line-height: 1.6;
  color: var(--text-tertiary);
}
.ic-step-msg {
  margin: 6px 0 0;
  font-size: 0.78rem;
  line-height: 1.6;
  color: var(--text-regular);
  padding-left: 10px;
  border-left: 2px solid var(--border-l2);
}
.ic-step-ops {
  display: flex;
  align-items: center;
  gap: 6px;
}
.ic-mini-btn {
  border: 1px solid var(--border-l2);
  background: var(--bg-layer-1);
  color: var(--text-secondary);
  font-size: 0.74rem;
  padding: 3px 10px;
  border-radius: 999px;
  cursor: pointer;
  transition:
    color 0.16s ease,
    border-color 0.16s ease,
    background 0.16s ease;
}
.ic-mini-btn:hover {
  color: var(--accent-text);
  border-color: var(--accent-border);
}
.ic-mini-btn.is-ghost {
  border-color: transparent;
}
.ic-mini-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

/* 子进度条 */
.ic-sub {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}
.ic-sub-bar {
  flex: 1;
  height: 4px;
  border-radius: 2px;
  background: var(--bg-layer-3);
  overflow: hidden;
}
.ic-sub-bar span {
  display: block;
  height: 100%;
  border-radius: 2px;
  background: var(--accent);
  transition: width 0.3s cubic-bezier(0.22, 0.8, 0.3, 1);
}
.ic-sub-text {
  font-size: 0.72rem;
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

/* ===== 完成摘要 ===== */
.ic-finish-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}
.ic-finish-badge {
  width: 34px;
  height: 34px;
  flex: 0 0 auto;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  background: var(--state-success);
  color: #fff;
}
.ic-finish-badge :deep(svg) {
  width: 18px;
  height: 18px;
}
.ic-finish-head h3 {
  margin: 0;
  font-size: 1.06rem;
  color: var(--text-primary);
}
.ic-finish-head p {
  margin: 4px 0 0;
  font-size: 0.84rem;
  line-height: 1.65;
  color: var(--text-regular);
}
.ic-summary {
  list-style: none;
  margin: 16px 0 0;
  padding: 12px 0 0;
  border-top: 1px dashed var(--border-l1);
  display: flex;
  flex-wrap: wrap;
  gap: 10px 28px;
}
.ic-summary li {
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.ic-summary-num {
  font-size: 1.3rem;
  font-weight: 700;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.ic-summary-label {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}
.ic-finish-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 18px;
  flex-wrap: wrap;
}

/* 日志区：有内容才渲染，固定占主体下方一段高度（不随行数伸缩） */
.ic-log {
  flex: 0 0 38%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.ic-log :deep(.lp-body) {
  max-height: none;
  min-height: 0;
}

@keyframes ic-spin {
  to {
    transform: rotate(360deg);
  }
}

/* 窄屏：阶段轴压到正文上方。
   grid 轨道必须写 minmax(0,1fr) 且子项 min-width:0 —— 否则横向阶段轴的
   min-content（5 段 × 180px）会把整条轨道撑到 966px，卡片直接被外壳裁掉。 */
@media (max-width: 900px) {
  /* 单列：阶段轴在上、正文在下，两段都按内容高度排，整体交给主体区自己滚动（外壳不滚动）。
     栅格改纵向 flex 而不是压扁格子 —— 否则正文卡会被挤到几百像素、内部再长出第二条滚动条 */
  .ic-body {
    display: flex;
    flex-direction: column;
    grid-template-columns: none;
    grid-template-rows: none;
    overflow-y: auto;
  }
  .ic-rail {
    flex: 0 0 auto;
    overflow: visible;
  }
  .ic-main {
    flex: 0 0 auto;
  }
  .ic-stage,
  .ic-finish {
    flex: 0 0 auto;
    overflow: visible;
  }
  .ic-log {
    flex: 0 0 auto;
    height: 320px;
  }
  .ic-hero {
    flex-direction: column;
    align-items: flex-start;
  }
  .ic-hero-side {
    width: 100%;
    justify-content: flex-start;
    flex-wrap: wrap;
    gap: 10px 16px;
  }
  .ic-hero-progress {
    width: min(320px, 60%);
  }
}

/* 平板/手机竖屏：进度区整行排开，按钮铺满，摘要两列 */
@media (max-width: 560px) {
  .ic-toolbar {
    padding: 14px 14px 12px;
  }
  .ic-card {
    padding: 14px;
  }
  .ic-hero-side {
    flex-direction: column;
    align-items: flex-start;
  }
  .ic-hero-progress {
    width: 100%;
  }
  .ic-hero-meta {
    text-align: left;
  }
  .ic-actions-left {
    width: 100%;
  }
  .ic-actions-left :deep(.el-button) {
    flex: 1 1 auto;
  }
  .ic-actions-right {
    margin-left: 0;
    width: 100%;
    justify-content: space-between;
  }
  .ic-summary {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px 16px;
  }
  .ic-finish-ops :deep(.el-button) {
    flex: 1 1 auto;
    margin-left: 0;
  }
  .ic-step {
    grid-template-columns: 20px minmax(0, 1fr);
  }
  .ic-step-ops {
    grid-column: 2;
    justify-content: flex-end;
  }
  .ic-step-count {
    margin-left: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .ic-step-spin {
    animation: none;
    border-top-color: var(--accent);
    opacity: 0.6;
  }
  .ic-sub-bar span {
    transition: none;
  }
  .ic-step {
    transition: none;
  }
}
</style>
