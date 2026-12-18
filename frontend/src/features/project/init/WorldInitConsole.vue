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
    <!-- Toolbar card: which world and how far it got on the left, progress and actions on the right.
         Only continue (play or pause) and refresh stay as icon buttons, on the row under the bar, with
         required steps left aligned and the buttons right aligned. Three labelled buttons crowded the right
         edge and made the eye bounce between percentage, bar and button text, when this area only really
         carries one readable fact: how far the run has got. -->
    <section class="ic-toolbar">
      <div class="ic-hero-main">
        <div class="ic-title-line">
          <span class="ic-eyebrow">{{ eyebrow || t('init.console.eyebrow') }}</span>
          <h2 class="ic-title">{{ worldName || t('init.console.worldFallback') }}</h2>
        </div>
        <p class="ic-sub">{{ statusText }}</p>
      </div>

      <div class="ic-hero-side">
        <div class="ic-progress-line">
          <span class="ic-percent" :class="{ 'is-done': complete }">
            <span class="ic-percent-num">{{ percent }}</span><span class="ic-percent-unit">%</span>
          </span>
          <div class="ic-hero-progress">
            <PixelProgress :percentage="percent" :rows="3" :pixel="5" :label="t('init.console.progressLabel')" />
            <!-- Row under the bar: required steps on the left, actions on the right -->
            <div class="ic-progress-foot">
              <p class="ic-hero-meta">
                {{ t('init.console.required', { done: requiredDone, total: requiredTotal })
                }}<template v-if="state.running.value && state.runElapsedText.value">
                  · {{ t('init.console.elapsed', { elapsed: state.runElapsedText.value }) }}</template
                >
              </p>
              <div class="ic-actions">
                <button
                  v-if="state.running.value"
                  type="button"
                  class="ic-icon-btn is-primary"
                  :disabled="state.paused.value"
                  :title="state.paused.value ? t('init.console.pausing') : t('init.console.pauseTitle')"
                  :aria-label="state.paused.value ? t('init.console.pausing') : t('init.console.pause')"
                  @click="onPause"
                >
                  <HIcon name="VideoPause" />
                </button>
                <button
                  v-else-if="!complete"
                  type="button"
                  class="ic-icon-btn is-primary"
                  :disabled="starting"
                  :title="primaryActionLabel"
                  :aria-label="primaryActionLabel"
                  @click="startOrResume"
                >
                  <span v-if="starting" class="ic-icon-spin" aria-hidden="true" />
                  <HIcon v-else name="VideoPlay" />
                </button>
                <button
                  v-if="!state.running.value"
                  type="button"
                  class="ic-icon-btn"
                  :disabled="state.loading.value"
                  :title="t('init.console.refresh')"
                  :aria-label="t('init.console.refresh')"
                  @click="onRefresh"
                >
                  <span v-if="state.loading.value" class="ic-icon-spin" aria-hidden="true" />
                  <HIcon v-else name="Refresh" />
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- Body: stage rail, current stage detail and the log -->
    <div class="ic-body">
      <aside class="ic-rail">
        <div class="ic-rail-head">
          <h3 class="ic-rail-title">{{ t('init.console.railTitle') }}</h3>
          <p class="ic-rail-tip">{{ stageSummaryText }}</p>
        </div>
        <InitStageRail
          :stages="stages"
          :states="state.stageStates.value"
          :active-key="state.activeStageKey.value"
          @select="onSelectStage"
        />
      </aside>

      <section class="ic-main" :class="{ 'has-log': logVisible }">
        <!-- Completion summary -->
        <div v-if="complete && !state.running.value && !inspecting" class="ic-card ic-finish">
          <div class="ic-finish-head">
            <span class="ic-finish-badge"><HIcon name="Check" /></span>
            <div>
              <h3>{{ t('init.console.ready') }}</h3>
              <p>{{ t('init.console.readyDesc') }}{{ degraded ? t('init.console.readyDegraded') : '' }}</p>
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
              {{ t('init.console.enterWorld') }}&nbsp;<el-icon><HIcon name="ArrowRight" /></el-icon>
            </el-button>
            <el-button size="large" @click="inspectStage(stages[stages.length - 1].key)">{{
              t('init.console.viewResult')
            }}</el-button>
          </div>
        </div>

        <!-- Current stage detail -->
        <div v-else class="ic-card ic-stage">
          <header class="ic-stage-head">
            <div class="ic-stage-title">
              <span class="ic-stage-idx">{{ activeStageIndex + 1 }}</span>
              <div>
                <h3>{{ stageName(state.activeStage.value, t) }}</h3>
                <p>{{ stageSubtitle(state.activeStage.value, t) }}</p>
              </div>
            </div>
            <span class="ic-stage-state" :class="`is-${activeStageState}`">{{
              stateText(STAGE_STATE_KEYS, activeStageState)
            }}</span>
            <el-button v-if="complete" size="small" text class="ic-back-summary" @click="inspecting = false">
              {{ t('init.console.backSummary') }}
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
                  <span v-if="step.optional" class="ic-step-tag">{{ t('init.console.optional') }}</span>
                  <span class="ic-step-state">{{ stateText(STEP_STATE_KEYS, stepState(step.code)) }}</span>
                  <span v-if="stepCount(step.code)" class="ic-step-count">{{ stepCount(step.code) }}</span>
                </div>
                <p class="ic-step-hint">{{ step.hint }}</p>
                <!-- Sub progress of the running step: a long AI task needs it to prove it is still moving -->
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
                  {{ stepState(step.code) === 'done' ? t('init.console.rerun') : t('init.console.run') }}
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
                  {{ t('init.console.skip') }}
                </button>
              </div>
            </li>
          </ol>
        </div>

        <!-- Log: nothing renders when there is no log and no run, so returning to a finished world leaves
             no empty panel behind -->
        <InitLogPanel
          v-if="logVisible"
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
 * World init console, the single view shared by the new world wrap up and the resume init page.
 *
 * The init page used to be a vertical list of ten steps with one run button each, which asked the user to
 * understand eleven internal steps and their dependencies and to click repeatedly, when the real questions are
 * only three: where is it now, how long will it take and is it done. Merging into five stages, replacing per
 * step buttons with one serial run that can pause, and making the log a filterable detail answers those.
 *
 * Execution is deliberately not implemented here: useWorldInitRun owns the orchestration, this component only
 * renders and turns user actions into calls, so both entry points share one pause and skip semantics.
 */
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { gridFx } from '@/shared/components/gridFx'
import PixelProgress from '@/shared/components/PixelProgress.vue'
import InitStageRail from './InitStageRail.vue'
import InitLogPanel from './InitLogPanel.vue'
import { stageName, stageSubtitle, stepLabel, stepsOfStage } from './stages'
import { useWorldInitRun } from './useWorldInitRun'
import { ensureWorldMode } from '@/shared/store/worldMode'

const { t } = useI18n()

const props = defineProps({
  /** Project, that is world, id */
  projectId: { type: Number, required: true },
  /** World name shown in the header */
  worldName: { type: String, default: '' },
  /** Header eyebrow, distinguishing a fresh creation from a resumed init */
  eyebrow: { type: String, default: '' },
  /** Whether to start immediately after mount */
  autoStart: { type: Boolean, default: false },
  /** Initial world scale and optional step switches */
  initialOptions: { type: Object, default: null },
  /** Primary button label before anything ran */
  startLabel: { type: String, default: '' },
  /** Primary button label once partial results exist */
  resumeLabel: { type: String, default: '' }
})

const emit = defineEmits(['enter-world', 'completed', 'loaded', 'started', 'auto-started'])

const state = useWorldInitRun({
  projectId: () => props.projectId,
  onComplete: () => emit('completed')
})

/** Loading state of the start button, covering only the click until the status read returns */
const starting = ref(false)

/**
 * Stages this world goes through, trimmed by world mode.
 *
 * The list comes from the run orchestration, so the rail, the stage counts and the run loop can never
 * disagree about which stages exist; a daily world simply has no macro stage to draw.
 */
const stages = computed(() => state.stages.value)

/** Stage and step counts for the header, instead of hard coding five stages and eleven steps */
const stageSummaryText = computed(() => {
  const list = stages.value
  const stepCount = list.reduce((n, s) => n + s.steps.length, 0)
  return t('init.console.stageSummary', { stages: list.length, steps: stepCount })
})

onMounted(() => ensureWorldMode(props.projectId))

/** Whether the finished state is inspecting one stage rather than showing the summary */
const inspecting = ref(false)

// Feed the scale passed in from outside into the orchestration, only where it exists, so defaults survive
if (props.initialOptions) {
  Object.keys(state.options).forEach((key) => {
    if (props.initialOptions[key] !== undefined) state.options[key] = props.initialOptions[key]
  })
}

// ==================== Derived display ====================

/** Locale keys of the step state codes */
const STEP_STATE_KEYS = {
  done: 'init.stepState.done',
  skipped: 'init.stepState.skipped',
  failed: 'init.stepState.failed',
  running: 'init.stepState.running',
  ready: 'init.stepState.ready',
  pending: 'init.stepState.pending'
}

/** Locale keys of the stage state codes */
const STAGE_STATE_KEYS = {
  done: 'init.stageState.done',
  running: 'init.stageState.running',
  failed: 'init.stageState.failed',
  ready: 'init.stageState.ready',
  pending: 'init.stageState.pending'
}

/** Text of one state code, empty when the code carries no copy */
function stateText(map, code) {
  const key = map[code]
  return key ? t(key) : ''
}

/** Zero based index of the active stage */
const activeStageIndex = computed(() => stages.value.findIndex((s) => s.key === state.activeStageKey.value))

/** State of the active stage */
const activeStageState = computed(
  () => state.stageStates.value.find((s) => s.key === state.activeStageKey.value)?.state || 'pending'
)

/** Steps of the active stage, with copy resolved */
const activeSteps = computed(() => stepsOfStage(state.activeStage.value, t))

/** Sub progress of the running step, from the backend progress event such as residents 3 of 5 */
const subProgress = computed(() => state.subProgress.value)

/** Sub progress percentage */
const subPercent = computed(() => {
  const p = subProgress.value
  if (!p || !p.total) return 0
  return Math.min(100, Math.round((p.current / p.total) * 100))
})

/** Whether everything is done */
const complete = computed(() => state.complete.value)

/**
 * Whether the log panel is on screen.
 *
 * When it is absent, because nothing runs and the last round's log was cleared, the current stage card takes
 * the whole column; otherwise an empty background would sit in the bottom right, which is exactly the case of
 * a small amount of information occupying a large area.
 */
const logVisible = computed(() => state.running.value || state.logs.value.length > 0)

/** Overall percentage, measured by required steps */
const percent = computed(() => state.percent.value)

/** Whether the run finished degraded, meaning every required step is there but optional ones are not */
const degraded = computed(() => !!state.status.value?.degraded)

/** Status conclusion copy */
const statusText = computed(() => {
  const s = state.status.value
  if (!s) return t('init.console.statusLoading')
  if (state.running.value && state.currentStep.value) {
    const stage = state.activeStage.value
    return stage
      ? t('init.console.statusRunningStage', {
          step: state.currentStep.value.label,
          stage: stageName(stage, t)
        })
      : t('init.console.statusRunning', { step: state.currentStep.value.label })
  }
  if (s.complete) return degraded.value ? t('init.console.statusCompleteDegraded') : t('init.console.statusComplete')
  if (state.paused.value) return t('init.console.statusPaused', { step: nextStepLabel.value })
  if (s.initialized) return t('init.console.statusInProgress', { step: nextStepLabel.value })
  return t('init.console.statusIdle')
})

/** Name of the next step, so an idle console can say what pressing the button will do */
const nextStepLabel = computed(() => {
  for (const stage of stages.value) {
    for (const code of stage.steps) {
      const step = state.stepMap.value.get(code)
      const settled = step && (step.status === 'DONE' || step.status === 'SKIPPED' || step.satisfied === true)
      if (!settled) return stepLabel(code, t) || stageName(stage, t)
    }
  }
  return t('init.console.nextEnterWorld')
})

/** Primary button copy: start before anything ran, continue once there are partial results */
const primaryActionLabel = computed(() =>
  state.started.value ? props.resumeLabel || t('init.console.resume') : props.startLabel || t('init.console.start')
)

/** Summary items, listing only the ones with a real number so a row of zeros does not deflate the user */
const summaryItems = computed(() => {
  const s = state.summary.value
  return [
    { label: t('init.console.summary.locations'), value: s.locations },
    { label: t('init.console.summary.cast'), value: s.cast },
    { label: t('init.console.summary.cards'), value: s.cards },
    { label: t('init.console.summary.npcs'), value: s.npcs },
    { label: t('init.console.summary.relations'), value: s.relations }
  ].filter((item) => Number(item.value) > 0)
})

/** Required steps done, for the header count */
const requiredDone = computed(() => state.status.value?.requiredDoneCount || 0)
const requiredTotal = computed(() => state.status.value?.requiredTotalCount || 6)

// ==================== Interaction ====================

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
  // The backend appends the elapsed time to the message; showing only the user facing conclusion keeps one
  // pair of brackets per line
  return String(msg).replace(/（\d+ms）$/, '')
}

function stepCount(code) {
  const n = Number(state.stepMap.value.get(code)?.itemCount || 0)
  return n > 0 ? t('init.console.itemCount', { count: n }) : ''
}

/** Clicking the rail only switches what is shown; it never changes execution order */
function onSelectStage(key) {
  state.activeStageKey.value = key
  // The finished state defaults to the ready summary, so a rail click means the user wants to see that stage
  if (complete.value) inspecting.value = true
}

/** Jump to a stage from the completion card, switching to the detail view */
function inspectStage(key) {
  onSelectStage(key)
}

/**
 * Start or continue.
 *
 * Continue begins at the first stage that is not done, so finished stages never rerun and repeat AI spend.
 * Rerunning one stage is a per step redo on its own row, which forces a rebuild for that step instead of
 * needing a global switch that would wipe every generated product at once.
 */
async function startOrResume() {
  if (state.running.value) return
  // This round is user initiated, so the parent can drop its unfinished banner instead of treating the
  // current view as a stale scene
  emit('started')
  starting.value = true
  // Not awaiting the whole run: run() raises the running flag synchronously and the button can flip to the
  // pause view, so only wait for the status read and the first step to be dispatched rather than spinning for
  // ten minutes
  const running$ = state.run({ fromStage: state.complete.value ? stages.value[0].key : state.nextStageKey.value })
  starting.value = false
  await running$
  // Landing feedback: scatter a small burst of tiles over the stage that just finished
  gridFx.burstAt('.rail-item.is-done', 10)
}

function onPause() {
  state.pause()
}

async function onRefresh() {
  await refreshStatus(false)
}

/**
 * Read the status and hand the conclusion to the parent.
 *
 * The parent uses it to decide whether an unfinished creation is now complete, and therefore whether to offer
 * continue or start over. This component only reads the status accurately and never decides for the parent.
 */
async function refreshStatus(silent = true) {
  const vo = await state.load(silent)
  emit('loaded', vo)
  return vo
}

/** Redo one step, forcing a rebuild of its data */
async function onRerun(code) {
  await state.rerunStep(code)
}

/** Skip an optional step */
async function onSkip(code) {
  await state.skip(code)
}

onMounted(async () => {
  await refreshStatus()
  if (props.autoStart && !state.complete.value) {
    // Tell the parent the auto start is consumed first, so switching stages back does not rerun an old world
    emit('auto-started')
    await startOrResume()
  }
})

/**
 * A change of target world: the console may be reused when the parent did not rebuild per world, so the stage
 * highlight, completion summary and run scene of the previous world must all be reset before reading the new
 * one.
 */
watch(
  () => props.projectId,
  async (id, prev) => {
    if (!id || id === prev) return
    inspecting.value = false
    await ensureWorldMode(id)
    state.activeStageKey.value = stages.value[0].key
    await refreshStatus()
  }
)

defineExpose({
  /** Every state and method of the run orchestration, so a parent can drive it outside the stages */
  state,
  /** Start on demand, called when the new world page starts creation from its third step */
  start: startOrResume,
  pause: onPause
})
</script>

<style scoped>
/* The console fills its page: the toolbar takes content height, the body grid takes the rest, card bottoms
   reach the lowest available edge, and tall content scrolls inside its card rather than the page */
.init-console {
  display: flex;
  flex-direction: column;
  gap: 12px;
  width: 100%;
  flex: 1 1 auto;
  min-height: 0;
}

/* Toolbar: one flat row on its own card, so body text never sits on the animated background; this area carries
   little at the largest type, and the saved height goes to the rail and log below */
.ic-toolbar {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}

/* ===== Title ===== */
/* Eyebrow and world name share a line because together they read as one sentence: which world, at what
   stage. Splitting them costs 20px of toolbar height for nothing */
.ic-title-line {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}
.ic-hero-main {
  flex: 1 1 auto;
  min-width: 200px;
}
.ic-eyebrow {
  flex: 0 0 auto;
  margin: 0;
  font-size: var(--fs-meta);
  letter-spacing: 0.06em;
  color: var(--text-tertiary);
  white-space: nowrap;
}
.ic-title {
  margin: 0;
  font-size: var(--fs-title);
  line-height: 1.4;
  font-weight: 600;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ic-sub {
  margin: 2px 0 0;
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.5;
}

/* ===== Progress block, pinned right of the toolbar, leaving the left for name and status =====
   Right column top to bottom: percentage, bar, required steps with actions */
.ic-hero-side {
  flex: 0 0 auto;
  margin-left: auto;
}
/* Equal height via stretch, so the digit baseline lands on the required steps row; the bottom padding lifts it */
.ic-progress-line {
  display: flex;
  align-items: stretch;
  gap: 12px;
}
.ic-percent {
  display: flex;
  align-items: flex-end;
  gap: 2px;
  /* 5px lifts the digit baseline onto the required steps line; each pixel off shows as one pixel of drift */
  padding-bottom: 5px;
  color: var(--accent-text);
  font-variant-numeric: tabular-nums;
}
.ic-percent.is-done {
  color: var(--state-success);
}
.ic-percent-num {
  display: block;
  font-size: var(--fs-display);
  line-height: 0.9;
  font-weight: 700;
  letter-spacing: -0.01em;
}
.ic-percent-unit {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  line-height: 1;
}
/* Width 200 fits the required steps count and both icon buttons on the foot row; 168 wraps them */
.ic-hero-progress {
  width: 200px;
}
/* Foot row: required steps left, actions right */
.ic-progress-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 4px;
}
.ic-hero-meta {
  margin: 0;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

/* ===== Actions: two 24px icon buttons under the bar on the right =====
   The buttons set the foot row height, so 28 would open a wider gap than the bar itself; 24 is also the WCAG
   2.2 target size floor */
.ic-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex: 0 0 auto;
}
.ic-icon-btn {
  display: inline-grid;
  place-items: center;
  width: 24px;
  height: 24px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: var(--radius-xs);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    background var(--duration-control) var(--ease-standard),
    color var(--duration-control) var(--ease-standard);
}
.ic-icon-btn:hover:not(:disabled) {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.ic-icon-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}
.ic-icon-btn:disabled {
  cursor: progress;
  opacity: 0.55;
}
.ic-icon-btn :deep(svg) {
  width: 16px;
  height: 16px;
}
/* The primary action keeps the accent, so shrinking it to an icon still leaves one obvious clickable spot */
.ic-icon-btn.is-primary {
  color: var(--accent-text);
  background: var(--accent-softer);
}
.ic-icon-btn.is-primary:hover:not(:disabled) {
  background: var(--accent-soft);
}
/* In flight indicator for an icon button, standing in for the el-button loading ring */
.ic-icon-spin {
  width: 12px;
  height: 12px;
  border-radius: var(--radius-circle);
  border: 2px solid var(--accent);
  border-top-color: transparent;
  animation: ic-spin var(--anim-quick) linear infinite;
}

/* ===== Body grid: two equal height columns aligned at the bottom, sharing one column gap ===== */
.ic-body {
  display: grid;
  grid-template-columns: 248px minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  gap: 12px;
  align-items: stretch;
  flex: 1 1 auto;
  min-height: 0;
}
/* The rail must fit one screen: five rows near 47px plus header and padding land around 290px, sharing a screen
   with the toolbar, the current stage and the log. Overflow only catches very small windows */
.ic-rail {
  min-width: 0;
  min-height: 0;
  overflow-y: auto;
  padding: 12px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
/* Rail header shares a line with the counts, since the stage and step count only annotates the title and a
   line of its own would eat the scarcest commodity on screen: vertical space */
.ic-rail-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  margin: 0 0 8px;
}
.ic-rail-title {
  margin: 0;
  font-size: var(--fs-body);
  font-weight: 700;
  color: var(--text-primary);
}
.ic-rail-tip {
  margin: 0;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.ic-main {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
  min-height: 0;
}

/* ===== Shared card ===== */
.ic-card {
  padding: 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
/* Height budget: the stage takes content height with a 128px floor and the log absorbs the rest with a 168px
   floor. The log has the highest information density, so it must be tall first; a 46vh cap left two body lines
   on a 720px window */
.ic-stage {
  flex: 0 1 auto;
  min-height: 128px;
  overflow-y: auto;
}
/* With no log, because nothing runs and no history exists, the stage card takes the whole column */
.ic-main:not(.has-log) > .ic-stage {
  flex: 1 1 auto;
}
/* The completion summary fills the column too, keeping blank space inside the card rather than around it */
.ic-finish {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}
.ic-log {
  display: flex;
  flex-direction: column;
  flex: 1 1 0;
  min-height: 168px;
}

/* ===== Current stage ===== */
.ic-stage-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--border-l1);
}
.ic-stage-title {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}
.ic-stage-title h3 {
  margin: 0;
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
}
.ic-stage-title p {
  margin: 2px 0 0;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.ic-stage-idx {
  flex: 0 0 auto;
  width: 26px;
  height: 26px;
  display: inline-grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: var(--fs-body-sm);
  font-weight: 700;
}
.ic-stage-state {
  flex: 0 0 auto;
  font-size: var(--fs-body-sm);
  padding: 2px 9px;
  border-radius: var(--radius-pill);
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

/* Step row */
.ic-steps {
  list-style: none;
  margin: 8px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.ic-step {
  display: grid;
  grid-template-columns: 20px minmax(0, 1fr) auto;
  gap: 10px;
  padding: 6px 8px;
  border-radius: var(--radius-sm);
  transition: background var(--duration-control) var(--ease-standard);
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
  border-radius: var(--radius-circle);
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
  border-radius: var(--radius-circle);
  border: 2px solid var(--accent);
  border-top-color: transparent;
  animation: ic-spin var(--anim-quick) linear infinite;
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
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.ic-step-tag {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  background: var(--bg-layer-3);
  border-radius: var(--radius-xs);
  padding: 0 5px;
}
.ic-step-state {
  font-size: var(--fs-meta);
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
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}
.ic-step-hint {
  margin: 3px 0 0;
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  color: var(--text-tertiary);
}
.ic-step-msg {
  margin: 6px 0 0;
  font-size: var(--fs-body-sm);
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
  font-size: var(--fs-body-sm);
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  cursor: pointer;
  transition:
    color var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard),
    background var(--duration-control) var(--ease-standard);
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

/* Sub progress bar */
.ic-sub {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}
.ic-sub-bar {
  flex: 1;
  height: 4px;
  border-radius: var(--radius-xs);
  background: var(--bg-layer-3);
  overflow: hidden;
}
.ic-sub-bar span {
  display: block;
  height: 100%;
  border-radius: var(--radius-xs);
  background: var(--accent);
  transition: width var(--duration-page) cubic-bezier(0.22 var(--ease-standard), 0.8, 0.3, 1);
}
.ic-sub-text {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

/* ===== Completion summary ===== */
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
  border-radius: var(--radius-circle);
  background: var(--state-success);
  color: #fff;
}
.ic-finish-badge :deep(svg) {
  width: 18px;
  height: 18px;
}
.ic-finish-head h3 {
  margin: 0;
  font-size: var(--fs-title);
  color: var(--text-primary);
}
.ic-finish-head p {
  margin: 4px 0 0;
  font-size: var(--fs-body);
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
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.ic-summary-label {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.ic-finish-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 18px;
  flex-wrap: wrap;
}

/* Log area renders only with content; the height strategy lives on .ic-log above and lifts the body cap here */
.ic-log :deep(.lp-body) {
  max-height: none;
  min-height: 0;
}

@keyframes ic-spin {
  to {
    transform: rotate(360deg);
  }
}

/* Narrow: the rail moves above the body. The track needs minmax(0,1fr) and children need min-width 0, or the
   horizontal rail's min-content of five 180px stages stretches it to 966px and the shell clips the cards */
@media (max-width: 900px) {
  /* Single column, rail on top and body below, both at content height with the body area scrolling rather than
     the shell; a vertical flex instead of squashed grid cells, or the body card gets squeezed with its own bar */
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
  /* On narrow screens the toolbar stacks: title on top, progress and actions below */
  .ic-toolbar {
    flex-direction: column;
    align-items: stretch;
    gap: 12px;
  }
  .ic-hero-side {
    width: 100%;
    margin-left: 0;
  }
  .ic-progress-line {
    justify-content: flex-start;
    flex-wrap: wrap;
  }
  /* A stacked toolbar no longer matches the digit height, so the digits return to a regular gauge size */
  .ic-percent-num {
    font-size: var(--fs-display);
  }
  .ic-percent-unit {
    font-size: var(--fs-title);
  }
  .ic-hero-progress {
    width: min(320px, 60%);
  }
}

/* Tablet and phone portrait: the progress block spreads across a row and the summary uses two columns */
@media (max-width: 560px) {
  .ic-toolbar {
    padding: 12px;
  }
  .ic-card {
    padding: 12px;
  }
  .ic-hero-side {
    width: 100%;
  }
  .ic-percent-num {
    font-size: var(--fs-display);
  }
  .ic-hero-progress {
    width: 100%;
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
