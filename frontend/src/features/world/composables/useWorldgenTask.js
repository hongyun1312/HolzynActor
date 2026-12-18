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
 * Worldgen workflow task state and polling. The two generation flows share the
 * confirm, create, poll and completion mechanism; wording and workflow codes come
 * from the caller. Polling interval, terminal states and error handling are unchanged.
 */
import { ref, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createWorldgenTask, fetchWorldgenTask, fetchWorldgenWorkflows } from '@/shared/api'
import { t } from '@/i18n'

/**
 * Workflow node definition cache keyed by workflow code. Definitions let pending
 * nodes show their real stage names instead of generic waiting placeholders.
 */
export function useWorldgenWorkflowDefs() {
  const workflowDefNodes = ref({})

  /** Load workflow definitions; failures fall back to empty placeholders. */
  async function loadWorkflowDefs() {
    try {
      const list = await fetchWorldgenWorkflows()
      const map = {}
      for (const w of list || []) {
        if (w && w.code && Array.isArray(w.nodes) && w.nodes.length) {
          map[w.code] = w.nodes
        }
      }
      workflowDefNodes.value = map
    } catch (_) {
      workflowDefNodes.value = {}
    }
  }

  /**
   * Merge task nodes with workflow definitions: executed nodes use task output,
   * pending nodes use definition stage names.
   */
  function mergeNodes(task, code) {
    const nodes = (task && task.nodes) || []
    const defs = workflowDefNodes.value[code] || []
    if (!defs.length) {
      const list = nodes.slice()
      const total = (task && task.workflowNodeCount) || list.length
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
    // Append task nodes missing from the definition so no execution record is lost.
    for (const n of nodes) {
      if (!defs.some((d) => d.nodeId === n.nodeId)) list.push(n)
    }
    return list
  }

  return { workflowDefNodes, loadWorkflowDefs, mergeNodes }
}

/**
 * Task state and polling for one worldgen workflow. All required wording and the
 * workflow code are passed explicitly; onSucceeded refreshes the display data.
 */
export function useWorldgenTask(options) {
  const { projectId, workflowCode, mergeNodes, confirmTitle, confirmMessage } = options
  const { startedMessage, createFailedMessage, reentryGuard, onSucceeded } = options

  const dialogVisible = ref(false)
  const starting = ref(false)
  const task = ref(null)
  let pollTimer = null

  /** Node list including pending placeholders. */
  const nodes = computed(() => mergeNodes(task.value, workflowCode))

  /** Confirm, create the task and poll until it reaches a terminal state. */
  async function start() {
    if (reentryGuard && starting.value) return
    try {
      await ElMessageBox.confirm(confirmMessage, confirmTitle, {
        confirmButtonText: t('worldDetail.workflows.startGenerate'),
        cancelButtonText: t('common.action.cancel'),
        type: 'info'
      })
    } catch (_) {
      return
    }
    starting.value = true
    dialogVisible.value = true
    task.value = null
    try {
      const res = await createWorldgenTask({ projectId, workflowCode, inputs: {}, mode: 'worldview_only' })
      ElMessage.success(startedMessage)
      await refresh(res.taskId)
      startPolling(res.taskId)
    } catch (e) {
      task.value = null
      ElMessage.error(e.message || createFailedMessage)
    } finally {
      starting.value = false
    }
  }

  /** Poll every two seconds until the task ends. */
  function startPolling(taskId) {
    stop()
    pollTimer = setInterval(() => refresh(taskId), 2000)
  }

  /** Stop polling; safe to call repeatedly. */
  function stop() {
    if (pollTimer) {
      clearInterval(pollTimer)
      pollTimer = null
    }
  }

  /** Fetch one task snapshot, keeping the previous value on failure. */
  async function refresh(taskId) {
    try {
      const t = await fetchWorldgenTask(taskId)
      task.value = t
      if (t && (t.status === 'succeeded' || t.status === 'failed' || t.status === 'canceled')) {
        stop()
        if (t.status === 'succeeded' && onSucceeded) onSucceeded()
      }
      return t
    } catch (_) {
      return task.value
    }
  }

  return { dialogVisible, starting, task, nodes, start, stop }
}
