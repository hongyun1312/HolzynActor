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
    Project-space shell. It owns project data and theme linkage only; the visual
    shell and interaction belong to AppShell.
    Leaving a world is a close operation rather than a plain back navigation: with a
    single mounted world, a plain push would leave the world attached and holding
    the database file lock.
  -->
  <AppShell
    mode="project"
    :project-id="projectId"
    :project="project"
    :breadcrumb="breadcrumb"
    :fullbleed="isFullbleed"
    :show-back="false"
  >
    <template #topbar-actions>
      <el-button class="tb-gallery-action" size="small" plain :disabled="leaving" @click="onLeaveWorld">
        <el-icon><HIcon name="Back" /></el-icon>&nbsp;{{ t('shell.projectLayout.backToGallery') }}
      </el-button>
    </template>
    <!-- Settings no longer replaces the domain sidebar: it renders like any other
         project page, and sub-page switching is handled by PageTabs inside it. -->
    <router-view />

    <!-- Closing mask: compaction, mirror sync and summary write-back can take
         seconds, and without feedback users click again. -->
    <div v-if="leaving" class="world-leave-mask">
      <div class="world-leave-box">
        <el-icon class="is-loading" :size="20"><HIcon name="Loading" /></el-icon>
        <div class="world-leave-text">{{ t('shell.projectLayout.saving') }}</div>
        <div class="world-leave-sub">{{ t('shell.projectLayout.savingHint') }}</div>
      </div>
    </div>
  </AppShell>
</template>

<script setup>
/**
 * Project-space layout, the project-mode wrapper around AppShell.
 *
 * Responsibilities are deliberately narrow: load the project detail for the world
 * switcher and the sidebar status card, link the theme to the world genre, record
 * the last visited project, and decide whether the content area is full bleed.
 * Chrome, width and collapse state live in AppShell and the layout store.
 *
 * Leaving a world closes it first and then navigates. The order matters: navigating
 * first would leave the world attached, the gallery would keep listing it as
 * running, and the next open elsewhere would fail with a conflict. A failed close
 * still returns to the gallery, because the goal is to leave, not to succeed.
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchProject, fetchWorldSetting, setLastProject } from '@/shared/api'
import { leaveToLibrary } from '@/shared/worldSession'
import { useTheme } from '@/shared/theme'
import AppShell from '@/shared/layout/AppShell.vue'
import { findItemByPath } from '@/shared/layout/navModel'
import { navItemName } from '@/shared/layout/navLabels'
import { routeTitle } from '@/shared/router/titles'
import HIcon from '@/shared/components/HIcon.vue'

const route = useRoute()
const router = useRouter()
const themeApi = useTheme()
const { t } = useI18n()

const projectId = computed(() => Number(route.params.id))
const project = ref(null)

/** Whether the world is being closed; disables the topbar button and shows the mask. */
const leaving = ref(false)

/** Return to the gallery after closing the current world. */
async function onLeaveWorld() {
  if (leaving.value) return
  leaving.value = true
  try {
    const r = await leaveToLibrary(router)
    if (r?.error) {
      ElMessage.warning(
        t('shell.projectLayout.closeError', { error: r.error?.message || t('common.text.unknownError') })
      )
    }
  } finally {
    // The component unmounts right after this; only the error path needs the reset.
    leaving.value = false
  }
}

/**
 * Breadcrumb: the navigation entry name when the route matches an entry, otherwise
 * the localized route title.
 */
const breadcrumb = computed(() => {
  const hit = findItemByPath(route.path, projectId.value)
  if (hit) return navItemName(hit)
  return routeTitle(route)
})

/**
 * Full bleed decision.
 *
 * Read from route meta so a new full-screen page does not require touching the
 * shell; the old hard-coded sandbox route check no longer applies.
 */
const isFullbleed = computed(() => route.meta?.fullbleed === true)

/** Load the project detail and its genre, which drives the accent colour. */
async function loadProject() {
  try {
    project.value = await fetchProject(projectId.value)
  } catch (_) {
    project.value = null
  }
  let genre = null
  try {
    const world = await fetchWorldSetting(projectId.value)
    genre = world?.genre || null
  } catch (_) {
    /* No worldview yet: keep the default accent. */
  }
  themeApi.setProjectContext(projectId.value, genre)
}

// Project switch: reload the detail and remember the last visited project.
watch(projectId, (id) => {
  loadProject()
  setLastProject(id).catch(() => {
    /* Backend not ready: the next visit writes it again. */
  })
})

onMounted(() => {
  loadProject()
  setLastProject(projectId.value).catch(() => {
    /* Backend not ready: the next visit writes it again. */
  })
})
onBeforeUnmount(() => themeApi.clearProjectContext())
</script>

<style scoped>
/* The shell no longer carries settings navigation: the domain sidebar stays and
   settings sub-pages navigate through PageTabs inside the page. */

/* Phone portrait: the gallery button is a labelled button that costs ~110px of a 390px strip,
   which squeezed the world switcher to a few characters. The same destination stays one tap away
   in the world switcher menu ("回到画廊"). */
html[data-viewport='phone'] .tb-gallery-action {
  display: none;
}

/* Leaving overlay: covers the whole app and uses the --z-mask token. */
.world-leave-mask {
  position: fixed;
  inset: 0;
  z-index: var(--z-mask);
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(8, 14, 22, 0.42);
  backdrop-filter: blur(2px);
}
.world-leave-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 22px 28px;
  border-radius: var(--radius-md);
  background: var(--el-bg-color-overlay);
  border: 1px solid var(--el-border-color-lighter);
  box-shadow: var(--el-box-shadow);
}
.world-leave-text {
  font-size: var(--fs-body);
  font-weight: 600;
}
.world-leave-sub {
  font-size: var(--fs-meta);
  color: var(--el-text-color-secondary);
}
</style>
