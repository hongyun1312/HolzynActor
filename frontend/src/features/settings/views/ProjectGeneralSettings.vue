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
  <div class="settings-stack">
    <!-- One header per page; when embedded, the dialog title and tabs already name it. -->
    <PageHeader
      v-if="!embedded"
      :title="t('settings.general.page.title')"
      :desc="projectId ? t('settings.general.page.descProject') : t('settings.general.page.descGlobal')"
    />

    <!-- Local account: the dialog mirrors the onboarding profile page field by field. -->
    <div class="set-card">
      <div class="set-card-title">{{ t('settings.general.account.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.account.desc') }}</div>
      <el-button type="primary" plain @click="openAccountEditor"
        ><el-icon><HIcon name="User" /></el-icon>&nbsp;{{ t('settings.general.account.edit') }}</el-button
      >
    </div>

    <!-- World output language: prompts and instructions stay English, generated content follows this. -->
    <div v-if="projectId" class="set-card">
      <div class="set-card-title">{{ t('settings.general.contentLanguage.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.contentLanguage.desc') }}</div>
      <el-form label-width="140px" class="set-form">
        <el-form-item :label="t('settings.general.contentLanguage.label')">
          <el-radio-group
            :model-value="contentLanguage"
            :disabled="contentLanguageSaving || !contentLanguageEditable"
            @update:model-value="onContentLanguageChange"
          >
            <el-radio-button v-for="l in CONTENT_LANGUAGES" :key="l.code" :value="l.code">{{
              l.label
            }}</el-radio-button>
          </el-radio-group>
          <span class="set-hint">{{ t('settings.general.contentLanguage.hint') }}</span>
          <span v-if="!contentLanguageEditable" class="set-hint">{{
            t('settings.general.contentLanguage.noSetting')
          }}</span>
        </el-form-item>
      </el-form>
    </div>

    <!-- Theme and appearance: two tier theming, accent colour, interface language, genre palettes. -->
    <div class="set-card">
      <div class="set-card-title">{{ t('settings.general.appearance.title') }}</div>
      <div class="set-card-desc">
        {{ projectId ? t('settings.general.appearance.descProject') : t('settings.general.appearance.descGlobal') }}
      </div>
      <el-form label-width="140px" class="set-form">
        <!-- Language sits first because it changes the wording of every row below it. -->
        <el-form-item :label="t('settings.general.appearance.language')">
          <el-radio-group :model-value="locale" @update:model-value="onLocaleChange">
            <el-radio-button v-for="l in SUPPORTED_LOCALES" :key="l.code" :value="l.code">{{
              l.label
            }}</el-radio-button>
          </el-radio-group>
          <span class="set-hint">{{ t('settings.general.appearance.languageHint') }}</span>
        </el-form-item>
        <el-form-item :label="t('settings.general.appearance.mode')">
          <el-radio-group v-model="theme.mode" @change="onModeChange">
            <el-radio-button value="system">{{ t('settings.general.appearance.modeSystem') }}</el-radio-button>
            <el-radio-button value="light">{{ t('settings.general.appearance.modeLight') }}</el-radio-button>
            <el-radio-button value="dark">{{ t('settings.general.appearance.modeDark') }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="t('settings.general.appearance.accent')">
          <div class="theme-swatches">
            <button
              v-for="p in presets"
              :key="p.id"
              class="swatch"
              :class="{ active: (projectOverride || theme.accent) === p.color }"
              :style="{ background: p.color }"
              :title="p.label"
              @click="onPickAccent(p.color)"
            ></button>
            <el-color-picker v-model="accentModel" size="small" @change="onPickAccent" />
            <span class="set-hint">
              {{ t('settings.general.appearance.accentCurrent', { color: projectOverride || theme.accent }) }}
            </span>
          </div>
        </el-form-item>
        <el-form-item :label="t('settings.general.appearance.genreFollow')">
          <el-switch v-model="theme.genreFollow" @change="onGenreFollow" />
          <span class="set-hint" v-if="worldGenre">{{ genreHint }}</span>
          <span class="set-hint" v-else-if="projectId">{{ t('settings.general.appearance.genreNone') }}</span>
          <span class="set-hint" v-else>{{ t('settings.general.appearance.genreGlobal') }}</span>
        </el-form-item>
        <el-form-item v-if="projectId" :label="t('settings.general.appearance.projectAccent')">
          <div class="theme-swatches">
            <el-color-picker v-model="projectOverrideModel" size="small" @change="onProjectOverride" />
            <el-button v-if="projectOverride" size="small" text type="danger" @click="onResetProjectOverride">
              {{ t('settings.general.appearance.resetAccent') }}
            </el-button>
            <span class="set-hint">{{ t('settings.general.appearance.projectAccentHint') }}</span>
          </div>
        </el-form-item>
        <el-form-item :label="t('settings.general.appearance.background')">
          <el-radio-group v-model="background" @change="onBackgroundChange">
            <el-radio-button value="solid">{{ t('settings.general.appearance.bgSolid') }}</el-radio-button>
            <el-radio-button value="cloud">{{ t('settings.general.appearance.bgCloud') }}</el-radio-button>
            <el-radio-button value="grid">{{ t('settings.general.appearance.bgGrid') }}</el-radio-button>
          </el-radio-group>
          <span class="set-hint">{{ backgroundHint }}</span>
          <span v-if="background === 'grid' && reducedMotion" class="set-hint set-hint-blocked">
            {{ t('settings.general.appearance.bgReduced') }}
          </span>
        </el-form-item>
        <el-form-item v-if="background === 'cloud'" :label="t('settings.general.appearance.resolution')">
          <el-slider
            v-model="cloudTrainResolution"
            :min="0.25"
            :max="1"
            :step="0.05"
            show-input
            :show-input-controls="false"
            style="width: 260px"
            @change="onCloudTrainResolution"
          />
          <span class="set-hint">{{
            t('settings.general.appearance.resolutionHint', { percent: Math.round(cloudTrainResolution * 100) })
          }}</span>
        </el-form-item>
      </el-form>
    </div>

    <!-- Basics: project space only. -->
    <div v-if="projectId" class="set-card">
      <div class="set-card-title">{{ t('settings.general.info.title') }}</div>
      <el-form :model="infoForm" label-width="140px" class="set-form">
        <el-form-item :label="t('settings.general.info.name')" required>
          <el-input v-model="infoForm.name" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item :label="t('settings.general.info.code')">
          <el-input v-model="infoForm.code" maxlength="50" />
        </el-form-item>
        <el-form-item :label="t('settings.general.info.summary')">
          <el-input v-model="infoForm.summary" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="savingInfo" @click="saveInfo">
            {{ t('settings.general.info.save') }}
          </el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- World clock: project space only. World running is the single switch; pause stays on the
         world map topbar as a quick freeze so the two controls cannot contradict each other. -->
    <div v-if="projectId" class="set-card">
      <div class="set-card-title">{{ t('settings.general.clock.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.clock.desc') }}</div>

      <!-- Authoritative status bar: running, paused or stopped. -->
      <div class="clock-status-bar" :class="'is-' + clockStatus.kind">
        <span class="clock-status-dot" aria-hidden="true" />
        <b class="clock-status-text">{{ clockStatus.text }}</b>
        <span class="clock-status-desc">{{ clockStatus.desc }}</span>
      </div>

      <el-form label-width="140px" class="set-form">
        <el-form-item :label="t('settings.general.clock.worldRunning')">
          <el-switch v-model="clockForm.worldRunning" :loading="savingClock" @change="onWorldRunningChange" />
          <span class="set-hint">
            {{
              clockForm.worldRunning ? t('settings.general.clock.runningOn') : t('settings.general.clock.runningOff')
            }}
          </span>
        </el-form-item>

        <el-form-item :label="t('settings.general.clock.rate')">
          <el-input-number v-model="clockForm.rate" :min="1" :max="240" style="width: 140px" @change="onRateChange" />
          <span class="set-hint">{{ t('settings.general.clock.rateHint', { rate: clockForm.rate }) }}</span>
        </el-form-item>

        <!-- Advanced anchor calibration: needs an explicit save. -->
        <el-collapse class="clock-adv" v-model="clockAdvOpen">
          <el-collapse-item :title="t('settings.general.clock.adv')" name="adv">
            <div class="set-tip clock-adv-tip">{{ t('settings.general.clock.advTip') }}</div>
            <el-form-item :label="t('settings.general.clock.anchorAt')">
              <el-date-picker
                v-model="clockForm.worldStartAt"
                type="datetime"
                value-format="YYYY-MM-DDTHH:mm:ss"
                :placeholder="t('settings.general.clock.anchorPlaceholder')"
                style="width: 240px"
              />
            </el-form-item>
            <el-form-item :label="t('settings.general.clock.startHour')">
              <el-input-number v-model="clockForm.worldStartGameHour" :min="0" style="width: 140px" />
              <span class="set-hint">{{ t('settings.general.clock.startHourHint') }}</span>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="savingClock" @click="saveClock">
                {{ t('settings.general.clock.save') }}
              </el-button>
            </el-form-item>
          </el-collapse-item>
        </el-collapse>
      </el-form>
    </div>

    <!-- Agent engine mode and AI intensity: project space only. -->
    <div v-if="projectId" class="set-card">
      <div class="set-card-title">{{ t('settings.general.engine.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.engine.desc') }}</div>
      <el-form label-width="140px" class="set-form">
        <el-form-item :label="t('settings.general.engine.runMode')">
          <el-select v-model="engineForm.runMode" style="width: 220px" :loading="engineLoading">
            <el-option v-for="m in runModes" :key="m.value" :label="m.label" :value="m.value" />
          </el-select>
          <span class="set-hint">{{ t('settings.general.engine.current', { name: runModeLabel }) }}</span>
        </el-form-item>
        <el-form-item :label="t('settings.general.engine.aiIntensity')">
          <el-select v-model="engineForm.aiIntensity" style="width: 220px" :loading="engineLoading">
            <el-option v-for="l in aiIntensityLevels" :key="l.value" :label="l.label" :value="l.value" />
          </el-select>
          <span class="set-hint">{{ t('settings.general.engine.current', { name: aiIntensityLabel }) }}</span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="savingEngine" @click="saveEngine">
            {{ t('settings.general.engine.save') }}
          </el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- Group chat: the cap is global, so the card shows in both modes. -->
    <div class="set-card">
      <div class="set-card-title">{{ t('settings.general.group.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.group.desc') }}</div>
      <el-form label-width="140px" class="set-form">
        <el-form-item :label="t('settings.general.group.maxReplies')">
          <el-input-number v-model="groupReplies" :min="1" :max="20" style="width: 140px" />
          <el-button class="set-hint-btn" type="primary" text @click="saveGroupReplies">
            {{ t('common.action.save') }}
          </el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- Reply suggestions: cost switch for the three candidates above the composer. -->
    <div class="set-card">
      <div class="set-card-title">{{ t('settings.general.suggestions.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.suggestions.desc') }}</div>
      <el-form label-width="140px" class="set-form">
        <el-form-item :label="t('settings.general.suggestions.label')">
          <el-switch v-model="suggestionsEnabled" :loading="savingSuggestions" @change="onSuggestionsChange" />
          <span class="set-hint">
            {{ suggestionsEnabled ? t('settings.general.suggestions.on') : t('settings.general.suggestions.off') }}
          </span>
        </el-form-item>
      </el-form>
    </div>

    <!-- World backup: export and import live in the gallery because export requires a closed world. -->
    <div v-if="projectId" class="set-card">
      <div class="set-card-title">{{ t('settings.general.backup.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.backup.desc') }}</div>
      <div class="io-ops">
        <el-button type="primary" @click="goToLibrary"
          ><el-icon><HIcon name="Back" /></el-icon>&nbsp;{{ t('settings.general.backup.action') }}</el-button
        >
      </div>
    </div>

    <!-- Danger zone: project space only. -->
    <div v-if="projectId" class="set-card is-danger">
      <div class="set-card-title">{{ t('settings.general.danger.title') }}</div>
      <div class="set-card-desc">{{ t('settings.general.danger.desc') }}</div>
      <el-button type="danger" plain @click="doDeleteProject"
        ><el-icon><HIcon name="Delete" /></el-icon>&nbsp;{{ t('settings.general.danger.delete') }}</el-button
      >
    </div>

    <!-- Account dialog: a separate dialog so the embedded form does not crowd the settings layout.
         append-to-body escapes the settings dialog overflow; align-center centres it on small screens. -->
    <el-dialog
      v-model="accountDialog"
      :title="t('settings.general.account.dialogTitle')"
      width="900px"
      align-center
      append-to-body
      :close-on-click-modal="false"
      class="h-dialog settings-dialog account-editor-dialog"
      destroy-on-close
    >
      <div class="ac-dialog-desc">{{ t('settings.general.account.dialogDesc') }}</div>
      <LocalAccountForm @saved="onAccountSaved" />
      <template #footer>
        <el-button @click="accountDialog = false">{{ t('common.action.cancel') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Settings, general page.
 *
 * Serves both modes: the project space shows account, theme, basics, world clock, engine mode,
 * group chat, backup and danger zone, while the global route keeps only the user level cards.
 * Theme preferences live in localStorage through useTheme; everything else reads the existing
 * project, world clock, engine and group chat endpoints.
 */
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchProject,
  updateProject,
  deleteProject,
  fetchWorldClock,
  updateWorldClock,
  fetchGroupChatConfig,
  saveGroupChatConfig,
  fetchWorldSetting,
  updateContentLanguage,
  fetchWorldEngineConfig,
  updateWorldEngineConfig
} from '@/shared/api'
import { useTheme, THEME_PRESETS } from '@/shared/theme'
import { leaveToLibrary } from '@/shared/worldSession'
import { genreLabel } from '@/shared/worldGenres'
import { SUPPORTED_LOCALES, setLocale } from '@/i18n'
import { localeInfo } from '@/i18n/locale'
import { CONTENT_LANGUAGES } from '@/i18n/locale'
import PageHeader from '@/shared/layout/PageHeader.vue'
import LocalAccountForm from '@/shared/components/LocalAccountForm.vue'

const { t, locale } = useI18n()
const route = useRoute()
const router = useRouter()

/** Project id, or null on the global settings route where project cards stay hidden. */
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))

// Embedded mode hides the page header because the hosting dialog already names the section.
defineProps({ embedded: { type: Boolean, default: false } })

// ===== World output language =====
/** Language the model writes content in; the interface language stays independent of it. */
const contentLanguage = ref('zh-CN')
/** False until a world setting exists — the language lives on that row, not on the project. */
const contentLanguageEditable = ref(false)
const contentLanguageSaving = ref(false)

/** Persist one language switch; the backend applies it to the next AI call, nothing is rewritten. */
async function onContentLanguageChange(code) {
  if (!code || !projectId.value || code === contentLanguage.value) return
  contentLanguageSaving.value = true
  try {
    const saved = await updateContentLanguage(projectId.value, code)
    contentLanguage.value = saved?.contentLanguage || code
    ElMessage.success(t('settings.general.contentLanguage.saved'))
  } catch (e) {
    ElMessage.error(e.message || t('settings.general.contentLanguage.failed'))
  } finally {
    contentLanguageSaving.value = false
  }
}

// ===== Theme and appearance =====
const themeApi = useTheme()
const theme = themeApi.theme
const worldGenre = ref(null)

/** Preset swatches with translated tooltips; the stored value stays the colour itself. */
const presets = computed(() => THEME_PRESETS.map((p) => ({ ...p, label: t(`settings.general.preset.${p.id}`) })))
/** Accent override of this project, empty when the project follows the global accent. */
const projectOverride = computed(() => (projectId.value ? theme.value.overrides[String(projectId.value)] || '' : ''))
const accentModel = ref(theme.value.accent)
const projectOverrideModel = ref(projectOverride.value || theme.value.accent)

/** Switch language through the runtime so persistence, Element Plus and the shell all follow. */
function onLocaleChange(code) {
  if (!code || code === locale.value) return
  setLocale(code)
  ElMessage.success(t('shell.locale.switched', { language: localeInfo(code).label }))
}

/** Hint under the genre switch: the applied palette, or the reason it does not apply. */
const genreHint = computed(() =>
  t(
    theme.value.genreFollow
      ? 'settings.general.appearance.genreCurrentApplied'
      : 'settings.general.appearance.genreCurrentOff',
    {
      genre: genreLabel(worldGenre.value)
    }
  )
)

/** Apply the light or dark mode picked in the radio group. */
function onModeChange() {
  themeApi.setMode(theme.value.mode)
}

/** Apply a preset or free pick accent colour. */
function onPickAccent(color) {
  if (!color) return
  themeApi.setAccent(color)
  accentModel.value = color
}

/** Toggle the world genre palette linkage. */
function onGenreFollow() {
  themeApi.setGenreFollow(theme.value.genreFollow)
}

/** Override the accent colour for this project only. */
function onProjectOverride(color) {
  if (!color || !projectId.value) return
  themeApi.setProjectOverride(projectId.value, color)
  projectOverrideModel.value = color
}

/** Drop the project override so the genre palette or the global accent applies again. */
function onResetProjectOverride() {
  if (!projectId.value) return
  themeApi.removeProjectOverride(projectId.value)
  projectOverrideModel.value = theme.value.accent
}

// ===== Background: one of three mutually exclusive site wide layers =====
const BACKGROUND_HINT_KEYS = {
  solid: 'settings.general.appearance.bgSolidHint',
  cloud: 'settings.general.appearance.bgCloudHint',
  grid: 'settings.general.appearance.bgGridHint'
}
const background = ref(theme.value.background || 'cloud')
const backgroundHint = computed(() => t(BACKGROUND_HINT_KEYS[background.value] || BACKGROUND_HINT_KEYS.cloud))
const cloudTrainResolution = ref(theme.value.cloudTrain?.resolution ?? 0.25)

/**
 * System reduce motion preference.
 *
 * When it is on the grid layer keeps only static lines, and the page has to say so:
 * otherwise a user who picked the tiles sees nothing move and assumes the feature broke.
 */
const reducedMotionQuery = window.matchMedia('(prefers-reduced-motion: reduce)')
const reducedMotion = ref(reducedMotionQuery.matches)
function onReducedMotionChange(e) {
  reducedMotion.value = e.matches
}
reducedMotionQuery.addEventListener?.('change', onReducedMotionChange)

/** Switch the background layer; it hot swaps without a reload. */
function onBackgroundChange() {
  themeApi.setBackground(background.value)
}

/** Set the render resolution, only shown for the cloud train layer. */
function onCloudTrainResolution(v) {
  themeApi.setCloudTrainResolution(v)
}

/** Account form saved: the dialog already reported success, so just close it. */
function onAccountSaved() {
  accountDialog.value = false
}

/** Open the local account dialog. */
function openAccountEditor() {
  accountDialog.value = true
}

const infoForm = reactive({ name: '', code: '', summary: '' })
const savingInfo = ref(false)

const clockForm = reactive({ rate: 24, worldRunning: true, paused: false, worldStartAt: null, worldStartGameHour: 0 })
const savingClock = ref(false)

/** Advanced anchor section, collapsed by default so calibration never blocks routine use. */
const clockAdvOpen = ref([])

/**
 * Authoritative world clock status.
 *
 * World running off means stopped; running with paused means frozen from the world map topbar;
 * otherwise the world advances on its own. Pause has no switch of its own because stopping and
 * pausing have the same effect on the engine.
 */
const CLOCK_STATUS_KEYS = {
  running: { text: 'settings.general.clock.status.running.text', desc: 'settings.general.clock.status.running.desc' },
  paused: { text: 'settings.general.clock.status.paused.text', desc: 'settings.general.clock.status.paused.desc' },
  stopped: { text: 'settings.general.clock.status.stopped.text', desc: 'settings.general.clock.status.stopped.desc' }
}
const clockStatus = computed(() => {
  const kind = !clockForm.worldRunning ? 'stopped' : clockForm.paused ? 'paused' : 'running'
  return { kind, text: t(CLOCK_STATUS_KEYS[kind].text), desc: t(CLOCK_STATUS_KEYS[kind].desc) }
})

// ===== Engine mode and AI intensity: two orthogonal axes on actor_world_engine =====
const RUN_MODE_VALUES = ['minimal', 'standard', 'ultimate']
const AI_INTENSITY_VALUES = ['programmatic', 'light', 'full', 'max']

/** Mode options; labels resolve per render so a locale switch relabels the select. */
const runModes = computed(() =>
  RUN_MODE_VALUES.map((value) => ({ value, label: t(`settings.general.engine.mode.${value}`) }))
)

/** Intensity options, same reasoning as the mode options. */
const aiIntensityLevels = computed(() =>
  AI_INTENSITY_VALUES.map((value) => ({ value, label: t(`settings.general.engine.intensity.${value}`) }))
)

const engineForm = reactive({ runMode: 'standard', aiIntensity: 'full' })
const engineLoading = ref(false)
const savingEngine = ref(false)

/** Label of the current mode, resolved locally so an unknown backend value still reads. */
const runModeLabel = computed(
  () => runModes.value.find((m) => m.value === engineForm.runMode)?.label || engineForm.runMode
)

/** Label of the current intensity. */
const aiIntensityLabel = computed(
  () => aiIntensityLevels.value.find((l) => l.value === engineForm.aiIntensity)?.label || engineForm.aiIntensity
)

/** Load engine mode and AI intensity; the engine row is created lazily, so keep defaults on failure. */
async function loadEngineConfig() {
  if (!projectId.value) return
  engineLoading.value = true
  try {
    const c = await fetchWorldEngineConfig(projectId.value)
    engineForm.runMode = c.runMode || 'standard'
    engineForm.aiIntensity = c.aiIntensity || 'full'
  } catch (_) {
    /* Keep the defaults when the row does not exist yet. */
  } finally {
    engineLoading.value = false
  }
}

/** Save engine mode and AI intensity. */
async function saveEngine() {
  if (!projectId.value) return
  savingEngine.value = true
  try {
    const c = await updateWorldEngineConfig(projectId.value, {
      runMode: engineForm.runMode,
      aiIntensity: engineForm.aiIntensity
    })
    engineForm.runMode = c.runMode
    engineForm.aiIntensity = c.aiIntensity
    ElMessage.success(
      t('settings.general.engine.saved', { runMode: runModeLabel.value, intensity: aiIntensityLabel.value })
    )
  } catch (e) {
    ElMessage.error(e.message || t('settings.general.message.saveFailed'))
  } finally {
    savingEngine.value = false
  }
}

const groupReplies = ref(12)

/** Reply suggestion switch (user-level, same settings row as the reply cap). */
const suggestionsEnabled = ref(true)
const savingSuggestions = ref(false)

/** Local account dialog visibility. */
const accountDialog = ref(false)

/** Load everything the page shows; the global route only needs the group chat cap. */
async function loadAll() {
  if (projectId.value) {
    try {
      const p = await fetchProject(projectId.value)
      Object.assign(infoForm, { name: p.name, code: p.code, summary: p.summary })
    } catch (_) {
      /* Leave the form empty. */
    }
    try {
      const c = await fetchWorldClock(projectId.value)
      if (c) syncClockForm(c)
    } catch (_) {
      /* Leave the clock defaults. */
    }
    // Genre drives the palette preview, so read it before rendering the hint.
    try {
      const w = await fetchWorldSetting(projectId.value)
      worldGenre.value = w?.genre || null
      contentLanguage.value = w?.contentLanguage || 'zh-CN'
      contentLanguageEditable.value = !!w
    } catch (_) {
      /* No genre means the hint stays hidden. */
    }
    await loadEngineConfig()
  }
  try {
    const r = await fetchGroupChatConfig()
    groupReplies.value = r.maxReplies || 12
    suggestionsEnabled.value = r.suggestionsEnabled !== false
  } catch (_) {
    /* Default of 12 replies stands. */
  }
}

/** Save project basics. */
async function saveInfo() {
  if (!projectId.value) return
  if (!infoForm.name.trim()) return ElMessage.warning(t('settings.general.info.nameRequired'))
  savingInfo.value = true
  try {
    await updateProject(projectId.value, {
      name: infoForm.name.trim(),
      code: infoForm.code || null,
      summary: infoForm.summary || null
    })
    ElMessage.success(t('settings.general.info.saved'))
  } catch (e) {
    ElMessage.error(e.message || t('settings.general.message.saveFailed'))
  } finally {
    savingInfo.value = false
  }
}

/** Copy a world clock payload into the form; shared by load, save and rollback. */
function syncClockForm(c) {
  if (!c) return
  clockForm.rate = c.rate || 24
  clockForm.worldRunning = c.worldRunning === 1
  clockForm.paused = !!c.paused
  clockForm.worldStartAt = c.worldStartAt
  clockForm.worldStartGameHour = c.worldStartGameHour || 0
}

/** Re-read the clock after a failed write so the form matches the server again. */
async function reloadClock() {
  try {
    syncClockForm(await fetchWorldClock(projectId.value))
  } catch (_) {
    /* Keep the current form when the read also fails. */
  }
}

/**
 * World running switch, applied immediately.
 *
 * Turning it on also clears pause, otherwise a previously paused world would stay frozen
 * even though the switch reads as running.
 */
async function onWorldRunningChange(v) {
  savingClock.value = true
  try {
    const c = await updateWorldClock(projectId.value, { worldRunning: v ? 1 : 0, paused: v ? false : undefined })
    syncClockForm(c)
    ElMessage.success(t(v ? 'settings.general.message.runningOn' : 'settings.general.message.runningOff'))
  } catch (e) {
    ElMessage.error(e.message || t('settings.general.message.actionFailed'))
    await reloadClock()
  } finally {
    savingClock.value = false
  }
}

/** Time rate, applied immediately. */
async function onRateChange(v) {
  if (v == null) return
  savingClock.value = true
  try {
    const c = await updateWorldClock(projectId.value, { rate: Number(v) })
    syncClockForm(c)
    ElMessage.success(t('settings.general.message.rateSaved', { rate: Number(v) }))
  } catch (e) {
    ElMessage.error(e.message || t('settings.general.message.actionFailed'))
    await reloadClock()
  } finally {
    savingClock.value = false
  }
}

/** Save the anchor fields; unchanged values are echoed back and do not trigger a re-anchor. */
async function saveClock() {
  if (!projectId.value) return
  savingClock.value = true
  try {
    const c = await updateWorldClock(projectId.value, {
      rate: clockForm.rate,
      paused: clockForm.paused,
      worldRunning: clockForm.worldRunning ? 1 : 0,
      worldStartAt: clockForm.worldStartAt || undefined,
      worldStartGameHour: clockForm.worldStartGameHour
    })
    syncClockForm(c)
    ElMessage.success(t('settings.general.clock.saved'))
  } catch (e) {
    ElMessage.error(e.message || t('settings.general.message.saveFailed'))
  } finally {
    savingClock.value = false
  }
}

/** Save the group chat reply cap, which is a global setting. */
async function saveGroupReplies() {
  try {
    const r = await saveGroupChatConfig({ maxReplies: groupReplies.value })
    groupReplies.value = r.maxReplies
    ElMessage.success(t('settings.general.group.saved', { count: r.maxReplies }))
  } catch (e) {
    ElMessage.error(e.message || t('settings.general.message.saveFailed'))
  }
}

/**
 * Save the reply suggestion switch immediately; a switch that needs a separate Save click reads
 * as "did it work?" on a setting whose whole point is saving tokens.
 */
async function onSuggestionsChange(value) {
  savingSuggestions.value = true
  try {
    const r = await saveGroupChatConfig({ suggestionsEnabled: value })
    suggestionsEnabled.value = r.suggestionsEnabled !== false
    ElMessage.success(t('settings.general.suggestions.saved'))
  } catch (e) {
    suggestionsEnabled.value = !value
    ElMessage.error(e.message || t('settings.general.message.saveFailed'))
  } finally {
    savingSuggestions.value = false
  }
}

/**
 * Go back to the world gallery, where export and import live.
 *
 * Uses leaveToLibrary so the world is closed and flushed first: a plain router push would leave
 * it mounted, the gallery card would still read running, and resuming would answer 409 WORLD_BUSY.
 */
function goToLibrary() {
  leaveToLibrary(router)
}

/** Delete the project after a confirmation, then return to the gallery. */
async function doDeleteProject() {
  if (!projectId.value) return
  try {
    await ElMessageBox.confirm(
      t('settings.general.danger.confirm', { name: infoForm.name }),
      t('settings.general.danger.confirmTitle'),
      { type: 'warning' }
    )
    await deleteProject(projectId.value)
    ElMessage.success(t('settings.general.danger.deleted'))
    router.replace('/')
  } catch (_) {
    /* Cancelled by the user or the delete failed. */
  }
}

onMounted(loadAll)
// Settings is entered repeatedly, so the media query listener has to be removed on unmount.
onBeforeUnmount(() => reducedMotionQuery.removeEventListener?.('change', onReducedMotionChange))
</script>

<style scoped>
/* Cards, titles, descriptions and hints come from the global settings page rules; only the
   controls specific to this page are styled here. */
.theme-swatches {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
/* Warning colour: a blocked grid animation must not read as ordinary help text. */
.set-hint-blocked {
  color: var(--el-color-warning);
}
.swatch {
  width: 24px;
  height: 24px;
  border-radius: var(--radius-pill);
  border: 2px solid transparent;
  cursor: pointer;
  padding: 0;
  transition:
    transform var(--duration-hover) var(--ease-standard),
    box-shadow var(--duration-hover) var(--ease-standard);
  box-shadow: var(--shadow-lv1);
}
.swatch:hover {
  transform: scale(1.15);
}
.swatch.active {
  border-color: var(--text-primary);
  box-shadow:
    0 0 0 2px var(--bg-layer-1),
    var(--shadow-lv2);
}
.io-ops {
  display: flex;
  gap: var(--space-3, 12px);
}
.set-hint-btn {
  margin-left: 10px;
}
/* World clock status bar: running, paused or stopped. */
.clock-status-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 9px 14px;
  margin-bottom: 10px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-2);
}
.clock-status-dot {
  width: 9px;
  height: 9px;
  border-radius: var(--radius-circle);
  flex-shrink: 0;
}
.clock-status-bar.is-running {
  border-color: color-mix(in srgb, var(--state-success) 40%, transparent);
}
.clock-status-bar.is-running .clock-status-dot {
  background: var(--state-success);
  box-shadow: 0 0 6px var(--state-success);
}
.clock-status-bar.is-paused {
  border-color: color-mix(in srgb, var(--el-color-warning) 45%, transparent);
}
.clock-status-bar.is-paused .clock-status-dot {
  background: var(--el-color-warning);
}
.clock-status-bar.is-stopped {
  border-color: color-mix(in srgb, var(--text-tertiary) 35%, transparent);
}
.clock-status-bar.is-stopped .clock-status-dot {
  background: var(--text-tertiary);
}
.clock-status-text {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.clock-status-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
/* Anchor section: no default border, header height matching a normal row. */
.clock-adv {
  border: none;
  margin-top: 2px;
}
.clock-adv :deep(.el-collapse-item__header) {
  height: auto;
  line-height: 1.5;
  padding: 6px 0;
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-secondary);
  border-bottom: 1px dashed var(--border-l1);
}
.clock-adv :deep(.el-collapse-item__arrow) {
  color: var(--text-tertiary);
}
.clock-adv-tip {
  display: block;
  margin-bottom: 12px;
}
/* Account dialog: small explanatory line above the form. */
.ac-dialog-desc {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.7;
  margin-bottom: 4px;
}
</style>
