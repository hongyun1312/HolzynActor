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
 * 世界模式（日常 / 正常）的前端唯一读口径。
 *
 * <p>为什么要有这个模块：模式决定导航有哪些入口、页面是哪一套、初始化有哪些步骤，
 * 而它只在「创建世界」时选一次、之后不可改。若每个页面各自 {@code fetchProject} 再判断，
 * 就会出现「侧栏已按日常裁剪，主页还在画宏观体征条」这种半套页面。</p>
 *
 * <p>缓存按 {@code projectId} 存一份：世界内的路由切换不该每次都读一次项目表。
 * 未加载 / 读取失败一律按 {@code normal}（= 改造前的行为），避免一次请求失败把页面
 * 悄悄换成另一套。</p>
 */

import { computed, reactive } from 'vue'
import { fetchProject } from '@/shared/api'

/** 世界模式取值（与后端 WorldMode 的 code 同源） */
export const WORLD_MODE_DAILY = 'daily'
export const WORLD_MODE_NORMAL = 'normal'

/** 两档的展示文案（创建卡片、徽标、帮助文本共用） */
export const WORLD_MODE_META = {
  daily: {
    code: WORLD_MODE_DAILY,
    label: '日常',
    summary: '只过自己的日子：人际关系、交谈、营生与日常琐事，不出现势力与宏观演化',
    workflowCode: 'worldgen_build_daily_v1'
  },
  normal: {
    code: WORLD_MODE_NORMAL,
    label: '正常',
    summary: '整个世界都在运行：势力、冲突与宏观社会演化按既定规则推进',
    workflowCode: 'worldgen_build_v1'
  }
}

/** projectId → mode（reactive Map：模板里读 get 会被追踪） */
const modes = reactive(new Map())
/** projectId → 正在加载的 Promise（并发调用只发一次请求） */
const inflight = new Map()

/**
 * 该模式的展示信息（未知按正常）。
 *
 * @param {string} mode 模式 code
 * @returns {{code:string,label:string,summary:string,workflowCode:string}}
 */
export function worldModeMeta(mode) {
  return WORLD_MODE_META[mode] || WORLD_MODE_META[WORLD_MODE_NORMAL]
}

/**
 * 项目当前的世界模式（未加载/未知按 normal）。
 *
 * @param {number|string|null} projectId 项目 ID
 * @returns {'daily'|'normal'}
 */
export function worldModeOf(projectId) {
  const id = Number(projectId)
  if (!Number.isFinite(id)) return WORLD_MODE_NORMAL
  return modes.get(id) || WORLD_MODE_NORMAL
}

/**
 * 该项目是否是日常世界（模板里常用的简写）。
 *
 * @param {number|string|null} projectId 项目 ID
 * @returns {boolean}
 */
export function isDailyWorld(projectId) {
  return worldModeOf(projectId) === WORLD_MODE_DAILY
}

/**
 * 写入模式（创建世界时已知答案，直接种进缓存，省一次请求）。
 *
 * @param {number|string} projectId 项目 ID
 * @param {string} mode 模式 code
 */
export function setWorldMode(projectId, mode) {
  const id = Number(projectId)
  if (!Number.isFinite(id)) return
  modes.set(id, mode === WORLD_MODE_DAILY ? WORLD_MODE_DAILY : WORLD_MODE_NORMAL)
}

/**
 * 确保已加载该项目的世界模式（并发去重；失败不抛，按 normal）。
 *
 * @param {number|string|null} projectId 项目 ID
 * @returns {Promise<'daily'|'normal'>}
 */
export async function ensureWorldMode(projectId) {
  const id = Number(projectId)
  if (!Number.isFinite(id)) return WORLD_MODE_NORMAL
  if (modes.has(id)) return modes.get(id)
  if (inflight.has(id)) return inflight.get(id)
  const task = fetchProject(id)
    .then((p) => {
      const mode = p?.worldMode === WORLD_MODE_DAILY ? WORLD_MODE_DAILY : WORLD_MODE_NORMAL
      modes.set(id, mode)
      return mode
    })
    .catch(() => {
      // 读不到就当正常：不能因为一次请求失败把整个页面换成另一套
      modes.set(id, WORLD_MODE_NORMAL)
      return WORLD_MODE_NORMAL
    })
    .finally(() => inflight.delete(id))
  inflight.set(id, task)
  return task
}

/**
 * 组件用：某项目的模式 + 是否日常。
 *
 * @param {() => (number|string|null)} projectIdGetter 取项目 ID 的函数（保持响应式）
 * @returns {{mode: import('vue').ComputedRef<'daily'|'normal'>, isDaily: import('vue').ComputedRef<boolean>, ensure: () => Promise<'daily'|'normal'>}}
 */
export function useWorldMode(projectIdGetter) {
  const mode = computed(() => worldModeOf(projectIdGetter ? projectIdGetter() : null))
  const isDaily = computed(() => mode.value === WORLD_MODE_DAILY)
  const ensure = () => ensureWorldMode(projectIdGetter ? projectIdGetter() : null)
  return { mode, isDaily, ensure }
}
