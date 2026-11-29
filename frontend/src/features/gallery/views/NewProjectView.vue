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
  <AppShell
    mode="global"
    brand-label="HolzynActor"
    :breadcrumb="breadcrumb"
    :show-sidebar="false"
    :show-back="phase === 0"
    back-to="/"
    back-title="返回世界画廊"
  >
    <template #topbar-actions>
      <SettingsButton @click="openSettingsDialog()" />
    </template>

    <div class="create-flow">
      <!-- 一页一头：标题随阶段变化，右侧是这个世界当前的身份（名字/题材） -->
      <PageHeader size="sm" :title="phaseTitle" :desc="phaseDesc">
        <template #actions>
          <span v-if="worldChip" class="cf-chip">{{ worldChip }}</span>
        </template>
      </PageHeader>

      <!-- 阶段导航：只允许回到已经到达过的阶段，不能跳到还没发生的未来 -->
      <nav class="cf-steps tech-card" aria-label="创建阶段">
        <CompactStepper :items="PHASES" :active="phase" clickable label="创建阶段" @select="goPhase" />
        <span class="cf-steps-tip">{{ phaseTip }}</span>
      </nav>

      <!-- 阶段内容 + 右侧档案栏：桌面宽屏用两栏，窄屏自动合并成一栏 -->
      <div class="cf-body" :class="{ 'is-split': phase < 3 }">
        <div class="cf-body-main">
          <!-- 阶段内容：横向淡入，切阶段时不会整页闪白 -->
          <Transition name="cf-swap" mode="out-in">
            <!-- ==================== ① 灵感 ==================== -->
            <section v-if="phase === 0" key="idea" class="cf-section">
              <div class="cf-methods" role="radiogroup" aria-label="创建方式">
                <button
                  v-for="m in METHODS"
                  :key="m.key"
                  type="button"
                  class="cf-method"
                  :class="{ 'is-on': method === m.key }"
                  role="radio"
                  :aria-checked="method === m.key"
                  @click="selectMethod(m.key)"
                >
                  <span class="cf-method-icon"><HIcon :name="m.icon" /></span>
                  <span class="cf-method-body">
                    <span class="cf-method-name">{{ m.name }}</span>
                    <span class="cf-method-desc">{{ m.desc }}</span>
                  </span>
                  <span class="cf-method-check" aria-hidden="true"><HIcon name="Check" /></span>
                </button>
              </div>

              <div class="cf-panel">
                <WorldgenPanel
                  v-if="method === 'worldgen'"
                  ref="worldgenRef"
                  embedded
                  @generated="onGenerated"
                  @open-settings="openSettingsDialog"
                />
                <FileParsePanel
                  v-else-if="method === 'file'"
                  embedded
                  @created="onParsed"
                  @open-settings="openSettingsDialog"
                />
                <template v-else>
                  <div class="cf-manual">
                    <div class="cf-field">
                      <div class="cf-field-label">
                        <span>世界名</span>
                        <span class="cf-field-tip">画廊显示，2-{{ WORLD_NAME_MAX }} 字</span>
                      </div>
                      <el-input
                        v-model="manualForm.name"
                        :maxlength="WORLD_NAME_MAX"
                        show-word-limit
                        clearable
                        placeholder="例：雾隐大陆"
                        @keyup.enter="startManual"
                      />
                    </div>
                    <div class="cf-field">
                      <div class="cf-field-label">
                        <span>题材类型</span>
                        <span class="cf-field-tip">可稍后修改</span>
                      </div>
                      <div class="cf-chips" role="radiogroup" aria-label="题材类型">
                        <button
                          v-for="c in categories"
                          :key="c.code"
                          type="button"
                          class="cf-chip-opt"
                          :class="{ 'is-on': manualForm.genre === c.label }"
                          role="radio"
                          :aria-checked="manualForm.genre === c.label"
                          @click="manualForm.genre = c.label"
                        >
                          {{ c.label }}
                        </button>
                      </div>
                    </div>
                    <div class="cf-field">
                      <div class="cf-field-label">
                        <span>一句话简介</span>
                        <span class="cf-field-tip">可留空</span>
                      </div>
                      <el-input
                        v-model="manualForm.summary"
                        type="textarea"
                        :rows="2"
                        :maxlength="WORLD_SUMMARY_MAX"
                        show-word-limit
                        placeholder="一两句话说明这个世界"
                      />
                    </div>
                  </div>
                  <div class="cf-foot">
                    <span class="cf-foot-tip">设定已想清楚时选这个</span>
                    <el-button type="primary" size="large" :loading="creating" @click="startManual">
                      下一步：填写世界观
                    </el-button>
                  </div>
                </template>
              </div>
            </section>

            <!-- ==================== ② 世界观 ==================== -->
            <section v-else-if="phase === 1" key="world" class="cf-section">
              <div class="cf-panel">
                <div class="cf-meta">
                  <div class="cf-field">
                    <div class="cf-field-label">
                      <span>世界名</span>
                      <span class="cf-field-tip">画廊卡片标题，2-{{ WORLD_NAME_MAX }} 字</span>
                    </div>
                    <div class="cf-inline">
                      <el-input
                        v-model="metaForm.name"
                        :maxlength="WORLD_NAME_MAX"
                        show-word-limit
                        clearable
                        placeholder="给这个世界起个名字"
                      />
                      <el-button :loading="metaLoading" @click="suggestMeta">
                        <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;AI 起名
                      </el-button>
                    </div>
                  </div>
                  <div class="cf-field">
                    <div class="cf-field-label">
                      <span>世界简介</span>
                      <span class="cf-field-tip">画廊卡片上的一两句话</span>
                    </div>
                    <el-input
                      v-model="metaForm.summary"
                      type="textarea"
                      :rows="2"
                      :maxlength="WORLD_SUMMARY_MAX"
                      show-word-limit
                      placeholder="一句话说明设定与冲突"
                    />
                  </div>
                </div>

                <div class="cf-sections">
                  <span class="cf-sections-label">已填写分节</span>
                  <span
                    v-for="s in SECTION_CHECKS"
                    :key="s.key"
                    class="cf-section-pill"
                    :class="{ 'is-on': hasSection(s.key) }"
                    >{{ s.label }}</span
                  >
                  <span class="cf-sections-hint">{{ filledSectionCount }}/6 · 至少 3 个分节非空</span>
                </div>

                <WorldSettingForm
                  :model="worldForm"
                  :project-id="projectId"
                  title="世界观设定"
                  desc="生成的内容已回填，可逐节修改"
                />
              </div>

              <div class="cf-foot cf-foot--sticky">
                <span v-if="metaLoading" class="cf-foot-tip is-busy">AI 起名中…</span>
                <span v-else class="cf-foot-tip">{{ sectionHint }}</span>
                <div class="cf-foot-ops">
                  <el-button size="large" :disabled="saving" @click="goPhase(0)">上一步</el-button>
                  <el-button
                    type="primary"
                    size="large"
                    :loading="saving"
                    :disabled="saving || metaLoading || !metaForm.name.trim()"
                    @click="saveAndNext"
                  >
                    保存并继续
                  </el-button>
                </div>
              </div>
            </section>

            <!-- ==================== ③ 创建参数 ==================== -->
            <section v-else-if="phase === 2" key="plan" class="cf-section">
              <div class="cf-panel">
                <h3 class="cf-h3">这个世界要造多少人</h3>
                <p class="cf-hint">人数越多，AI 耗时与费用越高；之后可在世界里补充。</p>

                <div class="cf-scale">
                  <CountStepper
                    v-model="runOptions.castCount"
                    label="核心角色"
                    :min="3"
                    :max="20"
                    unit="位"
                    :presets="[4, 6, 10, 14]"
                    hint="主角与重要配角"
                    tip="每位单独生成深度档案与角色卡"
                  />
                  <CountStepper
                    v-model="runOptions.npcCount"
                    label="普通居民"
                    :min="0"
                    :max="40"
                    unit="位"
                    :presets="[0, 5, 10, 20]"
                    hint="路人、守卫、商贩等"
                    tip="0 = 不生成居民"
                  />
                </div>

                <h3 class="cf-h3 cf-h3--gap">创建流程</h3>
                <ol class="cf-plan">
                  <li v-for="(stage, i) in INIT_STAGES" :key="stage.key" class="cf-plan-stage">
                    <span class="cf-plan-idx">{{ i + 1 }}</span>
                    <div class="cf-plan-main">
                      <div class="cf-plan-head">
                        <span class="cf-plan-name">{{ stage.name }}</span>
                        <span class="cf-plan-sub">{{ stage.subtitle }}</span>
                      </div>
                      <div class="cf-plan-steps">
                        <span
                          v-for="code in stage.steps"
                          :key="code"
                          class="cf-plan-step"
                          :class="{ 'is-off': !isStepEnabled(code) }"
                        >
                          {{ INIT_STEP_META[code]?.short || code }}
                          <em v-if="INIT_STEP_META[code]?.optional">可选</em>
                        </span>
                      </div>
                    </div>
                    <el-switch
                      v-if="stage.steps.some((c) => INIT_STEP_META[c]?.optional)"
                      :model-value="stageEnabled(stage)"
                      size="small"
                      :disabled="!stage.steps.some((c) => !INIT_STEP_META[c]?.optional)"
                      @update:model-value="(v) => toggleStage(stage, v)"
                    />
                    <span v-else class="cf-plan-always">必做</span>
                  </li>
                </ol>
                <p class="cf-estimate">
                  预计耗时约 <b>{{ estimate.min }}–{{ estimate.max }} 分钟</b>，可随时暂停。
                </p>
              </div>

              <div class="cf-foot cf-foot--sticky">
                <span class="cf-foot-tip">进度与日志在下一页</span>
                <div class="cf-foot-ops">
                  <el-button size="large" @click="goPhase(1)">上一步</el-button>
                  <el-button type="primary" size="large" @click="startCreating">
                    <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;开始创建世界
                  </el-button>
                </div>
              </div>
            </section>

            <!-- ==================== ④ 创建 / 完成 ==================== -->
            <section v-else key="build" class="cf-section">
              <WorldInitConsole
                v-if="projectId"
                ref="initRef"
                :project-id="projectId"
                :world-name="worldName"
                eyebrow="世界创建"
                auto-start
                :initial-options="runOptions"
                @enter-world="enterWorld"
                @completed="onInitCompleted"
              />
            </section>
          </Transition>
        </div>

        <!-- 右侧档案栏：前 3 个阶段常驻，回答「我建的是什么世界、还要多久」 -->
        <aside v-if="phase < 3" class="cf-aside" aria-label="世界档案">
          <section class="cf-aside-card">
            <p class="cf-aside-eyebrow">这个世界</p>
            <h3 class="cf-aside-name">{{ worldName || '还没有名字' }}</h3>
            <dl class="cf-aside-list">
              <div>
                <dt>题材</dt>
                <dd>{{ worldForm.genre || '待定' }}</dd>
              </div>
              <div>
                <dt>分节</dt>
                <dd>{{ filledSectionCount }}/6</dd>
              </div>
              <div>
                <dt>核心角色</dt>
                <dd>{{ runOptions.castCount }} 位</dd>
              </div>
              <div>
                <dt>普通居民</dt>
                <dd>{{ runOptions.npcCount }} 位</dd>
              </div>
              <div>
                <dt>预计耗时</dt>
                <dd>约 {{ estimate.min }}–{{ estimate.max }} 分钟</dd>
              </div>
            </dl>
          </section>

          <section class="cf-aside-card">
            <p class="cf-aside-eyebrow">接下来</p>
            <ol class="cf-aside-steps">
              <li v-for="(p, i) in PHASES" :key="p.key" :class="{ 'is-current': i === phase, 'is-past': i < phase }">
                <span class="cf-aside-step-dot">{{ i < phase ? '✓' : i + 1 }}</span>
                <span class="cf-aside-step-text">
                  <strong>{{ p.title }}</strong>
                  <em>{{ p.desc }}</em>
                </span>
              </li>
            </ol>
          </section>
        </aside>
      </div>

      <!-- 离开确认：正在创建时返回画廊会让用户以为「世界建好了」 -->
      <el-dialog v-model="leaveVisible" title="世界还在创建中" width="420px" align-center :close-on-click-modal="false">
        <p class="cf-leave-text">离开本页会中断后续步骤，当前这一步会在后台跑完。已生成的内容会保留。</p>
        <template #footer>
          <el-button @click="leaveVisible = false">留在这里</el-button>
          <el-button type="primary" @click="confirmLeave">离开并保留进度</el-button>
        </template>
      </el-dialog>
    </div>

    <!-- 全局设置弹窗（项目空间外统一弹窗，零路由依赖） -->
    <GlobalSettingsDialog ref="settingsRef" />
  </AppShell>
</template>

<script setup>
/**
 * 新建世界（一页到底的四阶段向导）。
 *
 * <p><b>为什么收成一页</b>：改前「新建世界」与「世界初始化」是两个页面、三套落库口径——
 * 手动添加自己建项目、创意发散自己建项目再跳详情、文件解析自己建再弹「是否初始化」，
 * 用户根本不知道该走哪条；而且每换一个页面就要重新理解一次「我现在在哪一步」。
 * 现在一条流水线：选方式 → 确认世界观 → 设规模 → 看它把世界造出来 → 进入世界。</p>
 *
 * <p><b>三条路径收口</b>：手动 / 创意发散 / 文件解析最终都落到「同一个 projectId + 同一份
 * {@link WorldSettingForm} + 同一个初始化控制台」。区别只在「世界观从哪来」，
 * 之后的体验完全一致——这是这一版最重要的简化。</p>
 *
 * <p>初始化本身不在这里实现：视图与运行编排分别由 {@link WorldInitConsole} 与
 * {@code useWorldInitRun} 提供，初始化页（/world/:id/init）复用同一套。</p>
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppShell from '@/shared/layout/AppShell.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'
import CompactStepper from '@/shared/components/CompactStepper.vue'
import CountStepper from '@/shared/components/CountStepper.vue'
import SettingsButton from '@/shared/components/SettingsButton.vue'
import GlobalSettingsDialog from '@/features/settings/views/GlobalSettingsDialog.vue'
import WorldSettingForm from '@/shared/components/WorldSettingForm.vue'
import WorldgenPanel from '../components/WorldgenPanel.vue'
import FileParsePanel from '../components/FileParsePanel.vue'
import WorldInitConsole from '@/features/project/init/WorldInitConsole.vue'
import { INIT_STAGES, INIT_STEP_META, estimateMinutes } from '@/features/project/init/stages'
import { DEFAULT_RUN_OPTIONS } from '@/features/project/init/useWorldInitRun'
import { ensureWorldOpen } from '@/shared/worldSession'
import {
  createProject,
  fetchProject,
  fetchWorldSetting,
  saveWorldSetting,
  confirmWorldgenTask,
  fetchWorldOptions,
  suggestWorldMeta,
  suggestWorldMetaFromDraft,
  saveWorldMeta,
  WORLD_NAME_MAX,
  WORLD_SUMMARY_MAX
} from '@/shared/api'

const route = useRoute()
const router = useRouter()

// ==================== 阶段 ====================
/** 四个阶段（顺序即唯一允许的推进方向） */
const PHASES = [
  { key: 'idea', title: '灵感', desc: '选择一种开始方式' },
  { key: 'world', title: '世界观', desc: '确认并修改设定' },
  { key: 'plan', title: '创建', desc: '设定世界规模' },
  { key: 'build', title: '完成', desc: '生成并进入世界' }
]

const PHASE_TITLES = ['新建世界', '确认设定', '世界规模', '世界生成']
const PHASE_DESCS = ['选一种方式开始', '逐节修改后保存', '设定角色与居民数量', '进度与日志在此页']

const phase = ref(0)
/** 已经到达过的最远阶段（阶段导航只能回到这里） */
const maxPhase = ref(0)

const phaseTitle = computed(() => PHASE_TITLES[phase.value])
const phaseDesc = computed(() => PHASE_DESCS[phase.value])
const phaseTip = computed(() => {
  if (phase.value === 3) return '生成中，进度与日志实时更新'
  if (phase.value === 2) return '下一步开始生成'
  if (phase.value === 1) return '保存后仍可在世界详情修改'
  return '第 1 / 4 步'
})

/** 阶段切换：只能回退或前进一步（前进由各自的主按钮推动） */
function goPhase(index) {
  const target = Number(index)
  if (!Number.isFinite(target) || target === phase.value) return
  if (target > maxPhase.value) return
  if (target === 3 && !projectId.value) return
  phase.value = target
}

/** 进入下一阶段（主按钮用） */
function advance() {
  phase.value += 1
  maxPhase.value = Math.max(maxPhase.value, phase.value)
}

// ==================== 创建方式 ====================
const METHODS = [
  { key: 'worldgen', name: '创意发散', icon: 'MagicStick', desc: '写一段创意，生成完整世界观' },
  { key: 'manual', name: '手动填写', icon: 'Edit', desc: '自己写七个分节' },
  { key: 'file', name: '文件解析', icon: 'Upload', desc: '上传 txt / md，AI 拆成分节' }
]

const method = ref('worldgen')
const creating = ref(false)

/** 切换创建方式：已建草稿时明确告知（避免用户以为切换会删掉世界） */
async function selectMethod(key) {
  if (key === method.value) return
  if (projectId.value) {
    try {
      await ElMessageBox.confirm(
        '切换创建方式会丢掉当前未保存的世界观内容；已创建的草稿世界仍会留在画廊里，可稍后删除。',
        '切换创建方式',
        { confirmButtonText: '继续切换', cancelButtonText: '留在当前方式', type: 'warning' }
      )
    } catch (_) {
      return
    }
    resetDraft()
  }
  method.value = key
}

// ==================== 项目与世界 ====================
const projectId = ref(null)
const pendingTaskId = ref(null)
/** 用户手填的世界名（创意发散里填了就不再让 AI 覆盖） */
const preferredName = ref('')
const worldTitle = ref('')

const worldForm = reactive({
  name: '',
  genre: '',
  tone: 'standard',
  era: '',
  geography: '',
  factions: '',
  magicSystem: '',
  culture: '',
  history: '',
  freeText: ''
})
const metaForm = reactive({ name: '', summary: '' })
const manualForm = reactive({ name: '', summary: '', genre: '' })

/** 题材类型可选项（后端枚举的兜底副本：接口失败时下拉仍有东西可选） */
const CATEGORY_FALLBACK = [
  { code: 'qihuan', label: '奇幻' },
  { code: 'kehuan', label: '科幻' },
  { code: 'dushi', label: '都市' },
  { code: 'lishi', label: '历史' },
  { code: 'moshi', label: '末世' },
  { code: 'xianxia', label: '仙侠' },
  { code: 'richang', label: '日常' },
  { code: 'xuanyi', label: '悬疑' }
]
const categories = ref(CATEGORY_FALLBACK)

/** 世界名：以画廊里显示的那个名为准（metaForm），历史草稿名兜底 */
const worldName = computed(() => metaForm.name || worldTitle.value || '')

const saving = ref(false)
const metaLoading = ref(false)
const initRef = ref(null)
const worldgenRef = ref(null)

/** 运行参数（第 3 阶段设定，第 4 阶段交给初始化控制台） */
const runOptions = reactive({ ...DEFAULT_RUN_OPTIONS })

/** 页头右侧的身份标签 */
const worldChip = computed(() => {
  if (!worldName.value) return ''
  const genre = worldForm.genre || ''
  return genre ? `${worldName.value} · ${genre}` : worldName.value
})

const breadcrumb = computed(() => (route.meta?.title || '').replace(' · HolzynActor', '') || '新建世界')

// 全局设置弹窗
const settingsRef = ref(null)
function openSettingsDialog(tab = 'general') {
  settingsRef.value?.open(tab)
}

/** 清空草稿引用（不删库：草稿世界留在画廊，用户自己决定去留） */
function resetDraft() {
  projectId.value = null
  pendingTaskId.value = null
  preferredName.value = ''
  worldTitle.value = ''
  Object.keys(worldForm).forEach((k) => {
    worldForm[k] = ''
  })
  worldForm.tone = 'standard'
  metaForm.name = ''
  metaForm.summary = ''
  maxPhase.value = 0
  phase.value = 0
}

// ==================== ① 手动 ====================
async function startManual() {
  if (!manualForm.name.trim()) {
    ElMessage.warning('先给这个世界起个名字')
    return
  }
  creating.value = true
  try {
    const p = await createProject({
      name: manualForm.name.trim().slice(0, WORLD_NAME_MAX),
      summary: manualForm.summary.trim() || ''
    })
    projectId.value = p.id
    worldTitle.value = p.name || manualForm.name.trim()
    metaForm.name = worldTitle.value.slice(0, WORLD_NAME_MAX)
    metaForm.summary = manualForm.summary.trim()
    worldForm.name = metaForm.name
    worldForm.genre = manualForm.genre || ''
    await ensureWorldOpen(p.id)
    advance()
  } catch (e) {
    ElMessage.error(e.message || '创建世界失败')
  } finally {
    creating.value = false
  }
}

// ==================== ② 文件解析 ====================
async function onParsed(payload) {
  if (!payload?.projectId) return
  projectId.value = payload.projectId
  worldTitle.value = payload.worldName || payload.projectName || '未命名世界'
  await loadSetting()
  advance()
  ElMessage.success('文件已解析，世界观已载入')
}

/** 读回项目与既有世界观（文件解析 / 回退重进时用） */
async function loadSetting() {
  if (!projectId.value) return
  try {
    const [p, w] = await Promise.all([
      fetchProject(projectId.value).catch(() => null),
      fetchWorldSetting(projectId.value).catch(() => null)
    ])
    if (w) {
      Object.keys(worldForm).forEach((k) => {
        worldForm[k] = w[k] == null ? '' : String(w[k])
      })
    }
    if (!worldForm.tone) worldForm.tone = 'standard'
    metaForm.name = (p?.name || w?.name || '').slice(0, WORLD_NAME_MAX)
    metaForm.summary = p?.summary || ''
  } catch (_) {
    /* 读不到就让用户手填 */
  }
}

// ==================== ③ 创意发散回填 ====================
/**
 * 世界观分节的字符上限（与表单 maxlength、后端校验、世界库列宽同源）。
 *
 * <p>AI 生成的「时代」经常写成半句话，直接塞进表单再保存会被后端 400 拒绝，
 * 而界面只会弹一句「保存失败」——所以回填时先按上限截断，尽量断在句读处。</p>
 */
const WORLD_FIELD_MAX = {
  name: 100,
  era: 50,
  geography: 5000,
  factions: 5000,
  magicSystem: 5000,
  culture: 5000,
  history: 5000,
  freeText: 5000
}

function clampText(raw, max) {
  const s = String(raw ?? '').trim()
  if (!max || s.length <= max) return s
  const cut = s.slice(0, max)
  const lastBreak = Math.max(cut.lastIndexOf('。'), cut.lastIndexOf('；'), cut.lastIndexOf('，'), cut.lastIndexOf('、'))
  return lastBreak >= max * 0.6 ? cut.slice(0, lastBreak) : cut
}

/** 创意发散完成：回填分节 → 决定世界名 → 进入第 2 阶段 */
async function onGenerated(payload) {
  if (!payload?.projectId) return
  projectId.value = payload.projectId
  pendingTaskId.value = payload.taskId || null
  preferredName.value = (payload.preferredName || '').trim()
  const secs = payload.sections || {}
  Object.keys(worldForm).forEach((k) => {
    if (k === 'name' || secs[k] == null) return
    worldForm[k] = clampText(secs[k], WORLD_FIELD_MAX[k])
  })
  worldTitle.value = payload.projectName || '未命名世界'
  metaForm.name = ''
  metaForm.summary = ''
  advance()
  if (preferredName.value) {
    // 用户自己起过名：直接用，不再让 AI 覆盖（这是明确的用户意图）
    metaForm.name = preferredName.value.slice(0, WORLD_NAME_MAX)
    worldForm.name = metaForm.name
    ElMessage.success('世界观已生成并回填')
    await fillMetaSummary(secs)
  } else {
    ElMessage.success('世界观已生成，AI 起名中')
    await fillMetaFromDraft(secs)
  }
}

/** 让 AI 读「已落库的设定」起名 + 写简介 */
function draftOf(secs = {}) {
  const pick = (k) => secs[k] || worldForm[k] || ''
  return {
    genre: pick('genre'),
    tone: worldForm.tone || '',
    era: pick('era'),
    geography: pick('geography'),
    factions: pick('factions'),
    magicSystem: pick('magicSystem'),
    culture: pick('culture'),
    history: pick('history'),
    freeText: pick('freeText')
  }
}

/** 读草稿起名（设定还没 confirm 落库时走这条；name 留空避免 AI 回声拼接名） */
async function fillMetaFromDraft(secs) {
  metaLoading.value = true
  try {
    const out = await suggestWorldMetaFromDraft(draftOf(secs))
    if (out?.name) {
      metaForm.name = String(out.name).slice(0, WORLD_NAME_MAX)
      worldForm.name = metaForm.name
      worldTitle.value = metaForm.name
    }
    if (out?.summary) metaForm.summary = String(out.summary).slice(0, WORLD_SUMMARY_MAX)
    ElMessage.success('已生成名称与简介')
  } catch (e) {
    ElMessage.warning(e.message || 'AI 起名失败，请手动填写世界名')
  } finally {
    metaLoading.value = false
  }
}

/** 只补简介（用户已手填名字时用，避免把名字也交给 AI） */
async function fillMetaSummary(secs) {
  if (metaForm.summary) return
  metaLoading.value = true
  try {
    const out = await suggestWorldMetaFromDraft(draftOf(secs))
    if (out?.summary) metaForm.summary = String(out.summary).slice(0, WORLD_SUMMARY_MAX)
  } catch (_) {
    /* 简介是可选信息，失败不打扰用户 */
  } finally {
    metaLoading.value = false
  }
}

/** 手动触发 AI 起名（第 2 阶段按钮） */
async function suggestMeta() {
  if (!projectId.value) return
  metaLoading.value = true
  try {
    let out = null
    try {
      out = await suggestWorldMeta(projectId.value)
    } catch (e) {
      // 世界观还没落库时后端会 400：退到「草稿起名」，用表单里已填的设定去问
      const draft = draftOf()
      if (!Object.values(draft).some((v) => String(v || '').trim())) throw e
      out = await suggestWorldMetaFromDraft(draft)
    }
    if (out?.name) {
      metaForm.name = String(out.name).slice(0, WORLD_NAME_MAX)
      worldForm.name = metaForm.name
    }
    if (out?.summary) metaForm.summary = String(out.summary).slice(0, WORLD_SUMMARY_MAX)
    ElMessage.success('已生成建议')
  } catch (e) {
    ElMessage.error(e.message || 'AI 起名失败')
  } finally {
    metaLoading.value = false
  }
}

/** 世界名与「世界观名称」是同一个东西：这里单向同步，避免两处输入框各写各的 */
watch(
  () => metaForm.name,
  (v) => {
    worldForm.name = String(v || '').trim()
  }
)

// ==================== 分节完成度 ====================
const SECTION_CHECKS = [
  { key: 'geography', label: '地理' },
  { key: 'factions', label: '势力' },
  { key: 'magicSystem', label: '规则' },
  { key: 'culture', label: '文化' },
  { key: 'history', label: '历史' },
  { key: 'freeText', label: '补充' }
]

function hasSection(key) {
  return String(worldForm[key] || '').trim().length > 0
}

const filledSectionCount = computed(() => SECTION_CHECKS.filter((s) => hasSection(s.key)).length)

const sectionHint = computed(() => {
  if (filledSectionCount.value >= 3) return '可以保存了'
  return `还差 ${3 - filledSectionCount.value} 个分节`
})

// ==================== 保存并进入第 3 阶段 ====================
async function saveAndNext() {
  if (!projectId.value) {
    ElMessage.warning('还没有创建世界，请回到第 1 阶段')
    return
  }
  if (!metaForm.name.trim()) {
    ElMessage.warning('请先填写世界名')
    return
  }
  saving.value = true
  try {
    // 创意发散：先让后端把 6 维产物落库（保留地点合并逻辑），再用用户改后的表单覆盖
    if (pendingTaskId.value) {
      await confirmWorldgenTask(pendingTaskId.value)
      pendingTaskId.value = null
    }
    // 世界观写在**世界库**里：必须先把这个世界挂载起来，否则写到错误的数据源
    await ensureWorldOpen(projectId.value)
    const finalName = metaForm.name.trim().slice(0, WORLD_NAME_MAX)
    const payload = { ...worldForm, name: worldForm.name?.trim() || finalName }
    Object.keys(payload).forEach((k) => {
      if (WORLD_FIELD_MAX[k]) payload[k] = clampText(payload[k], WORLD_FIELD_MAX[k])
    })
    await saveWorldSetting(projectId.value, payload)
    await saveWorldMeta(projectId.value, { name: finalName, summary: metaForm.summary || '' })
    worldForm.name = finalName
    worldTitle.value = finalName
    ElMessage.success('世界观已保存')
    advance()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

// ==================== 第 3 阶段：规模 ====================
/** 某阶段是否全部启用（用于阶段级开关） */
function stageEnabled(stage) {
  return stage.steps.every((code) => isStepEnabled(code))
}

/** 单个步骤是否启用（可选步骤由 runOptions 的四个开关决定） */
function isStepEnabled(code) {
  switch (code) {
    case 'family':
      return runOptions.includeFamily
    case 'world_map':
      return runOptions.includeMap
    case 'macro':
      return runOptions.includeMacro
    case 'knowledge':
      return runOptions.includeKnowledge
    default:
      return true
  }
}

/** 阶段级开关：把该阶段里的全部可选步骤一起打开/关闭（必需步骤不受影响） */
function toggleStage(stage, enabled) {
  stage.steps.forEach((code) => {
    if (!INIT_STEP_META[code]?.optional) return
    if (code === 'family') runOptions.includeFamily = enabled
    if (code === 'world_map') runOptions.includeMap = enabled
    if (code === 'macro') runOptions.includeMacro = enabled
    if (code === 'knowledge') runOptions.includeKnowledge = enabled
  })
}

const estimate = computed(() =>
  estimateMinutes({
    castCount: runOptions.castCount,
    npcCount: runOptions.npcCount,
    includeFamily: runOptions.includeFamily,
    includeMap: runOptions.includeMap,
    includeMacro: runOptions.includeMacro,
    includeKnowledge: runOptions.includeKnowledge
  })
)

/** 开始创建：进入第 4 阶段，由控制台挂载后自动开跑 */
function startCreating() {
  if (!projectId.value) {
    ElMessage.warning('还没有创建世界')
    return
  }
  advance()
}

// ==================== 第 4 阶段 ====================
function enterWorld() {
  if (!projectId.value) return
  router.push(`/world/${projectId.value}/sandbox`)
}

function onInitCompleted() {
  ElMessage.success('世界已创建完成')
}

// ==================== 离开保护 ====================
const leaveVisible = ref(false)
let pendingLeave = null
/** 用户确认离开后放行一次，避免守卫再次弹窗形成循环 */
let bypassLeave = false

onBeforeRouteLeave((to) => {
  if (bypassLeave) return true
  const consoleState = initRef.value?.state
  const busy = consoleState?.running?.value
  if (!busy) return true
  pendingLeave = to
  leaveVisible.value = true
  return false
})

function confirmLeave() {
  leaveVisible.value = false
  bypassLeave = true
  const to = pendingLeave
  pendingLeave = null
  if (to) router.push(to.fullPath)
}

onMounted(async () => {
  // 从画廊「导入世界包」等入口带着 name 进来时，直接落在手动创建方式上
  if (route.query?.name) {
    manualForm.name = String(route.query.name).slice(0, WORLD_NAME_MAX)
    method.value = 'manual'
  }
  // 题材清单以后端枚举为准（前端副本只用于接口不可用时兜底）
  try {
    const opt = await fetchWorldOptions()
    if (opt?.categories?.length) categories.value = opt.categories
  } catch (_) {
    /* 保留兜底清单 */
  }
})

onBeforeUnmount(() => {
  pendingLeave = null
})
</script>

<style scoped>
.create-flow {
  width: 100%;
  max-width: var(--page-w-content, 1200px);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  /* 撑满外壳内容区：卡片底边贴到可用高度最低处，页面本身不再出现纵向滚动 */
  height: 100%;
  min-height: 0;
}

/* 页头：本页是"新建"入口，标题比常规子页更大一档（桌面 28px 级） */
.create-flow :deep(.ph-main) {
  flex: 1;
  min-width: 0;
}
.create-flow :deep(.page-title) {
  font-size: 1.75rem;
  letter-spacing: -0.01em;
}
.create-flow :deep(.page-desc) {
  max-width: none;
}

/* 主体两栏：左内容 / 右世界档案（窄屏合并）
   高度按「剩余空间」分配：两栏同为一行、底部对齐，不再各自按内容高度收边 */
.cf-body {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
}
.cf-body.is-split {
  display: grid;
  grid-template-columns: minmax(0, 2.75fr) minmax(240px, 1fr);
  grid-template-rows: minmax(0, 1fr);
  gap: 14px;
  align-items: stretch;
  min-height: 0;
}
.cf-body-main {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
}

.cf-aside {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
  height: 100%;
}
.cf-aside-card {
  flex: 1 1 0;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
}
.cf-aside-eyebrow {
  margin: 0 0 6px;
  font-size: 0.72rem;
  letter-spacing: 0.08em;
  color: var(--text-tertiary);
}
.cf-aside-name {
  margin: 0 0 10px;
  font-size: 1.02rem;
  font-weight: 700;
  color: var(--text-primary);
  word-break: break-word;
}
.cf-aside-list {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.cf-aside-list > div {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
}
.cf-aside-list dt {
  font-size: 0.78rem;
  color: var(--text-tertiary);
}
.cf-aside-list dd {
  margin: 0;
  font-size: 0.8rem;
  color: var(--text-regular);
  font-variant-numeric: tabular-nums;
}

.cf-aside-steps {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 9px;
}
.cf-aside-steps li {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}
.cf-aside-step-dot {
  flex: 0 0 auto;
  width: 18px;
  height: 18px;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid var(--border-l2);
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  font-size: 0.68rem;
  font-weight: 700;
}
.cf-aside-steps li.is-current .cf-aside-step-dot {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast, #fff);
}
.cf-aside-steps li.is-past .cf-aside-step-dot {
  border-color: color-mix(in srgb, var(--state-success) 45%, transparent);
  background: var(--state-success-bg);
  color: var(--state-success);
}
.cf-aside-step-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.cf-aside-step-text strong {
  font-size: 0.8rem;
  font-weight: 600;
  color: var(--text-primary);
}
.cf-aside-steps li.is-current .cf-aside-step-text strong {
  color: var(--accent-text);
}
.cf-aside-step-text em {
  font-style: normal;
  font-size: 0.72rem;
  color: var(--text-tertiary);
}

/* 页头右侧：世界身份标签 */
.cf-chip {
  display: inline-flex;
  align-items: center;
  max-width: 260px;
  padding: 4px 12px;
  border-radius: 999px;
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  font-size: 0.78rem;
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 阶段导航条 */
.cf-steps {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 10px 16px;
  flex-wrap: wrap;
}
.cf-steps-tip {
  margin-left: auto;
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

/* 阶段内容：与右侧档案同高，卡片吃满剩余高度（内容不足时留白在卡内） */
.cf-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
  flex: 1 1 auto;
  min-height: 0;
}

/* 创建方式：三张大卡，选中态用边框 + 勾，不用大面积高饱和填充 */
.cf-methods {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.cf-method {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 16px;
  text-align: left;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
  cursor: pointer;
  transition:
    border-color 0.18s ease,
    box-shadow 0.18s ease,
    transform 0.18s ease;
}
.cf-method:hover {
  border-color: var(--border-l2);
}
.cf-method:active {
  transform: scale(0.995);
}
.cf-method.is-on {
  border-color: var(--accent-border);
  box-shadow: 0 0 0 3px var(--accent-softer);
}
.cf-method:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.cf-method-icon {
  flex: 0 0 auto;
  width: 34px;
  height: 34px;
  display: inline-grid;
  place-items: center;
  border-radius: 10px;
  background: var(--accent-soft);
  color: var(--accent-text);
}
.cf-method-icon :deep(svg) {
  width: 18px;
  height: 18px;
}
.cf-method-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.cf-method-name {
  font-size: 0.92rem;
  font-weight: 700;
  color: var(--text-primary);
}
.cf-method-desc {
  font-size: 0.78rem;
  line-height: 1.6;
  color: var(--text-tertiary);
}
.cf-method-check {
  position: absolute;
  top: 12px;
  right: 12px;
  width: 18px;
  height: 18px;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  background: var(--accent);
  color: var(--accent-contrast, #fff);
  opacity: 0;
  transform: scale(0.8);
  transition:
    opacity 0.18s ease,
    transform 0.18s ease;
}
.cf-method-check :deep(svg) {
  width: 11px;
  height: 11px;
}
.cf-method.is-on .cf-method-check {
  opacity: 1;
  transform: none;
}

/* 面板容器：把内容收在一张实底卡里，避免文字压在动态背景上。
   卡片撑满剩余高度，内容超高时在卡内滚动（页面不滚动） */
.cf-panel {
  display: flex;
  flex-direction: column;
  gap: 18px;
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 18px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
}

/* 手动填写 */
.cf-manual {
  display: flex;
  flex-direction: column;
  gap: 16px;
  flex: 1 1 auto;
  min-height: 0;
}
/* 卡内操作条贴到卡底：卡片撑高后按钮不悬在中间 */
.cf-panel > .cf-foot {
  margin-top: auto;
}
/* 创意发散 / 文件解析面板同样吃满卡片高度（内部日志区自己撑开） */
.cf-panel :deep(.worldgen-panel),
.cf-panel :deep(.file-parse-panel) {
  flex: 1 1 auto;
  min-height: 0;
}

.cf-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}
.cf-field-label {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.cf-field-label > span:first-child {
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--text-primary);
}
.cf-field-tip {
  font-size: 0.74rem;
  color: var(--text-tertiary);
}
.cf-inline {
  display: flex;
  align-items: center;
  gap: 10px;
}

/* 题材胶囊（与创意发散面板同一视觉语言） */
.cf-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.cf-chip-opt {
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  color: var(--text-secondary);
  font-size: 0.82rem;
  padding: 5px 15px;
  border-radius: 999px;
  cursor: pointer;
  transition:
    color 0.16s ease,
    border-color 0.16s ease,
    background 0.16s ease,
    transform 0.16s ease;
}
.cf-chip-opt:hover {
  color: var(--text-primary);
  border-color: var(--border-l2);
}
.cf-chip-opt:active {
  transform: scale(0.96);
}
.cf-chip-opt.is-on {
  color: var(--accent-text);
  border-color: var(--accent-border);
  background: var(--accent-soft);
  font-weight: 600;
}
.cf-chip-opt:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

/* 第 2 阶段：世界名/简介 + 分节完成度 */
.cf-meta {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.cf-sections {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--bg-layer-2);
}
.cf-sections-label {
  font-size: 0.76rem;
  color: var(--text-secondary);
  font-weight: 600;
}
.cf-section-pill {
  font-size: 0.74rem;
  padding: 2px 9px;
  border-radius: 999px;
  color: var(--text-tertiary);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
}
.cf-section-pill.is-on {
  color: var(--state-success);
  border-color: color-mix(in srgb, var(--state-success) 35%, transparent);
}
.cf-sections-hint {
  margin-left: auto;
  font-size: 0.74rem;
  color: var(--text-tertiary);
}

/* 第 3 阶段：规模 + 流程 */
.cf-h3 {
  margin: 0;
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--text-primary);
}
.cf-h3--gap {
  margin-top: 6px;
}
.cf-hint {
  margin: 4px 0 0;
  font-size: 0.8rem;
  color: var(--text-tertiary);
  line-height: 1.65;
}
.cf-scale {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 12px;
}

.cf-plan {
  list-style: none;
  margin: 10px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}
.cf-plan-stage {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 2px;
  border-bottom: 1px solid var(--border-l1);
}
.cf-plan-stage:last-child {
  border-bottom: none;
}
.cf-plan-idx {
  flex: 0 0 auto;
  width: 24px;
  height: 24px;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  font-size: 0.74rem;
  font-weight: 700;
}
.cf-plan-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.cf-plan-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.cf-plan-name {
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-primary);
}
.cf-plan-sub {
  font-size: 0.74rem;
  color: var(--text-tertiary);
}
.cf-plan-steps {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.cf-plan-step {
  font-size: 0.72rem;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border-radius: 999px;
  padding: 1px 8px;
  transition: opacity 0.16s ease;
}
.cf-plan-step em {
  font-style: normal;
  color: var(--text-tertiary);
  margin-left: 4px;
}
.cf-plan-step.is-off {
  opacity: 0.4;
  text-decoration: line-through;
}
.cf-plan-always {
  flex: 0 0 auto;
  font-size: 0.74rem;
  color: var(--text-tertiary);
}
.cf-estimate {
  margin: 14px 0 0;
  font-size: 0.8rem;
  color: var(--text-secondary);
  line-height: 1.7;
}
.cf-estimate b {
  color: var(--accent-text);
}

/* 底部操作条：贴在内容底部。窄屏时主体区是滚动容器，吸底条必须是实底——
   规范禁止在滚动容器上用 backdrop-filter，半透明会让下面的正文透上来 */
.cf-foot {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  padding: 4px 2px;
}
.cf-foot--sticky {
  position: sticky;
  bottom: 0;
  padding: 12px 14px;
  border-radius: var(--radius-md, 12px);
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
}
.cf-foot-tip {
  font-size: 0.78rem;
  color: var(--text-tertiary);
  line-height: 1.6;
}
.cf-foot-tip.is-busy {
  color: var(--accent-text);
}
.cf-foot-ops {
  margin-left: auto;
  display: flex;
  gap: 10px;
}

/* 离开确认文案 */
.cf-leave-text {
  margin: 0;
  font-size: 0.86rem;
  line-height: 1.75;
  color: var(--text-regular);
}

/* 阶段切换动效：只做位移 + 透明度，降级后无动画 */
.cf-swap-enter-active,
.cf-swap-leave-active {
  transition:
    opacity 0.2s ease,
    transform 0.24s cubic-bezier(0.22, 0.8, 0.3, 1);
}
.cf-swap-enter-from {
  opacity: 0;
  transform: translateY(8px);
}
.cf-swap-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

/* 窄屏：两栏合并成单列，卡片恢复「内容高度」，纵向滚动交给主体区（外壳仍不滚动）。
   必须写在这里（基础规则之后）：同权重下后写者生效，写在前面的媒体查询会被
   .cf-section / .cf-panel 的 flex 与 overflow 覆盖，窄屏就会出现卡内二次滚动。 */
@media (max-width: 900px) {
  .cf-body {
    overflow-y: auto;
  }
  /* 栅格换成纵向 flex：两栏各自按内容高度排，撑开主体区由它滚动，
     不会再出现「格子被压扁 → 卡内二次滚动」 */
  .cf-body.is-split {
    display: flex;
    flex-direction: column;
    grid-template-columns: none;
    grid-template-rows: none;
  }
  .cf-body-main {
    flex: 0 0 auto;
  }
  .cf-aside {
    flex: 0 0 auto;
    height: auto;
    flex-direction: row;
    flex-wrap: wrap;
  }
  .cf-aside-card {
    flex: 1 1 240px;
    min-height: 0;
    overflow: visible;
  }
  .cf-section {
    flex: 0 0 auto;
  }
  .cf-panel {
    flex: 0 0 auto;
    overflow: visible;
  }
  .cf-manual {
    flex: 0 0 auto;
  }
  .cf-methods {
    grid-template-columns: 1fr;
  }
  .cf-scale {
    grid-template-columns: 1fr;
  }
  .cf-steps-tip {
    display: none;
  }
}

/* 手机竖屏：底部操作条从「提示 + 右侧按钮」改成「提示在上、按钮铺满」，
   否则 390px 下两颗中文按钮会把提示文字挤成两行、按钮还剩半截 */
@media (max-width: 560px) {
  .cf-foot {
    flex-direction: column;
    align-items: stretch;
    gap: 10px;
  }
  .cf-foot-ops {
    margin-left: 0;
  }
  .cf-foot-ops :deep(.el-button) {
    flex: 1 1 0;
    margin-left: 0;
  }
  .cf-foot > :deep(.el-button) {
    width: 100%;
  }
  .cf-inline {
    flex-wrap: wrap;
  }
  .cf-inline :deep(.el-input) {
    flex: 1 1 100%;
  }
  .cf-field-label {
    flex-direction: column;
    gap: 2px;
  }
  .cf-sections-hint {
    margin-left: 0;
    flex-basis: 100%;
  }
  .cf-plan-stage {
    align-items: flex-start;
  }
}

@media (prefers-reduced-motion: reduce) {
  .cf-swap-enter-active,
  .cf-swap-leave-active {
    transition: none;
  }
  .cf-method,
  .cf-method-check,
  .cf-plan-step {
    transition: none;
  }
}
</style>
