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

// 地图数据与副作用层（R6-A4 从 WorldMapPixi.vue 拆出）。
//
// 这里只放「状态 + 拉数据 + SSE + 轮询 + 布局保存」，一行渲染代码都没有：
// 渲染器实例由组件创建后以 getter 传进来（`renderer`），本模块从不 new / destroy 它，
// 所以生命周期归属仍然唯一——组件装配，组件销毁。
//
// 为什么拆成 composable 而不是塞进子组件：数据（overview/bundle/进度）同时喂给顶栏、
// 工具条、图例、选中卡四处 UI，挂在任何单个子组件里都会让其余三处反过来依赖它。

import { computed, reactive, ref } from 'vue'
import {
  fetchLayoutOverrides,
  fetchMapActors,
  fetchMapBundle,
  fetchMapOverview,
  generateWorldMap,
  mapStreamUrl,
  saveLayoutEdits
} from '@/shared/api/worldMapPipeline'
import { getPlayer } from '@/shared/api/player'
import { listCompanionsInWorld } from '@/shared/api/companionPresence'

/**
 * @param {object} options 依赖（全部用 getter，避免组件重渲染期间读到闭包里的旧值）
 * @param {() => (number|string)} options.projectId 项目 ID（地图按项目隔离）
 * @param {() => object|null} options.renderer 渲染器实例（组件创建，未挂载时为 null）
 * @param {() => number[]} options.roadGrades 调试用道路等级过滤（换 bundle 后要重套）
 * @param {() => void} options.projectNpcs 旧坐标仿射投影（舞台没有日程时的兜底）
 * @param {(overview: object) => void} options.onReady 渲染包装好后通知父组件
 * @returns {object} 状态 ref / 动作函数
 */
export function useWorldMapPipeline(options) {
  const { projectId, renderer, roadGrades, projectNpcs, onReady } = options

  const loading = ref(true)
  const starting = ref(false)
  const busy = ref(false)
  const stageIndex = ref(0)
  const stageName = ref('')
  const percent = ref(0)
  const logs = ref([])
  const error = ref('')
  const ambientText = ref('')
  const state = reactive({ overview: null, bundle: null })
  // ---- 布局编辑（拖拽/旋转草稿）----
  const editState = reactive({ on: false, drafts: [], selected: null })
  const editBusy = ref(false)
  const editMsg = ref('')
  const editErrors = ref([])
  const layoutRevision = ref(0)
  let source = null
  let actorTimer = null
  let disposed = false

  const overview = computed(() => state.overview)
  const bundle = computed(() => state.bundle)
  const stats = computed(() => state.overview?.stats || {})

  /** 玩家化身的在场快照（{@code {present, avatar}}；未拉到时为 null）。 */
  const player = ref(null)

  /** 跟着你的陪伴影子（含位置；空数组=没人在跟）。 */
  const companions = ref([])

  /** 环境一行文案：季节·天气·潮汐·气温。 */
  function ambientLabel(a) {
    if (!a) return ''
    const bits = []
    if (a.seasonName) bits.push(a.seasonName)
    if (a.weatherName) bits.push(a.weatherName)
    if (a.tideName) bits.push(`潮·${a.tideName}`)
    if (Number.isFinite(Number(a.temperatureC))) bits.push(`${Math.round(Number(a.temperatureC))}℃`)
    return bits.join(' · ')
  }

  // ==================== 数据 ====================

  /** 拉概览 + 渲染包（有图才拉包）。 */
  async function load() {
    loading.value = true
    error.value = ''
    try {
      const ov = await fetchMapOverview(projectId())
      state.overview = ov || null
      if (ov && ov.status === 'running') {
        busy.value = true
        openStream()
      }
      if (ov && ov.status === 'ready') await loadBundle()
    } catch (e) {
      error.value = e?.message || '地图数据加载失败'
    } finally {
      loading.value = false
    }
  }

  /** 拉渲染包并装进舞台。 */
  async function loadBundle() {
    const data = await fetchMapBundle(projectId())
    state.bundle = data || null
    const stage = renderer()
    if (!stage || !data) return
    stage.setBundle(data)
    await stage.setTerrain(data.overview?.terrainUrl || state.overview?.terrainUrl)
    // 调试筛选项要跨「换种子重生成」保留：新 bundle 进来后重新套一次等级过滤
    stage.setRoadGrades(roadGrades())
    stage.fitToSettlement()
    // 角色位置由日程（bundle.characters）决定；没有日程才退回旧的仿射投影。
    if (!(data.characters || []).length) projectNpcs()
    ambientText.value = ambientLabel(data.ambient)
    // 角色坐标与轨迹来自后端（不再是前端按日程插值出来的）——每 5 秒拉一次薄快照
    startActorPolling()
    // 布局修订号：保存时的乐观锁，也是「我基于哪一版改的」的凭据
    try {
      const ov = await fetchLayoutOverrides(projectId())
      layoutRevision.value = Number(ov?.revision) || 0
    } catch {
      layoutRevision.value = 0
    }
    onReady?.(data.overview || state.overview)
  }

  // ==================== 角色快照 ====================

  /** 拉一次角色快照并交给舞台（失败静默：轮询失败不该弹窗）。 */
  async function pollActors() {
    if (!renderer() || disposed) return
    try {
      const data = await fetchMapActors(projectId())
      if (data) renderer()?.applyActorSnapshot(data)
    } catch {
      // 网络抖动/后端忙：下一次再试
    }
    await pollPlayer()
  }

  /**
   * 拉一次玩家化身并交给舞台。
   *
   * <p>与角色快照同一拍：图上的「你」和身边的 NPC 只有在同一次刷新里对齐，
   * 才不会出现「人已经进屋了、他还在门口」的错位。化身缺失（离线/未进入）时传 null，
   * 舞台会把标记抹掉——没有「离开但仍站在那儿」的中间态。</p>
   */
  async function pollPlayer() {
    if (!renderer() || disposed) return
    try {
      const snapshot = await getPlayer(projectId())
      player.value = snapshot || null
      const avatar = snapshot?.present ? snapshot.avatar : null
      renderer()?.applyPlayer(avatar ? { x: avatar.x, z: avatar.y, name: avatar.name } : null)
    } catch {
      // 化身读不到不影响地图本身：下一次再试
    }
    await pollCompanions()
  }

  /**
   * 拉一次跟着你的影子并交给舞台。
   *
   * <p>为什么与化身分开一次请求：她是否在场由另一个读接口回答（陪伴插件可能没装、可能没启用），
   * 合成一次会让「她读不到」把「你还在不在」也一起搞丢。两个请求各自失败、各自保留上一次的图。</p>
   */
  async function pollCompanions() {
    if (!renderer() || disposed) return
    try {
      const list = await listCompanionsInWorld(projectId())
      companions.value = Array.isArray(list) ? list : []
      renderer()?.applyCompanions(
        companions.value.map((c) => ({ x: c.x, z: c.y, name: c.displayName }))
      )
    } catch {
      // 陪伴插件缺席或世界还没挂载：图上不画影子，不影响其它图层
    }
  }

  /**
   * 立即刷新一次化身与影子（进入/离场/移动/带她进来之后调用）。
   *
   * @returns {Promise<void>} 刷新完成
   */
  async function refreshPlayer() {
    await pollPlayer()
  }

  /** 启动快照轮询（幂等）。 */
  function startActorPolling() {
    if (actorTimer) return
    actorTimer = setInterval(pollActors, 5000)
    pollActors()
  }

  /** 停止轮询（卸载/切项目）。 */
  function stopActorPolling() {
    if (actorTimer) {
      clearInterval(actorTimer)
      actorTimer = null
    }
  }

  // ==================== 布局编辑 ====================

  /** 舞台回吐编辑快照（选中/草稿由舞台判定，这里只镜像）。 */
  function applyEditSnapshot(snap) {
    editState.on = !!snap?.on
    editState.drafts = snap?.drafts || []
    editState.selected = snap?.selected || null
  }

  /** 开/关编辑态（关掉会把草稿还原）。 */
  function toggleEdit() {
    if (!renderer()) return
    if (editState.on) {
      renderer()?.setEditMode(false)
      editMsg.value = ''
      editErrors.value = []
      return
    }
    editMsg.value = ''
    editErrors.value = []
    renderer()?.setEditMode(true)
  }

  /** 旋转选中建筑（度）。 */
  function rotateSel(deg) {
    renderer()?.rotateSelected(deg)
  }

  /** 选中建筑放回原位。 */
  function resetSel() {
    renderer()?.resetSelected()
  }

  /** 放弃全部改动并退出编辑态。 */
  function discardEdits() {
    editMsg.value = ''
    editErrors.value = []
    renderer()?.setEditMode(false)
  }

  /**
   * 保存：整批提交，服务端整批校验。
   *
   * <p>失败时把逐条原因展示出来（而不是一句「保存失败」）——用户要知道是哪一栋、为什么。</p>
   */
  async function saveEdits() {
    if (!renderer()) return
    const edits = renderer()?.draftEdits() || []
    if (!edits.length) {
      editMsg.value = '没有改动'
      return
    }
    editBusy.value = true
    editMsg.value = ''
    editErrors.value = []
    try {
      const res = await saveLayoutEdits(projectId(), {
        baseRevision: layoutRevision.value,
        edits
      })
      if (res && res.ok) {
        editMsg.value = `已保存 ${(res.applied || []).length} 处改动`
        layoutRevision.value = Number(res.revision) || layoutRevision.value
        editState.drafts = []
        editState.selected = null
        renderer()?.setEditMode(false)
        await loadBundle()
      } else {
        editErrors.value = res?.rejected || []
        editMsg.value = res?.error || '保存被拒绝：逐条原因见下'
      }
    } catch (e) {
      editMsg.value = e?.message || '保存失败'
    } finally {
      editBusy.value = false
    }
  }

  // ==================== 生成 ====================

  /** 触发生成（后台任务；种子相同 ⇒ 结果相同）。 */
  async function generate(seed) {
    starting.value = true
    error.value = ''
    try {
      const body = Number.isFinite(Number(seed)) ? { seed: Number(seed) } : {}
      percent.value = 0
      stageIndex.value = 0
      logs.value = []
      busy.value = true
      openStream()
      await generateWorldMap(projectId(), body)
    } catch (e) {
      busy.value = false
      error.value = e?.message || '生成请求失败'
    } finally {
      starting.value = false
    }
  }

  /** 换种子重生成（用户「重掷」入口；种子是决定论的，重复同一句号就重复同一张图）。 */
  function regenerate() {
    const seed = 20260000 + Math.floor(Math.random() * 9999)
    generate(seed)
  }

  // ==================== SSE ====================

  /** 订阅生成进度（事件名与后端 SseLifecycle 一致）。 */
  function openStream() {
    closeStream()
    const es = new EventSource(mapStreamUrl(projectId()))
    source = es
    es.addEventListener('stage', (e) => {
      const d = parse(e)
      if (!d) return
      stageIndex.value = Math.max(0, (Number(d.index) || 1) - 1)
      stageName.value = d.name || d.stage || ''
      if (Number.isFinite(Number(d.percent))) percent.value = Number(d.percent)
    })
    es.addEventListener('progress', (e) => {
      const d = parse(e)
      if (!d) return
      if (Number.isFinite(Number(d.percent))) percent.value = Number(d.percent)
      if (d.message) pushLog(d.message)
    })
    es.addEventListener('log', (e) => {
      const d = parse(e)
      if (d?.message) pushLog(d.message)
    })
    es.addEventListener('result', async (e) => {
      const d = parse(e)
      percent.value = 100
      busy.value = false
      closeStream()
      if (d) state.overview = d
      try {
        await loadBundle()
      } catch (err) {
        error.value = err?.message || '地图已生成，但载入渲染包失败'
      }
    })
    es.addEventListener('error', (e) => {
      // 同名冲突：传输层错误没有 data（服务端关闭时我们自己已经关过了）
      const d = parse(e)
      if (!d) return
      busy.value = false
      closeStream()
      error.value = d.message || '地图生成失败'
    })
  }

  /** 关流（服务端完成后会主动 close，但浏览器会重连，必须自己关）。 */
  function closeStream() {
    if (source) {
      source.close()
      source = null
    }
  }

  /** 解析 SSE 载荷（JSON 失败就当纯文本）。 */
  function parse(e) {
    const raw = e?.data
    if (raw == null || raw === '') return null
    try {
      return JSON.parse(raw)
    } catch {
      return { message: String(raw) }
    }
  }

  /** 日志只留最后 4 条（空间有限）。 */
  function pushLog(msg) {
    const line = String(msg || '').trim()
    if (!line) return
    logs.value = [...logs.value.slice(-3), line]
  }

  // ==================== 切项目 / 卸载 ====================

  /** 切项目：断开流与轮询，清空上一张图的状态（不触发加载）。 */
  function resetProject() {
    closeStream()
    stopActorPolling()
    busy.value = false
    state.bundle = null
    state.overview = null
    player.value = null
    companions.value = []
    editState.on = false
    editState.drafts = []
    editState.selected = null
  }

  /** 卸载：先停所有定时器/长连接，渲染器由组件自己销毁。 */
  function dispose() {
    disposed = true
    stopActorPolling()
    closeStream()
  }

  /** 是否已卸载（mounted 里的异步初始化回来后会查一次）。 */
  function isDisposed() {
    return disposed
  }

  return {
    loading,
    starting,
    busy,
    stageIndex,
    stageName,
    percent,
    logs,
    error,
    ambientText,
    overview,
    bundle,
    stats,
    player,
    companions,
    refreshPlayer,
    editState,
    editBusy,
    editMsg,
    editErrors,
    load,
    applyEditSnapshot,
    toggleEdit,
    rotateSel,
    resetSel,
    discardEdits,
    saveEdits,
    generate,
    regenerate,
    resetProject,
    dispose,
    isDisposed
  }
}
