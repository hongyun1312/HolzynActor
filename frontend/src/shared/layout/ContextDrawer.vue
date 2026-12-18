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
    Right-side context drawer, a global singleton mounted on AppShell.
    Content is injected by useContextDrawer().openWith(component, props, meta). It is non-modal so the
    list on the left stays usable, and its width comes from the --shell-context-w token.
  -->
  <el-drawer
    v-model="contextOpen"
    direction="rtl"
    :modal="false"
    :size="drawerWidth"
    :with-header="false"
    class="ctx-drawer"
    @closed="onClosed"
  >
    <div class="ctx-head">
      <el-icon class="ctx-icon" :size="16"><HIcon :name="contextMeta.icon" /></el-icon>
      <span class="ctx-title">{{ contextMeta.title || t('shell.contextDrawer.title') }}</span>
      <span v-if="contextMeta.subtitle" class="ctx-subtitle">{{ contextMeta.subtitle }}</span>
      <button class="ctx-close" :title="t('shell.contextDrawer.close')" @click="close">
        <el-icon :size="15"><HIcon name="Close" /></el-icon>
      </button>
    </div>
    <div class="ctx-body">
      <component :is="contextView" v-if="contextView" v-bind="contextProps" />
      <div v-else class="ctx-empty">{{ t('shell.contextDrawer.empty') }}</div>
    </div>
  </el-drawer>
</template>

<script setup>
/**
 * Right-side context drawer, a global singleton.
 *
 * Renders the dynamic component held in useContextDrawer and supplies the shared header. Being
 * non-modal is deliberate: the user keeps clicking the list on the left and the drawer swaps with
 * the selection, which is the natural shape for a list plus detail view.
 */
import { computed } from 'vue'
import { t } from '@/i18n'
import { useContextDrawer } from './useContextDrawer'

const { contextOpen, contextMeta, contextView, contextProps, close } = useContextDrawer()

/** Width comes from a CSS token so it matches the design spec, narrowed to 86vw on small screens */
const drawerWidth = computed(() => {
  if (typeof window === 'undefined') return '360px'
  const vw = window.innerWidth
  if (vw < 1024) return `${Math.round(vw * 0.86)}px`
  return 'var(--shell-context-w, 360px)'
})

/** Clear the component reference after the close animation, whether the mask or the close button was used */
function onClosed() {
  if (!contextOpen.value) return
  close()
}
</script>

<style scoped>
.ctx-head {
  display: flex;
  align-items: center;
  gap: var(--space-2, 8px);
  height: 42px;
  padding: 0 var(--space-3, 12px);
  border-bottom: 1px solid var(--border-l1);
  background: var(--bg-layer-2);
}
.ctx-icon {
  color: var(--accent-text);
}
.ctx-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
  color: var(--text-primary);
  white-space: nowrap;
}
.ctx-subtitle {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ctx-close {
  margin-left: auto;
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  border: none;
  border-radius: var(--radius-sm);
  color: var(--text-secondary);
  cursor: pointer;
}
.ctx-close:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.ctx-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: var(--density-card-pad, 16px);
}
.ctx-empty {
  padding: 24px;
  text-align: center;
  color: var(--text-tertiary);
  font-size: var(--fs-body);
}
</style>

<style>
/* Drawer body: overrides the default Element Plus background and border so tokens apply */
.ctx-drawer .el-drawer__body {
  padding: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.ctx-drawer {
  background: var(--bg-layer-1);
  border-left: 1px solid var(--border-l1);
}
</style>
