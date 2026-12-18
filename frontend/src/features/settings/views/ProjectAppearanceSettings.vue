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
    Appearance and layout settings: the visual exit for every shell preference.
    The page has to exist because the layout rewrite turned many settings into hidden gestures such as dragging
    or icon clicks, which nobody finds without one place that lists them, and it is also the only way to reset
    everything. Project and global mode share this page, since the preferences are user level.
  -->
  <div class="settings-stack">
    <PageHeader :title="t('settings.appearance.title')" :desc="t('settings.appearance.desc')">
      <template #actions>
        <el-button size="small" @click="restartTour">
          <el-icon><HIcon name="ic_public_highlight" /></el-icon>
          <span>{{ t('settings.appearance.restartTour') }}</span>
        </el-button>
        <el-button size="small" @click="resetAll">{{ t('settings.appearance.reset') }}</el-button>
      </template>
    </PageHeader>

    <!-- ===== Sidebar ===== -->
    <section class="set-card">
      <div class="set-card-head">
        <h3 class="set-card-title">{{ t('settings.appearance.sidebarTitle') }}</h3>
        <span class="set-tip">{{ t('settings.appearance.sidebarTip') }}</span>
      </div>

      <div class="set-row">
        <span class="set-row-label">{{ t('settings.appearance.sidebarWidth') }}</span>
        <div class="set-control wide">
          <el-slider
            :model-value="layout.sidebarWidth"
            :min="SIDEBAR_MIN_WIDTH"
            :max="SIDEBAR_MAX_WIDTH"
            :step="4"
            show-input
            :show-input-controls="false"
            @update:model-value="onWidth"
          />
        </div>
        <span class="set-value">{{ effectiveSidebarWidth }}px</span>
      </div>

      <div class="set-row">
        <span class="set-row-label">{{ t('settings.appearance.sidebarCollapsed') }}</span>
        <div class="set-control">
          <el-switch :model-value="layout.sidebarCollapsed" @update:model-value="(v) => layout.toggleSidebar(v)" />
        </div>
        <span class="set-value is-fill">{{ t('settings.appearance.sidebarCollapsedHint') }}</span>
      </div>

      <div class="set-row">
        <span class="set-row-label">{{ t('settings.appearance.sidebarDrag') }}</span>
        <div class="set-control">
          <el-switch :model-value="layout.dragEnabled" @update:model-value="(v) => layout.setDragEnabled(v)" />
        </div>
        <span class="set-value is-fill">{{ t('settings.appearance.sidebarDragHint') }}</span>
      </div>
    </section>

    <!-- ===== Density ===== -->
    <section class="set-card">
      <div class="set-card-head">
        <h3 class="set-card-title">{{ t('settings.appearance.densityTitle') }}</h3>
        <span class="set-tip">{{ t('settings.appearance.densityTip') }}</span>
      </div>
      <div class="ap-density">
        <button
          v-for="d in DENSITY_MODES"
          :key="d.key"
          class="ap-density-item"
          :class="{ active: layout.density === d.key }"
          @click="layout.setDensity(d.key)"
        >
          <span class="ap-density-name">{{ t(`shell.density.${d.key}.name`) }}</span>
          <span class="ap-density-desc">{{ t(`shell.density.${d.key}.desc`) }}</span>
        </button>
      </div>

      <div class="set-row">
        <span class="set-row-label">{{ t('settings.appearance.contentWidth') }}</span>
        <div class="set-control">
          <el-radio-group :model-value="layout.contentMode" @update:model-value="(v) => layout.setContentMode(v)">
            <el-radio-button v-for="m in CONTENT_MODES" :key="m.key" :value="m.key">{{
              t(`shell.content.${m.key}.name`)
            }}</el-radio-button>
          </el-radio-group>
        </div>
        <span class="set-value is-fill">{{ contentModeHint }}</span>
      </div>
    </section>

    <!-- ===== Panel pinning ===== -->
    <section class="set-card">
      <div class="set-card-head">
        <h3 class="set-card-title">{{ t('settings.appearance.drawersTitle') }}</h3>
        <span class="set-tip">{{ t('settings.appearance.drawersTip') }}</span>
      </div>
      <div class="ap-drawers">
        <div v-for="d in DRAWERS" :key="d.id" class="ap-drawer-item">
          <el-icon class="ap-drawer-icon" :size="16"><HIcon :name="d.icon" /></el-icon>
          <span class="ap-drawer-text">
            <span class="ap-drawer-name">{{ t(d.titleKey) }}</span>
            <span class="ap-drawer-side">{{
              d.side === 'left' ? t('settings.appearance.drawerLeft') : t('settings.appearance.drawerRight')
            }}</span>
          </span>
          <el-tag v-if="layout.pinnedOpen[d.id]" size="small" type="success" effect="plain">{{
            t('settings.appearance.drawerPinned')
          }}</el-tag>
          <el-tag v-else-if="layout.openDrawerId === d.id" size="small" type="primary" effect="plain">{{
            t('settings.appearance.drawerOpening')
          }}</el-tag>
          <el-button size="small" text @click="layout.toggleDrawer(d.id)">
            {{
              layout.isDrawerVisible(d.id) ? t('settings.appearance.drawerClose') : t('settings.appearance.drawerOpen')
            }}
          </el-button>
          <el-button
            size="small"
            :type="layout.drawerPinned[d.id] ? 'primary' : 'default'"
            text
            @click="layout.toggleDrawerPin(d.id)"
          >
            {{ layout.drawerPinned[d.id] ? t('settings.appearance.drawerUnpin') : t('settings.appearance.drawerPin') }}
          </el-button>
        </div>
      </div>
    </section>

    <!-- ===== Tour and shortcuts ===== -->
    <section class="set-card">
      <div class="set-card-head">
        <h3 class="set-card-title">{{ t('settings.appearance.helpTitle') }}</h3>
        <span class="set-tip">{{ t('settings.appearance.helpTip') }}</span>
      </div>
      <div class="set-row">
        <span class="set-row-label">{{ t('settings.appearance.tourLabel') }}</span>
        <div class="set-control">
          <el-button size="small" @click="restartTour">{{ t('settings.appearance.tourPlay') }}</el-button>
        </div>
        <span class="set-value is-fill">{{
          layout.tourSeen ? t('settings.appearance.tourSeen') : t('settings.appearance.tourUnseen')
        }}</span>
      </div>
      <div class="set-row">
        <span class="set-row-label">{{ t('settings.appearance.hotkeyLabel') }}</span>
        <div class="set-control">
          <el-button size="small" @click="layout.openDrawer('help')">{{ t('settings.appearance.openHelp') }}</el-button>
        </div>
        <span class="set-value is-fill">{{ t('settings.appearance.hotkeyList') }}</span>
      </div>
    </section>
  </div>
</template>

<script setup>
/**
 * Appearance and layout settings page.
 *
 * It exposes every layout store preference as a visible control and adds restore defaults and replay tour. The
 * page makes no business request at all, since the preferences are local, which is why project and global mode
 * can share one component at /world/:id/settings/appearance and /settings/appearance.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  useLayoutStore,
  DENSITY_MODES,
  CONTENT_MODES,
  SIDEBAR_MIN_WIDTH,
  SIDEBAR_MAX_WIDTH,
  SIDEBAR_DEFAULT_WIDTH
} from '@/shared/store/layout'
import { useShellLayout } from '@/shared/layout/useShellLayout'
import PageHeader from '@/shared/layout/PageHeader.vue'

const { t } = useI18n()
const layout = useLayoutStore()
const { effectiveSidebarWidth } = useShellLayout()

/** Read only list matching the drawer declarations in AppShell, used here for display and toggles only */
const DRAWERS = [
  { id: 'pinned', titleKey: 'settings.appearance.drawer.workspace', icon: 'ic_gallery_map_all', side: 'left' },
  { id: 'cast', titleKey: 'settings.appearance.drawer.cast', icon: 'ic_public_contacts', side: 'left' },
  { id: 'mind', titleKey: 'settings.appearance.drawer.mind', icon: 'ic_public_albums', side: 'left' },
  { id: 'world', titleKey: 'settings.appearance.drawer.world', icon: 'ic_public_worldclock', side: 'left' },
  { id: 'ai-runtime', titleKey: 'settings.appearance.drawer.aiRuntime', icon: 'ic_public_spinner', side: 'right' },
  { id: 'help', titleKey: 'settings.appearance.drawer.help', icon: 'ic_public_file', side: 'right' }
]

const contentModeHint = computed(() =>
  layout.contentMode === 'wide'
    ? t('settings.appearance.contentHintWide')
    : t('settings.appearance.contentHintCentered')
)

function onWidth(v) {
  layout.setSidebarWidth(v)
}
function restartTour() {
  layout.startTour()
}

/** Restore defaults: width, collapse, density, content width, drag and pinned panels, leaving theme and account */
function resetAll() {
  layout.resetSidebarWidth()
  layout.toggleSidebar(false)
  layout.setSidebarManualExpand(false)
  layout.setDensity('cozy')
  layout.setContentMode('centered')
  layout.setDragEnabled(true)
  for (const d of DRAWERS) {
    if (layout.drawerPinned[d.id]) layout.toggleDrawerPin(d.id)
    if (layout.isDrawerVisible(d.id)) layout.closeDrawer(d.id)
  }
}
</script>

<style scoped>
/* Cards, titles, rows and hints follow the global settings page rules, so only the density picker and the
   drawer list are specific to this page */
/* Density picker */
.ap-density {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: var(--space-2, 8px);
  margin-bottom: var(--space-3, 12px);
}
.ap-density-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 12px;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  cursor: pointer;
  text-align: left;
  transition: all var(--duration-hover) var(--ease-standard);
}
.ap-density-item:hover {
  border-color: var(--accent-border);
}
.ap-density-item.active {
  border-color: var(--accent);
  background: var(--accent-soft);
}
.ap-density-name {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
}
.ap-density-desc {
  font-size: var(--fs-body);
  color: var(--text-tertiary);
  line-height: 1.5;
}

/* Panel pinning list: rows separated by dashed rules */
.ap-drawers {
  display: flex;
  flex-direction: column;
}
.ap-drawer-item {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  padding: 7px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.ap-drawer-item:last-child {
  border-bottom: none;
}
.ap-drawer-icon {
  color: var(--accent-text);
  flex-shrink: 0;
}
.ap-drawer-text {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}
.ap-drawer-name {
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.ap-drawer-side {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
</style>
