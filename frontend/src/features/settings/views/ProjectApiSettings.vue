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
  <div class="settings-stack">
    <!-- Shared page header; the project and global modes explain different scopes -->
    <PageHeader
      :title="t('settings.apiPage.title')"
      :desc="projectId ? t('settings.apiPage.descProject') : t('settings.apiPage.descGlobal')"
    />
    <!-- Scope and storage: only the two facts that change what the user does -->
    <el-alert
      v-if="projectId"
      type="info"
      :closable="false"
      show-icon
      :title="t('settings.apiPage.projectScopeTitle')"
      :description="t('settings.apiPage.projectScopeDesc')"
    />
    <el-alert
      v-else
      type="info"
      :closable="false"
      show-icon
      :title="t('settings.apiPage.globalScopeTitle')"
      :description="t('settings.apiPage.globalScopeDesc')"
    />
    <!-- Reuses the model API component in compact mode, since this page owns the header and notes -->
    <ModelApiSettings :project-id="projectId" compact />
  </div>
</template>

<script setup>
/**
 * Settings, API configuration.
 *
 * The project and global modes of the model API page: list, create, edit, delete, set default and test
 * connectivity. In project mode entries belong to the current project, project level wins and user level is
 * the fallback, and they travel with the .holzyn export. In global mode, reached from Settings in the topbar,
 * projectId is null, which means the user level default shared as the fallback by every project.
 *
 * Data comes from the /api/model-apis endpoints, where omitting projectId selects the user level.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import PageHeader from '@/shared/layout/PageHeader.vue'
import ModelApiSettings from '@/features/settings/views/ModelApiSettings.vue'

const { t } = useI18n()
const route = useRoute()
// Current project id, present inside a project space and null in global settings, which means user level
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))
</script>

<style scoped>
/* Vertical rhythm comes from the shared .settings-stack, so nothing else is needed here */
</style>
