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
  <el-dialog
    :model-value="visible"
    :title="dialogTitle"
    width="900px"
    class="ped-dialog"
    top="4vh"
    destroy-on-close
    @update:model-value="v => emit('update:visible', v)"
  >
    <template #header>
      <div class="ped-header">
        <span class="ped-title">{{ t('character.persona.editor.header') }}</span>
        <span class="ped-sub"
          >{{ characterName }} ·
          {{
            t('character.persona.editor.currentVersion', {
              version: currentVersion || '—'
            })
          }}</span
        >
      </div>
    </template>

    <div v-if="!card" class="ped-empty">
      <EmptyState
        size="page"
        icon="ic_public_albums"
        :title="t('character.persona.editor.emptyTitle')"
        :desc="t('character.persona.editor.emptyDesc')"
        :primary-text="t('character.persona.editor.generate')"
        @primary="regenerate"
      />
    </div>

    <template v-else>
      <!-- The header keeps two controls: the action people repeat (fill empty dimensions) and a
           menu. Full regeneration replaces all eleven dimensions, so it lives one click deeper
           instead of sitting beside the frequent button. -->
      <div class="ped-ops">
        <el-tooltip :content="t('character.persona.editor.completeTooltip')" placement="top">
          <el-button size="small" type="success" plain :loading="completing" @click="completeDims">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{
              t('character.persona.editor.complete')
            }}
          </el-button>
        </el-tooltip>
        <el-dropdown trigger="click" placement="bottom-start" @command="onOpsCommand">
          <el-button size="small" plain>
            <el-icon><HIcon name="MoreFilled" /></el-icon>&nbsp;{{ t('common.action.more') }}
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="versions">{{
                t('character.persona.editor.versionHistory')
              }}</el-dropdown-item>
              <el-dropdown-item command="regenerate" divided>{{
                t('character.persona.editor.regenerateAll')
              }}</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <span class="ped-hint">{{
          generating
            ? t('character.persona.editor.regenerating')
            : t('character.persona.editor.saveHint')
        }}</span>
      </div>

      <!-- Body: dimension index on the left, editor on the right -->
      <div class="ped-body">
        <div class="ped-nav">
          <button
            v-for="d in dims"
            :key="d.key"
            type="button"
            class="ped-nav-item"
            :class="{ 'is-active': d.key === activeDim, 'is-missing': missingDims.has(d.key) }"
            @click="activeDim = d.key"
          >
            <span class="ped-nav-no">{{ d.no }}</span>{{ t(d.titleKey) }}
            <span
              v-if="missingDims.has(d.key)"
              class="ped-nav-badge"
              :title="t('character.persona.editor.emptyDimTitle')"
              >{{ t('character.persona.editor.emptyBadge') }}</span
            >
          </button>
        </div>

        <div class="ped-editor">
          <div v-if="!activeDef" class="ped-editor-empty">
            {{ t('character.persona.editor.selectDimension') }}
          </div>
          <template v-else>
            <div class="ped-editor-head">
              <span class="ped-editor-title">{{ activeDef.no }} {{ t(activeDef.titleKey) }}</span>
              <span class="ped-editor-meta">{{ activeDef.shards }} · {{ activeDef.kind }}</span>
              <el-button
                size="small"
                text
                type="primary"
                @click="toggleJsonMode(activeDim)"
              >{{
                jsonMode[activeDim]
                  ? t('character.persona.editor.backToForm')
                  : t('character.persona.editor.rawJson')
              }}</el-button>
            </div>

            <!-- Form mode -->
            <div v-if="!jsonMode[activeDim]" class="ped-form">
              <template v-for="f in activeDef.fields" :key="f.key">
                <div class="ped-field">
                  <div class="ped-field-label">
                    {{ t(personaFieldLabelKey(activeDim, f.key)) }}
                  </div>
                  <div class="ped-field-ctrl">
                    <el-input
                      v-if="f.type === 'text'"
                      v-model="formValues[activeDim][f.key]"
                      size="small"
                      clearable
                      :placeholder="t('character.persona.editor.deleteFieldPlaceholder')"
                    />
                    <el-input
                      v-else-if="f.type === 'textarea'"
                      v-model="formValues[activeDim][f.key]"
                      type="textarea"
                      :rows="2"
                      size="small"
                      :placeholder="t('character.persona.editor.deleteFieldPlaceholder')"
                    />
                    <el-input-number
                      v-else-if="f.type === 'number'"
                      v-model="formValues[activeDim][f.key]"
                      size="small"
                      :controls="false"
                      style="width: 160px"
                    />
                    <div v-else-if="f.type === 'slider10' || f.type === 'slider1'" class="ped-slider-row">
                      <el-slider
                        v-model="formValues[activeDim][f.key]"
                        :min="0"
                        :max="f.type === 'slider10' ? 10 : 1"
                        :step="f.type === 'slider10' ? 1 : 0.05"
                        :show-tooltip="true"
                        style="flex: 1"
                      />
                      <span class="ped-slider-val">{{ formatSlider(formValues[activeDim][f.key], f.type) }}</span>
                    </div>
                    <el-select
                      v-else-if="f.type === 'select'"
                      v-model="formValues[activeDim][f.key]"
                      size="small"
                      clearable
                      :placeholder="t('character.persona.editor.selectPlaceholder')"
                      style="width: 220px"
                    >
                      <el-option
                        v-for="o in f.options"
                        :key="o.value"
                        :label="t(personaOptionLabelKey(f.key, o.value))"
                        :value="o.value"
                      />
                    </el-select>
                    <el-select
                      v-else-if="f.type === 'list'"
                      v-model="formValues[activeDim][f.key]"
                      multiple
                      filterable
                      allow-create
                      default-first-option
                      size="small"
                      :placeholder="t('character.persona.editor.addOnEnter')"
                      style="width: 100%"
                    />
                    <div v-else-if="f.type === 'kv' || f.type === 'kvNum' || f.type === 'kvNum10'" class="ped-kv">
                      <div v-for="(entry, i) in kvEntries(activeDim, f.key)" :key="i" class="ped-kv-row">
                        <el-input
                          v-model="entry.k"
                          size="small"
                          :placeholder="t('character.persona.editor.keyPlaceholder')"
                          class="ped-kv-k"
                        />
                        <el-input-number
                          v-if="f.type === 'kvNum' || f.type === 'kvNum10'"
                          v-model="entry.v"
                          size="small"
                          :controls="false"
                          :min="0"
                          :max="f.type === 'kvNum10' ? 10 : 1"
                          :step="f.type === 'kvNum10' ? 1 : 0.05"
                          class="ped-kv-v"
                        />
                        <el-input
                          v-else
                          v-model="entry.v"
                          size="small"
                          :placeholder="t('character.persona.editor.valuePlaceholder')"
                          class="ped-kv-v"
                        />
                        <el-button class="ped-kv-del" size="small" text type="danger" @click="removeKv(activeDim, f.key, i)">✕</el-button>
                      </div>
                      <el-button size="small" text type="primary" @click="addKv(activeDim, f.key)">{{
                        t('character.persona.editor.addRow')
                      }}</el-button>
                    </div>
                    <div v-else-if="f.type === 'kvList'" class="ped-kv">
                      <div v-for="(entry, i) in kvEntries(activeDim, f.key)" :key="i" class="ped-kv-row">
                        <el-input
                          v-model="entry.k"
                          size="small"
                          :placeholder="t('character.persona.editor.contextKeyPlaceholder')"
                          class="ped-kv-k"
                        />
                        <el-select
                          v-model="entry.v"
                          multiple
                          filterable
                          allow-create
                          default-first-option
                          size="small"
                          :placeholder="t('character.persona.editor.expressionPlaceholder')"
                          class="ped-kv-v"
                        />
                        <el-button class="ped-kv-del" size="small" text type="danger" @click="removeKv(activeDim, f.key, i)">✕</el-button>
                      </div>
                      <el-button size="small" text type="primary" @click="addKv(activeDim, f.key)">{{
                        t('character.persona.editor.addContext')
                      }}</el-button>
                    </div>
                    <div v-else-if="f.type === 'events'" class="ped-kv">
                      <div v-for="(entry, i) in kvEntries(activeDim, f.key)" :key="i" class="ped-event-row">
                        <el-input
                          v-model="entry.age"
                          size="small"
                          :placeholder="t('character.persona.editor.agePlaceholder')"
                          class="ped-kv-k"
                          style="width: 70px"
                        />
                        <el-input
                          v-model="entry.what"
                          size="small"
                          :placeholder="t('character.persona.editor.eventPlaceholder')"
                          class="ped-kv-v"
                        />
                        <el-button class="ped-kv-del" size="small" text type="danger" @click="removeKv(activeDim, f.key, i)">✕</el-button>
                      </div>
                      <el-button size="small" text type="primary" @click="addKv(activeDim, f.key)">{{
                        t('character.persona.editor.addEvent')
                      }}</el-button>
                    </div>
                    <div v-else-if="f.type === 'traumas'" class="ped-kv">
                      <div v-for="(entry, i) in kvEntries(activeDim, f.key)" :key="i" class="ped-trauma-row">
                        <el-input
                          v-model="entry.event"
                          size="small"
                          :placeholder="t('character.persona.editor.traumaEventPlaceholder')"
                          class="ped-kv-v"
                        />
                        <el-select
                          v-model="entry.triggers"
                          multiple
                          filterable
                          allow-create
                          default-first-option
                          size="small"
                          :placeholder="t('character.persona.editor.triggerPlaceholder')"
                          class="ped-kv-v"
                        />
                        <el-button class="ped-kv-del" size="small" text type="danger" @click="removeKv(activeDim, f.key, i)">✕</el-button>
                      </div>
                      <el-button size="small" text type="primary" @click="addKv(activeDim, f.key)">{{
                        t('character.persona.editor.addTrauma')
                      }}</el-button>
                    </div>
                    <div v-else-if="f.type === 'breaches'" class="ped-kv">
                      <div v-for="(entry, i) in kvEntries(activeDim, f.key)" :key="i" class="ped-kv-row">
                        <el-input
                          v-model="entry.trigger"
                          size="small"
                          :placeholder="t('character.persona.editor.breachPlaceholder')"
                          class="ped-kv-k"
                        />
                        <el-input-number v-model="entry.suppression_delta" size="small" :controls="false" :min="-1" :max="1" :step="0.05" class="ped-kv-v" />
                        <el-button class="ped-kv-del" size="small" text type="danger" @click="removeKv(activeDim, f.key, i)">✕</el-button>
                      </div>
                      <el-button size="small" text type="primary" @click="addKv(activeDim, f.key)">{{
                        t('character.persona.editor.addBreach')
                      }}</el-button>
                    </div>
                  </div>
                </div>
              </template>
              <el-alert
                v-if="activeDef.fields.length === 0"
                type="info"
                :closable="false"
                :title="t('character.persona.editor.noFields')"
              />
            </div>

            <!-- Raw JSON fallback mode -->
            <div v-else class="ped-json">
              <div class="ped-json-hint">{{ t('character.persona.editor.jsonHint') }}</div>
              <el-input
                v-model="dimJsonText[activeDim]"
                type="textarea"
                :rows="16"
                class="ped-json-input"
                @input="dimJsonDirty[activeDim] = true"
              />
            </div>
          </template>
        </div>
      </div>

      <!-- Version history: append-only snapshots with restore, in its own drawer component -->
      <PersonaVersionDrawer
        v-model:visible="versionsOpen"
        :character-id="props.card?.characterId || props.card?.id"
        :current-version="currentVersion"
        @restored="onRestored"
      />
    </template>

    <template #footer>
      <el-button size="small" @click="emit('update:visible', false)">{{
        t('common.action.cancel')
      }}</el-button>
      <el-button size="small" type="primary" :loading="saving" :disabled="!card" @click="save">
        {{ t('character.persona.editor.saveWithVersion', { version: nextVersion }) }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Visual editor for the eleven-dimension character archive.
 *
 * Each dimension is a form (text, number, slider, enum, tag list, key/value rows) with a raw JSON
 * toggle for fields the form does not cover. Saving rebuilds the whole archive JSON and sends it
 * through `PUT /api/characters/{id}/card`, which validates every dimension, dispatches dimensions
 * three, five and six back to their authoritative modules and bumps the version.
 *
 * The debug frontend keeps a forked copy of this component (separate Vite project, separate API
 * layer), so changes here do not reach it.
 */
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { PERSONA_DIMS } from '../personaArchive'
import {
  DIM_FORM_FIELDS,
  buildPersonaJson,
  formValuesOf,
  personaFieldLabelKey,
  personaOptionLabelKey
} from '../personaEditor'
import {
  completeCharacterCard,
  editCharacterCard,
  generateCharacterCard
} from '../../../shared/api/character'
import EmptyState from '@/shared/components/EmptyState.vue'
import PersonaVersionDrawer from './PersonaVersionDrawer.vue'

const { t } = useI18n()

const props = defineProps({
  /** Dialog visibility (v-model:visible) */
  visible: { type: Boolean, default: false },
  /** Character card payload; null means the character has no archive yet */
  card: { type: Object, default: null },
  /** Character name, shown in the title */
  characterName: { type: String, default: '' }
})
const emit = defineEmits(['update:visible', 'saved'])

/** Dimension definitions plus their form fields; keys match the backend persona schema */
const dims = PERSONA_DIMS.map(d => ({ ...d, fields: DIM_FORM_FIELDS[d.key] || [] }))
const DIM_BY_KEY = new Map(dims.map(d => [d.key, d]))

/** Selected dimension */
const activeDim = ref('identity')
const activeDef = computed(() => DIM_BY_KEY.get(activeDim.value))

/** Form values, keyed by dimension then field key */
const formValues = reactive({})
/** Raw JSON text per dimension, used by the fallback mode */
const dimJsonText = reactive({})
/** Whether a dimension was edited in JSON mode, which makes the JSON the source of truth */
const dimJsonDirty = reactive({})
/** Per-dimension display mode; true means raw JSON */
const jsonMode = reactive({})

/** In-flight flags */
const saving = ref(false)
const completing = ref(false)
const generating = ref(false)

/** Version history drawer visibility; the drawer owns its own snapshot list */
const versionsOpen = ref(false)

const currentVersion = computed(() => props.card?.version ?? null)
const nextVersion = computed(() => (currentVersion.value == null ? 1 : currentVersion.value + 1))
const dialogTitle = computed(() =>
  props.characterName
    ? `${t('character.persona.editor.header')} · ${props.characterName}`
    : `${t('character.persona.editor.header')} · ${t('character.persona.editor.unnamed')}`
)

/** Dimensions with no content, flagged in the index so empty ones are easy to spot */
const missingDims = computed(() => {
  const set = new Set()
  const persona = parseJson(props.card?.personaJson)
  const dimsJson = persona?.dims && typeof persona.dims === 'object' ? persona.dims : {}
  for (const d of dims) {
    if (!hasAnyContent(dimsJson[d.key])) set.add(d.key)
  }
  return set
})

/** Reset the editor from the latest archive whenever the dialog opens or the character changes */
watch(
  () => [props.visible, props.card],
  () => {
    if (!props.visible) return
    initFromCard(props.card)
  },
  { immediate: true }
)

function initFromCard(card) {
  const persona = parseJson(card?.personaJson)
  const dimsJson = persona?.dims && typeof persona.dims === 'object' ? persona.dims : {}
  activeDim.value = 'identity'
  for (const d of dims) {
    const dimObj = dimsJson[d.key]
    const fields = DIM_FORM_FIELDS[d.key] || []
    formValues[d.key] = formValuesOf(dimObj, fields)
    dimJsonText[d.key] = dimObj && hasAnyContent(dimObj) ? prettyJson(dimObj) : ''
    dimJsonDirty[d.key] = false
    jsonMode[d.key] = false
  }
}

//
// Save and AI actions
//

async function save() {
  const persona = parseJson(props.card?.personaJson)
  const fieldDefs = {}
  for (const d of dims) fieldDefs[d.key] = d.fields
  const { json, errors } = buildPersonaJson(persona, formValues, dimJsonText, dimJsonDirty, fieldDefs)
  if (errors.length > 0) {
    ElMessage.error(
      t('character.persona.editor.saveInvalid', {
        errors: errors.join(t('character.persona.editor.errorSeparator'))
      })
    )
    return
  }
  saving.value = true
  try {
    const card = await editCharacterCard(props.card.characterId || props.card.id, { personaJson: json })
    ElMessage.success(
      t('character.persona.editor.saved', { version: card?.version ?? '' })
    )
    emit('saved', card)
  } catch (e) {
    const msg = e?.response?.data?.message || e?.message || t('character.persona.editor.saveFailed')
    ElMessage.error(String(msg))
  } finally {
    saving.value = false
  }
}

async function completeDims() {
  completing.value = true
  try {
    const card = await completeCharacterCard(props.card.characterId || props.card.id)
    ElMessage.success(
      card
        ? t('character.persona.editor.completeDone', { version: card.version })
        : t('character.persona.editor.completeNone')
    )
    if (card) emit('saved', card)
  } catch (e) {
    ElMessage.error(
      String(e?.response?.data?.message || e?.message || t('character.persona.editor.completeFailed'))
    )
  } finally {
    completing.value = false
  }
}

async function regenerate() {
  generating.value = true
  try {
    const card = await generateCharacterCard(props.card.characterId || props.card.id)
    ElMessage.success(
      card
        ? t('character.persona.editor.regenerated', { version: card.version })
        : t('character.persona.editor.regenerateInvalid')
    )
    if (card) emit('saved', card)
  } catch (e) {
    ElMessage.error(
      String(
        e?.response?.data?.message || e?.message || t('character.persona.editor.regenerateFailed')
      )
    )
  } finally {
    generating.value = false
  }
}

/** Menu dispatch: the two actions that used to sit in the header as standalone buttons */
function onOpsCommand(cmd) {
  if (cmd === 'versions') versionsOpen.value = true
  else if (cmd === 'regenerate') regenerate()
}

/** The drawer restored a snapshot: hand the new card to the page so the editor sees it */
function onRestored(card) {
  if (card) emit('saved', card)
}

//
// Form control helpers
//

function toggleJsonMode(key) {
  jsonMode[key] = !jsonMode[key]
  if (jsonMode[key] && !dimJsonText[key]) {
    // First switch to JSON mode: seed the textarea from the stored dimension so fields the form
    // does not model survive the round trip
    const persona = parseJson(props.card?.personaJson)
    const dimObj = persona?.dims?.[key]
    dimJsonText[key] = dimObj && hasAnyContent(dimObj) ? prettyJson(dimObj) : '{\n  \n}'
  }
}

function kvEntries(dimKey, fieldKey) {
  const v = formValues[dimKey]?.[fieldKey]
  if (!v || typeof v !== 'object') return []
  if (Array.isArray(v)) return v
  // Object-shaped key/value fields become rows so one renderer covers both shapes
  const rows = []
  for (const [k, val] of Object.entries(v)) {
    rows.push({ k, v: val })
  }
  return rows
}

function addKv(dimKey, fieldKey) {
  const target = formValues[dimKey][fieldKey]
  const def = DIM_BY_KEY.get(dimKey)?.fields?.find(f => f.key === fieldKey)
  if (Array.isArray(target)) {
    target.push(def?.type === 'events' ? { age: '', what: '' }
      : def?.type === 'traumas' ? { event: '', triggers: [] }
        : def?.type === 'breaches' ? { trigger: '', suppression_delta: 0 }
          : def?.type === 'kvList' ? { k: '', v: [] }
            : { k: '', v: '' })
    return
  }
  // Object shape: convert to a row array and replace it, so every write goes through one shape
  const rows = Object.entries(target).map(([k, val]) => ({ k, v: val }))
  rows.push({ k: '', v: def?.type === 'kvNum' || def?.type === 'kvNum10' ? 0 : (def?.type === 'kvList' ? [] : '') })
  formValues[dimKey][fieldKey] = rows
}

function removeKv(dimKey, fieldKey, index) {
  const target = formValues[dimKey][fieldKey]
  if (Array.isArray(target)) {
    target.splice(index, 1)
    return
  }
  const rows = Object.entries(target).map(([k, val]) => ({ k, v: val }))
  rows.splice(index, 1)
  formValues[dimKey][fieldKey] = rows
}

function formatSlider(v, type) {
  if (v === undefined || v === null) return t('character.persona.editor.notSet')
  return type === 'slider10' ? String(v) : Number(v).toFixed(2)
}

//
// Utilities
//

function parseJson(raw) {
  if (!raw) return {}
  if (typeof raw === 'object') return raw
  try { return JSON.parse(raw) } catch (_) { return {} }
}

function prettyJson(obj) {
  try { return JSON.stringify(obj, null, 2) } catch (_) { return String(obj) }
}

function hasAnyContent(v) {
  if (v === null || v === undefined) return false
  if (typeof v === 'string') return v.trim() !== ''
  if (Array.isArray(v)) return v.length > 0
  if (typeof v === 'object') return Object.values(v).some(x => {
    if (x === null || x === undefined) return false
    if (typeof x === 'string') return x.trim() !== ''
    if (Array.isArray(x)) return x.length > 0
    if (typeof x === 'object') return Object.keys(x).length > 0
    return true
  })
  return true
}

</script>

<style scoped>
.ped-header { display: flex; align-items: baseline; gap: 10px; }
.ped-title { font-size: var(--fs-subtitle); font-weight: 700; }
.ped-sub { font-size: var(--fs-meta); color: var(--text-tertiary, #909399); }
.ped-empty { padding: 20px 0; }
.ped-ops { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 10px; }
.ped-hint { font-size: var(--fs-body-sm); color: var(--text-tertiary, #909399); }

.ped-body { display: flex; gap: 12px; min-height: 420px; max-height: 60vh; }
.ped-nav { flex: 0 0 150px; display: flex; flex-direction: column; gap: 4px; overflow: auto; }
.ped-nav-item {
  display: flex; align-items: center; gap: 6px; padding: 6px 10px; border-radius: var(--radius-xs);
  font-size: var(--fs-body-sm); color: var(--text-secondary, #606266); background: var(--bg-layer-2, #f4f4f5);
  border: 1px solid transparent; cursor: pointer; text-align: left;
}
.ped-nav-item:hover { color: var(--accent-text, #409eff); }
.ped-nav-item.is-active { color: #fff; background: var(--accent-color, #409eff); }
.ped-nav-item.is-missing { border-color: var(--el-color-warning, #e6a23c); }
.ped-nav-no { font-weight: 700; }
.ped-nav-badge { margin-left: auto; font-size: var(--fs-meta); color: #fff; background: var(--el-color-warning, #e6a23c); border-radius: var(--radius-sm); padding: 0 5px; }

.ped-editor { flex: 1; border: 1px solid var(--border-l1, #e4e7ed); border-radius: var(--radius-sm); overflow: auto; padding: 10px 12px; }
.ped-editor-empty { color: var(--text-placeholder, #c0c4cc); font-size: var(--fs-body-sm); padding: 80px 0; text-align: center; }
.ped-editor-head { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
.ped-editor-title { font-size: var(--fs-body); font-weight: 700; }
.ped-editor-meta { font-size: var(--fs-body-sm); color: var(--text-tertiary, #909399); font-family: var(--font-mono, monospace); }
.ped-editor-head .el-button { margin-left: auto; }

.ped-form { display: flex; flex-direction: column; gap: 8px; }
.ped-field { display: flex; gap: 10px; align-items: flex-start; }
.ped-field-label { flex: 0 0 150px; font-size: var(--fs-body-sm); color: var(--text-secondary, #606266); padding-top: 6px; }
.ped-field-ctrl { flex: 1; min-width: 0; }
.ped-slider-row { display: flex; align-items: center; gap: 10px; }
.ped-slider-val { font-size: var(--fs-meta); font-family: var(--font-mono, monospace); width: 46px; text-align: right; color: var(--text-secondary, #606266); }

.ped-kv { display: flex; flex-direction: column; gap: 6px; }
.ped-kv-row { display: flex; gap: 6px; align-items: center; }
.ped-kv-k { flex: 0 0 46%; }
.ped-kv-v { flex: 1; min-width: 0; }
.ped-event-row, .ped-trauma-row { display: flex; gap: 6px; align-items: center; }
/* A permanent ✕ per row turns a five-row field into five red buttons competing with save, so the
   row delete only appears on hover, on keyboard focus, and always on touch (no hover at all) */
.ped-kv-del { opacity: 0; transition: opacity var(--duration-hover) var(--ease-standard); }
.ped-kv-row:hover .ped-kv-del,
.ped-event-row:hover .ped-kv-del,
.ped-trauma-row:hover .ped-kv-del,
.ped-kv-del:focus-visible { opacity: 1; }
@media (hover: none) {
  .ped-kv-del { opacity: 1; }
}

.ped-json-hint { font-size: var(--fs-body-sm); color: var(--text-tertiary, #909399); margin-bottom: 6px; }
.ped-json-input :deep(textarea) { font-family: var(--font-mono, monospace); font-size: var(--fs-meta); line-height: 1.6; }
</style>
