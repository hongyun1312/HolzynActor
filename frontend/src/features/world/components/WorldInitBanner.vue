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

  WorldInitBanner: banner shown while a world is not fully initialised.
  The parent supplies the initialisation status.
-->
<template>
  <div v-if="initStatus && !initComplete" class="init-banner tech-card">
    <div class="ib-text">
      <div class="ib-title">
        {{ t('worldDetail.init.title') }}
        <el-tag size="small" type="warning" effect="plain">{{ initProgressText }}</el-tag>
      </div>
      <div class="ib-desc">
        {{ initStatus.message || t('worldDetail.init.defaultMessage') }}
      </div>
    </div>
    <div class="ib-ops">
      <el-button size="small" @click="emit('refresh')">{{ t('worldDetail.init.refresh') }}</el-button>
      <el-button size="small" type="primary" @click="emit('go-init')">
        <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;{{ t('worldDetail.init.goInit') }}
      </el-button>
    </div>
  </div>
</template>

<script setup>
/**
 * World initialisation banner. A null status is treated as complete so the banner
 * does not bother the user when the status could not be read.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Initialisation status; null when unavailable. */
  initStatus: { type: Object, default: null }
})

const emit = defineEmits(['refresh', 'go-init'])

const initComplete = computed(() => {
  const s = props.initStatus
  if (!s) return true
  return !!s.complete
})

const initProgressText = computed(() => {
  const s = props.initStatus
  if (!s) return ''
  return t('worldDetail.init.progress', {
    requiredDone: s.requiredDoneCount,
    requiredTotal: s.requiredTotalCount,
    done: s.doneCount,
    total: s.totalCount
  })
})
</script>

<style scoped>
.init-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 18px;
  margin-bottom: 12px;
  border-left: 3px solid var(--el-color-warning, #e6a23c);
}
.ib-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.ib-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-subtitle);
  font-weight: 700;
  color: var(--text-primary);
}
.ib-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.6;
}
.ib-ops {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}
@media (max-width: 900px) {
  .init-banner {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
