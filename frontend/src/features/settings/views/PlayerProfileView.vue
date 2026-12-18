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
  <div class="settings-stack project-col">
    <PageHeader
      :title="t('playerProfile.header.title')"
      :desc="projectId ? t('playerProfile.header.descProject') : t('playerProfile.header.descGlobal')"
    />

    <!-- Global notice: per-character relationships are edited inside a project -->
    <div v-if="!projectId" class="set-card">
      <div class="set-card-title">{{ t('playerProfile.relations.title') }}</div>
      <div class="set-card-desc">
        {{ t('playerProfile.relations.descLead') }}<b>{{ t('playerProfile.relations.insideProject') }}</b>{{ t('playerProfile.relations.descAfterProject') }}<b>{{ relationRefCount }}</b>{{ t('playerProfile.relations.descAfterCount') }}
      </div>
    </div>

    <!-- Player persona, shared by both modes -->
    <div class="set-card">
      <div class="set-card-head">
        <h3 class="set-card-title">{{ t('playerProfile.persona.title') }}</h3>
        <el-tag size="small" effect="plain">{{ t('playerProfile.persona.tag') }}</el-tag>
      </div>
      <div class="set-card-desc">
        {{ t('playerProfile.persona.desc') }}
      </div>
      <el-form :model="form" label-position="top" class="pp-form">
        <el-form-item :label="t('playerProfile.persona.nameLabel')">
          <el-input v-model="form.name" :placeholder="t('playerProfile.persona.namePlaceholder')" maxlength="64" show-word-limit clearable />
        </el-form-item>
        <div class="pp-grid-2">
          <el-form-item :label="t('playerProfile.persona.identityLabel')">
            <el-input v-model="form.persona.identity" :placeholder="t('playerProfile.persona.identityPlaceholder')" maxlength="255" clearable />
          </el-form-item>
          <el-form-item :label="t('playerProfile.persona.voiceLabel')">
            <el-input v-model="form.persona.voice" :placeholder="t('playerProfile.persona.voicePlaceholder')" maxlength="255" clearable />
          </el-form-item>
          <el-form-item :label="t('playerProfile.persona.personalityLabel')">
            <el-input v-model="form.persona.personality" :placeholder="t('playerProfile.persona.personalityPlaceholder')" maxlength="255" clearable />
          </el-form-item>
          <el-form-item :label="t('playerProfile.persona.goalsLabel')">
            <el-input v-model="form.persona.goals" :placeholder="t('playerProfile.persona.goalsPlaceholder')" maxlength="255" clearable />
          </el-form-item>
          <el-form-item :label="t('playerProfile.persona.abilityLabel')">
            <el-input v-model="form.persona.ability" :placeholder="t('playerProfile.persona.abilityPlaceholder')" maxlength="255" clearable />
          </el-form-item>
          <el-form-item :label="t('playerProfile.persona.backgroundLabel')">
            <el-input
              v-model="form.persona.background"
              type="textarea"
              :rows="3"
              :placeholder="t('playerProfile.persona.backgroundPlaceholder')"
              maxlength="500"
              show-word-limit
              clearable
            />
          </el-form-item>
        </div>
      </el-form>
      <div class="set-actions">
        <el-button type="primary" :loading="savingProfile" @click="saveProfile">{{ t('playerProfile.persona.save') }}</el-button>
      </div>
    </div>

    <!-- Player-character relationships inside a project -->
    <template v-if="projectId">
      <div class="set-card">
        <div class="set-card-head">
          <h3 class="set-card-title">{{ t('playerProfile.relations.title') }}</h3>
          <el-tag size="small" effect="plain">{{ t('playerProfile.relations.tag') }}</el-tag>
        </div>
        <div class="set-card-desc">
          {{ t('playerProfile.relations.projectDesc') }}
        </div>
        <div v-if="characters.length === 0" class="set-tip">
          {{ t('playerProfile.relations.empty') }}
        </div>
        <el-collapse v-else v-model="openRels" class="pp-collapse">
          <el-collapse-item v-for="c in characters" :key="'npc:' + c.id" :name="'npc:' + c.id">
            <template #title>
              <span class="pp-char-title">
                <el-avatar :size="20" class="pp-char-avatar">{{ (c.name || '?').charAt(0) }}</el-avatar>
                <span class="pp-char-name">{{ c.name }}</span>
              </span>
              <el-tag v-if="relRowFor(c).stage" size="small" effect="plain" class="pp-char-stage">
                {{ stageLabel(relRowFor(c).stage) }}
              </el-tag>
            </template>
            <div class="pp-rel-body">
              <div class="pp-rel-left">
                <el-form label-position="top" class="pp-form">
                  <el-form-item :label="t('playerProfile.relations.past')">
                    <el-input
                      v-model="relSettingFor(c).past"
                      type="textarea"
                      :rows="2"
                      maxlength="300"
                      :placeholder="t('playerProfile.relations.pastPlaceholder')"
                    />
                  </el-form-item>
                  <el-form-item :label="t('playerProfile.relations.identity')">
                    <el-input
                      v-model="relSettingFor(c).identity"
                      type="textarea"
                      :rows="2"
                      maxlength="200"
                      :placeholder="t('playerProfile.relations.identityPlaceholder')"
                    />
                  </el-form-item>
                  <el-form-item :label="t('playerProfile.relations.attitude')">
                    <el-input
                      v-model="relSettingFor(c).attitude"
                      type="textarea"
                      :rows="2"
                      maxlength="200"
                      :placeholder="t('playerProfile.relations.attitudePlaceholder')"
                    />
                  </el-form-item>
                </el-form>
              </div>
              <div class="pp-rel-right">
                <div class="pp-rel-row">
                  <span class="pp-rel-label">{{ t('playerProfile.relations.affinity') }}</span>
                  <el-slider
                    v-model="relRowFor(c).affinity"
                    :min="0"
                    :max="100"
                    show-input
                    :show-input-controls="false"
                    size="small"
                    class="pp-rel-slider"
                  />
                </div>
                <div class="pp-rel-row">
                  <span class="pp-rel-label">{{ t('playerProfile.relations.trust') }}</span>
                  <el-slider
                    v-model="relRowFor(c).trust"
                    :min="0"
                    :max="100"
                    show-input
                    :show-input-controls="false"
                    size="small"
                    class="pp-rel-slider"
                  />
                </div>
                <div class="pp-rel-row">
                  <span class="pp-rel-label">{{ t('playerProfile.relations.stage') }}</span>
                  <el-select v-model="relRowFor(c).stage" size="small" style="width: 150px">
                    <el-option v-for="s in STAGES" :key="s" :label="stageLabel(s)" :value="s" />
                  </el-select>
                </div>
                <div class="pp-rel-row">
                  <span class="pp-rel-label">{{ t('playerProfile.relations.note') }}</span>
                  <el-input v-model="relRowFor(c).note" size="small" maxlength="200" clearable :placeholder="t('playerProfile.relations.notePlaceholder')" />
                </div>
                <div v-if="relRowFor(c).stateSummary" class="pp-rel-summary">{{ t('playerProfile.relations.recent', { value: relRowFor(c).stateSummary }) }}</div>
                <div class="pp-rel-save">
                  <el-button size="small" type="primary" plain :loading="savingRel" @click="saveRelation(c)"
                    >{{ t('playerProfile.relations.save') }}</el-button
                  >
                  <span class="pp-rel-hint">{{ t('playerProfile.relations.hint') }}</span>
                </div>
              </div>
            </div>
          </el-collapse-item>
        </el-collapse>
      </div>
    </template>
  </div>
</template>

<script setup>
/**
 * Player profile page shared by global settings and dialogue. It edits the six persona dimensions
 * injected into dialogue context and, inside a project, each character's relationship settings
 * and baselines. Data comes from /api/player-profile and the project relation endpoints.
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  fetchCharacters,
  fetchPlayerProfile,
  savePlayerProfile,
  savePlayerRelationSetting,
  savePlayerRelation,
  fetchPlayerRelations
} from '@/shared/api'
import PageHeader from '@/shared/layout/PageHeader.vue'

const route = useRoute()
const { t } = useI18n()

/** Project id inside a project; null in global settings. */
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))

/** Stage values stored by the backend; labels are translated separately. */
const STAGES = ['陌生', '相识', '相熟', '熟络', '亲密', '知己']

const STAGE_KEYS = {
  陌生: 'stranger',
  相识: 'acquainted',
  相熟: 'familiar',
  熟络: 'close',
  亲密: 'intimate',
  知己: 'confidant'
}

function stageLabel(stage) {
  const key = STAGE_KEYS[stage]
  return key ? t(`playerProfile.stages.${key}`) : stage || ''
}

/** Six persona keys aligned with PlayerProfileService.PERSONA_KEYS. */
const PERSONA_KEYS = ['identity', 'background', 'personality', 'voice', 'goals', 'ability']

const savingProfile = ref(false)
const savingRel = ref(false)
const openRels = ref([])

const characters = ref([])
/** Player name plus the six persona dimensions. */
const form = reactive({
  name: '',
  persona: { identity: '', background: '', personality: '', voice: '', goals: '', ability: '' }
})
/** Per-character relationship settings keyed by characterRef. */
const relSettingsMap = reactive({})
/** Per-character relationship rows keyed by characterRef. */
const relRowsMap = reactive({})

/** Number of characters with saved relationship settings, shown on the global page. */
const relationRefCount = computed(() => Object.keys(relSettingsMap).length)

/** Ensure the settings and row objects exist so v-model never binds to undefined. */
function ensureRel(c) {
  const ref = 'npc:' + c.id
  if (!relSettingsMap[ref]) relSettingsMap[ref] = { past: '', identity: '', attitude: '' }
  if (!relRowsMap[ref]) relRowsMap[ref] = { affinity: 0, trust: 0, stage: '陌生', note: '', stateSummary: '' }
  return relRowsMap[ref]
}

// Render guard: return shared empty objects before a character's row arrives, so el-collapse
// never reads uninitialised data during that brief window.
const EMPTY_REL_SETTING = { past: '', identity: '', attitude: '' }
const EMPTY_REL_ROW = { affinity: 0, trust: 0, stage: '陌生', note: '', stateSummary: '' }
function relSettingFor(c) {
  return relSettingsMap['npc:' + c.id] || EMPTY_REL_SETTING
}
function relRowFor(c) {
  return relRowsMap['npc:' + c.id] || EMPTY_REL_ROW
}

async function load() {
  try {
    const p = await fetchPlayerProfile()
    if (p) {
      form.name = p.name || ''
      for (const k of PERSONA_KEYS) form.persona[k] = p.persona?.[k] || ''
      if (p.relationSettings) {
        for (const [ref, v] of Object.entries(p.relationSettings)) {
          relSettingsMap[ref] = { past: v?.past || '', identity: v?.identity || '', attitude: v?.attitude || '' }
        }
      }
    }
  } catch (e) {
    ElMessage.warning(
      t('playerProfile.messages.loadFailed', {
        message: e?.message || t('playerProfile.messages.unknownError')
      })
    )
  }
  if (!projectId.value) return
  try {
    characters.value = await fetchCharacters(projectId.value)
  } catch (_) {
    characters.value = []
  }
  // Initialise relationship objects before awaiting rows; rendering may happen while the row
  // request is still in flight.
  for (const c of characters.value) ensureRel(c)
  try {
    const rows = await fetchPlayerRelations(projectId.value)
    for (const r of rows) {
      relRowsMap[r.characterRef] = {
        affinity: r.affinity ?? 0,
        trust: r.trust ?? 0,
        stage: r.stage || '陌生',
        note: r.note || '',
        stateSummary: r.stateSummary || ''
      }
    }
  } catch (_) {
    /* Failed row loads do not block the page. */
  }
}

/** Save the user-level player profile. */
async function saveProfile() {
  savingProfile.value = true
  try {
    await savePlayerProfile({ name: form.name.trim() || undefined, persona: { ...form.persona } })
    ElMessage.success(t('playerProfile.messages.saved'))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('playerProfile.messages.saveFailed'))
  } finally {
    savingProfile.value = false
  }
}

/** Save one character's relationship settings and baselines. */
async function saveRelation(c) {
  const ref = 'npc:' + c.id
  savingRel.value = true
  try {
    await savePlayerRelationSetting(ref, { ...relSettingsMap[ref] })
    await savePlayerRelation(projectId.value, ref, {
      affinity: relRowsMap[ref].affinity,
      trust: relRowsMap[ref].trust,
      stage: relRowsMap[ref].stage,
      note: relRowsMap[ref].note
    })
    ElMessage.success(t('playerProfile.messages.relationSaved', { name: c.name }))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('playerProfile.messages.saveFailed'))
  } finally {
    savingRel.value = false
  }
}

onMounted(load)
</script>

<style scoped>
/* Shared settings classes handle cards, headers, actions and hints; only the two-column persona
   grid and relationship rows have page-specific styles. */
.pp-form {
  margin-top: 6px;
}
.pp-grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 20px;
}
.pp-collapse {
  border-top: 1px solid var(--border-l1);
}
.pp-char-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.pp-char-avatar {
  font-size: var(--fs-caption);
  background: var(--brand-gradient, linear-gradient(135deg, #1d5cff, #7b4dff));
}
.pp-char-name {
  font-weight: 600;
  color: var(--text-primary);
}
.pp-char-stage {
  margin-left: 10px;
}
.pp-rel-body {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: 20px;
  padding: 4px 8px 8px;
}
.pp-rel-left {
  min-width: 0;
}
.pp-rel-right {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  padding-top: 2px;
}
.pp-rel-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.pp-rel-label {
  flex-shrink: 0;
  width: 62px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.pp-rel-slider {
  flex: 1;
  min-width: 0;
}
.pp-rel-summary {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  padding: 6px 10px;
  line-height: 1.6;
}
.pp-rel-save {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 6px;
}
.pp-rel-hint {
  font-size: var(--fs-meta);
  color: var(--text-placeholder, var(--text-tertiary));
}
/* Single-column fallback at the site-wide narrow breakpoint. */
@media (max-width: 1024px) {
  .pp-grid-2,
  .pp-rel-body {
    grid-template-columns: 1fr;
  }
}
</style>
