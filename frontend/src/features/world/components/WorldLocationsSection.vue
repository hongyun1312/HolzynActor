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

  WorldLocationsSection: worldview location table section. The shared table loads and
  saves its own rows; this component only passes projectId and renders the heading.
-->
<template>
  <div class="world-card tech-card">
    <div class="wc-title-row">
      <span class="wc-title">{{ t('worldDetail.locations.title') }}</span>
      <el-tag size="small" type="info" effect="plain">{{ t('worldDetail.locations.badge') }}</el-tag>
    </div>
    <div class="loc-hint">
      {{ t('worldDetail.locations.hint') }}
    </div>
    <WorldLocationTable :project-id="projectId" editable extractable />
  </div>
</template>

<script setup>
/**
 * World location table section. It has no emits; the table owns all editing actions.
 */
import WorldLocationTable from '@/shared/components/WorldLocationTable.vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Project id for loading and saving locations. */
  projectId: { type: [String, Number], required: true }
})
</script>

<style scoped>
.world-card {
  padding: 20px 24px;
}
.wc-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}
.wc-title {
  font-weight: 700;
  color: var(--text-primary);
}
.loc-hint {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  margin-bottom: 12px;
  line-height: 1.6;
}
</style>
