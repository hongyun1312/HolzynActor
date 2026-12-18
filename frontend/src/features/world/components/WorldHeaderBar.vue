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

  WorldHeaderBar: world detail header with the name, version, worldgen source badge
  and generate/edit actions. The parent supplies data and handles events.
-->
<template>
    <PageHeader :desc="t('worldDetail.header.desc')">
    <template #default>
      {{ world?.name || t('worldDetail.header.fallbackName') }}
      <el-tag v-if="world" size="small" effect="plain" class="version-tag">v{{ world.version || 1 }}</el-tag>
      <!-- Clicking the source badge opens a read-only preview -->
      <el-tag
        v-if="world?.worldgenTaskId"
        size="small"
        type="success"
        effect="light"
        class="source-tag"
        @click="emit('preview-worldgen')"
        :title="t('worldDetail.header.previewTitle')"
      >
        {{ t('worldDetail.header.generated') }}
      </el-tag>
    </template>
    <template #actions>
      <!-- Two low-frequency AI actions share one Generate menu; Edit is the primary action. -->
      <el-dropdown trigger="click" @command="onGenerate">
        <el-button :loading="charGenStarting || storyGenStarting">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('worldDetail.header.generate') }}
        </el-button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="character" :disabled="!world">
              <el-icon><HIcon name="User" /></el-icon>{{ t('worldDetail.header.generateCharacter') }}
            </el-dropdown-item>
            <el-dropdown-item command="story" :disabled="!world">
              <el-icon><HIcon name="Document" /></el-icon>{{ t('worldDetail.header.generateStory') }}
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
      <el-button type="primary" @click="emit('edit')">
        <el-icon><HIcon name="Edit" /></el-icon>&nbsp;{{ t('worldDetail.header.edit') }}
      </el-button>
    </template>
  </PageHeader>
</template>

<script setup>
/**
 * World detail header. The parent provides the world and starting flags, and handles
 * preview, generate and edit events.
 */
import PageHeader from '@/shared/layout/PageHeader.vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Worldview object; null when absent. */
  world: { type: Object, default: null },
  /** Character generation task starting. */
  charGenStarting: { type: Boolean, default: false },
  /** Story generation task starting. */
  storyGenStarting: { type: Boolean, default: false }
})

const emit = defineEmits(['preview-worldgen', 'generate-character', 'generate-story', 'edit'])

/** Dispatch the Generate menu: character or story. */
function onGenerate(command) {
  if (command === 'character') emit('generate-character')
  else if (command === 'story') emit('generate-story')
}
</script>

<style scoped>
.version-tag {
  margin-left: 8px;
  vertical-align: middle;
}
.source-tag {
  margin-left: 8px;
  vertical-align: middle;
  cursor: pointer;
}
.source-tag:hover {
  filter: brightness(1.08);
}
</style>
