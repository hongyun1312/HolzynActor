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
 * 网格方块「爆点」单例（全站唯一入口）。
 *
 * <p>背景层（`GridTileBackground.vue`）自己是引擎宿主，不需要经过这里；本模块只管
 * `--z-fx` 上的爆点层：`GridTileFxLayer.vue` 挂载时 `mountOverlay(el)` 登记宿主，业务侧
 * 任何时候调 `gridFx.burstAt(target, n)` 即可，无需持有组件引用、无需事件总线。</p>
 *
 * <p>为什么要有单例：爆点触发点分散在初始化页、世界生成流水线、以后的其它长任务里，
 * 每处各建一个引擎就会出现"两层方块、两份监听、两处调色板"——与项目"同一能力只留一个入口"
 * 的约定冲突。这里只做三件事：挂载/注销宿主、解析锚点、转发 burstAt。</p>
 *
 * <p>取色与背景层同源（主色 + 5 个邻近色，明暗跟随 `data-theme`），所以爆点看起来就是
 * "背景那套方块亮了一下"，不会出现两套配色。</p>
 */
import { DEFAULT_ACCENT, useTheme } from '@/shared/theme'
import { buildAccentPalette, createGridTileFx } from './gridTileFx'

const themeApi = useTheme()

/** 爆点取色：每粒方块现取，换肤/切明暗无需重建（与背景层同一策略） */
function palette() {
  const dark = document.documentElement.hasAttribute('data-theme')
  return buildAccentPalette(themeApi.effectiveAccent.value, { dark, fallback: DEFAULT_ACCENT })
}

/** 当前挂载的爆点引擎（全站至多一个） */
let layer = null

export const gridFx = {
  /**
   * 登记爆点层宿主（由 `GridTileFxLayer` 在 onMounted 调用）。
   *
   * @param {HTMLElement} el 铺满视口的覆盖层宿主
   * @returns {object|null} 引擎句柄（重复挂载时返回既有实例，不会建第二份）
   */
  mountOverlay(el) {
    if (!el) return null
    if (layer) return layer
    layer = createGridTileFx(el, { mode: 'overlay', palette })
    layer.start()
    return layer
  },

  /** 注销（由 `GridTileFxLayer` 在 onBeforeUnmount 调用）：停监听、清方块 */
  unmount() {
    if (!layer) return
    layer.destroy()
    layer = null
  },

  /**
   * 在锚点附近撒 n 粒。
   *
   * <p>锚点支持三种写法：元素（取其外接矩形中心）、`{x,y}` 坐标、选择器字符串。
   * 选择器查不到时**返回 0 而不是退回视口中心**——否则用户会看到方块在页面正中莫名亮一下，
   * 比"没反馈"更像 bug。</p>
   *
   * @param {Element|{x:number,y:number}|string} target 锚点
   * @param {number} [count] 粒数（初始化单步 12 / 生成阶段 16 / 全部完成 30）
   * @returns {number} 实际生成粒数（0 = 层未挂载、选择器未命中或系统要求减少动态效果）
   */
  burstAt(target, count = 12) {
    if (!layer) return 0
    let anchor = target
    if (typeof target === 'string') {
      anchor = document.querySelector(target)
      if (!anchor) return 0
    }
    return layer.burstAt(anchor, count)
  },

  /** 爆点层是否就绪（校验/调试用） */
  isReady() {
    return !!layer
  }
}
