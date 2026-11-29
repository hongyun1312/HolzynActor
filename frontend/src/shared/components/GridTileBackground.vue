<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0
-->
<!--
  网格方块背景层（界面背景三选一的第三档：solid / cloud / grid）。

  <p>两层：CSS 双线性渐变画的 10px 格线（静态、零 JS 成本）+ 渲染引擎写入的方块
  （`gridTileFx.js`，只动 transform/opacity）。背景模式下引擎跑参考网页的 **both**：
  随机散落常开（100 个/秒）**且**跟随指针移动绘制（快速移动用 Bresenham 补格），
  并在同一层里叠加两种零配置效果：**雨滴涟漪**（3 滴/秒，一圈圈向外荡开）与
  **水面涌浪**（每 10 秒一条斜向波峰扫过，极淡）。三者共用一套方块节点与生命周期，
  不新增图层、不进设置页（参数固化在 `gridTileFx.js` 的 `RIPPLE_CONST` / `SURGE_CONST`）。</p>

  <p>层级：`z-index: var(--z-backdrop)`（-1）——位于根背景之上、`.app-shell` 自身压暗层
  （`--glass-scrim-grid`）之下，因此玻璃卡片的 backdrop-filter 仍能采到它。
  整层 `pointer-events: none` + `aria-hidden`，不拦截点击、hover、文本选中，也不进可访问性树。</p>

  <p>格线为什么用 CSS 而不是 Canvas：10px 间距下画布要整屏重绘才有意义，而格线是静态的，
  两条 linear-gradient 交给合成器即可；方块才需要逐帧动画，所以交给 DOM + CSS 关键帧。</p>

  <p>方块颜色不在这里算：引擎每生成一粒都会回调一次 `palette()`，因此换肤、切明暗、
  进项目触发的题材联动都无需 watch —— 下一粒自然用新色，已存在的方块在 600ms 内代谢掉。</p>
-->
<template>
  <div class="gtb" aria-hidden="true">
    <div class="gtb-grid" />
    <div ref="tilesEl" class="gtb-tiles" />
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { DEFAULT_ACCENT, useTheme } from '@/shared/theme'
import { buildAccentPalette, createGridTileFx } from './gridTileFx'

const props = defineProps({
  /** 进入页面时先撒多少粒（入口页 36，内容页 0）；散落循环本身与它无关 */
  seed: { type: Number, default: 0 }
})

const tilesEl = ref(null)
const themeApi = useTheme()
let fx = null

/**
  * 当前取色板：主色跟人 `--accent`（项目覆盖 > 题材联动 > 用户默认，由 theme 计算好），
  * 明暗决定明度夹取区间。每次生成方块都会调用，所以不需要监听主题变化。
  *
  * @returns {{brush:string,neighbors:string[]}} 主色 + 5 个邻近色
  */
function palette() {
  const dark = document.documentElement.hasAttribute('data-theme')
  return buildAccentPalette(themeApi.effectiveAccent.value, { dark, fallback: DEFAULT_ACCENT })
}

onMounted(() => {
  const host = tilesEl.value
  if (!host) return
  fx = createGridTileFx(host, {
    mode: 'background',
    palette,
    seed: props.seed
  })
  fx.start()
})

// 同一外壳内跳到入口页（比如画廊 → 新建世界）时补一次入口撒落；引擎自己会去重/限流
watch(() => props.seed, (value) => {
  if (value > 0) fx?.seed(value)
})

onBeforeUnmount(() => {
  fx?.destroy()
  fx = null
})
</script>

<style scoped>
/* 铺满视口、压到最底层；固定定位使其不随 .shell-content 滚走 */
.gtb {
  position: fixed;
  inset: 0;
  z-index: var(--z-backdrop, -1);
  overflow: hidden;
  pointer-events: none;
  user-select: none;
}

/* 10px 网格：两条渐变各画一个方向的 1px 线；线色由主题令牌给（浅色深灰 / 深色浅白） */
.gtb-grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(to right, var(--grid-line) 1px, transparent 1px),
    linear-gradient(to bottom, var(--grid-line) 1px, transparent 1px);
  background-size: 10px 10px;
}

/* 方块宿主：引擎往里写绝对定位的方块。
   contain 把方块的布局/绘制影响限制在这一层，避免 100 个/秒的插入触发整页重排。 */
.gtb-tiles {
  position: absolute;
  inset: 0;
  contain: layout style paint;
}
</style>
