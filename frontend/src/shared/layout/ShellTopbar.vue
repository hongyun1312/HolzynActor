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
    Topbar, 48px, the only implementation: left context, centre command entry, right two
    controls and window buttons. `mode` selects project or global data, replacing the two
    separate topbars that used to drift apart. On desktop the frameless window makes this
    strip the title bar.
  -->
  <header class="shell-topbar">
    <div class="tb-left">
      <button v-if="showBack" class="tb-icon-btn" :title="backTitleText" @click="$emit('back')">
        <el-icon :size="17"><HIcon name="ArrowLeft" /></el-icon>
      </button>
      <!-- On narrow screens the overlay sidebar is hidden while collapsed, so this
           is the only way to bring it back. Resident forms keep their toggle on the
           sidebar itself and the topbar does not duplicate it. -->
      <button
        v-if="showSidebarToggle"
        class="tb-icon-btn"
        :title="sidebarCollapsed ? t('shell.topbar.expandSidebar') : t('shell.topbar.collapseSidebar')"
        @click="$emit('toggle-sidebar')"
      >
        <el-icon :size="17"><HIcon :name="sidebarCollapsed ? 'Expand' : 'Fold'" /></el-icon>
      </button>

      <!-- World switcher: switching closes the current world and opens the target. -->
      <el-dropdown v-if="mode === 'project'" trigger="click" @command="switchProject">
        <button class="tb-project" :title="t('shell.topbar.switchWorld')">
          <span class="tb-project-name">{{ project?.name || t('shell.topbar.worldFallback') }}</span>
          <el-icon :size="12"><HIcon name="ArrowDown" /></el-icon>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item :disabled="true">
              <span class="tb-dd-title">{{ t('shell.topbar.recentWorlds') }}</span>
            </el-dropdown-item>
            <el-dropdown-item
              v-for="p in projects"
              :key="p.id"
              :command="p.id"
              :class="{ 'is-current': p.id === projectId }"
            >
              {{ p.name }}
            </el-dropdown-item>
            <el-dropdown-item v-if="!projects.length" :disabled="true">{{
              t('shell.topbar.noOtherWorlds')
            }}</el-dropdown-item>
            <el-dropdown-item divided command="__gallery__">{{ t('shell.topbar.backToGallery') }}</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>

      <div v-else class="tb-brand">
        <span class="tb-brand-name">{{ t('common.brand.app') }}</span>
        <span class="tb-brand-sep">|</span>
        <span class="tb-brand-label">{{ brandLabelText }}</span>
      </div>

      <!-- Mode switcher: the shell only presents the mode; one click picks mode and shell. -->
      <ModeSwitcher v-if="mode === 'project'" :project-id="projectId" @switch-mode="$emit('switch-mode', $event)" />

      <!-- Subtitle: the interface description on landing pages, the page name elsewhere. -->
      <span v-if="interfaceSubtitle" class="tb-crumb">
        <span class="tb-crumb-sep">/</span>{{ interfaceSubtitle }}
      </span>
    </div>

    <!-- Centre: opens the palette; it never takes input, avoiding two sources. -->
    <div class="tb-center">
      <button class="tb-search" data-tour="search" :title="t('shell.topbar.searchHint')" @click="$emit('open-command')">
        <el-icon :size="14"><HIcon name="Search" /></el-icon>
        <span class="tb-search-ph">{{ t('shell.topbar.searchPlaceholder') }}</span>
        <kbd class="tb-kbd">Ctrl K</kbd>
      </button>
    </div>

    <!--
        Right cluster: page actions, then the two resident controls. Everything else lives
        in the "more" menu, so the strip stays scannable and each glyph keeps its meaning.
      -->
    <div class="tb-right" data-tour="topbar-icons">
      <slot name="actions"></slot>
      <TopbarMoreMenu :project-id="projectId" />
      <AppMenu />
      <!-- Self-drawn window buttons, rendered only inside the Electron shell. -->
      <WindowControls />
    </div>
  </header>
</template>

<script setup>
/**
 * Topbar shared by the project space and global pages.
 *
 * Left carries the gallery return, sidebar toggle, world switcher and breadcrumb;
 * centre carries the command palette entry; right carries page actions,
 * the continuation menu, the application menu and the window buttons. The resident
 * controls are deliberately two: lower frequency entries belong in the "more" menu,
 * which derives from navModel like every other navigation surface.
 */
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { navInterfaceName } from './navLabels'
import ModeSwitcher from './ModeSwitcher.vue'
import TopbarMoreMenu from './TopbarMoreMenu.vue'
import { fetchProjects } from '@/shared/api'
import { leaveToLibrary } from '@/shared/worldSession'
import AppMenu from '@/shared/components/console/AppMenu.vue'
import WindowControls from './WindowControls.vue'

const props = defineProps({
  mode: { type: String, default: 'project' },
  projectId: { type: Number, default: null },
  project: { type: Object, default: null },
  breadcrumb: { type: String, default: '' },
  /** Interface key, kept for callers that still pass it. */
  interfaceKey: { type: String, default: 'fusheng' },
  /** Brand label in global mode; empty falls back to the localized default. */
  brandLabel: { type: String, default: '' },
  /** Whether to show the gallery return button. */
  showBack: { type: Boolean, default: true },
  /** Back button tooltip; hosts override it when the destination differs. */
  backTitle: { type: String, default: '' },
  /** Whether to show the sidebar toggle, only needed for the overlay sidebar. */
  showSidebarToggle: { type: Boolean, default: false },
  /** Whether the sidebar is collapsed, which decides the icon direction. */
  sidebarCollapsed: { type: Boolean, default: false }
})
const emit = defineEmits(['back', 'toggle-sidebar', 'open-command', 'switch-project', 'switch-mode'])

const router = useRouter()
const { t } = useI18n()

/** Back tooltip, localized unless the host supplied its own wording. */
const backTitleText = computed(() => props.backTitle || t('shell.topbar.backToLibrary'))

/** Brand label for global pages, localized unless the host supplied one. */
const brandLabelText = computed(() => props.brandLabel || t('shell.topbar.console'))

/**
 * Subtitle next to the switcher.
 *
 * On a landing page the breadcrumb equals the interface name, so the interface
 * description is shown instead; everywhere else the page name stands on its own.
 */
const interfaceSubtitle = computed(() => {
  if (!props.breadcrumb) return ''
  return props.breadcrumb === navInterfaceName() ? '' : props.breadcrumb
})

/** Recent worlds for the switcher; failures leave the list empty. */
const projects = ref([])
onMounted(async () => {
  if (props.mode !== 'project') return
  try {
    const list = await fetchProjects()
    const arr = Array.isArray(list) ? list : list?.records || list?.list || []
    projects.value = arr.filter((p) => p && p.deleted !== 1 && p.id !== props.projectId).slice(0, 10)
  } catch (_) {
    projects.value = []
  }
})

/** Switch world, or return to the gallery. */
function switchProject(id) {
  // Returning to the gallery closes the current world first; a plain push would
  // leave it mounted and it would keep showing as running.
  if (id === '__gallery__') {
    leaveToLibrary(router)
    return
  }
  if (!id || id === props.projectId) return
  emit('switch-project', id)
  router.push(`/world/${id}/sandbox`)
}
</script>

<style scoped>
.shell-topbar {
  height: var(--shell-topbar-h, 48px);
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: var(--space-3, 12px);
  padding: 0 var(--space-4, 16px);
  background: var(--bg-nav);
  color: var(--text-regular);
  border-bottom: 1px solid var(--border-l1);
  box-shadow: var(--shadow-lv1);
  z-index: var(--z-topbar, 50);
  /* Frameless window: the bar is the title bar, so the whole strip drags. */
  -webkit-app-region: drag;
  app-region: drag;
}

/* Clusters opt out of dragging as a whole; one missed control makes it unclickable. */
.tb-left,
.tb-right {
  -webkit-app-region: no-drag;
  app-region: no-drag;
}
.tb-search {
  -webkit-app-region: no-drag;
  app-region: no-drag;
}

.tb-left {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  min-width: 0;
}
.tb-right {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  margin-left: auto;
}
.tb-center {
  flex: 1;
  display: flex;
  justify-content: center;
  min-width: 0;
}

.tb-icon-btn {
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
}
.tb-icon-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
/* Open state: accent tint plus accent icon, the same feedback as the icon row. */
.tb-icon-btn.is-open {
  background: var(--accent-soft);
  color: var(--accent-text);
  border-color: var(--accent-border);
}

/* The bell sizes and colours its own trigger, so the strip only spaces the three controls. */
.tb-project {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 260px;
  padding: 5px 10px;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  color: var(--text-primary);
  font-size: var(--fs-subtitle);
  font-weight: 600;
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
}
.tb-project:hover {
  border-color: var(--accent-border);
  background: var(--bg-layer-1);
}
.tb-project-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tb-brand {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-left: 4px;
}
.tb-brand-name {
  font-weight: 700;
  color: var(--text-primary);
}
.tb-brand-sep {
  color: var(--border-l3);
}
.tb-brand-label {
  font-size: var(--fs-body);
  color: var(--text-secondary);
}

.tb-crumb {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  white-space: nowrap;
}
.tb-crumb-sep {
  color: var(--border-l3);
  margin: 0 4px;
}

/* Centre search: looks like an input but acts as a button, so there is no second
   input source competing with the palette. */
.tb-search {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  width: min(520px, 100%);
  padding: 6px 12px;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  color: var(--text-placeholder);
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
}
.tb-search:hover {
  border-color: var(--accent-border);
  background: var(--bg-layer-1);
  color: var(--text-secondary);
}
.tb-search-ph {
  flex: 1;
  text-align: left;
  font-size: var(--fs-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tb-kbd {
  font-family: var(--dsw-font-family-code);
  font-size: var(--fs-meta);
  padding: 1px 6px;
  border: 1px solid var(--border-l2);
  border-bottom-width: 2px;
  border-radius: var(--radius-xs);
  color: var(--text-tertiary);
}

.tb-dd-title {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
:deep(.el-dropdown-menu__item.is-current) {
  color: var(--accent-text);
  font-weight: 600;
}

/* Responsive: context left, actions right, the centre search yields first. */
@media (max-width: 1440px) {
  /* Narrow only, never hide the placeholder: it explains what can be searched. */
  .tb-search {
    width: min(300px, 100%);
  }
}
@media (max-width: 1024px) {
  .tb-center {
    flex: 0 0 auto;
  }
  .tb-search {
    width: 32px;
    height: 32px;
    justify-content: center;
    padding: 0;
    border-radius: var(--radius-sm);
    overflow: hidden;
  }
  .tb-search-ph {
    display: none;
  }
  .tb-kbd {
    display: none;
  }
  .tb-crumb {
    display: none;
  }
  .tb-project {
    max-width: 132px;
  }
}
/* Phone portrait (the --bp-phone tier): the strip has room for one context label plus a handful of
   controls at 390px. Background blur and the page action buttons are dropped rather than clipped:
   before this, .tb-right measured 353px inside a 390px viewport and the app menu sat half outside
   the screen. The dropped items are shortcuts, not capabilities. */
html[data-viewport='phone'] .shell-topbar {
  gap: var(--space-1, 4px);
  padding-top: var(--safe-top, 0px);
  padding-left: calc(var(--space-2, 8px) + var(--safe-left, 0px));
  padding-right: calc(var(--space-2, 8px) + var(--safe-right, 0px));
  height: calc(var(--shell-topbar-h, 48px) + var(--safe-top, 0px));
}
/* The context label takes the leftover width and ellipsises; it is the only flexible item left. */
html[data-viewport='phone'] .tb-left {
  flex: 1 1 auto;
  min-width: 0;
}
/* Every child of the left cluster must be allowed to shrink below its content width. The world
   switcher is wrapped in an el-dropdown whose automatic minimum size is the full world name, so
   without this the cluster overflowed into the right-hand icons and the two overlapped. */
html[data-viewport='phone'] .tb-left > * {
  min-width: 0;
}
html[data-viewport='phone'] .tb-right {
  flex: 0 0 auto;
  gap: var(--space-1, 4px);
}
html[data-viewport='phone'] .tb-project {
  max-width: 56vw;
  flex: 0 1 auto;
  min-width: 0;
}
html[data-viewport='phone'] .tb-brand {
  min-width: 0;
  overflow: hidden;
  padding-left: 0;
}
html[data-viewport='phone'] .tb-brand-name {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
html[data-viewport='phone'] .tb-brand-sep,
html[data-viewport='phone'] .tb-brand-label {
  display: none;
}
</style>
