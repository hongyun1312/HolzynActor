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

// Pixi 渲染器生命周期（R6-A4 从 WorldMapPixi.vue 拆出）。
//
// 边界：本文件只回答两件事——「谁创建 Pixi」「谁销毁 Pixi」，以及组件层需要的
// 命令式操作入口。**不持有 Vue 响应式状态**：状态全部留在组件/composable，
// 这里只接收普通回调。真正的舞台实现仍是 ../map/mapStage.js，本类只做薄适配
// （每个方法一行转发），不复制任何渲染逻辑，避免出现第二套地图渲染能力。

import { MapStage } from '../../map/mapStage'

/**
 * 地图渲染器：一个挂载点对应一个 MapStage，一次 mount 对应一次 destroy。
 */
export class WorldMapRenderer {
  /**
   * @param {HTMLElement} host 画布宿主（尺寸由它决定）
   * @param {{onPick?:Function,onView?:Function,onClock?:Function,onEditChange?:Function}} handlers 舞台回调
   */
  constructor(host, handlers = {}) {
    this.host = host
    this.handlers = handlers
    this.stage = null
  }

  /** 舞台是否已装配（init 成功后为 true）。 */
  get mounted() {
    return !!this.stage
  }

  /** 聚落包围盒（米）；没有数据时为 null。 */
  get bounds() {
    return this.stage?.bounds || null
  }

  /** 当前角色点（判断「走日程」还是「退回仿射投影」用）。 */
  get characters() {
    return this.stage?.characters || []
  }

  /**
   * 创建并初始化 Pixi 应用。
   *
   * <p>先挂 stage 再 init：init 抛错时，组件卸载路径仍然能走到 destroy（与拆分前一致）。</p>
   */
  async mount() {
    const stage = new MapStage(this.host, this.handlers)
    this.stage = stage
    await stage.init()
  }

  /** 销毁 Pixi 应用（只由创建方调用；重复调用安全）。 */
  destroy() {
    this.stage?.destroy()
    this.stage = null
  }

  /** 装入渲染包（道路 / 要素 / 底图 LOD / 角色日程）。 */
  setBundle(bundle) {
    this.stage?.setBundle(bundle)
  }

  /** 地形底图（URL 带版本号）；返回 Promise 供调用方 await。 */
  setTerrain(url) {
    return this.stage?.setTerrain(url)
  }

  /** 调试：按等级过滤道路（只改画布，不动数据）。 */
  setRoadGrades(grades) {
    this.stage?.setRoadGrades(grades)
  }

  /** 图层开关（画布内图层，不影响左侧角色面板）。 */
  setLayers(show) {
    this.stage?.setLayers(show)
  }

  /** 夜色强度 0~1。 */
  setNight(night) {
    this.stage?.setNight(night)
  }

  /** 对准聚落。 */
  fitToSettlement() {
    this.stage?.fitToSettlement()
  }

  /** 复位到全图。 */
  fitToMap() {
    this.stage?.fitToMap()
  }

  /** 以视口中心为锚点缩放（工具条那一列按钮用）。 */
  zoom(factor) {
    const host = this.host
    this.stage?.zoomAt(factor, {
      x: (host?.clientWidth || 1) / 2,
      y: (host?.clientHeight || 1) / 2
    })
  }

  /** 角色快照（服务端权威坐标 + 在途轨迹）。 */
  applyActorSnapshot(payload) {
    this.stage?.applyActorSnapshot(payload)
  }

  /** 角色点（旧坐标仿射后的结果）。 */
  setCharacters(items) {
    this.stage?.setCharacters(items)
  }

  /** 高亮某个要素（null 清空）。 */
  setHighlight(code) {
    this.stage?.setHighlight(code)
  }

  /** 选中角色（地图上高亮）。 */
  selectCharacter(ref) {
    this.stage?.selectCharacter(ref)
  }

  /** 布局编辑开关。 */
  setEditMode(on) {
    this.stage?.setEditMode(on)
  }

  /** 旋转选中建筑（度）。 */
  rotateSelected(deg) {
    this.stage?.rotateSelected(deg)
  }

  /** 选中建筑放回原位。 */
  resetSelected() {
    this.stage?.resetSelected()
  }

  /** 当前草稿改动（保存时整批提交）。 */
  draftEdits() {
    return this.stage?.draftEdits() || []
  }
}

/**
 * 把旧坐标域的角色位置仿射到新图的聚落包围盒上（纯函数，无副作用）。
 *
 * <p>为什么要做这一步：M7 之前，角色位置的权威数据仍是旧图的场景格坐标
 * （500×500，0.2m/格，中心化）。直接画到米制新图上会全部堆在原点附近。
 * 这里用一次**保持相对布局**的仿射（旧包围盒 → 新聚落包围盒）：村落内部谁在东边、
 * 谁靠码头，相对关系不变，只是尺度换成了新岛。这不是最终态——M7 会把住所锚点挂到
 * 新图要素上（`feature_id`），届时删掉本函数。</p>
 *
 * @param {Array} npcs 角色表（旧坐标域，posX/posZ）
 * @param {{minX:number,minZ:number,maxX:number,maxZ:number}|null} box 新聚落包围盒（米）
 * @param {string} selectedRef 当前选中角色 ref（地图上高亮）
 * @returns {Array} 舞台可直接消费的角色点
 */
export function projectNpcCharacters(npcs, box, selectedRef) {
  const list = (npcs || []).filter(
    (n) => Number.isFinite(Number(n?.posX)) && Number.isFinite(Number(n?.posZ))
  )
  if (list.length === 0 || !box) return []
  let minX = Infinity
  let minZ = Infinity
  let maxX = -Infinity
  let maxZ = -Infinity
  for (const n of list) {
    const x = Number(n.posX)
    const z = Number(n.posZ)
    if (x < minX) minX = x
    if (z < minZ) minZ = z
    if (x > maxX) maxX = x
    if (z > maxZ) maxZ = z
  }
  const w = Math.max(8, maxX - minX)
  const h = Math.max(8, maxZ - minZ)
  const bw = Math.max(40, box.maxX - box.minX)
  const bh = Math.max(40, box.maxZ - box.minZ)
  const kx = bw / w
  const kz = bh / h
  return list.map((n) => ({
    key: n.ref || n.npcRef || n.name,
    x: box.minX + (Number(n.posX) - minX) * kx,
    z: box.minZ + (Number(n.posZ) - minZ) * kz,
    special: !!n.special,
    selected: (n.ref || n.npcRef) === selectedRef
  }))
}
