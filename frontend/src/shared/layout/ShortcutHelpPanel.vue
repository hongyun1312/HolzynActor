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
    Help and shortcuts drawer: the shortcut reference grouped by scope, plus entry points to replay
    the tour and open appearance settings. The table comes from shared/layout/shortcuts.js, the same
    one AppShell dispatches on, so the documentation cannot drift from the implementation.
  -->
  <div class="shp">
    <div class="shp-block">
      <div class="shp-block-title">{{ t('shell.help.title') }}</div>
      <div class="shp-actions">
        <el-button size="small" type="primary" plain @click="goTutorial">
          <el-icon><HIcon name="ic_public_albums" /></el-icon>
          <span>{{ t('shell.help.tutorial') }}</span>
        </el-button>
        <el-button size="small" @click="restartTour">
          <el-icon><HIcon name="ic_public_highlight" /></el-icon>
          <span>{{ t('shell.help.replayTour') }}</span>
        </el-button>
        <el-button size="small" @click="goAppearance">
          <el-icon><HIcon name="ic_public_settings" /></el-icon>
          <span>{{ t('shell.help.appearance') }}</span>
        </el-button>
      </div>
      <p class="shp-tip">{{ t('shell.help.tutorialTip') }}</p>
      <p class="shp-tip">{{ t('shell.help.panelTip') }}</p>
    </div>

    <div v-for="grp in groups" :key="grp.key" class="shp-block">
      <div class="shp-block-title">{{ grp.name }}</div>
      <div v-for="s in grp.items" :key="s.id" class="shp-row">
        <span class="shp-keys">
          <kbd v-for="(k, i) in s.keys" :key="i" class="shp-kbd">{{ k }}</kbd>
        </span>
        <span class="shp-text">
          <span class="shp-title">{{ shortcutText(s.id, 'title') }}</span>
          <span v-if="shortcutText(s.id, 'desc')" class="shp-desc">
            {{ shortcutText(s.id, 'desc') }}<span class="shp-when"> · {{ shortcutText(s.id, 'when') }}</span>
          </span>
        </span>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Help and shortcuts panel body.
 *
 * Groups SHORTCUTS and shows each entry's condition so users do not assume a key works everywhere,
 * and offers the replay-tour and appearance-settings entry points that long-time users need after
 * a layout change.
 */
import { computed } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useLayoutStore } from '@/shared/store/layout'
import { t } from '@/i18n'
import { SHORTCUTS, SHORTCUT_GROUPS, shortcutGroupName, shortcutText } from './shortcuts'

const router = useRouter()
const route = useRoute()
const layout = useLayoutStore()

/** Group the table in declared order, keeping the global scope first */
const groups = computed(() =>
  SHORTCUT_GROUPS.map((g) => ({
    key: g.key,
    name: shortcutGroupName(g.key),
    items: SHORTCUTS.filter((s) => s.group === g.key)
  })).filter((g) => g.items.length)
)

/** Replay the tour: close the drawer first so it does not cover the spotlight */
function restartTour() {
  layout.closeDrawer('help')
  layout.startTour()
}

/** Open the getting-started tutorial, a global page, closing the drawer so it does not overlap */
function goTutorial() {
  layout.closeDrawer('help')
  router.push('/tutorial')
}

/** Open appearance settings, preferring the project scope when inside a world */
function goAppearance() {
  layout.closeDrawer('help')
  const m = route.path.match(/^\/world\/(\d+)/)
  router.push(m ? `/world/${m[1]}/settings/appearance` : '/settings/appearance')
}
</script>

<style scoped>
.shp {
  display: flex;
  flex-direction: column;
  gap: var(--space-4, 16px);
}
.shp-block-title {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--text-tertiary);
  text-transform: uppercase;
  margin-bottom: var(--space-2, 8px);
}
.shp-actions {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-2, 8px);
}
.shp-actions :deep(.el-button) {
  width: 100%;
  height: auto;
  min-height: 58px;
  margin-left: 0;
  padding: 8px 2px;
  white-space: normal;
}
.shp-actions :deep(.el-button > span) {
  flex-direction: column;
  gap: 4px;
  line-height: 1.35;
  text-align: center;
}
.shp-actions :deep(.el-button [class*='el-icon'] + span) {
  margin-left: 0;
}
.shp-tip {
  margin: var(--space-3, 12px) 0 0;
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  color: var(--text-tertiary);
}

.shp-row {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3, 12px);
  padding: 6px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.shp-row:last-child {
  border-bottom: none;
}
.shp-keys {
  flex-shrink: 0;
  width: 128px;
  display: flex;
  flex-wrap: wrap;
  gap: 3px;
}
kbd.shp-kbd {
  font-family: var(--dsw-font-family-code);
  font-size: var(--fs-meta);
  padding: 1px 6px;
  border: 1px solid var(--border-l2);
  border-bottom-width: 2px;
  border-radius: var(--radius-xs);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  white-space: nowrap;
}
.shp-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.shp-title {
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.shp-desc {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  line-height: 1.5;
}
.shp-when {
  color: var(--text-placeholder);
}
</style>
