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
  <div class="character-view project-col">
    <!-- Left column: character list -->
    <CharacterListPanel
      v-model:type-filter="typeFilter"
      :characters="characters"
      :filtered-chars="filteredChars"
      :current-char="currentChar"
      :generating-all="generatingAll"
      @select-character="selectChar"
      @open-char-dialog="openCharDialog"
      @remove-character="removeCharacter"
      @generate-all="generateAll"
      @open-cast="openAiCast"
    />

    <!-- Right column: character details in tabs -->
    <div class="char-main">
      <!-- Detail header, shown only with a selected character -->
      <div v-if="currentChar" class="detail-header">
        <div class="detail-name">
          {{ currentChar.name }}
          <el-tag v-if="currentChar.isProtagonist === 1" size="small" type="danger">{{
            t('character.view.protagonist')
          }}</el-tag>
          <el-tag v-if="currentChar.type === 'common'" size="small" type="info">{{
            t('character.view.commonType')
          }}</el-tag>
        </div>
        <div class="detail-ops">
          <el-tag v-if="roleCard" size="small" effect="plain" class="card-version">v{{ roleCard.version }}</el-tag>
          <el-button size="small" :loading="generatingMap[currentChar.id]" @click="generateOne(currentChar)">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{
              roleCard ? t('character.view.regenerate') : t('character.view.generateCard')
            }}
          </el-button>
          <el-button size="small" plain @click="openVersions">
            <el-icon><HIcon name="Clock" /></el-icon>&nbsp;{{
              t('character.view.versionHistory')
            }}
          </el-button>
        </div>
      </div>

      <!-- Tab container. infoTab stays here because both columns share it. -->
      <CharacterDetailTabs
        v-model:tab="infoTab"
        :character="currentChar"
        :project-id="projectId"
        :role-card="roleCard"
        :char-refresh-key="charRefreshKey"
        :growth-of="growthOf"
        @edit-character="openCharDialog"
        @generate-card="generateOne"
        @edit-persona="openPersonaEditor"
        @open-versions="openVersions"
        @select-character="selectCharFromTopology"
        @clear-selection="clearSelectionFromTopology"
      />
    </div>

    <!-- Create or edit a character; saving can also generate the profile. -->
    <el-dialog
      v-model="charDialog.visible"
      :title="
        charDialog.editId
          ? t('character.view.charDialog.editTitle')
          : t('character.view.charDialog.createTitle')
      "
      width="640px"
      top="6vh"
    >
      <el-form :model="charDialog.form" label-width="80px">
        <el-form-item :label="t('character.view.charDialog.name')" required>
          <el-input
            v-model="charDialog.form.name"
            maxlength="50"
            :placeholder="t('character.view.charDialog.namePlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('character.view.charDialog.detail')" required>
          <el-input
            v-model="charDialog.form.detail"
            type="textarea"
            :rows="12"
            maxlength="20000"
            show-word-limit
            :placeholder="t('character.view.charDialog.detailPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('character.view.charDialog.importance')">
          <el-rate v-model="charDialog.form.importance" :max="5" />
        </el-form-item>
        <el-form-item :label="t('character.view.charDialog.protagonist')">
          <el-switch v-model="charDialog.form.isProtagonist" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-collapse class="char-adv-collapse">
          <el-collapse-item :title="t('character.view.charDialog.advanced')" name="adv">
            <el-form-item :label="t('character.view.charDialog.title')"
              ><el-input
                v-model="charDialog.form.title"
                maxlength="50"
                :placeholder="t('character.view.charDialog.titlePlaceholder')"
            /></el-form-item>
            <el-form-item :label="t('character.view.charDialog.type')">
              <el-radio-group v-model="charDialog.form.type">
                <el-radio value="special">{{ t('character.view.specialType') }}</el-radio>
                <el-radio value="common">{{ t('character.view.commonType') }}</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item :label="t('character.view.charDialog.location')">
              <el-select
                v-model="charDialog.form.location"
                clearable
                filterable
                allow-create
                default-first-option
                style="width: 100%"
                :placeholder="t('character.view.charDialog.locationPlaceholder')"
              >
                <el-option v-for="loc in locationOptions" :key="loc" :label="loc" :value="loc" />
              </el-select>
            </el-form-item>
          </el-collapse-item>
        </el-collapse>
        <el-form-item :label="t('character.view.charDialog.autoGen')">
          <el-switch v-model="charDialog.autoGen" />
          <span class="char-auto-hint">{{ t('character.view.charDialog.autoGenHint') }}</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="charDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="savingChar" @click="saveChar">
          {{ t('common.action.save')
          }}{{ charDialog.autoGen ? t('character.view.charDialog.autoGenSuffix') : '' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- Legacy raw JSON editor, kept for the G1b placeholder entry. -->
    <el-dialog
      v-model="cardDialog.visible"
      :title="
        t('character.view.cardDialog.title', { name: currentChar?.name || '' })
      "
      width="760px"
      top="6vh"
    >
      <el-alert
        type="warning"
        :closable="false"
        class="card-edit-hint"
        :title="t('character.view.cardDialog.hintTitle')"
        :description="t('character.view.cardDialog.hintDesc')"
      />
      <el-input v-model="cardDialog.persona" type="textarea" :rows="18" class="code-input" spellcheck="false" />
      <template #footer>
        <el-button @click="cardDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="cardDialog.saving" @click="saveCard">{{
          t('character.view.cardDialog.saveNewVersion')
        }}</el-button>
      </template>
    </el-dialog>

    <!-- Profile version history with true snapshots and rollback. -->
    <el-dialog
      v-model="versionDialog"
      :title="t('character.view.versions.title', { name: currentChar?.name || '' })"
      width="760px"
    >
      <div class="version-hint">{{ t('character.view.versions.hint') }}</div>
      <div v-loading="versionLoading" class="version-list">
        <div v-if="versions.length === 0" class="side-empty">
          {{ t('character.view.versions.empty') }}
        </div>
        <div
          v-for="v in [...versions].reverse()"
          :key="v.version"
          class="version-item"
          :class="{ current: v.version === roleCard?.version }"
        >
          <div class="version-head">
            <el-tag size="small" :type="v.version === roleCard?.version ? 'success' : 'info'" effect="plain">
              v{{ v.version }}
              {{ v.version === roleCard?.version ? t('character.view.versions.current') : '' }}
            </el-tag>
            <span class="version-source">{{ sourceLabel(v.source) }}</span>
            <span class="version-time">{{ (v.updatedAt || '').slice(0, 16).replace('T', ' ') }}</span>
            <el-button size="small" text type="primary" @click="viewVersion(v)">{{
              t('character.view.versions.view')
            }}</el-button>
            <el-button
              v-if="v.version !== roleCard?.version"
              size="small"
              text
              type="warning"
              :loading="restoringVersion === v.version"
              @click="restoreFromVersion(v.version)"
              >{{ t('character.view.versions.rollback') }}</el-button
            >
          </div>
          <div v-if="versionDetail?.version === v.version" class="version-detail">
            <!-- Read-only 11-dimension view of a historical version -->
            <PersonaArchivePanel
              :key="'vd-' + versionDetail.version"
              :card="versionDetail"
              compact
              :character-name="currentChar?.name"
            />
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="versionDialog = false">{{ t('common.action.close') }}</el-button>
      </template>
    </el-dialog>

    <!-- Visual profile editor -->
    <PersonaEditorDialog
      v-model:visible="editorVisible"
      :card="editorCard"
      :character-name="currentChar?.name"
      @saved="onEditorSaved"
    />

    <!-- AI cast generation; existing names are never overwritten. -->
    <el-dialog
      v-model="castDialog"
      :title="t('character.view.cast.title')"
      width="520px"
      :close-on-click-modal="false"
      :close-on-press-escape="!castTaskRunning"
    >
      <div class="cast-body">
        <p class="cast-desc">
          {{ t('character.view.cast.desc') }}
        </p>
        <div class="cast-progress">
          <div class="cast-phase">{{ castCurrentLabel }}</div>
          <el-progress
            :percentage="castPercent"
            :status="
              castTaskStatus === 'failed' || castTaskStatus === 'canceled'
                ? 'exception'
                : castTaskStatus === 'succeeded'
                  ? 'success'
                  : undefined
            "
            :stroke-width="8"
          />
          <div class="cast-meta">{{
            t('character.view.cast.stages', {
              done: castDoneCount,
              total: castTotalCount,
              status: castStatusText
            })
          }}</div>
        </div>
        <el-alert
          v-if="castTaskStatus === 'failed' || castTaskStatus === 'canceled'"
          type="error"
          :closable="false"
          show-icon
          :title="t('character.view.cast.failedTitle')"
          :description="castErrorText || t('character.view.cast.failedDesc')"
        />
      </div>
      <template #footer>
        <el-button :disabled="castTaskRunning" @click="castDialog = false">{{
          t('common.action.close')
        }}</el-button>
        <el-button type="primary" :loading="castTaskRunning" :disabled="castTaskRunning" @click="startAiCast">
          {{
            castTaskRunning
              ? t('character.view.cast.generating')
              : castTaskStatus === 'succeeded'
                ? t('character.view.cast.regenerateBatch')
                : t('character.view.cast.start')
          }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Character page. This component owns the detail header, character dialog, legacy JSON
 * editor, version history, AI cast dialog and their wiring; list loading and selection
 * live in useCharacterSelection.
 */
import { nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createCharacter,
  updateCharacter,
  editCharacterCard,
  fetchCharacterCardVersions,
  restoreCharacterCard
} from '@/shared/api'
import PersonaArchivePanel from '../components/PersonaArchivePanel.vue'
// Visual 11-dimension profile editor.
import PersonaEditorDialog from '../components/PersonaEditorDialog.vue'
// Shared source label mapping.
import { sourceLabel } from '../personaArchive'
// Split panels for the left column and tab container.
import CharacterListPanel from '../components/CharacterListPanel.vue'
import CharacterDetailTabs from '../components/CharacterDetailTabs.vue'
// Selection, list loading and cast polling.
import { useCharacterSelection } from '../composables/useCharacterSelection'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const projectId = Number(route.params.id)

// Topology supplement entry: ?from=topology&name=... pre-fills the create dialog.
const fromTopology = route.query.from === 'topology'
const supplementName = route.query.name ? String(route.query.name) : ''

const {
  characters,
  currentChar,
  typeFilter,
  filteredChars,
  generatingMap,
  generatingAll,
  infoTab,
  roleCard,
  growthOf,
  charRefreshKey,
  loadChars,
  loadRoleCard,
  selectChar,
  selectCharFromTopology,
  clearSelectionFromTopology,
  generateOne,
  generateOneById,
  generateAll,
  removeCharacter,
  locationOptions,
  loadLocationOptions,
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
} = useCharacterSelection(projectId)

// ===== Dialogs =====
const charDialog = reactive({
  visible: false,
  editId: null,
  saving: false,
  autoGen: true,
  form: { name: '', title: '', detail: '', type: 'special', importance: 3, isProtagonist: 0, location: '' }
})
// Legacy profile editor keeps only personaJson.
const cardDialog = reactive({ visible: false, persona: '', saving: false })
const versionDialog = ref(false)
const versionLoading = ref(false)
const versions = ref([])
const versionDetail = ref(null)

/** Open the create or edit dialog; new characters default to auto-generating a profile. */
function openCharDialog(row) {
  if (row) {
    charDialog.editId = row.id
    Object.assign(charDialog.form, {
      name: row.name,
      title: row.title,
      detail: row.detail,
      type: row.type,
      importance: row.importance,
      isProtagonist: row.isProtagonist,
      location: row.location || ''
    })
    charDialog.autoGen = true
  } else {
    charDialog.editId = null
    Object.assign(charDialog.form, {
      name: '',
      title: '',
      detail: '',
      type: 'special',
      importance: 3,
      isProtagonist: 0,
      location: ''
    })
    charDialog.autoGen = true
  }
  charDialog.visible = true
}

/** Open the create dialog from the topology supplement entry. */
function openSupplement(name) {
  charDialog.editId = null
  Object.assign(charDialog.form, {
    name: name || '',
    title: '',
    detail: '',
    type: 'special',
    importance: 3,
    isProtagonist: 0,
    location: ''
  })
  charDialog.autoGen = true
  charDialog.visible = true
}

/** Save the character and optionally generate the 11-dimension profile immediately. */
async function saveChar() {
  const f = charDialog.form
  if (!f.name.trim()) return ElMessage.warning(t('character.view.charDialog.nameRequired'))
  if (!f.detail.trim())
    return ElMessage.warning(t('character.view.charDialog.detailRequired'))
  charDialog.saving = true
  try {
    const payload = {
      name: f.name.trim(),
      title: f.title || null,
      detail: f.detail || null,
      type: f.type,
      importance: f.importance,
      isProtagonist: f.isProtagonist,
      location: (f.location || '').trim() || null
    }
    let id = charDialog.editId
    if (id) {
      await updateCharacter(id, payload)
    } else {
      const created = await createCharacter(projectId, payload)
      id = created.id
    }
    charDialog.visible = false
    await loadChars()
    // Generate the profile from the worldview and details when requested.
    if (charDialog.autoGen && f.detail.trim()) {
      await generateOneById(id, t('character.view.quotedName', { name: f.name.trim() }))
      if (currentChar.value?.id === id) {
        await loadRoleCard()
        infoTab.value = 'card'
      }
    }
    ElMessage.success(t('character.view.charDialog.saved'))
    // Return to the topology page after a supplement save.
    if (fromTopology) {
      router.replace(`/world/${projectId}/topology`)
      return
    }
  } catch (e) {
    ElMessage.error(e.message || t('character.view.charDialog.saveFailed'))
  } finally {
    charDialog.saving = false
  }
}

/** Open the legacy whole-profile JSON editor. */
function openCardEdit() {
  if (!roleCard.value) return
  cardDialog.persona = prettyJson(roleCard.value.personaJson)
  cardDialog.visible = true
}

/** Save the legacy JSON editor as a new manual version. */
async function saveCard() {
  cardDialog.saving = true
  try {
    const card = await editCharacterCard(currentChar.value.id, {
      personaJson: cardDialog.persona
    })
    roleCard.value = card
    cardDialog.visible = false
    ElMessage.success(
      t('character.view.cardDialog.savedNewVersion', { version: card.version })
    )
    await loadChars()
  } catch (e) {
    ElMessage.error(e.message || t('character.view.charDialog.saveFailed'))
  } finally {
    cardDialog.saving = false
  }
}

/** Open the version history dialog. */
async function openVersions() {
  versionDialog.value = true
  versionLoading.value = true
  versionDetail.value = null
  try {
    versions.value = await fetchCharacterCardVersions(currentChar.value.id)
  } catch (e) {
    ElMessage.error(e.message || t('character.view.versions.loadFailed'))
    versions.value = []
  } finally {
    versionLoading.value = false
  }
}

// ===== Visual profile editor =====
const editorVisible = ref(false)
const editorCard = ref(null)

/** Open the 11-dimension editor. */
function openPersonaEditor() {
  if (!currentChar.value) return
  editorCard.value = roleCard.value
  editorVisible.value = true
}

/** Refresh the main view after an editor success. */
async function onEditorSaved(card) {
  roleCard.value = card || null
  if (card) {
    editorCard.value = card
    ElMessage.success(t('character.view.editorSaved', { version: card.version }))
  }
  await loadChars()
}

/** Roll back to a version and save it as a new version. */
async function restoreFromVersion(version) {
  restoringVersion.value = version
  try {
    const card = await restoreCharacterCard(currentChar.value.id, version)
    roleCard.value = card
    ElMessage.success(
      t('character.view.versions.rollbackDone', {
        version,
        newVersion: card.version
      })
    )
    await openVersions()
    await loadChars()
  } catch (e) {
    ElMessage.error(
      e.response?.data?.message || e.message || t('character.view.versions.rollbackFailed')
    )
  } finally {
    restoringVersion.value = null
  }
}
const restoringVersion = ref(null)

/** Toggle a historical version's details. */
function viewVersion(v) {
  versionDetail.value = versionDetail.value?.version === v.version ? null : v
}

/** Pretty-print JSON for the legacy editor. */
function prettyJson(text) {
  if (!text) return ''
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch (_) {
    return text || ''
  }
}

onMounted(async () => {
  await loadChars()
  await loadLocationOptions()
  // Prefill the create dialog when arriving from the topology supplement entry.
  if (fromTopology && supplementName) {
    await nextTick()
    openSupplement(supplementName)
  }
})

// Polling cleanup belongs to useCharacterSelection.
</script>

<style scoped>
/* Fill the shell content area instead of using a viewport-height constant. */
.character-view {
  display: flex;
  gap: 16px;
  height: 100%;
  min-height: 0;
}

/* Left-column styles live in CharacterListPanel.vue. */
/* Right column uses the opaque content surface. */
.char-main {
  flex: 1;
  background: var(--surface-content, var(--bg-layer-1));
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  padding: 14px 18px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.detail-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.detail-name {
  font-size: var(--fs-title);
  font-weight: 700;
  color: var(--text-primary);
  display: flex;
  align-items: center;
  gap: 8px;
}
.detail-ops {
  display: flex;
  align-items: center;
  gap: 8px;
}
.card-version {
  margin-right: 4px;
}

/* Phone portrait: the aside rail is a fixed 260px, which left the detail column about 100px wide.
   The two columns stack, the list caps its height and scrolls, and the page scrolls as a whole. */
html[data-viewport='phone'] .character-view {
  flex-direction: column;
  height: auto;
  min-height: 100%;
  gap: 12px;
}
html[data-viewport='phone'] .char-main {
  overflow: visible;
  padding: 12px;
}
html[data-viewport='phone'] .detail-header {
  flex-wrap: wrap;
  gap: 8px;
}
html[data-viewport='phone'] .detail-ops {
  flex: 1 1 100%;
  flex-wrap: wrap;
}
/* Tab styles live in CharacterDetailTabs.vue. */

/* Panel styles live in their own components. */

/* Legacy structured profile styles, currently unreferenced. */
.persona-sections {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.p-section {
}
.p-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: var(--fs-subtitle);
  margin-bottom: 8px;
  padding-bottom: 6px;
  border-bottom: 1px solid var(--border-light);
}
.p-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 8px 16px;
}
.p-cell {
  display: flex;
  gap: 8px;
}
.p-cell .k {
  color: var(--text-secondary);
  font-size: var(--fs-body-sm);
  flex-shrink: 0;
}
.p-cell .v {
  color: var(--text-primary);
  font-size: var(--fs-body);
}
.p-list {
}
.p-label {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin: 8px 0 4px;
}
.p-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.p-text {
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}
.p-none {
  color: var(--text-placeholder);
  font-size: var(--fs-body);
}
.p-bitem {
  margin-bottom: 2px;
}

.side-empty {
  color: var(--text-secondary);
  font-size: var(--fs-body);
  padding: 12px 4px;
}

/* Version history */
.version-hint {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px dashed var(--border-light);
  border-radius: var(--radius-xs);
  padding: 6px 10px;
  margin-bottom: 10px;
  line-height: 1.6;
}
.version-list {
  max-height: 55vh;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.version-item {
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  padding: 10px 12px;
}
.version-item.current {
  border-color: #67c23a;
}
.version-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.version-source {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.version-time {
  font-size: var(--fs-body-sm);
  color: var(--text-placeholder);
  margin-left: auto;
}
.version-detail {
  margin-top: 10px;
}
.card-edit-hint {
  margin-bottom: 10px;
}
.vd-label {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-bottom: 4px;
}
.vd-pre {
  margin: 0 0 10px;
  padding: 10px;
  background: var(--bg-layer-2);
  border-radius: var(--radius-xs);
  font-size: var(--fs-body-sm);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 200px;
  overflow-y: auto;
}

.code-input {
  font-family: var(--font-mono, monospace);
  font-size: var(--fs-body);
}

/* Character create/edit dialog */
.char-adv-collapse {
  margin-bottom: 8px;
  border: none;
}
.char-auto-hint {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-left: 8px;
}

/* ==================== AI cast generation ==================== */
.cast-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.cast-desc {
  margin: 0;
  font-size: var(--fs-body);
  line-height: 1.75;
  color: var(--text-regular);
}
.cast-progress {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: var(--bg-layer-2);
}
.cast-phase {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.cast-meta {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
</style>
