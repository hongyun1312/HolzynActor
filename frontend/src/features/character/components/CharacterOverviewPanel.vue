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

  Character detail · Overview tab.

  The panel takes only the character and its growth entry. It owns the detail collapse
  state and resets it when the character changes; long descriptions stay collapsed.
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState
      size="inline"
      icon="ic_public_contacts"
      :title="t('character.overview.selectCharacter')"
    />
  </div>
  <template v-else>
    <div class="ov-grid">
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.name') }}</span
        ><span class="v">{{ character.name }}</span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.title') }}</span
        ><span class="v">{{ character.title || '—' }}</span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.type') }}</span
        ><span class="v">{{
          character.type === 'common'
            ? t('character.overview.commonType')
            : t('character.overview.specialNpc')
        }}</span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.protagonist') }}</span
        ><span class="v">{{
          character.isProtagonist === 1
            ? t('character.overview.yes')
            : t('character.overview.no')
        }}</span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.location') }}</span
        ><span class="v">
          <template v-if="character.location"
            >{{ character.location
            }}<el-tag v-if="character.locationId" size="small" type="success" effect="plain">{{
              t('character.overview.landed')
            }}</el-tag></template
          >
          <template v-else>—</template>
        </span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.importance') }}</span
        ><span class="v"><el-rate :model-value="character.importance" disabled size="small" /></span>
      </div>
      <!-- Lifecycle data: age, stage and cognition tier -->
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.age') }}</span
        ><span class="v">
          <!-- Missing ages show a dash rather than a dangling unit. -->
          <template v-if="hasAge">{{
            t('character.overview.ageYears', { age: growth.age })
          }}</template>
          <template v-else>—</template>
        </span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.stage') }}</span
        ><span class="v">
          <template v-if="growth">
            {{ growth.stageLabel || growth.stage || '—' }}
            <el-tag v-if="growth.stage === 'DECEASED'" size="small" type="danger" effect="dark">{{
              t('character.overview.deceased')
            }}</el-tag>
            <el-tag
              v-else-if="growth.stage === 'INFANT'"
              size="small"
              type="warning"
              effect="plain"
              >{{ t('character.overview.infant') }}</el-tag
            >
          </template>
          <template v-else>—</template>
        </span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.tier') }}</span
        ><span class="v">
          <template v-if="growth">
            <el-tag size="small" :type="tierTag(growth.tier)" effect="plain">{{ tierLabel(growth.tier) }}</el-tag>
          </template>
          <template v-else>—</template>
        </span>
      </div>
      <div class="ov-item">
        <span class="k">{{ t('character.overview.fields.profile') }}</span
        ><span class="v">
          <el-tag v-if="character.hasCard" size="small" type="success">{{
            t('character.overview.profileGenerated')
          }}</el-tag>
          <el-tag v-else size="small" type="info">{{
            t('character.overview.profileMissing')
          }}</el-tag>
        </span>
      </div>
    </div>
    <div class="ov-detail">
      <div class="ov-detail-label">
        {{ t('character.overview.detailLabel') }}
        <el-tooltip
          placement="top"
          :content="t('character.overview.detailTooltip')"
        >
          <span class="ov-detail-info">ⓘ</span>
        </el-tooltip>
      </div>
      <!-- Long text uses a readable measure, stays collapsed and offers a profile entry. -->
      <div class="ov-detail-text prose-measure">
        {{ detailText }}
      </div>
      <div class="ov-detail-ops">
        <button v-if="isDetailLong" type="button" class="ov-detail-btn" @click="detailExpanded = !detailExpanded">
          {{
            detailExpanded
              ? t('character.overview.detailCollapse')
              : t('character.overview.detailExpand')
          }}
        </button>
        <button v-if="character.hasCard" type="button" class="ov-detail-btn is-link" @click="emit('open-card')">
          {{ t('character.overview.viewProfile') }}
        </button>
      </div>
    </div>
    <el-button size="small" text type="primary" @click="emit('edit')">{{
      t('character.overview.editProfile')
    }}</el-button>
  </template>
</template>

<script setup>
/** Character overview panel. */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import EmptyState from '@/shared/components/EmptyState.vue'

const { t } = useI18n()

const props = defineProps({
  /** Selected character; null shows the guide empty state */
  character: { type: Object, default: null },
  /** Growth entry for the character; null renders dashes */
  growth: { type: Object, default: null }
})

const emit = defineEmits(['edit', 'open-card'])

/** Whether details are expanded. */
const detailExpanded = ref(false)
/** Only long descriptions get an expand button. */
const isDetailLong = computed(() => String(props.character?.detail || '').length > 220)

/** Visible characters before truncation. */
const CLAMP_CHARS = 240

/** Truncated text; truncating by characters avoids partial lines at any font size. */
const detailText = computed(() => {
  const full = String(props.character?.detail || '—')
  if (detailExpanded.value || !isDetailLong.value || full.length <= CLAMP_CHARS) return full
  return full.slice(0, CLAMP_CHARS).replace(/\s+$/, '') + '…'
})

/** Age is displayable when it is not null or undefined. */
const hasAge = computed(() => props.growth && props.growth.age !== null && props.growth.age !== undefined)

// Reset the expand state when the character changes.
watch(
  () => props.character?.id,
  () => {
    detailExpanded.value = false
  }
)

/** User-facing cognition tier labels. */
function tierLabel(tier) {
  return ['dormant', 'ambient', 'focus'].includes(tier)
    ? t(`character.overview.tierLabels.${tier}`)
    : tier || '—'
}

/** Tag color for a cognition tier. */
function tierTag(t) {
  return { dormant: 'info', ambient: 'warning', focus: 'success' }[t] || 'info'
}
</script>

<style scoped>
.main-empty {
  border: none;
  box-shadow: none;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
}

/* Overview key-value grid */
.ov-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 10px 20px;
  margin-bottom: 16px;
}
.ov-item {
  display: flex;
  gap: 8px;
  align-items: center;
}
.ov-item .k {
  color: var(--text-secondary);
  font-size: var(--fs-body);
  width: 64px;
  flex-shrink: 0;
}
.ov-item .v {
  color: var(--text-primary);
  font-size: var(--fs-body);
}
.ov-detail {
  margin-bottom: 8px;
}
.ov-detail-label {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  margin-bottom: 6px;
}
.ov-detail-info {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  cursor: help;
}
.ov-detail-text {
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  padding: 12px;
}
/* Truncation happens in detailText; this only keeps the reading layout. */
.ov-detail-ops {
  display: flex;
  gap: 12px;
  margin-top: 4px;
}
.ov-detail-btn {
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 0;
  color: var(--text-tertiary);
  font-size: var(--fs-body-sm);
}
.ov-detail-btn:hover {
  color: var(--accent-text);
  text-decoration: underline;
}
.ov-detail-btn.is-link {
  color: var(--accent-text);
}
</style>
