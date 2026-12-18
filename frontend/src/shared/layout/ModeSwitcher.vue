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
  <!--
    Operating mode switcher, sitting to the right of the world name.
    The badge answers "how far has this mode been bent away from its preset".
    Modes without an available page are listed and disabled with a reason rather
    than navigating nowhere.
  -->
  <el-dropdown v-if="projectId != null" trigger="click" placement="bottom-start" @command="onCommand">
    <button
      class="ms-btn"
      data-tour="mode-switch"
      :title="t('shell.mode.currentHint', { name: navModeName(current), desc: navModeDesc(current) })"
    >
      <el-icon :size="15"><HIcon :name="current.icon" /></el-icon>
      <span class="ms-name">{{ navModeShort(current) }}</span>
      <span v-if="customized" class="ms-badge" :title="t('shell.mode.customizedHint', { deviations: deviationText })">{{
        t('shell.mode.customized')
      }}</span>
      <el-icon :size="12" class="ms-caret"><HIcon name="ArrowDown" /></el-icon>
    </button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item :disabled="true">
          <span class="ms-head">{{ t('shell.mode.head') }}</span>
        </el-dropdown-item>
        <el-dropdown-item
          v-for="m in MODES"
          :key="m.key"
          :command="m.key"
          :disabled="!m.routeReady"
          :class="{ 'is-current': m.key === current.key }"
        >
          <span class="ms-item">
            <span class="ms-item-name">
              {{ navModeName(m) }}
              <em v-if="m.key === current.key" class="ms-item-tag">{{ t('shell.mode.currentTag') }}</em>
            </span>
            <span class="ms-item-desc">{{ modeDesc(m) }}</span>
          </span>
        </el-dropdown-item>
        <el-dropdown-item v-if="customized" :disabled="true">
          <span class="ms-foot">{{ t('shell.mode.deviationFoot', { deviations: deviationText }) }}</span>
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup>
/**
 * Operating mode switcher.
 *
 * Shows the current mode and its deviation badge, offers the three modes, and asks
 * for confirmation when the world is about to be unfrozen. It deliberately does not
 * decide the mode from local switches, does not issue the request itself, and does
 * not navigate: the shell owns that so there is exactly one error path.
 *
 * Switching from chat back to world resumes world time, which users must confirm.
 * The opposite direction has the same weight: freezing a running world used to
 * happen silently and nobody noticed.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MODES, modeInfo } from './navModel'
import { navModeDesc, navModeName, navModeShort } from './navLabels'
import { tBackend } from '@/i18n/resolve'
import { useModeStore } from '@/shared/store/mode'

const props = defineProps({
  /** Project id; the mode is a per-project fact. */
  projectId: { type: Number, default: null }
})

const emit = defineEmits(['switch-mode'])

const { t } = useI18n()
const modeStore = useModeStore()

/** Current mode metadata; missing data renders as world mode instead of blank. */
const current = computed(() => modeInfo(modeStore.modeOf(props.projectId)))
const customized = computed(() => modeStore.customizedOf(props.projectId))

/** Deviations rendered in the current language, joined with the locale separator. */
const deviationText = computed(() => {
  const deviations = modeStore.viewOf(props.projectId)?.deviations || []
  const separator = t('common.text.listSeparator')
  return deviations.map((d) => tBackend('deviation', d)).join(separator) || t('shell.mode.none')
})

/** Description of one mode in the list, or why it cannot be entered. */
function modeDesc(mode) {
  if (mode.routeReady) return navModeDesc(mode)
  return mode.unavailableReason || t('shell.mode.unavailable')
}

/**
 * Select a mode: no-op for the active one, confirmation required when unfreezing.
 */
function onCommand(mode) {
  if (!mode || mode === current.value.key) return
  const target = modeInfo(mode)
  if (!target.routeReady) {
    ElMessage.info(modeDesc(target))
    return
  }
  // Chat to world resumes world time; the backend rejects unconfirmed requests too.
  if (current.value.key === 'chat' && mode === 'world') {
    ElMessageBox.confirm(t('shell.mode.thawMessage'), t('shell.mode.thawTitle'), {
      confirmButtonText: t('shell.mode.thawConfirm'),
      cancelButtonText: t('shell.mode.thawCancel'),
      type: 'warning'
    })
      .then(() => emit('switch-mode', { mode, confirmThaw: true }))
      .catch(() => {
        /* Cancelled: the world stays frozen. */
      })
    return
  }
  emit('switch-mode', { mode, confirmThaw: false })
}
</script>

<style scoped>
.ms-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 8px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-xs);
  background: var(--bg-l2);
  color: var(--text-regular);
  cursor: pointer;
  font-size: var(--fs-meta);
  line-height: 1;
  white-space: nowrap;
}
.ms-btn:hover {
  border-color: var(--brand-primary, var(--border-l2));
  color: var(--text-primary);
}
.ms-name {
  font-weight: 500;
}
.ms-badge {
  padding: 1px 5px;
  border-radius: var(--radius-pill);
  background: var(--warning-bg, rgba(230, 162, 60, 0.18));
  color: var(--warning-text, #b88230);
  font-size: var(--fs-caption);
}
.ms-caret {
  opacity: 0.6;
}
.ms-head {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}
.ms-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 2px 0;
}
.ms-item-name {
  font-size: var(--fs-body-sm);
  color: var(--text-primary);
}
.ms-item-tag {
  margin-left: 6px;
  padding: 0 4px;
  border-radius: var(--radius-xs);
  background: var(--brand-primary-weak, rgba(64, 128, 255, 0.16));
  color: var(--brand-primary, #4080ff);
  font-size: var(--fs-caption);
  font-style: normal;
}
.ms-item-desc {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}
.ms-foot {
  color: var(--text-secondary);
  font-size: var(--fs-meta);
}

/* Phone tier: keep the entry, drop the label and the deviation badge. The icon still tells the mode
   apart and the tooltip spells it out, while the saved 60-80px is what lets the world name stay
   readable on a 390px strip. */
html[data-viewport='phone'] .ms-btn {
  padding: 0 6px;
  gap: 2px;
}
html[data-viewport='phone'] .ms-name,
html[data-viewport='phone'] .ms-badge {
  display: none;
}
</style>
