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

  Character detail · 11-dimension profile tab.
  Renders through PersonaArchivePanel and exposes generation, editing and version
  history actions; roleCard state stays in the parent.
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState size="inline" icon="ic_public_contacts" :title="t('character.tabs.selectCharacter')" />
  </div>
  <template v-else>
    <div v-if="!roleCard" class="main-empty">
      <EmptyState
        size="page"
        icon="ic_public_albums"
        :title="t('character.persona.editor.emptyTitle')"
        :desc="t('character.persona.tab.emptyDesc')"
        :primary-text="t('character.persona.editor.generate')"
        :primary-icon="'MagicStick'"
        @primary="emit('generate', character)"
      />
    </div>
    <template v-else>
        <!-- Read-only profile rendered by PersonaArchivePanel -->
      <PersonaArchivePanel :card="roleCard" :character-name="character.name" />
      <div class="persona-ops">
        <!-- Visual editor with form, JSON, AI completion and version rollback -->
        <el-button size="small" text type="primary" @click="emit('edit-persona')">{{ t('character.persona.tab.edit') }}</el-button>
        <el-button size="small" text @click="emit('open-versions')">{{ t('character.persona.tab.versionHistory') }}</el-button>
      </div>
    </template>
  </template>
</template>

<script setup>
/**
 * 11-dimension profile tab. Presentational: no requests or local state, and every
 * action is emitted to the parent.
 */
import PersonaArchivePanel from './PersonaArchivePanel.vue'
import EmptyState from '@/shared/components/EmptyState.vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Selected character; null shows the selection prompt. */
  character: { type: Object, default: null },
  /** Profile view object; null shows the generation prompt. */
  roleCard: { type: Object, default: null }
})
const emit = defineEmits(['generate', 'edit-persona', 'open-versions'])
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
.persona-ops { margin-top: 16px; display: flex; gap: 8px; }
</style>
