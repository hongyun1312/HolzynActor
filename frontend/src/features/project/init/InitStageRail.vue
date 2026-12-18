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
  <ol class="stage-rail" :aria-label="label || t('init.rail.label')">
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
          <span class="rail-name">{{ stageName(stage, t) }}</span>
          <span class="rail-sub">{{ stageSubtitle(stage, t) }}</span>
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
 * Init stage rail, a presentation only component.
 *
 * It draws the order of the five stages and the state of each, and owns no business flow: useWorldInitRun
 * computes the states and passes them in, and clicks only emit. Both the new world page and the init page
 * therefore share one visual instead of growing their own step bars.
 *
 * Stages fade up in with a 40ms stagger driven by --i, the running stage pulses, and prefers-reduced-motion
 * turns both off.
 */
import { useI18n } from 'vue-i18n'
import { stageName, stageSubtitle } from './stages'

const { t } = useI18n()

const props = defineProps({
  /** Stage definitions from INIT_STAGES in init/stages.js */
  stages: { type: Array, required: true },
  /** Per stage state as [{ key, state, doneCount, total }] */
  states: { type: Array, default: () => [] },
  /** Key of the selected or followed stage */
  activeKey: { type: String, default: '' },
  /** Accessible name */
  label: { type: String, default: '' }
})

const emit = defineEmits(['select'])

/** State of one stage; anything unknown counts as not started */
function stateOf(key) {
  return props.states.find((s) => s.key === key)?.state || 'pending'
}

/** Completion label of one stage, such as two of two steps */
function countOf(key) {
  const hit = props.states.find((s) => s.key === key)
  return hit ? t('init.rail.count', { done: hit.doneCount, total: hit.total }) : ''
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
  /* Staggered fade in: each stage starts 40ms after the one above, so the rail lights up in sequence */
  animation: rail-in var(--duration-page) var(--ease-enter) backwards;
  animation-delay: calc(var(--i, 0) * 40ms);
}

.rail-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  /* Compact row: all five stages must fit one screen, with the outer scroll only a fallback for tiny windows,
     so vertical padding drops to the 4px grid and a row lands near 44px */
  padding: 5px 8px;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition:
    background var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard);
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
  width: 22px;
  height: 22px;
  border-radius: var(--radius-circle);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: var(--fs-meta);
  font-weight: 700;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l2);
  transition:
    background var(--duration-control) var(--ease-standard),
    color var(--duration-control) var(--ease-standard),
    border-color var(--duration-control) var(--ease-standard);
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

/* Breathing ring for the running stage: transform and opacity only, so it stays on the compositor */
.rail-pulse {
  position: absolute;
  inset: -4px;
  border-radius: var(--radius-circle);
  border: 2px solid var(--accent);
  opacity: 0.5;
  animation: rail-pulse var(--anim-breathe) var(--ease-enter) infinite;
}

.rail-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  flex: 1;
}
.rail-name {
  font-size: var(--fs-body);
  line-height: 1.3;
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
  font-size: var(--fs-meta);
  line-height: 1.35;
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rail-meta {
  flex: 0 0 auto;
}
.rail-count {
  font-size: var(--fs-meta);
  font-variant-numeric: tabular-nums;
  color: var(--text-tertiary);
}
.rail-item.is-done .rail-count {
  color: var(--state-success);
}

/* Connector from the centre of one dot to the next, drawn in the success colour where the stage is done */
.rail-link {
  position: absolute;
  left: 18px;
  top: 30px;
  bottom: -6px;
  width: 2px;
  border-radius: var(--radius-xs);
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

/* Narrow screens: the rail becomes a horizontal scroller so it stops eating the body height */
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

/* Phone portrait: narrower stages so two show at once, hinting that the rail scrolls sideways */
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
    font-size: var(--fs-body);
  }
  .rail-sub {
    font-size: var(--fs-meta);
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
