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
<template>
  <!--
    新首页地图主体（V1.1 六阶段管线的 S5 渲染端）。
    与旧 WorldMap2D.vue 的根本区别：旧组件是"纯展示 + 父组件算好坐标喂进来"，
    本组件**自己拉数据**——因为新地图的数据量级与坐标系（米）都和旧图不同：
      · 地形是后端烘好的 1024² 卫星底图（terrain.png，带版本号）；
      · 矢量要素是 /map/bundle（建筑轮廓/屋顶色/层数/朝向 + 道路折线 + 等级色板）；
      · 生成是异步任务 + SSE 分阶段进度（S0..S5），所以这里还要管"没有图"和"正在生成"两种状态。
  -->
  <div ref="boxEl" class="wm" :class="{ 'is-compact': compact }">
    <!-- 画布宿主：必须留在父组件里。Pixi 的 Application、canvas 事件与尺寸观察都挂在
         这个元素上，搬进子组件会让渲染器找不到宿主（或卸载时泄漏 canvas）。 -->
    <div ref="hostEl" class="wm-canvas" />

    <!-- 顶栏信息：地图名 + 尺度 + 规模（都是"这张图是什么"的最小信息集） -->
    <div v-if="overview" class="wm-top">
      <span class="wm-title">{{ overview.name || t('home.map.mapNameFallback') }}</span>
      <span class="wm-tag">{{ sizeText }}</span>
      <span v-if="stats.buildings" class="wm-tag">{{
        t('home.map.buildings', { count: stats.buildings })
      }}</span>
      <span v-if="stats.roads" class="wm-tag">{{
        t('home.map.roads', { count: stats.roads })
      }}</span>
      <span v-if="clockText" class="wm-tag">{{ clockText }}</span>
      <span v-if="ambientText" class="wm-tag">{{ ambientText }}</span>
      <span class="wm-tag" :class="aiClass">{{ aiText }}</span>
    </div>

    <!-- 生成中：阶段进度（覆盖层，避免用户以为卡住） -->
    <div v-if="busy" class="wm-mask">
      <div class="wm-mask-panel">
        <div class="wm-mask-title">{{ t('home.map.generating') }}</div>
        <div class="wm-stages">
          <span
            v-for="(s, i) in STAGES"
            :key="s.code"
            class="wm-stage"
            :class="{ done: i < stageIndex, cur: i === stageIndex }"
            >{{ s.code }}</span
          >
        </div>
        <div class="wm-bar"><i :style="{ width: percent + '%' }" /></div>
        <div class="wm-mask-sub">{{ stageName || t('home.map.preparing') }} · {{ percent }}%</div>
        <div class="wm-logs">
          <div v-for="(l, i) in logs" :key="i" class="wm-log">{{ l }}</div>
        </div>
      </div>
    </div>

    <!-- 没有地图：唯一的入口就是"生成"（决策 #8：旧图作废，用户手动重生） -->
    <div v-if="!busy && !loading && !overview" class="wm-empty">
      <div class="wm-empty-icon">🗺</div>
      <div class="wm-empty-title">{{ t('home.map.emptyTitle') }}</div>
      <div class="wm-empty-desc">
        {{ t('home.map.emptyDesc') }}
      </div>
      <el-button type="primary" size="large" :loading="starting" @click="generate()">{{
        t('home.map.generate')
      }}</el-button>
    </div>

    <!-- 加载中 -->
    <div v-if="loading && !busy" class="wm-loading">{{ t('home.map.loading') }}</div>

    <!-- 右上工具：缩放 / 视角 / 图层 / 重生成（整块 UI 在 map/WorldMapToolbar.vue） -->
    <WorldMapToolbar
      v-if="!compact && overview && !busy"
      :layers="layers"
      :starting="starting"
      :edit-on="editState.on"
      @zoom="zoom"
      @fit-settlement="fitSettlement"
      @fit-map="fitMap"
      @toggle="toggle"
      @regenerate="regenerate"
      @toggle-edit="toggleEdit"
    />

    <!-- 布局编辑面板（左对齐；只在编辑态出现） -->
    <WorldMapLayoutPanel
      v-if="!compact && overview && !busy && editState.on"
      :drafts="editState.drafts"
      :selected="editState.selected"
      :busy="editBusy"
      :message="editMsg"
      :errors="editErrors"
      @rotate="rotateSel"
      @reset="resetSel"
      @save="saveEdits"
      @discard="discardEdits"
    />

    <!-- 图例：路网等级 + 角色活动 + 道路等级调试面板 -->
    <WorldMapLegend
      v-if="!compact && overview && !busy"
      :bundle="bundle"
      :characters-on="layers.characters"
      :road-grades="roadGrades"
      :debug-open="roadDebugOpen"
      @change-grades="setRoadGrades"
      @toggle-debug="roadDebugOpen = !roadDebugOpen"
    />

    <!-- 选中要素卡（点地图上的房子/田地/码头） -->
    <WorldMapSelectionCard v-if="picked" :picked="picked" @close="clearPick" />

    <!-- 「你」：在不在场、站在哪、走过去、说一句（整块 UI 在 map/PlayerHud.vue） -->
    <PlayerHud v-if="!compact && overview && !busy" :project-id="projectId" :player="player" @changed="refreshPlayer" />

    <!-- 错误提示（AI 失败/后端异常时不留白屏） -->
    <div v-if="error" class="wm-error">
      {{ error }}
      <button type="button" class="wm-pick-close" @click="error = ''">✕</button>
    </div>
  </div>
</template>

<script setup>
/**
 * 世界地图（PixiJS）：地形底图 + 矢量道路 + 程序化建筑 + 角色点 + 昼夜。
 *
 * <p><b>为什么这一层必须自己拉数据</b>：旧首页地图是"父组件把 500 格坐标换算好喂进来"。
 * 新地图的坐标是米（1 格 = 1 米、1024 米见方）、要素有 553 个体、还要跟"生成进度"联动——
 * 这些都不是父组件该操心的。地图组件内部管：数据获取 → 舞台构建 → 相机 → LOD → 拾取。</p>
 *
 * <p><b>角色点为什么是"投影"而不是"真坐标"</b>：尺度迁移之前，角色的位置还写在
 * 旧图的场景格坐标里。这里用一次仿射把它按"旧聚落包围盒 → 新聚落包围盒"贴过去，
 * 目的是**别让角色在地图上消失**（双主角布局里人是主角）。投影只解决显示，
 * 不改权威位置——权威始终是日程与要素锚点，届时删掉 {@code projectNpcs} 这一段即可。</p>
 *
 * <p><b> 拆分后的边界</b>（本文件是唯一装配点）：画布宿主与 Pixi 的
 * 创建/销毁留在本组件；数据/SSE/轮询/布局保存搬到 {@code map/useWorldMapPipeline}；
 * 渲染器生命周期与舞台操作搬到 {@code map/pixiRenderer}；工具条 / 图例 / 布局面板 /
 * 选中卡搬到 {@code map/WorldMap*.vue}，子组件一律只发事件、不碰 Pixi 实例。</p>
 */
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElButton } from 'element-plus'
import WorldMapToolbar from './map/WorldMapToolbar.vue'
import WorldMapLayoutPanel from './map/WorldMapLayoutPanel.vue'
import WorldMapLegend from './map/WorldMapLegend.vue'
import WorldMapSelectionCard from './map/WorldMapSelectionCard.vue'
import PlayerHud from './map/PlayerHud.vue'
import { WorldMapRenderer, projectNpcCharacters } from './map/pixiRenderer'
import { useWorldMapPipeline } from './map/useWorldMapPipeline'

const { t } = useI18n()

const props = defineProps({
  /** 项目 ID（地图按项目隔离） */
  projectId: { type: [Number, String], required: true },
  /** 窄栏模式：隐藏图例与工具条（工具栏仍可用键盘/双击） */
  compact: { type: Boolean, default: false },
  /** 夜色强度 0~1（父组件用世界时钟算好传入） */
  night: { type: Number, default: 0 },
  /** 角色表（旧坐标域；权威位置由日程与要素锚点给出） */
  npcs: { type: Array, default: () => [] },
  /** 旧图场景边长（角色坐标换算用） */
  sceneSize: { type: Number, default: 500 },
  /** 当前选中角色 ref（地图上高亮） */
  selectedRef: { type: String, default: '' }
})

const emit = defineEmits(['pick-feature', 'pick-empty', 'view', 'ready', 'day-tick'])

/** 阶段码（与后端 MapGenOrchestrator.STAGE_NAMES 对齐） */
const STAGES = [
  { code: 'S0', key: 'profile' },
  { code: 'S1', key: 'terrain' },
  { code: 'S2', key: 'assets' },
  { code: 'S3', key: 'roads' },
  { code: 'S4', key: 'placement' },
  { code: 'S5', key: 'render' }
]

const boxEl = ref(null)
const hostEl = ref(null)
const picked = ref(null)
const clockText = ref('')
const layers = reactive({ base: true, roads: true, features: true, characters: true })
// ---- 调试：按等级显示道路（仅前端过滤，不请求后端、不改数据）----
const roadGrades = ref([3, 2, 1, 0])
// 调试面板展开态留在父组件：图例整块被显隐条件卸载时不该丢
const roadDebugOpen = ref(false)
// 渲染器：普通变量而非响应式对象——内部是 Pixi 的 GPU 资源，不该进 Vue 代理
let renderer = null

const session = useWorldMapPipeline({
  projectId: () => props.projectId,
  renderer: () => renderer,
  roadGrades: () => roadGrades.value,
  projectNpcs,
  onReady: (ov) => emit('ready', ov)
})

const {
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
  refreshPlayer,
  editState,
  editBusy,
  editMsg,
  editErrors,
  generate,
  regenerate,
  toggleEdit,
  rotateSel,
  resetSel,
  saveEdits,
  discardEdits
} = session

const sizeText = computed(() => {
  const w = Number(overview.value?.widthMeters) || 0
  if (!w) return ''
  return t('home.map.sizeMeters', {
    width: Math.round(w),
    height: Math.round(Number(overview.value?.heightMeters) || w)
  })
})
const aiText = computed(() => {
  const p = overview.value?.profile
  if (!p) return ''
  return p.aiGenerated ? t('home.map.profileAi') : t('home.map.profileBuiltin')
})
const aiClass = computed(() => (overview.value?.profile?.aiGenerated ? 'is-ai' : 'is-fallback'))

/** 世界时刻文案（时钟回调每 120ms 一次，只在分钟变化时改 ref）。 */
function clockLabel(minute) {
  const m = Math.floor((((Number(minute) || 0) % 1440) + 1440) % 1440)
  const hh = String(Math.floor(m / 60)).padStart(2, '0')
  const mm = String(m % 60).padStart(2, '0')
  return `${hh}:${mm}`
}

// ==================== 角色点（旧坐标域投影） ====================

/**
 * 把旧坐标域的角色位置仿射到新图的聚落包围盒上（仿射本身是 pixiRenderer 里的纯函数）。
 *
 * <p>为什么要做这一步：角色位置的权威数据仍是旧图的场景格坐标
 * （500×500，0.2m/格，中心化）。直接画到米制新图上会全部堆在原点附近。</p>
 */
function projectNpcs() {
  if (!renderer) return
  renderer.setCharacters(projectNpcCharacters(props.npcs, renderer.bounds, props.selectedRef))
}

// ==================== 相机与交互 ====================

const zoom = (factor) => renderer?.zoom(factor)
const fitSettlement = () => renderer?.fitToSettlement()
const fitMap = () => renderer?.fitToMap()

/** 图层开关（画布内的图层，不影响左侧角色面板）。 */
function toggle(key) {
  layers[key] = !layers[key]
  renderer?.setLayers({ [key]: layers[key] })
}

/** 调试面板发上来的等级过滤（只改画布，不动数据）。 */
function setRoadGrades(next) {
  roadGrades.value = next
  renderer?.setRoadGrades(next)
}

/** 点选要素 → 卡片 + 冒泡给父组件（父组件可据此联动左栏/右栏）。 */
function onPick(feature, point) {
  picked.value = feature || null
  if (feature) emit('pick-feature', feature)
  else emit('pick-empty', point)
}

function clearPick() {
  picked.value = null
  renderer?.setHighlight(null)
}

// ==================== 生命周期 ====================

onMounted(async () => {
  await nextTick()
  if (!hostEl.value) return
  renderer = new WorldMapRenderer(hostEl.value, {
    onPick,
    onView: (v) => emit('view', v),
    onClock: ({ minute, crossedDay }) => {
      const next = clockLabel(minute)
      if (next !== clockText.value) clockText.value = next
      if (crossedDay) emit('day-tick')
    },
    onEditChange: (snap) => session.applyEditSnapshot(snap)
  })
  try {
    await renderer.mount()
  } catch (e) {
    error.value = t('home.map.webglFailed', { message: e?.message || '' })
    return
  }
  if (session.isDisposed()) {
    renderer.destroy()
    renderer = null
    return
  }
  renderer.setNight(props.night)
  await session.load()
})

onBeforeUnmount(() => {
  // 谁创建 Pixi 谁销毁：实例只在这里被销毁，子组件一律不持有它
  session.dispose()
  renderer?.destroy()
  renderer = null
})

watch(
  () => props.projectId,
  () => {
    picked.value = null
    session.resetProject()
    session.load()
  }
)

watch(
  () => props.night,
  (v) => renderer?.setNight(v)
)

watch(
  () => props.selectedRef,
  (v) => {
    if (renderer && renderer.characters.length) renderer.selectCharacter(v)
    else projectNpcs()
  }
)

watch(
  () => props.npcs,
  () => projectNpcs(),
  { deep: false }
)
</script>

<style scoped>
.wm {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 240px;
  overflow: hidden;
  border-radius: var(--radius-lg);
  background: radial-gradient(120% 90% at 50% 40%, #123044 0%, #0b1a24 70%);
  border: 1px solid var(--hm-border-soft, rgba(120, 160, 255, 0.18));
}
.wm-canvas {
  position: absolute;
  inset: 0;
}

/* 顶栏信息 */
.wm-top {
  position: absolute;
  left: 10px;
  top: 10px;
  display: flex;
  gap: 6px;
  align-items: center;
  flex-wrap: wrap;
  pointer-events: none;
  z-index: 2;
}
.wm-title {
  font-weight: 700;
  font-size: var(--fs-subtitle);
  color: #f2f7ff;
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.75);
}
.wm-tag {
  font-size: var(--fs-body-sm);
  padding: 1px 7px;
  border-radius: var(--radius-pill);
  color: #d8e6ff;
  background: rgba(9, 16, 28, 0.62);
  border: 1px solid rgba(140, 175, 255, 0.28);
  backdrop-filter: blur(6px);
}
.wm-tag.is-ai {
  color: #ffe9a8;
  border-color: rgba(255, 212, 92, 0.5);
}
.wm-tag.is-fallback {
  color: #b7c8e6;
}

/* 生成遮罩 */
.wm-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgba(6, 12, 22, 0.72);
  backdrop-filter: blur(3px);
  z-index: 4;
}
.wm-mask-panel {
  width: min(360px, 84%);
  padding: 16px 18px;
  border-radius: var(--radius-md);
  background: rgba(13, 22, 38, 0.94);
  border: 1px solid rgba(140, 175, 255, 0.28);
}
.wm-mask-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: #f2f7ff;
  margin-bottom: 10px;
}
.wm-stages {
  display: flex;
  gap: 6px;
  margin-bottom: 8px;
}
.wm-stage {
  flex: 1;
  text-align: center;
  font-size: var(--fs-body-sm);
  padding: 3px 0;
  border-radius: var(--radius-xs);
  color: #7f93b3;
  background: rgba(255, 255, 255, 0.05);
}
.wm-stage.done {
  color: #9fe0b4;
  background: rgba(82, 214, 138, 0.14);
}
.wm-stage.cur {
  color: #ffe9a8;
  background: rgba(255, 212, 92, 0.18);
}
.wm-bar {
  height: 5px;
  border-radius: var(--radius-xs);
  background: rgba(255, 255, 255, 0.1);
  overflow: hidden;
}
.wm-bar > i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #6fa8ff, #ffd45c);
  transition: width var(--duration-page) var(--ease-standard);
}
.wm-mask-sub {
  margin-top: 7px;
  font-size: var(--fs-body-sm);
  color: #a8bcda;
}
.wm-logs {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.wm-log {
  font-size: var(--fs-meta);
  color: #7f93b3;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 空态 */
.wm-empty {
  position: absolute;
  inset: 0;
  display: grid;
  place-content: center;
  justify-items: center;
  gap: 8px;
  text-align: center;
  padding: 20px;
  z-index: 2;
}
.wm-empty-icon {
  font-size: var(--fs-display);
  opacity: 0.7;
}
.wm-empty-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: #eaf2ff;
}
.wm-empty-desc {
  font-size: var(--fs-meta);
  color: #9db4d4;
  line-height: 1.7;
  max-width: 380px;
}
.wm-loading {
  position: absolute;
  inset: 0;
  display: grid;
  place-content: center;
  font-size: var(--fs-meta);
  color: #9db4d4;
  z-index: 2;
}

/* 错误条 */
.wm-error {
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  bottom: 10px;
  max-width: 76%;
  padding: 6px 10px;
  border-radius: var(--radius-sm);
  font-size: var(--fs-body-sm);
  color: #ffd7d7;
  background: rgba(90, 20, 20, 0.82);
  border: 1px solid rgba(255, 107, 107, 0.5);
  display: flex;
  align-items: center;
  gap: 8px;
  z-index: 5;
}
/* 错误条的关闭按钮复用选中卡的 ✕ 样式（拆分前 .wm-pick-close 是父组件共享类，
   现在卡在子组件里，父组件自己的这个按钮必须保留一份等价规则） */
.wm-pick-close {
  margin-left: auto;
  border: none;
  background: transparent;
  color: #8fa8cc;
  cursor: pointer;
  font-size: var(--fs-meta);
}

/* Phone portrait: the info strip wraps to three rows at 390px wide and runs under the toolbar,
   which now sits in the top-right corner as a two-column block. */
html[data-viewport='phone'] .wm-top {
  left: 8px;
  top: 8px;
  right: 78px;
  gap: 4px;
}
html[data-viewport='phone'] .wm-title {
  font-size: var(--fs-body-sm);
}
html[data-viewport='phone'] .wm-tag {
  font-size: var(--fs-meta);
  padding: 1px 6px;
}
html[data-viewport='phone'] .wm-mask-panel {
  width: min(320px, 92%);
}
</style>
