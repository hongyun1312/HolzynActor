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
 * Progress stream orchestration for the creative draft, extracted from the panel.
 *
 * Owns state, subscriptions and cleanup for both consoles: task node polling every two seconds
 * until a terminal state, the task SSE stream with reconnect while the task is still running, node
 * list merging that fills unexecuted nodes from the workflow definition, the pipeline SSE stream
 * that advances five steps from log and stage events, and timer cleanup on leave.
 *
 * Each stream is opened once here; the component only binds the returned refs.
 *
 * @param {object} [options]
 * @param {import('vue').Ref<object>} [options.consoleRef] Task console ref, held by the panel
 * @param {import('vue').Ref<object>} [options.pipelineConsoleRef] Pipeline console ref, same owner
 * @param {() => void} [options.onTaskSucceeded] Called on success so the panel loads the preview
 */
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchWorldgenTask, openWorldgenPipelineStream, openWorldgenStream } from '@/shared/api'
import { gridFx } from '@/shared/components/gridFx'

/** The five pipeline steps in their initial state: setting saved, cast generation running */
function initialPipelineSteps() {
  return [
    { labelKey: 'gallery.worldgen.pipeline.step1', status: 'succeeded' },
    { labelKey: 'gallery.worldgen.pipeline.step2', status: 'running' },
    { labelKey: 'gallery.worldgen.pipeline.step3', status: 'pending' },
    { labelKey: 'gallery.worldgen.pipeline.step4', status: 'pending' },
    { labelKey: 'gallery.worldgen.pipeline.step5', status: 'pending' }
  ]
}

export function useWorldgenSSE(options = {}) {
  const router = useRouter()
  const { t } = useI18n()
  // The panel owns the template refs; this composable only appends log lines into them
  const consoleRef = options.consoleRef || ref(null)
  const pipelineConsoleRef = options.pipelineConsoleRef || ref(null)
  const onTaskSucceeded = options.onTaskSucceeded

  // ==================== Console state ====================
  const taskId = ref(null)
  const projectId = ref(null)
  const projectName = ref('')
  const workflowName = ref('')
  const workflowNodeCount = ref(0)
  /** Workflow node definitions in execution order, from the nodes field of the workflow list */
  const workflowNodes = ref([])
  const task = ref(null) // Most recently polled task VO
  const taskDone = ref(false) // Task succeeded, so the preview area shows
  let pollTimer = null // Node status poll timer
  let streamRunning = false // Stream subscription flag, which prevents a second subscription
  /**
   * Token of the current task stream, incremented when the task changes or the page is left so
   * late events from an abandoned stream are dropped instead of writing into the new log.
   */
  let streamToken = 0
  /** Current stream handle, cancelled on the way out so it stops holding the connection */
  let streamHandle = null
  /** Pipeline stream token and handle, same rules */
  let pipelineToken = 0
  let pipelineHandle = null

  // ==================== Pipeline state ====================
  const pipelineRunning = ref(false)
  /** Pipeline phase: running, done or interrupted, resolved to text on every language switch */
  const pipelineStatus = ref('')
  const pipelineStatusText = computed(() =>
    pipelineStatus.value ? t(`gallery.worldgen.pipelineStatus.${pipelineStatus.value}`) : ''
  )
  const pipelineStatusTag = ref('primary')
  const pipelineSteps = ref(initialPipelineSteps())
  /**
   * Last stage index that already burst.
   *
   * A reconnecting stream replays stage events, so remembering the index keeps one stage from
   * flashing again on every reconnect, and it also makes the burst independent of the stage count.
   */
  let lastBurstStageIndex = -1

  // ==================== Computed ====================
  /**
   * Console node list: executed nodes come from the task, unexecuted ones are filled from the
   * workflow definition so the user can see what runs next instead of a row of empty placeholders.
   * Without a definition it falls back to padding by nodeCount.
   */
  const displayNodes = computed(() => {
    const nodes = task.value?.nodes || []
    const defs = workflowNodes.value || []
    if (!defs.length) {
      const list = nodes.slice()
      const total = workflowNodeCount.value || list.length
      for (let i = list.length; i < total; i++) {
        list.push({ nodeId: '', label: '', status: 'pending' })
      }
      return list
    }
    const list = []
    for (const def of defs) {
      const hit = nodes.find((n) => n.nodeId && n.nodeId === def.nodeId)
      if (hit) {
        list.push({ ...hit, label: hit.label || def.label })
      } else {
        list.push({ nodeId: def.nodeId, label: def.label, stepType: def.stepType, status: 'pending' })
      }
    }
    // Nodes the task has but the definition lacks are appended so no execution record is lost
    for (const n of nodes) {
      if (!defs.some((d) => d.nodeId === n.nodeId)) list.push(n)
    }
    return list
  })

  /** Failed nodes, which drive the failure card while the task is failed */
  const failedNodes = computed(() => {
    if (!task.value || task.value.status !== 'failed') return []
    return (task.value.nodes || []).filter((n) => n.status === 'failed')
  })

  // ==================== Helpers ====================
  /** Current time as HH:mm:ss */
  function now() {
    return new Date().toTimeString().slice(0, 8)
  }

  /** Append a log line to the task console, reusing one timestamp format for retry and skip */
  function pushLog(message, level = 'info') {
    consoleRef.value?.push({ level, time: now(), message })
  }

  // ==================== Console: stream and polling ====================

  /**
   * Reset the whole run before a new submission.
   *
   * The task id, node list, terminal flags and log all belong to the previous run, and any leftover
   * makes the new run look as if it never started. The old stream is cancelled at the same time so
   * its late events cannot land in the new log.
   */
  function resetRun() {
    stopPolling()
    streamToken += 1
    pipelineToken += 1
    if (streamHandle) {
      try {
        streamHandle.cancel()
      } catch (_) {
        /* Cancelling a finished stream is a no-op */
      }
      streamHandle = null
    }
    if (pipelineHandle) {
      try {
        pipelineHandle.cancel()
      } catch (_) {
        /* Same as above */
      }
      pipelineHandle = null
    }
    streamRunning = false
    taskId.value = null
    projectId.value = null
    projectName.value = ''
    workflowName.value = ''
    workflowNodeCount.value = 0
    workflowNodes.value = []
    task.value = null
    taskDone.value = false
    consoleRef.value?.clear()
    consoleRef.value?.setRunning(false)
    pipelineConsoleRef.value?.clear()
    pipelineConsoleRef.value?.setRunning(false)
    resetPipeline()
  }

  function startConsole() {
    stopPolling()
    subscribeStream()
    startPolling()
  }

  /**
   * Subscribe to the task progress stream, which reconnects while the task still runs and replays
   * the log on reconnect.
   *
   * Every subscription starts from a cleared console and records a token, so events from an old
   * stream are dropped instead of mixing into the current run.
   */
  async function subscribeStream() {
    if (!taskId.value || streamRunning) return
    streamRunning = true
    const token = ++streamToken
    if (streamHandle) {
      try {
        streamHandle.cancel()
      } catch (_) {
        /* Ignored */
      }
      streamHandle = null
    }
    consoleRef.value?.clear()
    consoleRef.value?.setRunning(true)
    consoleRef.value?.push({
      level: 'info',
      time: now(),
      message: t('gallery.worldgen.message.streamStarted', {
        project: projectName.value,
        workflow: workflowName.value,
        id: taskId.value
      })
    })
    streamHandle = openWorldgenStream(taskId.value, {
      onLog: (log) => {
        if (token !== streamToken) return
        consoleRef.value?.push({ level: log?.level || 'info', time: log?.time || now(), message: log?.message })
      },
      onStage: () => {
        /* Stages show up in the log; the progress bar belongs to the setup page */
      },
      onResult: () => {
        /* The refresh after the stream ends handles the outcome */
      }
    })
    try {
      await streamHandle.promise
      if (token !== streamToken) return
      // The stream ended with a result event, so refresh the task to settle it
      const latest = await refreshTask()
      if (latest && latest.status === 'succeeded') {
        taskDone.value = true
        onTaskSucceeded?.()
      }
    } catch (e) {
      if (token !== streamToken) return
      consoleRef.value?.push({
        level: 'error',
        time: now(),
        message: t('gallery.worldgen.message.streamInterrupted', {
          message: e.message || t('gallery.worldgen.message.connectFailed')
        })
      })
      const latest = await refreshTask()
      // A running task reconnects after a drop; a terminal one does not
      if (latest && latest.status === 'running') {
        setTimeout(() => {
          if (token === streamToken) subscribeStream()
        }, 800)
      }
    } finally {
      if (token === streamToken) {
        streamRunning = false
        streamHandle = null
        consoleRef.value?.setRunning(false)
      }
    }
  }

  /** Poll the task every two seconds and stop on a terminal state */
  function startPolling() {
    stopPolling()
    pollTimer = setInterval(refreshTask, 2000)
  }
  function stopPolling() {
    if (pollTimer) {
      clearInterval(pollTimer)
      pollTimer = null
    }
  }

  /** Refresh the task, stop polling once it settles and load the preview when it succeeded */
  async function refreshTask() {
    if (!taskId.value) return task.value
    try {
      const latest = await fetchWorldgenTask(taskId.value)
      task.value = latest
      if (latest && (latest.status === 'succeeded' || latest.status === 'failed' || latest.status === 'canceled')) {
        stopPolling()
      }
      if (latest && latest.status === 'succeeded' && !taskDone.value) {
        taskDone.value = true
        onTaskSucceeded?.()
      }
      return latest
    } catch (_) {
      return task.value
    }
  }

  /** Stop the console: clear timers, subscription flags and any stream still open */
  function stopConsole() {
    stopPolling()
    streamToken += 1
    pipelineToken += 1
    streamRunning = false
    if (streamHandle) {
      try {
        streamHandle.cancel()
      } catch (_) {
        /* Ignored */
      }
      streamHandle = null
    }
    if (pipelineHandle) {
      try {
        pipelineHandle.cancel()
      } catch (_) {
        /* Ignored */
      }
      pipelineHandle = null
    }
    consoleRef.value?.setRunning(false)
    pipelineConsoleRef.value?.setRunning(false)
  }

  /** Reset the pipeline state, used when returning to the form or starting over */
  function resetPipeline() {
    pipelineRunning.value = false
    pipelineStatus.value = ''
    pipelineStatusTag.value = 'primary'
    pipelineSteps.value = initialPipelineSteps()
    lastBurstStageIndex = -1
  }

  // ==================== Full project pipeline stream ====================

  /**
   * Subscribe to the full project pipeline stream, keyed by the build task id.
   *
   * Stage progression follows the backend log wording: cast saved moves the cast step to done and
   * story planning to running, the story result settles that step, the first setup stage starts the
   * setup step, a normal end marks every step done and opens the world, and an error marks the run
   * interrupted and lists the manual paths.
   */
  async function startPipeline() {
    if (!taskId.value || pipelineRunning.value) return
    pipelineRunning.value = true
    const token = ++pipelineToken
    if (pipelineHandle) {
      try {
        pipelineHandle.cancel()
      } catch (_) {
        /* Ignored */
      }
      pipelineHandle = null
    }
    lastBurstStageIndex = -1
    pipelineStatus.value = 'running'
    pipelineStatusTag.value = 'primary'
    pipelineConsoleRef.value?.clear()
    pipelineConsoleRef.value?.setRunning(true)
    pipelineConsoleRef.value?.push({
      level: 'info',
      time: now(),
      message: t('gallery.worldgen.message.pipelineLog', { id: taskId.value })
    })
    pipelineHandle = openWorldgenPipelineStream(taskId.value, {
      onLog: (log) => {
        if (token !== pipelineToken) return
        pipelineConsoleRef.value?.push({ level: log.level || 'info', time: log.time || now(), message: log.message })
        const msg = (log && log.message) || ''
        // Cast saved moves the cast step to done, and story planning follows immediately
        if (msg.includes('角色落库完成') && pipelineSteps.value[1].status !== 'succeeded') {
          pipelineSteps.value[1].status = 'succeeded'
          pipelineSteps.value[2].status = 'running'
        }
        // Story planning start and result drive that step; an unfinished plan is a warn, not a done,
        // because the UI must show that it can still be rerun instead of pretending it finished
        if (msg.includes('开始故事规划')) {
          pipelineSteps.value[2].status = 'running'
        }
        if (msg.includes('故事规划完成')) {
          pipelineSteps.value[2].status = 'succeeded'
          pipelineSteps.value[3].status = 'running'
        }
        if (msg.includes('故事规划未完成')) {
          pipelineSteps.value[2].status = 'warn'
          pipelineSteps.value[3].status = 'running'
        }
      },
      onStage: (st) => {
        if (token !== pipelineToken) return
        // The first setup stage event starts the setup step, story planning having settled
        if (pipelineSteps.value[3].status !== 'succeeded') {
          pipelineSteps.value[3].status = 'running'
        }
        // Burst a few tiles on the pipeline card, once per stage even when events replay
        const stageIndex = Number(st?.index)
        if (!Number.isFinite(stageIndex) || stageIndex === lastBurstStageIndex) return
        lastBurstStageIndex = stageIndex
        gridFx.burstAt('[data-fx-anchor="worldgen-pipeline"]', 16)
      }
    })
    try {
      await pipelineHandle.promise
      if (token !== pipelineToken) return
      pipelineRunning.value = false
      pipelineConsoleRef.value?.setRunning(false)
      pipelineStatus.value = 'done'
      pipelineStatusTag.value = 'success'
      // The story step keeps its real state: succeeded, or warn when it can still be rerun
      pipelineSteps.value[3].status = 'succeeded'
      pipelineSteps.value[4].status = 'succeeded'
      // Closing burst. The effect layer lives on AppShell and survives the redirect that follows,
      // because the tiles sit in a fixed layer independent of the page
      gridFx.burstAt('[data-fx-anchor="worldgen-pipeline"]', 30)
      const storyDone = pipelineSteps.value[2].status === 'succeeded'
      ElMessage.success(
        storyDone ? t('gallery.worldgen.message.pipelineDone') : t('gallery.worldgen.message.pipelineDoneStory')
      )
      router.push(`/world/${projectId.value}/world`)
    } catch (e) {
      if (token !== pipelineToken) return
      pipelineRunning.value = false
      pipelineConsoleRef.value?.setRunning(false)
      pipelineStatus.value = 'interrupted'
      pipelineStatusTag.value = 'danger'
      const msg = e && e.message ? e.message : t('gallery.worldgen.message.disconnected')
      pipelineConsoleRef.value?.push({
        level: 'error',
        time: now(),
        message: t('gallery.worldgen.message.pipelineInterrupted', { message: msg })
      })
      ElMessageBox.confirm(
        t('gallery.worldgen.message.pipelineFailedBody', { message: msg }),
        t('gallery.worldgen.message.pipelineFailedTitle'),
        {
          confirmButtonText: t('gallery.worldgen.message.pipelineGo'),
          cancelButtonText: t('gallery.worldgen.message.pipelineStay'),
          type: 'warning'
        }
      )
        .then(() => router.push(`/world/${projectId.value}/world`))
        .catch(() => {
          /* Stay on this page */
        })
    } finally {
      if (token === pipelineToken) pipelineHandle = null
    }
  }

  return {
    // Task and console state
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
    // Subscription and polling, which the panel restarts after a retry or skip
    startConsole,
    stopConsole,
    resetRun,
    startPolling,
    subscribeStream,
    pushLog,
    // Full project pipeline
    pipelineStatusText,
    pipelineStatusTag,
    pipelineSteps,
    startPipeline,
    resetPipeline
  }
}
