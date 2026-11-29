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

// 角色点绘制（屏幕空间，恒定像素大小）。
//
// 为什么画在**屏幕空间**而不是地图空间：角色点是一个 UI 记号，不占地。若画在地图空间，
// 缩小时它会缩成一粒沙、放大时变成一张圆桌——两种都不对。屏幕空间 + 每帧按相机重投影，
// 才能做到「点永远是 4 像素、位置永远对」。
//
// ⚠ 本文件只负责"把已有米坐标画成点"。米坐标从哪来（日程段 / 日程插值 / 旧坐标仿射）
//   由调用方决定，与绘制无关。

/** 点半径（屏幕像素）。 */
const DOT_R = 4.2

/** 选中点半径。 */
const SEL_R = 6.4

/** 人群点色 / 特殊角色点色。 */
const CROWD = 0x6f8fd0
const SPECIAL = 0xe8b34a

/**
 * 活动色：一眼看出「这个人在干什么」。
 *
 * <p>为什么值得按活动上色：一张镇上标着 36 个人点、全都一个颜色，看起来像撒了一把芝麻；
 * 分成「在睡（灰）/ 干活（琥珀）/ 吃饭（暖橙）/ 跑腿（蓝）/ 闲聊（绿）」之后，
 * 扫一眼就知道此刻镇子在什么节律上——白天田里一片琥珀、中午各家转暖橙、傍晚广场转绿。</p>
 */
const ACTIVITY_COLOR = {
  sleep: 0x6a7896,
  chores: 0x9a8fc0,
  work: 0xe0a94f,
  meal: 0xd07a5a,
  errand: 0x7fb2e8,
  chat: 0x8fd0a8,
  return: 0xa8b6cc
}

/**
 * 图例用的活动表（颜色与 {@link ACTIVITY_COLOR} 同源，前端只维护一份）。
 *
 * @type {{key:string,label:string,color:string}[]}
 */
export const ACTIVITY_LEGEND = [
  { key: 'work', label: '干活', color: '#e0a94f' },
  { key: 'meal', label: '吃饭', color: '#d07a5a' },
  { key: 'errand', label: '跑腿', color: '#7fb2e8' },
  { key: 'chat', label: '闲聊', color: '#8fd0a8' },
  { key: 'chores', label: '家务', color: '#9a8fc0' },
  { key: 'sleep', label: '睡觉（屋里）', color: '#6a7896' }
]

/**
 * 重画角色层。
 *
 * @param {import('pixi.js').Graphics} g 目标（必须是未缩放的屏幕空间容器）
 * @param {object[]} items 角色表 [{ key, x, z, special, selected, indoor, activity }]
 * @param {{scale:number, tx:number, ty:number, width:number, height:number, night?:number}} view 相机
 */
export function drawCharacters(g, items, view) {
  g.clear()
  if (!Array.isArray(items) || items.length === 0) return
  const { scale, tx, ty, width, height } = view
  // 夜里点稍微压一点亮度：不是关掉，而是让它退到夜色后面
  const nightAlpha = 1 - Math.max(0, Math.min(1, Number(view.night) || 0)) * 0.18
  const pad = 12
  for (const c of items) {
    const sx = Number(c.x) * scale + tx
    const sy = Number(c.z) * scale + ty
    if (!Number.isFinite(sx) || !Number.isFinite(sy)) continue
    if (sx < -pad || sy < -pad || sx > width + pad || sy > height + pad) continue
    const r = c.selected ? SEL_R : DOT_R
    const color = c.special ? SPECIAL : (ACTIVITY_COLOR[c.activity] || CROWD)
    // 在屋里的人画成「空心环」：他确实在那儿，但你在图上看到的是那栋房子，不是他站在门口
    const indoor = !!c.indoor && !c.selected
    if (indoor) {
      g.circle(sx, sy, r * 0.72)
      g.fill({ color, alpha: 0.22 * nightAlpha })
      g.circle(sx, sy, r * 0.72)
      g.stroke({ width: 1.2, color, alpha: 0.85 * nightAlpha })
      continue
    }
    g.circle(sx, sy, r)
    g.fill({ color, alpha: nightAlpha })
    g.circle(sx, sy, r)
    g.stroke({
      width: c.selected ? 2 : 1.4,
      color: c.selected ? 0xffe6a8 : 0xffffff,
      alpha: (c.selected ? 1 : 0.85) * nightAlpha
    })
    // 朝向箭头（只在近景画）：让「他在往哪走」看得见。
    // 朝向约定与后端一致：0=北（-Z），顺时针递增 → 屏幕向量 (sin, -cos)。
    const hd = Number(c.heading)
    if (Number.isFinite(hd) && scale >= 1.2) {
      const rad = (hd * Math.PI) / 180
      const dx = Math.sin(rad)
      const dz = -Math.cos(rad)
      g.moveTo(sx + dx * (r + 1.0), sy + dz * (r + 1.0))
      g.lineTo(sx + dx * (r + 5.5), sy + dz * (r + 5.5))
      g.stroke({ width: 1.5, color: 0xffe6a8, alpha: 0.85 * nightAlpha })
    }
  }
}

/** 「你」的标记半径（屏幕像素）：比角色点略大，但仍在同一量级。 */
const PLAYER_R = 5.4

/** 「你」的标记色（与活动色板不重叠：那些颜色已被 NPC 全部占用）。 */
const PLAYER_COLOR = 0x2f6bff

/**
 * 画「你」的标记。
 *
 * <p>为什么与角色点分开画：他是一个<b>不同种类</b>的记号，不是人群里的又一个点。颜色、外圈、
 * 十字准心都要与 NPC 区分开，否则用户在一堆按活动上色的小点里找不到自己；把这些差异塞进
 * {@link drawCharacters} 的循环，只会让那段本来就按活动分色的代码多一层判断。</p>
 *
 * <p>为什么不随缩放变小：与角色点同理——标记是 UI 记号，不是地图上的物体。</p>
 *
 * @param {import('pixi.js').Graphics} g 目标（未缩放的屏幕空间容器）
 * @param {{x:number, z:number, name?:string}|null} player 玩家位置（null=不在场，不画）
 * @param {{scale:number, tx:number, ty:number, width:number, height:number, night?:number}} view 相机
 */
export function drawPlayer(g, player, view) {
  if (!player) return
  const x = Number(player.x)
  const z = Number(player.z)
  if (!Number.isFinite(x) || !Number.isFinite(z)) return
  const { scale, tx, ty, width, height } = view
  const sx = x * scale + tx
  const sy = z * scale + ty
  if (sx < -20 || sy < -20 || sx > width + 20 || sy > height + 20) return
  const nightAlpha = 1 - Math.max(0, Math.min(1, Number(view.night) || 0)) * 0.15
  // 外圈先画：一圈白边让它在任何底色上都能被一眼认出（包括夜里的深蓝）
  g.circle(sx, sy, PLAYER_R + 2.4)
  g.fill({ color: 0xffffff, alpha: 0.9 * nightAlpha })
  g.circle(sx, sy, PLAYER_R)
  g.fill({ color: PLAYER_COLOR, alpha: nightAlpha })
  // 十字准心：缩到看不清细节时，它仍能让这个点区别于周围的 NPC
  g.moveTo(sx - PLAYER_R - 3.5, sy)
  g.lineTo(sx - PLAYER_R - 0.6, sy)
  g.moveTo(sx + PLAYER_R + 0.6, sy)
  g.lineTo(sx + PLAYER_R + 3.5, sy)
  g.moveTo(sx, sy - PLAYER_R - 3.5)
  g.lineTo(sx, sy - PLAYER_R - 0.6)
  g.moveTo(sx, sy + PLAYER_R + 0.6)
  g.lineTo(sx, sy + PLAYER_R + 3.5)
  g.stroke({ width: 1.4, color: PLAYER_COLOR, alpha: 0.95 * nightAlpha })
}

/** 陪伴影子的标记半径（比「你」略小：她是跟着你的那个人）。 */
const COMPANION_R = 4.2

/** 陪伴影子的标记色（暖粉：与 NPC 的活动色板、玩家的蓝都不重叠）。 */
const COMPANION_COLOR = 0xff7ab8

/**
 * 画跟着你的陪伴影子。
 *
 * <p>为什么画成「空心环 + 实心小点」而不是再一个蓝点：她与你在图上是<b>主从关系</b>，
 * 两个一样的记号会让人分不清谁是谁；环是小一号的体型，「跟在你旁边」这件事也就一眼看得出来。</p>
 *
 * <p>为什么落点要错开一点：她就站在你所在的地点中心，两个记号若完全同心，后画的那个会把
 * 先画的盖住——图上就永远只剩一个人。</p>
 *
 * @param {import('pixi.js').Graphics} g 目标（未缩放的屏幕空间容器）
 * @param {Array<{x:number, z:number, name?:string}>} companions 影子位置（空数组=没人在跟）
 * @param {{scale:number, tx:number, ty:number, width:number, height:number, night?:number}} view 相机
 */
export function drawCompanions(g, companions, view) {
  if (!Array.isArray(companions) || !companions.length) return
  const { scale, tx, ty, width, height } = view
  const nightAlpha = 1 - Math.max(0, Math.min(1, Number(view.night) || 0)) * 0.15
  companions.forEach((c, i) => {
    const x = Number(c?.x)
    const z = Number(c?.z)
    if (!Number.isFinite(x) || !Number.isFinite(z)) return
    // 多个影子在同一地点时横向排开（同一地点的人本来就都站在这里）
    const sx = x * scale + tx + (i * 11)
    const sy = z * scale + ty - 9
    if (sx < -20 || sy < -20 || sx > width + 20 || sy > height + 20) return
    g.circle(sx, sy, COMPANION_R + 2.0)
    g.fill({ color: 0xffffff, alpha: 0.85 * nightAlpha })
    g.circle(sx, sy, COMPANION_R)
    g.fill({ color: COMPANION_COLOR, alpha: 0.32 * nightAlpha })
    g.circle(sx, sy, COMPANION_R)
    g.stroke({ width: 1.3, color: COMPANION_COLOR, alpha: 0.95 * nightAlpha })
  })
}
