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
  Local account form, the single source of truth shared with the first-run profile stage.

  Three groups: the basic account fields, what characters know about you, and the six
  player persona facets with the AI fill-in.

  It loads the account and player profile, edits them, expands a self introduction into
  persona facets when a model endpoint exists, then saves the account and syncs the
  player profile. Identity and background stay in sync with the persona fields, exactly
  as in the wizard.

  Used by the settings account section and by the /account page; a successful save emits
  `saved` and the host decides whether to navigate away.
-->
<template>
  <el-form :model="form" label-position="top" class="la-form" @submit.prevent>
    <!-- Basics -->
    <div class="la-section">
      <div class="la-section-title">{{ t('account.form.section.base') }}</div>
      <div class="la-grid-2">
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
            <el-avatar :size="44" :src="form.avatarUrl" class="la-avatar">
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
    </div>

    <!-- What characters know about you -->
    <div class="la-section">
      <div class="la-section-title">{{ t('account.form.section.npc') }}</div>
      <div class="la-grid-2">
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
          :rows="4"
          :placeholder="t('account.field.profileTextPlaceholder')"
          clearable
        />
      </el-form-item>
    </div>

    <!-- Player persona facets used by conversation mode -->
    <div class="la-section">
      <div class="la-section-title">{{ t('account.form.section.persona') }}</div>
      <p class="la-sub-desc">{{ t('account.form.section.personaDesc') }}</p>
      <div class="la-grid-2">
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

      <!-- AI fill-in -->
      <div class="la-ai-card" :class="{ 'is-off': !apiConfigured }">
        <div class="la-ai-head">
          <div class="la-ai-title">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('account.form.section.ai') }}
          </div>
          <el-tag v-if="!apiConfigured" size="small" type="info" effect="plain">
            {{ t('account.form.section.aiNeedsModel') }}
          </el-tag>
        </div>
        <p class="la-ai-desc">{{ t('account.form.section.aiDesc') }}</p>
        <el-input
          v-model="selfIntro"
          type="textarea"
          :rows="3"
          maxlength="2000"
          show-word-limit
          :placeholder="t('account.form.section.aiPlaceholder')"
        />
        <div class="la-ai-ops">
          <el-button type="primary" plain :disabled="!apiConfigured" :loading="generating" @click="aiGenerate">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('account.form.section.ai') }}
          </el-button>
          <el-button v-if="generated" size="small" text @click="clearGenerated">
            {{ t('account.form.section.aiClear') }}
          </el-button>
          <span class="la-ai-hint">{{ t('account.form.section.aiHint') }}</span>
        </div>
      </div>
    </div>

    <!-- Save -->
    <div class="la-actions">
      <el-button type="primary" :loading="saving" @click="save">{{ t('account.form.save') }}</el-button>
    </div>
  </el-form>
</template>

<script setup>
/**
 * Local account form, the single source of truth for the account fields and their
 * mapping, identical to the first-run profile stage.
 *
 * Saving writes the local account as onboarded and syncs the player profile: the player
 * name comes from the nickname, and each persona facet is sent as an empty string when
 * blank so the backend clears it. Identity and background prefer the persona value and
 * fall back to the account fields.
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { useAccountStore } from '@/shared/store'
import { t } from '@/i18n'
import { fetchPlayerProfile, savePlayerProfile, fetchModelApis, generatePlayerProfile } from '@/shared/api'

const emit = defineEmits(['saved'])

const account = useAccountStore()
const saving = ref(false)
const generating = ref(false)
const generated = ref(false)
/** Self introduction used by the AI fill-in */
const selfIntro = ref('')

/** Account fields, the first two groups */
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
/** Six persona facets; identity and background stay synced with the account fields */
const persona = reactive({ identity: '', background: '', personality: '', voice: '', goals: '', ability: '' })

/** Whether a model endpoint exists, which gates the AI fill-in */
const apiList = ref([])
const apiConfigured = computed(() => apiList.value.length > 0)

/** Load the account, the player profile and the endpoint state */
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
    /* A missing player profile must not block the form */
  }
  try {
    apiList.value = (await fetchModelApis(null)) || []
  } catch (_) {
    apiList.value = []
  }
}

/** Expand the self introduction into the six facets and preview them without saving */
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

/** Clear the generated facets and the fields synced from them */
function clearGenerated() {
  persona.identity = persona.background = persona.personality = persona.voice = persona.goals = persona.ability = ''
  generated.value = false
  ElMessage.info(t('account.message.cleared'))
}

/** Save the local account and sync the player profile */
async function save() {
  saving.value = true
  try {
    const identity = (persona.identity || form.identity || '').trim()
    const background = (persona.background || form.profileText || '').trim()
    if (identity) form.identity = identity
    if (background) form.profileText = background
    await account.save({ ...form, onboarded: 1 })
    try {
      await savePlayerProfile({
        name: (form.nickname || '').trim() || undefined,
        persona: {
          identity: identity || '',
          background: background || '',
          personality: persona.personality.trim() || '',
          voice: persona.voice.trim() || '',
          goals: persona.goals.trim() || '',
          ability: persona.ability.trim() || ''
        }
      })
    } catch (_) {
      // A failed profile save does not block the account save; settings can retry
    }
    ElMessage.success(t('account.form.saved'))
    emit('saved')
  } catch (e) {
    ElMessage.error(e?.message || t('account.message.saveFailed'))
  } finally {
    saving.value = false
  }
}

onMounted(init)
</script>

<style scoped>
.la-form {
  text-align: left;
}
.la-section {
  margin-bottom: 8px;
}
.la-section-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
  margin: 18px 0 10px;
  padding-left: 10px;
  border-left: 3px solid var(--brand-primary, #1d5cff);
}
.la-sub-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.8;
  margin: 0 0 12px;
}
.la-grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 20px;
}
.avatar-line {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
}
.la-avatar {
  flex-shrink: 0;
  background: var(--brand-gradient, linear-gradient(135deg, #1d5cff, #7b4dff));
}

/* AI fill-in card */
.la-ai-card {
  margin-top: 10px;
  padding: 14px 16px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: linear-gradient(180deg, color-mix(in srgb, var(--brand-primary, #1d5cff) 5%, transparent), transparent);
}
.la-ai-card.is-off {
  opacity: 0.8;
}
.la-ai-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.la-ai-title {
  display: inline-flex;
  align-items: center;
  font-size: var(--fs-body);
  font-weight: 700;
  color: var(--brand-primary, #1d5cff);
}
.la-ai-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.7;
  margin: 8px 0 10px;
}
.la-ai-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  flex-wrap: wrap;
}
.la-ai-hint {
  font-size: var(--fs-meta);
  color: var(--text-placeholder, var(--text-tertiary));
}

/* Save row */
.la-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 8px;
  padding-top: 14px;
  border-top: 1px solid var(--border-light, var(--border-l2));
}

/* Single column below 1024, matching the site-wide breakpoints */
@media (max-width: 1024px) {
  .la-grid-2 {
    grid-template-columns: 1fr;
  }
}
</style>
