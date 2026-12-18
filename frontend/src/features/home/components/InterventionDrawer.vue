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
  <!-- Intervention drawer: talk to or trigger a character, inject a world event,
       and adjust speed, pause or advance the clock. -->
  <el-drawer
    v-model="open"
    :title="t('home.intervene.title')"
    size="420px"
    :destroy-on-close="false"
    class="iv-drawer"
  >
    <div class="iv-body">
      <!-- Character intervention -->
      <div class="iv-section">
        <div class="iv-title">{{ t('home.intervene.character') }}</div>
        <el-select
          v-model="targetRef"
          size="small"
          :placeholder="t('home.intervene.selectCharacter')"
          filterable
          clearable
          style="width: 100%"
        >
          <el-option v-for="n in npcs" :key="n.npcRef" :label="n.npcName || n.npcRef" :value="n.npcRef">
            <span>{{ n.npcName || n.npcRef }}</span>
            <el-tag
              v-if="n.npcType === 'special'"
              size="small"
              type="warning"
              effect="plain"
              style="margin-left: 8px"
              >{{ t('home.intervene.special') }}</el-tag
            >
          </el-option>
        </el-select>
        <div v-if="target" class="iv-target">
          {{ target.npcName || target.npcRef }} · {{ moveLabel(target.moveState) }} ·
          {{ target.actionText || '—' }}
        </div>
        <el-input
          v-model="talkText"
          size="small"
          :placeholder="t('home.intervene.sayPlaceholder')"
          @keyup.enter="doTalk"
        >
          <template #append>
            <el-button :disabled="!talkText.trim() || !target" :loading="talking" @click="doTalk">{{
              t('home.intervene.interject')
            }}</el-button>
          </template>
        </el-input>
        <div class="iv-btns">
          <el-button
            v-if="target && target.npcType === 'special'"
            size="small" :loading="acting" @click="doAction"
          >{{ t('home.intervene.triggerAction') }}</el-button>
          <el-tag v-else-if="target" size="small" type="info" effect="plain">{{
            t('home.intervene.crowdNoAction')
          }}</el-tag>
        </div>
      </div>

      <!-- World event injection -->
      <div class="iv-section">
        <div class="iv-title">{{ t('home.intervene.eventTitle') }}</div>
        <el-input
          v-model="eventText"
          size="small"
          type="textarea"
          :rows="2"
          :placeholder="t('home.intervene.eventPlaceholder')"
        />
        <el-button size="small" :disabled="!eventText.trim()" :loading="injecting" @click="doEvent">{{
          t('home.intervene.injectEvent')
        }}</el-button>
      </div>

      <!-- Clock intervention -->
      <div class="iv-section">
        <div class="iv-title">{{ t('home.intervene.clockTitle') }}</div>
        <div class="iv-clock-row">
          <el-select v-model="rateValue" size="small" style="width: 90px" @change="doRate">
            <el-option v-for="r in [1, 2, 4, 8, 12, 24, 48, 96]" :key="r" :label="`×${r}`" :value="r" />
          </el-select>
          <el-button size="small" :type="clock.paused ? 'success' : 'warning'" :loading="clockBusy" @click="doPause">
            {{ clock.paused ? t('home.intervene.resume') : t('home.intervene.pause') }}
          </el-button>
          <el-button size="small" :loading="advancing" @click="doAdvance">{{
            t('home.intervene.advance')
          }}</el-button>
        </div>
        <div class="iv-hint">{{ t('home.intervene.hint') }}</div>
      </div>
    </div>
  </el-drawer>
</template>

<script setup>
/** Intervention drawer; events are emitted to the home station. */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** Character list */
  npcs: { type: Array, default: () => [] },
  /** World clock */
  clock: { type: Object, default: () => ({}) }
})
const emit = defineEmits(['update:modelValue', 'talk', 'act', 'event-inject', 'rate-change', 'pause', 'advance'])

const open = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

const targetRef = ref(null)
const talkText = ref('')
const eventText = ref('')
const rateValue = ref(4)
const talking = ref(false)
const acting = ref(false)
const injecting = ref(false)
const clockBusy = ref(false)
const advancing = ref(false)

const target = computed(() => props.npcs.find((n) => n.npcRef === targetRef.value) || null)

watch(() => props.clock.rate, (v) => { if (v != null) rateValue.value = v }, { immediate: true })
watch(open, (v) => { if (v && props.clock.rate != null) rateValue.value = props.clock.rate })

function moveLabel(s) {
  const key = {
    idle: 'idle',
    walking: 'walking',
    acting: 'acting',
    talking: 'talking',
    resting: 'resting'
  }[s]
  return key ? t(`home.activity.move.${key}`) : s || '—'
}

async function doTalk() {
  const content = talkText.value.trim()
  if (!target.value || !content) return
  talking.value = true
  try {
    await emit('talk', { npcRef: target.value.npcRef, content })
    talkText.value = ''
  } finally { talking.value = false }
}

async function doAction() {
  if (!target.value) return
  acting.value = true
  try { await emit('act', target.value.npcRef) } finally { acting.value = false }
}

async function doEvent() {
  const content = eventText.value.trim()
  if (!content) return
  injecting.value = true
  try { await emit('event-inject', content); eventText.value = '' } finally { injecting.value = false }
}

async function doRate(v) {
  clockBusy.value = true
  try { await emit('rate-change', v) } finally { clockBusy.value = false }
}
async function doPause() {
  clockBusy.value = true
  try { await emit('pause') } finally { clockBusy.value = false }
}
async function doAdvance() {
  advancing.value = true
  try { await emit('advance') } finally { advancing.value = false }
}
</script>

<style scoped>
.iv-body { display: flex; flex-direction: column; gap: 16px; }
.iv-section { display: flex; flex-direction: column; gap: 8px; }
.iv-title { font-size: var(--fs-body-sm); font-weight: 700; color: var(--text-primary, #e8f0ff); }
.iv-target {
  font-size: var(--fs-body-sm); color: var(--text-secondary, #9db8e8);
  padding: 6px 9px; border-radius: var(--radius-sm);
  background: var(--brand-gradient-soft, rgba(77,159,255,0.1));
}
.iv-btns { display: flex; align-items: center; gap: 8px; }
.iv-clock-row { display: flex; align-items: center; gap: 8px; }
.iv-hint { font-size: var(--fs-meta); color: var(--text-placeholder, #6b7fa8); }
</style>
