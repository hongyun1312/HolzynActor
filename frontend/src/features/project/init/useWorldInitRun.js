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
 * 世界初始化的运行编排（新建世界与初始化页共用的唯一入口）。
 *
 * <p><b>职责</b>：把「5 段 · 11 步」的严格顺序流程跑成一条连续体验——按阶段顺序逐步调用后端单步
 * SSE，实时把日志、子进度、每步状态与耗时收进响应式状态，并处理暂停、跳过可选步、失败就地停住、
 * 完成后刷新世界状态。</p>
 *
 * <p><b>为什么在前端串行调用单步接口，而不是走后端的「一键跑完」</b>：单步接口每一步都会
 * 落状态行、会推 stage 与 progress 事件，天然满足「随时暂停、哪步失败停哪步、只重跑这一段」；
 * 后端一键链路无法在中途表达「用户按了暂停」，也无法把某一阶段的产物单独重做。
 * 两条路径共用同一个后端严格门禁，所以并不会绕过顺序校验。</p>
 *
 * <p><b>暂停语义</b>：只在「步骤边界」生效——当前这一步会跑完（AI 调用不可中断，硬断会丢掉已付费的结果），
 * 然后不再发起下一步。这就是用户能感知到的最诚实的行为。</p>
 */
import { computed, onBeforeUnmount, reactive, ref, unref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchWorldInitStatus, runInitStepStream, skipInitStep } from '@/shared/api'
import {
  INIT_STAGES,
  INIT_STEP_META,
  INIT_STEP_ORDER,
  STAGE_BY_STEP,
  isStepSettled,
  normalizeStepState,
  stageState,
  stepLabel
} from './stages'

/** 日志行自增 id（用作 key，避免同秒多行被复用） */
let logSeq = 0

/** 默认世界规模（与后端 InitRunOptions 的默认值一致） */
export const DEFAULT_RUN_OPTIONS = {
  castCount: 6,
  npcCount: 5,
  includeFamily: true,
  includeMap: true,
  includeMacro: false,
  includeKnowledge: false,
  rebuild: false
}

/**
 * 初始化运行编排。
 *
 * @param {object} config
 * @param {import('vue').Ref<number>|number|Function} config.projectId 项目 ID（ref / 数字 / 取数函数）
 * @param {Function} [config.onComplete] 全部必需步骤完成后的回调
 * @param {Function} [config.onFailed] 必需步骤失败后的回调（参数：步骤编码、错误文案）
 * @param {boolean} [config.loadOnCreate] 是否创建即读取一次状态（默认 true）
 */
export function useWorldInitRun(config = {}) {
  const readProjectId = () => {
    const raw = config.projectId
    const value = typeof raw === 'function' ? raw() : unref(raw)
    const id = Number(value)
    return Number.isFinite(id) && id > 0 ? id : null
  }

  /** 世界状态快照（后端 init-status 的原始 VO） */
  const status = ref(null)
  /** 步骤状态列表（后端顺序） */
  const steps = ref([])
  /** 步骤编码 → 状态对象 */
  const stepMap = computed(() => new Map(steps.value.map((s) => [s.code, s])))
  /** 运行参数（世界规模 + 可选步骤开关） */
  const options = reactive({ ...DEFAULT_RUN_OPTIONS })
  /** 是否有一轮运行在进行 */
  const running = ref(false)
  /** 用户按过暂停（当前步跑完后会停在边界） */
  const paused = ref(false)
  /** 本轮是否因必需步骤失败而停住 */
  const failed = ref(false)
  /** 失败步骤编码（失败时用于把焦点/提示落到具体某步） */
  const failedStepCode = ref('')
  /** 当前正在执行的步骤编码 */
  const currentStepCode = ref('')
  /** 当前阶段（运行中跟随，静止时为用户选中） */
  const activeStageKey = ref(INIT_STAGES[0].key)
  /** 步骤内子进度（后端 progress 事件） */
  const subProgress = ref(null)
  /** 日志行（新→旧追加，界面反向滚动到底） */
  const logs = ref([])
  /** 本轮开始时间 */
  const runStartedAt = ref(0)
  /** 每秒刷新的时钟（用于「已用 1 分 20 秒」这类实时文案） */
  const clock = ref(Date.now())
  /** 是否正在读取状态 */
  const loading = ref(false)

  let tickTimer = null
  let stopRequested = false

  // ==================== 计算属性 ====================

  /** 总进度百分比：必需步骤完成即 100%，未完成时最多显示 99% */
  const percent = computed(() => {
    const s = status.value
    if (!s || !s.requiredTotalCount) return 0
    if (s.complete) return 100
    return Math.min(99, Math.round((s.requiredDoneCount / s.requiredTotalCount) * 100))
  })

  /** 是否全部必需步骤完成 */
  const complete = computed(() => !!status.value?.complete)

  /** 当前阶段对象 */
  const activeStage = computed(() => INIT_STAGES.find((s) => s.key === activeStageKey.value) || INIT_STAGES[0])

  /** 当前正在执行的步骤元信息 */
  const currentStep = computed(() => {
    if (!currentStepCode.value) return null
    const code = currentStepCode.value
    return {
      code,
      label: stepLabel(code),
      optional: !!INIT_STEP_META[code]?.optional,
      state: normalizeStepState(stepMap.value.get(code))
    }
  })

  /** 每段的归一状态（供阶段轴渲染） */
  const stageStates = computed(() =>
    INIT_STAGES.map((stage) => ({
      key: stage.key,
      state: stageState(stage, stepMap.value, currentStepCode.value),
      doneCount: stage.steps.filter((code) => isStepSettled(stepMap.value.get(code))).length,
      total: stage.steps.length
    }))
  )

  /** 第一段尚未完成的阶段（静止时用于把视线落到「下一步」） */
  const nextStageKey = computed(() => {
    const hit = stageStates.value.find((s) => s.state !== 'done')
    return hit ? hit.key : INIT_STAGES[INIT_STAGES.length - 1].key
  })

  /** 本轮已用时间文案 */
  const runElapsedText = computed(() => {
    if (!runStartedAt.value) return ''
    return fmtDuration(clock.value - runStartedAt.value)
  })

  /** 完成后的产出摘要（读后端步骤 itemCount） */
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

  /** 是否已有任何进度（用于「继续」与「开始」的文案区分） */
  const started = computed(
    () => !!status.value?.initialized || steps.value.some((s) => normalizeStepState(s) !== 'pending')
  )

  // ==================== 日志 ====================

  /**
   * 追加一行日志。
   *
   * @param {string} message 文本
   * @param {object} [extra] 附加信息：{ level, stepCode, kind }
   */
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
    // 只保留最近 2000 行：本页会连续跑十几分钟，无限追加会让滚动与内存一起变慢
    if (logs.value.length > 2000) logs.value.splice(0, logs.value.length - 2000)
  }

  /** 清空日志 */
  function clearLogs() {
    logs.value = []
  }

  /** 分隔线（阶段开始） */
  function pushStageLine(stage) {
    pushLog(`━━ ${stage.name} · ${stage.subtitle} ━━`, { kind: 'section' })
  }

  // ==================== 状态读取 ====================

  /**
   * 读取初始化状态。
   *
   * @param {boolean} [silent] 静默读取（不弹错误提示）
   * @returns {Promise<object|null>} 最新状态
   */
  async function load(silent = false) {
    const pid = readProjectId()
    if (!pid) return null
    loading.value = true
    try {
      const vo = await fetchWorldInitStatus(pid)
      status.value = vo
      steps.value = vo?.steps || []
      return vo
    } catch (e) {
      if (!silent) ElMessage.error(e.message || '读取初始化状态失败')
      return null
    } finally {
      loading.value = false
    }
  }

  // ==================== 运行控制 ====================

  /** 该步骤在当前设置下是否要执行（可选步骤的开关由 options 决定） */
  function isStepEnabled(code) {
    switch (code) {
      case 'family':
        return options.includeFamily
      case 'world_map':
        return options.includeMap
      case 'macro':
        return options.includeMacro
      case 'knowledge':
        return options.includeKnowledge
      default:
        return true
    }
  }

  /** 本轮是否应该收手（暂停 / 失败 / 全部完成） */
  function shouldStop() {
    return stopRequested || failed.value
  }

  /**
   * 等一个「已在别处执行中」的步骤结束（刷新页面 / 多标签页时最常见的入口）。
   *
   * <p>为什么需要它：长步骤（角色阵容、地图）动辄几分钟，用户中途刷新页面后，
   * 后端线程仍在跑。此时前端若直接重发同一个步骤，就会两遍 AI 同时写同一份数据——
   * 既烧钱又可能互相覆盖。这里改成「先等它跑完，再按状态决定要不要重做」。</p>
   *
   * @param {string} code 步骤编码
   * @returns {Promise<boolean>} true=该步骤已产出结果
   */
  async function waitForRunningStep(code) {
    pushLog(`「${stepLabel(code)}」正在后台执行，等待它结束…`, { kind: 'stage', stepCode: code })
    const deadline = Date.now() + 30 * 60 * 1000
    while (Date.now() < deadline) {
      await new Promise((resolve) => setTimeout(resolve, 3000))
      await load(true)
      const step = stepMap.value.get(code)
      const state = normalizeStepState(step)
      if (state !== 'running') {
        const ok = state === 'done' || state === 'skipped'
        pushLog(`「${stepLabel(code)}」${ok ? '已在后台完成' : '已结束（未成功）'}`, { kind: 'stage', stepCode: code })
        return ok
      }
      if (stopRequested) return false
    }
    pushLog(`「${stepLabel(code)}」等待超时，请刷新状态后重试`, { level: 'warn', stepCode: code })
    return false
  }

  /**
   * 执行单个步骤（SSE），并把日志与子进度接进本编排。
   *
   * @param {string} code 步骤编码
   * @returns {Promise<boolean>} true=成功（或该步本就不需要执行）
   */
  async function execStep(code) {
    const pid = readProjectId()
    if (!pid) return false
    const meta = INIT_STEP_META[code]
    // 已由别的页面/标签页发起并仍在执行 → 等它，而不是再发一遍
    if (normalizeStepState(stepMap.value.get(code)) === 'running') {
      currentStepCode.value = code
      const stage = STAGE_BY_STEP[code]
      if (stage) activeStageKey.value = stage.key
      const ok = await waitForRunningStep(code)
      currentStepCode.value = ''
      return ok
    }
    currentStepCode.value = code
    subProgress.value = null
    // 当前阶段跟随执行的步骤：用户视线不需要自己找「现在跑到哪一段了」
    const stage = STAGE_BY_STEP[code]
    if (stage) activeStageKey.value = stage.key
    pushLog(`开始「${stepLabel(code)}」${meta?.optional ? '（可选步骤）' : ''}`, { kind: 'start', stepCode: code })
    const stepStart = Date.now()
    try {
      await runInitStepStream(
        pid,
        code,
        {
          onLog: (line) =>
            pushLog(line?.message || '', {
              level: line?.level || 'info',
              stepCode: code
            }),
          onStage: (st) => {
            if (!st?.name) return
            pushLog(`阶段 ${st.index ?? '?'}/${st.total ?? '?'} · ${st.name}`, { kind: 'stage', stepCode: code })
          },
          onProgress: (p) => {
            if (!p) return
            subProgress.value = {
              label: p.label || '进度',
              current: Number(p.current) || 0,
              total: Number(p.total) || 0
            }
          }
        },
        {
          rebuild: options.rebuild,
          castCount: options.castCount,
          npcCount: options.npcCount
        }
      )
      await load(true)
      const cost = fmtDuration(Date.now() - stepStart)
      pushLog(`「${stepLabel(code)}」完成（耗时 ${cost}）`, { level: 'success', kind: 'done', stepCode: code })
      return true
    } catch (e) {
      const msg = e?.message || '执行失败'
      // SSE 层断线（刷新/关页）与业务失败要分开说：前者重进页面即可续跑，后者要看后端日志
      const disconnected = /network|fetch|abort|断开|连接/i.test(msg)
      pushLog(`「${stepLabel(code)}」${disconnected ? '连接中断' : '失败'}：${msg}`, {
        level: 'error',
        kind: 'error',
        stepCode: code
      })
      await load(true)
      // 后端判定「这一步正在别处执行」→ 转成等待，而不是把整轮运行判失败
      if (/正在执行/.test(msg)) {
        return await waitForRunningStep(code)
      }
      return false
    } finally {
      currentStepCode.value = ''
      subProgress.value = null
    }
  }

  /**
   * 标记可选步骤为「跳过」（后端落状态，刷新后显示为已跳过而不是未完成）。
   *
   * @param {string} code 步骤编码
   * @param {string} [reason] 跳过原因（写进日志）
   */
  async function markSkipped(code, reason) {
    const pid = readProjectId()
    if (!pid) return
    try {
      await skipInitStep(pid, code)
      pushLog(`「${stepLabel(code)}」按当前设置跳过${reason ? `：${reason}` : ''}`, { kind: 'skip', stepCode: code })
    } catch (e) {
      // 已经跳过 / 必需步骤不允许跳过：都不该打断整轮运行
      pushLog(`「${stepLabel(code)}」跳过未生效：${e?.message || '未知原因'}`, { level: 'warn', stepCode: code })
    }
  }

  /**
   * 从某个阶段开始运行（默认从头），遇到必需步骤失败即停在该步。
   *
   * @param {object} [runOptions]
   * @param {string} [runOptions.fromStage] 起始阶段 key（默认第一段）
   * @param {boolean} [runOptions.force] 是否重跑已完成的步骤（默认 false=跳过已生成）
   */
  async function run(runOptions = {}) {
    if (running.value) return
    const pid = readProjectId()
    if (!pid) {
      ElMessage.warning('还没有选择世界')
      return
    }
    // 先立起「运行中」再读状态：调用方（按钮）据此立刻切换成暂停/进度视图，
    // 不会在状态请求的几百毫秒里还显示一个可重复点击的开始按钮
    running.value = true
    paused.value = false
    failed.value = false
    failedStepCode.value = ''
    stopRequested = false
    runStartedAt.value = Date.now()
    clock.value = Date.now()
    startTicker()
    await load(true)
    const fromKey = runOptions.fromStage || nextStageKey.value
    const fromIndex = Math.max(
      0,
      INIT_STAGES.findIndex((s) => s.key === fromKey)
    )
    const force = !!runOptions.force
    pushLog(force ? '开始全量重建（已完成的内容会被重新生成）' : '开始初始化（已生成的内容会自动跳过）', {
      kind: 'section'
    })
    try {
      for (let i = fromIndex; i < INIT_STAGES.length; i += 1) {
        const stage = INIT_STAGES[i]
        if (shouldStop()) break
        activeStageKey.value = stage.key
        pushStageLine(stage)
        for (const code of stage.steps) {
          if (shouldStop()) break
          const meta = INIT_STEP_META[code]
          if (meta?.optional && !isStepEnabled(code)) {
            await markSkipped(code, '你在创建设置里关闭了这一步')
            continue
          }
          const existing = stepMap.value.get(code)
          if (!force && isStepSettled(existing)) {
            pushLog(`「${stepLabel(code)}」已存在，跳过`, { kind: 'skip', stepCode: code })
            continue
          }
          const ok = await execStep(code)
          if (!ok && !meta?.optional) {
            failed.value = true
            failedStepCode.value = code
            pushLog(`「${stepLabel(code)}」是必需步骤，本轮在此停住。修复后可从这里继续。`, {
              level: 'error',
              kind: 'error',
              stepCode: code
            })
            break
          }
          if (!ok) {
            pushLog(`「${stepLabel(code)}」失败但不影响世界运行，继续下一步`, { level: 'warn' })
          }
        }
      }
    } finally {
      running.value = false
      currentStepCode.value = ''
      subProgress.value = null
      stopTicker()
      await load(true)
      if (stopRequested && !failed.value) {
        paused.value = true
        pushLog('已暂停：当前步骤已完成，未开始新的步骤', { kind: 'section' })
      }
      if (complete.value) {
        pushLog('初始化完成，世界已就绪', { level: 'success', kind: 'section' })
        config.onComplete?.()
      } else if (failed.value) {
        config.onFailed?.(failedStepCode.value, `「${stepLabel(failedStepCode.value)}」执行失败`)
      }
    }
  }

  /** 暂停：当前步骤跑完后停在边界 */
  function pause() {
    if (!running.value) return
    stopRequested = true
    pushLog('已请求暂停：当前步骤结束后停止（AI 调用进行中，无法立即中断）', { kind: 'section' })
  }

  /** 继续：从当前未完成的阶段接着跑 */
  function resume() {
    if (running.value) return
    paused.value = false
    failed.value = false
    return run({ fromStage: nextStageKey.value })
  }

  /**
   * 只重跑某一步（已完成时强制重建该步）。
   *
   * @param {string} code 步骤编码
   */
  async function rerunStep(code) {
    if (running.value) return
    const pid = readProjectId()
    if (!pid) return
    running.value = true
    failed.value = false
    failedStepCode.value = ''
    stopRequested = false
    runStartedAt.value = Date.now()
    clock.value = Date.now()
    startTicker()
    activeStageKey.value = STAGE_BY_STEP[code]?.key || activeStageKey.value
    pushLog(`单独重跑「${stepLabel(code)}」…`, { kind: 'section', stepCode: code })
    try {
      const prevRebuild = options.rebuild
      options.rebuild = true
      const ok = await execStep(code)
      options.rebuild = prevRebuild
      if (!ok) {
        failed.value = !INIT_STEP_META[code]?.optional
        failedStepCode.value = code
      }
    } finally {
      running.value = false
      stopTicker()
      await load(true)
    }
  }

  /**
   * 跳过某个可选步骤（从当前阶段往后不再跑它）。
   *
   * @param {string} code 步骤编码
   */
  async function skip(code) {
    if (running.value) return
    await markSkipped(code, '手动跳过')
    await load(true)
  }

  // ==================== 计时器 ====================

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

  onBeforeUnmount(stopTicker)

  return {
    // 状态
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
    started,
    complete,
    percent,
    stageStates,
    nextStageKey,
    runElapsedText,
    summary,
    // 方法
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

/** 当前时间 HH:mm:ss */
function nowText() {
  return new Date().toTimeString().slice(0, 8)
}

/** 毫秒 →「12 秒」「1 分 05 秒」「1 小时 02 分」 */
export function fmtDuration(ms) {
  const total = Math.max(0, Math.round(Number(ms) || 0))
  const seconds = Math.floor(total / 1000)
  if (seconds < 60) return `${Math.max(0, Math.round(total / 100) / 10)} 秒`
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  if (m < 60) return `${m} 分 ${String(s).padStart(2, '0')} 秒`
  return `${Math.floor(m / 60)} 小时 ${String(m % 60).padStart(2, '0')} 分`
}

// 供模板直接用的派生工具（避免每个组件各自 import 一遍）
export { INIT_STAGES, INIT_STEP_META, INIT_STEP_ORDER, STAGE_BY_STEP, normalizeStepState }
