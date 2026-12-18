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
  <div class="world-setting-form">
    <!-- Header: one line of guidance plus completeness, since the backend needs a name and 3 sections -->
    <div class="wsf-head">
      <div class="wsf-head-text">
        <span class="wsf-title">{{ title }}</span>
        <span class="wsf-desc">{{ desc }}</span>
      </div>
      <div class="wsf-head-tags">
        <el-tag size="small" :type="filledSections >= 3 ? 'success' : 'info'" effect="plain">
          {{ t('gallery.settingForm.sectionsFilled', { filled: filledSections }) }}
        </el-tag>
        <el-tag v-if="!named" size="small" type="warning" effect="plain">
          {{ t('gallery.settingForm.missingName') }}
        </el-tag>
      </div>
    </div>

    <el-tabs v-model="activeTab" tab-position="left" class="wsf-tabs">
      <el-tab-pane :label="t('gallery.settingForm.tab.basic')" name="basic" lazy>
        <div class="wsf-pane">
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.name') }} <span class="wsf-req">*</span></div>
            <el-input
              v-model="model.name"
              :placeholder="t('gallery.settingForm.namePlaceholder')"
              maxlength="100"
              show-word-limit
              clearable
            />
            <div class="wsf-hint">{{ t('gallery.settingForm.nameHint') }}</div>
          </div>
          <div class="wsf-row">
            <div class="wsf-field">
              <div class="wsf-label">{{ t('gallery.settingForm.genre') }} <span class="wsf-req">*</span></div>
              <el-select
                v-model="model.genre"
                :placeholder="t('gallery.settingForm.genrePlaceholder')"
                clearable
                class="wsf-select"
              >
                <el-option v-for="c in categories" :key="c.code" :label="genreLabel(c.code)" :value="c.code" />
              </el-select>
              <div class="wsf-hint">{{ t('gallery.settingForm.genreHint') }}</div>
            </div>
            <div class="wsf-field">
              <div class="wsf-label">{{ t('gallery.settingForm.era') }}</div>
              <el-input
                v-model="model.era"
                :placeholder="t('gallery.settingForm.eraPlaceholder')"
                maxlength="50"
                clearable
              />
            </div>
          </div>
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.mode') }}</div>
            <div class="wsf-mode">
              <span class="wsf-mode-chip" :class="`is-${modeCode}`">{{ tBackend('worldMode', modeCode) }}</span>
              <span class="wsf-mode-text">{{ t(`gallery.settingForm.modeSummary.${modeCode}`) }}</span>
            </div>
            <div class="wsf-hint">{{ t('gallery.settingForm.modeHint') }}</div>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane :label="t('gallery.settingForm.tab.geography')" name="geography" lazy>
        <div class="wsf-pane">
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.geography.label') }}</div>
            <el-input
              v-model="model.geography"
              type="textarea"
              :rows="12"
              maxlength="5000"
              show-word-limit
              :placeholder="t('gallery.settingForm.geography.placeholder')"
            />
            <div class="wsf-hint">{{ t('gallery.settingForm.geography.hint') }}</div>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane :label="t('gallery.settingForm.tab.factions')" name="factions" lazy>
        <div class="wsf-pane">
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.factions.label') }}</div>
            <el-input
              v-model="model.factions"
              type="textarea"
              :rows="12"
              maxlength="5000"
              show-word-limit
              :placeholder="t('gallery.settingForm.factions.placeholder')"
            />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane :label="t('gallery.settingForm.tab.magic')" name="magic" lazy>
        <div class="wsf-pane">
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.magic.label') }}</div>
            <el-input
              v-model="model.magicSystem"
              type="textarea"
              :rows="12"
              maxlength="5000"
              show-word-limit
              :placeholder="t('gallery.settingForm.magic.placeholder')"
            />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane :label="t('gallery.settingForm.tab.culture')" name="culture" lazy>
        <div class="wsf-pane">
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.culture.label') }}</div>
            <el-input
              v-model="model.culture"
              type="textarea"
              :rows="12"
              maxlength="5000"
              show-word-limit
              :placeholder="t('gallery.settingForm.culture.placeholder')"
            />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane :label="t('gallery.settingForm.tab.history')" name="history" lazy>
        <div class="wsf-pane">
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.history.label') }}</div>
            <el-input
              v-model="model.history"
              type="textarea"
              :rows="12"
              maxlength="5000"
              show-word-limit
              :placeholder="t('gallery.settingForm.history.placeholder')"
            />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane :label="t('gallery.settingForm.tab.supplement')" name="supplement" lazy>
        <div class="wsf-pane">
          <div class="wsf-field">
            <div class="wsf-label">{{ t('gallery.settingForm.supplement.label') }}</div>
            <el-input
              v-model="model.freeText"
              type="textarea"
              :rows="12"
              maxlength="5000"
              show-word-limit
              :placeholder="t('gallery.settingForm.supplement.placeholder')"
            />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane v-if="projectId" :label="t('gallery.settingForm.tab.locations')" name="locations" lazy>
        <div class="wsf-pane">
          <div class="wsf-loc-head">
            <span class="wsf-label">{{ t('gallery.settingForm.locations.label') }}</span>
            <el-tag size="small" type="info" effect="plain">{{ t('gallery.settingForm.locations.tag') }}</el-tag>
          </div>
          <WorldLocationTable :project-id="projectId" editable extractable />
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
/**
 * World setting form, shared by the new world wizard, the creative draft fill back and the world
 * edit page.
 *
 * One form replaced two near duplicate versions whose layout, wording and length limits differed,
 * and the generated setting can now be edited in place instead of being read only.
 *
 * Field limits match the backend: name 100, genre and era 50, five section texts 5000. A setting
 * counts as ready when it has a name and at least three sections, so the header always shows the
 * completeness.
 */
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import WorldLocationTable from '@/shared/components/WorldLocationTable.vue'
import { fetchWorldOptions } from '@/shared/api/worldInit'
import { worldModeOf } from '@/shared/store/worldMode'
import { WORLD_GENRES, genreLabel } from '@/shared/worldGenres'
import { tBackend } from '@/i18n/resolve'

const { t } = useI18n()

const props = defineProps({
  /** Form data owned by the parent, with name, genre, era and the five section texts */
  model: { type: Object, required: true },
  /** Title */
  title: { type: String, default: '' },
  /** Description */
  desc: { type: String, default: '' },
  /** Existing project id, which is what makes the places tab appear */
  projectId: { type: [Number, String], default: null }
})

const activeTab = ref('basic')

/**
 * Fixed genre list, a local copy of the backend enum so a failed request cannot leave the picker
 * empty. The real codes and labels come from the API when it answers.
 */
const categories = ref(WORLD_GENRES)

/** World mode, read only, because the mode is fixed when the world is created. The model value
 *  wins, then the shared cache keyed by project id, so the form and the sidebar cannot disagree */
const modeCode = computed(() => {
  const fromModel = props.model && props.model.worldMode
  const code = fromModel || (props.projectId ? worldModeOf(props.projectId) : 'normal')
  return code === 'daily' ? 'daily' : 'normal'
})

onMounted(async () => {
  try {
    const opt = await fetchWorldOptions()
    if (opt && Array.isArray(opt.categories) && opt.categories.length) {
      categories.value = opt.categories
    }
  } catch (_) {
    /* Keep the local list, because the eight genres are a hard constraint */
  }
})

/** Number of sections with content, matching the backend readiness rule */
const filledSections = computed(() => {
  const m = props.model || {}
  return [m.geography, m.factions, m.magicSystem, m.culture, m.history, m.freeText].filter((v) => v && String(v).trim())
    .length
})

/** Whether the setting has a name */
const named = computed(() => !!(props.model && props.model.name && String(props.model.name).trim()))
</script>

<style scoped>
.world-setting-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}
.wsf-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  flex-wrap: wrap;
}
.wsf-head-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1 1 320px;
}
.wsf-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: var(--fs-subtitle);
}
.wsf-desc {
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.5;
}
.wsf-head-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
/* Left side tabs keep a fixed 132px width so a wrapping label cannot skew the content column */
.wsf-tabs {
  min-height: 0;
}
.wsf-tabs :deep(.el-tabs__header.is-left) {
  margin-right: 16px;
}
.wsf-tabs :deep(.el-tabs__item) {
  height: 40px;
  font-size: var(--fs-body);
  padding: 0 16px;
}
.wsf-pane {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 2px 2px 6px;
  min-width: 0;
}
.wsf-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 14px;
}
.wsf-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}
.wsf-field :deep(.el-input__inner),
.wsf-field :deep(.el-textarea__inner) {
  font-size: var(--fs-subtitle);
  line-height: 1.6;
}
.wsf-label {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-regular, var(--text-primary));
}
.wsf-req {
  color: var(--el-color-danger, #f56c6c);
}
.wsf-hint {
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
  line-height: 1.55;
}
.wsf-select {
  width: 100%;
}
.wsf-opt {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.wsf-opt-label {
  font-weight: 600;
}
.wsf-opt-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.wsf-mode {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.wsf-mode-chip {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 10px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-body);
  font-weight: 600;
  border: 1px solid var(--border-color, rgba(120, 120, 140, 0.24));
  color: var(--text-primary);
  background: var(--fill-quaternary, rgba(120, 120, 140, 0.08));
}
.wsf-mode-chip.is-daily {
  color: var(--el-color-success, #67c23a);
  border-color: currentColor;
}
.wsf-mode-text {
  font-size: var(--fs-body);
  color: var(--text-regular);
}
.wsf-loc-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
</style>
