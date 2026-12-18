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
  <!-- `data-tour` target for the onboarding spotlight. Below 1024 this panel collapses into an
       overlay drawer and is hidden by default, so the same attribute also sits on the "对谈详情"
       toggle in DialogueView; the tour picks the first visible match in DOM order. -->
  <aside class="dialogue-context" data-tour="dlg-context">
    <!-- Empty state: one line, not a second empty card with a second CTA. A side panel must not
         compete with the centre column, which already owns the only "new conversation" action. -->
    <section v-if="!session" class="dctx-guide">
      <div class="dctx-guide-title">{{ t('dialogue.context.guide.title') }}</div>
      <p class="dctx-guide-desc">
        {{ t('dialogue.context.guide.lead') }}<b>{{ t('dialogue.context.guide.profile') }}</b
        >{{ t('dialogue.context.guide.afterProfile') }}<b>{{ t('dialogue.context.guide.relation') }}</b
        >{{ t('dialogue.context.guide.afterRelation') }}<b>{{ t('dialogue.context.guide.worldbook') }}</b
        >{{ t('dialogue.context.guide.conjunction') }}<b>{{ t('dialogue.context.guide.authorNote') }}</b
        >{{ t('dialogue.context.guide.tail') }}
      </p>
    </section>

    <template v-else>
      <!-- ============ Frozen clock: the world is paused while you chat ============ -->
      <section class="dctx-card" :class="{ 'is-collapsed': !open.frozen }">
        <div
          class="dctx-head"
          role="button"
          tabindex="0"
          :aria-expanded="open.frozen"
          @click="toggle('frozen')"
          @keydown.enter.prevent="toggle('frozen')"
          @keydown.space.prevent="toggle('frozen')"
        >
          <el-icon class="dctx-head-icon" :size="14"><HIcon name="AlarmClock" /></el-icon>
          <span class="dctx-head-title">{{ t('dialogue.context.frozen.title') }}</span>
          <span class="dctx-head-badges">
            <el-tag size="small" type="warning" effect="plain">{{ t('dialogue.context.frozen.state') }}</el-tag>
          </span>
          <span class="dctx-chev" aria-hidden="true"></span>
        </div>
        <div v-show="open.frozen" class="dctx-body">
          <div class="dctx-time">
            {{ session?.frozenTimeText || t('dialogue.context.frozen.noSnapshot') }}
          </div>
          <p class="dctx-hint">{{ t('dialogue.context.frozen.hint') }}</p>
          <el-button
            size="small"
            plain
            type="primary"
            class="dctx-resume"
            :loading="resuming"
            :title="t('dialogue.context.frozen.resumeTitle')"
            @click="$emit('resume-world')"
          >
            <el-icon :size="13"><HIcon name="VideoPlay" /></el-icon>&nbsp;{{ t('dialogue.context.frozen.resume') }}
          </el-button>
        </div>
        <div v-show="!open.frozen" class="dctx-sub-inline">
          {{ session?.frozenTimeText || t('dialogue.context.frozen.live') }}
        </div>
      </section>

      <!-- ============ Relation with the player: the card read most while chatting ============ -->
      <section class="dctx-card" :class="{ 'is-collapsed': !open.relation }">
        <div
          class="dctx-head"
          role="button"
          tabindex="0"
          :aria-expanded="open.relation"
          @click="toggle('relation')"
          @keydown.enter.prevent="toggle('relation')"
          @keydown.space.prevent="toggle('relation')"
        >
          <el-icon class="dctx-head-icon" :size="14"><HIcon name="Connection" /></el-icon>
          <span class="dctx-head-title">{{ t('dialogue.context.relation.title') }}</span>
          <span class="dctx-head-badges">
            <span v-if="relLoading" class="dctx-dim">{{ t('common.state.loading') }}</span>
            <template v-else>
              <span class="dctx-stat"
                ><i>{{ t('dialogue.context.relation.affinity') }}</i
                ><b>{{ row.affinity ?? 0 }}</b></span
              >
              <span class="dctx-stat"
                ><i>{{ t('dialogue.context.relation.trust') }}</i
                ><b>{{ row.trust ?? 0 }}</b></span
              >
              <span class="dctx-chip">{{ stageLabel(row.stage || '陌生') }}</span>
            </template>
          </span>
          <span class="dctx-head-ops" @click.stop>
            <el-button v-if="session?.characterRef" size="small" text type="primary" @click="openRelEdit">{{
              t('common.action.edit')
            }}</el-button>
          </span>
          <span class="dctx-chev" aria-hidden="true"></span>
        </div>
        <div v-show="open.relation" class="dctx-body">
          <template v-if="!session?.characterRef">
            <div class="dctx-dim">{{ t('dialogue.context.relation.noGroupRelation') }}</div>
          </template>
          <template v-else>
            <p class="dctx-hint">{{ t('dialogue.context.relation.hint') }}</p>
            <div v-if="settingText" class="dctx-quote">{{ settingText }}</div>
            <div v-if="row.note" class="dctx-dim">
              {{ t('dialogue.context.relation.note', { note: row.note }) }}
            </div>
            <div v-if="row.stateSummary" class="dctx-dim">
              {{ t('dialogue.context.relation.recent', { summary: row.stateSummary }) }}
            </div>
            <div
              v-if="
                !settingText && !row.note && !row.stateSummary && (row.affinity ?? 0) === 0 && (row.trust ?? 0) === 0
              "
              class="dctx-dim"
            >
              {{
                t('dialogue.context.relation.empty', {
                  stage: stageLabel('陌生'),
                  name: session.characterName || t('dialogue.common.character')
                })
              }}
            </div>
            <div class="dctx-rel-link" @click="goRelSettings">
              {{ t('dialogue.context.relation.profileLink') }}
            </div>
          </template>
        </div>
      </section>

      <!-- ============ Character card: a summary here, the full eleven dimensions in a dialog ============ -->
      <section class="dctx-card" :class="{ 'is-collapsed': !open.card }">
        <div
          class="dctx-head"
          role="button"
          tabindex="0"
          :aria-expanded="open.card"
          @click="toggle('card')"
          @keydown.enter.prevent="toggle('card')"
          @keydown.space.prevent="toggle('card')"
        >
          <el-icon class="dctx-head-icon" :size="14"><HIcon name="User" /></el-icon>
          <span class="dctx-head-title">{{ t('dialogue.context.card.title') }}</span>
          <span class="dctx-head-badges">
            <span class="dctx-chip">{{ session?.characterName || t('dialogue.common.group') }}</span>
            <span v-if="cardMeta.version != null" class="dctx-chip-plain">v{{ cardMeta.version }}</span>
          </span>
          <span class="dctx-chev" aria-hidden="true"></span>
        </div>
        <div v-show="open.card" class="dctx-body">
          <div v-if="!session?.characterRef" class="dctx-dim">
            {{ t('dialogue.context.card.groupNotice') }}
          </div>
          <div v-else-if="!card" class="dctx-dim">{{ t('dialogue.context.card.missing') }}</div>
          <template v-else>
            <p class="dctx-hint">{{ t('dialogue.context.card.hint') }}</p>
            <div v-for="(r, i) in cardSummary" :key="i" class="dctx-kv">
              <span class="dctx-kv-k">{{ r.label }}</span>
              <span class="dctx-kv-v">{{ r.value }}</span>
            </div>
            <div v-if="!cardSummary.length" class="dctx-dim">{{ t('dialogue.context.card.missingText') }}</div>
            <el-button size="small" plain class="dctx-wide-btn" @click="cardDialog.visible = true">
              <el-icon><HIcon name="Reading" /></el-icon>&nbsp;{{ t('dialogue.context.card.viewFull') }}
            </el-button>
          </template>
        </div>
      </section>

      <!-- ============ Worldbook: collapsed by default, the badge carries the entry count ============ -->
      <section class="dctx-card" :class="{ 'is-collapsed': !open.worldbook }">
        <div
          class="dctx-head"
          role="button"
          tabindex="0"
          :aria-expanded="open.worldbook"
          @click="toggle('worldbook')"
          @keydown.enter.prevent="toggle('worldbook')"
          @keydown.space.prevent="toggle('worldbook')"
        >
          <el-icon class="dctx-head-icon" :size="14"><HIcon name="Collection" /></el-icon>
          <span class="dctx-head-title">{{ t('dialogue.context.worldbook.title') }}</span>
          <span class="dctx-head-badges">
            <span v-if="wbLoading" class="dctx-dim">{{ t('common.state.loading') }}</span>
            <span v-else class="dctx-chip-plain">{{
              t('dialogue.context.worldbook.count', { count: worldbook.length })
            }}</span>
          </span>
          <span class="dctx-head-ops" @click.stop>
            <el-button size="small" text type="primary" @click="openWbEdit(null)"
              >+ {{ t('common.action.add') }}</el-button
            >
          </span>
          <span class="dctx-chev" aria-hidden="true"></span>
        </div>
        <div v-show="open.worldbook" class="dctx-body">
          <p class="dctx-hint">{{ t('dialogue.context.worldbook.hint') }}</p>
          <div v-if="!worldbook.length" class="dctx-dim">
            {{ t('dialogue.context.worldbook.empty') }}
          </div>
          <div v-for="w in worldbook" :key="w.id" class="dctx-wb-item">
            <div class="dctx-wb-head">
              <el-tag size="small" :type="w.enabled ? 'primary' : 'info'" effect="plain">{{ w.keyword }}</el-tag>
              <span class="dctx-wb-pri">#{{ w.priority ?? 0 }}</span>
              <!-- The switch stays inline because toggling is the frequent action; edit and delete
                   drop into a menu so a five-entry list does not carry ten extra buttons. -->
              <span class="dctx-wb-ops">
                <el-switch size="small" :model-value="!!w.enabled" @change="(v) => toggleWb(w, v)" />
                <el-dropdown
                  class="dctx-more"
                  trigger="click"
                  placement="bottom-end"
                  @command="(c) => onWbCommand(c, w)"
                >
                  <el-button size="small" text class="dctx-more-btn" :title="t('dialogue.context.worldbook.more')"
                    >⋯</el-button
                  >
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item command="edit">{{ t('common.action.edit') }}</el-dropdown-item>
                      <el-dropdown-item command="delete" divided>{{ t('common.action.delete') }}</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </span>
            </div>
            <div class="dctx-wb-content">
              {{ w.content || t('dialogue.context.worldbook.emptyContent') }}
            </div>
          </div>
        </div>
      </section>

      <!-- ============ Author note and the over-window summary ============ -->
      <section class="dctx-card" :class="{ 'is-collapsed': !open.note }">
        <div
          class="dctx-head"
          role="button"
          tabindex="0"
          :aria-expanded="open.note"
          @click="toggle('note')"
          @keydown.enter.prevent="toggle('note')"
          @keydown.space.prevent="toggle('note')"
        >
          <el-icon class="dctx-head-icon" :size="14"><HIcon name="EditPen" /></el-icon>
          <span class="dctx-head-title">{{ t('dialogue.context.note.title') }}</span>
          <span class="dctx-head-badges">
            <span class="dctx-chip-plain">{{
              cfg?.authorNote ? t('dialogue.context.note.set') : t('dialogue.context.note.unset')
            }}</span>
          </span>
          <span class="dctx-head-ops" @click.stop>
            <el-button size="small" text type="primary" @click="openNoteEdit">{{ t('common.action.edit') }}</el-button>
          </span>
          <span class="dctx-chev" aria-hidden="true"></span>
        </div>
        <div v-show="open.note" class="dctx-body">
          <p class="dctx-hint">{{ t('dialogue.context.note.hint') }}</p>
          <div v-if="cfg?.authorNote" class="dctx-quote">{{ cfg.authorNote }}</div>
          <div v-else class="dctx-dim">{{ t('dialogue.context.note.empty') }}</div>
          <div v-if="cfg?.authorNote" class="dctx-note-meta">
            {{
              t('dialogue.context.note.meta', {
                position: depthLabel(cfg.authorNoteDepth),
                count: cfg.authorNoteFrequency
              })
            }}
          </div>
          <div v-if="cfg?.summary" class="dctx-note-meta">
            {{
              t('dialogue.context.note.summary', {
                watermark: cfg.summaryMessageCount,
                window: cfg.historyWindow,
                summary: cfg.summary.length > 60 ? cfg.summary.slice(0, 60) + '…' : cfg.summary
              })
            }}
          </div>
        </div>
      </section>

      <!-- ============ Context usage: the collapsed badge already shows count and tokens ============ -->
      <section class="dctx-card" :class="{ 'is-collapsed': !open.usage }">
        <div
          class="dctx-head"
          role="button"
          tabindex="0"
          :aria-expanded="open.usage"
          @click="toggle('usage')"
          @keydown.enter.prevent="toggle('usage')"
          @keydown.space.prevent="toggle('usage')"
        >
          <el-icon class="dctx-head-icon" :size="14"><HIcon name="DataAnalysis" /></el-icon>
          <span class="dctx-head-title">{{ t('dialogue.context.usage.title') }}</span>
          <span class="dctx-head-badges">
            <span class="dctx-chip-plain">{{ usageLine }}</span>
          </span>
          <span class="dctx-chev" aria-hidden="true"></span>
        </div>
        <div v-show="open.usage" class="dctx-body">
          <p class="dctx-hint">{{ t('dialogue.context.usage.hint') }}</p>
          <div class="dctx-usage">
            <div class="dctx-usage-row">
              <span>{{ t('dialogue.context.usage.messagesLabel') }}</span>
              <b>{{
                t('dialogue.context.usage.messagesValue', {
                  count: usage?.messageCount ?? props.messagesCount
                })
              }}</b>
            </div>
            <div class="dctx-usage-row">
              <span>{{ t('dialogue.context.usage.charsLabel') }}</span>
              <b>{{
                t('dialogue.context.usage.charsValue', {
                  count: usage?.contextChars ?? props.contextChars
                })
              }}</b>
            </div>
            <div class="dctx-usage-row">
              <span>{{ t('dialogue.context.usage.tokensLabel') }}</span>
              <b>{{
                t('dialogue.context.usage.tokensValue', {
                  count: usage?.estimateTokens ?? estimateTokens
                })
              }}</b>
            </div>
            <div v-if="(usage?.summaryChars ?? 0) > 0" class="dctx-usage-row">
              <span>{{ t('dialogue.context.usage.summaryLabel') }}</span>
              <b>{{ t('dialogue.context.usage.summaryValue', { count: usage.summaryChars }) }}</b>
            </div>
            <div v-if="(usage?.worldbookChars ?? 0) > 0" class="dctx-usage-row">
              <span>{{ t('dialogue.context.usage.worldbookLabel') }}</span>
              <b>{{ t('dialogue.context.usage.worldbookValue', { count: usage.worldbookChars }) }}</b>
            </div>
            <div v-if="(usage?.authorNoteChars ?? 0) > 0" class="dctx-usage-row">
              <span>{{ t('dialogue.context.usage.authorNoteLabel') }}</span>
              <b>{{ t('dialogue.context.usage.authorNoteValue', { count: usage.authorNoteChars }) }}</b>
            </div>
          </div>
          <div class="dctx-dim">{{ t('dialogue.context.usage.note') }}</div>
        </div>
      </section>
    </template>

    <!-- Full character archive: eleven dimensions do not fit a 340px rail, so they open wide -->
    <el-dialog
      v-model="cardDialog.visible"
      :title="
        t('dialogue.context.card.dialogTitle', {
          name: session?.characterName || t('dialogue.common.character')
        })
      "
      width="min(960px, 94vw)"
      top="6vh"
    >
      <div class="dctx-archive-body">
        <PersonaArchivePanel v-if="card" :card="card" :character-name="session?.characterName" />
        <div v-else class="dctx-dim">{{ t('dialogue.context.card.loadFailed') }}</div>
      </div>
    </el-dialog>

    <!-- Relation editor -->
    <el-dialog
      v-model="relEdit.visible"
      :title="
        t('dialogue.context.relationEdit.title', {
          name: session?.characterName || t('dialogue.common.character')
        })
      "
      width="540px"
    >
      <el-form label-position="top">
        <el-form-item :label="t('dialogue.context.relationEdit.pastLabel')">
          <el-input
            v-model="relEdit.past"
            type="textarea"
            :rows="2"
            maxlength="300"
            :placeholder="t('dialogue.context.relationEdit.pastPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('dialogue.context.relationEdit.identityLabel')">
          <el-input
            v-model="relEdit.identity"
            type="textarea"
            :rows="2"
            maxlength="200"
            :placeholder="t('dialogue.context.relationEdit.identityPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('dialogue.context.relationEdit.attitudeLabel')">
          <el-input
            v-model="relEdit.attitude"
            type="textarea"
            :rows="2"
            maxlength="200"
            :placeholder="t('dialogue.context.relationEdit.attitudePlaceholder')"
          />
        </el-form-item>
        <div class="dctx-rel-edit-row">
          <el-form-item :label="t('dialogue.context.relation.affinity')">
            <el-slider
              v-model="relEdit.affinity"
              :min="0"
              :max="100"
              show-input
              :show-input-controls="false"
              size="small"
            />
          </el-form-item>
          <el-form-item :label="t('dialogue.context.relation.trust')">
            <el-slider
              v-model="relEdit.trust"
              :min="0"
              :max="100"
              show-input
              :show-input-controls="false"
              size="small"
            />
          </el-form-item>
        </div>
        <div class="dctx-rel-edit-row">
          <el-form-item :label="t('dialogue.context.relationEdit.stage')">
            <el-select v-model="relEdit.stage" style="width: 150px">
              <el-option v-for="s in STAGES" :key="s" :label="stageLabel(s)" :value="s" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('dialogue.context.relationEdit.noteLabel')">
            <el-input
              v-model="relEdit.note"
              maxlength="200"
              clearable
              :placeholder="t('dialogue.context.relationEdit.notePlaceholder')"
            />
          </el-form-item>
        </div>
      </el-form>
      <div class="dctx-rel-edit-tip">{{ t('dialogue.context.relationEdit.tip') }}</div>
      <template #footer>
        <el-button @click="relEdit.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="relSaving" @click="saveRelEdit">{{ t('common.action.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- Worldbook entry editor -->
    <el-dialog
      v-model="wbEdit.visible"
      :title="wbEdit.id ? t('dialogue.context.worldbook.editTitle') : t('dialogue.context.worldbook.addTitle')"
      width="520px"
    >
      <el-form label-position="top">
        <el-form-item :label="t('dialogue.context.worldbook.keyword')" required>
          <el-input
            v-model="wbEdit.keyword"
            maxlength="100"
            :placeholder="t('dialogue.context.worldbook.keywordPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('dialogue.context.worldbook.content')">
          <el-input
            v-model="wbEdit.content"
            type="textarea"
            :rows="4"
            :placeholder="t('dialogue.context.worldbook.contentPlaceholder')"
          />
        </el-form-item>
        <div class="dctx-rel-edit-row">
          <el-form-item :label="t('dialogue.context.worldbook.enabled')">
            <el-switch v-model="wbEdit.enabled" />
          </el-form-item>
          <el-form-item :label="t('dialogue.context.worldbook.priority')">
            <el-input-number v-model="wbEdit.priority" :min="0" :max="99" size="small" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="wbEdit.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="wbSaving" :disabled="!wbEdit.keyword.trim()" @click="saveWbEdit">{{
          t('common.action.save')
        }}</el-button>
      </template>
    </el-dialog>

    <!-- Author note editor -->
    <el-dialog v-model="noteEdit.visible" :title="t('dialogue.context.note.editTitle')" width="540px">
      <el-form label-position="top">
        <el-form-item :label="t('dialogue.context.note.content')">
          <el-input
            v-model="noteEdit.authorNote"
            type="textarea"
            :rows="3"
            maxlength="1000"
            :placeholder="t('dialogue.context.note.contentPlaceholder')"
          />
        </el-form-item>
        <div class="dctx-rel-edit-row">
          <el-form-item :label="t('dialogue.context.note.depth')">
            <el-select v-model="noteEdit.authorNoteDepth" style="width: 100%">
              <el-option :value="0" :label="t('dialogue.context.depth.option0')" />
              <el-option :value="1" :label="t('dialogue.context.depth.option1')" />
              <el-option :value="2" :label="t('dialogue.context.depth.option2')" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('dialogue.context.note.frequency')">
            <el-input-number v-model="noteEdit.authorNoteFrequency" :min="1" :max="99" size="small" />
          </el-form-item>
        </div>
      </el-form>
      <div class="dctx-rel-edit-tip">{{ t('dialogue.context.note.tip') }}</div>
      <template #footer>
        <el-button @click="noteEdit.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="noteSaving" @click="saveNoteEdit">{{ t('common.action.save') }}</el-button>
      </template>
    </el-dialog>
  </aside>
</template>

<script setup>
/**
 * Conversation context panel (right rail).
 *
 * Holds the frozen clock, the player/character relation, a character-card summary, session
 * worldbook entries, the author note and the context usage estimate. Each card collapses to its
 * header and the open set persists in localStorage, because a full character archive used to push
 * this 340px rail several thousand pixels tall.
 *
 * Data: /api/player-profile plus the world profile relations endpoint; the per-session
 * worldbook, context-config and usage endpoints.
 */
import { ref, reactive, computed, watch, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import {
  fetchPlayerProfile,
  savePlayerRelationSetting,
  fetchPlayerRelations,
  savePlayerRelation,
  fetchDialogueWorldbook,
  createDialogueWorldbook,
  updateDialogueWorldbook,
  deleteDialogueWorldbook,
  fetchDialogueContextConfig,
  saveDialogueAuthorNote,
  fetchDialogueUsage
} from '@/shared/api'
import PersonaArchivePanel from '@/features/character/components/PersonaArchivePanel.vue'
import { buildArchive, splitDimLine } from '@/features/character/personaArchive'

const props = defineProps({
  /** Active conversation session */
  session: { type: Object, default: null },
  /** Character card payload (fetchCharacterCard result) */
  card: { type: Object, default: null },
  /** Message count of the session */
  messagesCount: { type: Number, default: 0 },
  /** Total body characters across the session */
  contextChars: { type: Number, default: 0 },
  /** World resume request in flight */
  resuming: { type: Boolean, default: false }
})
defineEmits(['resume-world', 'create'])

const route = useRoute()
const router = useRouter()
const projectId = Number(route.params.id)
const { t } = useI18n()

const STAGES = ['陌生', '相识', '相熟', '熟络', '亲密', '知己']
const STAGE_LABELS = {
  陌生: () => t('dialogue.context.stages.stranger'),
  相识: () => t('dialogue.context.stages.acquaintance'),
  相熟: () => t('dialogue.context.stages.familiar'),
  熟络: () => t('dialogue.context.stages.close'),
  亲密: () => t('dialogue.context.stages.intimate'),
  知己: () => t('dialogue.context.stages.confidant')
}
const DEPTH_LABELS = {
  0: () => t('dialogue.context.depth.systemStart'),
  1: () => t('dialogue.context.depth.systemEnd'),
  2: () => t('dialogue.context.depth.dynamicStart')
}
const SUMMARY_LABEL_KEYS = {
  姓名: 'dialogue.context.identity.name',
  性别: 'dialogue.context.identity.gender',
  出生: 'dialogue.context.identity.birth',
  阶层: 'dialogue.context.identity.class',
  谋生: 'dialogue.context.identity.livelihood',
  声望: 'dialogue.context.identity.reputation'
}

function stageLabel(value) {
  return (STAGE_LABELS[value] && STAGE_LABELS[value]()) || value || ''
}

// ==================== Collapse state ====================
/** Where the open/closed set persists, so the rail opens the same way next time */
const OPEN_KEY = 'holzyn-actor.dialogue.context.open.v1'
/** Frozen clock and relation start open; the other four are reference material */
const DEFAULT_OPEN = { frozen: true, relation: true, card: false, worldbook: false, note: false, usage: false }

function loadOpen() {
  try {
    const raw = localStorage.getItem(OPEN_KEY)
    if (raw) return { ...DEFAULT_OPEN, ...JSON.parse(raw) }
  } catch (_) {
    /* corrupt payload falls back to the defaults */
  }
  return { ...DEFAULT_OPEN }
}

const open = reactive(loadOpen())

/** Flip one card and persist the set */
function toggle(key) {
  open[key] = !open[key]
  try {
    localStorage.setItem(OPEN_KEY, JSON.stringify(open))
  } catch (_) {
    /* storage full or blocked: the in-memory state still works */
  }
}

const cardDialog = reactive({ visible: false })

// ==================== Relation ====================
const relLoading = ref(false)
const relSaving = ref(false)
const relationSetting = ref({})
const settingText = computed(() =>
  [
    relationSetting.value.past && t('dialogue.context.setting.past', { value: relationSetting.value.past }),
    relationSetting.value.identity && t('dialogue.context.setting.identity', { value: relationSetting.value.identity }),
    relationSetting.value.attitude && t('dialogue.context.setting.attitude', { value: relationSetting.value.attitude })
  ]
    .filter(Boolean)
    .join(t('dialogue.context.setting.separator'))
)
const row = reactive({ affinity: 0, trust: 0, stage: '陌生', note: '', stateSummary: '' })
const relEdit = reactive({
  visible: false,
  past: '',
  identity: '',
  attitude: '',
  affinity: 0,
  trust: 0,
  stage: '陌生',
  note: ''
})

// ==================== Worldbook, author note, usage ====================
const worldbook = ref([])
const wbLoading = ref(false)
const wbSaving = ref(false)
const cfg = ref(null)
const noteSaving = ref(false)
const usage = ref(null)
const wbEdit = reactive({ visible: false, id: null, keyword: '', content: '', enabled: true, priority: 0 })
const noteEdit = reactive({ visible: false, authorNote: '', authorNoteDepth: 1, authorNoteFrequency: 1 })

/** Rough token estimate; the backend /usage figure overrides it whenever it is available */
const estimateTokens = computed(() => {
  if (!props.contextChars) return 0
  return Math.max(1, Math.round(props.contextChars / 1.2))
})

/** One-line usage summary for the collapsed header */
const usageLine = computed(() => {
  const n = usage.value?.messageCount ?? props.messagesCount
  const tokens = usage.value?.estimateTokens ?? estimateTokens.value
  return t('dialogue.context.usage.line', { count: n, tokens })
})

/** Parsed archive, reusing the shared splitter instead of reimplementing the render rules */
const cardArchive = computed(() => (props.card ? buildArchive(props.card) : null))

/** Header badge for the card: archive version */
const cardMeta = computed(() => cardArchive.value?.meta || {})

/** Identity fields worth showing on a name card, in priority order */
const SUMMARY_LABELS = ['姓名', '性别', '出生', '阶层', '谋生', '声望']
/** At most four summary rows; CSS clamps the value so a long field cannot stretch the rail */
const cardSummary = computed(() => {
  const identity = cardArchive.value?.dims?.[0]
  if (!identity || !identity.hasContent) return []
  const rows = identity.lines.map(splitDimLine).filter((r) => r.label && r.value)
  const picked = []
  for (const label of SUMMARY_LABELS) {
    const key = SUMMARY_LABEL_KEYS[label]
    const localized = key ? t(key) : label
    const hit = rows.find((r) => r.label === label || r.label === localized)
    if (hit) picked.push({ ...hit, label: key ? t(key) : hit.label })
    if (picked.length >= 4) break
  }
  if (!picked.length) picked.push(...rows.slice(0, 4))
  return picked.slice(0, 4)
})

/** Character reference of the active session */
function characterRef() {
  return props.session?.characterRef || null
}

/** Session id; null when nothing is selected */
function sessionId() {
  return props.session?.id || null
}

/** Load the relation setting and the relation row for the current character */
async function loadRelation() {
  const ref = characterRef()
  if (!ref) {
    relationSetting.value = {}
    Object.assign(row, { affinity: 0, trust: 0, stage: '陌生', note: '', stateSummary: '' })
    return
  }
  relLoading.value = true
  try {
    let settings = {}
    try {
      const p = await fetchPlayerProfile()
      settings = p?.relationSettings?.[ref] || {}
    } catch (_) {
      /* a missing profile is treated as "no setting yet" */
    }
    relationSetting.value = settings
    let r = null
    try {
      const rows = await fetchPlayerRelations(projectId)
      r = rows.find((x) => x.characterRef === ref) || null
    } catch (_) {
      /* a missing relation row falls back to the stranger defaults */
    }
    Object.assign(row, {
      affinity: r?.affinity ?? 0,
      trust: r?.trust ?? 0,
      stage: r?.stage || '陌生',
      note: r?.note || '',
      stateSummary: r?.stateSummary || ''
    })
  } finally {
    relLoading.value = false
  }
}

/** Open the editor with the current setting and relation row filled in */
function openRelEdit() {
  fillRelEdit()
  relEdit.visible = true
}

async function fillRelEdit() {
  const ref = characterRef()
  if (!ref) return
  try {
    const p = await fetchPlayerProfile()
    const s = p?.relationSettings?.[ref] || {}
    relEdit.past = s.past || ''
    relEdit.identity = s.identity || ''
    relEdit.attitude = s.attitude || ''
  } catch (_) {
    relEdit.past = ''
    relEdit.identity = ''
    relEdit.attitude = ''
  }
  relEdit.affinity = row.affinity ?? 0
  relEdit.trust = row.trust ?? 0
  relEdit.stage = row.stage || '陌生'
  relEdit.note = row.note || ''
}

/** Save the relation setting and the relation row baseline */
async function saveRelEdit() {
  const ref = characterRef()
  if (!ref) return
  relSaving.value = true
  try {
    await savePlayerRelationSetting(ref, { past: relEdit.past, identity: relEdit.identity, attitude: relEdit.attitude })
    await savePlayerRelation(projectId, ref, {
      affinity: relEdit.affinity,
      trust: relEdit.trust,
      stage: relEdit.stage,
      note: relEdit.note
    })
    ElMessage.success(t('dialogue.context.toast.relationSaved'))
    relEdit.visible = false
    await loadRelation()
  } catch (e) {
    ElMessage.error(e?.message || t('dialogue.context.saveFailed'))
  } finally {
    relSaving.value = false
  }
}

/** Jump to the full player profile page under the conversation section */
function goRelSettings() {
  router.push(`/world/${projectId}/dialogue/player-profile`)
}

// ==================== Worldbook ====================

/** Load worldbook entries of the active session */
async function loadWorldbook() {
  const sid = sessionId()
  if (!sid) {
    worldbook.value = []
    return
  }
  wbLoading.value = true
  try {
    worldbook.value = await fetchDialogueWorldbook(projectId, sid)
  } catch (_) {
    worldbook.value = []
  } finally {
    wbLoading.value = false
  }
}

/** Open the entry editor; null creates a new entry */
function openWbEdit(entry) {
  wbEdit.id = entry?.id ?? null
  wbEdit.keyword = entry?.keyword ?? ''
  wbEdit.content = entry?.content ?? ''
  wbEdit.enabled = entry ? !!entry.enabled : true
  wbEdit.priority = entry?.priority ?? 0
  wbEdit.visible = true
}

/** Row menu dispatch for one worldbook entry */
function onWbCommand(cmd, w) {
  if (cmd === 'edit') openWbEdit(w)
  else if (cmd === 'delete') delWb(w)
}

async function saveWbEdit() {
  const sid = sessionId()
  if (!sid || !wbEdit.keyword.trim()) return
  wbSaving.value = true
  try {
    const payload = {
      keyword: wbEdit.keyword.trim(),
      content: wbEdit.content,
      enabled: wbEdit.enabled,
      priority: wbEdit.priority ?? 0
    }
    if (wbEdit.id) {
      await updateDialogueWorldbook(projectId, sid, wbEdit.id, payload)
    } else {
      await createDialogueWorldbook(projectId, sid, payload)
    }
    ElMessage.success(
      wbEdit.id ? t('dialogue.context.toast.worldbookUpdated') : t('dialogue.context.toast.worldbookAdded')
    )
    wbEdit.visible = false
    await loadWorldbook()
  } catch (e) {
    ElMessage.error(e?.message || t('dialogue.context.saveFailed'))
  } finally {
    wbSaving.value = false
  }
}

/** Enable or disable an entry; the switch writes through immediately and reverts on failure */
async function toggleWb(w, v) {
  const sid = sessionId()
  if (!sid) return
  const prev = w.enabled
  w.enabled = v
  try {
    await updateDialogueWorldbook(projectId, sid, w.id, {
      keyword: w.keyword,
      content: w.content,
      enabled: v,
      priority: w.priority ?? 0
    })
  } catch (e) {
    w.enabled = prev
    ElMessage.error(e?.message || t('dialogue.context.toast.worldbookToggleFailed'))
  }
}

async function delWb(w) {
  const sid = sessionId()
  if (!sid) return
  try {
    await ElMessageBox.confirm(
      t('dialogue.context.deleteWorldbook.message', { keyword: w.keyword }),
      t('dialogue.context.deleteWorldbook.title'),
      { type: 'warning' }
    )
  } catch (_) {
    return
  }
  try {
    await deleteDialogueWorldbook(projectId, sid, w.id)
    ElMessage.success(t('dialogue.context.toast.worldbookDeleted'))
    await loadWorldbook()
  } catch (e) {
    ElMessage.error(e?.message || t('dialogue.context.toast.worldbookDeleteFailed'))
  }
}

// ==================== Author note and context config ====================

/** Load the author note and the summary watermark of the session */
async function loadContextConfig() {
  const sid = sessionId()
  if (!sid) {
    cfg.value = null
    return
  }
  try {
    cfg.value = await fetchDialogueContextConfig(projectId, sid)
  } catch (_) {
    cfg.value = null
  }
}

function openNoteEdit() {
  noteEdit.authorNote = cfg.value?.authorNote ?? ''
  noteEdit.authorNoteDepth = cfg.value?.authorNoteDepth ?? 1
  noteEdit.authorNoteFrequency = cfg.value?.authorNoteFrequency ?? 1
  noteEdit.visible = true
}

async function saveNoteEdit() {
  const sid = sessionId()
  if (!sid) return
  noteSaving.value = true
  try {
    cfg.value = await saveDialogueAuthorNote(projectId, sid, {
      authorNote: noteEdit.authorNote,
      authorNoteDepth: noteEdit.authorNoteDepth,
      authorNoteFrequency: noteEdit.authorNoteFrequency
    })
    ElMessage.success(t('dialogue.context.toast.noteSaved'))
    noteEdit.visible = false
  } catch (e) {
    ElMessage.error(e?.message || t('dialogue.context.saveFailed'))
  } finally {
    noteSaving.value = false
  }
}

function depthLabel(d) {
  return (DEPTH_LABELS[d] && DEPTH_LABELS[d]()) || t('dialogue.context.depth.systemEnd')
}

// ==================== Context usage ====================

/** Load the backend usage estimate, which already accounts for summary, worldbook and note */
async function loadUsage() {
  const sid = sessionId()
  if (!sid) {
    usage.value = null
    return
  }
  try {
    usage.value = await fetchDialogueUsage(projectId, sid)
  } catch (_) {
    usage.value = null
  }
}

/** Reload everything that belongs to the active session */
function reloadAll() {
  loadRelation()
  loadWorldbook()
  loadContextConfig()
  loadUsage()
}

watch(
  () => props.session?.id,
  () => {
    cardDialog.visible = false
    reloadAll()
  }
)
// Message count changes move the usage estimate; the session switch also triggers a load, and the
// duplicate request is harmless.
watch(
  () => props.messagesCount,
  () => loadUsage()
)
onMounted(() => reloadAll())
</script>

<style scoped>
.dialogue-context {
  width: var(--page-info-w, 340px);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 0;
  overflow-y: auto;
  flex-shrink: 0;
}

/* ===== Empty-state guide: a single hint block, never a full empty card ===== */
.dctx-guide {
  margin: 4px 0 0;
  padding: 12px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  text-align: left;
  gap: 6px;
  border-radius: var(--radius-md);
  background: var(--bg-layer-2);
}
.dctx-guide-title {
  font-weight: 600;
  font-size: var(--fs-body);
  color: var(--text-tertiary);
}
/* Cap the reading measure so a long hint does not run the full 340px rail */
.dctx-guide-desc {
  font-size: var(--fs-body-sm);
  line-height: 1.75;
  color: var(--text-secondary);
  margin: 0;
  max-width: var(--prose-measure, 40em);
}
.dctx-guide-desc b {
  color: var(--text-regular);
  font-weight: 600;
}

/* ===== Collapsible card ===== */
.dctx-card {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
  overflow: hidden;
  flex-shrink: 0;
  transition:
    border-color var(--duration-control) var(--ease-standard),
    background-color var(--duration-control) var(--ease-standard);
}
.dctx-card:hover {
  border-color: var(--border-l2);
}
.dctx-card.is-collapsed {
  background: var(--bg-layer-2);
}

/* Header: the whole row is the toggle, so the target is large and keyboard reachable */
.dctx-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 10px;
  cursor: pointer;
  user-select: none;
}
/* A custom focus indicator must be the solid accent token: the previous 38% accent border did not
   reach 3:1 against the card background */
.dctx-head:focus-visible {
  box-shadow: var(--focus-ring-inset);
}
.dctx-head-icon {
  color: var(--text-tertiary);
}
.dctx-card.is-collapsed .dctx-head-icon {
  color: var(--text-placeholder);
}
.dctx-head-title {
  font-weight: 600;
  font-size: var(--fs-body);
  color: var(--text-primary);
  white-space: nowrap;
}
.dctx-head-badges {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.dctx-head-ops {
  display: flex;
  align-items: center;
  gap: 2px;
}
/* Chevron drawn in CSS: the icon set's drawer glyph is three lines and reads as "|||" when
   rotated, and the arrow glyph ships in a 12x24 viewbox that halves inside a square container */
.dctx-chev {
  width: 7px;
  height: 7px;
  flex-shrink: 0;
  margin: 0 4px 0 2px;
  border-radius: var(--radius-xs);
  border-right: 1.5px solid var(--text-placeholder);
  border-bottom: 1.5px solid var(--text-placeholder);
  transform: rotate(45deg) translate(-1px, -1px);
  transition: transform var(--duration-control) var(--ease-standard);
}
.dctx-card.is-collapsed .dctx-chev {
  transform: rotate(-45deg);
}

/* Collapsed cards keep their state on one line instead of going blank */
.dctx-sub-inline {
  padding: 0 10px 8px 30px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* Relation badges: affinity and trust figures plus a stage chip */
.dctx-stat {
  display: inline-flex;
  align-items: baseline;
  gap: 3px;
  font-size: var(--fs-meta);
}
.dctx-stat i {
  font-style: normal;
  color: var(--text-tertiary);
}
.dctx-stat b {
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.dctx-chip {
  font-size: var(--fs-meta);
  color: var(--accent-text);
  background: var(--accent-soft);
  border-radius: var(--radius-pill);
  padding: 1px 7px;
}
.dctx-chip-plain {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}

.dctx-body {
  padding: 0 10px 10px;
}
.dctx-time {
  font-size: var(--fs-body);
  color: var(--text-primary);
  line-height: 1.6;
  word-break: break-word;
}
.dctx-hint {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  line-height: 1.6;
  margin: 4px 0 6px;
}
.dctx-resume {
  width: 100%;
  margin-top: 2px;
}
.dctx-wide-btn {
  width: 100%;
}
.dctx-dim {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.7;
}

/* Quote block: relation setting and author note */
.dctx-quote {
  font-size: var(--fs-body-sm);
  color: var(--text-regular);
  line-height: 1.7;
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  padding: 6px 10px;
  margin-bottom: 6px;
  word-break: break-word;
}

/* Key/value rows: character card summary */
.dctx-kv {
  display: flex;
  gap: 8px;
  font-size: var(--fs-body-sm);
  line-height: 1.7;
  margin-bottom: 2px;
}
.dctx-kv-k {
  flex: 0 0 auto;
  min-width: 34px;
  color: var(--text-tertiary);
}
.dctx-kv-v {
  flex: 1;
  min-width: 0;
  color: var(--text-regular);
  word-break: break-word;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.dctx-usage {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-bottom: 6px;
}
.dctx-usage-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.dctx-usage-row b {
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.dctx-rel-link {
  font-size: var(--fs-meta);
  color: var(--accent-text);
  cursor: pointer;
  margin-top: 6px;
}
.dctx-rel-link:hover {
  text-decoration: underline;
}
.dctx-rel-edit-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}
.dctx-rel-edit-tip {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  line-height: 1.6;
}
.dctx-wb-item {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 6px 8px;
  margin-bottom: 6px;
  background: var(--bg-layer-2);
}
.dctx-wb-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.dctx-wb-pri {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.dctx-wb-ops {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 2px;
}
/* Row edit and delete hide behind one menu, revealed on hover or focus */
.dctx-more {
  opacity: 0;
  transition: opacity var(--duration-hover) var(--ease-standard);
}
.dctx-wb-item:hover .dctx-more,
.dctx-more:focus-within {
  opacity: 1;
}
.dctx-more-btn {
  padding: 0 6px;
}
@media (hover: none) {
  .dctx-more {
    opacity: 1;
  }
}
.dctx-wb-content {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.6;
  margin-top: 4px;
  word-break: break-word;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.dctx-note-meta {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  line-height: 1.6;
  margin-top: 4px;
  word-break: break-word;
}

/* Full archive dialog: eleven dimensions spread over a wide container and scroll inside it */
.dctx-archive-body {
  max-height: 70vh;
  overflow-y: auto;
  padding-right: 4px;
}
</style>
