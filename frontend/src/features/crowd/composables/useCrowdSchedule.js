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
 * Project-level scheduling runtime, scheduled toggle and manual scheduling.
 *
 * Runtime also supplies the last scheduling time and the classification fields used by
 * useCrowdFieldDict, so it lives here and is passed by reference.
 */
import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { t } from '@/i18n'
import {
  fetchOrdinaryNpcRuntime,
  scheduleOrdinaryNpcs,
  scheduleOrdinaryNpcsAi,
  setOrdinaryNpcScheduleEnabled
} from '@/shared/api'

/** Runtime state and scheduling actions for one project. */
export function useCrowdSchedule(projectId, { loadPage, loadEnv }) {
  const scheduleEnabled = ref(false)
  const scheduleSaving = ref(false)
  const runtime = ref({})
  const scheduling = ref(false)
  const schedulingAi = ref(false)

  /** Load scheduling runtime: toggle, classification fields and last run. */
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

  /** Schedule: false for programmatic, true for two-level AI. */
  async function doSchedule(useAi) {
    if (useAi) {
      try {
        await ElMessageBox.confirm(
          t('crowd.messages.schedule.aiConfirm'),
          t('crowd.messages.schedule.aiConfirmTitle'),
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
      ElMessage.success(
        t('crowd.messages.schedule.done', {
          mode: useAi ? t('crowd.messages.schedule.modeAi') : t('crowd.messages.schedule.modeProgrammatic'),
          summary: res.summary || t('crowd.messages.schedule.defaultSummary')
        })
      )
      await loadPage()
      await loadEnv()
      await loadRuntime()
    } catch (e) {
      ElMessage.error(e.message || t('crowd.messages.schedule.failed'))
    } finally {
      scheduling.value = false
      schedulingAi.value = false
    }
  }

  /** Toggle scheduled scheduling for the project. */
  async function toggleSchedule(v) {
    scheduleSaving.value = true
    try {
      const r = await setOrdinaryNpcScheduleEnabled(projectId, v)
      scheduleEnabled.value = !!r?.enabled
      runtime.value = r || {}
      ElMessage.success(v ? t('crowd.messages.schedule.enabled') : t('crowd.messages.schedule.disabled'))
    } catch (e) {
      scheduleEnabled.value = !v
      ElMessage.error(e.message || t('crowd.messages.schedule.settingsFailed'))
    } finally {
      scheduleSaving.value = false
    }
  }

  /** Format an ISO timestamp as YYYY-MM-DD HH:mm:ss. */
  function formatTime(value) {
    if (!value) return ''
    return String(value).replace('T', ' ').slice(0, 19)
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
