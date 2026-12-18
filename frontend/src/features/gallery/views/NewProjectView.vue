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
    :back-title="t('gallery.newWorld.back')"
  >
    <div class="create-flow">
      <!-- One header only: the question of this stage on the left, progress on the right, so
           "where am I" and "what does this step ask" are read in one glance. -->
      <header class="cf-head">
        <div class="cf-head-main">
          <div class="cf-head-title-line">
            <h1 class="page-title">{{ phaseTitle }}</h1>
            <span v-if="worldChip" class="cf-chip">{{ worldChip }}</span>
          </div>
          <p class="cf-head-desc">{{ phaseDesc }}</p>
        </div>
        <div class="cf-head-side">
          <CompactStepper
            :items="phases"
            :active="phase"
            clickable
            :label="t('gallery.newWorld.stagesAria')"
            @select="goPhase"
          />
          <span class="cf-head-tip">{{ phaseTip }}</span>
        </div>
      </header>

      <!-- Stage content plus the right rail: two columns on desktop, one on narrow screens -->
      <div class="cf-body" :class="{ 'is-split': phase < 4 }">
        <div class="cf-body-main">
          <!-- Stage content: horizontal fade so switching stages does not flash the whole page -->
          <Transition name="cf-swap" mode="out-in">
            <!-- Stage 1: world mode, fixed for the lifetime of the world -->
            <section v-if="phase === 0" key="mode" class="cf-section">
              <div class="cf-panel">
                <h3 class="cf-h3">{{ t('gallery.newWorld.mode.title') }}</h3>
                <p class="cf-hint">{{ t('gallery.newWorld.mode.desc') }}</p>
                <div class="cf-modes" role="radiogroup" :aria-label="t('gallery.newWorld.mode.aria')">
                  <button
                    v-for="m in modeCards"
                    :key="m.code"
                    type="button"
                    class="cf-mode"
                    :class="{ 'is-on': worldMode === m.code }"
                    role="radio"
                    :aria-checked="worldMode === m.code"
                    @click="worldMode = m.code"
                  >
                    <span class="cf-mode-head">
                      <span class="cf-mode-name">{{ m.label }}</span>
                      <span class="cf-mode-badge">{{ m.badge }}</span>
                    </span>
                    <span class="cf-mode-summary">{{ m.summary }}</span>
                    <span class="cf-mode-list">
                      <span v-for="line in m.points" :key="line" class="cf-mode-point">{{ line }}</span>
                    </span>
                    <span class="cf-mode-check" aria-hidden="true"><HIcon name="Check" /></span>
                  </button>
                </div>
              </div>
              <!-- Action first, explanation after: the button is the shortest path to the
                   goal, so it leads and the sentence explains what pressing it commits to. -->
              <div class="cf-foot">
                <el-button type="primary" size="large" @click="advance">{{
                  t('gallery.newWorld.mode.start')
                }}</el-button>
                <span class="cf-foot-tip">{{ modeTip }}</span>
              </div>
            </section>

            <!-- Stage 2: idea, one of three starting points -->
            <section v-else-if="phase === 1" key="idea" class="cf-section">
              <div class="cf-methods" role="radiogroup" :aria-label="t('gallery.newWorld.method.aria')">
                <button
                  v-for="m in methods"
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
                  :world-mode="worldMode"
                  @generated="onGenerated"
                  @open-settings="openSettings"
                />
                <FileParsePanel
                  v-else-if="method === 'file'"
                  embedded
                  :world-mode="worldMode"
                  @created="onParsed"
                  @open-settings="openSettings"
                />
                <template v-else>
                  <div class="cf-manual">
                    <div class="cf-field">
                      <div class="cf-field-label">
                        <span>{{ t('gallery.newWorld.manual.name') }}</span>
                        <span class="cf-field-tip">{{
                          t('gallery.newWorld.manual.nameTip', { max: WORLD_NAME_MAX })
                        }}</span>
                      </div>
                      <el-input
                        v-model="manualForm.name"
                        :maxlength="WORLD_NAME_MAX"
                        show-word-limit
                        clearable
                        :placeholder="t('gallery.newWorld.manual.namePlaceholder')"
                        @keyup.enter="startManual"
                      />
                    </div>
                    <div class="cf-field">
                      <div class="cf-field-label">
                        <span>{{ t('gallery.newWorld.manual.genre') }}</span>
                        <span class="cf-field-tip">{{ t('gallery.newWorld.manual.genreTip') }}</span>
                      </div>
                      <div class="cf-chips" role="radiogroup" :aria-label="t('gallery.newWorld.manual.genreAria')">
                        <button
                          v-for="c in categories"
                          :key="c.code"
                          type="button"
                          class="cf-chip-opt"
                          :class="{ 'is-on': manualForm.genre === c.code }"
                          role="radio"
                          :aria-checked="manualForm.genre === c.code"
                          @click="manualForm.genre = c.code"
                        >
                          {{ genreLabel(c.code) }}
                        </button>
                      </div>
                    </div>
                    <div class="cf-field">
                      <div class="cf-field-label">
                        <span>{{ t('gallery.newWorld.manual.summary') }}</span>
                        <span class="cf-field-tip">{{ t('gallery.newWorld.manual.summaryTip') }}</span>
                      </div>
                      <el-input
                        v-model="manualForm.summary"
                        type="textarea"
                        :rows="2"
                        :maxlength="WORLD_SUMMARY_MAX"
                        show-word-limit
                        :placeholder="t('gallery.newWorld.manual.summaryPlaceholder')"
                      />
                    </div>
                  </div>
                  <div class="cf-foot">
                    <el-button type="primary" size="large" :loading="creating" @click="startManual">
                      {{ t('gallery.newWorld.manual.next') }}
                    </el-button>
                    <span class="cf-foot-tip">{{ t('gallery.newWorld.manual.foot') }}</span>
                  </div>
                </template>
              </div>
            </section>

            <!-- Stage 3: world setting, every section editable before saving -->
            <section v-else-if="phase === 2" key="world" class="cf-section">
              <div class="cf-panel">
                <div class="cf-meta">
                  <div class="cf-field">
                    <div class="cf-field-label">
                      <span>{{ t('gallery.newWorld.meta.name') }}</span>
                      <span class="cf-field-tip">{{
                        t('gallery.newWorld.meta.nameTip', { max: WORLD_NAME_MAX })
                      }}</span>
                    </div>
                    <div class="cf-inline">
                      <el-input
                        v-model="metaForm.name"
                        :maxlength="WORLD_NAME_MAX"
                        show-word-limit
                        clearable
                        :placeholder="t('gallery.newWorld.meta.namePlaceholder')"
                      />
                      <el-button :loading="metaLoading" @click="suggestMeta">
                        <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('gallery.newWorld.meta.suggest') }}
                      </el-button>
                    </div>
                  </div>
                  <div class="cf-field">
                    <div class="cf-field-label">
                      <span>{{ t('gallery.newWorld.meta.summary') }}</span>
                      <span class="cf-field-tip">{{ t('gallery.newWorld.meta.summaryTip') }}</span>
                    </div>
                    <el-input
                      v-model="metaForm.summary"
                      type="textarea"
                      :rows="2"
                      :maxlength="WORLD_SUMMARY_MAX"
                      show-word-limit
                      :placeholder="t('gallery.newWorld.meta.summaryPlaceholder')"
                    />
                  </div>
                </div>

                <div class="cf-sections">
                  <span class="cf-sections-label">{{ t('gallery.newWorld.meta.sections') }}</span>
                  <span
                    v-for="key in SECTION_CHECKS"
                    :key="key"
                    class="cf-section-pill"
                    :class="{ 'is-on': hasSection(key) }"
                    >{{ t(`gallery.newWorld.meta.section.${key}`) }}</span
                  >
                  <span class="cf-sections-hint">
                    {{ t('gallery.newWorld.meta.sectionsHint', { filled: filledSectionCount }) }}
                  </span>
                </div>

                <WorldSettingForm
                  :model="worldForm"
                  :project-id="projectId"
                  :title="t('gallery.newWorld.meta.formTitle')"
                  :desc="t('gallery.newWorld.meta.formDesc')"
                />
              </div>

              <div class="cf-foot cf-foot--sticky">
                <div class="cf-foot-ops">
                  <el-button size="large" :disabled="saving" @click="goPhase(0)">
                    {{ t('gallery.newWorld.meta.previous') }}
                  </el-button>
                  <el-button
                    type="primary"
                    size="large"
                    :loading="saving"
                    :disabled="saving || metaLoading || !metaForm.name.trim()"
                    @click="saveAndNext"
                  >
                    {{ t('gallery.newWorld.meta.saveNext') }}
                  </el-button>
                </div>
                <span v-if="metaLoading" class="cf-foot-tip is-busy">{{ t('gallery.newWorld.meta.suggesting') }}</span>
                <span v-else class="cf-foot-tip">{{ sectionHint }}</span>
              </div>
            </section>

            <!-- Stage 4: setup scale and pipeline switches -->
            <section v-else-if="phase === 3" key="plan" class="cf-section">
              <div class="cf-panel">
                <h3 class="cf-h3">{{ t('gallery.newWorld.scale.title') }}</h3>
                <p class="cf-hint">{{ t('gallery.newWorld.scale.desc') }}</p>

                <div class="cf-scale">
                  <CountStepper
                    v-model="runOptions.castCount"
                    :label="t('gallery.newWorld.scale.cast')"
                    :min="3"
                    :max="20"
                    :unit="t('gallery.newWorld.scale.unit')"
                    :presets="[4, 6, 10, 14]"
                    :hint="t('gallery.newWorld.scale.castHint')"
                    :tip="t('gallery.newWorld.scale.castTip')"
                  />
                  <CountStepper
                    v-model="runOptions.npcCount"
                    :label="t('gallery.newWorld.scale.npc')"
                    :min="1"
                    :max="40"
                    :unit="t('gallery.newWorld.scale.unit')"
                    :presets="[1, 5, 10, 20]"
                    :hint="t('gallery.newWorld.scale.npcHint')"
                    :tip="t('gallery.newWorld.scale.npcTip')"
                  />
                </div>

                <h3 class="cf-h3 cf-h3--gap">{{ t('gallery.newWorld.scale.flow') }}</h3>
                <ol class="cf-plan">
                  <li v-for="(stage, i) in stagesForMode(worldMode)" :key="stage.key" class="cf-plan-stage">
                    <span class="cf-plan-idx">{{ i + 1 }}</span>
                    <div class="cf-plan-main">
                      <div class="cf-plan-head">
                        <span class="cf-plan-name">{{ stageName(stage, t) }}</span>
                        <span class="cf-plan-sub">{{ stageSubtitle(stage, t) }}</span>
                      </div>
                      <div class="cf-plan-steps">
                        <span
                          v-for="code in stage.steps"
                          :key="code"
                          class="cf-plan-step"
                          :class="{ 'is-off': !isStepEnabled(code) }"
                        >
                          {{ stepShort(code, t) }}
                          <em v-if="INIT_STEP_META[code]?.optional">{{ t('gallery.newWorld.scale.optional') }}</em>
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
                    <span v-else class="cf-plan-always">{{ t('gallery.newWorld.scale.required') }}</span>
                  </li>
                </ol>
                <p class="cf-estimate">
                  {{ t('gallery.newWorld.scale.estimatePrefix') }}<b>{{ estimate.min }}–{{ estimate.max }}</b
                  >{{ t('gallery.newWorld.scale.estimateSuffix') }}
                </p>
              </div>

              <div class="cf-foot cf-foot--sticky">
                <div class="cf-foot-ops">
                  <el-button size="large" @click="goPhase(2)">{{ t('gallery.newWorld.meta.previous') }}</el-button>
                  <el-button type="primary" size="large" @click="startCreating">
                    <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;{{ t('gallery.newWorld.scale.start') }}
                  </el-button>
                </div>
                <span class="cf-foot-tip">{{ t('gallery.newWorld.scale.foot') }}</span>
              </div>
            </section>

            <!-- Stage 5: generation. A half finished run never resumes on its own -->
            <section v-else key="build" class="cf-section">
              <div v-if="showResumeBar" class="cf-resume">
                <div class="cf-resume-text">
                  <strong>{{ t('gallery.newWorld.build.resumeTitle') }}</strong>
                  <span>{{ t('gallery.newWorld.build.resumeDesc') }}</span>
                </div>
                <el-button size="small" @click="restartCreation">{{
                  t('gallery.newWorld.build.resumeAction')
                }}</el-button>
              </div>
              <WorldInitConsole
                v-if="projectId"
                :key="projectId"
                ref="initRef"
                :project-id="projectId"
                :world-name="worldName"
                :eyebrow="t('gallery.newWorld.build.eyebrow')"
                :auto-start="autoStartConsole"
                :initial-options="runOptions"
                @loaded="onConsoleLoaded"
                @started="onConsoleStarted"
                @auto-started="onConsoleStarted"
                @enter-world="enterWorld"
                @completed="onInitCompleted"
              />
            </section>
          </Transition>
        </div>

        <!-- Right rail: answers what am I building and how long will it take -->
        <aside v-if="phase < 4" class="cf-aside" :aria-label="t('gallery.newWorld.aside.aria')">
          <section class="cf-aside-card">
            <p class="cf-aside-eyebrow">{{ t('gallery.newWorld.aside.current') }}</p>
            <h3 class="cf-aside-name">{{ worldName || t('gallery.newWorld.aside.noName') }}</h3>
            <dl class="cf-aside-list">
              <div>
                <dt>{{ t('gallery.newWorld.aside.mode') }}</dt>
                <dd>{{ tBackend('worldMode', worldMode) }}</dd>
              </div>
              <div>
                <dt>{{ t('gallery.newWorld.aside.genre') }}</dt>
                <dd>{{ genreLabel(worldForm.genre) || t('gallery.newWorld.aside.pending') }}</dd>
              </div>
              <div>
                <dt>{{ t('gallery.newWorld.aside.sections') }}</dt>
                <dd>{{ filledSectionCount }}/6</dd>
              </div>
              <div>
                <dt>{{ t('gallery.newWorld.aside.cast') }}</dt>
                <dd>{{ runOptions.castCount }} {{ t('gallery.newWorld.aside.unit') }}</dd>
              </div>
              <div>
                <dt>{{ t('gallery.newWorld.aside.npc') }}</dt>
                <dd>{{ runOptions.npcCount }} {{ t('gallery.newWorld.aside.unit') }}</dd>
              </div>
              <div>
                <dt>{{ t('gallery.newWorld.aside.estimate') }}</dt>
                <dd>{{ t('gallery.newWorld.aside.minutes', { min: estimate.min, max: estimate.max }) }}</dd>
              </div>
            </dl>
          </section>

          <section class="cf-aside-card">
            <p class="cf-aside-eyebrow">{{ t('gallery.newWorld.aside.next') }}</p>
            <ol class="cf-aside-steps">
              <li v-for="(p, i) in phases" :key="p.key" :class="{ 'is-current': i === phase, 'is-past': i < phase }">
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

      <!-- Leave guard: going back mid-run would look like the world is already built -->
      <el-dialog
        v-model="leaveVisible"
        :title="t('gallery.newWorld.leave.title')"
        width="420px"
        align-center
        :close-on-click-modal="false"
      >
        <p class="cf-leave-text">{{ t('gallery.newWorld.leave.desc') }}</p>
        <template #footer>
          <el-button @click="leaveVisible = false">{{ t('gallery.newWorld.leave.stay') }}</el-button>
          <el-button type="primary" @click="confirmLeave">{{ t('gallery.newWorld.leave.confirm') }}</el-button>
        </template>
      </el-dialog>
    </div>
  </AppShell>
</template>

<script setup>
/**
 * New world: a single page wizard that runs from mode selection to world generation.
 *
 * The three starting points (creative draft, manual, file parsing) all converge on one projectId,
 * one setting form and one init console, so only the origin of the setting differs. Initialization
 * itself lives in WorldInitConsole and useWorldInitRun, which the standalone init page reuses.
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppShell from '@/shared/layout/AppShell.vue'
import CompactStepper from '@/shared/components/CompactStepper.vue'
import CountStepper from '@/shared/components/CountStepper.vue'
import WorldSettingForm from '@/shared/components/WorldSettingForm.vue'
import WorldgenPanel from '../components/WorldgenPanel.vue'
import FileParsePanel from '../components/FileParsePanel.vue'
import WorldInitConsole from '@/features/project/init/WorldInitConsole.vue'
import {
  INIT_STEP_META,
  estimateMinutes,
  stageName,
  stageSubtitle,
  stagesForMode,
  stepShort
} from '@/features/project/init/stages'
import { DEFAULT_RUN_OPTIONS } from '@/features/project/init/useWorldInitRun'
import { clearCreateFlowDraft, readCreateFlowDraft, saveCreateFlowDraft } from '../composables/useCreateFlowDraft'
import { ensureWorldOpen } from '@/shared/worldSession'
import { openSettings } from '@/shared/layout/settingsEntry'
import { setWorldMode } from '@/shared/store/worldMode'
import { WORLD_GENRES, genreLabel } from '@/shared/worldGenres'
import { routeTitle } from '@/shared/router/titles'
import { tBackend } from '@/i18n/resolve'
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

const { t } = useI18n()
const route = useRoute()
const router = useRouter()

// ==================== Stages ====================
/** The five stages, in the only order they may be entered: mode first, it shapes everything after */
const phases = computed(() => [
  { key: 'mode', ...localeBlock('phase.mode') },
  { key: 'idea', ...localeBlock('phase.idea') },
  { key: 'world', ...localeBlock('phase.world') },
  { key: 'plan', ...localeBlock('phase.plan') },
  { key: 'build', ...localeBlock('phase.build') }
])

/** Header block of one stage, resolved on every language switch */
function localeBlock(key) {
  return { title: t(`gallery.newWorld.${key}.title`), desc: t(`gallery.newWorld.${key}.desc`) }
}

const phase = ref(0)
/** Furthest stage reached so far; the stage navigation can only return here */
const maxPhase = ref(0)

const phaseTitle = computed(() => t(`gallery.newWorld.head.${phases.value[phase.value].key}.title`))
const phaseDesc = computed(() => t(`gallery.newWorld.head.${phases.value[phase.value].key}.desc`))
const phaseTip = computed(() => t(`gallery.newWorld.tip.${phases.value[phase.value].key}`))

/** Stage switch: only backwards, since each main button drives its own forward step */
function goPhase(index) {
  const target = Number(index)
  if (!Number.isFinite(target) || target === phase.value) return
  if (target > maxPhase.value) return
  if (target === 4 && !projectId.value) return
  phase.value = target
}

/** Move to the next stage, called by the main button of each stage */
function advance() {
  phase.value += 1
  maxPhase.value = Math.max(maxPhase.value, phase.value)
}

// ==================== World mode ====================
/**
 * Two modes, worded around what daily life contains rather than what a war needs.
 *
 * Kept in the frontend so the first paint needs no request; the authoritative check is the backend
 * WorldMode, which decides the macro layer, the setup steps and the workflow.
 */
function modeCard(code) {
  const k = (suffix) => t(`gallery.newWorld.mode.${code}.${suffix}`)
  return {
    code,
    label: k('label'),
    badge: k('badge'),
    summary: k('summary'),
    points: [k('point1'), k('point2'), k('point3')]
  }
}

const modeCards = computed(() => [modeCard('daily'), modeCard('normal')])
const modeTip = computed(() => t(`gallery.newWorld.mode.${worldMode.value === 'daily' ? 'tipDaily' : 'tipNormal'}`))

/** Selected mode (normal by default, matching the backend default and the previous behaviour) */
const worldMode = ref('normal')

// ==================== Creation method ====================
/** Icon names stay language independent; only the wording is translated */
const METHOD_ICONS = { worldgen: 'MagicStick', manual: 'Edit', file: 'Upload' }

/**
 * Available methods. All three start a world of the mode picked in step one: the file path now takes a
 * world mode too, so a daily world can begin from an uploaded setting just like a normal one, and the
 * difference stays in what the mode does with it rather than in which entries exist.
 */
const methods = computed(() =>
  ['worldgen', 'manual', 'file'].map((key) => {
    const k = (suffix) => t(`gallery.newWorld.method.${key}.${suffix}`)
    return { key, icon: METHOD_ICONS[key], name: k('name'), desc: k('desc') }
  })
)

const method = ref('worldgen')
const creating = ref(false)

/** Switch method: an existing draft is called out so switching does not look like a silent delete */
async function selectMethod(key) {
  if (key === method.value) return
  if (projectId.value) {
    try {
      await ElMessageBox.confirm(t('gallery.newWorld.method.switchConfirm'), t('gallery.newWorld.method.switchTitle'), {
        confirmButtonText: t('gallery.newWorld.method.switchOk'),
        cancelButtonText: t('gallery.newWorld.method.switchCancel'),
        type: 'warning'
      })
    } catch (_) {
      return
    }
    resetDraft()
  }
  method.value = key
}

// ==================== Project and world ====================
const projectId = ref(null)
const pendingTaskId = ref(null)
/** Name typed by the user, which a creative draft must not overwrite afterwards */
const preferredName = ref('')
const worldTitle = ref('')

const worldForm = reactive({
  name: '',
  genre: '',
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

/** Genre options: the backend catalog replaces this copy, which keeps the picker usable offline */
const categories = ref(WORLD_GENRES)

/** The name shown in the gallery wins, with the stored world title as the fallback */
const worldName = computed(() => metaForm.name || worldTitle.value || '')

const saving = ref(false)
const metaLoading = ref(false)
const initRef = ref(null)
const worldgenRef = ref(null)

/** Whether the console starts by itself on entering stage 4: true only after an explicit start */
const autoStartConsole = ref(false)
/** Whether stage 4 was restored from an unfinished draft, which asks the user to continue or restart */
const restoredCreation = ref(false)
/** Last init state the console reported, used to tell whether the previous run already finished */
const consoleStatus = ref(null)

/** Run options set in stage 3 and handed to the init console in stage 4 */
const runOptions = reactive({ ...DEFAULT_RUN_OPTIONS })

/** Identity chip in the page header */
const worldChip = computed(() => {
  if (!worldName.value) return ''
  const genre = genreLabel(worldForm.genre)
  return genre ? `${worldName.value} · ${genre}` : worldName.value
})

const breadcrumb = computed(() => routeTitle(route) || t('gallery.newWorld.breadcrumb'))

/**
 * Whether to show the "the last run stopped halfway" bar.
 *
 * It only appears when stage 4 was restored from a draft and that world is not finished, because
 * resuming on its own would let the previous world look like a new run.
 */
const showResumeBar = computed(() => phase.value === 4 && restoredCreation.value && !consoleStatus.value?.complete)

/** Console reported its state: remember the progress so the bar can collapse */
function onConsoleLoaded(vo) {
  consoleStatus.value = vo || null
}

/**
 * This run was started by the user: either the start button was pressed or the auto start fired.
 *
 * Auto start is consumed once, because returning from an earlier stage rebuilds the console but
 * must not run the pipeline again.
 */
function onConsoleStarted() {
  autoStartConsole.value = false
  restoredCreation.value = false
}

/** Drop the draft reference without deleting the world: it stays in the gallery for the user */
function resetDraft() {
  clearCreateFlowDraft()
  projectId.value = null
  pendingTaskId.value = null
  preferredName.value = ''
  worldTitle.value = ''
  Object.keys(worldForm).forEach((k) => {
    worldForm[k] = ''
  })
  worldMode.value = 'normal'
  metaForm.name = ''
  metaForm.summary = ''
  manualForm.name = ''
  manualForm.summary = ''
  manualForm.genre = ''
  // Scale and console state belong to the previous world; keeping them would leak into the new one
  Object.assign(runOptions, DEFAULT_RUN_OPTIONS)
  autoStartConsole.value = false
  restoredCreation.value = false
  consoleStatus.value = null
  maxPhase.value = 0
  phase.value = 0
}

// ==================== Manual ====================
async function startManual() {
  if (!manualForm.name.trim()) {
    ElMessage.warning(t('gallery.newWorld.manual.nameRequired'))
    return
  }
  creating.value = true
  try {
    const p = await createProject({
      name: manualForm.name.trim().slice(0, WORLD_NAME_MAX),
      summary: manualForm.summary.trim() || '',
      worldMode: worldMode.value
    })
    setWorldMode(p.id, worldMode.value)
    projectId.value = p.id
    worldTitle.value = p.name || manualForm.name.trim()
    metaForm.name = worldTitle.value.slice(0, WORLD_NAME_MAX)
    metaForm.summary = manualForm.summary.trim()
    worldForm.name = metaForm.name
    worldForm.genre = manualForm.genre || ''
    await ensureWorldOpen(p.id)
    advance()
  } catch (e) {
    ElMessage.error(e.message || t('gallery.newWorld.manual.createFailed'))
  } finally {
    creating.value = false
  }
}

// ==================== File parsing ====================
async function onParsed(payload) {
  if (!payload?.projectId) return
  projectId.value = payload.projectId
  // The parse created the world with the mode picked in step one; seed the cache so every later stage
  // reads the same mode without a round trip (a daily world must not draw macro stages from here on)
  setWorldMode(payload.projectId, worldMode.value)
  worldTitle.value = payload.worldName || payload.projectName || t('gallery.newWorld.untitled')
  await loadSetting()
  advance()
  ElMessage.success(t('gallery.newWorld.message.parsed'))
}

/** Read the project and its stored setting back, used by file parsing and by draft restore */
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
    metaForm.name = (p?.name || w?.name || '').slice(0, WORLD_NAME_MAX)
    metaForm.summary = p?.summary || ''
  } catch (_) {
    /* Unreadable means the user fills the form by hand */
  }
}

// ==================== Creative draft fill back ====================
/**
 * Character limits of the setting sections, shared with the form maxlength, the backend validation
 * and the world column widths.
 *
 * Generated text is often cut mid sentence, and an over long value is rejected with a plain save
 * failure, so the fill back truncates to the limit and prefers a punctuation break.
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

/** Creative draft finished: fill the sections, settle the name, move to stage 2 */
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
  worldTitle.value = payload.projectName || t('gallery.newWorld.untitled')
  metaForm.name = ''
  metaForm.summary = ''
  advance()
  if (preferredName.value) {
    // The user already named the world: keep it instead of letting the AI overwrite a stated intent
    metaForm.name = preferredName.value.slice(0, WORLD_NAME_MAX)
    worldForm.name = metaForm.name
    ElMessage.success(t('gallery.newWorld.message.generated'))
    await fillMetaSummary(secs)
  } else {
    ElMessage.success(t('gallery.newWorld.message.generatedNaming'))
    await fillMetaFromDraft(secs)
  }
}

/** Ask the AI for a name and summary, reading the stored setting when it is already saved */
function draftOf(secs = {}) {
  const pick = (k) => secs[k] || worldForm[k] || ''
  return {
    genre: pick('genre'),
    worldMode: worldMode.value,
    era: pick('era'),
    geography: pick('geography'),
    factions: pick('factions'),
    magicSystem: pick('magicSystem'),
    culture: pick('culture'),
    history: pick('history'),
    freeText: pick('freeText')
  }
}

/** Name a draft that is not confirmed yet; the name stays empty so the AI does not echo a prefix */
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
    ElMessage.success(t('gallery.newWorld.message.metaGenerated'))
  } catch (e) {
    ElMessage.warning(e.message || t('gallery.newWorld.message.metaFailed'))
  } finally {
    metaLoading.value = false
  }
}

/** Fill only the summary, used when the user already typed a name */
async function fillMetaSummary(secs) {
  if (metaForm.summary) return
  metaLoading.value = true
  try {
    const out = await suggestWorldMetaFromDraft(draftOf(secs))
    if (out?.summary) metaForm.summary = String(out.summary).slice(0, WORLD_SUMMARY_MAX)
  } catch (_) {
    /* The summary is optional, so a failure stays silent */
  } finally {
    metaLoading.value = false
  }
}

/** Naming button of stage 2 */
async function suggestMeta() {
  if (!projectId.value) return
  metaLoading.value = true
  try {
    let out = null
    try {
      out = await suggestWorldMeta(projectId.value)
    } catch (e) {
      // The backend rejects an unsaved setting with 400, so fall back to naming from the form
      const draft = draftOf()
      if (!Object.values(draft).some((v) => String(v || '').trim())) throw e
      out = await suggestWorldMetaFromDraft(draft)
    }
    if (out?.name) {
      metaForm.name = String(out.name).slice(0, WORLD_NAME_MAX)
      worldForm.name = metaForm.name
    }
    if (out?.summary) metaForm.summary = String(out.summary).slice(0, WORLD_SUMMARY_MAX)
    ElMessage.success(t('gallery.newWorld.message.metaSuggested'))
  } catch (e) {
    ElMessage.error(e.message || t('gallery.newWorld.message.metaSuggestFailed'))
  } finally {
    metaLoading.value = false
  }
}

/** The world name and the setting name are one field: keep the one way sync so neither drifts */
watch(
  () => metaForm.name,
  (v) => {
    worldForm.name = String(v || '').trim()
  }
)

/**
 * Resident count follows the cast size until the user picks one.
 *
 * The backend treats a missing resident count as "same as the cast", and the relation web leaves open slots
 * for about that many people, so the two counts start equal and stay equal while the user only touches the
 * cast size. Editing the resident count by hand detaches it; resetting the form re-attaches it.
 */
watch(
  () => runOptions.castCount,
  (v) => {
    if (runOptions.npcFollowsCast) runOptions.npcCount = Number(v) || DEFAULT_RUN_OPTIONS.castCount
  }
)
watch(
  () => runOptions.npcCount,
  (v) => {
    if (Number(v) !== Number(runOptions.castCount)) runOptions.npcFollowsCast = false
  }
)

// ==================== Section completeness ====================
const SECTION_CHECKS = ['geography', 'factions', 'magicSystem', 'culture', 'history', 'freeText']

function hasSection(key) {
  return String(worldForm[key] || '').trim().length > 0
}

const filledSectionCount = computed(() => SECTION_CHECKS.filter((key) => hasSection(key)).length)

const sectionHint = computed(() => {
  if (filledSectionCount.value >= 3) return t('gallery.newWorld.meta.sectionReady')
  return t('gallery.newWorld.meta.sectionMissing', { count: 3 - filledSectionCount.value })
})

// ==================== Save and continue to stage 3 ====================
async function saveAndNext() {
  if (!projectId.value) {
    ElMessage.warning(t('gallery.newWorld.meta.notCreated'))
    return
  }
  if (!metaForm.name.trim()) {
    ElMessage.warning(t('gallery.newWorld.meta.nameFirst'))
    return
  }
  saving.value = true
  try {
    // A creative draft is confirmed first so the backend keeps its place merging, then overwritten
    if (pendingTaskId.value) {
      await confirmWorldgenTask(pendingTaskId.value)
      pendingTaskId.value = null
    }
    // The setting lives in the world library, so the world must be mounted before writing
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
    ElMessage.success(t('gallery.newWorld.meta.saved'))
    advance()
  } catch (e) {
    ElMessage.error(e.message || t('gallery.newWorld.meta.saveFailed'))
  } finally {
    saving.value = false
  }
}

// ==================== Stage 3: scale ====================
/** Whether every step of a stage is enabled, used by the stage level switch */
function stageEnabled(stage) {
  return stage.steps.every((code) => isStepEnabled(code))
}

/** Whether a single step is enabled; the four run options drive the optional ones */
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

/** Stage switch: toggles the optional steps together and leaves required ones untouched */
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
    // A daily world has no macro template step, so the estimate must not count it
    includeMacro: runOptions.includeMacro && worldMode.value !== 'daily',
    includeKnowledge: runOptions.includeKnowledge
  })
)

/** Start building: enters stage 4 and the console auto starts once after it mounts */
function startCreating() {
  if (!projectId.value) {
    ElMessage.warning(t('gallery.newWorld.scale.notCreated'))
    return
  }
  autoStartConsole.value = true
  restoredCreation.value = false
  advance()
}

/**
 * Abandon a half finished run and return to the start.
 *
 * Only the frontend draft and console state are cleared: generated places and characters stay in
 * that world, which the user can finish setting up or delete.
 */
async function restartCreation() {
  try {
    await ElMessageBox.confirm(t('gallery.newWorld.build.restartConfirm'), t('gallery.newWorld.build.restartTitle'), {
      confirmButtonText: t('gallery.newWorld.build.restartOk'),
      cancelButtonText: t('gallery.newWorld.build.restartCancel')
    })
  } catch (_) {
    return
  }
  resetDraft()
  ElMessage.info(t('gallery.newWorld.build.restarted'))
}

// ==================== Stage 4 ====================
function enterWorld() {
  if (!projectId.value) return
  router.push(`/world/${projectId.value}/sandbox`)
}

function onInitCompleted() {
  // The world is built, so the draft is spent and must not show up on the next visit
  clearCreateFlowDraft()
  restoredCreation.value = false
  consoleStatus.value = null
  ElMessage.success(t('gallery.newWorld.build.completed'))
}

// ==================== Leave guard ====================
const leaveVisible = ref(false)
let pendingLeave = null
/** Allow exactly one navigation after the user confirms, otherwise the guard loops */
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
  // Entering from the import archive entry with a name lands straight on the manual method
  if (route.query?.name) {
    manualForm.name = String(route.query.name).slice(0, WORLD_NAME_MAX)
    method.value = 'manual'
  }
  // Restore an unsaved editing session; server state still wins and the draft only fills gaps
  await restoreDraft()
  // The genre list comes from the backend enum, the local copy only covers an unreachable API
  try {
    const opt = await fetchWorldOptions()
    if (opt?.categories?.length) categories.value = opt.categories
  } catch (_) {
    /* Keep the fallback list */
  }
})

/**
 * Restore the draft: read the stored setting first, then let the draft fill the empty slots.
 *
 * The order matters, because a draft section may be a half edited copy while the stored one is
 * what the user explicitly saved; a stale draft must never overwrite a saved value.
 */
async function restoreDraft() {
  const draft = readCreateFlowDraft()
  if (!draft) return
  if (draft.method) method.value = draft.method
  if (draft.projectId) projectId.value = draft.projectId
  if (draft.pendingTaskId) pendingTaskId.value = draft.pendingTaskId
  if (draft.preferredName) preferredName.value = draft.preferredName
  if (draft.worldTitle) worldTitle.value = draft.worldTitle
  if (draft.worldForm && typeof draft.worldForm === 'object') {
    Object.keys(worldForm).forEach((k) => {
      const v = draft.worldForm[k]
      if (v != null && String(v) !== '') worldForm[k] = String(v)
    })
  }
  if (draft.worldMode === 'daily' || draft.worldMode === 'normal') {
    worldMode.value = draft.worldMode
  }
  if (draft.metaForm && typeof draft.metaForm === 'object') {
    if (draft.metaForm.name) metaForm.name = String(draft.metaForm.name).slice(0, WORLD_NAME_MAX)
    if (draft.metaForm.summary) metaForm.summary = String(draft.metaForm.summary).slice(0, WORLD_SUMMARY_MAX)
  }
  if (projectId.value) {
    // An existing world wins over the draft; the draft only refills sections the store left empty
    const snapshot = { ...worldForm }
    await loadSetting()
    Object.keys(worldForm).forEach((k) => {
      if (!String(worldForm[k] || '').trim() && String(snapshot[k] || '').trim()) {
        worldForm[k] = snapshot[k]
      }
    })
  }
  const restoredPhase = Number(draft.phase)
  const restoredMax = Number(draft.maxPhase)
  maxPhase.value = Number.isFinite(restoredMax) ? Math.max(0, Math.min(4, restoredMax)) : 0
  phase.value = Number.isFinite(restoredPhase) ? Math.max(0, Math.min(maxPhase.value, restoredPhase)) : 0
  // A restored run never resumes on its own: the user picks continue or start over instead
  restoredCreation.value = Boolean(draft.projectId)
  autoStartConsole.value = false
}

/**
 * Snapshot the draft (stage, project id, cover fields and the six sections) into sessionStorage.
 *
 * Only fields the user can see are watched, because serializing the whole component would store the
 * running console handle and restore a broken state.
 */
watch(
  () => [
    phase.value,
    maxPhase.value,
    projectId.value,
    pendingTaskId.value,
    preferredName.value,
    worldTitle.value,
    method.value,
    worldMode.value,
    metaForm.name,
    metaForm.summary,
    worldForm.name,
    worldForm.genre,
    worldForm.era,
    worldForm.geography,
    worldForm.factions,
    worldForm.magicSystem,
    worldForm.culture,
    worldForm.history,
    worldForm.freeText
  ],
  () => {
    if (!projectId.value && phase.value === 0 && !worldForm.name && !worldForm.geography) return
    saveCreateFlowDraft({
      phase: phase.value,
      maxPhase: maxPhase.value,
      projectId: projectId.value,
      pendingTaskId: pendingTaskId.value,
      preferredName: preferredName.value,
      worldTitle: worldTitle.value,
      method: method.value,
      worldMode: worldMode.value,
      worldForm: { ...worldForm },
      metaForm: { ...metaForm }
    })
  }
)

onBeforeUnmount(() => {
  pendingLeave = null
})
</script>

<style scoped>
  .create-flow {
    width: 100%;
    max-width: var(--content-max-w, 1440px);
    margin: 0 auto;
    display: flex;
    flex-direction: column;
  gap: 14px;
  /* Fill the shell content area so the card bottom sits at the lowest usable edge */
  height: 100%;
  min-height: 0;
}

/* Top container: title and progress share one card, title left and progress right.
   A creation entry keeps its title one step larger than a regular subpage. */
.cf-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  padding: 14px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
.cf-head-main {
  flex: 1 1 320px;
  min-width: 0;
}
.cf-head-title-line {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.cf-head-desc {
  margin: 4px 0 0;
  font-size: var(--fs-body);
  line-height: 1.5;
  color: var(--text-regular);
}
/* Progress side: the step strip on top, the step counter under it, both right aligned so the
   reading order stays "where am I" then "what does this step ask" */
.cf-head-side {
  flex: 0 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
}
.cf-head-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  white-space: nowrap;
}

/* Two columns: content on the left, world profile on the right, merged when narrow.
   The height is shared so both columns end on the same baseline instead of hugging their content */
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
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
.cf-aside-eyebrow {
  margin: 0 0 6px;
  font-size: var(--fs-meta);
  letter-spacing: 0.08em;
  color: var(--text-tertiary);
}
.cf-aside-name {
  margin: 0 0 10px;
  font-size: var(--fs-subtitle);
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
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.cf-aside-list dd {
  margin: 0;
  font-size: var(--fs-body);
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
  border-radius: var(--radius-circle);
  border: 1px solid var(--border-l2);
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  font-size: var(--fs-meta);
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
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.cf-aside-steps li.is-current .cf-aside-step-text strong {
  color: var(--accent-text);
}
.cf-aside-step-text em {
  font-style: normal;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}

/* World identity chip on the right of the header */
.cf-chip {
  display: inline-flex;
  align-items: center;
  max-width: 260px;
  padding: 4px 12px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Stage content: same height as the profile rail, so short content leaves padding inside the card */
.cf-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
  flex: 1 1 auto;
  min-height: 0;
}

/* Unfinished run: never resumes by itself, the user gets an explicit choice instead */
.cf-resume {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 14px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
.cf-resume-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.cf-resume-text strong {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.cf-resume-text span {
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  color: var(--text-tertiary);
}
.cf-resume :deep(.el-button) {
  flex: 0 0 auto;
  margin-left: auto;
}

/* Creation methods: three large cards, selected by border and check mark rather than a fill */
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
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
  cursor: pointer;
  transition:
    border-color var(--duration-control) var(--ease-standard),
    box-shadow var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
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
  border-radius: var(--radius-md);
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
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.cf-method-desc {
  font-size: var(--fs-body-sm);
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
  border-radius: var(--radius-circle);
  background: var(--accent);
  color: var(--accent-contrast, #fff);
  opacity: 0;
  transform: scale(0.8);
  transition:
    opacity var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
}
.cf-method-check :deep(svg) {
  width: 11px;
  height: 11px;
}
.cf-method.is-on .cf-method-check {
  opacity: 1;
  transform: none;
}

/* World mode: two cards about how the days go, not about which war is fought */
.cf-modes {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}
.cf-mode {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 18px;
  text-align: left;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
  cursor: pointer;
  transition:
    border-color var(--duration-control) var(--ease-standard),
    box-shadow var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
}
.cf-mode:hover {
  border-color: var(--border-l2);
}
.cf-mode:active {
  transform: scale(0.995);
}
.cf-mode.is-on {
  border-color: var(--accent-border);
  box-shadow: 0 0 0 3px var(--accent-softer);
}
.cf-mode:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.cf-mode-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.cf-mode-name {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.cf-mode-badge {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 8px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  background: var(--fill-quaternary, rgba(120, 120, 140, 0.1));
}
.cf-mode-summary {
  font-size: var(--fs-body);
  line-height: 1.65;
  color: var(--text-regular);
}
.cf-mode-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.cf-mode-point {
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  color: var(--text-tertiary);
}
.cf-mode-point::before {
  content: '·';
  margin-right: 6px;
}
.cf-mode-check {
  position: absolute;
  top: 14px;
  right: 14px;
  width: 18px;
  height: 18px;
  display: inline-grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: var(--accent);
  color: var(--accent-contrast, #fff);
  opacity: 0;
  transform: scale(0.8);
  transition:
    opacity var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
}
.cf-mode-check :deep(svg) {
  width: 11px;
  height: 11px;
}
.cf-mode.is-on .cf-mode-check {
  opacity: 1;
  transform: none;
}
@media (max-width: 720px) {
  .cf-modes {
    grid-template-columns: minmax(0, 1fr);
  }
}

/* Panel: solid card so text never sits on the animated background.
   It fills the remaining height and scrolls inside when the content is taller than the page */
.cf-panel {
  display: flex;
  flex-direction: column;
  gap: 18px;
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 18px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  background: var(--bg-layer-1);
}

/* Manual form */
.cf-manual {
  display: flex;
  flex-direction: column;
  gap: 16px;
  flex: 1 1 auto;
  min-height: 0;
}
/* Pin the in-card action bar to the bottom so the buttons do not float mid card */
.cf-panel > .cf-foot {
  margin-top: auto;
}
/* The draft and file panels fill the card too, their inner log area grows to take the space */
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
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.cf-field-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.cf-inline {
  display: flex;
  align-items: center;
  gap: 10px;
}

/* Genre chips, sharing the visual language of the creative draft panel */
.cf-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.cf-chip-opt {
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  color: var(--text-secondary);
  font-size: var(--fs-body);
  padding: 5px 15px;
  border-radius: var(--radius-pill);
  cursor: pointer;
  transition:
    color var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard),
    background var(--duration-control) var(--ease-standard),
    transform var(--duration-control) var(--ease-standard);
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

/* Stage 2: world name and summary plus section completeness */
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
  border-radius: var(--radius-md);
  background: var(--bg-layer-2);
}
.cf-sections-label {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  font-weight: 600;
}
.cf-section-pill {
  font-size: var(--fs-body-sm);
  padding: 2px 9px;
  border-radius: var(--radius-pill);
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
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}

/* Stage 3: scale and pipeline */
.cf-h3 {
  margin: 0;
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.cf-h3--gap {
  margin-top: 6px;
}
.cf-hint {
  margin: 4px 0 0;
  font-size: var(--fs-body);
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
  border-radius: var(--radius-circle);
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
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
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.cf-plan-sub {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.cf-plan-steps {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.cf-plan-step {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border-radius: var(--radius-pill);
  padding: 1px 8px;
  transition: opacity var(--duration-control) var(--ease-standard);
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
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.cf-estimate {
  margin: 14px 0 0;
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.7;
}
.cf-estimate b {
  color: var(--accent-text);
}

/* Bottom action bar pinned to the content edge. Actions lead and the explanation follows,
   the same order on every stage so the primary button never moves between steps. On narrow
   screens the main area scrolls, so the bar must be solid: the style guide forbids
   backdrop-filter inside a scroll container */
.cf-foot {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 4px 2px;
}
.cf-foot--sticky {
  position: sticky;
  bottom: 0;
  padding: 12px 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
}
.cf-foot-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  line-height: 1.6;
}
.cf-foot-tip.is-busy {
  color: var(--accent-text);
}
.cf-foot-ops {
  display: flex;
  gap: 10px;
}

/* Leave confirmation copy */
.cf-leave-text {
  margin: 0;
  font-size: var(--fs-body);
  line-height: 1.75;
  color: var(--text-regular);
}

/* Stage swap animation: transform and opacity only, gone when reduced motion is requested */
.cf-swap-enter-active,
.cf-swap-leave-active {
  transition:
    opacity var(--duration-control) var(--ease-standard),
    transform var(--duration-panel) cubic-bezier(0.22 var(--ease-standard), 0.8, 0.3, 1);
}
.cf-swap-enter-from {
  opacity: 0;
  transform: translateY(8px);
}
.cf-swap-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

/* Narrow screens: the two columns merge into one and cards fall back to content height, while the
   main area takes over the vertical scroll. This block must stay after the base rules, because an
   earlier media query loses to the flex and overflow of .cf-section and .cf-panel at equal weight */
@media (max-width: 900px) {
  .cf-body {
    overflow-y: auto;
  }
  /* Switch the grid to a column flex: each column keeps its content height and the main area
     scrolls, so a squashed grid cell cannot create a second scrollbar inside a card */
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
}

/* Phone portrait: the bottom bar stacks full width buttons with the tip below, because at 390px
   two buttons in one row squeeze the tip onto two lines and clip the buttons */
@media (max-width: 560px) {
  .cf-foot {
    flex-direction: column;
    align-items: stretch;
    gap: 8px;
  }
  .cf-foot-ops {
    width: 100%;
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
