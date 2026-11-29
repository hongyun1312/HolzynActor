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
  像素块进度条：一整片「像素矩阵」（默认 4 行 × 若干列，像素 6px、紧连无缝），
  按百分比从左到右逐列点亮，代替常见的单色细进度条。

  <p>为什么是矩阵而不是一排大方块：一排 20px 方块更像"分段进度"，而像素矩阵把进度做成
  「一块正在被填满的像素屏」，与全站 10px 网格方块的视觉语言同源，也不会因为格数少而一格一跳。</p>

  <p>实现要点：</p>
  <ul>
  <li>列数 = 容器宽度 ÷ 像素边长（`ResizeObserver` 实时算）；像素紧贴、无间距，整条高度 = 行数 × 像素；</li>
  <li>点亮顺序按**列优先**：第 c 列从上到下 4 颗填满，再进入第 c+1 列——所以右边缘始终是一条正在生长的竖边，
      而不是"先铺满第一行再铺第二行"的走纸感；</li>
  <li>颜色取主色的「同色系色阶」（8 档，色相绕主色 ±24° + 明度/饱和度交错，明暗跟随主题），
      逐颗确定性随机散布：整条是蓝色系像素屏，但不会只有一种主色；同一颗像素永远同色，重渲染不闪色；</li>
  <li>只有**当前列**做一次弹入（`is-front`），避免一次点亮几百颗时同时跑几百个动画；</li>
  <li>无障碍：容器 `role="progressbar"` + `aria-valuenow`；`prefers-reduced-motion` 下无动画无过渡。</li>
  <li><b>设备像素对齐</b>：Windows 125%/150% 缩放下，相邻像素块的边界会落在半个设备像素上，
      两块各按 50% 覆盖同一物理像素时中间会透出一道 1px 亮缝。因此整条矩阵按 `translateX`
      把左边缘吸附到整数设备像素：100%（6px = 6 设备像素）与 150%（6px = 9 设备像素）下像素块严丝合缝；
      125% 下单元格是 7.5 设备像素、而 CSS 布局单位只有 1/64px，无法表示整数设备像素，
      每隔一格的边界仍会有 1 设备像素的柔化（放大 8 倍可见，原生比例下不可辨）。</li>
  </ul>
-->
<template>
  <div
    ref="hostRef"
    class="pixel-progress"
    role="progressbar"
    :aria-valuenow="Math.round(safePercent)"
    aria-valuemin="0"
    aria-valuemax="100"
    :aria-label="label"
    :style="{ '--pp-pixel': `${pixelSize}px`, '--pp-cols': columns }"
  >
    <div
      ref="gridRef"
      class="pp-grid"
      aria-hidden="true"
      :style="shift ? { transform: `translateX(${shift}px)` } : null"
    >
      <span
        v-for="cell in cells"
        :key="cell.i"
        class="pp-pixel"
        :class="{ 'is-filled': cell.filled, 'is-front': cell.front }"
        :style="cell.filled ? { backgroundColor: cell.color } : null"
      />
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { DEFAULT_ACCENT, useTheme } from '@/shared/theme'
import { buildAccentShades } from './gridTileFx'

const props = defineProps({
  /** 进度百分比（0~100） */
  percentage: { type: Number, default: 0 },
  /** 无障碍名称（读屏用，例如「初始化进度」） */
  label: { type: String, default: '进度' },
  /** 单颗像素边长 px（像素紧连，不留间距） */
  pixel: { type: Number, default: 6 },
  /** 像素矩阵的行数（3~4 行是"像素条"的观感甜点） */
  rows: { type: Number, default: 4 }
})

const themeApi = useTheme()

const hostRef = ref(null)
const gridRef = ref(null)
const hostWidth = ref(0)
let resizeObserver = null

/** 设备像素比（浏览器缩放/换显示器会变，只作吸附用，不参与业务） */
const dpr = ref(typeof window === 'undefined' ? 1 : window.devicePixelRatio || 1)
/** 整条像素矩阵的横向补偿（单位 CSS px），把左边缘对到整数设备像素 */
const shift = ref(0)

/**
 * 把矩阵左边缘吸附到整数设备像素。
 *
 * <p>相邻背景色在半个设备像素上会各自按 50% 覆盖，叠加后透出底色，形成 1px 亮缝；
 * 起点 + 整数边长都在设备像素栅格上时才不会出现。`getBoundingClientRect` 含当前
 * transform，所以先用 `- shift` 还原成布局位置再算补偿量（幂等，重复调用不会漂移）。</p>
 */
function syncShift() {
  const el = gridRef.value
  if (!el) return
  const ratio = dpr.value || 1
  const layoutLeft = el.getBoundingClientRect().left - shift.value
  const deviceLeft = layoutLeft * ratio
  const next = (Math.round(deviceLeft) - deviceLeft) / ratio
  if (Math.abs(next - shift.value) > 0.01) shift.value = next
}

function readDpr() {
  const next = window.devicePixelRatio || 1
  if (next !== dpr.value) {
    dpr.value = next
    nextTick(syncShift)
  }
}

onMounted(() => {
  window.addEventListener('resize', readDpr)
  if (!hostRef.value || typeof ResizeObserver === 'undefined') return
  resizeObserver = new ResizeObserver((entries) => {
    hostWidth.value = entries[0]?.contentRect?.width || 0
    syncShift()
  })
  resizeObserver.observe(hostRef.value)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', readDpr)
  resizeObserver?.disconnect()
  resizeObserver = null
})

/** 深浅切换没有响应式依赖（主题写在 html[data-theme] 上），用观察器记一个版本号来触发重算 */
const themeVersion = ref(0)
let themeObserver = null

onMounted(() => {
  themeObserver = new MutationObserver(() => { themeVersion.value += 1 })
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] })
})

onBeforeUnmount(() => {
  themeObserver?.disconnect()
  themeObserver = null
})

const safePercent = computed(() => Math.max(0, Math.min(100, Number(props.percentage) || 0)))
const rowCount = computed(() => Math.max(1, Math.min(8, Math.round(props.rows) || 4)))
const pixelSize = computed(() => Math.max(2, Math.min(24, Number(props.pixel) || 6)))

/** 当前宽度能放下多少列（不足一颗像素的余量丢弃，保证每颗像素完整） */
const columns = computed(() => {
  const width = hostWidth.value
  if (!width) return 1
  return Math.max(1, Math.floor(width / pixelSize.value))
})

/** 列数变化会重排整条矩阵，重排后重新吸附一次左边缘 */
watch(columns, () => nextTick(syncShift))

/** 点亮总颗数（四舍五入：1% 也会亮第一颗，避免"没开始"的错觉） */
const filledPixels = computed(() => {
  const percent = safePercent.value
  const total = columns.value * rowCount.value
  if (percent <= 0) return 0
  if (percent >= 100) return total
  return Math.max(1, Math.min(total, Math.round((percent / 100) * total)))
})

/** 同色系色阶：8 种"看着都像主色"的颜色（色相 ±24° + 明度/饱和度交错），供逐颗随机散布 */
const palette = computed(() => {
  // 依赖 themeVersion：切深浅后重算（主色本身是响应式依赖，会自动触发）
  themeVersion.value
  const dark = document.documentElement.hasAttribute('data-theme')
  return buildAccentShades(themeApi.effectiveAccent.value, { dark, fallback: DEFAULT_ACCENT, count: 8 })
})

/**
 * 稳定的 0~1 伪随机（同一坐标永远同值）。
 *
 * <p>用整数散列而不是 `Math.random()`：颜色与毛边必须"看起来随机、重渲染不变"，
 * 否则每刷新一次进度条就重新洗牌，观感像故障。</p>
 *
 * @param {number} a 列/块坐标
 * @param {number} b 行/盐值
 * @returns {number} [0,1) 之间的确定性伪随机数
 */
function hash01(a, b) {
  let h = (a * 73856093) ^ (b * 19349663)
  h = (h ^ (h >>> 13)) >>> 0
  return (h % 1024) / 1024
}

/**
 * 每行点亮到第几列（右侧边界）。
 *
 * <p>约束（用户 2026-11-20 明确）：① 每行必须"从左连续点亮"，不允许出现空白像素后面还有像素；
 * ② 四行的右端点最多相差 2 格。所以这里只给每行一个 ±0.6 列的相位差，
 * 四舍五入后行与行最多差 2 列——边界有 1~2 格的参差，但不会出现"锯齿大斜坡"。
 * 相位随边界位置缓慢变化，进度推进时台阶会自然换形。</p>
 */
const rowEnds = computed(() => {
  const cols = columns.value
  const rows = rowCount.value
  const filled = filledPixels.value
  const total = cols * rows
  const edge = (filled / total) * cols
  const allFilled = filled >= total
  const ends = new Array(rows)
  for (let row = 0; row < rows; row++) {
    if (allFilled) {
      ends[row] = cols
    } else if (filled <= 0) {
      ends[row] = 0
    } else {
      const phase = 0.6 * Math.sin(row * 2.1 + edge * 1.3)
      ends[row] = Math.min(cols, Math.max(0, Math.round(edge + phase)))
    }
  }
  return ends
})

/**
 * 颜色轮转相位：每 ~0.5 秒自增一次，所有已点亮像素重新抽一档同色系颜色。
 *
 * <p>为什么用定时器改相位而不是 CSS 动画：要让**每一颗**像素的颜色各自随机变化，
 * CSS 只能给每颗挂一条动画（700+ 个动画/图层，代价高）；而每 0.5 秒整体重算一次、
 * 配合 `transition: background-color` 的插值，视觉上就是"整条像素在微微流动"，
 * 一帧只写一次样式，代价可控（进度条只在初始化页出现）。</p>
 */
const colorPhase = ref(0)
let colorTimer = null
const reducedQuery = typeof window !== 'undefined' ? window.matchMedia('(prefers-reduced-motion: reduce)') : null

function tickColor() {
  if (reducedQuery?.matches) return
  colorPhase.value = (colorPhase.value + 1) % 997
}

onMounted(() => {
  colorTimer = setInterval(tickColor, 520)
})

onBeforeUnmount(() => {
  if (colorTimer) clearInterval(colorTimer)
  colorTimer = null
})

/**
 * 生成像素矩阵（行优先铺进 DOM）。
 *
 * <p><b>配色</b>：逐颗取色（不是成块），从主色的同色系色阶里随机挑一档——整条是"蓝色系的像素屏"，
 * 色相小幅游走、明度有亮有暗，但都在同一个色系里，所以有层次而不花。</p>
 */
const cells = computed(() => {
  const cols = columns.value
  const rows = rowCount.value
  const total = cols * rows
  const shades = palette.value
  const ends = rowEnds.value
  const phase = colorPhase.value
  const list = new Array(total)
  for (let row = 0; row < rows; row++) {
    const end = ends[row]
    for (let col = 0; col < cols; col++) {
      const i = row * cols + col
      const isFilled = col < end
      // 每行最右一颗做一次弹入（整条最多 4 颗，不会几百颗同时动画）
      const isFront = isFilled && col === end - 1 && end < cols
      // 相位一变，每颗都重新抽一档：整条像素的颜色持续随机变化（配合 CSS 过渡，不跳变）
      const seed = hash01(col + 11 + phase * 37, row * 5 + 3 + phase * 13)
      const color = shades[Math.floor(seed * shades.length) % shades.length]
      list[i] = { i, filled: isFilled, front: isFront, color }
    }
  }
  return list
})
</script>

<style scoped>
.pixel-progress {
  width: 100%;
  padding: 2px 0;
}

/* 像素矩阵：像素尺寸固定、彼此紧贴（没有 gap），整体高度 = 行数 × 像素边长。
   宽度由 JS 按列数算好后写进 --pp-cols（列数不参与 CSS 变量计算，避免 repeat(var()) 兼容问题）。 */
.pp-grid {
  display: flex;
  flex-wrap: wrap;
  width: calc(var(--pp-cols) * var(--pp-pixel));
  max-width: 100%;
  border-radius: 3px;
  overflow: hidden;
  position: relative;
}

/* 顶亮底暗的一层极淡渐变：让整条像素屏有"玻璃屏"的体积感，而不是一张纯色纸片 */
.pp-grid::after {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.16), rgba(255, 255, 255, 0) 45%, rgba(0, 0, 0, 0.1));
}

.pp-pixel {
  display: block;
  width: var(--pp-pixel);
  height: var(--pp-pixel);
  flex: 0 0 auto;
  /* 未点亮：极淡的实心像素 + 1px 内描边，远看是一块"待点亮的像素屏" */
  background: var(--bg-hover);
  box-shadow: inset 0 0 0 1px var(--border-l1);
  /* 颜色每 0.5s 重抽一次，靠这行过渡把跳变变成"呼吸式"渐变——没有它就会闪 */
  transition: background-color 0.55s linear;
}

.pp-pixel.is-filled {
  box-shadow: none;
}

/* 前端列弹一下：只做 transform/opacity，走合成器 */
.pp-pixel.is-front {
  animation: pp-fill 0.26s cubic-bezier(0.2, 0.8, 0.3, 1);
}

@keyframes pp-fill {
  0% { transform: scale(0.55); opacity: 0.4; }
  65% { transform: scale(1.18); opacity: 1; }
  100% { transform: scale(1); opacity: 1; }
}

/* 系统减少动态效果：停掉逐颗变色与弹入，只留静态进度 */
@media (prefers-reduced-motion: reduce) {
  .pp-pixel { transition: none; }
  .pp-pixel.is-front { animation: none; }
}
</style>
