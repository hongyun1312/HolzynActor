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
    AppShell: the only application shell.
    Layout: topbar (drawer icons, search, display prefs) / body (domain sidebar plus content inset by
    pinned panels) / drawer layer / global overlays (command palette, context drawer, guided tour).
    Pinned drawers squeeze the content by insetting it with margin while the drawer itself stays
    absolutely positioned at the edge, so one drawer render path matches a flex squeeze.
  -->
  <div
    class="app-shell glass-scene"
    :class="{
      'is-fullbleed': fullbleed,
      'is-overlay-mode': shellMode === 'overlay' && showSidebar,
      'is-sidebar-overlay': sidebarIsOverlay,
      'is-glass': true,
      'bg-grid': background === 'grid',
      'no-background': background === 'solid'
    }"
    :style="shellVars"
  >
    <!-- Interface background (one of three, mutually exclusive, one instance, covers the viewport at z-index:-1):
         solid = flat color following the theme / cloud = cloud train (sunset clouds in light, night sky in dark) /
         grid = grid tiles. Entry point: Settings > General > Theme & Appearance > Interface Background. -->
    <CloudTrainBackground v-if="background === 'cloud'" :overrides="cloudTrainOverrides" />
    <GridTileBackground v-else-if="background === 'grid'" :seed="gridSeed" />
    <!-- Generation burst layer (z-index:25, always mounted, independent of the background choice): gridFx.burstAt()
         scatters tiles as each init step and world-gen stage completes, under solid and cloud backgrounds too. -->
    <GridTileFxLayer />
    <ShellTopbar
      :mode="mode"
      :project-id="projectId"
      :project="project"
      :breadcrumb="breadcrumb"
      :interface-key="interfaceKey"
      :brand-label="brandLabel"
      :show-back="showBack"
      :back-title="backTitle"
      :show-sidebar-toggle="showSidebar && shellMode === 'overlay' && !sidebarIsOverlay"
      :sidebar-collapsed="effectiveSidebarWidth <= 60"
      @back="onBack"
      @toggle-sidebar="toggleSidebar"
      @open-command="layout.setCommandOpen(true)"
      @switch-mode="onSwitchMode"
    >
      <template #actions><slot name="topbar-actions"></slot></template>
    </ShellTopbar>

    <div class="shell-body">
      <!-- Body: sidebar plus content. Pinned panels sit absolutely at the edge and the content is inset by
           margin (same result as a flex squeeze, one drawer path); left pinned panels clear the sidebar. -->
      <div class="shell-main">
        <!-- Domain sidebar (or a host-provided one); the wrapper is measured so pinned panels can offset it -->
        <div ref="sidebarSlotEl" class="shell-sidebar-slot">
          <slot v-if="!showSidebar" name="sidebar"></slot>
          <DomainSidebar
            v-else
            data-tour="sidebar"
            :project-id="projectId"
            :project="project"
            :interface-key="interfaceKey"
            :is-icon-only="sidebarIsIconOnly"
          />
        </div>

        <!-- Content: the only scroll container; fullbleed drops the padding and lets the page draw itself -->
        <main class="shell-content" :class="{ 'is-fullbleed': fullbleed }">
          <slot></slot>
        </main>
      </div>

      <!-- Drawer layer: every drawer is declared once here; pinned or overlay comes from the store -->
      <DrawerPanel
        v-for="d in drawerDefs"
        :key="d.id"
        :id="d.id"
        :title="d.title"
        :icon="d.icon"
        :hint="d.hint"
        :side="d.side"
        :width="d.width"
      >
        <component :is="d.comp" v-bind="d.compProps" />
      </DrawerPanel>

      <!-- Narrow-screen sidebar scrim (click to collapse) -->
      <div v-if="sidebarIsOverlay" class="shell-mask" @click="layout.setOverlaySidebar(false)"></div>
    </div>

    <!-- Global overlays -->
    <CommandPalette />
    <ContextDrawer />
    <GuidedTour />
    <!-- The single right-click context menu, opened through openContextMenu and mounted once here -->
    <ContextMenu />
    <!-- Project-level AI assistant (floating window plus side panel, kept alive across pages) -->
    <AssistantWidget />
  </div>
</template>

<script setup>
/**
 * Application shell.
 *
 * Assembles the topbar, domain sidebar, content area, drawer layer and global overlays into the only
 * skeleton of the app and owns four cross-page concerns: shortcut dispatch driven by SHORTCUTS, system
 * command registration for the palette, layout metrics written as CSS variables (the sandbox 3D view
 * aligns to them), and the singleton AI runtime poll shared by the topbar dot and the AI drawer.
 *
 * mode="project" renders the domain sidebar with project switching; mode="global" (gallery, settings)
 * hides it by default and lets the host inject its own navigation through the #sidebar slot.
 *
 * See docs/设计文档/HolzynActor_前端布局重构设计规格_V1.0.md §3
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useTheme } from '@/shared/theme'
import { useLayoutStore } from '@/shared/store/layout'
import { useAccountStore } from '@/shared/store'
import { firstRunGuideActive } from '@/shared/onboarding/firstRunGuide'
import ShellTopbar from './ShellTopbar.vue'
import DomainSidebar from './DomainSidebar.vue'
import DrawerPanel from './DrawerPanel.vue'
import CommandPalette from './CommandPalette.vue'
import ContextDrawer from './ContextDrawer.vue'
import GuidedTour from './GuidedTour.vue'
import QuickNavDrawer from './QuickNavDrawer.vue'
import ShortcutHelpPanel from './ShortcutHelpPanel.vue'
import ContextMenu from './ContextMenu.vue'
import AiRuntimePanel from './AiRuntimePanel.vue'
import CloudTrainBackground from '@/shared/components/CloudTrainBackground.vue'
import GridTileBackground from '@/shared/components/GridTileBackground.vue'
import GridTileFxLayer from '@/shared/components/GridTileFxLayer.vue'
import { useGlassScene } from '@/shared/composables/useGlassScene'
import AssistantWidget from '@/features/assistant/AssistantWidget.vue'
import { useShellLayout, SIDEBAR_MARGIN } from './useShellLayout'
import { useAiRuntime } from './useAiRuntime'
import { useContextDrawer } from './useContextDrawer'
import { matchShortcut, isEditableTarget } from './shortcuts'
import { DOMAINS, DRAWER_PANELS, itemPath, navItemsForMode, interfaceOfPath } from './navModel'
import { registerCommands, unregisterCommandsByPrefix } from './commandRegistry'
import { buildSystemCommands } from './systemCommands'
import { useModeStore } from '@/shared/store/mode'
import { ensureWorldMode, worldModeOf } from '@/shared/store/worldMode'
import { useModeSwitch } from './useModeSwitch'
import { onLocaleChange } from '@/i18n'
import { navDrawerHint, navDrawerTitle } from './navLabels'

const props = defineProps({
  /** project | global */
  mode: { type: String, default: 'project' },
  /** Project id, required in project mode */
  projectId: { type: Number, default: null },
  /** Project detail object, feeds the status card and project name */
  project: { type: Object, default: null },
  /** Breadcrumb label for the current page */
  breadcrumb: { type: String, default: '' },
  /** Brand label shown in global mode; falls back to the localized default */
  brandLabel: { type: String, default: '' },
  /** Render the domain sidebar; false means the host provides one through #sidebar */
  showSidebar: { type: Boolean, default: true },
  /** Show the back-to-gallery button */
  showBack: { type: Boolean, default: true },
  /**
   * Route the back button navigates to, the world gallery by default.
   * Uses replace rather than push so browser back does not land on this page again, which matters
   * for pages that start work on mount such as world initialization.
   */
  backTo: { type: String, default: '' },
  /** Back button tooltip; falls back to the localized default */
  backTitle: { type: String, default: '' },
  /**
   * Custom back action: when provided the host fully owns going back and backTo is ignored.
   * Developer mode uses it to turn back into "exit developer mode", because the desktop app has to
   * close the detached developer window or the router would drive it into the current world.
   */
  backCustom: { type: Function, default: null },
  /** Full-bleed content area for the sandbox 3D view */
  fullbleed: { type: Boolean, default: false },
  /**
   * Kept for backwards compatibility and no longer has any effect: the glass scene is always on,
   * so the shell is permanently glass (.app-shell.is-glass + .glass-scene) instead of per-page opt-in.
   */
  glass: { type: Boolean, default: false }
})

const route = useRoute()
const router = useRouter()
const themeApi = useTheme()
const layout = useLayoutStore()
const accountStore = useAccountStore()
const ctx = useContextDrawer()
const { effectiveSidebarWidth, sidebarIsIconOnly, toggleSidebar, afterNavigate, shellMode } = useShellLayout()

/** Glass scene is always on, so body keeps holzyn-glass for teleported overlays to pick up glass tokens */
useGlassScene()

/** Interface background (one of three, mutually exclusive): solid, cloud train or grid tiles */
const background = computed(() => themeApi.theme.value.background || 'cloud')

/**
 * Grid tile seed for entry pages: scatter a few tiles up front so the first frame is not empty.
 * Entry pages only (gallery, new world, tutorial); inside a project it reads as stutter.
 */
const GRID_SEED_ROUTES = ['/', '/world/new', '/tutorial', '/onboarding']
const GRID_SEED_COUNT = 36
const gridSeed = computed(() => {
  const path = (route.path || '/').replace(/\/+$/, '') || '/'
  return GRID_SEED_ROUTES.includes(path) ? GRID_SEED_COUNT : 0
})

/** Cloud train render overrides (resolution only; the theme handles night sky and sunset palettes) */
const cloudTrainOverrides = computed(() => {
  const r = Number(themeApi.theme.value.cloudTrain?.resolution)
  return Number.isFinite(r) && r > 0 ? { resolution: r } : {}
})

/** AI runtime poll, one snapshot shared by the topbar activity dot and the AI drawer */
const aiRuntime = useAiRuntime(() => props.projectId)

/** Current interface (Fusheng or Dialogue), derived from the route so switching it swaps the sidebar */
const interfaceKey = computed(() => interfaceOfPath(route.path, props.projectId))

/** Run-mode store, one cache shared by the topbar switcher, sidebar trimming and the route guard */
const modeStore = useModeStore()

/** Mode switching (switcher and palette share one path: write backend, refresh cache, land on target) */
const { activate: activateModeSwitch, switchByInterface } = useModeSwitch(() => props.projectId)

/** Hand the topbar switcher intent to the single switching entry point */
function onSwitchMode(payload) {
  activateModeSwitch(payload)
}

/** Account-level "interface tour seen" flag, authoritative across restarts and ports; localStorage only caches */
const layoutTourSeenRemote = computed(() => Number(accountStore.account?.layoutTourSeen) === 1)

/**
 * Switch interface from the command palette, which really means switching the run mode (world vs chat).
 * The interface is not independent state: it follows the mode, so jumping routes without switching the
 * mode would leave a switched UI over a still-running world. Hence the same path as the topbar switcher.
 */
function switchInterface() {
  switchByInterface()
}

/**
 * Drawer declarations, metadata sourced from navModel.DRAWER_PANELS with only the content component
 * mapped here, so the topbar panel dropdown and the drawer layer can never list different sets.
 */
const DRAWER_COMPONENTS = {
  pinned: {
    comp: QuickNavDrawer,
    props: () => ({ domainKey: 'pinned', projectId: props.projectId, interfaceKey: interfaceKey.value })
  },
  cast: { comp: QuickNavDrawer, props: () => ({ domainKey: 'cast', projectId: props.projectId }) },
  mind: { comp: QuickNavDrawer, props: () => ({ domainKey: 'mind', projectId: props.projectId }) },
  world: { comp: QuickNavDrawer, props: () => ({ domainKey: 'world', projectId: props.projectId }) },
  'ai-runtime': { comp: AiRuntimePanel, props: () => ({}) },
  help: { comp: ShortcutHelpPanel, props: () => ({}) }
}
const drawerDefs = computed(() =>
  DRAWER_PANELS.map((d) => ({
    ...d,
    title: navDrawerTitle(d),
    hint: navDrawerHint(d),
    comp: DRAWER_COMPONENTS[d.id]?.comp,
    compProps: DRAWER_COMPONENTS[d.id]?.props() || {}
  }))
)

/** Horizontal inset caused by pinned drawers; multiple pinned panels on one side add up */
const pinnedLeftWidth = computed(() =>
  drawerDefs.value.filter((d) => d.side === 'left' && layout.pinnedOpen[d.id]).reduce((sum, d) => sum + d.width, 0)
)
const pinnedRightWidth = computed(() =>
  drawerDefs.value.filter((d) => d.side === 'right' && layout.pinnedOpen[d.id]).reduce((sum, d) => sum + d.width, 0)
)

/**
 * Measured width the sidebar occupies in px, margins included, relative to the shell's left edge.
 * Measured rather than read from --shell-side-w because in global mode the host injects the sidebar
 * through #sidebar and each host has its own rail width, so a constant would be off. Left pinned
 * panels start right of the sidebar so pinning never pushes the navigation sideways.
 */
const sidebarSlotEl = ref(null)
const sidebarOccupiedWidth = ref(0)
let sidebarObserver = null
function measureSidebar() {
  const el = sidebarSlotEl.value
  if (!el) {
    sidebarOccupiedWidth.value = 0
    return
  }
  const shell = el.closest('.app-shell') || el
  const rect = el.getBoundingClientRect()
  const shellRect = shell.getBoundingClientRect()
  // An empty slot reports zero width, otherwise the shell's left edge would be read as the sidebar's right edge
  sidebarOccupiedWidth.value = rect.width > 0 ? Math.round(rect.right - shellRect.left) : 0
}

/**
 * Shell-level CSS variables: sidebar occupancy plus the inset the content gives up.
 * The inset only covers the pinned panel and one panel margin, because the content already
 * sits after the sidebar in normal flow.
 */
const shellVars = computed(() => ({
  '--shell-sidebar-w': `${sidebarOccupiedWidth.value}px`,
  '--pinned-left-inset': `${pinnedLeftWidth.value ? pinnedLeftWidth.value + SIDEBAR_MARGIN : 0}px`,
  '--pinned-right-inset': `${pinnedRightWidth.value ? pinnedRightWidth.value + SIDEBAR_MARGIN : 0}px`
}))

/** Whether the sidebar overlays the content (narrow screens slide it in, so nothing is inset) */
const sidebarIsOverlay = computed(() => shellMode.value === 'overlay' && layout.overlaySidebarOpen)

/** Navigate to the world gallery */
function goGallery() {
  router.push('/')
}

/**
 * Topbar back button: honour backTo when the host set one, using replace so going back does not
 * land on this page again, and fall back to the world gallery.
 */
function onBack() {
  if (typeof props.backCustom === 'function') {
    props.backCustom()
    return
  }
  if (props.backTo) router.replace(props.backTo)
  else goGallery()
}

/**
 * Register the palette commands, rebuilt on project change and on locale change because titles
 * come from the catalog. The command list itself is assembled in systemCommands.
 */
function registerSystemCommands() {
  registerCommands(
    buildSystemCommands({
      projectId: props.projectId,
      router,
      layout,
      theme: themeApi,
      modeStore,
      switchInterface,
      toggleSidebar,
      sidebarCollapsed: effectiveSidebarWidth.value <= 60,
      drawers: drawerDefs.value
    })
  )
}

/** Global shortcut dispatch */
function onKeydown(ev) {
  const hit = matchShortcut(ev)
  if (!hit) return
  // Inside an input only modified system shortcuts pass through; Escape belongs to the input itself
  const editable = isEditableTarget(ev.target)
  if (editable && (hit === 'escape' || hit === 'help')) return

  if (hit === 'escape') {
    // Escape closes layers outward: palette, then overlay drawer, then context drawer, then the narrow-screen sidebar
    if (layout.commandOpen) {
      layout.setCommandOpen(false)
      ev.preventDefault()
      return
    }
    if (layout.openDrawerId) {
      layout.closeDrawer(layout.openDrawerId)
      ev.preventDefault()
      return
    }
    if (layout.contextDrawerOpen) {
      ctx.close()
      ev.preventDefault()
      return
    }
    if (sidebarIsOverlay.value) {
      layout.setOverlaySidebar(false)
      ev.preventDefault()
    }
    return
  }
  if (hit.startsWith('domain-')) {
    const n = Number(hit.split('-')[1])
    const d = DOMAINS[n - 1]
    const first = d && navItemsForMode(worldModeOf(props.projectId)).find((i) => i.domain === d.key)
    if (first && props.projectId != null) {
      router.push(itemPath(props.projectId, first.path))
      ev.preventDefault()
    }
    return
  }
  const map = {
    command: () => layout.toggleCommand(),
    help: () => layout.toggleDrawer('help'),
    sidebar: () => toggleSidebar(),
    theme: () => themeApi.toggleMode(),
    density: () => layout.cycleDensity(),
    tour: () => layout.startTour()
  }
  if (map[hit]) {
    map[hit]()
    ev.preventDefault()
  }
}

/** Route change: close overlay drawers so a panel does not keep covering the new page, and fold the narrow-screen sidebar */
watch(
  () => route.fullPath,
  () => {
    layout.closeTransientDrawers()
    afterNavigate()
  }
)

// Command titles are localized strings captured at registration time, so re-register on locale change
const stopLocaleWatch = onLocaleChange(() => {
  unregisterCommandsByPrefix('nav.')
  unregisterCommandsByPrefix('domain.')
  unregisterCommandsByPrefix('ui.')
  unregisterCommandsByPrefix('drawer.')
  registerSystemCommands()
})

onMounted(() => {
  registerSystemCommands()
  window.addEventListener('keydown', onKeydown)
  aiRuntime.start()
  // Run mode and capability matrix load once per shell: the switcher, sidebar trimming and route guard share them
  if (props.projectId != null) {
    modeStore.load(props.projectId)
    modeStore.loadMatrix()
    // World mode (daily or normal) also loads once per shell and decides which entries exist at all
    ensureWorldMode(props.projectId)
  }
  // Measure the sidebar with ResizeObserver so host-injected sidebars and collapse or drag are covered
  measureSidebar()
  if (typeof ResizeObserver !== 'undefined') {
    sidebarObserver = new ResizeObserver(() => measureSidebar())
    if (sidebarSlotEl.value) sidebarObserver.observe(sidebarSlotEl.value)
  } else {
    window.addEventListener('resize', measureSidebar)
  }
  // The tour-seen flag is authoritative in the account, so backfill the local cache first; otherwise
  // switching ports or clearing storage replays the tour on the desktop app.
  if (layoutTourSeenRemote.value && !layout.tourSeen) {
    layout.tourSeen = true
    layout.persist()
  }
  // First entry into the new layout plays the tour once, and the seven-step first-run guide wins over it:
  // both teleport to body at the same z-index, so two spotlights would overlap and the lower one is unclickable.
  if (!layout.tourSeen && !layoutTourSeenRemote.value && props.mode === 'project' && !firstRunGuideActive.value) {
    setTimeout(() => {
      if (!layout.tourSeen && !layoutTourSeenRemote.value && !firstRunGuideActive.value) layout.startTour()
    }, 600)
  }
})

// Re-measure after the sidebar is shown or hidden, waiting one frame so the DOM has laid out
watch([() => props.showSidebar, () => props.mode], () => {
  requestAnimationFrame(() => measureSidebar())
})

// Tour finished: write the authoritative account flag, which survives restarts and port changes
watch(
  () => layout.tourSeen,
  (seen) => {
    if (seen && !layoutTourSeenRemote.value) accountStore.markLayoutTourSeen()
  }
)

watch(
  () => props.projectId,
  (id) => {
    unregisterCommandsByPrefix('nav.')
    unregisterCommandsByPrefix('domain.')
    registerSystemCommands()
    // Switching worlds: the mode is per-project fact, so the old world's mode must not trim the new one's entries
    if (id != null) {
      modeStore.load(id, { force: true })
      modeStore.loadMatrix()
    }
  }
)

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  sidebarObserver?.disconnect()
  sidebarObserver = null
  stopLocaleWatch()
  unregisterCommandsByPrefix('nav.')
  unregisterCommandsByPrefix('domain.')
  unregisterCommandsByPrefix('ui.')
  unregisterCommandsByPrefix('drawer.')
})
</script>

<style scoped>
/* Shell: full-height column where only the content area scrolls.
   Backdrop: a theme-aware scrim over the cloud train canvas (z-index:-1, --glass-scrim) keeps text
   readable without hiding the animated background (see .glass-scene in global.css). */
.app-shell {
  height: 100vh;
  /* Mobile browsers size 100vh to the largest viewport, so with the URL bar visible the last rows of
     the composer sit under browser chrome. dvh follows the visible viewport; the vh line above stays
     as the fallback for engines without dvh. */
  height: 100dvh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--bg-page);
}

/* Body: relative container, the reference frame for absolutely positioned drawers */
.shell-body {
  flex: 1;
  min-height: 0;
  display: flex;
  position: relative;
  overflow: hidden;
}

/* Sidebar plus content column */
.shell-main {
  flex: 1;
  min-width: 0;
  display: flex;
  overflow: hidden;
}

/* Sidebar measurement box: keeps the original flex behaviour (no shrink, content width) and only
   exists to give pinned panels a width to clear */
.shell-sidebar-slot {
  display: flex;
  flex-shrink: 0;
  min-width: 0;
}

/* Overlay mode (below 1024px): the sidebar becomes a slide-in drawer and the content takes the full width.
   The sidebar leaves the flow and floats above the content, above the scrim; collapsed it is width 0 via
   --shell-side-w, expanded it slides in from the left. Previously it always held a flex slot, so the
   content was squeezed and the scrim did nothing. */
.app-shell.is-overlay-mode .shell-sidebar-slot {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  z-index: var(--z-sidebar, 30);
}
/* Flush-left drawer look: no left margin, right corners rounded, shadow as the edge. Border is dropped in
   overlay mode because at width 0 the 1px lines still show a 2px sliver; the resize handle is meaningless
   here and hidden; overflow:hidden keeps the nav text from spilling out when collapsed. */
.app-shell.is-overlay-mode :deep(.domain-sidebar) {
  margin-left: 0;
  /* A flush-left drawer must have zero right margin: the usual 12px turns it into a floating card and
     leaves a background seam between the rounded edge and the content. */
  margin-right: 0;
  border: 0;
  border-radius: 0 var(--radius-lg) var(--radius-lg) 0;
  box-shadow: var(--shadow-lv3);
  overflow: hidden;
}
.app-shell.is-overlay-mode :deep(.side-resize) {
  display: none;
}

/* Content: the only scroll container, with token-driven padding that follows the density preset.
   The margin comes from pinned panels (--pinned-*-inset), which is how a pinned panel squeezes the
   content instead of covering it as the tavern layout does (see design spec §12.4).

   scrollbar-gutter: stable removes the root cause of the sideways jitter on page switches.
   On Windows and Electron a scrollbar takes 8px: a taller page makes it appear and the content
   loses 8px, a shorter one hides it and the content regains 8px, so a centred column shifts 4px
   each way and the whole page appears to wobble. Measured on the settings sub-pages, .ps-body left
   moved between 36 and 40 while clientWidth moved between 1272 and 1280. Reserving the gutter makes
   the content width independent of the scrollbar. This is the page-level scroller: do not open a
   second vertical scroller inside a page or the same jitter reappears there. */
.shell-content {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
  overflow-x: hidden;
  scrollbar-gutter: stable;
  padding: var(--content-pad-y, 20px) var(--content-pad-x, 24px);
  margin-left: var(--pinned-left-inset, 0px);
  margin-right: var(--pinned-right-inset, 0px);
}
/* fullbleed hands the area to the page (sandbox 3D): no padding and no scrolling. Canvas pages fill the
   real usable width, so no gutter is reserved, and overflow:hidden cannot trigger the jitter anyway. */
.shell-content.is-fullbleed {
  padding: 0;
  overflow: hidden;
  scrollbar-gutter: auto;
}

/* Fullscreen sandbox: the sidebar becomes frosted glass floating over the 3D view so navigation stays usable */
.app-shell.is-fullbleed :deep(.domain-sidebar) {
  background: color-mix(in srgb, var(--bg-nav) 78%, transparent);
  backdrop-filter: blur(14px);
  -webkit-backdrop-filter: blur(14px);
  box-shadow: var(--shadow-lv2);
}

/* Glass scene, always on: the shell goes transparent and the topbar turns glass.
   The shell background becomes a theme-aware scrim (--glass-scrim, defined by .glass-scene in
   global.css: light glass veil in light mode, night veil in dark) so the backdrop shows through
   while text stays readable. */
.app-shell.is-glass {
  background: var(--glass-scrim, transparent);
}
/* Grid tile background: only 1px lines and 10px tiles, so the scrim drops a step or the veil washes it out */
.app-shell.is-glass.bg-grid {
  background: var(--glass-scrim-grid, var(--glass-scrim, transparent));
}
/* Solid background: no backdrop layer at all, the shell falls back to the theme surface and keeps the glass material */
.app-shell.is-glass.no-background {
  background: var(--bg-page);
}
/* Glass topbar: light mode keeps the dark text tokens on a light glass, dark mode switches local tokens to light.
   The -webkit- prefix precedes the standard property so lightningcss prefix merging cannot drop it. */
.app-shell.is-glass :deep(.shell-topbar) {
  background: var(--glass-topbar-bg, rgba(8, 14, 22, 0.55));
  -webkit-backdrop-filter: blur(var(--glass-blur, 20px)) saturate(1.4);
  backdrop-filter: blur(var(--glass-blur, 20px)) saturate(1.4);
  border-bottom: 1px solid var(--glass-topbar-border, rgba(255, 255, 255, 0.1));
}
/* Dark mode: with a dark glass topbar, the inner text and control tokens switch to the light set */
:global(html[data-theme='dark']) .app-shell.is-glass :deep(.shell-topbar) {
  --text-primary: #f2f6fc;
  --text-regular: #dbe4f0;
  --text-secondary: #b7c5d9;
  --text-placeholder: #6c7d97;
  --bg-hover: rgba(255, 255, 255, 0.1);
  --bg-active: rgba(255, 255, 255, 0.16);
  --bg-layer-1: rgba(255, 255, 255, 0.07);
  --bg-layer-2: rgba(255, 255, 255, 0.05);
  --border-l1: rgba(255, 255, 255, 0.12);
  --border-l2: rgba(255, 255, 255, 0.2);
  --accent-text: #9db9ff;
}

/* Phone portrait: the drawer is capped so a remembered desktop width cannot cover the whole screen
   and leave no scrim to tap. The remembered width still wins whenever it is the smaller one. */
html[data-viewport='phone'] .app-shell.is-overlay-mode :deep(.domain-sidebar) {
  width: min(var(--shell-side-w, 232px), 84vw);
}

/* Narrow-screen sidebar scrim */
.shell-mask {
  position: absolute;
  inset: 0;
  background: var(--bg-scrim);
  z-index: calc(var(--z-sidebar, 30) - 1);
}

/* Scrollbar */
.shell-content::-webkit-scrollbar {
  width: 8px;
}
.shell-content::-webkit-scrollbar-thumb {
  background: var(--scrollbar-thumb, #cdd5e2);
  border-radius: var(--radius-xs);
}
</style>
