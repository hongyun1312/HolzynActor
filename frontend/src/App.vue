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
<!-- Application root: every page renders through the router and keeps its own shell. -->
<template>
  <!-- Update banner (desktop): a light notice on top of the window, never blocking input. -->
  <UpdateBanner />
  <router-view />
  <!-- First-run guide: gallery, sample world and inside-world steps, driven by the pending flag. -->
  <FirstRunGuide />
  <!-- The one settings surface. Mounted at the root because features such as world generation
       and archive import need settings without owning a dialog of their own. -->
  <GlobalSettingsDialog ref="settingsDialogRef" @closed="notifySettingsClosed" />
</template>

<script setup>
/**
 * Application root.
 *
 * Renders the route and owns the two concerns that must work on every page, including the
 * ones without a shell: the developer console shortcut and the shared settings surface.
 *
 * The settings surface is decided here rather than by each caller. Inside a world settings
 * are a page, because they read that world's state; everywhere else the embedded dialog
 * keeps the user where they were, which matters in the middle of world creation. Callers
 * only ask for a sub-page through `openSettings`.
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import UpdateBanner from '@/shared/components/UpdateBanner.vue'
import FirstRunGuide from '@/shared/layout/FirstRunGuide.vue'
import GlobalSettingsDialog from '@/features/settings/views/GlobalSettingsDialog.vue'
import { isDevUnlocked, useDevMode } from '@/shared/composables/useDevMode'
import { settingsItemOf } from '@/shared/layout/navModel'
import { clearSettingsRequest, notifySettingsClosed, settingsRequest } from '@/shared/layout/settingsEntry'
import { t } from '@/i18n'

const router = useRouter()
const route = useRoute()
const { openDevConsole } = useDevMode()

/** Ref to the settings dialog, the surface used outside a world. */
const settingsDialogRef = ref(null)

/** Project id when the route sits inside a world, null on global pages. */
const projectId = computed(() => (route.path.startsWith('/world/') ? Number(route.params.id) || null : null))

/**
 * Answer one settings request.
 *
 * An unknown tab falls back to the first page instead of opening a blank surface, because
 * callers legitimately pass a business meaning (for example "apis") rather than a route.
 */
function resolveSettings(request) {
  const item = settingsItemOf(request?.tab) || settingsItemOf('general')
  const id = projectId.value
  if (!id && item.dialog) {
    settingsDialogRef.value?.open(item.rel)
    return
  }
  router.push(id ? `/world/${id}/settings/${item.rel}` : `/settings/${item.rel}`)
}

watch(settingsRequest, (request) => {
  if (!request) return
  resolveSettings(request)
  clearSettingsRequest()
})

/**
 * Global shortcut: Ctrl+Shift+D opens the developer console.
 *
 * A locked console answers with how to unlock it instead of doing nothing, otherwise the
 * shortcut reads as broken. It stays active inside inputs because the chord cannot be typed.
 */
function onKeydown(ev) {
  if (!ev.ctrlKey || !ev.shiftKey || ev.altKey) return
  if (String(ev.key || '').toLowerCase() !== 'd') return
  ev.preventDefault()
  if (!isDevUnlocked()) {
    ElMessage.warning(t('shell.navigate.devLocked'))
    return
  }
  openDevConsole(router, '/dev/overview')
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>
