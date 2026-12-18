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
  <div class="autoplay">
    <!-- Running: the badge says how far the performance is, the button ends it -->
    <template v-if="state.running">
      <span class="autoplay-pill" :title="pillTitle">
        <span class="autoplay-dot"></span>{{ t('chat.autoplay.pill', { turns: state.turns, maxTurns: state.maxTurns }) }}
      </span>
      <el-button size="small" type="danger" text :loading="state.busy" @click="$emit('stop')">{{ t('chat.autoplay.stop') }}</el-button>
    </template>
    <!-- Idle: one button, then a dialog for the scenario -->
    <el-button v-else size="small" type="primary" text :disabled="!canStart" :title="idleTitle" @click="openDialog">
      <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;{{ t('chat.autoplay.start') }}
    </el-button>

    <el-dialog v-model="dialog.visible" :title="t('chat.autoplay.dialogTitle')" width="560px" append-to-body>
      <div class="autoplay-tip">
        {{ t('chat.autoplay.dialogTip') }}
      </div>
      <el-input
        v-model="dialog.scenario"
        type="textarea"
        :rows="5"
        resize="none"
        maxlength="2000"
        show-word-limit
        :placeholder="t('chat.autoplay.scenarioPlaceholder')"
      />
      <div class="autoplay-hint">{{ t('chat.autoplay.scenarioHint') }}</div>
      <template #footer>
        <el-button @click="dialog.visible = false">{{ t('chat.autoplay.cancel') }}</el-button>
        <el-button type="primary" :loading="state.busy" @click="confirm">{{ t('chat.autoplay.startButton') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Auto-play entry of the chat header.
 *
 * Presentation only: the page owns the state and the calls, this component owns the scenario dialog and the
 * wording. It never talks to the API, so the same bar can sit on any conversation surface later.
 */
import { computed, reactive } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Server-side performance state: { running, turns, maxTurns, busy } */
  state: { type: Object, required: true },
  /** Whether this conversation can start a performance (single chat with at least one character) */
  canStart: { type: Boolean, default: false }
})
const emit = defineEmits(['start', 'stop'])

const dialog = reactive({ visible: false, scenario: '' })

const pillTitle = computed(() =>
  t('chat.autoplay.pillTitle', { turns: props.state.turns, maxTurns: props.state.maxTurns })
)
const idleTitle = computed(() =>
  props.canStart ? t('chat.autoplay.idleTitle') : t('chat.autoplay.singleOnly')
)

function openDialog() {
  if (!props.canStart) return
  dialog.scenario = ''
  dialog.visible = true
}

function confirm() {
  const scenario = dialog.scenario.trim()
  dialog.visible = false
  emit('start', scenario)
}
</script>

<style scoped>
.autoplay {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
/* Running badge: a quiet pill, the same shape as the scene pills of the header */
.autoplay-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 10px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-body-sm);
  color: var(--accent-text);
  background: var(--accent-soft);
  border: 1px solid var(--accent-border);
  white-space: nowrap;
}
.autoplay-dot {
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  background: var(--accent);
  animation: autoplay-pulse var(--anim-breathe) var(--ease-standard) infinite;
}
@keyframes autoplay-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.25;
  }
}
/* Reduced motion: keep the badge, drop the pulse */
@media (prefers-reduced-motion: reduce) {
  .autoplay-dot {
    animation: none;
  }
}
.autoplay-tip {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.6;
  margin-bottom: 10px;
}
.autoplay-hint {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  line-height: 1.5;
  margin-top: 8px;
}
</style>
