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
    :model-value="visible"
    :title="t('dialogue.consolidate.title')"
    width="560px"
    append-to-body
    @update:model-value="v => $emit('update:visible', v)"
  >
    <div v-if="loading" class="dcc-loading">{{ t('dialogue.consolidate.loading') }}</div>
    <template v-else>
      <p class="dcc-tip">
        {{ t('dialogue.consolidate.introLead') }}<b>{{ t('dialogue.consolidate.introBold') }}</b
        >{{ t('dialogue.consolidate.introTail') }}
      </p>
      <div v-if="!card || !card.characters || !card.characters.length" class="dcc-empty">
        {{ t('dialogue.consolidate.empty') }}
      </div>
      <div v-else class="dcc-cards">
        <div v-for="c in card.characters" :key="c.characterRef" class="dcc-card">
          <div class="dcc-head">
            <span class="dcc-name">{{ c.characterName || c.characterRef }}</span>
            <span class="dcc-rel">
              {{ t('dialogue.consolidate.affinity') }} {{ c.currentAffinity ?? 0 }} →
              <b>{{ c.proposedAffinity ?? 0 }}</b> · {{ t('dialogue.consolidate.trust') }}
              {{ c.currentTrust ?? 0 }} → <b>{{ c.proposedTrust ?? 0 }}</b>
            </span>
          </div>
          <div class="dcc-stage">
            {{ t('dialogue.consolidate.stage') }}
            <span class="dcc-stage-new">{{
              c.stage || c.currentStage || t('dialogue.consolidate.unchanged')
            }}</span>
            <template v-if="c.stage && c.stage !== c.currentStage">
              <span class="dcc-stage-arrow">{{
                t('dialogue.consolidate.stageFrom', { stage: c.currentStage })
              }}</span>
            </template>
          </div>
          <div v-if="c.stateSummary" class="dcc-line">
            <span class="dcc-k">{{ t('dialogue.consolidate.summary') }}</span>{{ c.stateSummary }}
          </div>
          <div v-if="c.note" class="dcc-line">
            <span class="dcc-k">{{ t('dialogue.consolidate.note') }}</span>{{ c.note }}
          </div>
          <div v-if="c.memoryPoints && c.memoryPoints.length" class="dcc-line">
            <span class="dcc-k">{{ t('dialogue.consolidate.memory') }}</span>
            <ul class="dcc-mem">
              <li v-for="(p, i) in c.memoryPoints" :key="i">{{ p }}</li>
            </ul>
          </div>
        </div>
      </div>
    </template>
    <template #footer>
      <el-button :disabled="loading" @click="$emit('cancel')">{{ t('common.action.cancel') }}</el-button>
      <el-button
        type="primary"
        :loading="loading"
        :disabled="!card || !card.characters || !card.characters.length"
        @click="$emit('confirm')"
      >{{ t('dialogue.consolidate.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 对谈沉淀确认卡片（设计 §11.2 DialogueConsolidateButton 的确认卡片）。
 * <p>职责：展示「沉淀将写入什么」——每位对谈角色的关系 delta（当前 → 沉淀后）与
 * NPC 记忆要点；确认后由 DialogueView 调 apply 落库。只做展示与事件转发。</p>
 */
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** 弹窗可见性（v-model） */
  visible: { type: Boolean, default: false },
  /** preview 加载中（AI 抽取） */
  loading: { type: Boolean, default: false },
  /** 确认卡片数据（DialogueConsolidationVO） */
  card: { type: Object, default: null }
})
defineEmits(['update:visible', 'confirm', 'cancel'])
</script>

<style scoped>
.dcc-loading { padding: 24px 8px; text-align: center; color: var(--text-secondary); font-size: var(--fs-body); }
.dcc-tip { font-size: var(--fs-body-sm); color: var(--text-secondary); line-height: 1.7; margin: 0 0 12px; }
.dcc-empty { padding: 20px 8px; text-align: center; color: var(--text-tertiary); font-size: var(--fs-body); }
.dcc-cards { display: flex; flex-direction: column; gap: 10px; max-height: 46vh; overflow-y: auto; }
.dcc-card {
  border: 1px solid var(--border-l2); border-radius: var(--radius-md);
  background: var(--bg-layer-2); padding: 10px 12px;
}
.dcc-head { display: flex; align-items: baseline; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.dcc-name { font-weight: 700; color: var(--text-primary); font-size: var(--fs-subtitle); }
.dcc-rel { font-size: var(--fs-body-sm); color: var(--text-secondary); }
.dcc-rel b { color: var(--state-primary); }
.dcc-stage { font-size: var(--fs-body-sm); color: var(--text-primary); margin-top: 6px; }
.dcc-stage-new { color: var(--state-primary); font-weight: 600; }
.dcc-stage-arrow { color: var(--text-tertiary); font-size: var(--fs-meta); }
.dcc-line { font-size: var(--fs-body-sm); color: var(--text-secondary); margin-top: 6px; line-height: 1.6; }
.dcc-k { display: inline-block; color: var(--text-tertiary); margin-right: 6px; font-size: var(--fs-meta); }
.dcc-mem { margin: 4px 0 0; padding-left: 18px; }
.dcc-mem li { font-size: var(--fs-body-sm); color: var(--text-primary); line-height: 1.6; }
</style>
