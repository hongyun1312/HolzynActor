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
    Self-drawn title bar controls for a frameless window: minimize, maximize toggle and close.
    Rendered only inside the Electron shell, when window.holzynDesktop.window exists; in a plain
    browser it produces no DOM at all, so there are no dead buttons that do nothing when clicked.
    Placement follows the Windows convention: right end of the topbar, flush with the window edge,
    and the close button turns red on hover.
  -->
  <div v-if="available" class="win-controls" :class="{ 'is-standalone': standalone }">
    <button
      class="win-btn"
      type="button"
      :title="t('shell.window.minimize')"
      :aria-label="t('shell.window.minimizeLabel')"
      @click="onMinimize"
    >
      <svg class="win-glyph" viewBox="0 0 10 10" aria-hidden="true">
        <path d="M2 5h6" />
      </svg>
    </button>
    <button
      class="win-btn"
      type="button"
      :title="maximized ? t('shell.window.restore') : t('shell.window.maximize')"
      :aria-label="maximized ? t('shell.window.restoreLabel') : t('shell.window.maximizeLabel')"
      @click="onToggleMaximize"
    >
      <!-- Two offset squares when restored and one square when maximized, matching the Windows look -->
      <svg v-if="maximized" class="win-glyph" viewBox="0 0 10 10" aria-hidden="true">
        <path d="M2.5 2.5h5v5h-5z" />
        <path d="M1 3.5v5.5h5.5" />
      </svg>
      <svg v-else class="win-glyph" viewBox="0 0 10 10" aria-hidden="true">
        <path d="M2 2h6v6H2z" />
      </svg>
    </button>
    <button
      class="win-btn is-close"
      type="button"
      :title="t('shell.window.close')"
      :aria-label="t('shell.window.closeLabel')"
      @click="onClose"
    >
      <svg class="win-glyph" viewBox="0 0 10 10" aria-hidden="true">
        <path d="M2.2 2.2l5.6 5.6M7.8 2.2L2.2 7.8" />
      </svg>
    </button>
  </div>
</template>

<script setup>
/**
 * Frameless window controls.
 *
 * Drawn here rather than using Electron's titleBarOverlay, the native Windows triplet, for two
 * reasons. The native overlay reserves a fixed-height system region in the top right that clashes
 * with the glass topbar's rounded corners, blur and hover tokens, and switching themes would need
 * another trip through the main process to update it. These three buttons reuse the topbar tokens
 * and hover rules, follow the theme automatically, and scale with --shell-topbar-h, so they fill the
 * full 52px bar and keep the immersive frameless look.
 *
 * Dragging is not handled here: the whole .shell-topbar is -webkit-app-region: drag and the button
 * subtree is marked no-drag in ShellTopbar.vue.
 */
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { t } from '@/i18n'

const props = defineProps({
  /**
   * Standalone mode: not inside the AppShell topbar but floating in the top right of a shell-less
   * page such as the /onboarding wizard. It drops the negative margin that eats the topbar's right
   * padding and sets its own height to match the bar.
   */
  standalone: { type: Boolean, default: false }
})
void props // Declared for the template, which reads standalone directly

/** Desktop window bridge; undefined in a browser, in which case nothing renders */
const api = typeof window !== 'undefined' && window.holzynDesktop ? window.holzynDesktop.window : null
const available = !!api
/** Whether the window is maximized, which picks the icon and the tooltip */
const maximized = ref(false)

let unsubscribe = null

onMounted(async () => {
  if (!api) return
  try {
    maximized.value = await api.isMaximized()
  } catch (_) {
    /* Without the bridge the default state stands and the buttons still work */
  }
  if (typeof api.onMaximizedChange === 'function') {
    unsubscribe = api.onMaximizedChange((value) => {
      maximized.value = value
    })
  }
})

onBeforeUnmount(() => {
  if (typeof unsubscribe === 'function') unsubscribe()
  unsubscribe = null
})

function onMinimize() {
  api?.minimize?.()
}
function onClose() {
  api?.close?.()
}

/** Maximize or restore, trusting the state returned by the main process so double-click and system restore cannot desync the icon */
async function onToggleMaximize() {
  if (!api) return
  try {
    const next = await api.toggleMaximize()
    if (typeof next === 'boolean') maximized.value = next
  } catch (_) {
    /* Ignored: invoke fails while the window is closing */
  }
}
</script>

<style scoped>
/* Flush right at full height: the topbar pads 16px on both sides, so a negative margin eats the right
   padding and the controls run to the window edge */
.win-controls {
  display: flex;
  align-items: stretch;
  align-self: stretch;
  margin-left: 4px;
  margin-right: calc(var(--space-4, 16px) * -1);
  flex-shrink: 0;
  /* Frameless window: the controls must be no-drag or a click would start a window drag */
  -webkit-app-region: no-drag;
  app-region: no-drag;
}

/* Standalone mode for shell-less pages such as /onboarding: no topbar padding to cancel, own height */
.win-controls.is-standalone {
  margin-left: 0;
  margin-right: 0;
  height: var(--shell-topbar-h, 52px);
  align-self: auto;
}

.win-btn {
  width: 44px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    background-color var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard);
  -webkit-app-region: no-drag;
  app-region: no-drag;
}

.win-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.win-btn:active {
  background: var(--bg-active);
}
/* Close button: the Windows red hover, a fixed color that ignores the theme so it always reads as the destructive action */
.win-btn.is-close:hover {
  background: #c42b1c;
  color: #fff;
}
.win-btn.is-close:active {
  background: #b02315;
  color: #fff;
}
.win-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: -2px;
}

.win-glyph {
  width: 10px;
  height: 10px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.1;
  stroke-linecap: square;
}
</style>
