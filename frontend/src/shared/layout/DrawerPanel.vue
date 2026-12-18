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
    Drawer shell, the tavern three-part drawer with its toggle in the topbar and its body here.
    Two forms: overlay (default) floats above the content and closes on outside click or Escape;
    pinned becomes a flex child of shell-body that insets the content and is never auto-closed.
    Pinning is this project's deliberate addition, because comparing a dialogue with a character
    sheet side by side needs both on screen at once.
  -->
  <section
    v-if="visible"
    class="drawer-panel"
    :class="[`side-${side}`, { 'is-pinned': pinned, 'is-overlay': !pinned }]"
    :style="panelStyle"
  >
    <header class="dp-head">
      <el-icon class="dp-head-icon" :size="16"><HIcon :name="icon" /></el-icon>
      <span class="dp-title">{{ title }}</span>
      <span v-if="hint" class="dp-hint">{{ hint }}</span>
      <button
        v-if="pinEnabled"
        class="dp-btn"
        :class="{ active: pinned }"
        :title="pinned ? t('shell.drawer.unpin') : t('shell.drawer.pin')"
        @click="store.toggleDrawerPin(id)"
      >
        <el-icon :size="15"><HIcon name="Key" /></el-icon>
      </button>
      <button class="dp-btn" :title="t('shell.drawer.close')" @click="store.closeDrawer(id)">
        <el-icon :size="15"><HIcon name="Close" /></el-icon>
      </button>
    </header>
    <div class="dp-body">
      <slot></slot>
    </div>
  </section>
</template>

<script setup>
/**
 * Drawer shell.
 *
 * Owns the shared header (icon, title, hint, pin, close) and the scrolling body. Visibility and pin
 * state come from the layout store, so the topbar icons, the palette, the context menu and page
 * buttons all open the same drawer through layout.openDrawer(id).
 *
 * Pinning: an unpinned drawer excludes the other unpinned ones and closes on outside click or
 * Escape; a pinned one ignores both and AppShell lays it out as a flex child, so it insets the
 * content instead of covering it.
 */
import { computed } from 'vue'
import { useLayoutStore } from '@/shared/store/layout'
import { t } from '@/i18n'

const props = defineProps({
  /** Drawer id, matching navModel.TOPBAR_MORE_ITEMS.key for drawer rows */
  id: { type: String, required: true },
  /** Header title */
  title: { type: String, default: '' },
  /** Header icon, an HIcon name */
  icon: { type: String, default: 'ic_public_file' },
  /** Subtitle or hint shown next to the title */
  hint: { type: String, default: '' },
  /** Docking side: left, right or center, where center drops down from the top edge */
  side: { type: String, default: 'right' },
  /** Width in px */
  width: { type: Number, default: 360 },
  /** Whether pinning is offered */
  pinEnabled: { type: Boolean, default: true }
})

const store = useLayoutStore()

/** Visible when opened without pinning, or pinned and therefore always on screen */
const visible = computed(() => store.isDrawerVisible(props.id))
/** Whether the drawer is currently pinned */
const pinned = computed(() => !!store.pinnedOpen[props.id])

/** Panel width: a centered drop-down is capped at 60% of the viewport so narrow screens do not overflow */
const panelStyle = computed(() => {
  if (props.side === 'center') {
    return { width: `min(${props.width}px, 60vw)` }
  }
  return { width: `${props.width}px` }
})
</script>

<style scoped>
.drawer-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  /* Glass overlay: an opaque base plus backdrop blur. Since the cloud train backdrop went site-wide,
     --bg-layer-1 is a translucent glass value without a filter, so the moving background would show
     through and hurt readability. The body.holzyn-glass overlay tokens are about 86% opaque plus blur. */
  background: var(--glass-overlay-bg, rgba(255, 255, 255, 0.92));
  -webkit-backdrop-filter: blur(22px) saturate(1.4);
  backdrop-filter: blur(22px) saturate(1.4);
  border: 1px solid var(--glass-overlay-border, var(--border-l1));
  overflow: hidden;
}

/* Overlay form: absolutely positioned above the content, so it covers rather than insets */
.drawer-panel.is-overlay {
  position: absolute;
  z-index: var(--z-drawer, 40);
  box-shadow: var(--shadow-lv3);
}
.drawer-panel.is-overlay.side-left {
  left: 0;
  top: 0;
  bottom: 0;
  border-radius: 0 var(--radius-lg) var(--radius-lg) 0;
}
.drawer-panel.is-overlay.side-right {
  right: 0;
  top: 0;
  bottom: 0;
  border-radius: var(--radius-lg) 0 0 var(--radius-lg);
}
/* Centered drop-down: starts below the topbar, centred, scrolls inside and stops at the bottom edge */
.drawer-panel.is-overlay.side-center {
  top: 0;
  left: 50%;
  transform: translateX(-50%);
  max-height: 100%;
  border-radius: 0 0 var(--radius-lg) var(--radius-lg);
}

/* Pinned form: same geometry, flush to the edge at full height, but AppShell insets the content,
   so this insets instead of covering. A solid edge border replaces the floating shadow to read as
   part of the layout. A left pinned panel must clear the domain sidebar, whose measured width
   AppShell injects as --shell-sidebar-w; starting from left:0 would shove the navigation sideways
   the moment the user pins a panel. */
.drawer-panel.is-pinned {
  position: absolute;
  top: 0;
  bottom: 0;
  z-index: 2;
  box-shadow: none;
}
.drawer-panel.is-pinned.side-left {
  left: calc(var(--shell-sidebar-w, 0px) + var(--shell-side-margin, 12px));
  border-right: 1px solid var(--border-l2);
}
.drawer-panel.is-pinned.side-right {
  right: var(--shell-side-margin, 12px);
  border-left: 1px solid var(--border-l2);
}

/* Header */
.dp-head {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  height: 42px;
  flex-shrink: 0;
  padding: 0 var(--space-3, 12px);
  border-bottom: 1px solid var(--border-l1);
  background: var(--bg-layer-2);
}
.dp-head-icon {
  color: var(--accent-text);
}
.dp-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
  white-space: nowrap;
}
.dp-hint {
  flex: 1;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dp-btn {
  margin-left: auto;
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  border: none;
  border-radius: var(--radius-sm);
  color: var(--text-secondary);
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
}
.dp-btn + .dp-btn {
  margin-left: 0;
}
.dp-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
/* Pinned: the pin button lights up */
.dp-btn.active {
  color: var(--accent-text);
  background: var(--accent-soft);
}

/* Body: its own scroll container */
.dp-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: var(--density-card-pad, 16px);
}
.dp-body::-webkit-scrollbar {
  width: 6px;
}
.dp-body::-webkit-scrollbar-thumb {
  background: rgba(120, 140, 180, 0.2);
  border-radius: var(--radius-xs);
}
</style>
