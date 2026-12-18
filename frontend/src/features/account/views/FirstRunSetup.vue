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
<!--
  First-run wizard for new users: splash, then model connection, then my profile.

  The splash shows the brand and slogan for about 1.5 seconds and can be skipped by a
  click. Model connection reuses the settings model provider view and can be skipped;
  without a configured endpoint the AI fill-in button stays disabled. My profile collects
  the basic account fields, what characters know about you, and the six player persona
  facets, with an AI fill-in that expands a self introduction and previews the result
  before saving. Saving writes the local account and the player profile together, and
  identity and background stay in sync with the persona fields.

  Finishing marks the wizard done and arms the seven step gallery tour.

  Layout contract: the header must stay under a quarter of the card. Long explanations
  live in .fr-note, collapsed by default, and the twenty plus profile fields are grouped
  into four collapse sections with only the first open. Restoring a centred heading,
  stepper descriptions or a flat long form squeezes the input area back to half a screen.
-->
<template>
  <div
    class="firstrun-page glass-scene"
    :class="{ 'bg-grid': background === 'grid', 'no-background': background === 'solid' }"
  >
    <!-- Site-wide background choice: solid, cloud train or grid tiles -->
    <CloudTrainBackground v-if="background === 'cloud'" :overrides="cloudTrainOverrides" />
    <GridTileBackground v-else-if="background === 'grid'" :seed="36" />
    <!--
      This page bypasses AppShell, so it draws its own window chrome: a drag strip plus the
      three custom buttons. Without them the borderless window could neither be dragged
      nor minimised during first run.
    -->
    <div class="fr-window-chrome">
      <div class="fr-window-drag" aria-hidden="true"></div>
      <WindowControls standalone />
    </div>
    <!-- Stage 0: splash, shown once per machine -->
    <div v-if="stage === 'splash'" class="fr-splash" @click="finishSplash">
      <div class="fr-splash-inner">
        <div class="fr-splash-logo">Holzyn<span class="fr-splash-logo-sub">Actor</span></div>
        <div class="fr-splash-ring" />
        <div class="fr-splash-title">{{ t('account.firstRun.splash.slogan') }}</div>
        <div class="fr-splash-sub">{{ t('account.firstRun.splash.sub') }}</div>
        <div class="fr-splash-skip">{{ t('account.firstRun.splash.skip') }}</div>
      </div>
    </div>

    <!-- Stage 1 and 2: the wizard card, model connection then my profile -->
    <!-- Glass card of fixed height that scrolls inside, so both stages match -->
    <div v-else-if="stage === 'api' || stage === 'persona'" class="fr-card glass-panel">
      <!--
        Header stays under a quarter of the card: brand and stage title plus the compact
        stepper on the first row, subtitle and completion count on the second. Long
        explanations moved into .fr-note and the collapse sections.
      -->
      <header class="fr-top">
        <div class="fr-top-row">
          <div class="fr-brand">
            <span class="fr-logo">Holzyn<span class="fr-logo-sub">Actor</span></span>
            <span class="fr-brand-sep" aria-hidden="true">/</span>
            <h1 class="fr-title">{{ stageTitle }}</h1>
          </div>
          <CompactStepper
            :items="stageItems"
            :active="stageIndex"
            clickable
            :label="t('account.firstRun.stepsLabel')"
            @select="goStage"
          />
        </div>
        <div class="fr-top-row fr-top-row--sub">
          <p class="fr-sub">{{ stageSub }}</p>
          <span
            v-if="stage === 'persona'"
            class="fr-count"
            :title="t('account.firstRun.filledTitle', { done: filledCount, total: totalCount })"
            >{{ t('account.firstRun.filled', { done: filledCount, total: totalCount }) }}</span
          >
          <span v-else-if="apiConfigured" class="fr-count">
            {{ t('account.firstRun.apiConfigured', { count: apiCount }) }}
          </span>
        </div>
      </header>

      <!-- Form body: the only scrolling region, the page itself never scrolls -->
      <div class="fr-body">
        <!-- Stage 1: model connection -->
        <div v-show="stage === 'api'" class="fr-step">
          <!-- Long explanation moved here, collapsed by default and fully preserved -->
          <section class="fr-note" :class="{ 'is-open': noteOpen.api }">
            <button type="button" class="fr-note-head" :aria-expanded="noteOpen.api" @click="toggleNote('api')">
              <span class="fr-note-title">{{ t('account.firstRun.note.apiTitle') }}</span>
              <span class="fr-note-chev" aria-hidden="true"></span>
            </button>
            <div v-show="noteOpen.api" class="fr-note-body">
              <p>{{ t('account.firstRun.note.apiBody') }}</p>
              <p>{{ t('account.firstRun.note.apiFallback') }}</p>
            </div>
          </section>

          <div class="fr-section">
            <div class="fr-section-head">
              <span class="fr-section-title">{{ t('account.firstRun.api.title') }}</span>
              <span v-if="apiConfigured" class="fr-section-state is-ok">
                {{ t('account.firstRun.api.state', { count: apiCount, names: apiSummary }) }}
              </span>
              <span v-else class="fr-section-state">{{ t('account.firstRun.api.empty') }}</span>
            </div>
            <p class="fr-section-desc">{{ t('account.firstRun.api.desc') }}</p>
            <!-- The same component as the settings page, so the wizard configures exactly
               the same thing instead of a simplified second form -->
            <div class="fr-api-embed">
              <ModelApiSettings embedded compact @changed="loadApis" />
            </div>
          </div>
        </div>

        <!-- Stage 2: my profile, four collapse sections with only the first open -->
        <el-form v-show="stage === 'persona'" :model="form" label-position="top" class="fr-form" @submit.prevent>
          <el-collapse v-model="openSecs" class="fr-collapse">
            <el-collapse-item name="base">
              <template #title>
                <span class="fr-sec-title">{{ t('account.firstRun.section.base') }}</span>
                <span class="fr-sec-meta">{{ secCount.base.done }}/{{ secCount.base.total }}</span>
              </template>
              <div class="fr-grid-2">
                <el-form-item :label="t('account.field.nickname')">
                  <el-input
                    v-model="form.nickname"
                    :placeholder="t('account.field.nicknamePlaceholder')"
                    maxlength="64"
                    show-word-limit
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.avatar')">
                  <div class="avatar-line">
                    <el-avatar :size="40" :src="form.avatarUrl" class="fr-avatar">
                      {{ (form.nickname || 'H').charAt(0) }}
                    </el-avatar>
                    <el-input v-model="form.avatarUrl" :placeholder="t('account.field.avatarPlaceholder')" clearable />
                  </div>
                </el-form-item>
              </div>
              <el-form-item :label="t('account.field.signature')">
                <el-input
                  v-model="form.signature"
                  :placeholder="t('account.field.signaturePlaceholder')"
                  maxlength="255"
                  show-word-limit
                  clearable
                />
              </el-form-item>
            </el-collapse-item>

            <el-collapse-item name="npc">
              <template #title>
                <span class="fr-sec-title">{{ t('account.firstRun.section.npc') }}</span>
                <span class="fr-sec-meta">{{ secCount.npc.done }}/{{ secCount.npc.total }}</span>
              </template>
              <p class="fr-sub-desc">{{ t('account.firstRun.section.npcDesc') }}</p>
              <div class="fr-grid-2">
                <el-form-item :label="t('account.field.identity')">
                  <el-input
                    v-model="form.identity"
                    :placeholder="t('account.field.identityPlaceholder')"
                    maxlength="255"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.occupation')">
                  <el-input
                    v-model="form.occupation"
                    :placeholder="t('account.field.occupationPlaceholder')"
                    maxlength="255"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.hobbies')">
                  <el-input
                    v-model="form.hobbies"
                    :placeholder="t('account.field.hobbiesPlaceholder')"
                    maxlength="512"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.taboos')">
                  <el-input
                    v-model="form.taboos"
                    :placeholder="t('account.field.taboosPlaceholder')"
                    maxlength="512"
                    clearable
                  />
                </el-form-item>
              </div>
              <el-form-item :label="t('account.field.profileText')">
                <el-input
                  v-model="form.profileText"
                  type="textarea"
                  :rows="3"
                  :placeholder="t('account.field.profileTextPlaceholder')"
                  clearable
                />
              </el-form-item>
            </el-collapse-item>

            <!-- Player persona facets used by conversation mode -->
            <el-collapse-item name="persona">
              <template #title>
                <span class="fr-sec-title">{{ t('account.firstRun.section.persona') }}</span>
                <span class="fr-sec-meta">{{ secCount.persona.done }}/{{ secCount.persona.total }}</span>
              </template>
              <p class="fr-sub-desc">{{ t('account.firstRun.section.personaDesc') }}</p>
              <div class="fr-grid-2">
                <el-form-item :label="t('account.field.identity')">
                  <el-input
                    v-model="persona.identity"
                    :placeholder="t('account.field.personaIdentityPlaceholder')"
                    maxlength="255"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.voice')">
                  <el-input
                    v-model="persona.voice"
                    :placeholder="t('account.field.voicePlaceholder')"
                    maxlength="255"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.personality')">
                  <el-input
                    v-model="persona.personality"
                    :placeholder="t('account.field.personalityPlaceholder')"
                    maxlength="255"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.goals')">
                  <el-input
                    v-model="persona.goals"
                    :placeholder="t('account.field.goalsPlaceholder')"
                    maxlength="255"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.ability')">
                  <el-input
                    v-model="persona.ability"
                    :placeholder="t('account.field.abilityPlaceholder')"
                    maxlength="255"
                    clearable
                  />
                </el-form-item>
                <el-form-item :label="t('account.field.background')">
                  <el-input
                    v-model="persona.background"
                    type="textarea"
                    :rows="3"
                    :placeholder="t('account.field.backgroundPlaceholder')"
                    maxlength="500"
                    show-word-limit
                    clearable
                  />
                </el-form-item>
              </div>
            </el-collapse-item>

            <!-- AI fill-in: generates in place and writes back into the sections above -->
            <el-collapse-item name="ai">
              <template #title>
                <span class="fr-sec-title">
                  <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('account.firstRun.section.ai') }}
                </span>
                <el-tag v-if="!apiConfigured" size="small" type="info" effect="plain">
                  {{ t('account.firstRun.section.aiNeedsModel') }}
                </el-tag>
              </template>
              <div class="fr-ai-body" :class="{ 'is-off': !apiConfigured }">
                <p class="fr-ai-desc">{{ t('account.firstRun.section.aiDesc') }}</p>
                <el-input
                  v-model="selfIntro"
                  type="textarea"
                  :rows="3"
                  maxlength="2000"
                  show-word-limit
                  :placeholder="t('account.firstRun.section.aiPlaceholder')"
                />
                <div class="fr-ai-ops">
                  <el-button type="primary" plain :disabled="!apiConfigured" :loading="generating" @click="aiGenerate">
                    <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('account.firstRun.section.ai') }}
                  </el-button>
                  <el-button v-if="generated" size="small" text @click="clearGenerated">
                    {{ t('account.firstRun.section.aiClear') }}
                  </el-button>
                  <span class="fr-ai-hint">{{ t('account.firstRun.section.aiHint') }}</span>
                </div>
              </div>
            </el-collapse-item>
          </el-collapse>
        </el-form>
      </div>
      <!-- /.fr-body -->

      <!-- Footer actions -->
      <div class="fr-actions">
        <el-button v-if="stage === 'persona'" class="fr-back" text @click="stage = 'api'">
          {{ t('account.firstRun.action.prev') }}
        </el-button>
        <el-button v-else class="fr-skip" text @click="toPersona">
          {{ t('account.firstRun.action.skipToPersona') }}
        </el-button>
        <span class="fr-spacer"></span>
        <el-button v-if="stage === 'api'" type="primary" class="fr-next" @click="toPersona">
          {{ t('account.firstRun.action.next') }}
        </el-button>
        <template v-else>
          <el-button class="fr-skip" text @click="skip">{{ t('account.firstRun.action.later') }}</el-button>
          <el-button type="primary" class="fr-save" :loading="saving" @click="finish">
            {{ t('account.firstRun.action.save') }}
          </el-button>
        </template>
      </div>
      <p class="fr-tip">{{ t('account.firstRun.tip') }}</p>
    </div>
  </div>
</template>

<script setup>
/**
 * First-run wizard.
 *
 * Stage machine: splash, shown once per machine, then model connection, which is
 * skippable, then my profile, which includes the AI fill-in, and finally save plus the
 * gallery. Completion arms the seven step tour that FirstRunGuide picks up.
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAccountStore } from '@/shared/store'
import { useTheme } from '@/shared/theme'
import { t } from '@/i18n'
import { savePlayerProfile, fetchPlayerProfile, fetchModelApis, generatePlayerProfile } from '@/shared/api'
// Whole model provider page, reused so the wizard configures exactly what settings does
import ModelApiSettings from '@/features/settings/views/ModelApiSettings.vue'
import { armGuide } from '@/shared/onboarding/firstRunGuide'
import CloudTrainBackground from '@/shared/components/CloudTrainBackground.vue'
import GridTileBackground from '@/shared/components/GridTileBackground.vue'
import CompactStepper from '@/shared/components/CompactStepper.vue'
import WindowControls from '@/shared/layout/WindowControls.vue'
import { useGlassScene } from '@/shared/composables/useGlassScene'

const router = useRouter()
const route = useRoute()
const account = useAccountStore()
const themeApi = useTheme()

/** Cloud train glass scene: puts the glass tokens on body for teleported parts */
useGlassScene()

/** Background mode shared with the rest of the app: solid, cloud or grid */
const background = computed(() => themeApi.theme.value.background || 'cloud')
/** Cloud train render options, only used when the background is cloud */
const cloudTrainOverrides = computed(() => {
  const r = Number(themeApi.theme.value.cloudTrain?.resolution)
  return Number.isFinite(r) && r > 0 ? { resolution: r } : {}
})

const saving = ref(false)
const generating = ref(false)
const generated = ref(false)
/** Current stage: splash, api, persona, or empty while initialising to avoid a flash */
const stage = ref('')

/** Splash seen marker, so a refresh never replays the animation */
const SPLASH_SEEN_KEY = 'holzyn.splash.seen.v1'

const form = reactive({
  nickname: '',
  avatarUrl: '',
  signature: '',
  identity: '',
  occupation: '',
  hobbies: '',
  taboos: '',
  profileText: ''
})

/** Six player persona facets; identity and background stay synced with the account */
const persona = reactive({ identity: '', background: '', personality: '', voice: '', goals: '', ability: '' })

/** Self introduction used by the AI fill-in */
const selfIntro = ref('')

// Header
/**
 * Two stage definitions for the compact stepper. Descriptions only feed the native
 * tooltip, so they cost no vertical space.
 */
const stageItems = computed(() => [
  { key: 'api', title: t('account.firstRun.stage.api.title'), desc: t('account.firstRun.stage.api.desc') },
  { key: 'persona', title: t('account.firstRun.stage.persona.title'), desc: t('account.firstRun.stage.persona.desc') }
])

/** Zero based stage index, matching the stepper */
const stageIndex = computed(() => (stage.value === 'persona' ? 1 : 0))
/** Stage title shown inline next to the brand */
const stageTitle = computed(() =>
  t(stage.value === 'persona' ? 'account.firstRun.stage.persona.title' : 'account.firstRun.stage.api.title')
)
/** One line subtitle; it must stay on a single line on wide screens */
const stageSub = computed(() =>
  t(stage.value === 'persona' ? 'account.firstRun.stage.persona.sub' : 'account.firstRun.stage.api.sub')
)

/**
 * Open collapse sections during the profile stage. Only the first one opens by default,
 * because twenty plus fields at once push everything below the fold.
 */
const openSecs = ref(['base'])

/** Long explanation expansion state, collapsed by default with the text preserved */
const noteOpen = reactive({ api: false })
function toggleNote(key) {
  noteOpen[key] = !noteOpen[key]
}

/** Jump to a stage from the stepper */
function goStage(i) {
  stage.value = i === 0 ? 'api' : 'persona'
}

/** Count non-empty fields, matching the save rules */
function countFilled(obj, keys) {
  return keys.filter((k) => String(obj[k] ?? '').trim()).length
}

/** Filled and total counts per section, shown beside each section title */
const secCount = computed(() => ({
  base: { done: countFilled(form, ['nickname', 'avatarUrl', 'signature']), total: 3 },
  npc: { done: countFilled(form, ['identity', 'occupation', 'hobbies', 'taboos', 'profileText']), total: 5 },
  persona: {
    done: countFilled(persona, ['identity', 'background', 'personality', 'voice', 'goals', 'ability']),
    total: 6
  }
}))
/** Total field count across the three sections */
const totalCount = 14
/** Filled count shown in the header */
const filledCount = computed(() => secCount.value.base.done + secCount.value.npc.done + secCount.value.persona.done)

// Model connection
const apiList = ref([])

/** Any configured user-level endpoint counts as configured */
const apiConfigured = computed(() => apiList.value.length > 0)
const apiCount = computed(() => apiList.value.length)
const apiSummary = computed(() =>
  apiList.value
    .map((a) => a.name || a.model || a.baseUrl)
    .filter(Boolean)
    .join(t('common.text.listSeparator'))
)

/** Load user-level providers; the embedded view calls this back after every reload */
async function loadApis() {
  try {
    apiList.value = (await fetchModelApis(null)) || []
  } catch (_) {
    apiList.value = []
  }
}

// Stage transitions

/** Leave the splash, by click or by timer */
function finishSplash() {
  try {
    localStorage.setItem(SPLASH_SEEN_KEY, '1')
  } catch (_) {
    /* private mode */
  }
  stage.value = 'api'
}

/** Model connection to my profile */
function toPersona() {
  stage.value = 'persona'
}

// AI fill-in

/**
 * Expand the self introduction into the six persona facets and preview them in the form.
 * Identity and background also flow into the account fields.
 */
async function aiGenerate() {
  if (!selfIntro.value.trim()) {
    ElMessage.warning(t('account.message.needIntro'))
    return
  }
  generating.value = true
  try {
    const res = await generatePlayerProfile(selfIntro.value.trim())
    const p = (res && res.persona) || {}
    if (p.identity != null) persona.identity = p.identity
    if (p.background != null) persona.background = p.background
    if (p.personality != null) persona.personality = p.personality
    if (p.voice != null) persona.voice = p.voice
    if (p.goals != null) persona.goals = p.goals
    if (p.ability != null) persona.ability = p.ability
    if (p.identity) form.identity = p.identity
    if (p.background) form.profileText = p.background
    generated.value = true
    ElMessage.success(t('account.message.generated'))
  } catch (e) {
    ElMessage.error(e?.message || t('account.message.generateFailed'))
  } finally {
    generating.value = false
  }
}

/** Clear the generated persona facets and the fields synced from them */
function clearGenerated() {
  persona.identity = persona.background = persona.personality = persona.voice = persona.goals = persona.ability = ''
  generated.value = false
  ElMessage.info(t('account.message.cleared'))
}

// Completion

/** Where to return after the wizard, defaulting to the gallery */
function redirectTo() {
  const target = route.query.redirect
  return typeof target === 'string' && target.startsWith('/') ? target : '/'
}

/** Load existing account and profile data, the provider list, and decide on the splash */
async function init() {
  await account.loadAccount(true)
  const a = account.account
  if (a) {
    form.nickname = a.nickname || ''
    form.avatarUrl = a.avatarUrl || ''
    form.signature = a.signature || ''
    form.identity = a.identity || ''
    form.occupation = a.occupation || ''
    form.hobbies = a.hobbies || ''
    form.taboos = a.taboos || ''
    form.profileText = a.profileText || ''
  }
  try {
    const p = await fetchPlayerProfile()
    if (p) {
      persona.identity = p.persona?.identity || ''
      persona.background = p.persona?.background || ''
      persona.personality = p.persona?.personality || ''
      persona.voice = p.persona?.voice || ''
      persona.goals = p.persona?.goals || ''
      persona.ability = p.persona?.ability || ''
    }
  } catch (_) {
    /* A missing player profile must not block the wizard */
  }
  await loadApis()
  // Splash only when the wizard is unfinished and this machine has not seen it
  const seen = safeGet(SPLASH_SEEN_KEY) === '1'
  stage.value = !account.onboarded && !seen ? 'splash' : 'api'
  if (stage.value === 'splash') {
    setTimeout(finishSplash, 1500)
  }
}

/** Safe localStorage read */
function safeGet(key) {
  try {
    return localStorage.getItem(key)
  } catch (_) {
    return null
  }
}

/**
 * Create or update the player profile, since first run is also when it is first built.
 *
 * Player name comes from the nickname, identity from the account identity, and
 * background from the free form profile. Both stay synced with the persona fields.
 * Failures are fail-open and never block finishing the wizard.
 */
async function syncPlayerProfile() {
  const identity = (persona.identity || form.identity || '').trim()
  const background = (persona.background || form.profileText || '').trim()
  try {
    await savePlayerProfile({
      name: (form.nickname || '').trim() || undefined,
      persona: {
        // Empty strings clear a facet, matching the backend contract
        identity: identity || '',
        background: background || '',
        personality: persona.personality.trim() || '',
        voice: persona.voice.trim() || '',
        goals: persona.goals.trim() || '',
        ability: persona.ability.trim() || ''
      }
    })
  } catch (_) {
    // A failed profile save does not block entry; settings can fill it in later
  }
}

/** Save the account as onboarded and sync the player profile */
async function persistAccount() {
  const identity = (persona.identity || form.identity || '').trim()
  const background = (persona.background || form.profileText || '').trim()
  if (identity) form.identity = identity
  if (background) form.profileText = background
  await account.save({ ...form, onboarded: 1 })
  await syncPlayerProfile()
}

/** Finish the wizard, save, and open the gallery where the tour starts */
async function finish() {
  saving.value = true
  try {
    await persistAccount()
    ElMessage.success(t('account.firstRun.saved'))
    armGuide()
    router.push('/')
  } catch (e) {
    ElMessage.error(e?.message || t('account.message.saveFailed'))
  } finally {
    saving.value = false
  }
}

/** Skip: mark the wizard done without saving; the tour can fill things in later */
async function skip() {
  saving.value = true
  try {
    await account.completeOnboarding()
  } catch (_) {
    // A failed mark does not block entry; the local backend should always be reachable
  } finally {
    saving.value = false
    armGuide()
    router.push(redirectTo())
  }
}

onMounted(init)
</script>

<style scoped>
.firstrun-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 16px;
  /* The background layer paints behind at z-index -1; this only adds a theme aware
     readability scrim taken from --glass-scrim or the lighter grid variant */
  --fr-scrim: var(--glass-scrim, rgba(5, 9, 14, 0.42));
  background:
    radial-gradient(1000px 500px at 12% -10%, rgba(90, 140, 255, 0.12), transparent 60%),
    radial-gradient(800px 460px at 108% 112%, rgba(130, 90, 255, 0.1), transparent 60%), var(--fr-scrim);
}
/* Grid tiles: finer lines and small blocks, so the scrim goes one step lighter */
.firstrun-page.bg-grid {
  --fr-scrim: var(--glass-scrim-grid, var(--glass-scrim, rgba(5, 9, 14, 0.3)));
}
/* Solid background: fall back to the page colour while keeping the glass material */
.firstrun-page.no-background {
  background: var(--bg-page);
}

/* Custom title bar for the borderless window. It sits above the splash layer, which is
   one z step below --z-window, otherwise the window buttons would be unreachable. */
.fr-window-chrome {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  height: var(--shell-topbar-h, 52px);
  display: flex;
  align-items: stretch;
  justify-content: flex-end;
  z-index: var(--z-window, 90);
}
.fr-window-drag {
  flex: 1;
  -webkit-app-region: drag;
  app-region: drag;
}

/* Splash: brand wordmark, halo ring and a fade in, with the cloud train behind */
.fr-splash {
  position: fixed;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  user-select: none;
  background:
    radial-gradient(1000px 600px at 50% 30%, rgba(90, 140, 255, 0.14), transparent 60%),
    radial-gradient(800px 500px at 80% 90%, rgba(130, 90, 255, 0.12), transparent 60%),
    var(--glass-scrim, rgba(5, 9, 14, 0.35));
  z-index: calc(var(--z-window, 90) - 1);
}
.fr-splash-inner {
  text-align: center;
  animation: frSplashIn var(--anim-quick) var(--ease-standard) both;
}
@keyframes frSplashIn {
  from {
    opacity: 0;
    transform: scale(0.94);
  }
  to {
    opacity: 1;
    transform: scale(1);
  }
}
.fr-splash-logo {
  font-size: var(--fs-display);
  font-weight: 700;
  letter-spacing: 1px;
  color: var(--brand-primary, #1d5cff);
  animation: frSplashFloat var(--anim-drift) var(--ease-standard) infinite;
}
.fr-splash-logo-sub {
  font-size: var(--fs-headline);
  font-weight: 600;
  color: var(--text-secondary);
  margin-left: 6px;
}
@keyframes frSplashFloat {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-6px);
  }
}
/* Halo ring, purely decorative */
.fr-splash-ring {
  width: 96px;
  height: 96px;
  margin: 26px auto 20px;
  border-radius: var(--radius-circle);
  border: 3px solid color-mix(in srgb, var(--brand-primary, #1d5cff) 30%, transparent);
  border-top-color: var(--brand-primary, #1d5cff);
  animation: frSplashSpin var(--anim-pulse) linear infinite;
}
@keyframes frSplashSpin {
  to {
    transform: rotate(360deg);
  }
}
.fr-splash-title {
  font-size: var(--fs-headline);
  font-weight: 700;
  color: var(--text-primary);
}
.fr-splash-sub {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  margin-top: 8px;
}
.fr-splash-skip {
  font-size: var(--fs-meta);
  color: var(--text-placeholder, var(--text-tertiary));
  margin-top: 26px;
}

/* Wizard card: liquid glass, content driven height, scrolling inside.
   Width 880 because 720 left large empty gutters on a 1920 screen while squeezing the
   form; height is content driven with a cap so a collapsed state leaves no dead space. */
.fr-card {
  width: 100%;
  max-width: min(880px, calc(100vw - 32px));
  border-radius: var(--radius-md);
  padding: 18px 30px 16px;
  display: flex;
  flex-direction: column;
  /* The floor keeps a short state from collapsing into a strip; that state is the worst
     header to card ratio on the page */
  min-height: 400px;
  max-height: calc(100vh - 88px);
}
/* Form body: the only scrolling region, sized by content when it fits */
.fr-body {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding-right: 6px;
  margin-right: -6px;
  overscroll-behavior: contain;
}
.fr-body::-webkit-scrollbar {
  width: 6px;
}
.fr-body::-webkit-scrollbar-thumb {
  background: var(--scrollbar-thumb, rgba(255, 255, 255, 0.24));
  border-radius: var(--radius-xs);
}
.fr-body::-webkit-scrollbar-track {
  background: transparent;
}

/* Header: brand and stage title plus stepper on row one, subtitle and count on row two.
   Two rows measure about 70px, keeping the header under a quarter of the card. */
.fr-top {
  flex: 0 0 auto;
  padding-bottom: 9px;
  border-bottom: 1px solid var(--border-l1);
  margin-bottom: 12px;
}
.fr-top-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  min-width: 0;
}
.fr-brand {
  display: flex;
  align-items: baseline;
  gap: 7px;
  min-width: 0;
}
.fr-logo {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  letter-spacing: 0.3px;
  color: var(--brand-primary, #1d5cff);
  white-space: nowrap;
}
.fr-logo-sub {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-secondary);
  margin-left: 3px;
}
.fr-brand-sep {
  font-size: var(--fs-body);
  color: var(--text-placeholder, var(--text-tertiary));
}
.fr-title {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  margin: 0;
  color: var(--text-primary);
  white-space: nowrap;
}
.fr-top-row--sub {
  margin-top: 5px;
}
.fr-sub {
  margin: 0;
  min-width: 0;
  font-size: var(--fs-body-sm);
  line-height: 1.5;
  color: var(--text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fr-count {
  flex: 0 0 auto;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
  padding: 1px 8px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
}

/* Long explanation, collapsed by default with the full text preserved */
.fr-note {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--accent-softer);
  margin: 0 0 12px;
  overflow: hidden;
}
.fr-note-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 7px 12px;
  border: 0;
  background: transparent;
  cursor: pointer;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  text-align: left;
}
.fr-note-head:hover {
  color: var(--accent-text);
}
.fr-note-title {
  font-weight: 600;
}
/* CSS chevron: HIcon maps ArrowDown and ArrowUp to the drawer glyph */
.fr-note-chev {
  flex: 0 0 auto;
  width: 7px;
  height: 7px;
  margin-right: 2px;
  border-right: 1.5px solid currentColor;
  border-bottom: 1.5px solid currentColor;
  transform: rotate(-45deg);
  transition: transform var(--duration-control) var(--ease-standard);
}
.fr-note.is-open .fr-note-chev {
  transform: rotate(45deg);
}
.fr-note-body {
  padding: 0 12px 9px;
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  color: var(--text-secondary);
}
.fr-note-body p {
  margin: 0 0 6px;
}
.fr-note-body p:last-child {
  margin-bottom: 0;
}

/* Profile sections: el-collapse with compact sizing and borders */
.fr-collapse {
  border: 0;
  --el-collapse-border-color: var(--border-l1);
  --el-collapse-header-height: 36px;
  --el-collapse-header-bg-color: transparent;
  --el-collapse-content-bg-color: transparent;
  --el-collapse-header-font-size: var(--fs-body);
  --el-collapse-content-font-size: var(--fs-body);
}
.fr-collapse :deep(.el-collapse-item__header) {
  font-weight: 600;
  color: var(--text-primary);
  padding: 0 2px;
}
.fr-collapse :deep(.el-collapse-item__arrow) {
  color: var(--text-tertiary);
  margin-left: 8px;
}
.fr-collapse :deep(.el-collapse-item__title) {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.fr-collapse :deep(.el-collapse-item__wrap) {
  border-bottom: 0;
}
.fr-collapse :deep(.el-collapse-item__content) {
  padding: 8px 2px 6px;
  line-height: 1.6;
}
.fr-sec-title {
  display: inline-flex;
  align-items: center;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fr-sec-meta {
  margin-left: auto;
  font-size: var(--fs-meta);
  font-weight: 400;
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.fr-form {
  text-align: left;
}
.fr-step {
  text-align: left;
}
/* Form density: label, input and a 12px gap keeps two rows visible at 720 height */
.fr-card :deep(.el-form-item) {
  margin-bottom: 12px;
}
.fr-card :deep(.el-form-item__label) {
  padding-bottom: 2px;
  font-size: var(--fs-body);
  line-height: 1.4;
}
.fr-section {
  margin-bottom: 8px;
}
.fr-section-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
  margin: 12px 0 8px;
  padding-left: 10px;
  border-left: 3px solid var(--brand-primary, #1d5cff);
}
.fr-sub-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.7;
  margin: 0 0 10px;
}
.fr-grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}
.avatar-line {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
}
.fr-avatar {
  flex-shrink: 0;
  background: var(--brand-gradient, linear-gradient(135deg, #1d5cff, #7b4dff));
}

/* Stage 1: the model provider page embedded whole, with only an outer shell here */
.fr-section-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
}
.fr-section-head .fr-section-title {
  margin: 0 0 6px;
}
.fr-section-state {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.fr-section-state.is-ok {
  color: var(--state-success);
}
.fr-section-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.7;
  margin: 0 0 10px;
}
/* The embedded view brings its own card layer; keep a single divider to avoid a double border */
.fr-api-embed {
  border-top: 1px solid var(--border-light);
  padding-top: 8px;
}
.fr-api-embed :deep(.model-api-view) {
  padding: 0;
}

/* AI fill-in, now its own collapse section so it needs no inner bordered card */
.fr-ai-body {
  padding: 2px 0 0;
}
.fr-ai-body.is-off {
  opacity: 0.75;
}
.fr-ai-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.7;
  margin: 0 0 8px;
}
.fr-ai-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  flex-wrap: wrap;
}
.fr-ai-hint {
  font-size: var(--fs-meta);
  color: var(--text-placeholder, var(--text-tertiary));
}

/* Footer actions, kept compact so the form keeps its height */
.fr-actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 12px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--border-light, var(--border-l2));
  flex-shrink: 0;
}
.fr-spacer {
  flex: 1;
}
.fr-skip {
  color: var(--text-secondary);
}
.fr-save {
  min-width: 150px;
}
.fr-tip {
  font-size: var(--fs-meta);
  color: var(--text-placeholder, var(--text-tertiary));
  margin: 8px 0 0;
  text-align: center;
  flex-shrink: 0;
}

/* Single column below 1024, matching the site-wide breakpoints */
@media (max-width: 1024px) {
  .fr-grid-2 {
    grid-template-columns: 1fr;
  }
  .fr-card {
    padding: 16px 16px 14px;
    max-width: calc(100vw - 24px);
  }
  /* Narrow screens may wrap the subtitle; wide screens keep it on one line */
  .fr-sub {
    white-space: normal;
  }
  .fr-top-row {
    flex-wrap: wrap;
  }
}
</style>
