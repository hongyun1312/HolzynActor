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
    "More" menu: the topbar keeps two resident controls (this menu and the application
    menu) and everything lower frequency lives one click deeper. Group order, membership
    and glyphs all come from navModel, so the topbar cannot disagree with the drawers it
    opens or with the settings surface it points at.
  -->
  <el-popover v-model:visible="open" placement="bottom-end" :width="272" trigger="click" popper-class="tb-more-popper">
    <template #reference>
      <button
        class="tb-more-btn"
        :class="{ 'is-open': open }"
        :title="t('shell.more.trigger')"
        :aria-label="t('shell.more.trigger')"
        :aria-expanded="open"
        data-tour="topbar-more"
      >
        <el-icon :size="18"><HIcon name="MoreFilled" /></el-icon>
      </button>
    </template>

    <div class="more-panel" role="menu">
      <section v-for="group in groups" :key="group.key" class="more-group" role="group">
        <div class="more-group-title">{{ t(`shell.more.group.${group.key}`) }}</div>
        <button
          v-for="row in group.items"
          :key="row.key"
          type="button"
          class="more-item"
          :class="{ 'is-on': row.active }"
          role="menuitem"
          :title="row.name"
          @click="onPick(row)"
        >
          <el-icon :size="16" class="more-icon"><HIcon :name="row.icon" /></el-icon>
          <span class="more-text">
            <span class="more-label">{{ row.name }}</span>
            <span class="more-hint">{{ row.hint }}</span>
          </span>
          <span v-if="row.dot" class="more-dot" aria-hidden="true"></span>
          <kbd v-else-if="row.hotkey" class="more-kbd">{{ row.hotkey }}</kbd>
        </button>
      </section>
    </div>
  </el-popover>
</template>

<script setup>
/**
 * Topbar continuation menu.
 *
 * Replaces the row of resident icons (drawer panels, AI runtime, display preferences,
 * language, help) with one entry: the topbar shows three controls instead of eight, and
 * the low frequency actions keep their hints instead of shrinking to anonymous glyphs.
 * Rows still derive from navModel, so a panel added there appears here automatically.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useLayoutStore } from '@/shared/store/layout'
import { TOPBAR_MORE_GROUPS, topbarMoreItems, drawerPanelOf } from './navModel'
import { navDrawerHint, navDrawerTitle, navTopbarHint, navTopbarName } from './navLabels'
import { openSettings } from './settingsEntry'

const props = defineProps({
  /** Current project, null on global pages; the drawer group only exists inside a world. */
  projectId: { type: Number, default: null }
})

const { t } = useI18n()
const layout = useLayoutStore()

/** Popover visibility, also used for the pressed state of the trigger. */
const open = ref(false)

/** Whether inference is in flight, shown as a dot on the runtime row. */
const aiBusy = computed(() => Number(layout.aiRuntime?.inFlight || 0) > 0)

/** Rows for every visible group, with labels and state resolved once per render. */
const groups = computed(() => {
  const visible = topbarMoreItems({ hasProject: !!props.projectId })
  return TOPBAR_MORE_GROUPS.map((key) => ({
    key,
    items: visible
      .filter((item) => item.group === key)
      .map((item) => {
        const panel = item.kind === 'drawer' ? drawerPanelOf(item.key) : null
        return {
          key: item.key,
          kind: item.kind,
          tab: item.tab,
          icon: panel ? panel.icon : item.icon,
          name: panel ? navDrawerTitle(panel) : navTopbarName(item),
          hint: panel ? navDrawerHint(panel) : navTopbarHint(item),
          hotkey: item.hotkey || '',
          active: item.kind === 'drawer' && layout.isDrawerVisible(item.key),
          dot: item.key === 'ai-runtime' && aiBusy.value
        }
      })
  })).filter((group) => group.items.length > 0)
})

/** Run one row: drawers toggle in place, settings asks the root host for a surface. */
function onPick(row) {
  open.value = false
  if (row.kind === 'drawer') layout.toggleDrawer(row.key)
  else openSettings(row.tab || 'general')
}
</script>

<style scoped>
.tb-more-btn {
  position: relative;
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--text-secondary);
  background: transparent;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  cursor: pointer;
  transition:
    background-color var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard);
  flex-shrink: 0;
  -webkit-app-region: no-drag;
  app-region: no-drag;
}
.tb-more-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.tb-more-btn.is-open {
  background: var(--accent-soft);
  color: var(--accent-text);
  border-color: var(--accent-border);
}

.more-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  padding: 4px 0;
}
.more-group {
  display: flex;
  flex-direction: column;
}
.more-group + .more-group {
  padding-top: var(--space-2, 8px);
  border-top: 1px solid var(--border-l1);
}
.more-group-title {
  padding: 4px 12px 2px;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.more-item {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  width: 100%;
  padding: 6px 12px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-regular);
  text-align: left;
  cursor: pointer;
  transition: background-color var(--duration-hover) var(--ease-standard);
}
.more-item:hover,
.more-item:focus-visible {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.more-item.is-on {
  color: var(--accent-text);
}
.more-icon {
  color: var(--text-secondary);
  flex-shrink: 0;
}
.more-item.is-on .more-icon {
  color: var(--accent-text);
}
.more-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
}
.more-label {
  font-size: var(--fs-body);
  line-height: 1.4;
}
.more-hint {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.more-kbd {
  flex-shrink: 0;
  font-family: var(--dsw-font-family-code);
  font-size: var(--fs-meta);
  padding: 1px 5px;
  border: 1px solid var(--border-l2);
  border-bottom-width: 2px;
  border-radius: var(--radius-xs);
  color: var(--text-tertiary);
}
.more-dot {
  flex-shrink: 0;
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--state-success);
}
</style>

<style>
/* The popover is teleported to body: trim its padding so the panel owns the spacing. */
.tb-more-popper.el-popover {
  padding: 4px 4px 6px;
}
</style>
