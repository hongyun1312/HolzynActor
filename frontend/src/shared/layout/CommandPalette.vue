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
    Command palette (Ctrl+K), the single keyboard-driven entry point.
    Merges three sources: shell system commands registered by AppShell, commands that feature pages
    register on mount, and global search hits (characters, memory, events). The tavern layout has no
    palette at all, only scattered hotkeys; this exists because the app has many deep pages.
  -->
  <teleport to="body">
    <transition name="cmdk-fade">
      <div v-if="visible" class="cmdk-mask" @click.self="close">
        <div class="cmdk" role="dialog" :aria-label="t('shell.palette.title')">
          <div class="cmdk-inputrow">
            <el-icon :size="16"><HIcon name="Search" /></el-icon>
            <input
              ref="inputRef"
              v-model="keyword"
              class="cmdk-input"
              :placeholder="t('shell.palette.placeholder')"
              @keydown.down.prevent="move(1)"
              @keydown.up.prevent="move(-1)"
              @keydown.enter.prevent="runActive"
              @keydown.esc.stop.prevent="close"
            />
            <kbd class="cmdk-kbd">Esc</kbd>
          </div>

          <div v-if="searching" class="cmdk-searching">{{ t('shell.palette.searching') }}</div>

          <div v-if="!allItems.length" class="cmdk-empty">
            {{ t('shell.palette.empty') }}
            <span class="cmdk-empty-hint">{{ t('shell.palette.emptyHint') }}</span>
          </div>

          <div v-else class="cmdk-list">
            <template v-for="grp in grouped" :key="grp.name">
              <div class="cmdk-group">{{ grp.name }}</div>
              <button
                v-for="item in grp.items"
                :key="item.id"
                class="cmdk-item"
                :class="{ active: item.id === activeId, 'is-search': !!item.navRoute }"
                @mouseenter="activeId = item.id"
                @click="run(item)"
              >
                <el-icon class="cmdk-item-icon" :size="15"><HIcon :name="item.icon || 'ic_public_file'" /></el-icon>
                <SpotlightPill class="cmdk-item-title" :text="item.title" :keyword="keyword" />
                <SpotlightPill
                  v-if="item.hint"
                  class="cmdk-item-hint"
                  :text="item.hint"
                  :keyword="keyword"
                  :max-length="72"
                />
                <kbd v-if="item.hotkey" class="cmdk-kbd">{{ item.hotkey }}</kbd>
              </button>
            </template>
          </div>

          <div v-if="searchError" class="cmdk-search-error">{{ t('shell.palette.searchError') }}</div>

          <div class="cmdk-foot">
            <span><kbd class="cmdk-kbd">↑</kbd><kbd class="cmdk-kbd">↓</kbd> {{ t('shell.palette.move') }}</span>
            <span><kbd class="cmdk-kbd">Enter</kbd> {{ t('shell.palette.run') }}</span>
            <span><kbd class="cmdk-kbd">Esc</kbd> {{ t('shell.palette.close') }}</span>
            <span class="cmdk-foot-right">{{ countLabel }}</span>
          </div>
        </div>
      </div>
    </transition>
  </teleport>
</template>

<script setup>
/**
 * Command palette.
 *
 * Renders the grouped result of filterCommands with keyboard navigation and delegates execution to
 * executeCommand, which isolates failures so one broken command cannot take the palette down.
 *
 * Keys: down and up move with wraparound, Enter runs, Escape closes. Every key is prevented so the
 * page underneath sees nothing; AppShell owns layered Escape handling and this component consumes it
 * first while open.
 */
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useLayoutStore } from '@/shared/store/layout'
import { fetchGlobalSearch } from '@/shared/api'
import SpotlightPill from '@/shared/components/SpotlightPill.vue'
import { filterCommands, executeCommand } from './commandRegistry'
import { t } from '@/i18n'

const layout = useLayoutStore()
const router = useRouter()
const route = useRoute()
const visible = computed(() => layout.commandOpen)

const keyword = ref('')
const activeId = ref('')
const inputRef = ref(null)

/** Filtered commands; an empty keyword lists everything, capped at 40 */
const flat = computed(() => filterCommands(keyword.value, 40))

/**
 * Server-side search results, which cover paged data the frontend has not loaded.
 * Results are merged into one list rather than kept apart: commands first because the user is
 * usually hunting for an entry, then search hits in their own group. Arrow keys and Enter walk the
 * merged list so there is never a second focus.
 */
const searchGroups = ref([])
const searching = ref(false)
const searchError = ref(false)
/** Request token: stale responses are dropped so a slow reply cannot overwrite a newer result */
let searchToken = 0
let searchTimer = null

/** Search hit to palette item; icons are picked from registered names so none render blank */
const SEARCH_ICONS = {
  character: 'User',
  location: 'Location',
  event: 'Clock',
  knowledge: 'Reading',
  project: 'Document'
}

const searchItems = computed(() => searchGroups.value.flatMap((g) => g.items))

/** Merged list: commands first, search hits after, which also sets the arrow key order */
const allItems = computed(() => [...flat.value, ...searchItems.value])

/** Group by the group label while preserving score order, so items stay relevance-ordered inside a group */
const grouped = computed(() => {
  const map = new Map()
  for (const c of allItems.value) {
    const g = c.group || t('shell.palette.other')
    if (!map.has(g)) map.set(g, [])
    map.get(g).push(c)
  }
  return [...map.entries()].map(([name, items]) => ({ name, items }))
})

/** Footer summary: command count plus result count when a search contributed hits */
const countLabel = computed(() => {
  const base = t('shell.palette.count', { n: flat.value.length })
  return searchItems.value.length ? `${base} ${t('shell.palette.results', { n: searchItems.value.length })}` : base
})

/** Current project id; without one there is nothing to search because the endpoint aggregates per project */
const projectId = computed(() => {
  const m = route.path.match(/^\/world\/(\d+)/)
  return m ? m[1] : null
})

/**
 * Schedule a server search, debounced by 250ms. An empty or too-short keyword, or no project
 * context, clears the results instead of querying.
 */
function scheduleSearch(q) {
  if (searchTimer) {
    clearTimeout(searchTimer)
    searchTimer = null
  }
  const kw = (q || '').trim()
  if (!kw || !projectId.value) {
    searchGroups.value = []
    searching.value = false
    searchError.value = false
    return
  }
  searching.value = true
  searchError.value = false
  searchTimer = setTimeout(async () => {
    const token = ++searchToken
    try {
      const res = await fetchGlobalSearch(projectId.value, { q: kw, limit: 16 })
      if (token !== searchToken) return
      searchGroups.value = (res?.groups || []).map((g) => ({
        name: t('shell.palette.searchGroup', { label: g.label }),
        items: (g.items || []).map((h) => ({
          id: `search:${h.type}:${h.id}`,
          title: h.title || t('shell.palette.untitled'),
          hint: [h.meta, h.snippet].filter(Boolean).join(' · ').slice(0, 60),
          icon: SEARCH_ICONS[h.type] || 'ic_public_file',
          group: t('shell.palette.searchGroup', { label: g.label }),
          navRoute: h.route
        }))
      }))
    } catch (_) {
      if (token !== searchToken) return
      searchGroups.value = []
      searchError.value = true
    } finally {
      if (token === searchToken) searching.value = false
    }
  }, 250)
}

/** On open: clear the keyword, focus the input and highlight the first item */
watch(visible, async (open) => {
  if (!open) return
  keyword.value = ''
  activeId.value = ''
  searchGroups.value = []
  searching.value = false
  searchError.value = false
  await nextTick()
  inputRef.value?.focus?.()
  activeId.value = allItems.value[0]?.id || ''
})

/** Keyword change: reset the highlight to the first item and restart the server search */
watch(keyword, (q) => {
  activeId.value = allItems.value[0]?.id || ''
  scheduleSearch(q)
})

/** Move the highlight, wrapping at both ends */
function move(delta) {
  const list = allItems.value
  if (!list.length) return
  const idx = list.findIndex((c) => c.id === activeId.value)
  const next = (idx + delta + list.length) % list.length
  activeId.value = list[next].id
}

/** Run the highlighted item */
function runActive() {
  const cmd = allItems.value.find((c) => c.id === activeId.value) || allItems.value[0]
  if (cmd) run(cmd)
}

/** Run an item: search hits navigate, commands go through the registry; the palette closes either way so it cannot stall */
function run(item) {
  close()
  if (item.navRoute) {
    router.push(item.navRoute)
    return
  }
  executeCommand(item.id)
}

function close() {
  layout.setCommandOpen(false)
}
</script>

<style scoped>
.cmdk-mask {
  position: fixed;
  inset: 0;
  background: var(--bg-scrim);
  backdrop-filter: blur(2px);
  z-index: var(--z-command, 70);
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding-top: 12vh;
}
.cmdk {
  width: min(680px, 92vw);
  max-height: 66vh;
  display: flex;
  flex-direction: column;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lv3);
  overflow: hidden;
}

.cmdk-inputrow {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  padding: 12px 14px;
  border-bottom: 1px solid var(--border-l1);
  color: var(--text-secondary);
}
.cmdk-input {
  /* No bare outline:none here: the palette is the primary keyboard entry point, so focus must stay
     visible and global.css input:focus-visible supplies the inset focus ring. */
  flex: 1;
  background: none;
  border: none;
  color: var(--text-primary);
  font-size: var(--fs-subtitle);
}
.cmdk-input::placeholder {
  color: var(--text-placeholder);
}

.cmdk-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 6px;
}
.cmdk-group {
  padding: 8px 10px 4px;
  font-size: var(--fs-meta);
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--text-tertiary);
  text-transform: uppercase;
}
.cmdk-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  background: none;
  border: none;
  border-radius: var(--radius-sm);
  color: var(--text-regular);
  font-size: var(--fs-subtitle);
  text-align: left;
  cursor: pointer;
}
.cmdk-item.active {
  background: var(--accent-soft);
  color: var(--accent-text);
}
.cmdk-item-icon {
  flex-shrink: 0;
}
.cmdk-item-title {
  flex-shrink: 0;
}
.cmdk-item-hint {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cmdk-item.active .cmdk-item-hint {
  color: var(--text-secondary);
}

.cmdk-empty {
  padding: 28px 16px;
  text-align: center;
  color: var(--text-tertiary);
  font-size: var(--fs-body);
}
.cmdk-empty-hint {
  display: block;
  margin-top: 6px;
  font-size: var(--fs-body-sm);
}
/* Search hits get a left rule so they read differently from commands */
.cmdk-item.is-search .cmdk-item-title {
  font-weight: 500;
}
.cmdk-item.is-search {
  border-left: 2px solid var(--accent-border);
}
.cmdk-searching {
  padding: 8px 16px;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.cmdk-search-error {
  padding: 8px 16px;
  font-size: var(--fs-body-sm);
  color: var(--state-warn);
}

.cmdk-foot {
  display: flex;
  align-items: center;
  gap: var(--space-3, 12px);
  padding: 8px 14px;
  border-top: 1px solid var(--border-l1);
  background: var(--bg-layer-2);
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.cmdk-foot-right {
  margin-left: auto;
}

kbd.cmdk-kbd {
  font-family: var(--dsw-font-family-code);
  font-size: var(--fs-meta);
  padding: 1px 5px;
  margin-right: 3px;
  border: 1px solid var(--border-l2);
  border-bottom-width: 2px;
  border-radius: var(--radius-xs);
  color: var(--text-tertiary);
}

/* Enter and leave: a slight lift plus fade, 125ms to match the rest of the shell */
.cmdk-fade-enter-active,
.cmdk-fade-leave-active {
  transition: opacity var(--duration-hover) var(--ease-standard);
}
.cmdk-fade-enter-from,
.cmdk-fade-leave-to {
  opacity: 0;
}
</style>
