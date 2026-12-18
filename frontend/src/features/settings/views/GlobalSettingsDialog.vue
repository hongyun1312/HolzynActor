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
  <el-dialog
    v-model="visible"
    :title="t('settings.dialog.title')"
    width="900px"
    top="6vh"
    class="h-dialog settings-dialog"
    :close-on-click-modal="false"
    destroy-on-close
    @closed="$emit('closed')"
  >
    <!-- Intro in the same alert form as the other dialogs, so the h-dialog spacing applies. -->
    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="h-dialog-alert"
      :title="t('settings.dialog.alertTitle')"
      :description="t('settings.dialog.alertDesc')"
    />

    <!-- Sub-pages come from the shared settings list, so the dialog cannot drift from
         the settings route; only the pages that support embedded rendering appear. -->
    <el-tabs v-model="activeTab" class="gs-tabs">
      <el-tab-pane v-for="tab in tabs" :key="tab.key" :label="tabName(tab)" :name="tab.rel" lazy>
        <component :is="TAB_COMPONENTS[tab.key]" embedded />
      </el-tab-pane>
    </el-tabs>

    <template #footer>
      <el-button type="primary" plain @click="visible = false">{{ t('settings.dialog.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Global (user level) settings dialog, the surface for settings outside a world.
 *
 * Tab order, labels and membership come from the shared settings list rather than a local
 * constant, so adding a sub-page cannot leave the dialog behind. Pages that cannot render
 * embedded are reached through the settings route instead, which the entry host decides.
 * The component keeps zero routing dependency: the host holds a ref and calls open(tab).
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { SETTINGS_SUB_ITEMS, settingsItemOf } from '@/shared/layout/navModel'
import { navSettingsItemName } from '@/shared/layout/navLabels'
import ProjectGeneralSettings from './ProjectGeneralSettings.vue'
import ModelApiSettings from './ModelApiSettings.vue'
import ProjectPromptSettings from './ProjectPromptSettings.vue'
import ProjectUsageSettings from './ProjectUsageSettings.vue'

const { t } = useI18n()

const visible = ref(false)

/**
 * Close event: the caller may have just configured a model, and the page behind the dialog
 * (for example the gallery banner about a missing model) has to re-check without a reload.
 */
defineEmits(['closed'])

/** Embedded page per sub-page key; a missing entry simply drops out of the tab list. */
const TAB_COMPONENTS = {
  general: ProjectGeneralSettings,
  apis: ModelApiSettings,
  prompts: ProjectPromptSettings,
  usage: ProjectUsageSettings
}

/** Tabs the dialog can show, in the shared list's order. */
const tabs = computed(() => SETTINGS_SUB_ITEMS.filter((item) => item.dialog && TAB_COMPONENTS[item.key]))

/** Label of one tab, resolved from the navigation catalogue. */
function tabName(item) {
  return navSettingsItemName(item)
}

/** Active tab, matched by its rel path so dialog and route share one identifier. */
const activeTab = ref('general')

/**
 * Open the dialog on a given sub-page.
 *
 * The argument is validated because templates often write `@click="open"`, which passes the
 * mouse event; assigning that to activeTab matches no pane and leaves the dialog blank.
 */
function open(tab = 'general') {
  const item = settingsItemOf(tab)
  activeTab.value = item?.dialog ? item.rel : 'general'
  visible.value = true
}

defineExpose({ open })
</script>

<style scoped>
/* Keep the tab header margin in line with the new project dialog. */
.gs-tabs {
  --el-tabs-header-margin-bottom: 16px;
}
</style>
