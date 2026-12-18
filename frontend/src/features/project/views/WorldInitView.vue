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
  <AppShell
    mode="global"
    brand-label="HolzynActor"
    :breadcrumb="breadcrumb"
    :show-sidebar="false"
    :show-back="true"
    :back-to="`/world/${projectId}/sandbox`"
    :back-title="t('init.page.backToWorld')"
  >
    <template #topbar-actions>
      <el-button size="small" @click="goWorld">{{ t('init.console.enterWorld') }}</el-button>
    </template>

    <div class="init-view">
      <!-- World missing or not permitted: give a clear way out instead of a blank page -->
      <div v-if="notFound" class="init-missing">
        <HIcon name="Warning" class="init-missing-icon" />
        <h3>{{ t('init.page.missingTitle') }}</h3>
        <p>{{ t('init.page.missingDesc') }}</p>
        <el-button type="primary" @click="router.replace('/')">{{ t('init.page.backToGallery') }}</el-button>
      </div>

      <!-- Init console, the very same component as stage four of the new world flow, so behaviour matches -->
      <WorldInitConsole
        v-else
        ref="consoleRef"
        :project-id="projectId"
        :world-name="worldName"
        :eyebrow="t('init.page.eyebrow')"
        :start-label="t('init.page.start')"
        :resume-label="t('init.page.resume')"
        @enter-world="goWorld"
      />
    </div>
  </AppShell>
</template>

<script setup>
/**
 * World init page, the standalone entry reached from the gallery continue init action, the dashboard and the
 * world detail banner.
 *
 * Its only job is locating the world and rendering the console. How the run works, how it pauses and how the
 * log displays all come from WorldInitConsole and useWorldInitRun, the same implementation the new world wrap
 * up uses, so the two entry points cannot drift apart.
 */
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import AppShell from '@/shared/layout/AppShell.vue'
import WorldInitConsole from '@/features/project/init/WorldInitConsole.vue'
import { routeTitle } from '@/shared/router/titles'
import { fetchProject } from '@/shared/api'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const projectId = Number(route.params.id)

const project = ref(null)
const notFound = ref(false)
const consoleRef = ref(null)

const worldName = computed(() => project.value?.name || '')
const breadcrumb = computed(() => routeTitle(route) || t('init.page.eyebrow'))

function goWorld() {
  router.push(`/world/${projectId}/sandbox`)
}

onMounted(async () => {
  try {
    project.value = await fetchProject(projectId)
  } catch (_) {
    notFound.value = true
  }
})
</script>

<style scoped>
  .init-view {
    width: 100%;
    max-width: var(--content-max-w, 1440px);
    margin: 0 auto;
    display: flex;
    flex-direction: column;
  gap: 14px;
  /* Same height as the last stage of the new world flow: card bottoms reach the lowest available edge and the
     page itself never scrolls vertically */
  height: 100%;
  min-height: 0;
}

.init-missing {
  flex: 1 1 auto;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 64px 24px;
  text-align: center;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
}
.init-missing-icon {
  width: 26px;
  height: 26px;
  color: var(--state-warn);
}
.init-missing h3 {
  margin: 0;
  font-size: var(--fs-subtitle);
  color: var(--text-primary);
}
.init-missing p {
  margin: 0 0 8px;
  font-size: var(--fs-body);
  color: var(--text-tertiary);
}
</style>
