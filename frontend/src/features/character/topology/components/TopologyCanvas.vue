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

  TopologyCanvas: the relationship workbench canvas layer built on AntV G6 v5.
  Renders supplied graph data and positions and emits interactions; data sourcing,
  layout choice and selection details stay in the outer workbench.
-->
<template>
  <div
    ref="rootRef"
    class="topo-canvas"
    :class="[variant, { 'is-empty': !hasNodes, 'is-sky': sky }]"
    :style="sky ? { background: theme.sky.base } : null"
  >
    <!--
       Nebula backdrop for the nebula layout, drawn below the G6 canvas so it follows the
       camera and can be combined with the graph on PNG export.
    -->
    <canvas v-show="sky && hasNodes" ref="skyRef" class="topo-canvas__sky" aria-hidden="true"></canvas>
    <div ref="stageRef" class="topo-canvas__stage"></div>

    <!--
      Minimap: an outer element owns positioning because the G6 minimap plugin writes
      position: relative onto its container.
    -->
    <div v-show="showMinimap && hasNodes" class="topo-canvas__minimap-slot">
      <div ref="minimapRef" class="topo-canvas__minimap"></div>
    </div>

    <!-- Empty hint inside the canvas when filters match nothing -->
    <div v-if="!hasNodes" class="topo-canvas__blank">
      <slot name="empty"></slot>
    </div>
  </div>
</template>

<script setup>
/**
 * Relationship canvas. Props drive rendering and events report interactions; instance
 * lifecycle and data diffing stay internal. Style-only updates redraw, position changes
 * animate, and only node-set or theme changes rebuild the canvas.
 */
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import { buildCanvasData } from '../lib/g6Adapter.js'
import { createTopologyGraph } from '../lib/topologyGraph.js'
import { createTopologyLayout, worldToStage } from '../lib/topologyLayout.js'
import { createTopologyInteractions } from '../lib/topologyInteractions.js'
import { seededRandom, hashString } from '../lib/deterministicLayout.js'
import { alphaColor } from '../lib/topologyTheme.js'

const { t } = useI18n()

const props = defineProps({
  /** Visible nodes after filtering, in normalizeGraph shape. */
  nodes: { type: Array, default: () => [] },
  /** Visible edges after bidirectional merging. */
  edges: { type: Array, default: () => [] },
  /** Deterministic positions: character id to {x,y}. */
  positions: { type: Object, default: () => ({}) },
  /** Circles with type, label and typeLabel. */
  clusters: { type: Array, default: () => [] },
  /** Character id to circle id. */
  clusterOf: { type: Object, default: () => ({}) },
  /** Character id to degree. */
  degree: { type: Object, default: () => ({}) },
  /** Theme tokens from topologyTheme.buildTheme. */
  theme: { type: Object, required: true },
  /** Selected node id; empty when none. */
  selectedNodeId: { type: String, default: '' },
  /** Selected edge id; empty when none. */
  selectedEdgeId: { type: String, default: '' },
  /** Hovered edge id from the detail dock. */
  hoverEdgeId: { type: String, default: '' },
  /** Node ids matching the search. */
  highlightIds: { type: Array, default: () => [] },
  /** Whether to draw circle hulls. */
  showHulls: { type: Boolean, default: true },
  /** Edge label mode. */
  showEdgeLabels: { type: String, default: 'smart' },
  /** Whether to show the minimap. */
  showMinimap: { type: Boolean, default: true },
  /** Whether to show the dot grid. */
  showGrid: { type: Boolean, default: true },
  /** Whether nodes can be dragged freely. */
  draggable: { type: Boolean, default: false },
  /**
   * Overlay insets in pixels so fitView centers the graph in the uncovered area.
   */
  insets: {
    type: Object,
    default: () => ({ top: 100, left: 24, right: 24, bottom: 44 })
  },
  /** page fills the page; tab is embedded in the character page. */
  variant: { type: String, default: 'page' },
  /**
   * Minimum zoom for fitView (0 means no limit); fitAll ignores it and shows the whole graph.
   */
  minFitZoom: { type: Number, default: 0 },
  /**
   * Nebula layout mode: night-sky backdrop, glowing particles and drag attraction.
   */
  sky: { type: Boolean, default: false },
  /**
   * Nebula clouds: centroids and radii in world coordinates, derived from layout clusters.
   */
  clouds: { type: Array, default: () => [] }
})

const emit = defineEmits([
  'node-click', 'edge-click', 'blank-click',
  'node-menu', 'edge-menu', 'blank-menu',
  'node-dblclick', 'viewport-change', 'ready'
])

const rootRef = ref(null)
const stageRef = ref(null)
const minimapRef = ref(null)
const skyRef = ref(null)

const hasNodes = computed(() => props.nodes.length > 0)

// Layered assembly: layout, interactions, canvas

/**
 * Lazy canvas access for layers that run after initialization.
 */
function currentGraph() {
  return graphLayer.getGraph()
}

const layout = createTopologyLayout({ props, stageRef, getGraph: currentGraph })
const interactions = createTopologyInteractions({ props, getGraph: currentGraph })
const graphLayer = createTopologyGraph({
  props, emit, stageRef, minimapRef, layout, interactions, scheduleSky
})

// Nebula backdrop

/** Size, theme and cloud fingerprint from the last draw. */
let skySig = ''
/** Coalesces viewport redraws to one per frame. */
let skyRaf = 0

/**
 * Draw the nebula backdrop: sky gradient, distant clouds, data clouds following the
 * camera, stardust and a vignette.
 */
function paintSky() {
  const cv = skyRef.value
  const el = stageRef.value
  if (!cv || !el) return
  const w = el.clientWidth || 0
  const h = el.clientHeight || 0
  if (w < 20 || h < 20) return
  const dpr = Math.min(2, window.devicePixelRatio || 1)
  const pw = Math.round(w * dpr)
  const ph = Math.round(h * dpr)
  if (cv.width !== pw || cv.height !== ph) {
    cv.width = pw
    cv.height = ph
  }
  cv.style.width = `${w}px`
  cv.style.height = `${h}px`
  const ctx = cv.getContext('2d')
  if (!ctx) return
  const s = props.theme.sky
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  ctx.clearRect(0, 0, w, h)

  // Sky gradient
  const base = ctx.createLinearGradient(0, 0, w * 0.12, h)
  base.addColorStop(0, s.top)
  base.addColorStop(0.58, s.base)
  base.addColorStop(1, s.bottom)
  ctx.fillStyle = base
  ctx.fillRect(0, 0, w, h)

  // Stable stardust seed
  const rand = seededRandom(hashString(props.nodes.map(n => n.id).sort().join('|') + '#' + props.clouds.length))

  // Distant clouds: color depth only
  for (let i = 0; i < 3; i++) {
    const cx = w * (0.14 + rand() * 0.72)
    const cy = h * (0.12 + rand() * 0.72)
    const r = Math.max(w, h) * (0.34 + rand() * 0.26)
    const tone = s.clouds[i % s.clouds.length]
    const g = ctx.createRadialGradient(cx, cy, 0, cx, cy, r)
    g.addColorStop(0, `rgba(${tone}, ${s.cloudAlpha})`)
    g.addColorStop(0.55, `rgba(${tone}, ${s.cloudAlpha * 0.34})`)
    g.addColorStop(1, `rgba(${tone}, 0)`)
    ctx.fillStyle = g
    ctx.fillRect(cx - r, cy - r, r * 2, r * 2)
  }

  // Cluster clouds: world coordinates projected to the stage
  if (props.clouds.length && graphLayer.isAlive()) {
    const g6 = graphLayer.getGraph()
    const zoom = g6.getZoom()
    const pos = g6.getPosition()
    for (const c of props.clouds) {
      if (!c || !c.color) continue
      const [px, py] = worldToStage({ x: c.x || 0, y: c.y || 0 }, zoom, pos)
      const r = Math.max(28, (c.radius || 60) * zoom * 1.55)
      if (px + r < -60 || px - r > w + 60 || py + r < -60 || py - r > h + 60) continue
      const g = ctx.createRadialGradient(px, py, 0, px, py, r)
      g.addColorStop(0, alphaColor(c.color, props.theme.isDark ? 0.24 : 0.19))
      g.addColorStop(0.5, alphaColor(c.color, props.theme.isDark ? 0.12 : 0.09))
      g.addColorStop(1, alphaColor(c.color, 0))
      ctx.fillStyle = g
      ctx.fillRect(px - r, py - r, r * 2, r * 2)
    }
  }

  // Stardust density follows area; brightness follows a power law
  const count = Math.max(40, Math.min(260, Math.round((w * h) / 5200)))
  for (let i = 0; i < count; i++) {
    const x = rand() * w
    const y = rand() * h
    const t = rand()
    const r = 0.35 + t * t * 1.5
    const a = (0.14 + rand() * 0.62) * s.dustAlpha
    ctx.beginPath()
    ctx.fillStyle = `rgba(${s.dust}, ${a.toFixed(3)})`
    ctx.arc(x, y, r, 0, Math.PI * 2)
    ctx.fill()
  }

  // Vignette
  const vg = ctx.createRadialGradient(w / 2, h / 2, Math.min(w, h) * 0.32, w / 2, h / 2, Math.max(w, h) * 0.8)
  vg.addColorStop(0, 'rgba(0,0,0,0)')
  vg.addColorStop(1, props.theme.isDark ? 'rgba(0,0,0,.46)' : 'rgba(120,140,170,.16)')
  ctx.fillStyle = vg
  ctx.fillRect(0, 0, w, h)
}

/** Redraw when size, theme or clouds change. */
function syncSky() {
  if (!props.sky) return
  const el = stageRef.value
  if (!el) return
  const sig = [
    el.clientWidth, el.clientHeight,
    props.theme.isDark ? 'd' : 'l',
    props.nodes.length,
    props.clouds.map(c => `${c.id}:${Math.round(c.radius || 0)}`).join(',')
  ].join('|')
  if (sig === skySig) return
  skySig = sig
  paintSky()
}

/** Redraw clouds on the next frame after viewport changes. */
function scheduleSky() {
  if (!props.sky || skyRaf) return
  skyRaf = window.requestAnimationFrame(() => {
    skyRaf = 0
    paintSky()
  })
}

// Data synchronization

/**
 * Serialize syncs: watchers in one tick can queue several updates, and each must wait
 * for the previous sync to finish before drawing.
 */
let syncChain = Promise.resolve()

/**
 * Sync data, choosing between a rebuild and an animated move.
 */
function sync(opts = {}) {
  syncChain = syncChain.then(() => syncNow(opts)).catch((err) => {
    // Log and continue so one failed sync does not block the queue.
    if (import.meta.env.DEV) console.error('[topology] sync failed', err)
  })
  return syncChain
}

/**
 * Actual sync implementation, called serially by sync.
 */
async function syncNow(opts = {}) {
  if (!hasNodes.value) {
    graphLayer.destroy()
    return
  }
  if (!stageRef.value) return
  const data = buildCanvasData({
    nodes: props.nodes,
    edges: props.edges,
    positions: props.positions,
    clusterOf: props.clusterOf,
    clusters: props.clusters,
    degree: props.degree,
    theme: props.theme
  })

  if (!graphLayer.isAlive()) {
    if (!(await graphLayer.createGraph(data))) return
    await layout.fitView(false)
    await interactions.applyStates()
    // Dev-only hook for verification scripts that inspect zoom and element bounds.
    if (import.meta.env.DEV) window.__holzynTopo = graphLayer.getGraph()
    syncSky()
    emit('ready')
    return
  }

  // Size, plugins, rebuild or move, styles, viewport
  await graphLayer.applyData(data, opts)
  if (opts.fit) await layout.fitView(true)
  await interactions.applyStates()
  // Redraw the cloud layer with the current visible nodes.
  syncSky()
}

// Export
/** Decode a data URL into an image for export composition. */
function loadImage(src) {
  return new Promise((resolve, reject) => {
    const img = new Image()
    img.onload = () => resolve(img)
    img.onerror = () => reject(new Error(t('character.topology.page.imageDecodeFailed')))
    img.src = src
  })
}

/**
 * Export the current canvas as a PNG data URL. Nebula mode composites the backdrop
 * with the visible graph.
 */
async function exportPNG() {
  if (!graphLayer.isAlive()) return ''
  if (!props.sky) return graphLayer.snapshot('overall')
  const shot = await graphLayer.snapshot('viewport')
  if (!shot) return ''
  try {
    const img = await loadImage(shot)
    const cv = document.createElement('canvas')
    cv.width = img.width || (skyRef.value ? skyRef.value.width : 1200)
    cv.height = img.height || (skyRef.value ? skyRef.value.height : 800)
    const ctx = cv.getContext('2d')
    if (!ctx) return shot
    if (skyRef.value && skyRef.value.width) ctx.drawImage(skyRef.value, 0, 0, cv.width, cv.height)
    ctx.drawImage(img, 0, 0, cv.width, cv.height)
    return cv.toDataURL('image/png')
  } catch {
    return ''
  }
}

// Lifecycle and reactive bridges
/** Rebuild when the theme changes because styles are baked into the instance. */
watch(() => props.theme, () => {
  graphLayer.destroy()
  skySig = ''
  void nextTick(() => sync({ fit: true }))
})

/** Toggle nebula mode: redraw the backdrop and stop attraction. */
watch(() => props.sky, () => {
  interactions.resetPull(false)
  skySig = ''
  void nextTick(() => sync({ fit: false }))
})

/** Redraw clouds when their geometry changes. */
watch(() => props.clouds, () => {
  skySig = ''
  syncSky()
})

/** Data, positions and circles decide between rebuild and move. */
watch(
  [() => props.nodes, () => props.edges, () => props.clusters, () => props.positions],
  ([, , , newPos], [, , , oldPos]) => {
    const animated = !!newPos && !!oldPos && newPos !== oldPos && props.nodes.length > 0
    // Reset attraction before positions change.
    if (animated) interactions.resetPull(false)
    void sync({ animate: animated })
  }
)

/** Style options: edge labels, LOD, hulls, minimap and grid. */
watch(
  [() => props.showEdgeLabels, () => props.showHulls, () => props.showMinimap, () => props.showGrid],
  () => { void sync({ animate: false }) }
)

/** Interaction states only restyle elements, keeping selection immediate. */
watch([() => props.selectedNodeId, () => props.selectedEdgeId, () => props.hoverEdgeId, () => props.highlightIds], () => {
  void interactions.applyStates()
})

/**
 * Dragging is always enabled as a behavior and gated by an enable predicate.
 */

/** Recenter after inset changes without resetting the user's zoom. */
watch(() => props.insets, () => { void layout.recenterToSafeArea(true) })

let resizeObserver = null

onMounted(async () => {
  await nextTick()
  await sync({ fit: true })
  syncSky()
  if (stageRef.value) {
    resizeObserver = new ResizeObserver(() => {
      layout.syncSize()
      syncSky()
      void layout.fitViewIfOverflow()
    })
    resizeObserver.observe(stageRef.value)
  }
})

onBeforeUnmount(() => {
  if (resizeObserver) { resizeObserver.disconnect(); resizeObserver = null }
  if (skyRaf) { window.cancelAnimationFrame(skyRaf); skyRaf = 0 }
  // Stop attraction, clear timers, then destroy the instance once.
  interactions.dispose()
  graphLayer.destroy()
})

defineExpose({
  fitView: layout.fitView, fitAll: layout.fitAll, zoomTo: layout.zoomTo, zoomBy: layout.zoomBy,
  getZoom: layout.getZoom, focusNode: layout.focusNode, flashEdges: interactions.flashEdges,
  exportPNG, applyStates: interactions.applyStates, recenterToSafeArea: layout.recenterToSafeArea
})
</script>

<style scoped>
.topo-canvas {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 0;
  background: var(--bg-layer-1);
  overflow: hidden;
}
/* Page variant fills the shell; the shell owns the corners. */
.topo-canvas.page { border-radius: 0; }
/* Tab variant keeps the card appearance. */
.topo-canvas.tab {
  min-height: 380px;
  max-height: 720px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
}
.topo-canvas__stage { width: 100%; height: 100%; position: relative; z-index: 1; }
.topo-canvas.tab .topo-canvas__stage { height: 100%; min-height: 380px; }

/* Nebula backdrop below the transparent G6 canvas, reused for PNG export. */
.topo-canvas__sky {
  position: absolute;
  inset: 0;
  display: block;
  z-index: 0;
  pointer-events: none;
}

/* Minimap overlay; the outer shell owns position and appearance. */
.topo-canvas__minimap-slot {
  position: absolute;
  right: 12px;
  bottom: 12px;
  width: 164px;
  height: 110px;
  box-sizing: border-box;
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--bg-layer-1) 88%, transparent);
  backdrop-filter: blur(6px);
  box-shadow: var(--shadow-lv2);
  overflow: hidden;
  z-index: 6;
}
.topo-canvas__minimap {
  width: 162px;
  height: 108px;
}

.topo-canvas__blank {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 4;
  pointer-events: none;
}
</style>

<style>
/* Unscoped: G6 tooltips are injected outside the component scope. */
.topo-tip {
  font-size: var(--fs-meta);
  line-height: 1.65;
  color: var(--text-primary);
  max-width: 280px;
  word-break: break-word;
}
.topo-tip .tw-title { font-weight: 600; margin-bottom: 3px; }
.topo-tip .tw-row { display: flex; gap: 6px; align-items: baseline; flex-wrap: wrap; }
.topo-tip .tw-k { color: var(--text-tertiary); flex-shrink: 0; }
.topo-tip .tw-dot { width: 8px; height: 8px; border-radius: var(--radius-circle); display: inline-block; align-self: center; }
.topo-tip .tw-note { color: var(--text-secondary); font-size: var(--fs-body-sm); margin-top: 3px; }
.topo-tip .tw-tag {
  margin-left: 6px;
  font-size: var(--fs-meta);
  color: #fff;
  background: var(--accent);
  border-radius: var(--radius-xs);
  padding: 0 4px;
  font-weight: 500;
}
</style>
