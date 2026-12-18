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

  Character detail · memory tab panel.

  Six data groups and three dialogs used to stack in one scroll: two long lists, a health grid and
  a decision log, all visible at once with nineteen buttons. The segmented control below shows one
  layer at a time, which is what the "one screen holds three blocks" rule asks for; per-row actions
  moved into a single menu so a row no longer carries three buttons. The read-only governance layer
  lives in its own component.
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState
      size="inline"
      icon="ic_public_contacts"
      :title="t('character.memory.selectCharacter')"
    />
  </div>
  <template v-else>
    <!-- Header: the segment picks the layer, two resident controls act on it. Extraction is the
         only action worth a permanent button; injection preview and maintenance are rare. -->
    <div class="memory-ops">
      <el-radio-group v-model="section" size="small" class="memory-seg">
        <el-radio-button v-for="s in SECTIONS" :key="s.value" :value="s.value">{{
          t(`character.memory.sections.${s.value}`)
        }}</el-radio-button>
      </el-radio-group>
      <div class="memory-ops-right">
        <el-button size="small" text type="primary" :loading="extracting" @click="doExtractMemories">
          {{ t('character.memory.extract') }}
        </el-button>
        <el-dropdown trigger="click" placement="bottom-end" @command="onOpsCommand">
          <el-button size="small" text type="info">{{ t('common.action.more') }}</el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="preview">{{
                t('character.memory.injectionPreview')
              }}</el-dropdown-item>
              <el-dropdown-item command="maintenance" divided>{{
                t('character.memory.maintenance')
              }}</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button size="small" text :loading="sectionLoading" @click="refreshSection">{{
          t('common.action.refresh')
        }}</el-button>
      </div>
    </div>
    <p class="memory-hint">{{ t(`character.memory.hints.${section}`) }}</p>

    <!-- L2 long-term memory -->
    <div v-if="section === 'long'" v-loading="memoryLoading" class="memory-list">
      <div v-if="memories.length === 0" class="side-empty">{{ t('character.memory.noMemories') }}</div>
      <div v-for="m in memories" :key="m.id" class="memory-item" :class="memoryClass(m)">
        <div class="memory-head">
          <el-tag size="small" :type="typeTag(m)" effect="plain">{{ typeLabel(m) }}</el-tag>
          <el-tag size="small" :type="impTag(m.importance)" effect="light">{{
            t('character.memory.importance', { value: m.importance })
          }}</el-tag>
          <el-dropdown
            class="memory-more"
            trigger="click"
            placement="bottom-end"
            @command="(c) => onMemoryCommand(c, m)"
          >
            <el-button
              size="small"
              text
              class="memory-more-btn"
              :title="t('common.action.more')"
              >⋯</el-button
            >
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="edit">{{
                  t('character.memory.editVersion')
                }}</el-dropdown-item>
                <el-dropdown-item command="archive">{{ t('common.action.archive') }}</el-dropdown-item>
                <el-dropdown-item command="delete" divided>{{
                  t('common.action.delete')
                }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
        <div class="memory-content">{{ m.content }}</div>
      </div>
    </div>

    <!-- L3 core memory: a read-only static baseline plus editable blocks -->
    <div v-else-if="section === 'core'" class="core-memory-sec">
      <div class="sec-head">
        <span class="sec-note">{{ t('character.memory.alwaysInjected') }}</span>
        <el-button size="small" type="primary" plain @click="openCoreBlockDialog()">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('character.memory.newCoreBlock') }}
        </el-button>
      </div>
      <div v-loading="coreMemoryLoading" class="core-memory-body">
        <div v-if="coreBaselineText" class="core-baseline">
          <div class="core-baseline-title">{{ t('character.memory.baselineTitle') }}</div>
          <div class="core-baseline-text">{{ coreBaselineText }}</div>
        </div>
        <div v-if="coreBlocks.length === 0 && !coreBaselineText" class="side-empty">
          {{ t('character.memory.coreEmpty') }}
        </div>
        <div v-for="b in coreBlocks" :key="b.id" class="core-block-item">
          <div class="core-block-head">
            <el-tag size="small" :type="coreBlockTag(b)" effect="plain">{{ b.blockKey.startsWith('custom:') ? b.blockName || b.blockKey : (coreBlockKeyLabel(b.blockKey)) }}</el-tag>
            <el-tag size="small" effect="light">{{
              t('character.memory.importance', { value: b.importance })
            }}</el-tag>
            <el-tag size="small" effect="plain" :type="b.editableByAgent === 0 ? 'info' : 'warning'">
              {{
                b.editableByAgent === 0
                  ? t('character.memory.editableByUser')
                  : t('character.memory.editableByAgent')
              }}
            </el-tag>
            <span class="core-block-version">v{{ b.version }}</span>
            <el-dropdown
              class="memory-more"
              trigger="click"
              placement="bottom-end"
              @command="(c) => onCoreBlockCommand(c, b)"
            >
              <el-button
                size="small"
                text
                class="memory-more-btn"
                :title="t('common.action.more')"
                >⋯</el-button
              >
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="edit">{{ t('common.action.edit') }}</el-dropdown-item>
                  <el-dropdown-item command="archive">{{
                    t('common.action.archive')
                  }}</el-dropdown-item>
                  <el-dropdown-item command="delete" divided>{{
                    t('common.action.delete')
                  }}</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
          <div class="core-block-content">{{ b.content }}</div>
        </div>
      </div>
    </div>

    <!-- L1 working memory and its Ebbinghaus blur state -->
    <template v-else-if="section === 'working'">
      <div class="working-memory-sec">
        <div class="sec-head">
          <span class="sec-note">{{ t('character.memory.workingHint') }}</span>
        </div>
        <div v-loading="workingMemoryLoading" class="working-memory-list">
          <div v-if="workingMemories.length === 0" class="side-empty">
            {{ t('character.memory.workingEmpty') }}
          </div>
          <div v-for="w in workingMemories" :key="w.id" class="working-memory-item">
            <div class="working-memory-head">
              <el-tag size="small" :type="workingTypeTag(w)" effect="plain">{{ workingTypeLabel(w) }}</el-tag>
              <el-tag v-if="w.importanceHint" size="small" effect="light">{{
                t('character.memory.suggestedImportance', { value: w.importanceHint })
              }}</el-tag>
              <span class="working-memory-time">{{ fmtTime(w.createdAt) }}</span>
            </div>
            <div class="working-memory-content">{{ w.content }}</div>
          </div>
        </div>
      </div>
      <div class="working-memory-sec">
        <div class="sec-head">
          <span class="sec-note">{{ t('character.memory.fuzzHint') }}</span>
        </div>
        <div v-loading="fuzzLoading" class="working-memory-list">
          <div v-if="fuzzStates.length === 0" class="side-empty">
            {{ t('character.memory.fuzzEmpty') }}
          </div>
          <div v-for="f in fuzzStates" :key="f.id" class="working-memory-item">
            <div class="working-memory-head">
              <el-tag size="small" :type="fuzzLevelTag(f.fuzzLevel)" effect="light">{{
                t('character.memory.fuzzPercent', {
                  value: Math.round(f.fuzzLevel * 100)
                })
              }}</el-tag>
              <el-tag size="small" effect="plain" :type="fuzzStatusTag(f.status)">{{ fuzzStatusLabel(f.status) }}</el-tag>
              <el-tag v-if="f.retrievalCount" size="small" effect="plain" type="info">{{
                t('character.memory.retrievalCount', { value: f.retrievalCount })
              }}</el-tag>
              <span v-if="f.distilledMemoryId" class="working-memory-time mono">{{
                t('character.memory.distilledTo', { id: f.distilledMemoryId })
              }}</span>
              <span class="working-memory-time mono">{{
                t('character.memory.recheckAt', {
                  time: gameSecondText(f.nextFuzzGameSecond)
                })
              }}</span>
              <el-button class="memory-op" size="small" text type="primary"
                         :loading="fuzzTriggerId === f.memoryWorkingId"
                         @click="doTriggerFuzz(f)" :title="t('character.memory.fuzzNowTitle')">{{
                           t('character.memory.fuzzNow')
                         }}</el-button>
            </div>
            <div class="working-memory-content">{{ f.currentContent }}</div>
            <div v-if="f.originalContent !== f.currentContent" class="fuzz-original">
              <span class="fuzz-original-label">{{ t('character.memory.originalLabel') }}</span
              >{{ f.originalContent }}
            </div>
          </div>
        </div>
      </div>
    </template>

    <!-- Governance layer: read-only diagnostics, extracted so this panel keeps four layers -->
    <CharacterMemoryGovernance
      v-else
      ref="governRef"
      :character="character"
      :project-id="projectId"
      :reload-key="reloadKey"
    />

    <!-- Core block create/edit dialog -->
    <el-dialog
      v-model="coreBlockDialog.visible"
      :title="
        coreBlockDialog.editId
          ? t('character.memory.dialog.editCoreBlock')
          : t('character.memory.dialog.newCoreBlock')
      "
      width="560px"
      top="8vh"
    >
      <el-form :model="coreBlockDialog.form" label-width="110px">
        <el-form-item
          v-if="!coreBlockDialog.editId"
          :label="t('character.memory.dialog.blockKey')"
          required
        >
          <el-select v-model="coreBlockDialog.form.blockKey" filterable allow-create default-first-option style="width: 100%"
            :placeholder="t('character.memory.dialog.blockKeyPlaceholder')">
            <el-option
              v-for="key in CORE_BLOCK_KEYS"
              :key="key"
              :label="`${key} · ${t(`character.memory.coreBlockKeys.${key}`)}`"
              :value="key"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-else :label="t('character.memory.dialog.blockKey')">
          <el-tag effect="plain">{{ coreBlockKeyLabel(coreBlockDialog.form.blockKey) }}</el-tag>
        </el-form-item>
        <el-form-item :label="t('character.memory.dialog.blockName')">
          <el-input
            v-model="coreBlockDialog.form.blockName"
            maxlength="100"
            :placeholder="t('character.memory.dialog.blockNamePlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('character.memory.dialog.content')" required>
          <el-input v-model="coreBlockDialog.form.content" type="textarea" :rows="5" maxlength="400" show-word-limit
            :placeholder="t('character.memory.dialog.coreContentPlaceholder')" />
        </el-form-item>
        <el-form-item :label="t('character.memory.dialog.importance')">
          <el-rate v-model="coreBlockDialog.form.importance" :max="5" />
          <span class="core-block-hint">{{ t('character.memory.dialog.importanceHint') }}</span>
        </el-form-item>
        <el-form-item :label="t('character.memory.dialog.agentEdit')">
          <el-switch v-model="coreBlockDialog.form.editableByAgent" :active-value="1" :inactive-value="0"
            :active-text="t('character.memory.dialog.allowAgentEdit')"
            :inactive-text="t('character.memory.dialog.readonlyBlock')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="coreBlockDialog.visible = false">{{
          t('common.action.cancel')
        }}</el-button>
        <el-button type="primary" :loading="savingCoreBlock" @click="saveCoreBlock">{{
          t('common.action.save')
        }}</el-button>
      </template>
    </el-dialog>

    <!-- L2 memory edit dialog: the write bumps the version and archives the old row -->
    <el-dialog
      v-model="editMemoryDialog.visible"
      :title="t('character.memory.dialog.editMemory')"
      width="560px"
    >
      <div class="edit-memory-hint">{{ t('character.memory.dialog.editMemoryHint') }}</div>
      <el-form label-width="70px">
        <el-form-item :label="t('character.memory.dialog.content')" required>
          <el-input v-model="editMemoryDialog.form.content" type="textarea" :rows="6" show-word-limit
            :placeholder="t('character.memory.dialog.memoryContentPlaceholder')" />
        </el-form-item>
        <el-form-item :label="t('character.memory.dialog.importance')">
          <el-rate v-model="editMemoryDialog.form.importance" :max="5" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editMemoryDialog.visible = false">{{
          t('common.action.cancel')
        }}</el-button>
        <el-button type="primary" :loading="editMemoryDialog.saving" @click="saveEditMemory">{{
          t('common.action.save')
        }}</el-button>
      </template>
    </el-dialog>

    <!-- Injection preview dialog: segment text, hit scores and the token budget per scenario -->
    <el-dialog
      v-model="injectionDialog.visible"
      :title="t('character.memory.dialog.injectionTitle')"
      width="720px"
    >
      <div class="ip-controls">
        <el-select v-model="injectionDialog.scenario" size="small" style="width: 150px" @change="loadInjectionPreview">
          <el-option
            v-for="s in injectionScenarios"
            :key="s.value"
            :label="t(`character.memory.scenarios.${s.value}`)"
            :value="s.value"
          />
        </el-select>
        <el-input
          v-model="injectionDialog.query"
          size="small"
          :placeholder="t('character.memory.dialog.queryPlaceholder')"
          style="width: 220px"
          clearable
          @keyup.enter="loadInjectionPreview"
        />
        <el-button
          size="small"
          type="primary"
          :loading="injectionDialog.loading"
          @click="loadInjectionPreview"
          >{{ t('common.action.preview') }}</el-button
        >
        <span v-if="injectionDialog.data" class="ip-total dim">{{
          t('character.memory.dialog.totalTokens', {
            tokens: injectionDialog.data.totalTokens,
            scenario: injectionDialog.scenario
          })
        }}</span>
      </div>
      <div v-if="injectionDialog.data" class="ip-body">
        <div v-if="injectionDialog.data.segments.length === 0" class="side-empty">
          {{ t('character.memory.dialog.emptyInjection') }}
        </div>
        <div v-for="seg in injectionDialog.data.segments" :key="seg.key" class="ip-seg">
          <div class="ip-seg-head">
            <span class="mono ip-key">{{ seg.key }}</span>
            <span class="ip-title">{{ seg.title }}</span>
            <span class="dim mono">≈ {{ seg.tokens }} token</span>
          </div>
          <pre class="ip-text">{{ seg.text }}</pre>
          <div v-if="seg.hits && seg.hits.length" class="ip-hits">
            <div v-for="h in seg.hits" :key="h.id" class="ip-hit">
              <span class="mono dim">#{{ h.id }}</span>
              <el-tag size="small" effect="plain" :type="hitTypeTag(h.type)">{{ hitTypeLabel(h.type) }}</el-tag>
              <span class="dim">{{
                t('character.memory.hitScore', {
                  importance: h.importance,
                  score: h.score
                })
              }}</span>
              <el-tag v-if="h.stale" size="small" type="warning">{{
                t('character.memory.dialog.stale')
              }}</el-tag>
              <span class="ip-hit-content">{{ h.content }}</span>
            </div>
          </div>
        </div>
      </div>
      <div v-else class="dim">{{ t('character.memory.dialog.injectionHint') }}</div>
    </el-dialog>
  </template>
</template>

<script setup>
/**
 * Character detail · memory panel.
 *
 * Four layers with their own endpoints and three dialogs live here; the panel takes two inputs
 * (the character and the project id) so the parent no longer decides when memory loads. Extraction
 * runs asynchronously after a reply, so switching back to the tab reloads instead of trusting what
 * is on screen.
 */
import { computed, reactive, ref, watch, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchMemories, deleteMemory, extractCharacterMemories, fetchWorkingMemories,
  fetchCoreMemories, createCoreBlock, updateCoreBlock, deleteCoreBlock,
  updateMemory, manualArchive, fetchInjectionPreview, consolidateMemory,
  fetchFuzzStates, triggerFuzz
} from '@/shared/api'
// Identifiers are always npc:{id}; special:/crowd: were retired in G1a
import { npcRef } from '@/shared/npcRef'
import EmptyState from '@/shared/components/EmptyState.vue'
import CharacterMemoryGovernance from './CharacterMemoryGovernance.vue'

const { t } = useI18n()

const props = defineProps({
  /** Selected character; null shows the guide empty state */
  character: { type: Object, default: null },
  /** Owning project id, first argument of every call in this panel */
  projectId: { type: Number, required: true }
})

/** Memory layers, ordered from long-lived to diagnostic */
const SECTIONS = [{ value: 'long' }, { value: 'core' }, { value: 'working' }, { value: 'govern' }]

/** Standard core block keys offered when creating a block */
const CORE_BLOCK_KEYS = ['identity', 'personality', 'beliefs', 'values', 'goals', 'relations']

/** Active layer */
const section = ref('long')
/** Bumped on reload so the governance child refetches without a character change */
const reloadKey = ref(0)
/** Governance child, used for the header refresh */
const governRef = ref(null)

const memories = ref([])
const memoryLoading = ref(false)
const extracting = ref(false)
// L1 working memory: active items (drafts, tasks, context, perception)
const workingMemories = ref([])
const workingMemoryLoading = ref(false)
// L3 core memory: read-only baseline plus editable blocks
const coreBlocks = ref([])
const coreBaselineText = ref('')
const coreMemoryLoading = ref(false)
const savingCoreBlock = ref(false)
const coreBlockDialog = reactive({
  visible: false, editId: null,
  form: { blockKey: 'beliefs', blockName: '', content: '', importance: 3, editableByAgent: 1 }
})
const editMemoryDialog = reactive({ visible: false, editId: null, saving: false, form: { content: '', importance: 3 } })
const injectionDialog = reactive({ visible: false, scenario: 'dialog', query: '', loading: false, data: null })
const injectionScenarios = [
  { value: 'dialog' },
  { value: 'decision' },
  { value: 'perception' },
  { value: 'reflection' }
]
// L1 blur state: Ebbinghaus decay plus sleep-time consolidation
const fuzzStates = ref([])
const fuzzLoading = ref(false)
const fuzzTriggerId = ref(null)

/** Spinner for the active layer only, so the header does not flash for work it did not start */
const sectionLoading = computed(() => {
  if (section.value === 'long') return memoryLoading.value
  if (section.value === 'core') return coreMemoryLoading.value
  if (section.value === 'working') return workingMemoryLoading.value || fuzzLoading.value
  return governRef.value?.busy ?? false
})

/** Refresh the visible layer; every layer has its own endpoint, so no request is wasted */
async function refreshSection() {
  if (section.value === 'long') await loadLongMemories()
  else if (section.value === 'core') await loadCoreMemories()
  else if (section.value === 'working') {
    await loadWorkingMemories()
    await loadFuzzStates()
  } else {
    await governRef.value?.refresh()
  }
}

/** Full reload, exposed to the parent and used on mount and on character switch */
async function reload() {
  await loadLongMemories()
  await loadWorkingMemories()
  await loadCoreMemories()
  await loadFuzzStates()
  reloadKey.value += 1
}

/** Load the long-term memory page for the current character */
async function loadLongMemories() {
  if (!props.character) { memories.value = []; return }
  memoryLoading.value = true
  try {
    const page = await fetchMemories(props.projectId, { characterId: props.character.id, page: 1, size: 50 })
    memories.value = page.list || []
  } catch (_) { memories.value = [] }
  finally { memoryLoading.value = false }
}

/** Header menu dispatch: the two rare actions that used to be resident buttons */
function onOpsCommand(cmd) {
  if (cmd === 'preview') openInjectionPreview()
  else if (cmd === 'maintenance') doMaintenance()
}

/** Row menu dispatch for one long-term memory */
function onMemoryCommand(cmd, m) {
  if (cmd === 'edit') openEditMemoryDialog(m)
  else if (cmd === 'archive') doArchiveMemory(m)
  else if (cmd === 'delete') doDeleteMemory(m)
}

/** Row menu dispatch for one core block */
function onCoreBlockCommand(cmd, b) {
  if (cmd === 'edit') openCoreBlockDialog(b)
  else if (cmd === 'archive') doArchiveCoreBlock(b)
  else if (cmd === 'delete') doDeleteCoreBlock(b)
}

/** Open the injection preview dialog and load the default scenario */
function openInjectionPreview() {
  injectionDialog.visible = true
  injectionDialog.data = null
  injectionDialog.query = ''
  loadInjectionPreview()
}

/** Assemble the injection preview for the selected scenario */
async function loadInjectionPreview() {
  if (!props.character) return
  injectionDialog.loading = true
  try {
    const r = await fetchInjectionPreview(props.projectId, {
      characterRef: npcRef(props.character.id),
      scenario: injectionDialog.scenario,
      query: injectionDialog.query || undefined
    })
    // The interceptor unwraps the envelope, so without the fallback the dialog would stay on its
    // guide text even when the endpoint returned segments.
    injectionDialog.data = (r && Array.isArray(r.segments)) ? r : (r?.data || null)
  } catch (e) { ElMessage.error(e.message || t('character.memory.messages.injectionFailed')) }
  finally { injectionDialog.loading = false }
}

/** Run the maintenance sweep (L1 TTL and consolidation, archive aging and retention) */
async function doMaintenance() {
  try {
    await ElMessageBox.confirm(
      t('character.memory.messages.maintenanceConfirm'),
      t('character.memory.maintenance'),
      { type: 'warning' }
    )
  } catch (_) { return }
  try {
    const r = await consolidateMemory({ maintenance: true })
    const steps = r?.maintenanceSteps ?? r?.data?.maintenanceSteps ?? 0
    ElMessage.success(t('character.memory.messages.maintenanceDone', { steps }))
    await reload()
  } catch (e) { ElMessage.error(e.message || t('character.memory.messages.maintenanceFailed')) }
}

/** Display name for a hit memory type */
function hitTypeLabel(type) {
  return (
    {
      semantic: t('character.memory.hitTypes.semantic'),
      episodic: t('character.memory.hitTypes.episodic'),
      reflection: t('character.memory.hitTypes.reflection'),
      plan: t('character.memory.hitTypes.plan')
    }[type] ||
    type ||
    t('character.memory.hitTypes.fallback')
  )
}

/** Tag colour for a hit memory type */
function hitTypeTag(type) {
  return (
    { semantic: 'info', episodic: 'warning', reflection: 'danger', plan: 'success' }[type] ||
    'info'
  )
}

/** Load the core memory baseline and blocks for the current character */
async function loadCoreMemories() {
  if (!props.character) { coreBlocks.value = []; coreBaselineText.value = ''; return }
  coreMemoryLoading.value = true
  try {
    const vo = await fetchCoreMemories(props.projectId, { characterId: props.character.id })
    coreBaselineText.value = vo?.baselineText || ''
    coreBlocks.value = vo?.blocks || []
  } catch (_) { coreBlocks.value = []; coreBaselineText.value = '' }
  finally { coreMemoryLoading.value = false }
}

/** Open the core block dialog; editing prefills the block and locks the key */
function openCoreBlockDialog(b = null) {
  if (b) {
    coreBlockDialog.editId = b.id
    coreBlockDialog.form = {
      blockKey: b.blockKey, blockName: b.blockName || '', content: b.content || '',
      importance: b.importance || 3, editableByAgent: b.editableByAgent === 0 ? 0 : 1
    }
  } else {
    coreBlockDialog.editId = null
    coreBlockDialog.form = { blockKey: 'beliefs', blockName: '', content: '', importance: 3, editableByAgent: 1 }
  }
  coreBlockDialog.visible = true
}

/** Create or update one core block; updates go through the version chain */
async function saveCoreBlock() {
  const f = coreBlockDialog.form
  if (!f.blockKey || !f.blockKey.trim()) {
    return ElMessage.warning(t('character.memory.messages.blockKeyRequired'))
  }
  if (!f.content || !f.content.trim()) {
    return ElMessage.warning(t('character.memory.messages.contentRequired'))
  }
  savingCoreBlock.value = true
  try {
    if (coreBlockDialog.editId) {
      await updateCoreBlock(props.projectId, coreBlockDialog.editId, {
        blockName: f.blockName, content: f.content, importance: f.importance, editableByAgent: f.editableByAgent
      })
      ElMessage.success(t('character.memory.messages.coreUpdated'))
    } else {
      await createCoreBlock(props.projectId, {
        characterRef: npcRef(props.character.id), blockKey: f.blockKey.trim(),
        blockName: f.blockName, content: f.content, importance: f.importance, editableByAgent: f.editableByAgent
      })
      ElMessage.success(t('character.memory.messages.coreCreated'))
    }
    coreBlockDialog.visible = false
    await loadCoreMemories()
  } catch (e) {
    ElMessage.error(e.message || t('character.memory.messages.coreSaveFailed'))
  } finally { savingCoreBlock.value = false }
}

/** Soft delete one core block after confirmation */
async function doDeleteCoreBlock(b) {
  try {
    await ElMessageBox.confirm(
      t('character.memory.messages.coreDeleteConfirm', {
        name: b.blockName || b.blockKey
      }),
      t('character.memory.messages.deleteTitle'),
      { type: 'warning' }
    )
  } catch (_) { return }
  try {
    await deleteCoreBlock(props.projectId, b.id)
    ElMessage.success(t('character.memory.messages.coreDeleted'))
    await loadCoreMemories()
  } catch (e) {
    ElMessage.error(e.message || t('character.memory.messages.coreDeleteFailed'))
  }
}

/** Archive one core block: the text goes to cold storage, so it can still be searched and restored */
async function doArchiveCoreBlock(b) {
  try {
    await ElMessageBox.confirm(
      t('character.memory.messages.coreArchiveConfirm', {
        name: b.blockName || b.blockKey
      }),
      t('character.memory.messages.archiveTitle'),
      { type: 'warning' }
    )
  } catch (_) { return }
  try {
    const r = await manualArchive(props.projectId, { sourceTable: 'actor_core_memory', ids: [b.id] })
    ElMessage.success(
      t('character.memory.messages.coreArchived', { count: r.archived })
    )
    await loadCoreMemories()
  } catch (e) {
    ElMessage.error(e.message || t('character.memory.messages.coreArchiveFailed'))
  }
}

/** Open the long-term memory edit dialog */
function openEditMemoryDialog(m) {
  editMemoryDialog.editId = m.id
  editMemoryDialog.form.content = m.content || ''
  editMemoryDialog.form.importance = m.importance || 3
  editMemoryDialog.visible = true
}

/** Save a long-term memory edit: a new version is written and the previous one is archived */
async function saveEditMemory() {
  const f = editMemoryDialog.form
  if (!f.content || !f.content.trim()) {
    return ElMessage.warning(t('character.memory.messages.memoryContentRequired'))
  }
  editMemoryDialog.saving = true
  try {
    await updateMemory(editMemoryDialog.editId, { projectId: props.projectId, content: f.content, importance: f.importance })
    ElMessage.success(t('character.memory.messages.memoryUpdated'))
    editMemoryDialog.visible = false
    await reload()
  } catch (e) {
    ElMessage.error(e.message || t('character.memory.messages.memoryUpdateFailed'))
  } finally { editMemoryDialog.saving = false }
}

/** Archive one long-term memory so it stops being injected but stays searchable */
async function doArchiveMemory(m) {
  try {
    await ElMessageBox.confirm(
      t('character.memory.messages.memoryArchiveConfirm'),
      t('character.memory.messages.archiveTitle'),
      { type: 'warning' }
    )
  } catch (_) { return }
  try {
    const r = await manualArchive(props.projectId, { sourceTable: 'actor_memory', ids: [m.id] })
    ElMessage.success(
      t('character.memory.messages.memoryArchived', { count: r.archived })
    )
    await reload()
  } catch (e) {
    ElMessage.error(e.message || t('character.memory.messages.memoryArchiveFailed'))
  }
}

/** Display name for a standard core block key. */
function coreBlockKeyLabel(key) {
  const known = ['identity', 'personality', 'beliefs', 'values', 'goals', 'relations']
  return known.includes(key) ? t(`character.memory.coreBlockKeys.${key}`) : key
}

/** Custom blocks get the success colour so they stand apart from the six standard keys */
function coreBlockTag(b) {
  return (b.blockKey || '').startsWith('custom:') ? 'success' : 'primary'
}

/** Load the active working memory items (drafts, tasks, context, perception) */
async function loadWorkingMemories() {
  if (!props.character) { workingMemories.value = []; return }
  workingMemoryLoading.value = true
  try {
    const page = await fetchWorkingMemories(props.projectId, { characterId: props.character.id, status: 'active', page: 1, size: 50 })
    workingMemories.value = page.list || []
  } catch (_) { workingMemories.value = [] }
  finally { workingMemoryLoading.value = false }
}

/** Display name for a working item type. */
function workingTypeLabel(w) {
  const type = w.itemType || 'draft'
  return ['draft', 'task', 'context', 'perception'].includes(type)
    ? t(`character.memory.workingTypes.${type}`)
    : type
}

/** Working item type to tag colour */
function workingTypeTag(w) {
  const t = w.itemType || 'draft'
  return { draft: 'info', task: 'primary', context: 'success', perception: 'warning' }[t] || 'info'
}

/** Load the blur state of L1 memories (active first, distilled and archived kept, capped at 100) */
async function loadFuzzStates() {
  if (!props.character) { fuzzStates.value = []; return }
  fuzzLoading.value = true
  try {
    const list = await fetchFuzzStates(props.projectId, { characterRef: npcRef(props.character.id) })
    fuzzStates.value = Array.isArray(list) ? list : (list?.data || [])
  } catch (_) { fuzzStates.value = [] }
  finally { fuzzLoading.value = false }
}

/** Blur one entry now, ignoring the Ebbinghaus interval, so the state can be inspected on demand */
async function doTriggerFuzz(f) {
  fuzzTriggerId.value = f.memoryWorkingId
  try {
    const r = await triggerFuzz(props.projectId, { memoryWorkingId: f.memoryWorkingId })
    ElMessage.success(
      r?.triggered
        ? t('character.memory.messages.fuzzTriggered')
        : t('character.memory.messages.fuzzNotTriggered')
    )
    await loadFuzzStates()
  } catch (e) {
    ElMessage.error(e.message || t('character.memory.messages.triggerFailed'))
  } finally { fuzzTriggerId.value = null }
}

/** Blur level to tag colour: heavy, medium, light */
function fuzzLevelTag(f) { return f >= 0.7 ? 'danger' : f >= 0.3 ? 'warning' : 'success' }

/** Blur status to tag colour */
function fuzzStatusTag(s) { return s === 'distilled' ? 'success' : s === 'archived' ? 'info' : 'primary' }

/** Display name for a blur status. */
function fuzzStatusLabel(s) {
  return ['active', 'distilled', 'archived'].includes(s)
    ? t(`character.memory.fuzzStatuses.${s}`)
    : s || 'active'
}

/** Game second to `D<day> HH:00` */
function gameSecondText(gs) {
  if (gs == null || gs === '') return '—'
  const day = Math.floor(gs / 86400)
  const hour = Math.floor((gs % 86400) / 3600)
  return `D${day} ${String(hour).padStart(2, '0')}:00`
}

/** Timestamp to `YYYY-MM-DD HH:mm`; the repo keeps one copy per page by convention */
function fmtTime(value) { return value ? String(value).slice(0, 16).replace('T', ' ') : '' }

/** Soft delete one memory after confirmation */
async function doDeleteMemory(m) {
  try {
    const kind =
      m.subtype === 'summary'
        ? t('character.memory.memoryTypes.summary')
        : t('character.memory.memoryTypes.fallback')
    await ElMessageBox.confirm(
      t('character.memory.messages.memoryDeleteConfirm', { kind }),
      t('character.memory.messages.deleteTitle'),
      { type: 'warning' }
    )
    await deleteMemory(m.id)
    ElMessage.success(t('character.memory.messages.memoryDeleted'))
    await reload()
  } catch (_) { /* user cancelled */ }
}

/** Trigger fact extraction for the current character */
async function doExtractMemories() {
  if (!props.character) return
  extracting.value = true
  try {
    const res = await extractCharacterMemories(props.character.id)
    ElMessage.success(
      t('character.memory.messages.extractDone', { count: res.added || 0 })
    )
    await reload()
  } catch (e) { ElMessage.error(e.message || t('character.memory.messages.extractFailed')) }
  finally { extracting.value = false }
}

/** Importance to tag colour */
function impTag(i) { return i >= 4 ? 'danger' : (i >= 3 ? 'warning' : 'info') }

/** Display name for a memory type and subtype. */
function typeLabel(m) {
  if (m.type === 'semantic') {
    return m.subtype === 'summary'
      ? t('character.memory.memoryTypes.summary')
      : t('character.memory.memoryTypes.fact')
  }
  if (m.type === 'episodic') return t('character.memory.memoryTypes.experience')
  if (m.type === 'reflection') return t('character.memory.memoryTypes.reflection')
  if (m.type === 'plan') return t('character.memory.memoryTypes.plan')
  return t('character.memory.memoryTypes.fallback')
}

/** Memory type to tag colour */
function typeTag(m) {
  if (m.type === 'semantic') return m.subtype === 'summary' ? 'primary' : 'info'
  if (m.type === 'episodic') return 'warning'
  if (m.type === 'reflection') return 'danger'
  if (m.type === 'plan') return 'success'
  return 'info'
}

/** Memory type to row tint class */
function memoryClass(m) {
  if (m.type === 'semantic') return m.subtype === 'summary' ? 'summary' : 'fact'
  if (m.type === 'episodic') return 'observation'
  return m.type || 'fact'
}

/** Parent entry point: called when the tab becomes visible */
defineExpose({ reload })

// A new character means every layer belongs to someone else, so reload all of them
watch(() => props.character?.id, () => { reload() })
// Mounting with a character already selected (for example after a v-if remount) loads immediately
onMounted(() => { if (props.character) reload() })
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
.side-empty { color: var(--text-secondary); font-size: var(--fs-body); padding: 12px 4px; }
.mono { font-family: var(--font-mono, Consolas, 'Courier New', monospace); }

/* The dialog used to render five `.dim` spans with no rule behind them anywhere in the repo, so
   they read at body colour. It means "secondary note", so give it the secondary text token. */
.dim { color: var(--text-secondary); }

/* Header: layer picker on the left, resident controls on the right */
.memory-ops {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2, 8px);
  flex-wrap: wrap;
}
.memory-ops-right { display: flex; align-items: center; gap: 2px; }
.memory-hint { margin: 6px 0 8px; font-size: var(--fs-body-sm); color: var(--text-secondary); line-height: 1.5; }
/* Group heading inside a layer: the note explains the layer, the button is its only action */
.sec-head { display: flex; align-items: center; gap: var(--space-2, 8px); margin-bottom: 8px; }
.sec-note { font-size: var(--fs-body-sm); color: var(--text-secondary); }
.sec-head .el-button { margin-left: auto; }

/* ==== Long-term memory ==== */
.memory-list { display: flex; flex-direction: column; gap: var(--space-2, 8px); max-height: var(--panel-scroll-max, min(46vh, 520px)); overflow-y: auto; }
.memory-item { border: 1px solid var(--border-l1); border-radius: var(--radius-sm); padding: 8px 10px; }
.memory-item.summary { background: var(--state-success-bg); }
.memory-item.fact { background: var(--bg-layer-2); }
.memory-item.observation { background: color-mix(in srgb, var(--state-warning) 8%, transparent); }
.memory-item.reflection { background: color-mix(in srgb, var(--state-danger) 8%, transparent); }
.memory-item.plan { background: color-mix(in srgb, var(--state-primary) 8%, transparent); }
.memory-head { display: flex; align-items: center; gap: 6px; }
.memory-content { font-size: var(--fs-body); color: var(--text-primary); margin-top: 6px; line-height: 1.5; white-space: pre-wrap; word-break: break-word; }
.edit-memory-hint { font-size: var(--fs-body); color: var(--text-secondary); margin-bottom: 12px; }

/* Row actions collapse into one menu, revealed on hover or focus. Three buttons per row were the
   reason this panel carried nineteen of them. */
.memory-more { margin-left: auto; opacity: 0; transition: opacity var(--duration-hover) var(--ease-standard); }
.memory-item:hover .memory-more,
.core-block-item:hover .memory-more,
.memory-more:focus-within { opacity: 1; }
.memory-more-btn { padding: 0 6px; }
.memory-op { opacity: 0; transition: opacity var(--duration-hover) var(--ease-standard); }
.working-memory-item:hover .memory-op,
.memory-op:focus-visible { opacity: 1; }
@media (hover: none) {
  .memory-more,
  .memory-op { opacity: 1; }
}

/* ==== Core memory (L3) ==== */
.core-memory-body { display: flex; flex-direction: column; gap: var(--space-2, 8px); max-height: 34vh; overflow-y: auto; }
.core-baseline { border: 1px solid var(--border-l1); border-radius: var(--radius-sm); padding: 8px 10px; background: color-mix(in srgb, var(--state-success) 6%, transparent); }
.core-baseline-title { font-size: var(--fs-meta); font-weight: 600; color: var(--state-success); margin-bottom: 5px; }
.core-baseline-text { font-size: var(--fs-body-sm); color: var(--text-primary); line-height: 1.6; white-space: pre-wrap; word-break: break-word; }
.core-block-item { border: 1px solid var(--border-l1); border-radius: var(--radius-sm); padding: 8px 10px; background: color-mix(in srgb, var(--state-warning) 5%, transparent); }
.core-block-head { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.core-block-version { font-size: var(--fs-meta); color: var(--text-placeholder); }
.core-block-content { font-size: var(--fs-body-sm); color: var(--text-primary); margin-top: 6px; line-height: 1.5; white-space: pre-wrap; word-break: break-word; }
.core-block-hint { font-size: var(--fs-meta); color: var(--text-secondary); }

/* ==== Working memory (L1) and blur state ==== */
.working-memory-sec + .working-memory-sec { margin-top: 14px; border-top: 1px dashed var(--border-l1); padding-top: 10px; }
.working-memory-list { display: flex; flex-direction: column; gap: var(--space-2, 8px); max-height: 30vh; overflow-y: auto; }
.working-memory-item { border: 1px dashed var(--border-l1); border-radius: var(--radius-sm); padding: 8px 10px; background: color-mix(in srgb, var(--state-primary) 4%, transparent); }
.working-memory-head { display: flex; align-items: center; gap: 6px; }
.working-memory-time { font-size: var(--fs-meta); color: var(--text-placeholder); margin-left: auto; }
.working-memory-content { font-size: var(--fs-body-sm); color: var(--text-primary); margin-top: 5px; line-height: 1.5; white-space: pre-wrap; word-break: break-word; }
.fuzz-original { font-size: var(--fs-meta); color: var(--text-secondary); margin-top: 4px; line-height: 1.5; word-break: break-word; }
.fuzz-original-label { color: var(--text-placeholder); }

/* ==== Injection preview dialog ==== */
.ip-controls { display: flex; align-items: center; gap: var(--space-2, 8px); margin-bottom: 10px; flex-wrap: wrap; }
.ip-total { margin-left: auto; }
.ip-body { max-height: 55vh; overflow-y: auto; display: flex; flex-direction: column; gap: 10px; }
.ip-seg { border: 1px solid var(--border-l1); border-radius: var(--radius-sm); padding: 8px 10px; }
.ip-seg-head { display: flex; align-items: center; gap: var(--space-2, 8px); margin-bottom: 6px; }
.ip-key { font-size: var(--fs-meta); color: var(--state-primary); background: color-mix(in srgb, var(--state-primary) 8%, transparent); padding: 1px 6px; border-radius: var(--radius-xs); }
.ip-title { font-weight: 600; font-size: var(--fs-body-sm); color: var(--text-primary); }
.ip-text { margin: 0; padding: 6px 8px; background: var(--bg-layer-2); border: 1px dashed var(--border-l1); border-radius: var(--radius-xs); font-size: var(--fs-meta); line-height: 1.6; color: var(--text-primary); white-space: pre-wrap; word-break: break-word; font-family: var(--font-mono, Consolas, 'Courier New', monospace); }
.ip-hits { display: flex; flex-direction: column; gap: var(--space-1, 4px); margin-top: 6px; }
.ip-hit { display: flex; align-items: center; gap: 6px; font-size: var(--fs-meta); color: var(--text-secondary); flex-wrap: wrap; }
.ip-hit-content { color: var(--text-primary); word-break: break-all; }
</style>
