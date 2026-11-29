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
 * 角色页（features/character）的选中态、列表加载与 AI 捏人轮询
 * （R6-A4 施工图 §4.4.2，从 CharacterView.vue 纯提取）。
 *
 * <p><b>为什么抽出来</b>：左栏列表、右栏详情 Tab、关系拓扑三处都读写同一份「当前选中角色」。
 * 拆成子组件后若各存一份，左栏点选不会刷新右栏、拓扑图内点选也不会高亮左栏
 * （R6-A4 高危点 3：选中态是跨栏共享状态，只能有一份）。因此选中态 + 列表加载 +
 * 角色档案/发育概览加载 + AI 捏人轮询全部收在这一个模块，父组件只做接线。</p>
 *
 * <p><b>轮询唯一性（高危点 1）</b>：AI 捏人只有本模块一处 {@code setInterval}——
 * 启动只发生在 {@link startAiCast} → {@link startCastPolling}；
 * 停止只有三条路径：终态（succeeded/failed/canceled）在 {@link refreshCastTask} 内、
 * 重启前在 {@link startCastPolling} 内先 {@code stopCastPolling()}、离开页面在
 * {@code onBeforeUnmount}。子组件一律不得再起第二个定时器。</p>
 *
 * <p><b>按需加载不变（高危点 2）</b>：本模块只负责「选中角色 → 角色档案 + 发育概览」这一段。
 * 目标/计划（CharacterGoalsTab）、状态（CharacterPhysioPanel）、人格与面具（CharacterDetailTabs）
 * 各自按 {@code active} 触发 {@code load*}；记忆由 CharacterMemoryPanel 自己按角色变化重载。
 * 拆分没有把任何 {@code load*} 变成「挂载即全量加载」。</p>
 *
 * <p><b>不读路由</b>：{@code projectId} 由父组件显式传入，本模块不碰 useRoute。</p>
 */
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchCharacters,
  deleteCharacter,
  generateCharacterCard,
  fetchCharacterCard,
  fetchWorldLocations,
  // O6 G2 全生命周期阶段机：项目全 NPC 发育概览（年龄/阶段/认知 LOD/空间源，只读）
  fetchGrowthOverview,
  // AI 生成角色：复用 worldgen character 工作流（按世界观造人 + 逐角色深度档案）
  createWorldgenTask,
  fetchWorldgenTask
} from '@/shared/api'

/**
 * @param {number} projectId 项目 id（本页全部接口的第一个参数）
 * @returns 选中态、列表数据、加载函数、AI 捏人任务状态与轮询控制
 */
export function useCharacterSelection(projectId) {
  // ===== 左栏：角色列表 =====
  const characters = ref([])
  const currentChar = ref(null)
  const typeFilter = ref(null)
  const generatingMap = reactive({})
  const generatingAll = ref(false)

  // 类型筛选后的角色列表
  const filteredChars = computed(() => {
    if (!typeFilter.value) return characters.value
    return characters.value.filter((c) => c.type === typeFilter.value)
  })

  // 「关系拓扑」Tab 刷新键：角色集合变化（新增/删除）时改变该值，触发拓扑图重新拉取
  const charRefreshKey = computed(() => characters.value.map((c) => c.id).join(','))

  // ===== 右栏：详情 Tab =====
  const infoTab = ref('overview')
  const roleCard = ref(null)
  // O6 G2 全生命周期阶段机：项目全 NPC 发育概览（id → {age, stage, stageLabel, tier, ...}，概览 Tab 展示）
  const growthMap = ref({})

  /** 加载角色列表 */
  async function loadChars() {
    try {
      characters.value = await fetchCharacters(projectId)
      if (currentChar.value) {
        currentChar.value = characters.value.find((c) => c.id === currentChar.value.id) || null
        if (currentChar.value) await loadRoleCard()
      } else if (characters.value.length > 0) {
        await selectChar(characters.value[0])
      }
    } catch (e) {
      ElMessage.error(e.message || '加载角色失败')
    }
  }

  /** 选中角色：加载角色卡 + （目标/计划由 CharacterGoalsTab 按 active + character 自行重拉）
   *  （keepTab=true 时保持当前 Tab，用于关系拓扑图内点选角色）
   *  <p>记忆不再在这里加载：角色变化由 CharacterMemoryPanel 自己 watch 后重载（V2.0 §13.4）。</p> */
  async function selectChar(ch, keepTab = false) {
    currentChar.value = ch
    if (!keepTab) infoTab.value = 'overview'
    // 「详细信息」折叠态由 CharacterOverviewPanel 自己按 character.id 变化复位（V2.0 §13.4）
    await loadRoleCard()
    await loadGrowthOverview()
  }

  /** 关系拓扑图内点击节点 → 在左侧选中该角色（保持当前「关系拓扑」Tab，图内立即高亮其关联） */
  async function selectCharFromTopology(id) {
    const ch = characters.value.find((c) => c.id === id)
    if (!ch) return
    // 图内点选也同步左侧列表选中态；keepTab 保持停留在「关系拓扑」Tab
    await selectChar(ch, true)
  }

  /** 关系拓扑图内点击空白画布 → 取消左侧选中角色（selectedCharacterId→null，拓扑图全部节点恢复清晰显示；保持停留在「关系拓扑」Tab）
   *  <p>目标/计划与记忆分别由 CharacterGoalsTab / CharacterMemoryPanel 按 character 变化自行清空（R6-A4 §4.4.2）。</p> */
  function clearSelectionFromTopology() {
    currentChar.value = null
    roleCard.value = null
  }

  /** 加载当前角色最新角色卡 */
  async function loadRoleCard() {
    roleCard.value = null
    if (!currentChar.value) return
    try {
      roleCard.value = await fetchCharacterCard(currentChar.value.id)
    } catch (_) {
      roleCard.value = null
    }
    // 状态位与真相对齐：列表接口返回的 hasCard 是「拉列表那一刻」的快照，档案可能在那之后
    // 才生成；不一致时以档案接口为准，否则概览页会出现「角色档案 未生成」而档案正文就在下面。
    if (currentChar.value) currentChar.value.hasCard = !!roleCard.value
  }

  /** 加载项目全 NPC 发育概览（O6 G2：年龄/阶段/认知 LOD/空间源；旧 jar 无端点静默 → 展示 —） */
  async function loadGrowthOverview() {
    try {
      const r = await fetchGrowthOverview(projectId)
      const npcs = Array.isArray(r?.npcs) ? r.npcs : []
      const m = {}
      for (const n of npcs) {
        if (n && n.id != null) m[n.id] = n
      }
      growthMap.value = m
    } catch (_) {
      growthMap.value = {}
    }
  }

  /** 当前角色发育条目（概览 Tab 用；无数据返回 null） */
  function growthOf(ch) {
    return (ch && growthMap.value[ch.id]) || null
  }

  /** 按角色 ID 生成角色档案（生成后刷新列表与当前选中档案） */
  async function generateOneById(id, label) {
    // V2.0：重入保护。此前只靠按钮的 :loading 视觉禁用，空态改用 EmptyState 后按钮不再带 loading，
    // 连点两次就会发出两次 AI 生成请求（真实计费）。守卫加在这里，两条入口都受保护。
    if (generatingMap[id]) return
    generatingMap[id] = true
    try {
      await generateCharacterCard(id)
      if (label) ElMessage.success(`${label}角色档案已生成`)
      await loadChars()
      if (currentChar.value?.id === id) await loadRoleCard()
    } catch (e) {
      ElMessage.error(e.message || '生成失败')
    } finally {
      generatingMap[id] = false
    }
  }

  /** 单角色生成角色档案 */
  async function generateOne(row) {
    await generateOneById(row.id, `「${row.name}」`)
  }

  /**
   * 一键生成全部角色档案（串行）。
   * <p>行为：只生成「尚未生成档案」的 NPC 角色（hasCard=false），
   * 已生成档案的角色自动跳过（不重复调用 AI，避免浪费 token）；
   * 若所有角色均已生成档案，则给出友善提醒并直接返回。</p>
   */
  async function generateAll() {
    // 只挑选尚未生成档案的角色；hasCard 由后端 list 接口批量返回
    const pending = characters.value.filter((c) => !c.hasCard)
    const skipped = characters.value.length - pending.length
    // 全部都已生成档案：友善提醒，不做任何 AI 调用
    if (pending.length === 0) {
      ElMessage.info('所有角色均已生成角色档案，无需重复生成 🎉')
      return
    }
    generatingAll.value = true
    let ok = 0
    for (const c of pending) {
      generatingMap[c.id] = true
      try {
        await generateCharacterCard(c.id)
        ok++
      } catch (e) {
        ElMessage.warning(`「${c.name}」生成失败：${e.message}`)
      } finally {
        generatingMap[c.id] = false
      }
    }
    generatingAll.value = false
    // 汇总：成功数 / 本次实际生成数；有跳过时额外说明已生成数量
    ElMessage.success(
      skipped > 0
        ? `一键生成完成：成功 ${ok}/${pending.length}，已跳过 ${skipped} 个已生成角色档案的角色`
        : `一键生成完成：成功 ${ok}/${pending.length}`
    )
    await loadChars()
  }

  /** 删除角色 */
  async function removeCharacter(row) {
    try {
      await ElMessageBox.confirm(`确认删除角色「${row.name}」？`, '删除确认', { type: 'warning' })
      await deleteCharacter(row.id)
      ElMessage.success('角色已删除')
      if (currentChar.value?.id === row.id) {
        currentChar.value = null
        roleCard.value = null
      }
      await loadChars()
    } catch (_) {
      /* 取消或失败 */
    }
  }

  // D3 F11：角色「位置」候选来源 = 世界观地点表（地点表优先，可自由输入兜底；空表回退启发式）
  const locationOptions = ref([])
  async function loadLocationOptions() {
    try {
      const locs = await fetchWorldLocations(projectId)
      locationOptions.value = (locs || []).map((l) => l.name).filter(Boolean)
    } catch (_) {
      locationOptions.value = []
    }
  }

  // ===== AI 生成角色（按世界观造人）=====
  /**
   * AI 生成角色（按世界观造人）。
   *
   * <p>为什么不在这里写提示词：角色阵容 + 逐角色深度档案 + 落库幂等已经是
   * {@code worldgen_character_v1} 工作流的职责，前端只负责「创建任务 → 显示进度 → 刷新列表」。
   * 该工作流的输入由后端从世界观设定拼装，因此新角色天然受世界观与地点约束，
   * 不会凭空造出设定里不存在的种族/势力。</p>
   */
  const castDialog = ref(false)
  const castStarting = ref(false)
  const castTask = ref(null)
  const castError = ref('')
  let castPollTimer = null

  const castTaskStatus = computed(() => castTask.value?.status || '')
  /** 生成中（含建任务瞬间）：禁用关闭以外的所有操作 */
  const castTaskRunning = computed(() => castStarting.value || castTaskStatus.value === 'running')
  const castNodes = computed(() => castTask.value?.nodes || [])
  const castDoneCount = computed(() => castNodes.value.filter((n) => n.status === 'succeeded').length)
  const castTotalCount = computed(() => castTask.value?.workflowNodeCount || castNodes.value.length)
  const castPercent = computed(() => {
    const total = castTotalCount.value
    if (!total) return castTaskRunning.value ? 5 : 0
    return Math.min(100, Math.round((castDoneCount.value / total) * 100))
  })
  const castCurrentLabel = computed(() => {
    const running = castNodes.value.find((n) => n.status === 'running')
    if (running) return running.label ? `正在生成：${running.label}` : '正在生成…'
    if (castTaskStatus.value === 'succeeded') return '角色已生成完毕'
    if (castTaskStatus.value === 'failed') return '生成中断'
    if (castTaskStatus.value === 'canceled') return '生成已取消'
    if (castError.value) return '任务创建失败'
    return castStarting.value ? '正在创建任务…' : '准备就绪'
  })
  const castStatusText = computed(() => {
    const s = castTaskStatus.value
    if (s === 'running') return '生成中，请勿关闭应用'
    if (s === 'succeeded') return '已写入角色列表'
    if (s === 'failed') return '生成失败'
    if (s === 'canceled') return '已取消'
    return castError.value ? '未开始' : '待开始'
  })
  const castErrorText = computed(() => {
    if (castError.value) return castError.value
    const failed = castNodes.value.find((n) => n.status === 'failed')
    return failed?.error || ''
  })

  /** 打开窗口并立即开始（已有任务在跑时只打开窗口看进度） */
  function openAiCast() {
    castDialog.value = true
    if (!castTaskRunning.value && castTaskStatus.value !== 'succeeded') {
      startAiCast()
    }
  }

  /** 创建 character 工作流任务并开始轮询 */
  async function startAiCast() {
    if (castTaskRunning.value) return
    castError.value = ''
    castTask.value = null
    castStarting.value = true
    try {
      const res = await createWorldgenTask({
        projectId,
        workflowCode: 'worldgen_character_v1',
        inputs: {},
        mode: 'worldview_only'
      })
      await refreshCastTask(res.taskId)
      startCastPolling(res.taskId)
    } catch (e) {
      castError.value = e.message || '角色生成任务创建失败'
      ElMessage.error(castError.value)
    } finally {
      castStarting.value = false
    }
  }

  /** 启动轮询（唯一启动点；先停再起，避免重复定时器） */
  function startCastPolling(taskId) {
    stopCastPolling()
    castPollTimer = setInterval(() => refreshCastTask(taskId), 2000)
  }
  /** 停止轮询（终态 / 重启 / 离页三条路径共用） */
  function stopCastPolling() {
    if (castPollTimer) {
      clearInterval(castPollTimer)
      castPollTimer = null
    }
  }
  async function refreshCastTask(taskId) {
    try {
      const t = await fetchWorldgenTask(taskId)
      castTask.value = t
      if (t && (t.status === 'succeeded' || t.status === 'failed' || t.status === 'canceled')) {
        stopCastPolling()
        if (t.status === 'succeeded') {
          await loadChars()
          ElMessage.success('角色已生成并写入列表')
        }
      }
      return t
    } catch (_) {
      return castTask.value
    }
  }

  // 离页必须停轮询：否则回到画廊/主页后仍在每 2s 打一次接口
  onBeforeUnmount(stopCastPolling)

  return {
    // 选中态与列表
    characters,
    currentChar,
    typeFilter,
    filteredChars,
    charRefreshKey,
    generatingMap,
    generatingAll,
    infoTab,
    roleCard,
    growthMap,
    growthOf,
    // 加载与动作
    loadChars,
    selectChar,
    selectCharFromTopology,
    clearSelectionFromTopology,
    loadRoleCard,
    loadGrowthOverview,
    generateOne,
    generateOneById,
    generateAll,
    removeCharacter,
    locationOptions,
    loadLocationOptions,
    // AI 捏人（任务状态 + 唯一轮询）
    castDialog,
    castTaskStatus,
    castTaskRunning,
    castPercent,
    castDoneCount,
    castTotalCount,
    castCurrentLabel,
    castStatusText,
    castErrorText,
    openAiCast,
    startAiCast
  }
}
