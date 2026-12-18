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
    SideNav is the presentation layer of the sidebar: no router or data dependency, just rendering
    and events. It collapses the floating-island look and interaction into one implementation shared
    by DomainSidebar, the project domain navigation, and DevSidebar, the developer console, replacing
    three separate sidebars whose styles had drifted apart.

    Layout: a non-scrolling nav, then a scrolling rail of rows, then a fixed foot. The old structure
    put the foot slot inside the scroller, so a 20-row navigation pushed the project status card out
    of view.
  -->
  <nav class="side-nav" :class="{ 'is-icon-only': collapsed }">
    <!-- Scroll area: navigation rows only -->
    <div ref="scrollEl" class="side-scroll">
      <!-- Pinned entries, which belong to no domain and always sit first -->
      <div v-if="pinned && pinned.length" class="side-pinned" data-tour="pinned-nav">
        <a
          v-for="item in pinned"
          :key="item.key"
          class="side-item"
          :class="{ active: item.key === activeKey }"
          :aria-current="item.key === activeKey ? 'page' : null"
          :title="collapsed ? `${item.name}${item.desc ? ' · ' + item.desc : ''}` : ''"
          href="#"
          @click.prevent="$emit('navigate', item)"
          @contextmenu.prevent="$emit('context', $event, item)"
        >
          <el-icon class="side-icon"><HIcon :name="item.icon" /></el-icon>
          <span v-if="!collapsed" class="side-text">
            <span class="side-name">{{ item.name }}</span>
            <!-- The secondary label disambiguates identical names, such as dialogue with the world
                 running versus dialogue with the world frozen. It is set in smaller type and leaves
                 the primary name alone, so the existing positional memory still holds. -->
            <em v-if="item.sub" class="side-sub">{{ item.sub }}</em>
          </span>
        </a>
      </div>

      <!-- Grouped navigation: click a group to fold it, and the group holding the current page opens
           by default. A group with a single entry flattens into one direct link, so a section such as
           Settings does not render a header and a same-named child as two rows. -->
      <div v-for="section in sections" :key="section.key" class="side-section" :class="{ open: isOpen(section.key) }">
        <template v-if="section.items.length === 1">
          <a
            class="side-item"
            :class="{ active: section.items[0].key === activeKey }"
            :aria-current="section.items[0].key === activeKey ? 'page' : null"
            :title="
              collapsed
                ? `${section.items[0].name}${section.items[0].desc ? ' · ' + section.items[0].desc : ''}`
                : section.items[0].desc || section.items[0].name
            "
            href="#"
            @click.prevent="$emit('navigate', section.items[0])"
            @contextmenu.prevent="$emit('context', $event, section.items[0])"
          >
            <el-icon class="side-icon"><HIcon :name="section.items[0].icon || section.icon" /></el-icon>
            <span v-if="!collapsed" class="side-text">
              <span class="side-name">{{ section.items[0].name }}</span>
              <em v-if="section.items[0].sub" class="side-sub">{{ section.items[0].sub }}</em>
            </span>
          </a>
        </template>

        <template v-else>
          <button
            type="button"
            class="side-head"
            :title="collapsed ? section.name : ''"
            :aria-expanded="isOpen(section.key) ? 'true' : 'false'"
            @click="toggle(section.key)"
          >
            <el-icon class="side-icon"><HIcon :name="section.icon" /></el-icon>
            <span v-if="!collapsed" class="side-text">
              <span class="side-name">{{ section.name }}</span>
            </span>
            <!-- The caret is drawn in CSS because ic_public_drawer is a drawer glyph rather than a
                 chevron in the Harmony icon set, and mapping ArrowDown renders three bars instead. -->
            <span v-if="!collapsed" class="side-caret" aria-hidden="true"></span>
          </button>

          <!-- Children stay mounted in the icon rail so they are reachable while expanded or hovered -->
          <div v-show="isOpen(section.key) || collapsed" class="side-children">
            <a
              v-for="child in section.items"
              :key="child.key"
              class="side-item child"
              :class="{ active: child.key === activeKey }"
              :aria-current="child.key === activeKey ? 'page' : null"
              :title="collapsed ? `${child.name}${child.desc ? ' · ' + child.desc : ''}` : child.desc || child.name"
              href="#"
              @click.prevent="$emit('navigate', child)"
              @contextmenu.prevent="$emit('context', $event, child)"
            >
              <el-icon class="side-icon"><HIcon :name="child.icon" /></el-icon>
              <span v-if="!collapsed" class="side-text">
                <span class="side-name">{{ child.name }}</span>
                <em v-if="child.sub" class="side-sub">{{ child.sub }}</em>
              </span>
            </a>
          </div>
        </template>
      </div>
    </div>

    <!-- Foot slot for a project status card or version label, injected by the host and fixed to the
         bottom so it does not scroll away. Without a slot nothing renders, so no empty rule shows. -->
    <div v-if="!collapsed && $slots.foot" class="side-foot">
      <slot name="foot"></slot>
    </div>
  </nav>
</template>

<script setup>
/**
 * Sidebar presentation layer.
 *
 * Renders the pinned entries plus collapsible groups, tracks open state and highlights the current
 * entry, and hands click intent back through the navigate event; the host owns router.push and
 * closing the overlay sidebar.
 *
 * A presentation layer because the project sidebar with its domains and the developer console
 * sidebar are both grouped navigation and had been written twice with diverging styles. Every
 * dimension comes from the --side-* tokens in variables.css, so all three density tiers follow
 * automatically.
 *
 * In the icon-only form the host controls the width through CSS variables, this component hides the
 * labels and degrades names to native title tooltips, avoiding another overlay dependency.
 */
import { nextTick, ref, watch } from 'vue'

const props = defineProps({
  /** Pinned entries: [{ key, name, icon, desc }] */
  pinned: { type: Array, default: () => [] },
  /** Groups: [{ key, name, icon, items: [{ key, name, icon, desc }] }] */
  sections: { type: Array, default: () => [] },
  /** Key of the active entry, derived from the route by the host */
  activeKey: { type: String, default: '' },
  /** Whether the narrow icon rail form applies */
  collapsed: { type: Boolean, default: false }
})
// context carries the event and item of a right-clicked row; the host decides what menu to show,
// because this component presets no business action
defineEmits(['navigate', 'context'])

/** Group open state, all open by default and the active group opened on entry */
const openGroups = ref({})

/** Start with every group open so the first visit shows all features; collapsing by default hurt discoverability */
watch(
  () => props.sections,
  (list) => {
    const next = { ...openGroups.value }
    for (const s of list || []) if (next[s.key] === undefined) next[s.key] = true
    openGroups.value = next
  },
  { immediate: true }
)

/** The group holding the active entry must be open, so the sidebar agrees with a jump from the palette */
watch(
  () => props.activeKey,
  (key) => {
    if (!key) return
    for (const s of props.sections || []) {
      if ((s.items || []).some((i) => i.key === key)) openGroups.value = { ...openGroups.value, [s.key]: true }
    }
  },
  { immediate: true }
)

const isOpen = (key) => !!openGroups.value[key]
function toggle(key) {
  openGroups.value = { ...openGroups.value, [key]: !openGroups.value[key] }
}

/** Scroll container, used to bring the active entry into view when the rows overflow the sidebar */
const scrollEl = ref(null)

/**
 * Scroll the active entry into view.
 *
 * Needed because the rows can overflow the sidebar in a short window, for example 1366x768, and a
 * jump from the palette, a topbar panel or a deep link to a late page such as Settings leaves the
 * highlight off screen, so the user cannot see where they are. It computes against the container's
 * own scrollTop rather than scrollIntoView, which would also scroll the outer container.
 *
 * It only scrolls when the entry really is out of view, snapping to the nearest edge, so an ordinary
 * click on a row never causes an extra jump.
 */
function revealActive() {
  const box = scrollEl.value
  if (!box) return
  const el = box.querySelector('.side-item.active')
  if (!el) return
  const boxRect = box.getBoundingClientRect()
  const elRect = el.getBoundingClientRect()
  if (elRect.top >= boxRect.top && elRect.bottom <= boxRect.bottom) return
  const below = elRect.bottom > boxRect.bottom
  const target = below
    ? box.scrollTop + (elRect.bottom - boxRect.bottom) + 8
    : box.scrollTop + (elRect.top - boxRect.top) - 8
  const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
  box.scrollTo({ top: Math.max(0, target), behavior: reduce ? 'auto' : 'smooth' })
}

/** Realign the view after the active entry or a group's open state changes, once rendering settles */
watch(
  () => [props.activeKey, openGroups.value],
  async () => {
    await nextTick()
    revealActive()
  },
  { immediate: true, deep: true }
)
</script>

<style scoped>
/* The sidebar fills the aside height in two parts: a scrolling rail and a fixed foot.
   Horizontal padding is applied once by the parent through --side-inset and must be equal on both
   sides, so rows must not add a second set of horizontal padding. */
.side-nav {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 0 var(--side-inset, 8px) var(--side-inset, 8px);
  overflow: hidden;
}

/* Scroll area holds the rows only, with the foot slot outside it. The mask fades just the bottom
   12px and the content keeps 14px of trailing padding, so the last row lands outside the fade and
   whatever is visible is always a complete row; only a half row mid-scroll gets softened. */
.side-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  display: flex;
  flex-direction: column;
  padding: var(--space-1, 4px) 0 24px;
  -webkit-mask-image: linear-gradient(to bottom, #000 calc(100% - 20px), transparent 100%);
  mask-image: linear-gradient(to bottom, #000 calc(100% - 20px), transparent 100%);
  /* Native scrollbars are hidden while wheel, trackpad and keyboard scrolling still work, because:
     a native bar eats 6px of content width, leaving 2px on the right against 8px on the left, which
     breaks the equal-padding rule at 720px height where a bar always appears; and a bar appearing or
     disappearing as content length changes, 20 rows in Fusheng against 3 in Dialogue, shifts the
     whole column 6px sideways. The bottom fade above signals overflow and reads cleaner anyway. */
  scrollbar-width: none;
}
.side-scroll::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
}

/* Rows: pinned entries, children and single-entry groups share one specification.
   Height, type size, icon, gap and radius all come from --side-* tokens and follow the density tier,
   so rows on the same level are never taller or tighter than their neighbours. */
.side-item {
  display: flex;
  align-items: center;
  gap: var(--side-gap, 10px);
  flex: none;
  height: var(--side-row-h, 40px);
  padding: 0 var(--side-pad-x, 10px);
  border-radius: var(--side-radius);
  color: var(--text-secondary);
  font-size: var(--fs-subtitle);
  /* 16px, not the 14px of spec §3: 14 measured too small for Chinese labels at 1440, and weight
     alone did not carry the row. Point this at --fs-body to return to the spec number. */
  font-weight: 500;
  line-height: 1.25;
  cursor: pointer;
  transition:
    background var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard);
  white-space: nowrap;
  overflow: hidden;
  user-select: none;
}
.side-item:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
/* Keyboard reachable: the focus ring uses the shared token per WCAG 2.4.7 and 1.4.11 instead of a bare outline */
.side-item:focus-visible,
.side-head:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring-inset, inset 0 0 0 2px var(--accent));
}
/* Current page: accent tint, accent text and an accent bar on the left */
.side-item.active {
  background: var(--accent-soft);
  color: var(--accent-text);
  font-weight: 600;
  position: relative;
}
.side-item.active::before {
  content: '';
  position: absolute;
  left: 3px;
  top: 50%;
  transform: translateY(-50%);
  width: 3px;
  /* The bar is half the row height so it follows a density or row-height change instead of a hard 16px */
  height: calc(var(--side-row-h, 40px) / 2);
  border-radius: var(--radius-xs);
  background: var(--accent);
}
/* Icons carry their own sizes instead of an offset from type: --side-icon for a row, --side-icon-head
   for a group header, --side-icon-rail once the rail collapses to glyphs */
.side-icon {
  font-size: var(--side-icon);
  flex: none;
}
/* Name plus secondary label: the name may truncate, the secondary label may not, because it carries
   the disambiguation and truncating it defeats its purpose. The 8px between them is tighter than the
   icon gap since the secondary label is subordinate to the name. */
.side-text {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  overflow: hidden;
}
.side-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.side-sub {
  flex: none;
  font-style: normal;
  font-size: var(--fs-meta);
  font-weight: 400;
  color: var(--text-tertiary);
  white-space: nowrap;
}

/* A hairline between the pinned entries and the groups separates the main workspace from the domains */
.side-pinned {
  display: flex;
  flex-direction: column;
  gap: var(--side-item-gap, 4px);
  padding-bottom: var(--space-3, 12px);
  margin-bottom: var(--space-3, 12px);
  border-bottom: 1px solid var(--border-l1);
}

/* Group header.
   text-align: left must stay, because a button centres by default and would push the group name to
   the middle of the row, misaligning it against the left-aligned children. */
.side-head {
  display: flex;
  align-items: center;
  gap: var(--side-gap, 10px);
  flex: none;
  width: 100%;
  height: var(--side-group-row-h, 34px);
  padding: 0 var(--side-pad-x, 10px);
  background: none;
  border: none;
  border-radius: var(--side-radius);
  color: var(--text-secondary);
  font-family: inherit; /* A button does not inherit the font, and omitting this falls back to the system Chinese font inside HarmonyOS text */
  font-size: var(--fs-body-sm);
  font-weight: 600;
  letter-spacing: 0.02em;
  text-align: left;
  cursor: pointer;
  transition:
    background var(--duration-hover) var(--ease-standard),
    color var(--duration-hover) var(--ease-standard);
}
.side-head:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
/* Group header icons follow the header size, not the row size, or a 13px icon looks oversized next to 12px text */
.side-head .side-icon {
  font-size: var(--side-icon-head);
}
.side-caret {
  margin-left: auto;
  flex: none;
  width: 6px;
  height: 6px;
  border-right: 1.6px solid currentColor;
  border-bottom: 1.6px solid currentColor;
  transform: rotate(45deg);
  transform-origin: center;
  transition: transform var(--duration-control) var(--ease-standard);
  opacity: 0.5;
}
.side-head:hover .side-caret {
  opacity: 0.85;
}
.side-section.open .side-caret {
  transform: rotate(-135deg);
}

/* Children indent one level through --side-indent, which reads as group then item; there is no second level */
.side-children {
  display: flex;
  flex-direction: column;
  gap: var(--side-item-gap, 4px);
  margin-top: var(--side-item-gap, 4px);
}
.side-item.child {
  padding-left: calc(var(--side-pad-x, 10px) + var(--side-indent, 16px));
}
/* Groups are spaced wider than the items inside them: --side-group-gap between groups, --side-item-gap within */
.side-section + .side-section {
  margin-top: var(--side-group-gap, 18px);
}

/* Icon rail: icons centred, padding and indent dropped, and icons enlarged to stay recognisable without labels */
.is-icon-only .side-item,
.is-icon-only .side-head {
  justify-content: center;
  padding: 0;
  gap: 0;
}
.is-icon-only .side-icon,
.is-icon-only .side-head .side-icon {
  font-size: var(--side-icon-rail);
}
.is-icon-only .side-caret {
  display: none;
}
.is-icon-only .side-item.child {
  padding-left: 0;
}

/* Foot slot: fixed to the sidebar bottom and never scrolled by the rail */
.side-foot {
  flex: none;
  padding: var(--space-3, 12px) var(--side-pad-x, 10px) 0;
  border-top: 1px solid var(--border-l1);
}

/* Scrollbar styling is handled by the hiding rules on .side-scroll above */
</style>
