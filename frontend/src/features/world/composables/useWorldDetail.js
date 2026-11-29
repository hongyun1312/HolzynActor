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
 * 世界详情页的数据与状态（features/world/composables）。
 *
 * <p><b>为什么抽出来</b>：WorldDetailView 原本 900+ 行，取数与展示混在一起。
 * 本 composable 只承担**页面数据**（世界观全文 / 项目级记忆 / 初始化状态 / 故事规划 / worldgen 预览），
 * 视图只做渲染与装配；子组件只用 props 拿数据、用 emit 上报动作，不发请求。</p>
 *
 * <p><b>纯提取</b>：函数体、默认值、失败策略（谁静默吞掉、谁给重试入口）与拆分前逐字一致。</p>
 */
import { ref, computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchWorldSetting,
  fetchMemories,
  deleteMemory,
  fetchWorldgenPreview,
  fetchStoryPlans,
  fetchWorldInitStatus
} from '@/shared/api'

/**
 * 世界程度（控制世界能力与设定边界）：只做展示，真正的边界判定在后端。
 *
 * <p>老世界的 {@code tone} 是空的 → 按「标准」解释（与后端 {@code WorldTone.ofCode(null)} 一致），
 * 这样历史世界不会被悄悄改成休闲档。</p>
 */
const TONE_META = {
  casual: {
    label: '休闲',
    desc: '生活向：不出现势力斗争、战争、暗杀、背叛与宏观推演；NPC 目标停在日常与个人，超凡上限低。'
  },
  light: {
    label: '轻度',
    desc: '允许人情往来与小规模摩擦；不出现战争、政权更替与大规模势力吞并，宏观只保留文化/人口这类轻推演。'
  },
  standard: { label: '标准', desc: '按题材本身的世界尺度正常推进：该有的冲突、势力与宏观变化都可以发生。' },
  hard: { label: '硬核', desc: '势力博弈、战争、灾变、政权更替与经济周期都可以发生，后果要落到具体的人身上。' }
}

export function useWorldDetail() {
  const route = useRoute()
  const projectId = Number(route.params.id)

  const world = ref(null)
  const projectMemories = ref([])
  const memLoading = ref(false)
  /** 读取失败信息（与「没有世界观」区分：失败给重试，空态给创建入口） */
  const loadError = ref('')
  // 左侧导航当前分块（基本信息/地理设定/地点详情/势力阵营/规则体系/文化风俗/历史背景/完整世界观/项目大事记）
  const activeSection = ref('basic')

  const toneLabel = computed(() => (TONE_META[world.value?.tone] || TONE_META.standard).label)
  const toneDesc = computed(() => (TONE_META[world.value?.tone] || TONE_META.standard).desc)

  // =====：worldgen 来源标记回看（只读预览弹窗） =====
  const wgDialog = ref(false)
  const wgLoading = ref(false)
  const wgPreview = ref(null)

  /** 打开 worldgen 生成产物只读预览（GET /api/worldgen/tasks/{taskId}/preview） */
  async function openWorldgenPreview() {
    const taskId = world.value?.worldgenTaskId
    if (!taskId) return
    wgDialog.value = true
    wgLoading.value = true
    wgPreview.value = null
    try {
      wgPreview.value = await fetchWorldgenPreview(taskId)
    } catch (e) {
      wgPreview.value = null
      ElMessage.warning(e.message || '预览加载失败')
    } finally {
      wgLoading.value = false
    }
  }

  /** 加载世界观全文 + 项目级记忆 + 故事规划 */
  async function loadAll() {
    loadError.value = ''
    try {
      world.value = await fetchWorldSetting(projectId)
    } catch (e) {
      // 区分「没有世界观（后端返回 null）」与「读取失败」：后者要给重试入口，不能伪装成空态
      world.value = null
      loadError.value = e?.message || '读取世界观时发生未知错误，请重试'
    }
    memLoading.value = true
    try {
      const page = await fetchMemories(projectId, { page: 1, size: 100 })
      projectMemories.value = (page.list || []).filter((m) => !m.characterId)
    } catch (_) {
      projectMemories.value = []
    } finally {
      memLoading.value = false
    }
    loadStoryPlans()
    loadInitStatus()
  }

  // ==================== 世界初始化状态（横幅） ====================
  const initStatus = ref(null)

  /** 读初始化状态（失败静默：横幅是增益信息，不能因为它把详情页顶掉） */
  async function loadInitStatus() {
    try {
      initStatus.value = await fetchWorldInitStatus(projectId)
    } catch (_) {
      initStatus.value = null
    }
  }

  /** 删除项目级记忆（软删） */
  async function doDeleteMemory(m) {
    try {
      await ElMessageBox.confirm(`确认删除该条记忆？删除后不再注入所有角色对话。`, '删除确认', { type: 'warning' })
      await deleteMemory(m.id)
      ElMessage.success('已删除')
      projectMemories.value = projectMemories.value.filter((x) => x.id !== m.id)
    } catch (_) {
      /* 用户取消 */
    }
  }

  // ==================== story-plan 展示区数据（_06） ====================
  const storyPlans = ref([])
  const storyLoading = ref(false)
  const storyVersionIdx = ref(0)
  const storyOpen = ref(['engine', 'style'])

  /** 加载故事规划版本链（GET /api/worldgen/worlds/{id}/story-plans） */
  async function loadStoryPlans() {
    storyLoading.value = true
    try {
      storyPlans.value = await fetchStoryPlans(projectId)
      storyVersionIdx.value = 0
    } catch (_) {
      storyPlans.value = []
    } finally {
      storyLoading.value = false
    }
  }

  return {
    projectId,
    world,
    projectMemories,
    memLoading,
    loadError,
    activeSection,
    toneLabel,
    toneDesc,
    wgDialog,
    wgLoading,
    wgPreview,
    openWorldgenPreview,
    initStatus,
    loadInitStatus,
    storyPlans,
    storyLoading,
    storyVersionIdx,
    storyOpen,
    loadStoryPlans,
    loadAll,
    doDeleteMemory
  }
}
