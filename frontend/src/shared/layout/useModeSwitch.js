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

// 运行模式切换的唯一副作用入口（顶栏切换器、命令面板共用）。
//
// 为什么单独成 composable 而不是写进外壳组件：切换模式要同时做三件事——写后端、刷缓存、导航到
// 目标界面。这三件事必须原子地发生：只切模式不导航，用户会停在一个当前模式不该显示的页面上；
// 只导航不切模式，界面与运行态就分叉了。把这段逻辑放一份，命令面板与切换按钮就不会各写一遍、
// 然后慢慢长出两套「切换后去哪」的规则。
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { COMPANION_HOME, itemPath, modeInfo } from './navModel'
import { useModeStore } from '@/shared/store/mode'

/**
 * 创建模式切换器。
 *
 * @param {() => (number|null)} getProjectId 取当前项目 ID（项目为空时不动作）
 * @returns {{ activate: (payload: {mode: string, confirmThaw?: boolean, source?: string}) => Promise<boolean>,
 *            switchByInterface: () => Promise<boolean> }} 切换入口
 */
export function useModeSwitch(getProjectId) {
  const router = useRouter()
  const route = useRoute()
  const modeStore = useModeStore()

  /**
   * 切换运行模式并落到目标界面。
   *
   * <p>落点优先取该界面「上次停留的位置」（模式来回切换时用户不该被丢回落地页），
   * 没有记录才去落地页。</p>
   *
   * @param {{mode: string, confirmThaw?: boolean, source?: string}} payload 目标模式与解冻确认
   * @returns {Promise<boolean>} true=切换成功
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
      ElMessage.error('切换运行模式失败：' + (e?.message || '请稍后重试'))
      return false
    }
    const mode = modeInfo(target)
    // 陪伴模式有自己的壳（项目外的 `/companion`）：它的落点不是 `/world/:id/<landing>`，
    // 因此不能走下面的 itemPath 拼装——那条路会拼出一个不存在的项目子路由。
    if (mode.key === 'companion') {
      if (route.path !== COMPANION_HOME) await router.push(COMPANION_HOME)
      return true
    }
    const landing = mode.landing || 'sandbox'
    const remembered = modeStore.lastPathOf(mode.key)
    const fallback = itemPath(projectId, landing)
    if (remembered && remembered !== route.path) {
      try {
        await router.replace(remembered)
        return true
      } catch (_) {
        /* 记录的位置已失效 → 退回落地页 */
      }
    }
    if (fallback !== route.path) await router.push(fallback)
    return true
  }

  /**
   * 按界面切换（命令面板用）：界面由模式决定，所以这里换算成模式再走同一条路。
   * 用户点「切换到世界界面」是一次显式选择，按「已确认解冻」处理。
   *
   * @returns {Promise<boolean>} true=切换成功
   */
  async function switchByInterface() {
    const projectId = getProjectId()
    if (projectId == null) return false
    const target = modeStore.modeOf(projectId) === 'chat' ? 'world' : 'chat'
    return activate({ mode: target, confirmThaw: target === 'world' })
  }

  return { activate, switchByInterface }
}
