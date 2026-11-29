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
 * 普通型人群页：项目级调度运行时 + 定时开关 + 手动调度（features/crowd/composables）。
 *
 * <p>纯提取自 CrowdView.vue。runtime 同时是「上次调度时间」的数据源与字段字典弹窗的
 * 主/次分类字段来源，故由本 composable 持有、按引用传给 useCrowdFieldDict。</p>
 */
import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchOrdinaryNpcRuntime,
  scheduleOrdinaryNpcs,
  scheduleOrdinaryNpcsAi,
  setOrdinaryNpcScheduleEnabled
} from '@/shared/api'

/**
 * @param {string|number} projectId 项目 ID
 * @param {{ loadPage: Function, loadEnv: Function }} deps 调度完成后需要刷新的页面数据
 * @returns 运行时状态与调度动作
 */
export function useCrowdSchedule(projectId, { loadPage, loadEnv }) {
  const scheduleEnabled = ref(false)
  const scheduleSaving = ref(false)
  const runtime = ref({})
  const scheduling = ref(false)
  const schedulingAi = ref(false)

  /** 加载项目级调度运行时信息（开关/主次分类字段/上次调度）。 */
  async function loadRuntime() {
    try {
      const r = (await fetchOrdinaryNpcRuntime(projectId)) || {}
      runtime.value = r
      scheduleEnabled.value = !!r.enabled
    } catch (_) {
      runtime.value = {}
      scheduleEnabled.value = false
    }
  }

  /** 调度：false=程序化，true=两级 AI。 */
  async function doSchedule(useAi) {
    if (useAi) {
      try {
        await ElMessageBox.confirm(
          'AI 两级调度将调用多次 AI（项目级 1 次 + 每个归属各 1 次），会产生 token 消耗。继续？',
          'AI 调度确认',
          { type: 'warning' }
        )
      } catch (_) {
        return
      }
    }
    if (useAi) schedulingAi.value = true
    else scheduling.value = true
    try {
      const res = useAi ? await scheduleOrdinaryNpcsAi(projectId) : await scheduleOrdinaryNpcs(projectId)
      ElMessage.success(`调度完成（${useAi ? '两级 AI' : '程序化'}）：${res.summary || '已推进居民状态'}`)
      await loadPage()
      await loadEnv()
      await loadRuntime()
    } catch (e) {
      ElMessage.error(e.message || '调度失败')
    } finally {
      scheduling.value = false
      schedulingAi.value = false
    }
  }

  /** 项目级定时调度开关。 */
  async function toggleSchedule(v) {
    scheduleSaving.value = true
    try {
      const r = await setOrdinaryNpcScheduleEnabled(projectId, v)
      scheduleEnabled.value = !!r?.enabled
      runtime.value = r || {}
      ElMessage.success(v ? '已开启定时调度（每 5 分钟程序化推进）' : '已关闭定时调度')
    } catch (e) {
      scheduleEnabled.value = !v
      ElMessage.error(e.message || '设置失败')
    } finally {
      scheduleSaving.value = false
    }
  }

  /** 时间外显：ISO 串 → 「YYYY-MM-DD HH:mm:ss」。 */
  function formatTime(t) {
    if (!t) return ''
    return String(t).replace('T', ' ').slice(0, 19)
  }

  return {
    scheduleEnabled,
    scheduleSaving,
    runtime,
    scheduling,
    schedulingAi,
    loadRuntime,
    doSchedule,
    toggleSchedule,
    formatTime
  }
}
