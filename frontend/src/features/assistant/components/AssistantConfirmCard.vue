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
  <!-- Intervention confirmation card: operation, impact, risk and actions -->
  <div class="assistant-confirm" :class="{ 'is-done': done }">
    <div class="assistant-confirm-head">
      <span class="assistant-confirm-type">🛠 {{ t('assistant.confirm.type') }}</span>
      <span class="assistant-confirm-title">{{ plan.operationLabel || t('assistant.confirm.worldIntervention') }}</span>
      <span class="assistant-confirm-risk" :class="riskClass">{{ riskText }}{{ t('assistant.confirm.riskSuffix') }}</span>
    </div>
    <div class="assistant-confirm-body">
      <div class="assistant-confirm-row">
        <span class="k">{{ t('assistant.confirm.operation') }}</span>
        <span class="v">{{ plan.detail || '—' }}</span>
      </div>
      <div class="assistant-confirm-row">
        <span class="k">{{ t('assistant.confirm.impact') }}</span>
        <span class="v">{{ plan.impact || '—' }}</span>
      </div>
    </div>

    <!-- Inline edit form for revise-and-execute, prefilled from confirm params -->
    <div v-if="!done && editing" class="assistant-confirm-edit">
      <div class="as-edit-title">{{ t('assistant.confirm.editTitle') }}</div>
      <!-- Weather condition -->
      <div v-if="plan.operation === 'weather'" class="as-edit-row">
        <span class="k">{{ t('assistant.confirm.weather') }}</span>
        <select v-model="editParams.condition" class="as-edit-input">
          <option v-for="c in weatherOptions" :key="c.value" :value="c.value">{{ c.label }}</option>
        </select>
      </div>
      <!-- Talk: target and content -->
      <div v-else-if="plan.operation === 'talk'" class="as-edit-col">
        <div class="as-edit-row"><span class="k">{{ t('assistant.confirm.object') }}</span><span class="v mono">{{ editParams.npcRef }}</span></div>
        <textarea v-model="editParams.content" rows="2" class="as-edit-text" :placeholder="t('assistant.confirm.talkPlaceholder')"></textarea>
      </div>
      <!-- Action: target and reason -->
      <div v-else-if="plan.operation === 'action'" class="as-edit-col">
        <div class="as-edit-row"><span class="k">{{ t('assistant.confirm.object') }}</span><span class="v mono">{{ editParams.npcRef }}</span></div>
        <input v-model="editParams.reason" class="as-edit-input" :placeholder="t('assistant.confirm.actionPlaceholder')" />
      </div>
      <!-- Event: title and content -->
      <div v-else-if="plan.operation === 'event'" class="as-edit-col">
        <input v-model="editParams.title" class="as-edit-input" :placeholder="t('assistant.confirm.eventTitlePlaceholder')" />
        <textarea v-model="editParams.content" rows="2" class="as-edit-text" :placeholder="t('assistant.confirm.eventPlaceholder')"></textarea>
      </div>
      <!-- Clock: advance, speed, pause and persistence -->
      <div v-else-if="plan.operation === 'clock'" class="as-edit-col">
        <label class="as-edit-check"><input type="checkbox" v-model="advanceSel" /> {{ t('assistant.confirm.clockAdvance') }}</label>
        <div class="as-edit-row">
          <span class="k">{{ t('assistant.confirm.clockRate') }}</span>
          <input v-model.number="rateSel" type="number" min="0" step="1" class="as-edit-input" :placeholder="t('assistant.confirm.clockRatePlaceholder')" />
        </div>
        <div class="as-edit-row">
          <span class="k">{{ t('assistant.confirm.paused') }}</span>
          <select v-model="pausedSel" class="as-edit-input">
            <option :value="null">{{ t('assistant.confirm.keepValue') }}</option>
            <option :value="true">{{ t('assistant.confirm.pause') }}</option>
            <option :value="false">{{ t('assistant.confirm.resume') }}</option>
          </select>
        </div>
        <div class="as-edit-row">
          <span class="k">{{ t('assistant.confirm.persistent') }}</span>
          <select v-model="worldRunningSel" class="as-edit-input">
            <option :value="null">{{ t('assistant.confirm.keepValue') }}</option>
            <option :value="1">{{ t('assistant.confirm.persistentOn') }}</option>
            <option :value="0">{{ t('assistant.confirm.persistentOff') }}</option>
          </select>
        </div>
      </div>
      <div class="as-edit-actions">
        <button class="assistant-confirm-btn primary small" :disabled="busy || !reviseValid" @click="submitRevise">{{ t('assistant.confirm.applyEdit') }}</button>
        <button class="assistant-confirm-btn small" :disabled="busy" @click="editing = false">{{ t('assistant.confirm.collapse') }}</button>
      </div>
    </div>

    <div v-if="!done && !editing" class="assistant-confirm-actions">
      <button class="assistant-confirm-btn primary" :disabled="busy" @click="emit('confirm', plan)">{{ t('assistant.confirm.confirmButton') }}</button>
      <button class="assistant-confirm-btn revise" :disabled="busy" @click="startRevise">{{ t('assistant.confirm.revise') }}</button>
      <button class="assistant-confirm-btn" :disabled="busy" @click="emit('cancel', plan)">{{ t('assistant.confirm.cancel') }}</button>
    </div>
    <div v-else-if="done" class="assistant-confirm-done">{{ resultText || t('assistant.confirm.completed') }}</div>
  </div>
</template>

<script setup>
/**
 * Intervention confirmation card. Shows the plan and offers confirm, revise and cancel.
 * The revise form is prefilled from the backend confirm params and emits changes; the
 * parent performs API calls.
 */
import { computed, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Pending plan payload with operation, labels, details, risk and params. */
  plan: { type: Object, default: null },
  /** Whether confirm or cancel is in progress. */
  busy: { type: Boolean, default: false },
  /** Whether the plan has been handled. */
  done: { type: Boolean, default: false },
  /** Result text. */
  resultText: { type: String, default: '' }
})
const emit = defineEmits(['confirm', 'cancel', 'revise'])

const riskClass = computed(() => (props.plan?.risk === 'high' ? 'high' : 'low'))
const riskText = computed(() =>
  props.plan?.risk === 'high' ? t('assistant.confirm.riskHigh') : t('assistant.confirm.riskLow')
)
const weatherOptions = computed(() => [
  { value: '晴', label: t('assistant.confirm.weatherOptions.sunny') },
  { value: '雨', label: t('assistant.confirm.weatherOptions.rain') },
  { value: '雪', label: t('assistant.confirm.weatherOptions.snow') },
  { value: '阴', label: t('assistant.confirm.weatherOptions.overcast') }
])

// Revise and execute

const editing = ref(false)
const editParams = reactive({})
// Clock selectors; null means keep the current value
const advanceSel = ref(false)
const rateSel = ref(null)
const pausedSel = ref(null)
const worldRunningSel = ref(null)

/** Default params for each operation type. */
function defaultParamsFor(op) {
  if (op === 'weather') return { condition: '晴' }
  if (op === 'talk' || op === 'action') return { npcRef: '' }
  if (op === 'event') return { content: '', title: '' }
  if (op === 'clock') return {}
  return {}
}

/** Open the edit form, prefilled from the plan params. */
function startRevise() {
  const src = (props.plan && props.plan.params) || {}
  Object.assign(editParams, defaultParamsFor(props.plan?.operation), src)
  // Initialize clock selectors
  advanceSel.value = !!src.advance
  rateSel.value = src.rate != null ? Number(src.rate) : null
  pausedSel.value = src.paused != null ? !!src.paused : null
  worldRunningSel.value = src.worldRunning != null ? Number(src.worldRunning) : null
  editing.value = true
}

/** Required-field validation for the revise form. */
const reviseValid = computed(() => {
  const op = props.plan?.operation
  if (op === 'talk' || op === 'event') return !!(editParams.content || '').trim()
  if (op === 'weather') return !!editParams.condition
  return true
})

/** Emit the revised params for the current operation type. */
function submitRevise() {
  let out = {}
  const op = props.plan?.operation
  if (op === 'weather') {
    out = { condition: editParams.condition }
  } else if (op === 'talk') {
    out = { npcRef: editParams.npcRef, content: (editParams.content || '').trim() }
  } else if (op === 'action') {
    out = { npcRef: editParams.npcRef }
    if ((editParams.reason || '').trim()) out.reason = editParams.reason.trim()
  } else if (op === 'event') {
    out = { content: (editParams.content || '').trim() }
    if ((editParams.title || '').trim()) out.title = editParams.title.trim()
  } else if (op === 'clock') {
    if (advanceSel.value) out.advance = true
    if (rateSel.value != null && rateSel.value !== '') out.rate = Number(rateSel.value)
    if (pausedSel.value != null) out.paused = !!pausedSel.value
    if (worldRunningSel.value != null) out.worldRunning = Number(worldRunningSel.value)
  }
  emit('revise', { plan: props.plan, params: out })
}
</script>

<style scoped>
.assistant-confirm {
  border: 1px solid var(--border-l2, #e5e9f2);
  border-radius: var(--radius-md);
  background: var(--bg-elev, #ffffff);
  overflow: hidden;
}
.assistant-confirm-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: color-mix(in srgb, var(--color-warning, #f0a020) 10%, transparent);
  border-bottom: 1px solid var(--border-l1, #eef1f6);
}
.assistant-confirm-type {
  font-size: var(--fs-body-sm);
  color: var(--color-warning, #f0a020);
  background: color-mix(in srgb, var(--color-warning, #f0a020) 14%, transparent);
  border-radius: var(--radius-pill);
  padding: 1px 8px;
}
.assistant-confirm-title {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-strong, #1f2a44);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.assistant-confirm-risk {
  font-size: var(--fs-body-sm);
  padding: 1px 8px;
  border-radius: var(--radius-pill);
  white-space: nowrap;
}
.assistant-confirm-risk.high {
  color: var(--color-danger, #e5484d);
  background: color-mix(in srgb, var(--color-danger, #e5484d) 12%, transparent);
}
.assistant-confirm-risk.low {
  color: var(--color-success, #34c77b);
  background: color-mix(in srgb, var(--color-success, #34c77b) 12%, transparent);
}
.assistant-confirm-body {
  padding: 6px 12px 8px;
}
.assistant-confirm-row {
  display: flex;
  gap: 10px;
  padding: 4px 0;
  border-bottom: 1px dashed var(--border-l1, #eef1f6);
  font-size: var(--fs-body-sm);
}
.assistant-confirm-row:last-child { border-bottom: none; }
.assistant-confirm-row .k {
  flex: 0 0 42px;
  color: var(--text-dim, #8a94a8);
}
.assistant-confirm-row .v {
  color: var(--text-main, #3a4660);
  word-break: break-all;
  line-height: 1.5;
}
/* Revise-and-execute edit form */
.assistant-confirm-edit {
  margin: 0 12px 10px;
  padding: 8px 10px;
  border: 1px dashed var(--border-l2, #e5e9f2);
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-primary, #4f6ef7) 4%, transparent);
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.as-edit-title { font-size: var(--fs-meta); font-weight: 600; color: var(--color-primary, #4f6ef7); }
.as-edit-row { display: flex; align-items: center; gap: 8px; font-size: var(--fs-body-sm); }
.as-edit-row .k { flex: 0 0 42px; color: var(--text-dim, #8a94a8); }
.as-edit-col { display: flex; flex-direction: column; gap: 7px; }
.as-edit-check { font-size: var(--fs-body-sm); color: var(--text-main, #3a4660); display: flex; align-items: center; gap: 6px; }
.as-edit-input {
  flex: 1;
  min-width: 0;
  padding: 5px 8px;
  border: 1px solid var(--border-l2, #e5e9f2);
  border-radius: var(--radius-xs);
  background: var(--bg-input, #fff);
  color: var(--text-main, #3a4660);
  font-size: var(--fs-body-sm);
}
.as-edit-text {
  width: 100%;
  resize: none;
  padding: 5px 8px;
  border: 1px solid var(--border-l2, #e5e9f2);
  border-radius: var(--radius-xs);
  background: var(--bg-input, #fff);
  color: var(--text-main, #3a4660);
  font-size: var(--fs-body-sm);
  line-height: 1.5;
}
.as-edit-input:focus, .as-edit-text:focus { outline: none; border-color: var(--color-primary, #4f6ef7); }
/* Keyboard focus must stay visible. */
.as-edit-input:focus-visible, .as-edit-text:focus-visible { outline: 2px solid var(--accent); outline-offset: -2px; }
.as-edit-actions { display: flex; gap: 8px; margin-top: 2px; }
.assistant-confirm-actions {
  display: flex;
  gap: 8px;
  padding: 0 12px 10px;
}
.assistant-confirm-btn {
  flex: 1;
  padding: 7px 0;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-l2, #e5e9f2);
  background: var(--bg-input, #fff);
  color: var(--text-main, #3a4660);
  font-size: var(--fs-body-sm);
  cursor: pointer;
}
.assistant-confirm-btn.small { padding: 5px 0; font-size: var(--fs-body-sm); }
.assistant-confirm-btn.primary {
  background: var(--color-primary, #4f6ef7);
  border-color: var(--color-primary, #4f6ef7);
  color: #fff;
}
.assistant-confirm-btn.revise {
  border-color: color-mix(in srgb, var(--color-primary, #4f6ef7) 40%, transparent);
  color: var(--color-primary, #4f6ef7);
}
.assistant-confirm-btn:disabled { opacity: 0.5; cursor: not-allowed; }
.assistant-confirm-done {
  padding: 8px 12px 10px;
  font-size: var(--fs-body-sm);
  color: var(--color-success, #34c77b);
  line-height: 1.5;
}
</style>
