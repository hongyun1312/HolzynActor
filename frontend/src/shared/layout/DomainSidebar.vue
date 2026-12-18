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
    Project sidebar: connects the navigation model to the SideNav presentation
    layer and to the router.
    Navigation data comes from the shared model, so the topbar panel drawer and the
    command palette never keep a second copy. Width is driven by --shell-side-w,
    which the drag handle writes and the layout store remembers.
  -->
  <aside class="domain-sidebar" :class="{ 'is-icon-only': isIconOnly }">
    <!-- The collapse control lives on the sidebar itself instead of the topbar. -->
    <div class="side-headbar" :class="{ 'is-icon-only': isIconOnly }">
      <span v-if="!isIconOnly" class="side-headbar-title">{{ t('shell.sidebar.title') }}</span>
      <button
        type="button"
        class="side-collapse-btn"
        :title="isIconOnly ? t('shell.sidebar.expand') : t('shell.sidebar.collapse')"
        @click="toggleSidebar"
      >
        <el-icon :size="16"><HIcon :name="isIconOnly ? 'Expand' : 'Fold'" /></el-icon>
      </button>
    </div>

    <SideNav
      :pinned="pinnedItems"
      :sections="sections"
      :active-key="activeKey"
      :collapsed="isIconOnly"
      @navigate="navigate"
      @context="onNavContext"
    >
      <template #foot>
        <!-- Setup card appears only while the world is still being built. Once it
             can run on its own, the stage and character count here would disagree
             with the real numbers on the page. -->
        <div v-if="showSetupCard" class="side-status">
          <el-tag size="small" :type="statusType(project?.status)" effect="plain">
            {{ statusText(project?.status) }}
          </el-tag>
          <span v-if="project?.characterCount > 0" class="status-count">
            {{ t('shell.sidebar.characters', { count: project.characterCount }) }}
          </span>
        </div>
      </template>
    </SideNav>

    <!-- Width drag handle, hidden when dragging is disabled; double-click resets. -->
    <div
      v-if="!isIconOnly && layout.dragEnabled"
      class="side-resize"
      :title="t('shell.sidebar.resize')"
      @pointerdown="onResizeStart"
      @dblclick="onResizeReset"
    ></div>
  </aside>
</template>

<script setup>
/**
 * Project-space sidebar.
 *
 * Builds the four navigation groups from navModel, resolves labels through the
 * message catalog, routes on click, and owns the width drag handle. Highlighting
 * goes through findItemByPath, so an older route still resolves and highlights the
 * entry that absorbed it.
 */
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import SideNav from './SideNav.vue'
import { useShellLayout } from './useShellLayout'
import { openContextMenu } from './useContextMenu'
import { sectionsOfInterface, itemPath, findItemByPath } from './navModel'
import { navDomainName, navItemDesc, navItemName } from './navLabels'
import { useModeStore } from '@/shared/store/mode'
import { ensureWorldMode, worldModeOf } from '@/shared/store/worldMode'
import { fetchWorldInitStatus } from '@/shared/api/worldInit'

const props = defineProps({
  /** Project id, used to assemble absolute paths. */
  projectId: { type: Number, required: true },
  /** Project detail, the data source for the setup card. */
  project: { type: Object, default: null },
  /** Interface key, kept for callers that still pass it. */
  interfaceKey: { type: String, default: 'fusheng' },
  /** Icon-only form, decided by the shell. */
  isIconOnly: { type: Boolean, default: false }
})

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const { startResize, resetWidth, toggleSidebar, layout } = useShellLayout()

/** Mode cache shared with the topbar switcher; the capability matrix comes from the backend. */
const modeStore = useModeStore()

/**
 * Capability trimming: entries declaring a capability are filtered by mode, the
 * rest always show. An unknown capability is allowed through, otherwise one failed
 * request would make every entry unclickable.
 */
function visible(item) {
  return !item.capability || modeStore.isAllowed(props.projectId, item.capability)
}

/** The project space has no pinned layer; the world map is the first world entry. */
const pinnedItems = computed(() => [])

/**
 * Sidebar sections with labels resolved for the active locale.
 *
 * Daily worlds drop the macro and faction entries here, and the map is relabelled
 * "Today" while keeping the same route.
 */
const sections = computed(() =>
  sectionsOfInterface(worldModeOf(props.projectId))
    .map((s) => ({
      ...s,
      name: navDomainName(s),
      items: s.items.filter(visible).map((item) => ({
        ...item,
        name: navItemName(item),
        desc: navItemDesc(item)
      }))
    }))
    .filter((s) => s.items.length > 0)
)

/** Active entry key, resolved from the route including aliases and child paths. */
const activeKey = computed(() => {
  const hit = findItemByPath(route.path, props.projectId, worldModeOf(props.projectId))
  return hit?.key || ''
})

/** Whether the world is still being built; a failed lookup counts as unfinished. */
const setupIncomplete = ref(true)

/** The setup card shows only during construction, never on a running world. */
const showSetupCard = computed(() => setupIncomplete.value)

/** Initialization state of this project; failures keep the previous verdict. */
async function loadInitState() {
  try {
    const st = await fetchWorldInitStatus(props.projectId)
    setupIncomplete.value = !(st && st.complete)
  } catch (_) {
    setupIncomplete.value = true
  }
}

onMounted(() => {
  loadInitState()
  ensureWorldMode(props.projectId)
})
watch(
  () => props.projectId,
  (id) => {
    loadInitState()
    ensureWorldMode(id)
  }
)

/** Navigate to an entry; a narrow-screen overlay sidebar closes on the way out. */
function navigate(item) {
  const target = itemPath(props.projectId, item.path)
  if (!target || target === '#') return
  if (route.path !== target) router.push(target)
  layout.setOverlaySidebar(false)
}

/**
 * Right-click menu on a navigation entry.
 *
 * Only actions a left click cannot do are listed: open in a new tab, copy the
 * direct link, replay the tour. Anything already reachable in one click stays out,
 * otherwise the menu becomes a second navigation.
 */
function onNavContext(ev, item) {
  const target = itemPath(props.projectId, item.path)
  const abs = target ? new URL(target, window.location.origin).href : ''
  openContextMenu(ev, {
    title: item.name,
    context: item,
    items: [
      {
        key: 'open-new-tab',
        label: t('shell.context.openNewTab'),
        icon: 'ic_public_arrow_right',
        hint: 'Ctrl+Click',
        disabled: !abs,
        run: () => window.open(abs, '_blank', 'noopener')
      },
      {
        key: 'copy-link',
        label: t('shell.context.copyLink'),
        icon: 'ic_public_copy',
        disabled: !abs,
        run: () => copyLink(abs)
      },
      {
        key: 'replay-tour',
        label: t('shell.context.replayTour'),
        icon: 'ic_public_highlight',
        run: () => layout.startTour()
      }
    ]
  })
}

/**
 * Copy text to the clipboard.
 *
 * A blocked clipboard produces a visible hint instead of an exception, so the
 * degraded path never blocks the user.
 */
async function copyLink(text) {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(t('shell.sidebar.copyLink'))
    return true
  } catch (_) {
    ElMessage.warning(t('shell.sidebar.copyFailed'))
    return false
  }
}

function onResizeStart(ev) {
  startResize(ev)
}
function onResizeReset() {
  resetWidth()
}

/** Project status label: 0 draft, 1 character cards generated, 2 running. */
const STATUS_KEY = { 0: 'draft', 1: 'generated', 2: 'running' }
function statusText(s) {
  return t(`shell.projectStatus.${STATUS_KEY[s] || 'draft'}`)
}
function statusType(s) {
  return s === 1 ? 'success' : s === 2 ? 'primary' : 'info'
}
</script>

<style scoped>
/* Floating island sidebar: rounded card, equal padding on all four sides, soft
   shadow, width driven by --shell-side-w so dragging can remember it. */
.domain-sidebar {
  width: var(--shell-side-w, 232px);
  flex-shrink: 0;
  margin: var(--shell-side-margin, 12px);
  background: var(--bg-nav);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lv1);
  display: flex;
  flex-direction: column;
  min-height: 0;
  position: relative;
  transition: width var(--duration-control) var(--ease-standard);
}
/* Suppress the width transition while dragging, otherwise the handle lags. */
:global(body.is-resizing) .domain-sidebar {
  transition: none;
}

/* Header: a small section label plus the collapse button; icon-only form keeps
   just the centred button. Padding equals inset plus row padding so the label and
   the caret line up with the row content on both edges. */
.side-headbar {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: var(--side-head-h, 44px);
  padding: 0 calc(var(--side-inset, 8px) + var(--side-pad-x, 10px));
}
.side-headbar.is-icon-only {
  justify-content: center;
  padding: 0;
}
.side-headbar-title {
  /* Same size as a group header: both are region labels, scaled by density. */
  font-size: var(--fs-body-sm);
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--text-tertiary);
  user-select: none;
}
/* 32x32 hit area: above the WCAG 2.5.8 minimum and easier to click. */
.side-collapse-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border: none;
  border-radius: var(--side-radius);
  background: transparent;
  color: var(--text-tertiary);
  cursor: pointer;
  transition:
    background var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard);
}
.side-collapse-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.side-collapse-btn:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring-inset);
}

/* Resize handle: an 8px strip on the right edge, widened from 6px because the
   old target required precise aiming. */
.side-resize {
  position: absolute;
  top: 0;
  right: -4px;
  bottom: 0;
  width: 8px;
  cursor: col-resize;
  z-index: 2;
}
.side-resize:hover {
  background: var(--accent-soft);
}

/* Setup card: horizontal padding comes from SideNav's .side-foot so the tag aligns
   with navigation icons; adding another layer here would misalign it. */
.side-status {
  display: flex;
  align-items: center;
  gap: var(--side-gap, 10px);
  flex-wrap: wrap;
}
.side-status :deep(.el-tag) {
  border-radius: var(--radius-xs);
}
.status-count {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
</style>
