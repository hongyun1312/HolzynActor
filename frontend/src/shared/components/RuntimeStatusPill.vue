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

  RuntimeStatusPill: the single indicator and control for whether the world is running (V2.0, batch one).

  Why it exists, measured before the change: the sandbox page had three separate indicators for the
  same fact, a topbar switch, a map overlay reading paused with a start button, and a line in the
  event stream saying the world had been activated. They sat a screen apart with overlapping meaning,
  so the user could not tell which one to press, and the three buttons continue, advance one round and
  start advancing were near-synonyms with no explanation of the difference.

  Rules, collapsing all of that into one place:
  the badge shows the state with colour, text and a dot, three encodings at once;
  the primary button is the only state-changing action, start when paused and pause when running;
  the secondary button is a clearly distinct single-step action, advance one round, with a tooltip
  explaining how it differs from the primary;
  changing the state happens only here, and other places such as the map overlay may exist solely as
  a first-entry notice without their own call to action.

  Usage:
  <RuntimeStatusPill
    :status="clock.paused ? 'paused' : 'running'"
    :time-text="clockText"
    primary-text="..." pause-text="..."
    advance-text="..." :busy="clockBusy"
    @primary="togglePause" @advance="advanceOne" />
-->
<template>
  <div class="rsp" :class="`is-${status}`">
    <span class="rsp-badge" :title="badgeTitle">
      <i class="rsp-dot" aria-hidden="true"></i>
      <span class="rsp-status-text">{{ statusText }}</span>
    </span>

    <span v-if="timeText" class="rsp-time" :title="timeTooltip || timeText">{{ timeText }}</span>

    <el-button
      v-if="primaryLabel"
      class="rsp-primary"
      :type="status === 'paused' || status === 'stopped' ? 'success' : 'default'"
      size="small"
      :loading="busy"
      :title="primaryTitle"
      @click="emit('primary')"
    >
      <span aria-hidden="true">{{ status === 'paused' || status === 'stopped' ? '▶' : '⏸' }}</span>
      <span class="rsp-btn-label">{{ status === 'paused' || status === 'stopped' ? primaryLabel : pauseLabel }}</span>
    </el-button>

    <el-button
      v-if="advanceLabel"
      class="rsp-advance"
      size="small"
      :disabled="busy"
      :title="t('shell.runtime.advanceHint')"
      @click="emit('advance')"
      >{{ advanceLabel }}</el-button
    >
  </div>
</template>

<script setup>
/**
 * World runtime status pill: a state badge, the only primary action and a clearly distinct secondary
 * action.
 *
 * See docs/设计文档/HolzynActor_界面布局与IA人性化重构_方案_V2.0.md §5.5
 */
import { computed } from 'vue'
import { t } from '@/i18n'

const props = defineProps({
  /** running, paused, stopped, blocked or idle */
  status: { type: String, default: 'running' },
  /** Status label override; empty resolves the label from status */
  statusLabel: { type: String, default: '' },
  /** World time text, such as a full calendar timestamp */
  timeText: { type: String, default: '' },
  /** Full definition of the time text, shown as a tooltip */
  timeTooltip: { type: String, default: '' },
  /** Primary button label while paused or stopped; the stopped state should pass a world-start wording */
  primaryText: { type: String, default: '' },
  /** Primary button label while running */
  pauseText: { type: String, default: '' },
  /** Secondary action label; an empty string hides it */
  advanceText: { type: String, default: '' },
  /** Busy state for both buttons */
  busy: { type: Boolean, default: false }
})
const emit = defineEmits(['primary', 'advance'])

/** Labels fall back to the catalog so a host can override any of them individually */
const primaryLabel = computed(() => props.primaryText || t('shell.runtime.start'))
const pauseLabel = computed(() => props.pauseText || t('shell.runtime.pause'))
const advanceLabel = computed(() => (props.advanceText === '' ? t('shell.runtime.advance') : props.advanceText))

const DEFAULT_LABEL = {
  running: 'shell.runtime.running',
  paused: 'shell.runtime.paused',
  stopped: 'shell.runtime.stopped',
  blocked: 'shell.runtime.blocked',
  idle: 'shell.runtime.idle'
}
const statusText = computed(() => {
  if (props.statusLabel) return props.statusLabel
  const key = DEFAULT_LABEL[props.status]
  return key ? t(key) : props.status
})
const badgeTitle = computed(() => {
  if (props.status === 'paused') return t('shell.runtime.pausedTitle')
  if (props.status === 'running') return t('shell.runtime.runningTitle')
  if (props.status === 'stopped') return t('shell.runtime.stoppedTitle')
  return statusText.value
})
const primaryTitle = computed(() => {
  if (props.status === 'stopped') return t('shell.runtime.startTitle')
  if (props.status === 'paused') return t('shell.runtime.resumeTitle')
  return t('shell.runtime.pauseTitle')
})
</script>

<style scoped>
/* State, time, the only primary action and the secondary action share one line that never wraps */
.rsp {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  white-space: nowrap;
}

.rsp-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-body-sm);
  font-weight: 600;
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  border: 1px solid var(--border-l1);
}
.rsp-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--text-tertiary);
  flex-shrink: 0;
}
.is-running .rsp-badge {
  color: var(--state-success, #22c55e);
  border-color: color-mix(in srgb, var(--state-success, #22c55e) 40%, transparent);
}
.is-running .rsp-dot {
  background: var(--state-success, #22c55e);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--state-success, #22c55e) 18%, transparent);
}
.is-paused .rsp-badge {
  color: var(--state-warn, #f59e0b);
  border-color: color-mix(in srgb, var(--state-warn, #f59e0b) 40%, transparent);
}
.is-paused .rsp-dot {
  background: var(--state-warn, #f59e0b);
}
.is-stopped .rsp-badge {
  color: var(--text-tertiary);
  border-color: var(--border-l1);
}
.is-stopped .rsp-dot {
  background: var(--text-tertiary);
}
.is-blocked .rsp-badge {
  color: var(--state-error, #ef4444);
  border-color: color-mix(in srgb, var(--state-error, #ef4444) 40%, transparent);
}
.is-blocked .rsp-dot {
  background: var(--state-error, #ef4444);
}

.rsp-time {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
  overflow: hidden;
  text-overflow: ellipsis;
  min-width: 0;
}
.rsp-btn-label {
  margin-left: 3px;
}

/* Phone portrait: the state, the calendar text and both actions on one nowrap line came to about
   540px, so the whole page was pushed wider than the screen and clipped. The time keeps the first
   line next to the state badge, the two actions share the second line. */
html[data-viewport='phone'] .rsp {
  flex-wrap: wrap;
  row-gap: 6px;
  white-space: normal;
}
html[data-viewport='phone'] .rsp-time {
  flex: 1 1 120px;
  white-space: nowrap;
}
html[data-viewport='phone'] .rsp-primary,
html[data-viewport='phone'] .rsp-advance {
  flex: 1 1 auto;
  margin-left: 0;
}
</style>
