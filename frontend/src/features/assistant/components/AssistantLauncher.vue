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
  <!-- 默认态：右下角浮窗按钮（可拖拽 + 呼吸光效随世界运行亮灭；开/关带缩放淡入动画，避免生硬消失） -->
  <transition name="assistant-float-toggle">
    <button
      v-if="visible"
      class="assistant-float"
      :class="{ 'is-running': worldRunning }"
      :style="floatStyle"
      data-testid="assistant-float"
      data-tour="assistant-float"
      title="项目级 AI 助手（Ctrl+Shift+A）"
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
 * 助手浮窗按钮（从 AssistantWidget.vue 纯提取）。
 *
 * <p>只负责按钮外观与拖拽：拖拽位置是本组件内部会话态（仅内存，与拆分前一致——组件常驻，
 * 开/关面板不会重置位置）。点击（非拖拽）时上抛 open，由父级决定展开；组件内不碰 store、
 * 不发请求、不建 SSE。</p>
 */
import { computed, ref } from 'vue'

defineProps({
  /** 浮窗是否可见（父级：侧边栏未展开） */
  visible: { type: Boolean, default: false },
  /** 世界运行中（呼吸光效亮） */
  worldRunning: { type: Boolean, default: false }
})
const emit = defineEmits(['open'])

/** 浮窗拖拽位置（会话态，仅内存） */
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
    // 位移超过阈值才算「拖拽」：拖动期间不移动按钮，纯点击不触发拖动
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
  // 注意：浏览器在 mouseup 之后才触发 click，此时 floatDragging 已被置回 false，
  // 因此必须用 floatMoved 判定是否真的拖拽过——否则拖拽结束总会误打开侧边栏
  if (!floatMoved) emit('open')
}
</script>

<style scoped>
/* ===== 浮窗按钮 ===== */
.assistant-float {
  position: absolute;
  right: 22px;
  bottom: 22px;
  width: 48px;
  height: 48px;
  border-radius: 50%;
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
  transition: transform 0.15s ease;
  /* 父级 .assistant-root 为 pointer-events:none（仅 .assistant-root > * 可点）；
     本组件根节点是 <transition>，故在此显式声明，生效结果与拆分前一致 */
  pointer-events: auto;
}
.assistant-float:hover {
  transform: scale(1.06);
}
.assistant-float-glow {
  position: absolute;
  inset: -6px;
  border-radius: 50%;
  border: 2px solid color-mix(in srgb, var(--color-primary, #4f6ef7) 45%, transparent);
  opacity: 0.5;
  animation: assistant-breathe 3.2s ease-in-out infinite;
}
.assistant-float.is-running .assistant-float-glow {
  opacity: 0.9;
  border-color: color-mix(in srgb, var(--color-success, #34c77b) 70%, transparent);
  animation-duration: 1.8s;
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

/* ===== 浮窗开/关动画（缩放 + 淡入淡出，避免生硬消失） ===== */
.assistant-float-toggle-enter-active,
.assistant-float-toggle-leave-active {
  transition:
    transform 0.22s ease,
    opacity 0.22s ease;
}
.assistant-float-toggle-enter-from,
.assistant-float-toggle-leave-to {
  transform: scale(0.5);
  opacity: 0;
}
</style>
