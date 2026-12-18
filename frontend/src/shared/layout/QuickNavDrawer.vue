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
    Navigation drawer body: lays out one domain or the pinned group as cards that navigate on click.
    The topbar icons open these, which keeps the tavern habit of clicking an icon to look and clicking
    once more to go, without having to remember where the entry sits in the sidebar.
  -->
  <div class="qnd">
    <div class="qnd-head">
      <el-icon :size="15"><HIcon :name="meta.icon" /></el-icon>
      <span class="qnd-title">{{ meta.name }}</span>
      <span class="qnd-desc">{{ meta.desc }}</span>
    </div>

    <button
      v-for="item in items"
      :key="item.key"
      class="qnd-item"
      :class="{ active: item.key === activeKey }"
      @click="go(item)"
    >
      <el-icon class="qnd-icon" :size="17"><HIcon :name="item.icon" /></el-icon>
      <span class="qnd-text">
        <span class="qnd-name">{{ item.name }}</span>
        <span class="qnd-sub">{{ item.desc }}</span>
      </span>
      <el-icon v-if="item.key === activeKey" class="qnd-current" :size="13"><HIcon name="Check" /></el-icon>
    </button>

    <div class="qnd-foot">
      <span class="qnd-tip">{{ t('shell.quickNav.tip') }}</span>
    </div>
  </div>
</template>

<script setup>
/**
 * Navigation drawer body.
 *
 * Resolves the entries of one domain or the pinned group from the nav model and renders them as
 * clickable cards; clicking navigates and closes the drawer, and the current page is highlighted.
 * The topbar icons exist so the sidebar is not a prerequisite: on narrow screens where it is
 * collapsed, or deep inside a dialogue, one click still jumps straight to the target page.
 */
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useLayoutStore } from '@/shared/store/layout'
import { worldModeOf } from '@/shared/store/worldMode'
import { t } from '@/i18n'
import {
  DOMAINS,
  DIALOGUE_ITEMS,
  DIALOGUE_SETTINGS_ITEMS,
  PINNED_ITEMS,
  findItemByPath,
  itemPath,
  navItemsForMode
} from './navModel'
import { navDomainDesc, navDomainName, navItemDesc, navItemName } from './navLabels'

const props = defineProps({
  /** Domain key, or 'pinned' for the pinned group */
  domainKey: { type: String, required: true },
  /** Project id used to build absolute paths */
  projectId: { type: Number, default: null },
  /** Current interface; the pinned group shows dialogue entries while in dialogue mode */
  interfaceKey: { type: String, default: 'fusheng' }
})

const route = useRoute()
const router = useRouter()
const layout = useLayoutStore()

const meta = computed(() => {
  if (props.domainKey === 'pinned') {
    // The main workspace drawer follows the interface
    return props.interfaceKey === 'dialogue'
      ? {
          name: t('shell.quickNav.dialogueName'),
          icon: 'ic_public_message',
          desc: t('shell.quickNav.dialogueDesc')
        }
      : {
          name: t('shell.quickNav.workspaceName'),
          icon: 'ic_gallery_map_all',
          desc: t('shell.quickNav.workspaceDesc')
        }
  }
  const d = DOMAINS.find((x) => x.key === props.domainKey)
  return d
    ? { name: navDomainName(d), icon: d.icon, desc: navDomainDesc(d) }
    : { name: t('shell.quickNav.fallbackName'), icon: 'ic_public_file', desc: '' }
})

const items = computed(() => {
  const localize = (i) => ({ ...i, name: navItemName(i), desc: navItemDesc(i) })
  if (props.domainKey === 'pinned') {
    const source = props.interfaceKey === 'dialogue' ? [...DIALOGUE_ITEMS, ...DIALOGUE_SETTINGS_ITEMS] : PINNED_ITEMS
    return source.map(localize)
  }
  // The drawer trims entries the same way the sidebar does, so a daily world hides live/graph/overview
  return navItemsForMode(worldModeOf(props.projectId))
    .filter((i) => i.domain === props.domainKey)
    .map(localize)
})

const activeKey = computed(() => findItemByPath(route.path, props.projectId, worldModeOf(props.projectId))?.key || '')

function go(item) {
  const target = itemPath(props.projectId, item.path)
  if (target && target !== '#') router.push(target)
  if (props.domainKey === 'pinned') layout.closeDrawer('pinned')
  else layout.closeDrawer(props.domainKey)
}
</script>

<style scoped>
.qnd {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.qnd-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 8px;
  color: var(--text-secondary);
}
.qnd-title {
  font-weight: 600;
  color: var(--text-primary);
}
.qnd-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}

.qnd-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 9px 10px;
  background: var(--bg-layer-2);
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  text-align: left;
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
}
.qnd-item:hover {
  border-color: var(--accent-border);
  background: var(--bg-layer-1);
  transform: translateX(2px);
}
.qnd-item.active {
  border-color: var(--accent-border);
  background: var(--accent-soft);
}
.qnd-icon {
  color: var(--accent-text);
  flex-shrink: 0;
}
.qnd-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
}
.qnd-name {
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
  font-weight: 600;
}
.qnd-sub {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.qnd-current {
  color: var(--accent-text);
}

.qnd-foot {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--border-l1);
}
.qnd-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  line-height: 1.6;
}
</style>
