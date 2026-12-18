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

  Toolbar: the shared in-page toolbar (interface layout and IA rebuild V2.0, batch one).

  Why it exists, measured before the change: above 1440 the sandbox topbar put eight controls of
  nearly equal visual weight on one line, so the user did not know where to look first; at 1024 the
  line wrapped and the second line ended up right-aligned with the entire left half blank. PatternFly
  guidance says a toolbar should show at most three complete actions and put the rest in an overflow
  menu, and Apple HIG caps groups at three. The page had no notion of priority at all, so every new
  action simply appended another control.

  Rules, enforced through the API shape:
  at most maxInline actions stay inline, three by default on the wide tier, and when space runs short
  the rest fold into an overflow menu rather than wrapping. On the narrow tier, where the content area
  is under 1152px as reported by useShellLayout.contentIsNarrow, the inline budget drops to
  narrowMaxInline, one by default, and every other action stays one click away, so the toolbar never
  wraps. Status such as the world clock or run state goes in the #status slot on the left, separated
  from the actions.

  Usage:
  <Toolbar :actions="[
      { key:'advance', label:'...', kind:'primary' },
      { key:'weather', label:'...', icon:'Sunny' },
      { key:'roleplay', label:'...', icon:'VideoPlay' }
    ]" @action="onAction">
    <template #status><RuntimeStatusPill ... /></template>
  </Toolbar>
-->
<template>
  <div class="tb">
    <!-- Left: status area such as the world clock, layered apart from the actions -->
    <div class="tb-status">
      <slot name="status"></slot>
    </div>

    <!-- Right: inline actions within budget plus the overflow menu -->
    <div class="tb-actions">
      <slot name="before"></slot>

      <el-button
        v-for="a in inlineActions"
        :key="a.key"
        class="tb-act"
        :type="a.kind === 'primary' ? 'primary' : a.kind === 'danger' ? 'danger' : 'default'"
        :size="a.size || 'default'"
        :disabled="a.disabled"
        :loading="a.loading"
        :title="a.title || a.label"
        @click="emit('action', a.key)"
      >
        <el-icon v-if="a.icon" :size="14"><HIcon :name="a.icon" /></el-icon>
        <span v-if="a.label" class="tb-act-label">{{ a.label }}</span>
      </el-button>

      <el-dropdown v-if="overflowActions.length" trigger="click" @command="(k) => emit('action', k)">
        <el-button class="tb-act tb-more" :title="t('common.action.more')" :size="moreSize">
          <span class="tb-more-dots" aria-hidden="true">⋯</span>
          <span class="sr-only">{{ t('common.action.more') }}</span>
        </el-button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item v-for="a in overflowActions" :key="a.key" :command="a.key" :disabled="a.disabled">
              <el-icon v-if="a.icon" :size="14"><HIcon :name="a.icon" /></el-icon>
              <span>{{ a.label }}</span>
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>

      <slot name="after"></slot>
    </div>
  </div>
</template>

<script setup>
/**
 * Shared in-page toolbar: the status area stays on the left, the actions on the right, and an inline
 * budget with overflow collection is enforced.
 *
 * On narrow screens the inline budget drops instead of the row wrapping. The budget comes from
 * useShellLayout.contentIsNarrow, which measures the real content width, because at the 1280 baseline
 * the expanded sidebar takes 288px and a viewport check would misjudge it as wide. No media queries
 * are used, so the toolbar always agrees with the shell's collapse tier.
 *
 * See docs/设计文档/HolzynActor_界面布局与IA人性化重构_方案_V2.0.md §5.5
 */
import { computed } from 'vue'
import { useShellLayout } from '@/shared/layout/useShellLayout'
import { t } from '@/i18n'

const props = defineProps({
  /** Actions: [{ key, label, icon, kind:'primary'|'default'|'danger', disabled, loading, title, size }] */
  actions: { type: Array, default: () => [] },
  /** Inline action cap on the wide tier; PatternFly keeps at most three fully visible */
  maxInline: { type: Number, default: 3 },
  /** Inline action cap on the narrow tier; the rest go to the overflow menu and the row never wraps */
  narrowMaxInline: { type: Number, default: 1 },
  /** Overflow button size, to line up with the other buttons on the page */
  moreSize: { type: String, default: 'default' }
})
const emit = defineEmits(['action'])

const { contentIsNarrow } = useShellLayout()
const budget = computed(() => (contentIsNarrow.value ? props.narrowMaxInline : props.maxInline))
const inlineActions = computed(() => props.actions.slice(0, budget.value))
const overflowActions = computed(() => props.actions.slice(budget.value))
</script>

<style scoped>
.tb {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--toolbar-group-gap, 12px);
  min-height: var(--toolbar-h, 44px);
  padding: 6px 10px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  /* Never wrap: a lack of space is absorbed by the overflow menu, because wrapping leaves a blank half row */
  flex-wrap: nowrap;
  overflow: hidden;
}
.tb-status {
  display: flex;
  align-items: center;
  gap: var(--toolbar-gap, 8px);
  min-width: 0;
  flex: 1 1 auto;
}
.tb-actions {
  display: flex;
  align-items: center;
  gap: var(--toolbar-gap, 8px);
  flex: 0 0 auto;
}
.tb-act-label {
  margin-left: 2px;
}
.tb-more-dots {
  font-weight: 700;
  letter-spacing: 1px;
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
  border: 0;
}
</style>
