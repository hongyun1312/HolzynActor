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
    New-layout tour: a one-off spotlight walkthrough that tells returning users where things moved.
    A single rectangle with a huge box-shadow cuts the hole, which is simpler than four mask panes
    and cannot leave seams between them.
  -->
  <teleport to="body">
    <div v-if="active" class="tour-root">
      <!-- Hole rectangle: the shadow spread fills the viewport (9999px covers any screen) -->
      <div class="tour-hole" :style="holeStyle"></div>

      <!-- Explanation bubble -->
      <div class="tour-pop" :style="popStyle">
        <div class="tour-pop-head">
          <span class="tour-step">{{ index + 1 }} / {{ total }}</span>
          <span class="tour-title">{{ current.title }}</span>
        </div>
        <p class="tour-desc">{{ current.desc }}</p>
        <div class="tour-pop-foot">
          <el-button size="small" text @click="finish">{{ t('shell.tour.skip') }}</el-button>
          <span class="tour-spacer"></span>
          <el-button size="small" :disabled="index === 0" @click="prev">{{ t('shell.tour.prev') }}</el-button>
          <el-button size="small" type="primary" @click="next">
            {{ index === total - 1 ? t('shell.tour.start') : t('shell.tour.next') }}
          </el-button>
        </div>
      </div>
    </div>
  </teleport>
</template>

<script setup>
/**
 * Interface tour.
 *
 * Highlights the key regions of the shell in TOUR_STEPS order (domain sidebar, topbar drawers, mode
 * switch, palette entry, display preferences, help) and explains in a bubble what each one is and
 * why it changed.
 *
 * It runs once on first entry into the new layout, tracked by the layout store's tourSeen flag, and
 * again whenever the user replays it from the help drawer or settings.
 *
 * Robustness: a step whose target is missing, for example a collapsed sidebar on a narrow screen,
 * is skipped rather than shown as a spotlight over nothing, and positions are recomputed on resize.
 */
import { computed, onBeforeUnmount, onMounted, ref, watch, nextTick } from 'vue'
import { useLayoutStore } from '@/shared/store/layout'
import { t } from '@/i18n'

const layout = useLayoutStore()
const active = computed(() => layout.tourActive)

/** Tour steps; a missing target is skipped */
const TOUR_STEPS = [
  { key: 'sidebar', target: '[data-tour="sidebar"]', placement: 'right' },
  { key: 'pinned', target: '[data-tour="pinned-nav"]', placement: 'right' },
  { key: 'mode', target: '[data-tour="mode-switch"]', placement: 'bottom' },
  { key: 'topbar', target: '[data-tour="topbar-icons"]', placement: 'bottom' },
  { key: 'search', target: '[data-tour="search"]', placement: 'bottom' },
  { key: 'more', target: '[data-tour="topbar-more"]', placement: 'bottom' }
]

const index = ref(0)
const total = TOUR_STEPS.length
const rect = ref(null)

/** Current step; missing targets are handled by measure */
const current = computed(() => {
  const step = TOUR_STEPS[index.value] || TOUR_STEPS[0]
  return {
    placement: step.placement,
    title: t(`shell.tour.steps.${step.key}.title`),
    desc: t(`shell.tour.steps.${step.key}.desc`)
  }
})

/** Spotlight hole style; a missing target dims the whole screen with the bubble centred */
const holeStyle = computed(() => {
  if (!rect.value) return { left: '50%', top: '50%', width: 0, height: 0, boxShadow: '0 0 0 9999px var(--bg-scrim)' }
  const pad = 6
  return {
    left: `${rect.value.left - pad}px`,
    top: `${rect.value.top - pad}px`,
    width: `${rect.value.width + pad * 2}px`,
    height: `${rect.value.height + pad * 2}px`
  }
})

/** Bubble position: placed by the step's placement and clamped inside the viewport */
const popStyle = computed(() => {
  const w = 330
  const vw = window.innerWidth
  const vh = window.innerHeight
  if (!rect.value) return { left: `${(vw - w) / 2}px`, top: '40vh', width: `${w}px` }
  const r = rect.value
  const gap = 14
  let left
  let top
  if (current.value.placement === 'right') {
    left = r.right + gap
    top = r.top
    if (left + w > vw - 12) left = Math.max(12, r.left - w - gap)
  } else {
    left = Math.min(Math.max(12, r.left + r.width / 2 - w / 2), vw - w - 12)
    top = r.bottom + gap
    if (top > vh - 200) top = Math.max(12, r.top - 190)
  }
  return { left: `${left}px`, top: `${top}px`, width: `${w}px` }
})

/** Measure the current step's target, advancing to the next step that exists */
async function measure() {
  await nextTick()
  for (let i = index.value; i < total; i++) {
    const el = document.querySelector(TOUR_STEPS[i].target)
    if (el) {
      index.value = i
      const r = el.getBoundingClientRect()
      rect.value = { left: r.left, top: r.top, width: r.width, height: r.height, right: r.right, bottom: r.bottom }
      return
    }
  }
  rect.value = null
}

function next() {
  if (index.value >= total - 1) {
    finish()
    return
  }
  index.value += 1
  measure()
}
function prev() {
  if (index.value === 0) return
  index.value -= 1
  measure()
}
function finish() {
  layout.endTour(true)
}

let onResize = null
onMounted(() => {
  onResize = () => {
    if (active.value) measure()
  }
  window.addEventListener('resize', onResize, { passive: true })
})
onBeforeUnmount(() => {
  if (onResize) window.removeEventListener('resize', onResize)
})

watch(active, (v) => {
  if (v) {
    index.value = 0
    measure()
  }
})
</script>

<style scoped>
.tour-root {
  position: fixed;
  inset: 0;
  z-index: var(--z-tour, 65);
  pointer-events: none;
}

/* Hole: one rectangle plus a huge spread shadow dims the screen and stays transparent inside */
.tour-hole {
  position: fixed;
  border-radius: var(--radius-md);
  box-shadow: 0 0 0 9999px var(--bg-scrim);
  transition: all var(--duration-panel) var(--ease-standard);
  pointer-events: none;
}

.tour-pop {
  position: fixed;
  pointer-events: auto;
  padding: var(--space-4, 16px);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lv3);
  transition: all var(--duration-panel) var(--ease-standard);
}
.tour-pop-head {
  display: flex;
  align-items: baseline;
  gap: var(--space-2, 8px);
}
.tour-step {
  font-family: var(--dsw-font-family-code);
  font-size: var(--fs-meta);
  color: var(--accent-text);
  background: var(--accent-soft);
  padding: 1px 6px;
  border-radius: var(--radius-xs);
}
.tour-title {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.tour-desc {
  margin: 10px 0 14px;
  font-size: var(--fs-body);
  line-height: 1.75;
  color: var(--text-secondary);
}
.tour-pop-foot {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
}
.tour-spacer {
  flex: 1;
}
</style>
