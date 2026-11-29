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

// 运行模式状态（模式视图 + 能力矩阵 + 每界面最后停留位置）。
//
// 为什么要有 store 而不是每次进页面拉一次：模式是「这一层现在能做什么」的判定依据，
// 顶栏切换器、侧栏裁剪、路由守卫三处都要读它。三处各自发一次请求，就会出现「顶栏说是聊天模式、
// 侧栏还按世界模式渲染」的中间态；而模式切换本身是有副作用的动作，重复请求也会让界面在
// 「切换前 / 切换后」之间闪回。
//
// 与后端的分工：模式与开关的真相在后端（`GET /worlds/{id}/operating-mode`），能力矩阵是后端常量表
// （`GET /modes/capabilities`）。本 store 只做缓存与派生，不持有任何「前端自己判断模式」的逻辑。
import { defineStore } from 'pinia'
import { fetchModeCapabilities, fetchOperatingMode, switchOperatingMode } from '@/shared/api/mode'

/** 能力三态（与后端 ModeCapabilityState 一一对应；前端只用它渲染，不做模式判断） */
export const CAPABILITY_STATE = Object.freeze({
  AVAILABLE: 'AVAILABLE',
  SWITCH_REQUIRED: 'SWITCH_REQUIRED',
  UNAVAILABLE: 'UNAVAILABLE'
})

export const useModeStore = defineStore('operatingMode', {
  state: () => ({
    /** 项目 ID → 模式视图（后端返回值原样缓存） */
    views: {},
    /** 项目 ID → 视图拉取时刻（毫秒；用于判断是否需要刷新，避免守卫里连点重复请求） */
    fetchedAt: {},
    /** 三模式能力矩阵（全局一份，与项目无关） */
    matrix: null,
    /** 矩阵拉取时刻 */
    matrixAt: 0,
    /** 界面 → 最后停留的完整路径（切换模式后回到原处，而不是永远回落地页） */
    lastPaths: {},
    /** 是否有进行中的切换请求（防止连点产生两次切换） */
    switching: false
  }),

  getters: {
    /**
     * 某项目的模式视图（未加载返回 null）。
     *
     * @returns {{mode: string, customized: boolean, capabilities: string[], deviations: string[]}|null}
     */
    viewOf: (state) => (projectId) => (projectId == null ? null : state.views[projectId] || null),

    /**
     * 某项目当前模式 key（未加载时按世界模式渲染：模式是热路径，界面不能因为没拉到就空着）。
     *
     * @returns {string} world / chat / companion
     */
    modeOf: (state) => (projectId) => (projectId == null ? 'world' : (state.views[projectId]?.mode || 'world')),

    /**
     * 某项目是否处于「开关被手动改过」状态（界面角标）。
     *
     * @returns {boolean}
     */
    customizedOf: (state) => (projectId) => Boolean(projectId != null && state.views[projectId]?.customized)
  },

  actions: {
    /**
     * 拉取某项目的模式视图。
     *
     * @param {number} projectId 项目 ID
     * @param {{force?: boolean, maxAgeMs?: number}} options force=强制刷新；maxAgeMs=缓存有效期（默认 15s）
     * @returns {Promise<object|null>} 模式视图；请求失败返回缓存值（可能为 null），不抛
     */
    async load(projectId, options = {}) {
      if (projectId == null) return null
      const { force = false, maxAgeMs = 15000 } = options
      const at = this.fetchedAt[projectId] || 0
      if (!force && Date.now() - at < maxAgeMs && this.views[projectId]) {
        return this.views[projectId]
      }
      try {
        const view = await fetchOperatingMode(projectId)
        if (view) {
          this.views[projectId] = view
          this.fetchedAt[projectId] = Date.now()
        }
        return view
      } catch (e) {
        console.warn('[mode] 读取运行模式失败（按世界模式渲染）：', e)
        return this.views[projectId] || null
      }
    },

    /**
     * 拉取能力矩阵（全局一次）。
     *
     * @param {{force?: boolean}} options force=强制刷新
     * @returns {Promise<object|null>} 矩阵；失败返回缓存值
     */
    async loadMatrix(options = {}) {
      if (this.matrix && !options.force) return this.matrix
      try {
        const matrix = await fetchModeCapabilities()
        if (matrix) {
          this.matrix = matrix
          this.matrixAt = Date.now()
        }
        return matrix
      } catch (e) {
        console.warn('[mode] 读取能力矩阵失败（能力判定按放行处理）：', e)
        return this.matrix
      }
    },

    /**
     * 切换模式并刷新缓存。
     *
     * @param {number} projectId 项目 ID
     * @param {string} mode 目标模式
     * @param {{confirmThaw?: boolean, source?: string}} options 解冻确认与来源
     * @returns {Promise<object>} 切换后的模式视图（失败抛出，由调用方提示）
     */
    async switchMode(projectId, mode, options = {}) {
      if (projectId == null) return null
      this.switching = true
      try {
        const view = await switchOperatingMode(projectId, {
          mode,
          confirmThaw: Boolean(options.confirmThaw),
          source: options.source || 'manual'
        })
        if (view) {
          this.views[projectId] = view
          this.fetchedAt[projectId] = Date.now()
        }
        return view
      } finally {
        this.switching = false
      }
    },

    /**
     * 某项能力在某项目当前模式下的三态。
     *
     * <p>返回 `null` 表示「还不知道」——矩阵或模式视图未加载时，调用方必须放行而不是拦下：
     * 把「没查到」当成「不可用」会让一次网络抖动变成用户点不动任何入口。</p>
     *
     * @param {number} projectId 项目 ID
     * @param {string} capability 能力标识
     * @returns {string|null} AVAILABLE / SWITCH_REQUIRED / UNAVAILABLE / null
     */
    capabilityOf(projectId, capability) {
      if (!capability) return CAPABILITY_STATE.AVAILABLE
      if (!this.matrix || projectId == null) return null
      const mode = this.modeOf(projectId)
      const row = (this.matrix.modes || []).find((m) => m.mode === mode)
      if (!row || !row.states) return null
      return row.states[capability] || null
    },

    /**
     * 能力是否直接可用（`null` 视为放行）。
     *
     * @param {number} projectId 项目 ID
     * @param {string} capability 能力标识
     * @returns {boolean}
     */
    isAllowed(projectId, capability) {
      const state = this.capabilityOf(projectId, capability)
      return state == null || state === CAPABILITY_STATE.AVAILABLE
    },

    /**
     * 哪一模式能让这项能力直接可用（用于把「需要切换」翻成可执行的一步）。
     *
     * <p>顺序即矩阵里的模式顺序（世界 → 聊天 → 陪伴），因此同一能力在多个模式可用时优先返回
     * 世界模式——切换的代价最小。返回 `null` 表示「没有任何模式可用」或「矩阵还没拉到」，
     * 调用方据此不要引导切换。</p>
     *
     * @param {number} projectId 项目 ID
     * @param {string} capability 能力标识
     * @returns {string|null} 模式 key
     */
    modeFor(projectId, capability) {
      if (projectId == null || !capability || !this.matrix) return null
      const hit = (this.matrix.modes || []).find(
        (m) => m && m.states && m.states[capability] === CAPABILITY_STATE.AVAILABLE
      )
      return hit ? hit.mode : null
    },

    /**
     * 记住某界面最后停留的位置（由路由 afterEach 调用）。
     *
     * @param {string} interfaceKey 界面 key（fusheng / dialogue / companion）
     * @param {string} fullPath 完整路径（含 query 之外的 path）
     */
    rememberPath(interfaceKey, fullPath) {
      if (interfaceKey && fullPath) this.lastPaths[interfaceKey] = fullPath
    },

    /**
     * 某界面最后停留的路径。
     *
     * @param {string} interfaceKey 界面 key
     * @returns {string|null}
     */
    lastPathOf(interfaceKey) {
      return interfaceKey ? this.lastPaths[interfaceKey] || null : null
    },

    /** 清空某项目的模式缓存（切世界/关世界时调用，避免拿旧世界的模式渲染新世界）。 */
    forget(projectId) {
      if (projectId == null) return
      delete this.views[projectId]
      delete this.fetchedAt[projectId]
    }
  }
})
