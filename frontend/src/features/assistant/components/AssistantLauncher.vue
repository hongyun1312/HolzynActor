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
  <!-- Floating launcher button; draggable, with a breathing glow while the world runs -->
  <transition name="assistant-float-toggle">
    <button
      v-if="visible"
      class="assistant-float"
      :class="{ 'is-running': worldRunning }"
      :style="floatStyle"
      data-testid="assistant-float"
      data-tour="assistant-float"
      :title="t('assistant.launcher.title')"
      @mousedown="startFloatDrag"
      @click="onFloatClick"
    >
      <span class="assistant-float-glow"></span>
      <svg viewBox="0 0 24 24" width="20" height="20" fill="currentColor" aria-hidden="true">
        <path d="M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2z" />
      </svg>
    </button>
  </transition>
</template>

<script setup>
/**
 * Floating assistant launcher. Owns only its in-memory drag position and emits open on a
 * click; the parent controls the panel.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Whether the launcher is visible. */
  visible: { type: Boolean, default: false },
  /** Whether the world is running. */
  worldRunning: { type: Boolean, default: false }
})
const emit = defineEmits(['open'])

/** In-memory drag position. */
const floatPos = ref({ x: null, y: null })
const floatStyle = computed(() =>
  floatPos.value.x != null ? { left: `${floatPos.value.x}px`, top: `${floatPos.value.y}px` } : {}
)
let floatDragging = false
let floatMoved = false

function startFloatDrag(ev) {
  if (ev.button !== 0) return
  floatDragging = true
  floatMoved = false
  const startX = ev.clientX
  const startY = ev.clientY
  const rect = ev.currentTarget.getBoundingClientRect()
  const dx = ev.clientX - rect.left
  const dy = ev.clientY - rect.top
  const move = (e) => {
    if (!floatDragging) return
    // Only movement beyond the threshold counts as dragging.
    if (Math.abs(e.clientX - startX) > 4 || Math.abs(e.clientY - startY) > 4) {
      floatMoved = true
      floatPos.value = {
        x: Math.max(8, Math.min(window.innerWidth - rect.width - 8, e.clientX - dx)),
        y: Math.max(8, Math.min(window.innerHeight - rect.height - 8, e.clientY - dy))
      }
    }
  }
  const up = () => {
    floatDragging = false
    window.removeEventListener('mousemove', move)
    window.removeEventListener('mouseup', up)
  }
  window.addEventListener('mousemove', move)
  window.addEventListener('mouseup', up)
}

function onFloatClick() {
  // click fires after mouseup, so floatMoved distinguishes a drag from a click.
  if (!floatMoved) emit('open')
}
</script>

<style scoped>
/* Launcher button */
.assistant-float {
  position: absolute;
  right: 22px;
  bottom: 22px;
  width: 48px;
  height: 48px;
  border-radius: var(--radius-circle);
  border: none;
  cursor: pointer;
  color: #fff;
  background: linear-gradient(
    135deg,
    var(--color-primary, #4f6ef7),
    color-mix(in srgb, var(--color-primary, #4f6ef7) 70%, #7c5cff)
  );
  box-shadow: 0 6px 20px rgba(79, 110, 247, 0.35);
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform var(--duration-hover) var(--ease-standard);
  /* The parent root ignores pointer events, so restore them here. */
  pointer-events: auto;
}
.assistant-float:hover {
  transform: scale(1.06);
}
.assistant-float-glow {
  position: absolute;
  inset: -6px;
  border-radius: var(--radius-circle);
  border: 2px solid color-mix(in srgb, var(--color-primary, #4f6ef7) 45%, transparent);
  opacity: 0.5;
  animation: assistant-breathe var(--anim-drift) var(--ease-standard) infinite;
}
.assistant-float.is-running .assistant-float-glow {
  opacity: 0.9;
  border-color: color-mix(in srgb, var(--color-success, #34c77b) 70%, transparent);
  animation-duration: var(--anim-breathe);
}
@keyframes assistant-breathe {
  0%,
  100% {
    transform: scale(0.92);
    opacity: 0.35;
  }
  50% {
    transform: scale(1.12);
    opacity: 0.9;
  }
}

/* Open and close transition */
.assistant-float-toggle-enter-active,
.assistant-float-toggle-leave-active {
  transition:
    transform var(--duration-panel) var(--ease-standard),
    opacity var(--duration-panel) var(--ease-standard);
}
.assistant-float-toggle-enter-from,
.assistant-float-toggle-leave-to {
  transform: scale(0.5);
  opacity: 0;
}
</style>
