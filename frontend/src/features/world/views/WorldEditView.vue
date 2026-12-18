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
  <div class="world-edit-view">
    <!-- Header: edit title, save and back -->
    <PageHeader
      :title="t('worldDetail.edit.title', { name: project?.name || '' })"
      :desc="t('worldDetail.edit.desc')"
    >
      <template #actions>
        <el-button type="primary" :loading="saving" @click="saveWorld">
          <el-icon><HIcon name="Check" /></el-icon>&nbsp;{{ t('worldDetail.edit.save') }}
        </el-button>
        <el-button @click="$router.push(`/world/${projectId}/world`)">
          <el-icon><HIcon name="Back" /></el-icon>&nbsp;{{ t('worldDetail.edit.back') }}
        </el-button>
      </template>
    </PageHeader>

    <!-- Shared world setting form -->
    <!-- Loading placeholder -->
    <div v-if="!worldForm.name && !loadingDone" v-loading="true" class="empty-card tech-card edit-loading" />
    <div v-else class="edit-body">
      <div class="world-card tech-card">
        <WorldSettingForm
          :model="worldForm"
          :project-id="projectId"
          :title="t('worldDetail.edit.formTitle')"
          :desc="t('worldDetail.edit.formDesc')"        />
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * World edit page. It reuses the shared WorldSettingForm and saves by overwriting the
 * current world setting; locations are saved by the table component.
 */
import { ref, reactive, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchProject, fetchWorldSetting, saveWorldSetting } from '@/shared/api'
import WorldSettingForm from '@/shared/components/WorldSettingForm.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const projectId = Number(route.params.id)

const project = ref(null)
const saving = ref(false)
const loadingDone = ref(false)
const worldForm = reactive({ name: '', genre: '', era: '', geography: '', factions: '', magicSystem: '', culture: '', history: '', freeText: '' })

/** Load the project and worldview into the form. */
async function loadAll() {
  try { project.value = await fetchProject(projectId) } catch (_) { /* Ignore. */ }
  try {
    const w = await fetchWorldSetting(projectId)
    if (w) {
      Object.assign(worldForm, {
        name: w.name, genre: w.genre, era: w.era, geography: w.geography, factions: w.factions,
        magicSystem: w.magicSystem, culture: w.culture, history: w.history, freeText: w.freeText
      })
    }
  } catch (_) { /* Keep an empty form when no worldview exists. */ }
  loadingDone.value = true
}

/** Save the worldview, overwriting the current version. */
async function saveWorld() {
  if (!worldForm.name.trim()) return ElMessage.warning(t('worldDetail.edit.nameRequired'))
  saving.value = true
  try {
    await saveWorldSetting(projectId, { ...worldForm })
    ElMessage.success(t('worldDetail.edit.saved'))
    router.push(`/world/${projectId}/world`)
  } catch (e) { ElMessage.error(e.message || t('worldDetail.edit.saveFailed')) }
  finally { saving.value = false }
}

onMounted(loadAll)
</script>

<style scoped>
.world-edit-view { width: 100%; max-width: var(--content-max-w, 1440px); margin: 0 auto; }
/* Header and tab styles come from shared layout components. */
.empty-card { padding: 40px 0; }
/* The loading placeholder needs height so the overlay is visible. */
.edit-loading { min-height: 240px; }
.edit-body { min-height: 360px; }
.world-card { padding: 20px 24px; }
.section-form { padding-top: 4px; }
.section-title-row { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; }
.section-title { font-weight: 700; color: var(--text-primary); }
.section-desc { font-size: var(--fs-body); color: var(--text-secondary); }
</style>
