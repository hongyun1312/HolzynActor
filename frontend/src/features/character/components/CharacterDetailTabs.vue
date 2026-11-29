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

  角色详情 · 右栏 Tab 容器（R6-A4 施工图 §4.4.2 纯提取）。

  职责只有两件：把 8 个切面按原顺序排好（label / name / lazy 逐字保留，AGENTS §8.3.5），
  以及「切面 → 组件」的 props/emits 接线。选中态与 infoTab 都不在这里——
  infoTab 由父组件/useCharacterSelection 持有，本组件用 v-model:tab 透传，
  否则拓扑图 :active 与 selectChar() 的重置会看到两份真相（R6-A4 高危点 3）。

  记忆切面：直接复用既有 CharacterMemoryPanel.vue（长期/工作/核心记忆 + 治理健康度 + 注入预览，
  5 组接口与 3 个对话框都在面板内），**不另造 CharacterMemoryTab**。

  人格与面具切面：只读观测（偏移日志 + 面具真实/表达 PAD），无第二使用者、无子组件复用点，
  随容器一起持有（数据源 /api/debug/growth/*）。
-->
<template>
  <el-tabs v-model="activeTab" class="info-tabs" @tab-change="onTabChange">
    <!-- Tab 1 · 概览：V2.0 §13.4 巨型组件拆分第一步——整页搬迁为独立面板组件（像素/文案/交互不变）。
         面板输入只有两个：角色本身 + 该角色的发育条目；「详细信息」折叠态与档位文案已下沉到面板内部。 -->
    <el-tab-pane label="概览" name="overview">
      <CharacterOverviewPanel
        :character="character"
        :growth="growthOf(character)"
        @edit="onOverviewEdit"
        @open-card="activeTab = 'card'"
      />
    </el-tab-pane>

    <!-- Tab 2 · 角色档案（11 维，只读）：服务端 personaRenderText 按维切分渲染；编辑属 G1b -->
    <el-tab-pane label="角色档案（11 维）" name="card">
      <CharacterProfileTab
        :character="character"
        :role-card="roleCard"
        @generate="onGenerateCard"
        @edit-persona="emit('edit-persona')"
        @open-versions="emit('open-versions')"
      />
    </el-tab-pane>

    <!-- Tab 4 · 记忆：角色长期记忆（需选中角色） -->
    <el-tab-pane label="记忆" name="memory">
      <CharacterMemoryPanel ref="memoryPanel" :character="character" :project-id="projectId" />
    </el-tab-pane>

    <!-- Tab 5 · 目标/计划：特殊 NPC 长期目标 + 当日计划（D2 F7，需选中角色） -->
    <el-tab-pane label="目标/计划" name="goalplan">
      <CharacterGoalsTab :character="character" :project-id="projectId" :active="activeTab === 'goalplan'" />
    </el-tab-pane>

    <!-- Tab 6 · 状态：NPC 内部状态展示（M3 状态模块；需求进度条 + 心情 + 主导情绪 + PAD 三维 + urgency 预警；切换 Tab 时自动加载） -->
    <el-tab-pane label="状态" name="state" lazy>
      <CharacterPhysioPanel :character="character" :project-id="projectId" :active="activeTab === 'state'" />
    </el-tab-pane>

    <!-- Tab 7 · 关系拓扑：全角色网络图（AntV G6 v5；无需选中角色，选中角色时图内高亮其关联 + 生成该角色关系） -->
    <el-tab-pane label="关系拓扑" name="topology" lazy>
      <RelationTopology
        :project-id="projectId"
        :selected-character-id="character?.id ?? null"
        :active="activeTab === 'topology'"
        :refresh-key="charRefreshKey"
        variant="tab"
        @select-character="onSelectCharacterFromTopology"
        @clear-selection="emit('clear-selection')"
      />
    </el-tab-pane>

    <!-- Tab 8 · 人格与面具（O6 G3 只读观测：人格偏移日志 + 社会面具真实/表达 PAD 分离） -->
    <el-tab-pane label="人格与面具" name="personamask">
      <div v-if="!character" class="main-empty">
        <EmptyState size="inline" icon="ic_public_contacts" title="从左侧选择一个角色查看详情" />
      </div>
      <template v-else>
        <div class="personamask-ops">
          <span class="personamask-hint">
            O6 G3：30 游戏日周期/阶段跨越/重大事件触发人格偏移评估（AI 判定 + 程序化截断，含证据链）；
            面具按情境抑制真实情绪形成表达 PAD（破绽会松动面具、长期无破绽会固化）。数据源 /api/debug/growth/*。
          </span>
          <el-button size="small" text type="primary" :loading="pmLoading" @click="loadPersonaMask">刷新</el-button>
        </div>
        <div class="pm-sec">
          <div class="pm-sec-title">人格偏移日志（最近 20 条）</div>
          <el-table v-loading="pmLoading" :data="shiftLogs.slice(0, 20)" size="small" height="260">
            <el-table-column prop="triggerLabel" label="触发" width="76" />
            <el-table-column prop="dimLabel" label="维度" width="76" />
            <el-table-column prop="field" label="字段" width="100" show-overflow-tooltip />
            <el-table-column label="Δ" width="84">
              <template #default="{ row }">
                <span :class="pmDeltaClass(row.delta)">{{ pmFmtDelta(row.delta) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="变更" width="140">
              <template #default="{ row }">
                <span class="pm-sub">{{ row.oldValue }} → {{ row.newValue }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="source" label="来源" width="80">
              <template #default="{ row }">{{ pmSource(row.source) }}</template>
            </el-table-column>
            <el-table-column prop="aiReason" label="AI 理由 / 兜底说明" min-width="180" show-overflow-tooltip />
          </el-table>
          <div v-if="!shiftLogs.length && !pmLoading" class="pm-empty">暂无偏移记录（未达 30 游戏日周期或证据不足时零偏移）</div>
        </div>
        <div class="pm-sec">
          <div class="pm-sec-title">社会面具：真实 vs 表达 PAD</div>
          <div class="pm-pad-grid">
            <div class="pm-pad-box">
              <div class="pm-pad-label">内心真实情绪</div>
              <div class="pm-pad-value">愉悦 {{ pmFmt(maskStatus?.realPad?.pleasure) }} ·
                唤醒 {{ pmFmt(maskStatus?.realPad?.arousal) }} ·
                支配 {{ pmFmt(maskStatus?.realPad?.dominance) }}</div>
            </div>
            <div class="pm-pad-box">
              <div class="pm-pad-label">对外表达情绪（面具表演化）</div>
              <div class="pm-pad-value">愉悦 {{ pmFmt(maskStatus?.expressedPad?.pleasure) }} ·
                唤醒 {{ pmFmt(maskStatus?.expressedPad?.arousal) }} ·
                支配 {{ pmFmt(maskStatus?.expressedPad?.dominance) }}</div>
            </div>
          </div>
          <el-table v-loading="pmLoading" :data="maskStatus?.rows || []" size="small" height="180">
            <el-table-column prop="contextLabel" label="情境" width="100" />
            <el-table-column label="抑制（预设→生效）" width="150">
              <template #default="{ row }">
                <span class="pm-sub">{{ (row.presetSuppression ?? 0).toFixed(2) }} → {{ (row.effectiveSuppression ?? 0).toFixed(2) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="允许表达" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ pmMaskList(row.allowed) }}</template>
            </el-table-column>
            <el-table-column label="禁止表达" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="pm-forbid">{{ pmMaskList(row.forbidden) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!(maskStatus?.rows || []).length && !pmLoading" class="pm-empty">
            （暂无面具运行态行——未经历破绽/固化时抑制与清单直接读档案 ⑪ 维预设）
          </div>
        </div>
      </template>
    </el-tab-pane>
  </el-tabs>
</template>

<script setup>
/**
 * 右栏 Tab 容器（R6-A4 §4.4.2，从 CharacterView.vue 的 el-tabs 区块整页搬迁）。
 * <p>切面顺序、label、name、lazy 与拆分前完全一致；每个切面的数据与加载时机由该切面自己的组件持有
 * （概览/档案/记忆/目标/状态/拓扑），本容器只做接线 + 人格与面具的只读数据。</p>
 * <p>记忆重拉的触发点仍在「切到记忆切面」这一处（原 onInfoTabChange 的 memory 分支），
 * 只是模板 ref 现在落在容器内。</p>
 */
import { computed, defineAsyncComponent, ref } from 'vue'
import { fetchGrowthShiftLogs, fetchGrowthMaskStatus } from '@/shared/api'
// 统一身份引用（G1a：special:/crowd: 已废弃，一律 npc:{id}）
import { npcRef } from '@/shared/npcRef'
import EmptyState from '@/shared/components/EmptyState.vue'
import CharacterOverviewPanel from './CharacterOverviewPanel.vue'
import CharacterProfileTab from './CharacterProfileTab.vue'
import CharacterMemoryPanel from './CharacterMemoryPanel.vue'
import CharacterGoalsTab from './CharacterGoalsTab.vue'
import CharacterPhysioPanel from './CharacterPhysioPanel.vue'
// V2.0 §8.3 首屏拆包：关系拓扑用 AntV G6（打包后 1.44 MB / gzip 414 KB），而它是 12 个标签页里的
// 第 7 个、且标签本身已是 lazy——静态 import 会让**每次打开角色详情**都先下载 G6，与用户是否看图无关。
// 改为异步组件：G6 只在真正切到「关系拓扑」标签时才请求（实测本页首屏 JS 因此减少 414 KB）。
const RelationTopology = defineAsyncComponent(() => import('./RelationTopology.vue'))

const props = defineProps({
  /** 当前激活切面（v-model:tab 透传，状态在父组件/useCharacterSelection） */
  tab: { type: String, default: 'overview' },
  /** 当前选中角色（null = 未选中；概览/记忆/拓扑自己处理空态） */
  character: { type: Object, default: null },
  /** 所属项目 id（各切面组件的接口第一个参数） */
  projectId: { type: Number, required: true },
  /** 当前角色档案 VO（档案切面 + 版本历史共用同一份） */
  roleCard: { type: Object, default: null },
  /** 角色集合刷新键（拓扑图重拉） */
  charRefreshKey: { type: String, default: '' },
  /** 取角色发育条目的函数（概览切面用；只有一份实现，在 useCharacterSelection） */
  growthOf: { type: Function, required: true }
})
const emit = defineEmits([
  'update:tab', 'edit-character', 'generate-card', 'edit-persona', 'open-versions',
  'select-character', 'clear-selection'
])

/** 激活切面双向绑定代理（state 仍在父组件，避免第二份 infoTab） */
const activeTab = computed({
  get: () => props.tab,
  set: (v) => emit('update:tab', v)
})

/** 记忆面板引用（切到记忆切面时叫它重拉；面板未挂载时空转） */
const memoryPanel = ref(null)

// O6 G3 人格演化 + 社会面具（「人格与面具」切面只读观测：偏移日志 + 面具真实/表达 PAD）
const shiftLogs = ref([])
const maskStatus = ref(null)
const pmLoading = ref(false)

/**
 * 切面切换回调：切到「记忆」时重拉记忆列表（面板自带接口），切到「人格与面具」时拉取偏移日志 + 面具状态。
 * <p>背景：记忆为「对话回复完成后异步抽取」（后端约数秒落库），停留页面期间对话产生的记忆不会自动出现；
 * 目标/计划与状态的加载已下沉到各自切面组件（active 触发），这里不再代管。</p>
 *
 * @param name 切换到的切面名称（overview/card/memory/goalplan/state/topology/personamask）
 */
function onTabChange(name) {
  if (name === 'memory') memoryPanel.value?.reload()
  if (name === 'personamask') loadPersonaMask()
}

/** 概览切面的「编辑角色」→ 父组件打开角色对话框 */
function onOverviewEdit() {
  emit('edit-character', props.character)
}

/** 档案切面的空态「AI 生成角色档案」→ 父组件走带重入保护的生成函数 */
function onGenerateCard(ch) {
  emit('generate-card', ch)
}

/** 拓扑图内点选节点 → 父组件选中该角色（保持停留在拓扑切面） */
function onSelectCharacterFromTopology(id) {
  emit('select-character', id)
}

/** 加载「人格与面具」切面数据（O6 G3：偏移日志 + 面具状态；旧 jar 无端点静默 → 空态） */
async function loadPersonaMask() {
  if (!props.character) { shiftLogs.value = []; maskStatus.value = null; return }
  pmLoading.value = true
  try {
    const ref = npcRef(props.character.id)
    const [logs, mask] = await Promise.all([
      fetchGrowthShiftLogs(props.projectId, ref).catch(() => ({ list: [] })),
      fetchGrowthMaskStatus(props.projectId, ref).catch(() => null)
    ])
    shiftLogs.value = Array.isArray(logs?.list) ? logs.list : []
    maskStatus.value = mask || null
  } catch (_) { shiftLogs.value = []; maskStatus.value = null }
  finally { pmLoading.value = false }
}

/** 偏移 Δ 显示（+/- 三位小数） */
function pmFmtDelta(v) {
  if (v == null) return '—'
  return (v > 0 ? '+' : '') + Number(v).toFixed(3)
}

function pmDeltaClass(v) {
  if (v == null) return ''
  if (v > 0) return 'pm-delta-up'
  if (v < 0) return 'pm-delta-down'
  return ''
}

function pmSource(s) {
  return { ai: 'AI 判定', programmatic: '程序化', breach: '破绽' }[s] || s || '—'
}

function pmMaskList(json) {
  if (!json || json === '[]') return '—'
  try { return JSON.parse(json).join('、') } catch { return json }
}

function pmFmt(v) {
  if (v == null) return '—'
  return (v > 0 ? '+' : '') + Number(v).toFixed(2)
}
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
/* 右栏 Tab 区：让 el-tabs 填满可用高度（内容在 pane 内滚动，而不是把整个页面撑高）。
   背景：此前 .info-tabs 直接 overflow-y:auto，el-tabs 内容高度由内容决定——
   关系拓扑（tab 变体）的画布只有 52vh 高、但 root 被详情栏撑到上千像素，右栏出现大段空白
   且超出可视区被裁剪。改为「tabs 根撑满 + content 区内部滚动 + pane 高度 100%」后，
   拓扑画布能真正铺满右栏，其它 tab 的长内容也在 pane 内滚动。 */
.info-tabs { flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden; }
.info-tabs :deep(.el-tabs__content) { flex: 1; min-height: 0; overflow-y: auto; }
.info-tabs :deep(.el-tab-pane) { height: 100%; }

/* 人格与面具 Tab（O6 G3） */
.personamask-ops { display: flex; align-items: center; justify-content: space-between; margin-bottom: 6px; }
.personamask-hint { font-size: 0.72rem; color: var(--text-secondary); }
.pm-sec { margin-top: 12px; }
.pm-sec-title { font-size: 0.78rem; font-weight: 600; color: var(--text-secondary); margin-bottom: 8px; }
.pm-pad-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin-bottom: 8px; }
.pm-pad-box { border: 1px solid var(--border-light); border-radius: 8px; padding: 8px 10px; }
.pm-pad-label { font-size: 0.72rem; color: var(--text-secondary); }
.pm-pad-value { font-size: 0.82rem; margin-top: 4px; }
.pm-sub { font-size: 0.74rem; color: var(--text-secondary); }
.pm-empty { font-size: 0.74rem; color: var(--text-secondary); padding: 8px 2px; }
.pm-delta-up { color: var(--state-success); }
.pm-delta-down { color: var(--state-danger); }
.pm-forbid { color: var(--state-danger); }
</style>
