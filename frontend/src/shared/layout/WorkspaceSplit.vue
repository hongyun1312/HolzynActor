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
    Side-by-side multi-pane workspace: two or three columns that resize, collapse, and remember both
    width and collapse state. Previously every page wrote its own `display:grid` with fixed columns,
    no resize, no collapse and no persistence; this component consolidates all four.
  -->
  <div class="wsplit" :class="{ 'is-resizing': dragging }" :data-workspace="storageKey">
    <template v-for="(pane, i) in visiblePanes" :key="pane.key">
      <!-- Drag handle between panes; dragging changes the width of the pane on the left -->
      <div
        v-if="i > 0"
        class="wsplit-handle"
        :class="{ 'is-disabled': !resizeAllowed(visiblePanes[i - 1]) }"
        :title="resizeAllowed(visiblePanes[i - 1]) ? t('shell.workspace.resizeHint') : ''"
        :data-handle="`${visiblePanes[i - 1].key}|${pane.key}`"
        @pointerdown="onResizeStart($event, visiblePanes[i - 1])"
        @dblclick="onResizeReset(visiblePanes[i - 1])"
      ></div>

      <!-- Collapsed state: a thin rail with a vertical title and an expand button, so it stays discoverable -->
      <div v-if="isCollapsed(pane)" class="wsplit-rail" :data-pane="pane.key" :data-collapsed="'true'">
        <button
          type="button"
          class="wsplit-rail-btn"
          :title="t('shell.workspace.expand', { title: pane.title })"
          :data-expand="pane.key"
          @click="toggleCollapse(pane, false)"
        >
          <el-icon><HIcon name="ic_public_arrow_right" /></el-icon>
        </button>
        <span class="wsplit-rail-title">{{ pane.title }}</span>
        <span v-if="pane.count != null" class="wsplit-rail-count">{{ pane.count }}</span>
      </div>

      <!-- Expanded state: the shared pane frame, so pages stop drawing their own header -->
      <section
        v-else
        class="wsplit-pane tech-card"
        :class="[`is-${pane.key}`, { 'is-flex': isFlex(pane) }]"
        :style="paneStyle(pane)"
        :data-pane="pane.key"
        :data-collapsed="'false'"
      >
        <header class="wsplit-head">
          <span class="wsplit-title" :title="pane.title">{{ pane.title }}</span>
          <span v-if="pane.count != null" class="wsplit-count">{{ pane.count }}</span>
          <span class="wsplit-spacer"></span>
          <slot :name="`actions-${pane.key}`" :pane="pane"></slot>
          <button
            v-if="pane.collapsible"
            type="button"
            class="wsplit-icon-btn"
            :title="t('shell.workspace.collapse', { title: pane.title })"
            :data-collapse="pane.key"
            @click="toggleCollapse(pane, true)"
          >
            <el-icon><HIcon name="ic_public_arrow_left" /></el-icon>
          </button>
          <button
            v-if="pane.closable"
            type="button"
            class="wsplit-icon-btn"
            :title="t('shell.workspace.close', { title: pane.title })"
            :data-close="pane.key"
            @click="$emit('close-pane', pane.key)"
          >
            <el-icon><HIcon name="ic_public_close" /></el-icon>
          </button>
        </header>
        <div class="wsplit-body" :class="pane.bodyClass">
          <!-- One isolated context per pane so side-by-side panes cannot pollute each other -->
          <WorkspacePane
            :pane-key="pane.key"
            :context="pane.context || null"
            :initial="pane.context ? {} : pane.initial || {}"
          >
            <slot :name="`pane-${pane.key}`" :pane="pane"></slot>
          </WorkspacePane>
        </div>
      </section>
    </template>
  </div>
</template>

<script setup>
/**
 * Side-by-side multi-pane workspace.
 *
 * Capabilities: two or three panes that can be added and removed at runtime, drag resizing on
 * PointerEvent like the shell sidebar, collapsing into a 34px rail that can be restored, persistence
 * of width and collapse state through the layout store, and a shared pane header with title, count,
 * actions, collapse and close so pages stop drawing their own.
 *
 * No splitpanes dependency: the shell sidebar already has a hand-written drag plus persistence
 * implementation in useShellLayout.startResize, and adding a library would leave two drag paradigms
 * with different events, clamping and persistence timing. This reuses the existing one.
 *
 * Usage: pane slots are named pane-<key> and action slots actions-<key>.
 * <WorkspaceSplit storage-key="wg.locations" :panes="panes" @close-pane="closePane">
 *   <template #pane-locations>…</template>
 *   <template #pane-detail>…</template>
 * </WorkspaceSplit>
 *
 * A pane descriptor is { key, title, count?, width?, min?, max?, resizable?, collapsible?,
 * closable?, flex?, bodyClass? }. Context isolation per pane is usePanelContext's job; this
 * component only handles geometry and the header.
 */
import { computed, ref } from 'vue'
import { useLayoutStore } from '@/shared/store/layout'
import { t } from '@/i18n'
import WorkspacePane from './WorkspacePane.vue'

const props = defineProps({
  /** Pane descriptors in render order; adding or removing one changes the split at runtime */
  panes: { type: Array, required: true },
  /** Workspace key, the namespace for width and collapse memory; page.cut is a good shape */
  storageKey: { type: String, required: true },
  /** Fallback pane width when nothing is remembered */
  defaultWidth: { type: Number, default: 260 },
  /** Minimum pane width */
  minWidth: { type: Number, default: 180 },
  /** Maximum pane width */
  maxWidth: { type: Number, default: 560 }
})
const emit = defineEmits(['close-pane', 'resize-start', 'resize-end'])

const layout = useLayoutStore()
const dragging = ref(false)

/** Visible panes; pages control how many sit side by side by adding or removing descriptors */
const visiblePanes = computed(() => props.panes.filter(Boolean))

/** Whether a pane can be dragged: the global drag switch, the pane's own flag, and not a flex pane */
function resizeAllowed(pane) {
  return layout.dragEnabled && pane && pane.resizable !== false && !isFlex(pane)
}

/** Whether the pane takes the remaining width, usually the detail column */
function isFlex(pane) {
  return !!pane.flex
}

/** Whether the pane is collapsed, from the remembered state */
function isCollapsed(pane) {
  if (!pane.collapsible) return false
  return layout.workspacePane(props.storageKey, pane.key).collapsed
}

/** Inline style: a fixed pane gets a width, a flex pane sizes itself */
function paneStyle(pane) {
  if (isFlex(pane)) return {}
  const w = pane.width ?? layout.workspacePane(props.storageKey, pane.key).width ?? props.defaultWidth
  return { width: `${w}px` }
}

/** Collapse or expand a pane and record it */
function toggleCollapse(pane, collapsed) {
  layout.toggleWorkspaceCollapse(props.storageKey, pane.key, collapsed)
}

/** Effective width in px */
function widthOf(pane) {
  return pane.width ?? layout.workspacePane(props.storageKey, pane.key).width ?? props.defaultWidth
}

/**
 * Start dragging the fixed-width pane on the left.
 */
function onResizeStart(ev, pane) {
  if (!resizeAllowed(pane)) return
  emit('resize-start', pane.key)
  dragging.value = true
  const startX = ev.clientX
  const startW = widthOf(pane)
  const min = pane.min ?? props.minWidth
  const max = pane.max ?? props.maxWidth
  try {
    ev.currentTarget?.setPointerCapture?.(ev.pointerId)
  } catch (_) {
    /* Ignored where pointer capture is unsupported */
  }
  const onMove = (e) => {
    const next = Math.min(max, Math.max(min, Math.round(startW + (e.clientX - startX))))
    layout.setWorkspaceWidth(props.storageKey, pane.key, next)
  }
  const onUp = () => {
    dragging.value = false
    window.removeEventListener('pointermove', onMove)
    window.removeEventListener('pointerup', onUp)
    window.removeEventListener('pointercancel', onUp)
    document.body.classList.remove('is-resizing')
    emit('resize-end', pane.key)
  }
  document.body.classList.add('is-resizing')
  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  window.addEventListener('pointercancel', onUp)
}

/** Double-clicking the handle restores the pane's default width */
function onResizeReset(pane) {
  if (!resizeAllowed(pane)) return
  layout.resetWorkspaceWidth(props.storageKey, pane.key)
}
</script>

<style scoped>
.wsplit {
  display: flex;
  align-items: stretch;
  gap: 0;
  min-height: 0;
  min-width: 0;
}
.wsplit-pane {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  padding: 0;
  overflow: hidden;
}
.wsplit-pane.is-flex {
  flex: 1 1 0;
}
.wsplit-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 10px 8px 12px;
  border-bottom: 1px solid var(--border-l1);
  flex: none;
}
.wsplit-title {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wsplit-count {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}
.wsplit-spacer {
  flex: 1;
}
.wsplit-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: var(--radius-xs);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  font-size: var(--fs-body-sm);
}
.wsplit-icon-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.wsplit-body {
  flex: 1;
  min-height: 0;
  min-width: 0;
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  overflow: auto;
}
/* Drag handle: 1px line visually, 9px hit area so it is easy to grab */
.wsplit-handle {
  flex: none;
  width: 9px;
  margin: 0 -4px;
  cursor: col-resize;
  background: transparent;
  position: relative;
  z-index: 2;
}
.wsplit-handle::after {
  content: '';
  position: absolute;
  left: 4px;
  top: 4px;
  bottom: 4px;
  width: 1px;
  background: var(--border-l1);
  transition: background var(--duration-hover) var(--ease-standard);
}
.wsplit-handle:hover::after,
.is-resizing .wsplit-handle::after {
  background: var(--color-primary, var(--el-color-primary));
  width: 2px;
}
.wsplit-handle.is-disabled {
  cursor: default;
}
/* Collapsed rail: vertical title plus expand button, so a collapsed pane stays discoverable */
.wsplit-rail {
  flex: none;
  width: 34px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 8px 0;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  color: var(--text-secondary);
}
.wsplit-rail-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: var(--radius-xs);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
}
.wsplit-rail-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.wsplit-rail-title {
  writing-mode: vertical-rl;
  font-size: var(--fs-meta);
  letter-spacing: 1px;
  color: var(--text-regular);
  white-space: nowrap;
}
.wsplit-rail-count {
  font-size: var(--fs-body-sm);
  font-variant-numeric: tabular-nums;
}
</style>
