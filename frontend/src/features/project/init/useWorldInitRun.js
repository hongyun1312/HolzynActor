/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * Run orchestration for world initialisation, the single entry point shared by the new world page and the
 * init page.
 *
 * It turns the strictly ordered five stages and eleven steps into one continuous experience: it drives the
 * backend single step SSE endpoints in order and collects logs, sub progress, per step state and timings into
 * reactive state, handling pause, skipping optional steps, stopping on failure and refreshing the world once
 * everything is done.
 *
 * Driving single step endpoints from the frontend rather than the backend one shot chain is deliberate. Each
 * single step call writes a status row and emits stage and progress events, which is what makes pausing at any
 * time, stopping on the failing step and rerunning just one range possible; the one shot chain cannot express
 * a mid run pause, nor redo the products of a single stage. Both paths pass the same backend ordering gate, so
 * nothing here bypasses validation.
 *
 * Pause only takes effect at step boundaries. The current step finishes, because an AI call cannot be
 * interrupted without discarding a result already paid for, and no further step starts. That is the most
 * honest behaviour a user can observe.
 */
import { computed, onBeforeUnmount, reactive, ref, unref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { fetchWorldInitStatus, skipInitStep } from '@/shared/api'
import { cancelTask, findActiveWorldInitRun, startWorldInitRun, subscribeTask } from '@/shared/api/worldInitRun'
// Module level translator, so helpers outside a component still follow the active locale
import { t as translate } from '@/i18n'
import {
  INIT_STAGES,
  INIT_STEP_META,
  INIT_STEP_ORDER,
  STAGE_BY_STEP,
  isStepSettled,
  normalizeStepState,
  stageState,
  stagesForMode,
  stepLabel,
  stepKey
} from './stages'
import { worldModeOf } from '@/shared/store/worldMode'

/** Monotonic log line id, usable as a key so two lines in the same second stay distinct */
let logSeq = 0

/**
 * Default world scale, matching InitRunOptions defaults in the backend.
 *
 * The resident count starts equal to the cast size because that is what the backend does when no count is
 * sent: the relation web leaves open slots for roughly as many people as there are core characters, so a
 * fixed five residents under-populates every larger world. `npcFollowsCast` records whether the user has
 * touched the resident count yet; while it is true, changing the cast size moves the resident count with it.
 */
export const DEFAULT_RUN_OPTIONS = {
  castCount: 6,
  npcCount: 6,
  npcFollowsCast: true,
  includeFamily: true,
  includeMap: true,
  includeMacro: false,
  includeKnowledge: false,
  rebuild: false
}

/**
 * Build the run orchestration.
 *
 * The config takes projectId as a ref, a number or a getter, an onComplete callback for when every required
 * step is done, an onFailed callback receiving the step code and message, and loadOnCreate to read status
 * once on creation.
 */
export function useWorldInitRun(config = {}) {
  const { t } = useI18n()
  const readProjectId = () => {
    const raw = config.projectId
    const value = typeof raw === 'function' ? raw() : unref(raw)
    const id = Number(value)
    return Number.isFinite(id) && id > 0 ? id : null
  }

  /** World status snapshot, the raw init-status VO */
  const status = ref(null)
  /** Step states in backend order */
  const steps = ref([])
  /** Step code to its state object */
  const stepMap = computed(() => new Map(steps.value.map((s) => [s.code, s])))
  /**
   * Stages this world runs through, trimmed by world mode.
   *
   * A daily world has no macro social template and the status endpoint never returns that step, so every
   * list derived from stages (rail counts, next stage, the run loop) has to read the same trimmed list;
   * otherwise the polish stage counts a step it can never satisfy and stays unfinished forever.
   */
  const stages = computed(() => stagesForMode(worldModeOf(readProjectId())))
  /** Run options: world scale plus the optional step switches */
  const options = reactive({ ...DEFAULT_RUN_OPTIONS })
  /** Whether a round is in flight */
  const running = ref(false)
  /** Whether the user asked to pause; it stops at the boundary after the current step */
  const paused = ref(false)
  /** Whether this round stopped because a required step failed */
  const failed = ref(false)
  /** Code of the failed step, so focus and hints can land on it */
  const failedStepCode = ref('')
  /** Code of the step currently executing */
  const currentStepCode = ref('')
  /** Active stage, following the run while it runs and the user selection when idle */
  const activeStageKey = ref(INIT_STAGES[0].key)
  /** Sub progress inside a step, from the backend progress event */
  const subProgress = ref(null)
  /** Log lines, appended oldest to newest, with the panel staying scrolled to the bottom */
  const logs = ref([])
  /** Start time of this round */
  const runStartedAt = ref(0)
  /** Round counter; bumps on every start or rerun and on world change, fencing stale logs and failures */
  const runSeq = ref(0)
  /** Clock ticking once a second, so elapsed time stays live */
  const clock = ref(Date.now())
  /** Whether a status read is in flight */
  const loading = ref(false)

  let tickTimer = null
  let stopRequested = false
  let activeTaskId = null
  let taskSubscription = null
  let attaching = false
  let resolveActiveFollow = null

  // ==================== Derived state ====================

  /** Overall percentage: 100 once every required step is done, capped at 99 until then */
  const percent = computed(() => {
    const s = status.value
    if (!s || !s.requiredTotalCount) return 0
    if (s.complete) return 100
    return Math.min(99, Math.round((s.requiredDoneCount / s.requiredTotalCount) * 100))
  })

  /** Whether every required step is done */
  const complete = computed(() => !!status.value?.complete)

  /** The active stage object */
  const activeStage = computed(() => stages.value.find((s) => s.key === activeStageKey.value) || stages.value[0])

  /** Metadata of the step currently executing */
  const currentStep = computed(() => {
    if (!currentStepCode.value) return null
    const code = currentStepCode.value
    return {
      code,
      label: stepLabel(code, t),
      optional: !!INIT_STEP_META[code]?.optional,
      state: normalizeStepState(stepMap.value.get(code))
    }
  })

  /** Normalised state of every stage, consumed by the stage rail */
  const stageStates = computed(() =>
    stages.value.map((stage) => ({
      key: stage.key,
      state: stageState(stage, stepMap.value, currentStepCode.value),
      doneCount: stage.steps.filter((code) => isStepSettled(stepMap.value.get(code))).length,
      total: stage.steps.length
    }))
  )

  /** First stage that is not done, so an idle console points at the next thing to run */
  const nextStageKey = computed(() => {
    const hit = stageStates.value.find((s) => s.state !== 'done')
    return hit ? hit.key : stages.value[stages.value.length - 1].key
  })

  /** Elapsed time of this round as text */
  const runElapsedText = computed(() => {
    if (!runStartedAt.value) return ''
    return fmtDuration(clock.value - runStartedAt.value, t)
  })

  /** Output summary after completion, read from the backend itemCount per step */
  const summary = computed(() => {
    const countOf = (code) => Number(stepMap.value.get(code)?.itemCount || 0)
    return {
      locations: countOf('locations'),
      cast: countOf('cast'),
      cards: countOf('characters'),
      npcs: countOf('npcs'),
      relations: countOf('relations'),
      time: stepMap.value.get('world_time')?.message || ''
    }
  })

  /** Whether any progress exists, which decides between the resume and the start wording */
  const started = computed(
    () => !!status.value?.initialized || steps.value.some((s) => normalizeStepState(s) !== 'pending')
  )

  // ==================== Log ====================

  /** Append one log line; extra carries level, stepCode and kind */
  function pushLog(message, extra = {}) {
    const text = String(message ?? '').trim()
    if (!text) return
    logs.value.push({
      id: ++logSeq,
      time: nowText(),
      level: extra.level || 'info',
      kind: extra.kind || 'log',
      stepCode: extra.stepCode || currentStepCode.value || '',
      message: text
    })
    // Keep only the last 2000 lines: a round runs for ten minutes or more and unbounded growth slows both
    // scrolling and memory
    if (logs.value.length > 2000) logs.value.splice(0, logs.value.length - 2000)
  }

  /** Clear every log line */
  function clearLogs() {
    logs.value = []
  }

  /** Round prefix, hidden on the first round and used afterwards to mark a fresh pass */
  function roundPrefix() {
    return runSeq.value > 1 ? `${t('init.log.roundPrefix', { round: runSeq.value })} · ` : ''
  }

  /**
   * Start a new round, first wiping the logs, failure target and sub progress left by the previous one.
   *
   * Every round has to clear them: after an error, clicking continue would otherwise stack new logs under the
   * old failure scene, and carrying the failed or paused flag into the next round would stop the run early
   * from the second step onwards. The round counter only describes this pass; whether a step is done is still
   * decided by the status endpoint.
   */
  function beginRound() {
    runSeq.value += 1
    logs.value = []
    subProgress.value = null
    currentStepCode.value = ''
    paused.value = false
    failed.value = false
    failedStepCode.value = ''
    stopRequested = false
    runStartedAt.value = Date.now()
    clock.value = Date.now()
    startTicker()
  }

  // ==================== Status ====================

  /** Read the init status; silent suppresses the error toast */
  async function load(silent = false, attach = true) {
    const pid = readProjectId()
    if (!pid) return null
    loading.value = true
    try {
      const vo = await fetchWorldInitStatus(pid)
      status.value = vo
      steps.value = vo?.steps || []
      if (attach && !running.value) {
        await attachActiveTask(pid)
      }
      return vo
    } catch (e) {
      if (!silent) ElMessage.error(e.message || t('init.log.loadFailed'))
      return null
    } finally {
      loading.value = false
    }
  }

  // ==================== Run control ====================

  /**
   * A world change is a new round: logs, sub progress and the failure target of the previous world must not
   * follow into the new one.
   *
   * The console component is usually rebuilt per world, but the orchestration cannot rely on callers always
   * doing so. Whenever the target project changes, the run scene belonging to the old world is cleared here.
   */
  watch(
    () => readProjectId(),
    () => {
      runSeq.value += 1
      logs.value = []
      subProgress.value = null
      currentStepCode.value = ''
      paused.value = false
      failed.value = false
      failedStepCode.value = ''
      runStartedAt.value = 0
      abandonFollow()
      activeTaskId = null
      running.value = false
      stopTicker()
    }
  )

  /** Stop rendering task events; the backend keeps the task alive. */
  function detachTaskView() {
    if (taskSubscription) {
      taskSubscription.close()
      taskSubscription = null
    }
  }

  /** Release a view-only follow when navigation abandons the page; the backend task keeps running. */
  function abandonFollow() {
    const resolve = resolveActiveFollow
    resolveActiveFollow = null
    detachTaskView()
    if (resolve) resolve({ kind: 'detached' })
  }

  /**
   * Follow a backend task until it reaches a terminal state.
   *
   * The subscription belongs to this view only. Unmounting closes it, while the task remains in the
   * backend buffer and can be followed again by task id or by the active lookup for this world.
   */
  function followTask(pid, taskId) {
    abandonFollow()
    activeTaskId = taskId
    running.value = true
    const stepStartedAt = new Map()
    return new Promise((resolve) => {
      let settled = false
      resolveActiveFollow = resolve
      const finish = async (kind, data) => {
        if (settled) return
        settled = true
        resolveActiveFollow = null
        detachTaskView()
        activeTaskId = null
        running.value = false
        currentStepCode.value = ''
        subProgress.value = null
        stopTicker()
        const vo = await load(true, false)
        if (kind === 'cancelled') {
          paused.value = true
          pushLog(t('init.log.paused'), { kind: 'section' })
        } else if (kind === 'result') {
          if (complete.value) {
            pushLog(t('init.log.finished'), { level: 'success', kind: 'section' })
            config.onComplete?.()
          }
        } else {
          failed.value = true
          const code = failedStepCode.value || String(vo?.currentStepCode || '').toLowerCase()
          failedStepCode.value = code
          const msg = data?.message || t('init.log.execFailed')
          pushLog(t('init.log.failedDetail', { step: stepLabel(code, t), message: msg }), {
            level: 'error',
            kind: 'error',
            stepCode: code
          })
          config.onFailed?.(code, t('init.log.stepFailedCallback', { step: stepLabel(code, t) }))
        }
        resolve({ kind, data, status: vo })
      }
      taskSubscription = subscribeTask(
        taskId,
        {
          onEvent(name, data) {
            if (name === 'log') {
              pushLog(data?.message || '', {
                level: data?.level || 'info',
                stepCode: currentStepCode.value
              })
              return
            }
            if (name === 'progress') {
              if (!data) return
              subProgress.value = {
                label: data.label || t('common.text.progress'),
                current: Number(data.current) || 0,
                total: Number(data.total) || 0
              }
              return
            }
            if (name !== 'step' || !data?.code) return
            const code = data.code
            const stage = STAGE_BY_STEP[code]
            if (stage) activeStageKey.value = stage.key
            if (data.state === 'running') {
              currentStepCode.value = code
              subProgress.value = null
              stepStartedAt.set(code, Date.now())
              const meta = INIT_STEP_META[code]
              pushLog(
                meta?.optional
                  ? t('init.log.startOptional', { step: stepLabel(code, t) })
                  : t('init.log.startStep', { step: stepLabel(code, t) }),
                { kind: 'start', stepCode: code }
              )
            } else if (data.state === 'done') {
              if (currentStepCode.value === code) currentStepCode.value = ''
              subProgress.value = null
              const startedAt = stepStartedAt.get(code) || Date.now()
              const cost = fmtDuration(Date.now() - startedAt, t)
              pushLog(t('init.log.doneWithCost', { step: stepLabel(code, t), cost }), {
                level: 'success',
                kind: 'done',
                stepCode: code
              })
              load(true, false)
            } else if (data.state === 'failed') {
              failedStepCode.value = code
              if (currentStepCode.value === code) currentStepCode.value = ''
              subProgress.value = null
            }
          },
          onTerminal: finish
        },
        0
      )
    }).catch((e) => {
      // A transport error only ends this view; the next load finds the active task and reattaches.
      resolveActiveFollow = null
      detachTaskView()
      running.value = false
      stopTicker()
      return { kind: 'observer-error', error: e }
    })
  }

  /** Reattach a mounted page to an active backend run for this world. */
  async function attachActiveTask(pid) {
    if (attaching || running.value) return false
    attaching = true
    try {
      const task = await findActiveWorldInitRun(pid)
      if (!task || running.value) return false
      beginRound()
      const runningStep = (status.value?.steps || []).find((step) => step.status === 'RUNNING')
      if (runningStep) {
        const code = String(runningStep.code || '').toLowerCase()
        currentStepCode.value = code
        const stage = STAGE_BY_STEP[code]
        if (stage) activeStageKey.value = stage.key
        pushLog(t('init.log.waitingBackground', { step: stepLabel(code, t) }), {
          kind: 'stage',
          stepCode: code
        })
      }
      void followTask(pid, task.taskId)
      return true
    } catch (_) {
      return false
    } finally {
      attaching = false
    }
  }

  /**
   * Mark an optional step as skipped. The backend stores the state, so a refresh shows it as skipped rather
   * than outstanding. The reason is written into the log.
   */
  async function markSkipped(code, reason) {
    const pid = readProjectId()
    if (!pid) return
    try {
      await skipInitStep(pid, code)
      const label = stepLabel(code, t)
      pushLog(
        reason ? t('init.log.skipByOption', { step: label, reason }) : t('init.log.skipNoReason', { step: label }),
        { kind: 'skip', stepCode: code }
      )
    } catch (e) {
      // Already skipped, or a required step that cannot be skipped: neither should break the round
      pushLog(
        t('init.log.skipRejected', { step: stepLabel(code, t), reason: e?.message || t('init.log.unknownReason') }),
        {
          level: 'warn',
          stepCode: code
        }
      )
    }
  }

  /**
   * Run from a stage, by default from the first one, stopping on the first required step that fails.
   *
   * runOptions takes fromStage to pick the starting stage and force to rerun steps that are already done.
   */
  async function run(runOptions = {}) {
    if (running.value) return
    const pid = readProjectId()
    if (!pid) {
      ElMessage.warning(t('init.log.noWorld'))
      return
    }
    // Flip to running before reading status, so the caller can switch the button to a pause and progress view
    // immediately instead of showing a clickable start button for the few hundred milliseconds of the request
    running.value = true
    beginRound()
    await load(true, false)
    const fromKey = runOptions.fromStage || nextStageKey.value
    const fromStage = stages.value.find((s) => s.key === fromKey) || stages.value[0]
    const force = !!runOptions.force
    pushLog(`${roundPrefix()}${force ? t('init.log.fullRebuild') : t('init.log.startInit')}`, {
      kind: 'section'
    })
    try {
      const task = await startWorldInitRun(pid, {
        fromStep: fromStage?.steps?.[0] || null,
        rebuild: force,
        castCount: options.castCount,
        npcCount: options.npcCount,
        includeFamily: !!options.includeFamily,
        includeMap: !!options.includeMap,
        includeMacro: !!options.includeMacro,
        includeKnowledge: !!options.includeKnowledge
      })
      if (stopRequested) {
        void cancelTask(task.taskId).catch(() => {})
      }
      await followTask(pid, task.taskId)
    } catch (e) {
      running.value = false
      stopTicker()
      pushLog(t('init.log.failedDetail', { step: stepLabel(currentStepCode.value, t), message: e?.message || '' }), {
        level: 'error',
        kind: 'error',
        stepCode: currentStepCode.value
      })
      await load(true, false)
    }
  }

  /** Pause at the boundary after the current step */
  function pause() {
    if (!running.value) return
    stopRequested = true
    pushLog(t('init.log.pauseRequested'), { kind: 'section' })
    if (activeTaskId) {
      void cancelTask(activeTaskId).catch(() => {
        pushLog(t('init.log.pauseRequested'), { level: 'warn', kind: 'section' })
      })
    }
  }

  /** Resume from the first stage that is not done */
  function resume() {
    if (running.value) return
    paused.value = false
    failed.value = false
    return run({ fromStage: nextStageKey.value })
  }

  /** Rerun one step on its own, forcing a rebuild when it was already done */
  async function rerunStep(code) {
    if (running.value) return
    const pid = readProjectId()
    if (!pid) return
    running.value = true
    beginRound()
    activeStageKey.value = STAGE_BY_STEP[code]?.key || activeStageKey.value
    pushLog(`${roundPrefix()}${t('init.log.rerunStep', { step: stepLabel(code, t) })}`, {
      kind: 'section',
      stepCode: code
    })
    try {
      const task = await startWorldInitRun(pid, {
        onlyStep: code,
        rebuild: true,
        castCount: options.castCount,
        npcCount: options.npcCount,
        includeFamily: !!options.includeFamily,
        includeMap: !!options.includeMap,
        includeMacro: !!options.includeMacro,
        includeKnowledge: !!options.includeKnowledge
      })
      await followTask(pid, task.taskId)
    } catch (e) {
      running.value = false
      failed.value = !INIT_STEP_META[code]?.optional
      failedStepCode.value = code
      stopTicker()
      pushLog(t('init.log.failedDetail', { step: stepLabel(code, t), message: e?.message || '' }), {
        level: 'error',
        kind: 'error',
        stepCode: code
      })
      await load(true, false)
    }
  }

  /** Skip an optional step so it no longer runs from the current stage onwards */
  async function skip(code) {
    if (running.value) return
    await markSkipped(code, t('init.log.manualSkip'))
    await load(true)
  }

  // ==================== Ticker ====================

  function startTicker() {
    stopTicker()
    tickTimer = setInterval(() => {
      clock.value = Date.now()
    }, 1000)
  }

  function stopTicker() {
    if (tickTimer) clearInterval(tickTimer)
    tickTimer = null
  }

  onBeforeUnmount(() => {
    abandonFollow()
    stopTicker()
  })

  return {
    // State
    status,
    steps,
    stepMap,
    options,
    running,
    paused,
    failed,
    failedStepCode,
    currentStepCode,
    currentStep,
    activeStageKey,
    activeStage,
    subProgress,
    logs,
    loading,
    runSeq,
    started,
    complete,
    percent,
    stageStates,
    stages,
    nextStageKey,
    runElapsedText,
    summary,
    // Methods
    load,
    run,
    pause,
    resume,
    rerunStep,
    skip,
    clearLogs,
    pushLog
  }
}

/** Current wall clock as HH:mm:ss */
function nowText() {
  return new Date().toTimeString().slice(0, 8)
}

/** Format a duration in ms, taking an optional translator for callers outside a component */
export function fmtDuration(ms, tr = translate) {
  const total = Math.max(0, Math.round(Number(ms) || 0))
  const seconds = Math.floor(total / 1000)
  if (seconds < 60) return tr('init.duration.seconds', { value: Math.max(0, Math.round(total / 100) / 10) })
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  if (m < 60) return tr('init.duration.minutes', { minutes: m, seconds: String(s).padStart(2, '0') })
  return tr('init.duration.hours', { hours: Math.floor(m / 60), minutes: String(m % 60).padStart(2, '0') })
}

// Re-exported so templates can reach the derived helpers without importing stages themselves
export { INIT_STAGES, INIT_STEP_META, INIT_STEP_ORDER, STAGE_BY_STEP, normalizeStepState, stepKey }
