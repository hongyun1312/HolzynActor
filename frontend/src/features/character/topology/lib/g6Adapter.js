/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * G6 canvas adapter: translate workbench models into G6 v5 data and styles.
 * Pure functions keep color and label rules testable. Visual encoding: color means
 * circle or relationship type, size means importance, width means strength and opacity
 * means freshness; edge labels appear on demand.
 */

import {
  colorForCluster,
  colorForType,
  edgeWidthOf,
  freshnessOpacity,
  nodeSizeOf
} from './relationPalette.js'
import { CANVAS_FONT } from '../../../../shared/canvasFont.js'
import { t } from '@/i18n'
import { relationStateLabel } from './topologyLabels.js'

/** Edge label modes selectable from the toolbar. */
export const EDGE_LABEL_MODE = {
  /** Show all labels when edge count is at or below the smart limit. */
  SMART: 'smart',
  /** Always show labels. */
  ALL: 'all',
  /** Show labels for selected or hovered edges. */
  SELECTED: 'selected',
  /** Never show labels. */
  NONE: 'none'
}

/** Smart-mode threshold above which labels would overlap. */
export const SMART_EDGE_LIMIT = 24

/** LOD threshold: above this node count only important or high-degree nodes keep labels. */
export const LOD_NODE_LIMIT = 70

/**
 * Build G6 graph data from normalized nodes, edges, positions, circles and theme.
 */
export function buildCanvasData(input) {
  const { nodes = [], edges = [], positions = {}, clusterOf = {}, clusters = [], degree = {}, theme } = input
  const clusterById = new Map(clusters.map((c) => [c.id, c]))

  const g6Nodes = nodes.map((n) => {
    const cid = clusterOf[n.id]
    const cluster = clusterById.get(cid) || null
    const color = cluster ? colorForCluster(cluster) : theme.accent
    const p = positions[n.id] || { x: 0, y: 0 }
    return {
      id: n.id,
      data: {
        node: n,
        clusterId: cid || null,
        clusterLabel: cluster ? cluster.label : '',
        clusterType: cluster ? cluster.type : 'unknown',
        color,
        degree: degree[n.id] || 0
      },
      // Positions live on data.style; G6 v5 reads datum.style.x/y for layout and hulls.
      style: { x: p.x, y: p.y }
    }
  })

  const g6Edges = edges.map((e) => ({
    id: e.id,
    source: e.source,
    target: e.target,
    data: { edge: e, color: colorForType(e.relationType) }
  }))

  // Hulls only for circles with two or more positioned members.
  const hulls = clusters
    .filter((c) => c.members.filter((id) => positions[id]).length >= 2)
    .map((c) => ({
      id: c.id,
      members: c.members.filter((id) => positions[id]),
      label: c.label,
      typeLabel: c.typeLabel || '',
      color: colorForCluster(c),
      size: c.size
    }))

  return { nodes: g6Nodes, edges: g6Edges, hulls }
}

/**
 * Node style callback factory. Theme, visibleLabel and degree come from the canvas.
 */
export function createNodeStyle(ctx) {
  const theme = ctx.theme
  const visibleLabel = ctx.visibleLabel || (() => true)
  /** Nebula mode: bright core with same-color glow, no spikes or hard edges. */
  const sky = !!ctx.sky
  const s = theme.sky
  return function nodeStyle(datum) {
    const d = datum.data || {}
    const node = d.node || {}
    const color = d.color || theme.accent
    const size = nodeSizeOf(node, d.degree || 0)
    const ghost = node.kind === 'ghost'
    const showLabel = visibleLabel(datum.id)
    const badges = []
    if (node.isProtagonist) {
      badges.push({
        text: t('character.topology.node.protagonist'),
        placement: 'right-top',
        background: true,
        backgroundFill: theme.accent,
        backgroundRadius: 3,
        fill: '#ffffff',
        fontSize: CANVAS_FONT.caption,
        padding: [1, 3]
      })
    }
    if (ghost) {
      badges.push({
        text: t('character.topology.node.ghost'),
        placement: 'right-top',
        background: true,
        backgroundFill: theme.textPlaceholder,
        backgroundRadius: 3,
        fill: '#ffffff',
        fontSize: CANVAS_FONT.caption,
        padding: [1, 3]
      })
    }
    if (sky) {
      // Nebula nodes draw smaller than their hit area so the sky stays airy.
      const glow = ghost ? s.ghostRing : s.nodeGlow(color)
      const dot = Math.max(8, size * 0.86)
      return {
        size: dot,
        fill: ghost ? s.ghostFill : s.nodeFill(color),
        stroke: ghost ? s.ghostRing : s.nodeRing(color),
        lineWidth: ghost ? 1 : 0.8,
        lineDash: ghost ? [3, 3] : null,
        shadowColor: glow,
        shadowBlur: Math.max(7, dot * 0.8),
        shadowOffsetX: 0,
        shadowOffsetY: 0,
        // Soft glow comes from shadowBlur and the fill gradient instead of a halo ring.
        halo: false,
        haloStroke: glow,
        haloLineWidth: 0,
        haloOpacity: 0,
        zIndex: node.isProtagonist ? 2 : 1,
        labelText: showLabel ? node.name || '' : '',
        labelPlacement: 'bottom',
        labelOffsetY: Math.round(dot / 2) + 3,
        labelFontSize: CANVAS_FONT.caption,
        labelFontWeight: node.isProtagonist ? 600 : 500,
        labelFill: ghost ? s.ghostRing : s.label,
        labelBackground: true,
        labelBackgroundFill: s.labelBg,
        labelBackgroundRadius: 6,
        labelPadding: [1, 5],
        opacity: 1,
        labelOpacity: 1,
        badges
      }
    }
    return {
      size,
      fill: ghost ? theme.ghostFill : theme.nodeFill(color),
      stroke: ghost ? theme.ghostStroke : theme.nodeStroke(color),
      lineWidth: node.isProtagonist ? 3 : 2,
      lineDash: ghost ? [4, 2] : null,
      // Protagonists keep an extra halo so they stay visible when zoomed out.
      halo: !!node.isProtagonist,
      haloStroke: theme.protagonistHalo,
      haloLineWidth: 8,
      haloOpacity: node.isProtagonist ? 0.18 : 0,
      zIndex: node.isProtagonist ? 2 : 1,
      // Labels sit below nodes with a translucent background for readability.
      labelText: showLabel ? node.name || '' : '',
      labelPlacement: 'bottom',
      labelOffsetY: 3,
      labelFontSize: CANVAS_FONT.caption,
      labelFontWeight: node.isProtagonist ? 600 : 500,
      labelFill: ghost ? theme.textSecondary : theme.textPrimary,
      labelBackground: true,
      labelBackgroundFill: theme.labelBg,
      labelBackgroundRadius: 4,
      labelPadding: [1, 4],
      // Declare state-related properties in the base style; G6 v5.1.1 does not
      // reset properties that existed only in a state style.
      opacity: 1,
      labelOpacity: 1,
      // Explicitly clear shadow properties that only nebula nodes use.
      shadowColor: 'transparent',
      shadowBlur: 0,
      shadowOffsetX: 0,
      shadowOffsetY: 0,
      badges
    }
  }
}

/**
 * Edge style callback factory. showLabel decides whether an edge label is visible;
 * nowMs anchors freshness.
 */
export function createEdgeStyle(ctx) {
  const theme = ctx.theme
  const showLabel = ctx.showLabel || (() => false)
  const nowMs = ctx.nowMs || Date.now()
  /** Nebula mode draws relationships as faint light threads with small arrows. */
  const sky = !!ctx.sky
  const s = theme.sky
  return function edgeStyle(datum) {
    const d = datum.data || {}
    const edge = d.edge || {}
    const color = d.color || theme.accent
    const label = showLabel(datum.id)
    if (sky) {
      const baseWidth = edge.width || edgeWidthOf(edge.affinity, edge.trust)
      const fresh = edge.opacity == null ? freshnessOpacity(edge.lastInteractionAt, nowMs) : edge.opacity
      return {
        stroke: s.edge(color),
        lineWidth: Math.max(0.6, baseWidth * 0.55),
        opacity: Math.min(1, fresh * 0.95),
        lineDash: null,
        // Keep small arrows so direction stays readable.
        startArrow: !!edge.bidirectional,
        startArrowSize: 4,
        endArrow: true,
        endArrowSize: 4,
        zIndex: 0,
        labelText: label ? edge.relationType || '' : '',
        labelFontSize: CANVAS_FONT.caption,
        labelFill: s.label,
        labelFontWeight: 500,
        labelBackground: true,
        labelBackgroundFill: s.edgeLabelBg,
        labelBackgroundRadius: 4,
        labelPadding: [1.5, 5],
        labelPlacement: 'center',
        labelAutoRotate: false,
        labelOffsetX: 0,
        labelOffsetY: 0
      }
    }
    return {
      stroke: color,
      lineWidth: edge.width || edgeWidthOf(edge.affinity, edge.trust),
      opacity: edge.opacity == null ? freshnessOpacity(edge.lastInteractionAt, nowMs) : edge.opacity,
      lineDash: null,
      // Arrowheads express direction; bidirectional edges use both ends.
      startArrow: !!edge.bidirectional,
      startArrowSize: 7,
      endArrow: true,
      endArrowSize: 7,
      zIndex: 0,
      // Declare state-related properties explicitly; see nodeStyle.
      labelText: label ? edge.relationType || '' : '',
      labelFontSize: CANVAS_FONT.caption,
      labelFill: color,
      labelFontWeight: 500,
      labelBackground: true,
      labelBackgroundFill: theme.edgeLabelBg,
      labelBackgroundRadius: 3,
      labelPadding: [1.5, 5],
      labelPlacement: 'center',
      // Keep edge labels horizontal so they stay readable on diagonal edges.
      labelAutoRotate: false,
      labelOffsetX: 0,
      labelOffsetY: 0
    }
  }
}

/** Base halo width for selected or hovered nebula nodes. */
function skyHaloWidth() {
  return 14
}

/** Node state styles for selection, hover and dimming. */
export function nodeStateStyles(theme, sky = false) {
  if (sky) {
    // Nebula selection brightens the glow; dimming lowers opacity instead of graying.
    return {
      selected: {
        halo: true,
        haloStroke: theme.sky.nodeCore(theme.accent),
        haloLineWidth: Math.round(skyHaloWidth() * 1.9),
        haloOpacity: 0.42,
        stroke: theme.sky.nodeCore(theme.accent),
        lineWidth: 1.4,
        opacity: 1,
        labelOpacity: 1,
        zIndex: 3
      },
      active: {
        halo: true,
        haloStroke: theme.sky.nodeCore(theme.accent),
        haloLineWidth: Math.round(skyHaloWidth() * 1.4),
        haloOpacity: 0.3,
        stroke: theme.sky.nodeCore(theme.accent),
        lineWidth: 1.2,
        opacity: 1,
        labelOpacity: 1
      },
      inactive: {
        // 0.42 keeps the sky context visible while dragging one cloud.
        opacity: 0.42,
        labelOpacity: 0.4,
        zIndex: 0
      },
      highlight: {
        halo: true,
        haloStroke: '#fbbf24',
        haloLineWidth: Math.round(skyHaloWidth() * 1.6),
        haloOpacity: 0.55,
        stroke: '#fbbf24',
        lineWidth: 1.4,
        opacity: 1,
        labelOpacity: 1,
        zIndex: 3
      }
    }
  }
  return {
    selected: {
      halo: true,
      haloStroke: theme.accent,
      haloLineWidth: 16,
      haloOpacity: 0.34,
      stroke: theme.accent,
      lineWidth: 3,
      opacity: 1,
      labelOpacity: 1,
      zIndex: 3
    },
    active: {
      halo: true,
      haloStroke: theme.accent,
      haloLineWidth: 11,
      haloOpacity: 0.26,
      stroke: theme.accent,
      lineWidth: 2.5,
      opacity: 1,
      labelOpacity: 1
    },
    // Inactive nodes stay visible with a gray outline and label instead of fading out.
    inactive: {
      opacity: 1,
      fill: theme.ghostFill,
      stroke: theme.ghostStroke,
      lineWidth: 1,
      labelFill: theme.textPlaceholder,
      labelOpacity: 0.85
    },
    /** Search hit. */
    highlight: {
      halo: true,
      haloStroke: '#f59e0b',
      haloLineWidth: 14,
      haloOpacity: 0.45,
      stroke: '#f59e0b',
      lineWidth: 3,
      opacity: 1,
      labelOpacity: 1,
      zIndex: 3
    }
  }
}

/** Edge state styles, including the nebula variant. */
export function edgeStateStyles(theme, sky = false) {
  if (sky) {
    // Nebula edges brighten on selection instead of thickening.
    return {
      selected: {
        lineWidth: 2.2,
        opacity: 1,
        halo: true,
        haloStroke: theme.sky.nodeCore(theme.accent),
        haloLineWidth: 7,
        haloOpacity: 0.3,
        zIndex: 2,
        labelFontSize: CANVAS_FONT.caption,
        labelBackgroundFill: theme.sky.edgeLabelBg
      },
      active: { lineWidth: 1.6, opacity: 0.95, labelFontSize: CANVAS_FONT.caption },
      inactive: { opacity: 0.06, labelText: '' },
      highlight: { lineWidth: 1.8, opacity: 1, halo: true, haloStroke: '#fbbf24', haloLineWidth: 6, haloOpacity: 0.26 },
      pulse: {
        lineWidth: 2.4,
        opacity: 1,
        halo: true,
        haloStroke: '#fbbf24',
        haloLineWidth: 12,
        haloOpacity: 0.55,
        zIndex: 3,
        labelFontSize: CANVAS_FONT.caption
      }
    }
  }
  return {
    selected: {
      lineWidth: 3.5,
      opacity: 1,
      halo: true,
      haloStroke: theme.accent,
      haloLineWidth: 8,
      haloOpacity: 0.22,
      zIndex: 2,
      labelFontSize: CANVAS_FONT.caption,
      labelBackgroundFill: theme.edgeLabelBg
    },
    active: {
      lineWidth: 3,
      opacity: 1,
      labelFontSize: CANVAS_FONT.caption
    },
    inactive: { opacity: 0.12, labelText: '' },
    /** Edge between search-hit nodes. */
    highlight: { lineWidth: 3, opacity: 1, halo: true, haloStroke: '#f59e0b', haloLineWidth: 6, haloOpacity: 0.2 },
    /** Live event pulse for relationship changes. */
    pulse: {
      lineWidth: 4,
      opacity: 1,
      halo: true,
      haloStroke: '#f59e0b',
      haloLineWidth: 14,
      haloOpacity: 0.5,
      zIndex: 3,
      labelFontSize: CANVAS_FONT.caption
    }
  }
}

/** Whether all edge labels should stay visible for the mode and edge count. */
export function shouldShowAllEdgeLabels({ mode, edgeCount }) {
  if (mode === EDGE_LABEL_MODE.ALL) return true
  if (mode === EDGE_LABEL_MODE.SELECTED || mode === EDGE_LABEL_MODE.NONE) return false
  return edgeCount <= SMART_EDGE_LIMIT
}

/**
 * Label LOD: with many nodes or a zoomed-out view, keep names only for important
 * or highly connected nodes.
 */
export function labelSetOf({ nodes = [], degree = {}, zoomOut = false }) {
  const keep = new Set()
  if (nodes.length <= LOD_NODE_LIMIT && !zoomOut) {
    nodes.forEach((n) => keep.add(n.id))
    return keep
  }
  // Large graphs keep the protagonist, importance >= 4 and the top 12 by degree.
  const ranked = nodes
    .slice()
    .sort((a, b) => (degree[b.id] || 0) - (degree[a.id] || 0) || String(a.id).localeCompare(String(b.id)))
  const top = new Set(ranked.slice(0, 12).map((n) => n.id))
  for (const n of nodes) {
    if (n.isProtagonist || (Number(n.importance) || 0) >= 4 || top.has(n.id)) keep.add(n.id)
  }
  return keep
}

/** Build tooltip HTML for nodes and edges, matching the detail dock's labels. */
export function tooltipOf({ datum, kind }) {
  const d = datum?.data || {}
  if (kind === 'edge') {
    const e = d.edge || {}
    const aff = Number(e.affinity) || 0
    const parts = []
    parts.push(`<div class="tw-title">${esc(e.items?.[0]?.fromName || '')} ⇄ ${esc(e.items?.[0]?.toName || '')}</div>`)
    parts.push(
      `<div class="tw-row"><span class="tw-k">${esc(t('character.topology.manage.relation'))}</span><span class="tw-dot" style="background:${colorForType(e.relationType)}"></span>${esc((e.relationTypes || [e.relationType]).join(' / '))}</div>`
    )
    const state = e.relationState ? relationStateLabel(t, e.relationState) : e.relationStateLabel || ''
    parts.push(
      `<div class="tw-row"><span class="tw-k">${esc(t('character.topology.manage.affinity'))}</span><b>${aff > 0 ? '+' + aff : aff}</b><span class="tw-k">${esc(t('character.topology.manage.trust'))}</span><b>${Number(e.trust) || 0}</b><span class="tw-k">${esc(t('character.topology.edit.state'))}</span>${esc(state)}</div>`
    )
    if (e.bidirectional) parts.push(`<div class="tw-note">${esc(t('character.topology.tooltip.bidirectional'))}</div>`)
    if (e.description)
      parts.push(`<div class="tw-row"><span class="tw-k">${esc(t('character.topology.tooltip.description'))}</span>${esc(e.description)}</div>`)
    parts.push(`<div class="tw-note">${esc(t('character.topology.tooltip.clickEdgeHint'))}</div>`)
    return `<div class="topo-tip">${parts.join('')}</div>`
  }
  const n = d.node || {}
  const parts = [
    `<div class="tw-title">${esc(n.name)}${n.isProtagonist ? `<span class="tw-tag">${esc(t('character.topology.tooltip.protagonist'))}</span>` : ''}</div>`
  ]
  if (n.kind === 'ghost') {
    parts.push(`<div class="tw-note">${esc(t('character.topology.tooltip.ghostNote'))}</div>`)
    return `<div class="topo-tip">${parts.join('')}</div>`
  }
  if (d.clusterLabel)
    parts.push(
      `<div class="tw-row"><span class="tw-k">${esc(t('character.topology.tooltip.cluster'))}</span><span class="tw-dot" style="background:${d.color}"></span>${esc(d.clusterLabel)}</div>`
    )
  if (n.meta?.occupation)
    parts.push(`<div class="tw-row"><span class="tw-k">${esc(t('character.topology.tooltip.occupation'))}</span>${esc(n.meta.occupation)}</div>`)
  if (n.title) parts.push(`<div class="tw-row"><span class="tw-k">${esc(t('character.topology.tooltip.title'))}</span>${esc(n.title)}</div>`)
  parts.push(
    `<div class="tw-row"><span class="tw-k">${esc(t('character.topology.manage.relation'))}</span>${esc(t('character.topology.tooltip.relationshipCount', { count: d.degree || 0 }))}<span class="tw-k">${esc(t('character.topology.tooltip.importance'))}</span>${'★'.repeat(Math.max(0, Number(n.importance) || 0))}</div>`
  )
  parts.push(`<div class="tw-note">${esc(t('character.topology.tooltip.clickNodeHint'))}</div>`)
  return `<div class="topo-tip">${parts.join('')}</div>`
}

/** Escape HTML because tooltips render through innerHTML. */
export function esc(s) {
  return String(s == null ? '' : s).replace(
    /[&<>"']/g,
    (c) =>
      ({
        '&': '&amp;',
        '<': '&lt;',
        '>': '&gt;',
        '"': '&quot;',
        "'": '&#39;'
      })[c]
  )
}
