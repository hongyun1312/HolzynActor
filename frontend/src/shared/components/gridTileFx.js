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
 * 网格方块动效渲染引擎（界面背景三选一之「网格方块」+ 生成爆点层共用）。
 *
 * <p>来源：`docs/参考文档/参考前端资源/02_网格方块参考网页.html` 的核心逻辑
 * （方块池 / 网格量化 / Bresenham 补格 / 散落累加器 / 生命抖动），按本项目需求改写：</p>
 * <ul>
 *   <li>格子 10px、存留 600ms、散落 100 个/秒、主色概率 0.5 —— 全部固化（设置页只做三选一，见设计文档 §4.6）；</li>
 *   <li>颜色不再从 10 个固定色里随机，改为按主题主色 `--accent` 推导「主色 + 5 个邻近色」，换肤即跟随；</li>
 *   <li>去掉参考网页的「每 420ms 轮换笔刷色」「光标高亮格」「边缘渐隐」——与本项目换肤语义、
 *       既有压暗层冲突（再画一个描边格会像双光标）；</li>
 *   <li>新增爆点 API `burstAt()`：生成/初始化阶段完成时，让那一小片同时亮一下。</li>
 *   <li>新增两种背景效果（取自原型 `docs/参考文档/参考前端资源/04_雨滴涟漪原型.html` 调定的参数）：
 *       雨滴涟漪（`RIPPLE_CONST`，零配置按固定密度混进随机散落）与水面涌浪（`SURGE_CONST`，
 *       每 10 秒一条斜向波峰扫过）。两者都只在背景位跑，爆点位只响应 `burstAt()`。</li>
 * </ul>
 *
 * <p>渲染形态：只往宿主里追加绝对定位的 `<div class="gtb-tile">`，位移/缩放/透明度交给 CSS 关键帧
 * （`global.css` 的 `.gtb-tile` + `@keyframes gtb-tile-life`）——只动 `transform` / `opacity` 才走合成器，
 * 不触发布局与重绘。每粒方块到点由 `animationend` 自删，本引擎不维护逐粒计时器。</p>
 *
 * <p>两种宿主（同一时刻只会有一个 `mode='background'`）：</p>
 * <ul>
 *   <li>`mode:'background'`：背景位（`z-index: var(--z-backdrop)`）——散落常开 **且** 指针移动绘制
 *       （参考网页的 both 模式）；触屏不绘制（易与滚动打架），粗指针设备散落减半；</li>
 *   <li>`mode:'overlay'`：爆点位（`z-index: var(--z-fx)`）——不散落、不跟指针，只响应 `burstAt()`。</li>
 * </ul>
 */

/** 固化参数：不对外开放，改这里等于改设计规格（设计文档 §4.6） */
export const GRID_FX_CONST = Object.freeze({
  cell: 10,          // 格子边长 px（固定，与视口左上角对齐）
  life: 600,         // 存留时长 ms（实际按 jitter 抖动）
  jitter: 0.15,      // 生命抖动 ±15%（510~690ms，避免整齐消失）
  colorBias: 0.5,    // 主色概率（其余走邻近色）
  spawnRate: 100,    // 散落密度 个/秒
  // 同屏上限：加涟漪 + 涌浪前稳态 60~80、240 属"异常输入兜底"；
  // 现在稳态约 285 粒（散落 60 + 涟漪 175 + 涌浪 50），240 会变成常态踢人——
  // 被踢掉的往往正是还在扩散的圈（半截消失），所以抬到 420 只兜真正的异常。
  maxTiles: 420,
  maxPerFrame: 60,   // 单帧生成上限（切回前台不补帧爆量）
  dtClamp: 0.1,      // 单帧时间步上限（秒）
  burstWidth: 120,   // 爆点落点区域宽 px
  burstHeight: 60    // 爆点落点区域高 px
})

/**
 * 雨滴涟漪：零配置混进随机散落（不设开关、不进设置页）。
 *
 * <p>一滴落下 → 每 150ms 向外荡开一圈 → 单圈 600ms 内亮起再散去；整滴共用一个颜色，
 * 外圈按 `rim` 变淡。5 圈 / 间距 1 格时相邻圈会自然叠成一片"往外推的水面"，
 * 这是原型页里调定的观感，不是参数错了。</p>
 */
export const RIPPLE_CONST = Object.freeze({
  rate: 3,           // 滴/秒（粗指针设备减半，与散落同口径）
  rings: 5,          // 圈数
  spacing: 1,        // 圈间距（格）
  stagger: 150,      // 相邻两圈的时间差 ms
  life: 600,         // 单圈存留 ms
  peak: 1,           // 波前峰值不透明度
  rim: 0.75,         // 外圈衰减（0 = 各圈一样亮）
  bloom: 1,          // 波前膨胀倍数（1 = 只亮不放大）
  density: 1         // 环上抽稀（1 = 每格都亮）
})

/**
 * 水面涌浪：一条斜向波峰每 10s 从左上扫到右下，沿线上零星点亮极淡的方块。
 *
 * <p>为什么不用"渐变亮带"：整屏渐变叠在浅灰底上像脏了一块，而且和 1px 格线打架；
 * 走同一套方块语言反而更像"水面被波峰带起的反光"，成本也只有一个 transform。</p>
 */
export const SURGE_CONST = Object.freeze({
  period: 10000,     // 扫过一次的周期 ms
  density: 45,       // 每秒点亮多少粒（沿波峰线）
  peak: 0.22,        // 亮度（每粒再随机 0.55~1 倍，避免整条线像扫描条）
  width: 90,         // 波峰带厚度 px
  angle: 18,         // 倾斜角度 deg
  life: 1100         // 光点存留 ms
})

/**
 * 生成源头黑名单：命中即不生成（而不是生成了再隐藏）。
 *
 * <p>`canvas` 单独列出——地图/拓扑/沙盘拖拽会刷出大量用户根本看不见的方块，纯浪费；
 * 顶栏与侧栏是常驻 chrome，跟着指针闪会显得脏。</p>
 */
export const GRID_FX_IGNORE = [
  'button', 'a', 'input', 'textarea', 'select',
  '[role="button"]', '[contenteditable="true"]',
  '.el-dialog', '.el-overlay', '.el-popper', '.el-message-box',
  '.shell-topbar', '.shell-sidebar-slot',
  'canvas'
].join(',')

const REDUCED_MOTION = '(prefers-reduced-motion: reduce)'
const COARSE_POINTER = '(pointer: coarse)'

/** 邻近色相对主色的色相偏移（度）；左右不对称是照参考观感定的，不追求等距 */
const NEIGHBOR_HUE_SHIFT = [-42, -21, 19, 38, 58]
/** 邻近色的固定饱和/明度抖动（%），落在设计文档 §4.5 的 ±8 / ±6 区间内 */
const NEIGHBOR_SAT_SHIFT = [-8, 6, -6, 8, -4]
const NEIGHBOR_LIGHT_SHIFT = [6, -6, 4, -4, 8]

/** 主色退化时的兜底色（与 `DEFAULT_ACCENT` 同值，此处不 import 主题模块以保持引擎无依赖） */
const FALLBACK_ACCENT = '#4176e6'

function clamp(n, min, max) {
  return Math.min(max, Math.max(min, n))
}

/**
 * HEX → HSL。
 *
 * @param {string} hex `#rgb` / `#rrggbb`（可带 3 位缩写）
 * @returns {{h:number,s:number,l:number}|null} 解析失败返回 null
 */
function hexToHsl(hex) {
  const matched = /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(String(hex || '').trim())
  if (!matched) return null
  let digits = matched[1]
  if (digits.length === 3) digits = digits.split('').map((c) => c + c).join('')
  const r = parseInt(digits.slice(0, 2), 16) / 255
  const g = parseInt(digits.slice(2, 4), 16) / 255
  const b = parseInt(digits.slice(4, 6), 16) / 255
  const max = Math.max(r, g, b)
  const min = Math.min(r, g, b)
  const l = (max + min) / 2
  const delta = max - min
  if (!delta) return { h: 0, s: 0, l: l * 100 }
  const s = delta / (1 - Math.abs(2 * l - 1))
  let h
  if (max === r) h = ((g - b) / delta) % 6
  else if (max === g) h = (b - r) / delta + 2
  else h = (r - g) / delta + 4
  h *= 60
  if (h < 0) h += 360
  return { h, s: s * 100, l: l * 100 }
}

/** HSL → CSS 颜色串（用逗号旧语法，兼容面比空格语法宽） */
function hslToCss(h, s, l) {
  return `hsl(${Math.round(h)}, ${Math.round(s)}%, ${Math.round(l)}%)`
}

/**
 * 由主题主色推导调色板（设计文档 §4.5）。
 *
 * <p>主色明度夹在 42~58%（深色主题 58~72%）区间内，避免某些主色过暗看不清、
 * 过亮在浅底上发白；邻近色在色相上左右散开，让"主色 50% + 其余"看起来有层次而不是一片同色。</p>
 *
 * @param {string} accent 主题主色（HEX）
 * @param {{dark?:boolean,fallback?:string}} [options] `dark` 决定明度夹取区间；`fallback` 用于非法主色
 * @returns {{brush:string,neighbors:string[]}} 主色与 5 个邻近色
 */
export function buildAccentPalette(accent, options = {}) {
  const dark = !!options.dark
  const base = hexToHsl(accent) || hexToHsl(options.fallback || FALLBACK_ACCENT)
  const minL = dark ? 58 : 42
  const maxL = dark ? 72 : 58
  const brush = hslToCss(base.h, clamp(base.s, 45, 88), clamp(base.l, minL, maxL))
  const neighbors = NEIGHBOR_HUE_SHIFT.map((shift, i) => hslToCss(
    (base.h + shift + 360) % 360,
    clamp(base.s + NEIGHBOR_SAT_SHIFT[i], 38, 92),
    clamp(base.l + NEIGHBOR_LIGHT_SHIFT[i], minL - 4, maxL + 4)
  ))
  return { brush, neighbors }
}

/**
 * 「同一色系」的渐变调色板：围绕主色左右各铺一小段色相（默认 ±24°），
 * 只改明度/饱和度做区分，出来是 8 种"看着都像蓝"的颜色。
 *
 * <p>用途：像素进度条这类大面积填充——全用主色会单调，掺进原调色板的邻近色
 * （±58° 已经跑到青、紫去了）又会"花"，所以单独做一组同色系色阶随机散布。</p>
 *
 * @param {string} accent 主题主色（HEX）
 * @param {{dark?:boolean,fallback?:string,count?:number}} [options] `count` 取色数量（7~10）
 * @returns {string[]} 同色系颜色数组（CSS hsl 串）
 */
export function buildAccentShades(accent, options = {}) {
  const dark = !!options.dark
  const base = hexToHsl(accent) || hexToHsl(options.fallback || FALLBACK_ACCENT)
  const count = Math.min(10, Math.max(7, Math.round(options.count) || 8))
  // 同色系不等于"一模一样"：明度区间比主色宽一点就够，太宽会变成电视雪花
  const minL = dark ? 52 : 46
  const maxL = dark ? 74 : 62
  const hues = []
  for (let i = 0; i < count; i++) {
    const t = count === 1 ? 0.5 : i / (count - 1)      // 0..1
    const hueShift = (t - 0.5) * 40                    // 色相 ±20°（同色系）
    // 明度交错（相邻两档一亮一暗），避免整条渐变从暗到亮像"打印色卡"
    const lightShift = (i % 2 === 0 ? 1 : -1) * (2 + (i % 3) * 1.5)
    const satShift = [3, -2, 0, -3, 3, -1, 2, -3, 0, 2][i % 10]
    hues.push(hslToCss(
      (base.h + hueShift + 360) % 360,
      clamp(base.s + satShift, 52, 92),
      clamp(base.l + lightShift, minL, maxL)
    ))
  }
  return hues
}

/**
 * 解析爆点锚点：元素取其外接矩形中心，`{x,y}` 直接使用，兜底为视口中心。
 *
 * @param {Element|{x:number,y:number}|null} target 锚点
 * @returns {{x:number,y:number}} 屏幕坐标
 */
function resolveAnchor(target) {
  if (target instanceof Element) {
    const rect = target.getBoundingClientRect()
    return { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 }
  }
  if (target && Number.isFinite(target.x) && Number.isFinite(target.y)) {
    return { x: target.x, y: target.y }
  }
  return { x: window.innerWidth / 2, y: window.innerHeight / 2 }
}

/**
 * 创建网格方块渲染引擎。
 *
 * @param {HTMLElement} hostEl 方块宿主（`position: relative/absolute` 且 `inset: 0`，
 *        引擎只往里 append/remove 子节点，不碰宿主自身的定位与层级）
 * @param {object} [options] 选项
 * @param {'background'|'overlay'} [options.mode] 背景位（散落 + 拖动绘制）/ 爆点位（只响应 burstAt）
 * @param {() => {brush:string,neighbors:string[]}} [options.palette] 惰性取色板：**每生成一粒都重新取**，
 *        因此主题/换肤/明暗切换无需通知引擎，下一粒自然用新色（已存在的方块靠生命周期代谢）
 * @param {number} [options.seed] 启动时先撒多少粒（入口页 36，其余 0）
 * @param {(el:HTMLElement) => void} [options.onSpawn] 每生成一粒方块的钩子（调试/统计用）
 * @returns {object} 引擎句柄
 */
export function createGridTileFx(hostEl, options = {}) {
  if (!hostEl) throw new Error('createGridTileFx: hostEl 不能为空')

  const mode = options.mode === 'overlay' ? 'overlay' : 'background'
  const seedCount = Math.max(0, Math.floor(Number(options.seed) || 0))
  let paletteOf = typeof options.palette === 'function' ? options.palette : () => options.palette

  const reducedQuery = window.matchMedia(REDUCED_MOTION)
  const coarseQuery = window.matchMedia(COARSE_POINTER)

  let started = false
  let destroyed = false
  /** 显式暂停（API）；与「页面隐藏」分开记，两者都要恢复才继续散落 */
  let paused = false
  let hidden = document.hidden
  let rafId = 0
  let lastT = 0
  let spawnAcc = 0
  let lastCell = null

  /** 雨滴累加器（滴/秒 → 每帧可能不足一滴，攒够才落） */
  let rainAcc = 0
  /** 在飞雨滴：`{ cx, cy, t0, next, color }`，next = 下一圈要发射的序号 */
  const drops = []
  /** 涌浪相位起点（0 = 下一帧重新起一个周期） */
  let surgeT0 = 0
  let surgeAcc = 0
  /** 涟漪环形格子缓存：形状与间距固化，按圈号缓存一次即可 */
  const ringCache = new Map()

  /** 当前是否该产生方块：未销毁、未暂停、页面可见、未要求减少动态效果 */
  function isLive() {
    return started && !destroyed && !paused && !hidden && !reducedQuery.matches
  }

  /** 取一粒方块的 CSS 颜色：`colorBias` 概率给主色，其余从邻近色里随机 */
  function pickColor() {
    const palette = paletteOf ? paletteOf() : null
    if (!palette) return hslToCss(219, 76, 58)
    const neighbors = Array.isArray(palette.neighbors) ? palette.neighbors : []
    if (!neighbors.length) return palette.brush
    return Math.random() < GRID_FX_CONST.colorBias
      ? palette.brush
      : neighbors[(Math.random() * neighbors.length) | 0]
  }

  /**
   * 在指定格子生成一粒方块。
   *
   * <p>生命周期由 CSS 动画负责：`animationend` 一到就自删；同屏超过 `maxTiles` 时
   * 移除最早的一粒。三种形态共用同一套节点与关键帧族，只有动画名与时长不同：</p>
   * <ul>
   *   <li>普通散落（不传 opts）：`gtb-tile-life`，600ms ±15%；</li>
   *   <li>`kind:'ripple'` 涟漪波前：`gtb-tile-rip`，单圈 600ms，峰值/膨胀由 CSS 变量注入；</li>
   *   <li>`kind:'wave'` 涌浪光点：`gtb-tile-wave`，1100ms，只呼吸不缩放。</li>
   * </ul>
   *
   * @param {number} cx 列
   * @param {number} cy 行
   * @param {{kind?:'ripple'|'wave', peak?:number, color?:string}} [opts]
   */
  function makeTile(cx, cy, opts) {
    if (cx < 0 || cy < 0) return
    if (hostEl.childElementCount >= GRID_FX_CONST.maxTiles) {
      hostEl.firstElementChild?.remove()
    }
    const kind = opts && opts.kind
    const el = document.createElement('div')
    el.className = kind === 'ripple'
      ? 'gtb-tile is-rip'
      : (kind === 'wave' ? 'gtb-tile is-wave' : 'gtb-tile')
    el.style.left = `${cx * GRID_FX_CONST.cell}px`
    el.style.top = `${cy * GRID_FX_CONST.cell}px`
    el.style.backgroundColor = (opts && opts.color) || pickColor()

    if (kind === 'ripple') {
      el.style.setProperty('--peak', String(opts.peak == null ? RIPPLE_CONST.peak : opts.peak))
      el.style.setProperty('--bloom', String(RIPPLE_CONST.bloom))
      el.style.animationDuration = `${RIPPLE_CONST.life}ms`
    } else if (kind === 'wave') {
      el.style.setProperty('--peak', String(opts.peak == null ? SURGE_CONST.peak : opts.peak))
      el.style.animationDuration = `${SURGE_CONST.life}ms`
    } else {
      const jitterSpan = GRID_FX_CONST.life * GRID_FX_CONST.jitter
      const duration = GRID_FX_CONST.life - jitterSpan + Math.random() * jitterSpan * 2
      el.style.animationDuration = `${Math.round(duration)}ms`
    }

    el.addEventListener('animationend', () => el.remove(), { once: true })
    hostEl.appendChild(el)
    options.onSpawn?.(el)
  }

  /** 绘制单个格子 */
  function paintCell(cx, cy) {
    makeTile(cx, cy)
  }

  /** Bresenham 补格：快速移动时把两个采样点之间的格子补齐，轨迹不断裂 */
  function paintLine(x0, y0, x1, y1) {
    const dx = Math.abs(x1 - x0)
    const dy = -Math.abs(y1 - y0)
    const sx = x0 < x1 ? 1 : -1
    const sy = y0 < y1 ? 1 : -1
    let err = dx + dy
    let x = x0
    let y = y0
    let guard = 0
    while (guard++ < 500) {
      paintCell(x, y)
      if (x === x1 && y === y1) break
      const e2 = 2 * err
      if (e2 >= dy) { err += dy; x += sx }
      if (e2 <= dx) { err += dx; y += sy }
    }
  }

  /** 指针移动绘制（背景位专属）：量化到格子 → 同格节流 → 补线 */
  function onPointerMove(e) {
    if (!isLive() || mode !== 'background') return
    // 触屏的 pointermove 是「滑动」语义，跟着画会与滚动/长按打架
    if (e.pointerType === 'touch') return
    const target = e.target
    if (target instanceof Element && target.closest(GRID_FX_IGNORE)) {
      lastCell = null
      return
    }
    const cx = Math.floor(e.clientX / GRID_FX_CONST.cell)
    const cy = Math.floor(e.clientY / GRID_FX_CONST.cell)
    if (lastCell && lastCell.x === cx && lastCell.y === cy) return
    if (lastCell) paintLine(lastCell.x, lastCell.y, cx, cy)
    else paintCell(cx, cy)
    lastCell = { x: cx, y: cy }
  }

  /** 指针离开文档/窗口失焦：断笔，避免下次移动画出一条跨屏长线 */
  function resetStroke() {
    lastCell = null
  }

  /** 全视口均匀撒 n 粒（散落循环与入口页种子共用） */
  function spread(count) {
    if (count <= 0) return 0
    const cols = Math.max(1, Math.floor(window.innerWidth / GRID_FX_CONST.cell))
    const rows = Math.max(1, Math.floor(window.innerHeight / GRID_FX_CONST.cell))
    for (let i = 0; i < count; i++) {
      paintCell((Math.random() * cols) | 0, (Math.random() * rows) | 0)
    }
    return count
  }

  /* ==================== 雨滴涟漪 ==================== */

  /**
   * 第 d 圈覆盖的格子偏移（数字圆：cell 中心到圆心的距离四舍五入等于半径）。
   *
   * <p>为什么不用「距离落在 r±0.5」：格子中心是离散点阵，那样取点会断成散点；
   * `round(hypot) === r` 是标准的数字圆，闭合且 8 连通，看起来才是一条水波。</p>
   *
   * @param {number} d 圈号（0 = 落点中心格）
   * @returns {Array<{dx:number,dy:number}>}
   */
  function ringCells(d) {
    const cached = ringCache.get(d)
    if (cached) return cached
    const r = d * RIPPLE_CONST.spacing
    const out = []
    if (d === 0) {
      out.push({ dx: 0, dy: 0 })
    } else {
      for (let dx = -r; dx <= r; dx++) {
        for (let dy = -r; dy <= r; dy++) {
          if (Math.round(Math.hypot(dx, dy)) === r) out.push({ dx, dy })
        }
      }
    }
    // 按极角排序：density 抽稀时才是「沿圆周均匀留点」，否则按行优先切会切出半边空
    out.sort((a, b) => Math.atan2(a.dy, a.dx) - Math.atan2(b.dy, b.dx))
    ringCache.set(d, out)
    return out
  }

  /** 落一滴：整滴先定一个颜色，几圈共用（否则相邻两圈会撞成"彩环"） */
  function addDrop(t) {
    const cols = Math.max(1, Math.floor(window.innerWidth / GRID_FX_CONST.cell))
    const rows = Math.max(1, Math.floor(window.innerHeight / GRID_FX_CONST.cell))
    drops.push({
      cx: (Math.random() * cols) | 0,
      cy: (Math.random() * rows) | 0,
      t0: t,
      next: 0,
      color: pickColor()
    })
  }

  /** 点亮第 d 圈：外圈按 rim 变淡；density 抽稀时沿圆周均匀取点 */
  function spawnRing(drop, d) {
    const cells = ringCells(d)
    const denom = Math.max(1, RIPPLE_CONST.rings - 1)
    const peak = Math.max(0.08, RIPPLE_CONST.peak * (1 - RIPPLE_CONST.rim * (d / denom)))
    const step = Math.max(1, Math.round(RIPPLE_CONST.density))
    for (let i = 0; i < cells.length; i++) {
      if (step > 1 && i % step !== 0) continue
      makeTile(drop.cx + cells[i].dx, drop.cy + cells[i].dy, {
        kind: 'ripple',
        peak,
        color: drop.color
      })
    }
  }

  /** 每帧推进在飞雨滴：到点发射下一圈，落满圈数即出队 */
  function pumpDrops(t) {
    for (let i = drops.length - 1; i >= 0; i--) {
      const drop = drops[i]
      while (drop.next < RIPPLE_CONST.rings && (t - drop.t0) >= drop.next * RIPPLE_CONST.stagger) {
        spawnRing(drop, drop.next)
        drop.next++
      }
      if (drop.next >= RIPPLE_CONST.rings) drops.splice(i, 1)
    }
  }

  /* ==================== 水面涌浪 ==================== */

  /**
   * 涌浪：一条斜向波峰按周期扫过视口，沿线上零星点亮极淡的方块。
   *
   * <p>位置由「法线方向的行程 d」决定：d 从屏外扫到屏外，线上的点用
   * `q = d·n + s·t` 采样（n 为法线、t 为切向），落在视口外的样本直接丢弃——
   * 这样波峰在画面里始终是一条完整的斜线，而不是"按屏幕坐标碰运气"。</p>
   *
   * @param {number} t rAF 时间戳
   * @param {number} dt 本帧时间步（已夹取）
   */
  function spawnWave(t, dt) {
    if (!surgeT0) surgeT0 = t

    const w = window.innerWidth
    const h = window.innerHeight
    const period = SURGE_CONST.period
    const phase = (((t - surgeT0) % period) + period) % period / period

    const rad = SURGE_CONST.angle * Math.PI / 180
    const nx = Math.cos(rad)
    const ny = Math.sin(rad)
    const extent = Math.abs(w * nx) + Math.abs(h * ny)
    const d = -SURGE_CONST.width / 2 + phase * (extent + SURGE_CONST.width)

    surgeAcc += SURGE_CONST.density * dt
    let due = surgeAcc | 0
    if (due <= 0) return
    surgeAcc -= due
    due = Math.min(due, 12)

    const tx = -ny
    const ty = nx
    const span = Math.hypot(w, h)
    let guard = 0
    while (due > 0 && guard++ < 80) {
      const s = (Math.random() * 2 - 1) * span
      const off = (Math.random() - 0.5) * SURGE_CONST.width
      const x = d * nx + s * tx + off * nx
      const y = d * ny + s * ty + off * ny
      if (x < 0 || y < 0 || x >= w || y >= h) continue
      makeTile(Math.floor(x / GRID_FX_CONST.cell), Math.floor(y / GRID_FX_CONST.cell), {
        kind: 'wave',
        // 每粒亮度再抖一点，避免整条线整整齐齐像扫描条
        peak: SURGE_CONST.peak * (0.55 + Math.random() * 0.45),
        color: pickColor()
      })
      due--
    }
  }

  /** 主循环：散落 + 雨滴 + 涌浪共用一个 rAF（只有背景位会跑进来） */
  function tick(t) {
    if (mode !== 'background' || !isLive()) {
      rafId = 0
      return
    }
    rafId = requestAnimationFrame(tick)
    const dt = Math.min((t - (lastT || t)) / 1000, GRID_FX_CONST.dtClamp)
    lastT = t
    const coarse = coarseQuery.matches

    // ① 散落底座
    const rate = coarse ? GRID_FX_CONST.spawnRate / 2 : GRID_FX_CONST.spawnRate
    spawnAcc += rate * dt
    const due = spawnAcc | 0
    if (due > 0) {
      spawnAcc -= due
      spread(Math.min(due, GRID_FX_CONST.maxPerFrame))
    }

    // ② 雨滴：按密度累加，攒够一滴就落
    rainAcc += (coarse ? RIPPLE_CONST.rate / 2 : RIPPLE_CONST.rate) * dt
    while (rainAcc >= 1) {
      rainAcc -= 1
      addDrop(t)
    }

    // ③ 推进在飞雨滴的圈
    if (drops.length) pumpDrops(t)

    // ④ 涌浪
    spawnWave(t, dt)
  }

  function startLoop() {
    if (rafId || !isLive()) return
    lastT = 0
    rafId = requestAnimationFrame(tick)
  }

  function stopLoop() {
    if (rafId) cancelAnimationFrame(rafId)
    rafId = 0
    spawnAcc = 0
    rainAcc = 0
    surgeAcc = 0
    surgeT0 = 0
    lastT = 0
  }

  /** 清空现有方块（切到「减少动态效果」时不留残影） */
  function clear() {
    hostEl.textContent = ''
    lastCell = null
    rainAcc = 0
    drops.length = 0
    surgeT0 = 0
    surgeAcc = 0
  }

  /** 生命周期状态变化后统一收敛：该跑就起循环，不该跑就停循环 */
  function sync() {
    if (!started || destroyed) return
    // 爆点位（overlay）永远不散落：它只在业务调用 burstAt 时冒几粒，没有循环
    if (mode === 'background' && isLive()) startLoop()
    else stopLoop()
    if (reducedQuery.matches) clear()
  }

  function onVisibilityChange() {
    hidden = document.hidden
    sync()
  }

  /** 媒体查询变化（减少动态效果 / 指针粗细）统一收敛 */
  function onMediaChange() {
    sync()
  }

  function onWindowBlur() {
    resetStroke()
  }

  function onPointerLeave() {
    resetStroke()
  }

  function bindGlobal() {
    document.addEventListener('visibilitychange', onVisibilityChange)
    // 只有背景位才跟随指针（爆点位由业务显式调用 burstAt）
    if (mode === 'background') {
      document.addEventListener('pointerleave', onPointerLeave)
      window.addEventListener('blur', onWindowBlur)
      window.addEventListener('pointermove', onPointerMove, { passive: true })
    }
    reducedQuery.addEventListener?.('change', onMediaChange)
    coarseQuery.addEventListener?.('change', onMediaChange)
  }

  function unbindGlobal() {
    document.removeEventListener('visibilitychange', onVisibilityChange)
    if (mode === 'background') {
      document.removeEventListener('pointerleave', onPointerLeave)
      window.removeEventListener('blur', onWindowBlur)
      window.removeEventListener('pointermove', onPointerMove)
    }
    reducedQuery.removeEventListener?.('change', onMediaChange)
    coarseQuery.removeEventListener?.('change', onMediaChange)
  }

  /**
   * 在锚点周边（120×60）随机撒 n 粒，落点用视口边界钳制，不会撒到屏幕外。
   *
   * @param {number} count 粒数
   * @param {{x:number,y:number}} anchor 中心点
   */
  function burst(count, anchor) {
    if (destroyed || reducedQuery.matches) return 0
    const n = Math.max(0, Math.floor(Number(count) || 0))
    const maxX = Math.max(0, window.innerWidth - GRID_FX_CONST.cell)
    const maxY = Math.max(0, window.innerHeight - GRID_FX_CONST.cell)
    for (let i = 0; i < n; i++) {
      const x = clamp(anchor.x + (Math.random() - 0.5) * GRID_FX_CONST.burstWidth, 0, maxX)
      const y = clamp(anchor.y + (Math.random() - 0.5) * GRID_FX_CONST.burstHeight, 0, maxY)
      paintCell(Math.floor(x / GRID_FX_CONST.cell), Math.floor(y / GRID_FX_CONST.cell))
    }
    return n
  }

  const handle = {
    /** 启动：绑定监听、可选先撒 seed 粒；`prefers-reduced-motion` 下只绑监听不产生方块 */
    start() {
      if (started || destroyed) return handle
      started = true
      hidden = document.hidden
      bindGlobal()
      sync()
      if (mode === 'background' && seedCount > 0 && isLive()) spread(seedCount)
      return handle
    },

    /** 暂停散落与绘制（方块继续自然代谢，不闪断） */
    pause() {
      paused = true
      sync()
      return handle
    },

    /** 恢复 */
    resume() {
      paused = false
      sync()
      return handle
    },

    /** 立刻在全视口撒 n 粒（入口页 36 粒） */
    seed(count) {
      if (!started || destroyed || reducedQuery.matches) return 0
      return spread(Math.max(0, Math.floor(Number(count) || 0)))
    },

    /**
     * 爆点：让目标那一小片同时亮一下（生成/初始化阶段完成时用）。
     *
     * @param {Element|{x:number,y:number}} target 元素（取矩形中心）或坐标
     * @param {number} [count] 粒数
     * @returns {number} 实际生成数量
     */
    burstAt(target, count = 12) {
      if (!started || destroyed) return 0
      return burst(count, resolveAnchor(target))
    },

    /** 替换取色板（传函数则每粒重新取，传对象则固定） */
    setPalette(next) {
      paletteOf = typeof next === 'function' ? next : () => next
      return handle
    },

    /** 清空方块（保留监听与循环） */
    clear,

    /** 卸载：停循环、解绑、清空 DOM；之后句柄失效 */
    destroy() {
      if (destroyed) return
      destroyed = true
      stopLoop()
      unbindGlobal()
      hostEl.textContent = ''
      lastCell = null
      drops.length = 0
    }
  }

  return handle
}
