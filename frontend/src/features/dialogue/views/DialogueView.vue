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
  <div class="dialogue-page project-col">
    <div class="dialogue-body" :class="{ 'is-narrow': narrow, 'is-very-narrow': veryNarrow }">
      <!-- Narrow-screen scrim: tapping the blank area closes the overlay sidebar -->
      <div v-if="(narrow && ctxOpen) || (veryNarrow && listOpen)" class="dlg-scrim" @click="closeOverlays"></div>

      <!-- Left column: session list, collapsing into an overlay drawer below 1024px -->
      <DialogueSessionList
        :class="{ 'is-open': listOpen }"
        :sessions="sessions"
        :current-id="currentSession ? currentSession.id : null"
        @create="createDialog.visible = true"
        @create-branch="openBranchCreate"
        @select="selectSession"
        @rename="openRename"
        @close="confirmClose"
      />

      <!-- Middle column: the chat flow -->
      <main class="dlg-main">
        <!-- Hero empty state: no session selected -->
        <div v-if="!currentSession" class="dlg-hero">
          <div class="dlg-hero-card">
            <div class="dlg-hero-art">
              <el-icon :size="24"><HIcon name="ChatDotRound" /></el-icon>
            </div>
            <h2 class="dlg-hero-title">{{ t('world.dialogue.heroTitle') }}</h2>
            <p class="dlg-hero-sub">{{ t('world.dialogue.heroDesc') }}</p>
            <!-- Tour target for "how to start talking" while no session exists, so there is no composer yet -->
            <el-button
              type="primary"
              round
              class="dlg-hero-cta"
              data-tour="dlg-hero-new"
              @click="createDialog.visible = true"
            >
              <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('world.dialogue.newChat') }}
            </el-button>
            <div v-if="characters.length" class="dlg-hero-chars">
              <div class="dlg-hero-chars-label">{{ t('world.dialogue.orPick') }}</div>
              <div class="dlg-hero-chars-row">
                <button
                  v-for="c in characters.slice(0, 8)"
                  :key="c.id"
                  type="button"
                  class="dlg-hero-char"
                  @click="quickCreate(c)"
                >
                  <el-avatar :size="22" class="dlg-hero-avatar">{{ c.name?.charAt(0) }}</el-avatar>
                  <span>{{ c.name }}</span>
                </button>
              </div>
            </div>
          </div>
        </div>

        <template v-else>
          <!-- Session header; its actions come back up through emits -->
          <DialogueHeader
            :session="currentSession"
            :messages="messages"
            :message-count="messages.length"
            :narrow="narrow"
            :very-narrow="veryNarrow"
            :greeting-loading="greetingLoading"
            :consolidating="consolidating"
            :streaming="streaming"
            @toggle-list="listOpen = !listOpen"
            @request-greeting="requestGreeting"
            @open-consolidate="openConsolidate"
            @rename="openRename(currentSession)"
            @toggle-context="ctxOpen = !ctxOpen"
          />

          <!-- Group scene bar: location, members, switch scene, invite -->
          <DialogueGroupBar
            v-if="currentSession.type === 'group'"
            :session="currentSession"
            :members="groupMembers"
            :locations="groupLocations"
            :characters="characters"
            @change-location="changeGroupLocation"
            @invite="inviteGroupMember"
            @remove="removeGroupMember"
          />

          <!-- Message flow; the scroll container and scroll-to-bottom live inside it -->
          <DialogueStream
            ref="streamRef"
            :session="currentSession"
            :messages="messages"
            :streaming="streaming"
            :stream-mode="streamMode"
            :elapsed-sec="elapsedSec"
            :greeting-loading="greetingLoading"
            @swipe="swipeMsg"
            @rewrite="rewriteMsg"
            @delete="deleteMsg"
            @edit="editMsg"
            @request-greeting="requestGreeting"
          />

          <!-- Composer; also the spotlight target of the "how to speak" onboarding step -->
          <DialogueComposer
            ref="composerRef"
            v-model="input"
            :streaming="streaming"
            :disabled="greetingLoading"
            :suggestions="suggestionOptions"
            :suggestions-loading="suggestionLoading"
            :suggestions-visible="suggestionsVisible"
            @send="send"
            @stop="stop"
            @pick-suggestion="applySuggestion"
            @refresh-suggestions="refreshSuggestions"
          />
        </template>
      </main>

      <!-- Right column: context panel, collapsing into an overlay drawer below 1280px; it takes no space while no session is selected so the width stays with the conversation -->
      <DialogueContextPanel
        v-if="currentSession"
        :class="{ 'is-open': ctxOpen }"
        :session="currentSession"
        :card="roleCard"
        :messages-count="messages.length"
        :context-chars="contextChars"
        :resuming="resuming"
        @create="createDialog.visible = true"
        @resume-world="resumeWorld"
      />
    </div>

    <!-- New conversation dialog -->
    <el-dialog v-model="createDialog.visible" :title="t('dialogue.create.title')" width="480px">
      <el-form label-width="90px">
        <el-form-item :label="t('dialogue.create.type')">
          <el-radio-group v-model="createDialog.type">
            <el-radio-button value="single">{{ t('dialogue.create.single') }}</el-radio-button>
            <el-radio-button value="group">{{ t('dialogue.create.group') }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="createDialog.type === 'single'" :label="t('dialogue.create.character')" required>
          <el-select
            v-model="createDialog.characterRef"
            filterable
            :placeholder="t('dialogue.create.characterPlaceholder')"
            style="width: 100%"
          >
            <el-option v-for="c in singleCharacters" :key="'npc:' + c.id" :label="c.name" :value="'npc:' + c.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-else :label="t('dialogue.create.location')">
          <el-select
            v-model="createDialog.locationId"
            filterable
            :placeholder="t('dialogue.create.locationPlaceholder')"
            style="width: 100%"
          >
            <el-option :value="null" :label="t('dialogue.create.locationAuto')" />
            <el-option
              v-for="l in groupLocations"
              :key="l.locationId ?? l.locationName"
              :label="l.locationName"
              :value="l.locationId"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('dialogue.create.titleLabel')">
          <el-input v-model="createDialog.title" :placeholder="t('dialogue.create.titlePlaceholder')" maxlength="100" />
        </el-form-item>
      </el-form>
      <div class="dlg-create-tip">
        ⚠ {{ t('dialogue.create.warning') }}
        {{ createDialog.type === 'group' ? t('dialogue.create.groupHint') : '' }}
      </div>
      <template #footer>
        <el-button @click="createDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button
          type="primary"
          :loading="creating"
          :disabled="createDialog.type === 'single' && !createDialog.characterRef"
          @click="doCreate"
          >{{ t('dialogue.create.createAndStart') }}</el-button
        >
      </template>
    </el-dialog>

    <!-- Rename dialog -->
    <el-dialog v-model="renameDialog.visible" :title="t('dialogue.rename.title')" width="420px">
      <el-input v-model="renameDialog.title" maxlength="100" @keyup.enter="doRename" />
      <template #footer>
        <el-button @click="renameDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="renaming" @click="doRename">{{ t('common.action.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- Distillation card: previews the relations and memories that will be written -->
    <DialogueConsolidateCard
      v-model:visible="consolidateDialog.visible"
      :loading="consolidating"
      :card="consolidateCard"
      @confirm="doConsolidate"
      @cancel="consolidateDialog.visible = false"
    />
  </div>
</template>

<script setup>
/**
 * Dialogue page: a frozen-world chat screen with three columns (sessions, conversation, context).
 *
 * Owns the AI opening line, the streamed exchange, message actions and the frozen-world semantics.
 * Data comes from /api/worlds/{id}/dialogue/*; streaming goes through the shared POST SSE client
 * because EventSource only speaks GET. Cancelling a stream makes the backend drop the round, so the
 * placeholder is removed locally and the messages are pulled again.
 *
 * Three responsive tiers: three columns from 1280px, the context column becomes an overlay drawer
 * from 1024 to 1279px, and below 1024px the session list becomes one too.
 */
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { useShellLayout } from '@/shared/layout/useShellLayout'
import {
  fetchDialogueMessages,
  generateDialogueGreeting,
  fetchDialogueGroupMembers,
  fetchDialogueConsolidationPreview,
  applyDialogueConsolidation,
  fetchCharacterCard
} from '@/shared/api'
import { npcIdOf } from '@/shared/npcRef'
import DialogueSessionList from '@/features/dialogue/components/DialogueSessionList.vue'
import DialogueContextPanel from '@/features/dialogue/components/DialogueContextPanel.vue'
import DialogueGroupBar from '@/features/dialogue/components/DialogueGroupBar.vue'
import DialogueHeader from '@/features/dialogue/components/DialogueHeader.vue'
import DialogueStream from '@/features/dialogue/components/DialogueStream.vue'
import DialogueComposer from '@/features/dialogue/components/DialogueComposer.vue'
import DialogueConsolidateCard from '@/features/dialogue/components/DialogueConsolidateCard.vue'
import { useDialogueStream } from '../composables/useDialogueStream'
import { useDialogueSession } from '../composables/useDialogueSession'
import { useReplySuggestions } from '@/shared/dialogue/useReplySuggestions'
import { dialogueSpecialCharacters } from '../roster'

const route = useRoute()
const projectId = Number(route.params.id)
const { t } = useI18n()

// ==================== responsive tiers ====================
/** Content area below 1152px: the context column becomes an overlay drawer. */
const narrow = ref(false)
/** Shell in overlay mode (viewport below 960px): the session list becomes a drawer as well. */
const veryNarrow = ref(false)
/** Overlay drawer toggles. */
const ctxOpen = ref(false)
const listOpen = ref(false)

/**
 * Tiers read the shell's authoritative state, but with two different rulers calibrated on 1280x720.
 *
 * `narrow` must follow the content width: at the 1280 desktop baseline the sidebar is permanently
 * expanded and eats 288px, so a viewport-based check would call 1280 "wide" and squeeze the middle
 * conversation into a sliver between a 260px list and a 340px character panel. `veryNarrow` still
 * follows the shell form, where overlay means a viewport under 960px.
 */
const { shellMode, contentIsNarrow } = useShellLayout()
watch(
  [shellMode, contentIsNarrow],
  ([mode, contentNarrow]) => {
    const n = contentNarrow
    const vn = mode === 'overlay'
    if (narrow.value !== n || veryNarrow.value !== vn) {
      // Leaving a narrow layout must close the drawers it opened, or they stay open over the page.
      if (!n) ctxOpen.value = false
      if (!vn) listOpen.value = false
    }
    narrow.value = n
    veryNarrow.value = vn
  },
  { immediate: true }
)

function closeOverlays() {
  ctxOpen.value = false
  listOpen.value = false
}

// ==================== session data and actions ====================
/**
 * Sessions, current session, messages, characters and group members, plus the CRUD and message
 * alignment around them. The returned refs are the ones the parent and the stream composable share;
 * `selectSession` and `scrollBottom` are borrowed as hoisted functions, exactly as before the split.
 */
const {
  sessions,
  currentSession,
  messages,
  characters,
  roleCard,
  groupMembers,
  groupLocations,
  contextChars,
  createDialog,
  renameDialog,
  creating,
  renaming,
  resuming,
  loadSessions,
  loadCharacters,
  normalizeMessage,
  syncMessages,
  changeGroupLocation,
  inviteGroupMember,
  removeGroupMember,
  quickCreate,
  openBranchCreate,
  doCreate,
  openRename,
  doRename,
  confirmClose,
  resumeWorld,
  editMsg,
  deleteMsg,
  swipeMsg
} = useDialogueSession({ projectId, scrollBottom, selectSession })

/** Single-chat candidates: special NPCs only, player avatar and residents excluded. */
const singleCharacters = computed(() => dialogueSpecialCharacters(characters.value))

// ==================== input and stream ====================
const input = ref('')
/** Message flow child; it owns the scroll container and the scroll-to-bottom DOM work. */
const streamRef = ref(null)
/** Composer child; it owns the input autosize. */
const composerRef = ref(null)
const greetingLoading = ref(false)

/**
 * Streaming state machine: send, rewrite, stop, the SSE wiring, the timer and the unmount teardown
 * all live in the composable so there is a single subscription point and a single copy of state.
 */
const { streaming, streamMode, elapsedSec, send, rewriteMsg, stop, closeStream } = useDialogueStream({
  projectId,
  session: currentSession,
  messages,
  input,
  scrollBottom,
  syncMessages,
  loadSessions,
  autoResize
})

// ==================== reply candidates ====================
/**
 * Candidate replies for the newest character turn. A batch is generated once per settled round
 * (stream end or a finished greeting), read back whenever the turn changes, and hidden while a
 * round streams or once the player has replied.
 */
const {
  options: suggestionOptions,
  loading: suggestionLoading,
  visible: suggestionsVisible,
  refresh: refreshSuggestions,
  apply: applySuggestion
} = useReplySuggestions({
  kind: 'dialogue',
  projectId,
  sessionId: computed(() => (currentSession.value ? currentSession.value.id : null)),
  messages,
  busy: streaming,
  settle: [streaming, greetingLoading],
  input,
  onFilled: autoResize,
  onChanged: scrollBottom
})

// ==================== distillation: preview card, then apply ====================
const consolidating = ref(false)
const consolidateCard = ref(null)
const consolidateDialog = reactive({ visible: false })

/** Extracts a read-only preview of the relations and memories that would be written. */
async function openConsolidate() {
  if (!currentSession.value || consolidating.value || streaming.value) return
  const sid = currentSession.value.id
  consolidating.value = true
  consolidateCard.value = null
  try {
    consolidateCard.value = await fetchDialogueConsolidationPreview(projectId, sid)
    if (currentSession.value && currentSession.value.id === sid) {
      consolidateDialog.visible = true
    }
  } catch (e) {
    ElMessage.error(e.message || t('dialogue.toast.consolidateAnalyzed'))
  } finally {
    consolidating.value = false
  }
}

/** Applies the preview as-is: relations, character memories and a session version marker. */
async function doConsolidate() {
  const sid = currentSession.value.id
  const card = consolidateCard.value
  if (!card || !card.characters || !card.characters.length || consolidating.value) return
  consolidating.value = true
  try {
    const characters = card.characters.map((c) => ({
      characterRef: c.characterRef,
      affinityDelta: c.affinityDelta ?? 0,
      trustDelta: c.trustDelta ?? 0,
      stage: c.stage || undefined,
      note: c.note || undefined,
      stateSummary: c.stateSummary || undefined,
      memoryPoints: c.memoryPoints || []
    }))
    const result = await applyDialogueConsolidation(projectId, sid, characters)
    consolidateDialog.visible = false
    const n = result && result.characters ? result.characters.length : 0
    ElMessage.success(
      t('dialogue.toast.consolidateDone', {
        count: n,
        version: result && result.version ? t('dialogue.toast.consolidateVersion', { version: result.version }) : ''
      })
    )
    await loadSessions()
  } catch (e) {
    ElMessage.error(e.message || t('dialogue.toast.consolidateFailed'))
  } finally {
    consolidating.value = false
  }
}

// ==================== session switch; the only place that spans session and stream state ====================
async function selectSession(s) {
  closeStream()
  closeOverlays()
  currentSession.value = s
  roleCard.value = null
  groupMembers.value = []
  messages.value = []
  try {
    messages.value = (await fetchDialogueMessages(projectId, s.id)).map(normalizeMessage)
    scrollBottom()
  } catch (e) {
    ElMessage.error(e.message || t('dialogue.toast.messagesLoadFailed'))
  }
  // Group chat: load the scene members (location, present characters, invites).
  if (s.type === 'group') {
    try {
      groupMembers.value = await fetchDialogueGroupMembers(projectId, s.id)
    } catch (_) {
      groupMembers.value = []
    }
    // An empty session opens itself: the awake members on stage speak in order.
    if (messages.value.length === 0) {
      requestGreeting()
    }
    return
  }
  // Single chat: the role card, through the existing character profile endpoint.
  const cid = npcIdOf(s.characterRef)
  if (cid) {
    try {
      roleCard.value = await fetchCharacterCard(cid)
    } catch (_) {
      roleCard.value = null
    }
  }
  // An empty session opens itself; the backend skips this when real messages already exist.
  if (messages.value.length === 0) {
    requestGreeting()
  }
}

// ==================== opening line ====================
async function requestGreeting() {
  if (!currentSession.value || greetingLoading.value || streaming.value) return
  const sid = currentSession.value.id
  greetingLoading.value = true
  try {
    await generateDialogueGreeting(projectId, sid)
    // The user may have switched away; apply the result only while it is still the same session.
    if (currentSession.value && currentSession.value.id === sid) {
      await syncMessages()
    }
  } catch (e) {
    ElMessage.warning(t('dialogue.toast.greetingFailed'))
  } finally {
    greetingLoading.value = false
  }
}

// ==================== helpers ====================
/**
 * Scrolls to the bottom through the child component, still after nextTick: the DOM must be updated
 * first or the child measures the previous height.
 */
function scrollBottom() {
  nextTick(() => {
    if (streamRef.value) streamRef.value.scrollToBottom()
  })
}

/** Input autosize, delegated to the composer that owns the textarea. */
function autoResize() {
  if (composerRef.value) composerRef.value.autoResize()
}

// ==================== lifecycle ====================
onMounted(() => {
  // Narrow tiers follow the shell mode watched above instead of their own matchMedia breakpoints.
  loadSessions()
  loadCharacters()
})
// Stream teardown lives in useDialogueStream, which registers the only onBeforeUnmount.
</script>

<style scoped>
/* Dialogue page: a three-column chat layout filling the shell content area; widths come from the --page-aside-w and --page-info-w tokens. */
.dialogue-page {
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  margin: 0 auto;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.dialogue-body {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  gap: 12px;
}

/* middle column */
.dlg-main {
  flex: 1;
  min-width: 0;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* ===== hero empty state ===== */
.dlg-hero {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  overflow-y: auto;
}
/* The inner block uses the secondary surface and no shadow: .dlg-main is already a 12px rounded
   card, and a second same-colour card inside it would read as boxes stacked in boxes. */
.dlg-hero-card {
  width: 100%;
  max-width: 520px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 12px;
  padding: 24px 20px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-2);
}
.dlg-hero-art {
  width: 52px;
  height: 52px;
  border-radius: var(--radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--accent-soft);
  color: var(--accent-text);
}
.dlg-hero-title {
  font-size: var(--fs-title);
  font-weight: 700;
  color: var(--text-primary);
  margin: 0;
}
.dlg-hero-sub {
  max-width: 460px;
  color: var(--text-secondary);
  font-size: var(--fs-body);
  line-height: 1.8;
  margin: 0;
}
.dlg-hero-facts {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px 14px;
  margin: 2px 0;
}
.dlg-fact {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.dlg-hero-cta {
  margin-top: 2px;
}
.dlg-hero-chars {
  width: 100%;
  margin-top: 8px;
  padding-top: 14px;
  border-top: 1px dashed var(--border-l1);
}
.dlg-hero-chars-label {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  margin-bottom: 8px;
}
.dlg-hero-chars-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 8px;
}
.dlg-hero-char {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px 5px 6px;
  border-radius: var(--radius-pill);
  cursor: pointer;
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  font-size: var(--fs-body);
  color: var(--text-primary);
  transition: all var(--duration-hover) var(--ease-standard);
}
.dlg-hero-char:hover {
  border-color: var(--accent-border);
  background: var(--accent-softer);
  color: var(--accent-text);
}
.dlg-hero-avatar {
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: var(--fs-caption);
  flex-shrink: 0;
}

/* narrow-screen scrim */
.dlg-scrim {
  position: absolute;
  inset: 0;
  z-index: calc(var(--z-drawer, 40) - 1);
  background: var(--bg-mask);
  border-radius: var(--radius-lg);
}

/* create hint */
.dlg-create-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border-radius: var(--radius-sm);
  padding: 8px 12px;
  line-height: 1.6;
}

/* ============================================================
   P1-3 响应式三档
   ≥1280px：会话列表 + 聊天 + 上下文 三栏并置
   1024~1279px：上下文栏改为覆盖式抽屉（表头「详情」开关）
   <1024px：会话列表也改为覆盖式抽屉（表头「会话列表」开关）
   说明：只重定位两个子组件的根元素（Vue 会把父作用域 id 加到子组件根节点上），
   内部样式不受影响。
   ============================================================ */
.dialogue-body.is-narrow > .dialogue-context,
.dialogue-body.is-very-narrow > .dialogue-context {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  z-index: var(--z-drawer, 40);
  width: min(360px, 88%);
  box-shadow: var(--shadow-lv3);
  /* Fully off-canvas, no extra gap: the panel is anchored to the page column, which on a phone starts
     one content padding inside the viewport, so translateX(100% + 16px) left a visible 16px sliver of
     the drawer on screen. visibility carries the same transition, so the slide still reads as a slide
     while the closed state is genuinely hidden. */
  transform: translateX(100%);
  visibility: hidden;
  transition:
    transform var(--duration-panel) var(--ease-standard),
    visibility var(--duration-panel) var(--ease-standard);
}
.dialogue-body.is-narrow > .dialogue-context.is-open,
.dialogue-body.is-very-narrow > .dialogue-context.is-open {
  transform: none;
  visibility: visible;
}

.dialogue-body.is-very-narrow > .dialogue-session-list {
  position: absolute;
  top: 0;
  left: 0;
  bottom: 0;
  z-index: var(--z-drawer, 40);
  width: min(300px, 88%);
  box-shadow: var(--shadow-lv3);
  transform: translateX(-100%);
  visibility: hidden;
  transition:
    transform var(--duration-panel) var(--ease-standard),
    visibility var(--duration-panel) var(--ease-standard);
}
.dialogue-body.is-very-narrow > .dialogue-session-list.is-open {
  transform: none;
  visibility: visible;
}
</style>
