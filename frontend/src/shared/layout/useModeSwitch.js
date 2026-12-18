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

// The only side-effecting entry point for switching the run mode, shared by the topbar switcher and
// the command palette.
//
// Why a composable instead of logic inside the shell: switching a mode does three things at once,
// writing the backend, refreshing the cache and navigating to the target interface, and those must
// happen atomically. Switching without navigating leaves the user on a page the new mode should not
// show; navigating without switching desyncs the interface from the run state. Keeping one copy stops
// the palette and the switcher from growing two different rules about where to land afterwards.
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { itemPath, modeInfo } from './navModel'
import { useModeStore } from '@/shared/store/mode'
import { t } from '@/i18n'

/**
 * Create a mode switcher.
 *
 * getProjectId supplies the current project id; nothing happens while it is null.
 * Returns the activate and switchByInterface entry points.
 */
export function useModeSwitch(getProjectId) {
  const router = useRouter()
  const route = useRoute()
  const modeStore = useModeStore()

  /**
   * Switch the run mode and land on the target interface.
   *
   * The landing point prefers wherever the user last was in that interface, so flipping modes does
   * not throw them back to the landing page, and falls back to the landing page when nothing is
   * remembered.
   *
   * payload carries the target mode, whether thawing is confirmed, and the call source.
   * Returns whether the switch succeeded.
   */
  async function activate(payload) {
    const projectId = getProjectId()
    const target = payload && payload.mode
    if (projectId == null || !target) return false
    if (modeStore.switching) return false
    try {
      await modeStore.switchMode(projectId, target, {
        confirmThaw: Boolean(payload.confirmThaw),
        source: payload.source || 'manual'
      })
      await modeStore.load(projectId, { force: true })
    } catch (e) {
      ElMessage.error(t('shell.modeSwitch.failed', { error: e?.message || t('shell.modeSwitch.retry') }))
      return false
    }
    const mode = modeInfo(target)
    const landing = mode.landing || 'sandbox'
    const remembered = modeStore.lastPathOf(mode.key)
    const fallback = itemPath(projectId, landing)
    if (remembered && remembered !== route.path) {
      try {
        await router.replace(remembered)
        return true
      } catch (_) {
        /* The remembered path is gone, so fall through to the landing page */
      }
    }
    if (fallback !== route.path) await router.push(fallback)
    return true
  }

  /**
   * Switch by interface, for the command palette: the interface follows the mode, so this converts
   * to a mode and takes the same path. Clicking "switch to world interface" is an explicit choice,
   * so it counts as a confirmed thaw.
   *
   * Returns whether the switch succeeded.
   */
  async function switchByInterface() {
    const projectId = getProjectId()
    if (projectId == null) return false
    const target = modeStore.modeOf(projectId) === 'chat' ? 'world' : 'chat'
    return activate({ mode: target, confirmThaw: target === 'world' })
  }

  return { activate, switchByInterface }
}
