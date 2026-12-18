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
<!--
  First-run guide, mounted globally in App.vue and replayable from the tutorial center.
  The bubble measures its rendered height and clamps to the viewport, steps that change
  interfaces expose only their CTA, and the guide hides while the current route does not match.
-->
<template>
  <teleport to="body">
    <div v-if="visible" class="frg-root" role="dialog" aria-modal="false" :aria-label="t('firstRunGuide.ariaLabel')">
      <!-- Spotlight hole: one rectangle with a huge spread shadow darkens the rest of the screen. -->
      <div class="frg-hole" :style="holeStyle"></div>

      <!-- Description bubble: body scrolls, action buttons wrap inside the bubble. -->
      <div ref="popRef" class="frg-pop" :style="popStyle">
        <div class="frg-pop-body">
          <div class="frg-pop-head">
            <span class="frg-step">{{ index + 1 }} / {{ STEPS.length }}</span>
            <span class="frg-title">{{ current.title }}</span>
          </div>
          <p class="frg-desc">{{ currentDesc }}</p>
          <div class="frg-dots" aria-hidden="true">
            <i v-for="(s, i) in STEPS" :key="s.id" class="frg-dot" :class="{ on: i === index, done: i < index }" />
          </div>
        </div>
        <div class="frg-pop-foot">
          <el-button size="small" text class="frg-skip" @click="finish">{{ t('firstRunGuide.skip') }}</el-button>
          <div class="frg-actions">
            <el-button v-if="canPrev" size="small" @click="prev">{{ t('firstRunGuide.prev') }}</el-button>
            <!-- The single primary action; steps that change interfaces use their CTA as Next. -->
            <el-button v-if="primaryAction" size="small" type="primary" :loading="ctaBusy" @click="runPrimary">
              {{ primaryAction.label }}
            </el-button>
          </div>
        </div>
      </div>
    </div>
  </teleport>
</template>

<script setup>
/**
 * First-run guide driven by active and index state. Starting requires the armed flag and an
 * unfinished backend account; finishing marks the account server-side so it does not reappear.
 * Unlike the layout tour, this walks a new user through bringing a world to life.
 */
import { computed, onBeforeUnmount, onMounted, ref, watch, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { useAccountStore } from '@/shared/store'
import { useLayoutStore } from '@/shared/store/layout'
import { fetchProjects, openWorld } from '@/shared/api'
import { disarmGuide, shouldStartGuide, completeGuide, firstRunGuideActive } from '@/shared/onboarding/firstRunGuide'
import { pickGuideProject } from '@/shared/onboarding/guideProject'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const account = useAccountStore()
const layout = useLayoutStore()

const active = ref(false)
const index = ref(0)
const rect = ref(null)
/** Measured bubble height used to clamp the bubble inside the viewport. */
const popH = ref(0)
const popRef = ref(null)
/** A CTA is opening a world; disables repeated clicks. */
const ctaBusy = ref(false)

/** Project the guide points at, preferring the sample world and then the most recent one. */
const guideProject = ref(null)
/** Whether the gallery project list has loaded. */
const projectsLoaded = ref(false)

// Scope checks for the gallery, world home and dialogue interfaces.
// Dialogue pages share the project shell, so /world/ alone is not enough to identify the home page.
const isGallery = (path) => path === '/'
const isWorldHome = (path) => /^\/world\/\d+\/sandbox$/.test(path)
const isDialogue = (path) => /^\/world\/\d+\/dialogue(\/|$)/.test(path)

/** Project id used by CTAs for entering a world, going to dialogue or returning home. */
const currentProjectId = computed(() => {
  const id = Number(route.params?.id)
  if (Number.isFinite(id) && id > 0) return id
  return guideProject.value?.id || null
})

/** Shorten long project names so CTA labels fit inside the bubble. */
function shortName(name, max = 10) {
  const s = String(name || t('firstRunGuide.defaultName'))
  return s.length > max ? s.slice(0, max) + '…' : s
}

/**
 * Step definitions. route restricts a step to matching interfaces, targets lists ordered
 * spotlight selectors, desc and cta may be functions for dynamic text, and a CTA replaces Next.
 */
const STEPS = computed(() => [
  {
    id: 'welcome',
    route: isGallery,
    title: t('firstRunGuide.steps.welcome.title'),
    desc: () => t('firstRunGuide.steps.welcome.desc')
  },
  {
    id: 'enter-world',
    route: isGallery,
    targets: ['[data-guide-demo="1"]', '[data-tour="project-card"]'],
    title: t('firstRunGuide.steps.enter.title'),
    desc: () => {
      if (!projectsLoaded.value) return t('firstRunGuide.steps.enter.descLoading')
      if (!guideProject.value) return t('firstRunGuide.steps.enter.descEmpty')
      return t('firstRunGuide.steps.enter.descReady', { name: shortName(guideProject.value.name) })
    },
    cta: () => {
      const p = guideProject.value
      if (!p) return { label: t('firstRunGuide.steps.enter.ctaCreate'), route: '/world/new' }
      return {
        label: t('firstRunGuide.steps.enter.ctaEnter', { name: shortName(p.name) }),
        route: `/world/${p.id}/sandbox`,
        openWorldId: p.id
      }
    }
  },
  {
    id: 'clock',
    route: isWorldHome,
    targets: ['[data-tour="fr-clock"]'],
    title: t('firstRunGuide.steps.clock.title'),
    desc: t('firstRunGuide.steps.clock.desc')
  },
  {
    id: 'talk',
    route: (path) => isWorldHome(path) || isDialogue(path),
    targets: ['button.hm-dock-btn', '[data-tour="mode-switch"]'],
    title: t('firstRunGuide.steps.talk.title'),
    desc: t('firstRunGuide.steps.talk.desc'),
    cta: () => (currentProjectId.value ? { label: t('firstRunGuide.steps.talk.cta'), route: `/world/${currentProjectId.value}/chat` } : null)
  },
  {
    id: 'done',
    route: () => true,
    title: t('firstRunGuide.steps.done.title'),
    desc: t('firstRunGuide.steps.done.desc')
  }
])

const current = computed(() => STEPS.value[index.value] || STEPS.value[0])

/** Resolve the step description, which may be a function. */
const currentDesc = computed(() => {
  const d = current.value?.desc
  return typeof d === 'function' ? d() : d || ''
})

/** Resolve the step CTA from runtime data. */
const currentCta = computed(() => {
  const c = current.value?.cta
  return typeof c === 'function' ? c() : c || null
})

const isLast = computed(() => index.value === STEPS.value.length - 1)

/** Primary button: the CTA when present, otherwise Finish on the last step or Next. */
const primaryAction = computed(() => {
  const cta = currentCta.value
  if (cta) return { label: cta.label, kind: 'cta' }
  if (isLast.value) return { label: t('firstRunGuide.finish'), kind: 'finish' }
  return { label: t('firstRunGuide.next'), kind: 'next' }
})

/** Whether the current step applies to the current route. */
function matches(step, path = route.path) {
  return typeof step.route === 'function' ? step.route(path) : true
}

/** Visible only while active and the step matches the route; otherwise it waits. */
const visible = computed(() => active.value && matches(current.value))

/** Whether an earlier applicable step exists. */
const canPrev = computed(() => {
  for (let i = index.value - 1; i >= 0; i--) if (matches(STEPS.value[i])) return true
  return false
})

/** Spotlight hole style; with no target it only darkens the screen. */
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

/**
 * Bubble position based on the measured height, clamped into the viewport with CSS max-height
 * as a second guard for long descriptions.
 */
const popStyle = computed(() => {
  const vw = window.innerWidth
  const vh = window.innerHeight
  const w = Math.min(340, vw - 24)
  const h = popH.value || 200
  const clampTop = (t) => Math.max(12, Math.min(Math.round(t), Math.max(12, vh - h - 12)))
  const clampLeft = (l) => Math.min(Math.max(12, Math.round(l)), Math.max(12, vw - w - 12))

  // No target: centre both axes.
  if (!rect.value) {
    return {
      left: `${clampLeft((vw - w) / 2)}px`,
      top: `${clampTop((vh - h) / 2)}px`,
      width: `${w}px`
    }
  }
  const r = rect.value
  const gap = 14
  // Large targets (sidebar, dialogue session list): place beside them rather than over them.
  const isLarge = r.height > vh * 0.5 || r.width > vw * 0.45
  if (isLarge) {
    const rightLeft = r.right + gap
    const left = rightLeft + w <= vw - 12 ? rightLeft : r.left - w - gap
    return { left: `${clampLeft(left)}px`, top: `${clampTop(r.top + 40)}px`, width: `${w}px` }
  }
  // Small targets: prefer below, flip above when there is no room.
  const below = r.bottom + gap
  const above = r.top - gap - h
  let top = below
  if (below + h > vh - 12) top = above >= 12 ? above : below
  return { left: `${clampLeft(r.left + r.width / 2 - w / 2)}px`, top: `${clampTop(top)}px`, width: `${w}px` }
})

/** Target selectors for a step; targets may be a function because the composer is absent until a session exists. */
function resolveTargets(step) {
  const t = step?.targets
  const v = typeof t === 'function' ? t() : t
  if (Array.isArray(v) && v.length) return v
  return step?.target ? [step.target] : []
}

/**
 * First target that has size and intersects the viewport. Off-screen drawers have a size but
 * no visible intersection, so they are skipped.
 */
function findTarget() {
  const vw = window.innerWidth
  const vh = window.innerHeight
  for (const sel of resolveTargets(current.value)) {
    const nodes = document.querySelectorAll(sel)
    for (const el of nodes) {
      const r = el.getBoundingClientRect()
      if (r.width <= 0 || r.height <= 0) continue
      if (r.right <= 0 || r.bottom <= 0 || r.left >= vw || r.top >= vh) continue
      return el
    }
  }
  return null
}

/** Measure the bubble height after content changes. */
async function syncPopSize() {
  await nextTick()
  const el = popRef.value
  if (!el) return
  const h = Math.round(el.getBoundingClientRect().height)
  if (h > 0 && h !== popH.value) popH.value = h
}

/** Measure the current target, scrolling it into view first when it is near an edge. */
async function measure() {
  await nextTick()
  const el = findTarget()
  if (!el) {
    rect.value = null
    await syncPopSize()
    return
  }
  const r0 = el.getBoundingClientRect()
  const vh = window.innerHeight
  if (r0.top < 80 || r0.bottom > vh - 80) {
    try {
      el.scrollIntoView({ block: 'center', inline: 'nearest' })
    } catch (_) {
      /* Older engines ignore scroll options. */
    }
    await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  }
  const r = el.getBoundingClientRect()
  rect.value = { left: r.left, top: r.top, width: r.width, height: r.height, right: r.right, bottom: r.bottom }
  await syncPopSize()
}

/** Advance to the next applicable step; a step with a CTA never advances via Next. */
function next() {
  if (currentCta.value) return
  for (let i = index.value + 1; i < STEPS.value.length; i++) {
    if (matches(STEPS.value[i])) {
      index.value = i
      measure()
      return
    }
  }
  finish()
}

/** Go back to the previous applicable step. */
function prev() {
  for (let i = index.value - 1; i >= 0; i--) {
    if (matches(STEPS.value[i])) {
      index.value = i
      measure()
      return
    }
  }
}

/** Run the primary button action. */
function runPrimary() {
  const p = primaryAction.value
  if (p.kind === 'cta') doCta(currentCta.value)
  else if (p.kind === 'finish') finish()
  else next()
}

/** Run a CTA, opening its world first; open failures still navigate so the guide never traps the user. */
async function doCta(cta) {
  if (!cta || !cta.route) return
  if (cta.openWorldId) {
    ctaBusy.value = true
    try {
      await openWorld(cta.openWorldId)
    } catch (_) {
      /* The sandbox page reports open failures. */
    } finally {
      ctaBusy.value = false
    }
  }
  router.push(cta.route)
}

/** Finish or skip the guide and persist the completion flag. */
function finish() {
  active.value = false
  firstRunGuideActive.value = false
  rect.value = null
  // The guide covers the sidebar, interface switching and command palette; do not stack the tour.
  layout.endTour(true)
  completeGuide()
}

/** Load projects to pick the world the enter step points at. */
async function loadGuideProject() {
  try {
    const res = await fetchProjects({ page: 1, size: 100 })
    const list = res && res.list ? res.list : Array.isArray(res) ? res : []
    guideProject.value = pickGuideProject(list)
  } catch (_) {
    guideProject.value = null
  } finally {
    projectsLoaded.value = true
  }
}

/** Start only when the account loaded and both the armed flag and backend status allow it. */
async function maybeStart() {
  if (active.value) return
  try {
    await account.loadAccount()
  } catch (_) {
    /* Treat a failed load as not loaded. */
  }
  // Do not start without an account; completion cannot be checked and the app may be offline.
  if (!account.account) return
  if (!shouldStartGuide(account.account)) return
  disarmGuide()
  active.value = true
  firstRunGuideActive.value = true
  index.value = 0
  // Close an already open layout tour so the two spotlights do not overlap.
  if (layout.tourActive) layout.endTour(false)
  loadGuideProject()
  measure()
}

/** On route changes, keep matching steps or advance to the next applicable one and remeasure later. */
function onRouteChange() {
  if (!active.value) {
    maybeStart()
    return
  }
  if (matches(current.value)) {
    measure()
    remeasureSoon()
    return
  }
  // Exclude the final step so returning to the gallery only hides the guide instead of ending it.
  for (let i = index.value + 1; i < STEPS.value.length - 1; i++) {
    if (matches(STEPS.value[i])) {
      index.value = i
      measure()
      remeasureSoon()
      return
    }
  }
  // No later step applies: keep the current one and wait for its scope.
}

/** Remeasure after the new page's targets mount. */
let remeasureTimer = null
function remeasureSoon() {
  if (remeasureTimer) clearTimeout(remeasureTimer)
  remeasureTimer = setTimeout(() => {
    if (active.value) measure()
  }, 400)
}

/** Keyboard navigation with arrow keys and Enter, disabled inside form fields. */
function onKeydown(e) {
  if (!active.value) return
  const target = e.target
  if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.isContentEditable)) return
  // Buttons inside the bubble handle their own keys; intercepting would advance twice.
  if (target && typeof target.closest === 'function' && target.closest('.frg-pop')) return
  if (e.key === 'ArrowRight' || e.key === 'Enter') {
    e.preventDefault()
    runPrimary()
  } else if (e.key === 'ArrowLeft') {
    e.preventDefault()
    prev()
  }
}

let onResize = null
onMounted(() => {
  maybeStart()
  onResize = () => {
    if (active.value) measure()
  }
  window.addEventListener('resize', onResize, { passive: true })
  window.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  if (onResize) window.removeEventListener('resize', onResize)
  if (remeasureTimer) clearTimeout(remeasureTimer)
  window.removeEventListener('keydown', onKeydown)
})

watch(() => route.fullPath, onRouteChange)
watch(visible, (v) => {
  if (v) measure()
})
</script>

<style scoped>
.frg-root {
  position: fixed;
  inset: 0;
  z-index: var(--z-tour, 65);
  pointer-events: none;
}

/* Spotlight hole: one rectangle with a wide spread shadow darkens the rest of the screen. */
.frg-hole {
  position: fixed;
  border-radius: var(--radius-md);
  box-shadow: 0 0 0 9999px var(--bg-scrim);
  transition: all var(--duration-panel) var(--ease-standard);
  pointer-events: none;
}

/* Bubble: vertical flex capped to the viewport height; the footer wraps around long labels. */
.frg-pop {
  position: fixed;
  pointer-events: auto;
  display: flex;
  flex-direction: column;
  max-height: calc(100vh - 24px);
  padding: var(--space-4, 16px);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lv3);
  transition: all var(--duration-panel) var(--ease-standard);
}
/* Body is the only scroll container so long descriptions never stretch the bubble. */
.frg-pop-body {
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.frg-pop-head {
  display: flex;
  align-items: baseline;
  gap: var(--space-2, 8px);
}
.frg-step {
  font-family: var(--dsw-font-family-code);
  font-size: var(--fs-meta);
  color: var(--accent-text);
  background: var(--accent-soft);
  padding: 1px 6px;
  border-radius: var(--radius-xs);
  white-space: nowrap;
}
.frg-title {
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.frg-desc {
  margin: 10px 0 8px;
  font-size: var(--fs-body);
  line-height: 1.75;
  color: var(--text-secondary);
}
.frg-dots {
  display: flex;
  gap: 4px;
}
.frg-dot {
  width: 12px;
  height: 3px;
  border-radius: var(--radius-xs);
  background: var(--border-l2);
}
.frg-dot.done {
  background: var(--accent-border);
}
.frg-dot.on {
  background: var(--accent);
}

/* Footer wraps and keeps the action group right-aligned while Skip stays on the left. */
.frg-pop-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-2, 8px);
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--border-l1);
  flex-shrink: 0;
}
.frg-skip {
  margin-left: -8px;
}
.frg-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: var(--space-2, 8px);
  margin-left: auto;
}
</style>
