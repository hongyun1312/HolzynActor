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
    Settings centre shell with two modes.
    Sub-page navigation does not use a left settings rail: it uses PageTabs inside the page, the same way the
    world graph does, so the reading order stays domain sidebar, in-page tabs, content. Project mode gets its
    shell from ProjectLayout with the domain sidebar always present; global mode brings its own AppShell.
  -->
  <AppShell v-if="!projectId" mode="global" brand-label="HolzynActor" :show-sidebar="false" :show-back="true">
    <PageShell class="settings-page">
      <PageTabs :model-value="activeKey" position="top" @tab-change="onTabChange">
        <el-tab-pane v-for="item in tabItems" :key="item.key" :label="navSettingsItemName(item)" :name="item.key" />
      </PageTabs>
      <!-- Each sub-page draws its own header, so this level only hosts the router outlet. -->
      <router-view />
    </PageShell>
  </AppShell>

  <!-- Project mode: ProjectLayout already provides the shell, so this level renders the same
       in-page tabs plus the sub-page. Both modes share the one content column. -->
  <PageShell v-else class="settings-page">
    <PageTabs :model-value="activeKey" position="top" @tab-change="onTabChange">
      <el-tab-pane v-for="item in tabItems" :key="item.key" :label="navSettingsItemName(item)" :name="item.key" />
    </PageTabs>
    <router-view />
  </PageShell>
</template>

<script setup>
/**
 * Settings shell.
 *
 * Hosts the sub-page router outlet and switches sub-pages through the in-page primary tabs,
 * the same interaction the world graph and other multi-section pages use. The sub-page list
 * comes from navModel so the tabs, the sidebar and the command palette cannot drift apart.
 */
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppShell from '@/shared/layout/AppShell.vue'
import PageShell from '@/shared/layout/PageShell.vue'
import PageTabs from '@/shared/layout/PageTabs.vue'
import { SETTINGS_SUB_ITEMS } from '@/shared/layout/navModel'
import { navSettingsItemName } from '@/shared/layout/navLabels'

const route = useRoute()
const router = useRouter()

/** Project id, or null on the global settings route. */
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))

/** Dialogue settings subtree has no player profile route, so the tab list drops it. */
const isDialogueSettings = computed(() => route.path.includes('/dialogue/settings'))

/** Sub-page path prefix for the project, dialogue and global variants. */
const base = computed(() => {
  if (!projectId.value) return '/settings'
  return isDialogueSettings.value ? `/world/${projectId.value}/dialogue/settings` : `/world/${projectId.value}/settings`
})

/** Sub-page tabs from navModel, with the dialogue subtree filtered to avoid a dead link. */
const tabItems = computed(() =>
  SETTINGS_SUB_ITEMS.filter((i) => !(isDialogueSettings.value && i.rel === 'player-profile')).map((i) => ({
    ...i,
    path: `${base.value}/${i.rel}`
  }))
)

/** Active tab key, matched by path and falling back to the first entry. */
const activeKey = computed(() => {
  const hit = tabItems.value.find((i) => route.path === i.path || route.path.startsWith(i.path + '/'))
  return hit?.key || tabItems.value[0]?.key || ''
})

/** Tab click navigates; the content itself comes from the router outlet. */
function onTabChange(key) {
  const item = tabItems.value.find((i) => i.key === key)
  if (item && route.path !== item.path) router.push(item.path)
}
</script>

<style scoped>
/* The settings page takes its vertical rhythm from PageShell; only page level fallbacks live here */
.settings-page {
  display: flex;
  flex-direction: column;
  gap: var(--content-gap, 16px);
}

/* Settings live on an opaque content surface. These pages are mostly short notes plus form rows, and while
   headers, tabs and copy sat directly on the background image the contrast moved with the pattern and a page
   with few cards looked half loaded. Width still comes from PageShell's .ps-body, so this only adds material
   and padding */
.settings-page :deep(.ps-body) {
  background: var(--surface-content);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  padding: var(--content-pad-y, 20px) var(--content-pad-x, 24px);
}
</style>
