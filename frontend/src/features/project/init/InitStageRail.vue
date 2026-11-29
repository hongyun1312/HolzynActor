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
  <ol class="stage-rail" :aria-label="label">
    <li
      v-for="(stage, i) in stages"
      :key="stage.key"
      class="rail-item"
      :class="[`is-${stateOf(stage.key)}`, { 'is-active': stage.key === activeKey }]"
      :style="{ '--i': i }"
    >
      <button
        type="button"
        class="rail-btn"
        :aria-current="stage.key === activeKey ? 'step' : undefined"
        @click="emit('select', stage.key)"
      >
        <span class="rail-dot" aria-hidden="true">
          <HIcon v-if="stateOf(stage.key) === 'done'" name="Check" />
          <span v-else class="rail-idx">{{ i + 1 }}</span>
          <span v-if="stateOf(stage.key) === 'running'" class="rail-pulse" />
        </span>
        <span class="rail-text">
          <span class="rail-name">{{ stage.name }}</span>
          <span class="rail-sub">{{ stage.subtitle }}</span>
        </span>
        <span class="rail-meta">
          <span class="rail-count">{{ countOf(stage.key) }}</span>
        </span>
      </button>
      <span v-if="i < stages.length - 1" class="rail-link" aria-hidden="true" />
    </li>
  </ol>
</template>

<script setup>
/**
 * 初始化阶段轴（表现层组件）。
 *
 * <p>只画「5 段的先后关系 + 每段现在处于什么状态」，不持有任何业务流程：
 * 状态由 {@link useWorldInitRun} 计算后以 `states` 传入，点击只 emit 事件。
 * 这样新建世界页与初始化页共用同一份视觉，不会各自长出一套步骤条。</p>
 *
 * <p>动效：整列按 `--i` 做 40ms 错峰的淡入上浮，运行中的段有呼吸圆点；
 * `prefers-reduced-motion` 下全部退化为无动画（规范要求）。</p>
 */
const props = defineProps({
  /** 阶段定义（来自 init/stages.js 的 INIT_STAGES） */
  stages: { type: Array, required: true },
  /** 每段状态：[{ key, state, doneCount, total }] */
  states: { type: Array, default: () => [] },
  /** 当前选中/跟随的阶段 key */
  activeKey: { type: String, default: '' },
  /** 无障碍名称 */
  label: { type: String, default: '初始化阶段' }
})

const emit = defineEmits(['select'])

/** 某段的状态（缺省视为未开始） */
function stateOf(key) {
  return props.states.find((s) => s.key === key)?.state || 'pending'
}

/** 某段完成度文案「2/2 步」 */
function countOf(key) {
  const hit = props.states.find((s) => s.key === key)
  return hit ? `${hit.doneCount}/${hit.total}` : ''
}
</script>

<style scoped>
.stage-rail {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0;
  min-width: 0;
  max-width: 100%;
}

.rail-item {
  position: relative;
  display: flex;
  flex-direction: column;
  /* 错峰淡入：每一段比上一段晚 40ms，整列像被"依次点亮" */
  animation: rail-in 0.34s cubic-bezier(0.22, 0.8, 0.3, 1) backwards;
  animation-delay: calc(var(--i, 0) * 40ms);
}

.rail-btn {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 9px 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-md, 12px);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition:
    background 0.18s ease,
    border-color 0.18s ease;
}

.rail-btn:hover {
  background: var(--bg-hover);
}
.rail-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.rail-item.is-active .rail-btn {
  border-color: var(--accent-border);
  background: var(--accent-softer);
}

.rail-dot {
  position: relative;
  flex: 0 0 auto;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l2);
  transition:
    background 0.2s ease,
    color 0.2s ease,
    border-color 0.2s ease;
}

.rail-item.is-done .rail-dot {
  background: var(--state-success);
  border-color: var(--state-success);
  color: #fff;
}
.rail-item.is-running .rail-dot {
  background: var(--accent);
  border-color: var(--accent);
  color: var(--accent-contrast, #fff);
}
.rail-item.is-failed .rail-dot {
  background: var(--state-error);
  border-color: var(--state-error);
  color: #fff;
}
.rail-item.is-ready .rail-dot {
  border-color: var(--accent-border);
  color: var(--accent-text);
}

/* 运行中的呼吸圈：只动 transform/opacity，交给合成器 */
.rail-pulse {
  position: absolute;
  inset: -4px;
  border-radius: 50%;
  border: 2px solid var(--accent);
  opacity: 0.5;
  animation: rail-pulse 1.6s ease-out infinite;
}

.rail-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  flex: 1;
}
.rail-name {
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rail-item.is-pending .rail-name {
  color: var(--text-secondary);
  font-weight: 500;
}
.rail-sub {
  font-size: 0.74rem;
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rail-meta {
  flex: 0 0 auto;
}
.rail-count {
  font-size: 0.72rem;
  font-variant-numeric: tabular-nums;
  color: var(--text-tertiary);
}
.rail-item.is-done .rail-count {
  color: var(--state-success);
}

/* 连接线：从上一段圆点的中心拉到下一段，进度过的部分用成功色 */
.rail-link {
  position: absolute;
  left: 22px;
  top: 38px;
  bottom: -8px;
  width: 2px;
  border-radius: 1px;
  background: var(--border-l1);
}
.rail-item.is-done .rail-link {
  background: color-mix(in srgb, var(--state-success) 55%, transparent);
}
.rail-item.is-running .rail-link {
  background: linear-gradient(180deg, var(--accent) 0%, var(--border-l1) 100%);
}
.rail-item:last-child .rail-link {
  display: none;
}

@keyframes rail-in {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
@keyframes rail-pulse {
  0% {
    transform: scale(0.9);
    opacity: 0.55;
  }
  70% {
    transform: scale(1.35);
    opacity: 0;
  }
  100% {
    transform: scale(1.35);
    opacity: 0;
  }
}

/* 窄屏：阶段轴改为横向滚动条，避免占掉正文的竖向空间 */
@media (max-width: 960px) {
  .stage-rail {
    flex-direction: row;
    gap: 8px;
    overflow-x: auto;
    overflow-y: hidden;
    padding-bottom: 4px;
    scroll-snap-type: x proximity;
    -webkit-overflow-scrolling: touch;
    scrollbar-width: thin;
  }
  .rail-item {
    flex: 1 1 0;
    min-width: 120px;
    scroll-snap-align: start;
  }
  .rail-link {
    display: none;
  }
  .rail-btn {
    padding: 8px;
  }
}

/* 手机竖屏：单段再收窄一点，一屏能露出 2 段，暗示还能横划 */
@media (max-width: 560px) {
  .rail-item {
    flex: 0 0 150px;
    min-width: 0;
  }
  .rail-btn {
    gap: 8px;
    padding: 7px;
  }
  .rail-name {
    font-size: 0.82rem;
  }
  .rail-sub {
    font-size: 0.7rem;
  }
}

@media (prefers-reduced-motion: reduce) {
  .rail-item {
    animation: none;
  }
  .rail-pulse {
    animation: none;
    opacity: 0.2;
  }
  .rail-btn,
  .rail-dot {
    transition: none;
  }
}
</style>
