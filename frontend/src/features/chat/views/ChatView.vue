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
  <div class="chat-view project-col" :class="{ 'is-aside-open': asideOpen }">
    <!-- The conversation list now lives in the right pane's Conversations tab -->

    <!-- Phone: the side pane becomes an overlay drawer with a permanent entry -->
    <button v-if="isPhone" type="button" class="chat-phone-entry" @click="asideOpen = true">
      <el-icon :size="15"><HIcon name="ic_public_view_list" /></el-icon>
      <span>{{ t('chat.view.sideTabsLabel') }}</span>
      <span v-if="currentConv" class="chat-phone-current">{{ currentConv.title }}</span>
    </button>

    <!-- Center column: header, message stream and composer -->
    <div class="chat-main">
      <ChatHeaderBar
        ref="headerRef"
        :current-conv="currentConv"
        :role-list="roleList"
        :messages="messages"
        :force-speaker="forceSpeaker"
        :live-watching="liveWatching"
        :live-connected="liveConnected"
        :live-game-time-text="liveGameTimeText"
        :location-options="locationOptions"
        :load-location-options="loadLocationOptions"
        :load-world-clock="loadWorldClock"
        :auto-play-state="autoPlayState"
        :auto-play-enabled="autoPlayEnabled"
        @update:force-speaker="onForceSpeakerChange"
        @scene-saved="onSceneSaved"
        @event-injected="onEventInjected"
        @auto-play-start="onAutoPlayStart"
        @auto-play-stop="onAutoPlayStop"
      />

      <!-- The message stream owns its scroll host -->
      <ChatMessageStream
        ref="streamRef"
        :current-conv="currentConv"
        :current-role="currentRole"
        :messages="messages"
        :characters="characters"
        :live-game-time-text="liveGameTimeText"
        :streaming="streaming"
        :elapsed-sec="elapsedSec"
        @quick-chat="openQuickChat"
        @create-conversation="openCreateConversation"
        @edit-scene="openSceneDialog"
      />

      <!-- Input state lives in useChatStream; sending and event injection are wired here -->
      <ChatComposer
        v-if="currentConv"
        :model-value="input"
        :streaming="streaming"
        :suggestions="suggestionOptions"
        :suggestions-loading="suggestionLoading"
        :suggestions-visible="suggestionsVisible"
        @update:model-value="onInputUpdate"
        @send="onSend"
        @stop="onStop"
        @inject-event="openEventDialog"
        @resized="onComposerResized"
        @pick-suggestion="applySuggestion"
        @refresh-suggestions="refreshSuggestions"
      />
    </div>

    <!-- Right pane: conversations, profile and memory as three tabs -->
    <!-- Phone: drawer scrim closes the pane -->
    <div v-if="isPhone && asideOpen" class="chat-scrim" @click="asideOpen = false"></div>
    <aside class="chat-aside">
      <button v-if="isPhone" type="button" class="chat-aside-close" :title="t('common.action.close')" @click="asideOpen = false">
        <el-icon :size="16"><HIcon name="Close" /></el-icon>
      </button>
      <el-tabs v-model="sideTab" class="side-tabs" @tab-change="onSideTabChange">
        <!-- Conversations: embedded without the outer card skin -->
        <el-tab-pane :label="t('chat.view.tabs.sessions')" name="sessions" lazy>
          <ChatSessionList
            ref="sessionListRef"
            embedded
            :project-id="projectId"
            :conversations="conversations"
            :characters="characters"
            :npcs="npcs"
            :current-conv-id="currentConv?.id ?? null"
            :location-options="locationOptions"
            :load-location-options="loadLocationOptions"
            :load-world-clock="loadWorldClock"
            @select="switchConv"
            @delete="onDeleteConversation"
            @created="onConversationCreated"
            @quick-chat="openQuickChat"
          />
        </el-tab-pane>

        <!-- 11-dimension profile -->
        <el-tab-pane :label="t('chat.view.tabs.card')" name="card" lazy>
          <template v-if="currentRole">
            <!-- Group member switch -->
            <div v-if="roleList.length > 1" class="role-tabs" role="group" :aria-label="t('chat.view.groupMembers')">
              <button
                v-for="r in roleList"
                :key="r.id"
                type="button"
                class="role-tab"
                :class="{ active: r.id === currentRole.id }"
                :aria-pressed="r.id === currentRole.id"
                @click="selectRole(r)"
              >
                {{ r.name }}
              </button>
            </div>
            <!-- Shared read-only profile panel -->
            <PersonaArchivePanel v-if="roleCard" compact :card="roleCard" :character-name="currentRole.name" />
            <!-- Offer the generation action directly when the profile is missing -->
            <div v-else class="side-empty card-missing">
              <div>{{ t('chat.view.noCard') }}</div>
              <el-button size="small" type="primary" :loading="cardGenerating" @click="doGenerateCard"
                >{{ t('chat.view.generateCard') }}</el-button
              >
            </div>
          </template>
          <EmptyState v-else size="panel" :title="t('chat.view.selectSessionCard')" />
        </el-tab-pane>

        <!-- Long-term memory -->
        <el-tab-pane :label="t('chat.view.tabs.memory')" name="memory" lazy>
          <template v-if="currentRole">
            <div v-if="!roleCard" class="side-empty">{{ t('chat.view.noCardMemory') }}</div>
            <div class="memory-ops">
              <span class="memory-hint">{{ t('chat.view.memoryHint') }}</span>
              <el-button size="small" text type="primary" :loading="extracting" @click="doExtractMemories"
                >{{ t('chat.view.extract') }}</el-button
              >
            </div>
            <div v-loading="memoryLoading" class="memory-list">
              <div v-if="memories.length === 0" class="side-empty">{{ t('chat.view.memoryEmpty') }}</div>
              <div v-for="m in memories" :key="m.id" class="memory-item" :class="memoryClass(m)">
                <div class="memory-head">
                  <el-tag size="small" :type="typeTag(m)" effect="plain">
                    {{ typeLabel(m) }}
                  </el-tag>
                  <el-tag size="small" :type="impTag(m.importance)" effect="light">{{ t('character.memory.importance', { value: m.importance }) }}</el-tag>
                  <el-button
                    class="memory-del"
                    size="small"
                    text
                    type="danger"
                    @click="doDeleteMemory(m)"
                    :title="t('chat.view.memoryDeleteTitle')"
                  >
                    <el-icon><HIcon name="Delete" /></el-icon>
                  </el-button>
                </div>
                <div class="memory-content">{{ m.content }}</div>
              </div>
            </div>
            <!-- L1 working memory -->
            <div class="working-memory-sec">
              <div class="working-memory-title">{{ t('chat.view.workingTitle') }}</div>
              <div v-loading="workingMemoryLoading" class="working-memory-list">
                <div v-if="workingMemories.length === 0" class="side-empty">
                  {{ t('chat.view.workingEmpty') }}
                </div>
                <div v-for="w in workingMemories" :key="w.id" class="working-memory-item">
                  <div class="working-memory-head">
                    <el-tag size="small" :type="workingTypeTag(w)" effect="plain">{{ workingTypeLabel(w) }}</el-tag>
                    <el-tag v-if="w.importanceHint" size="small" effect="light"
                      >{{ t('character.memory.suggestedImportance', { value: w.importanceHint }) }}</el-tag
                    >
                    <span class="working-memory-time">{{ fmtTime(w.createdAt) }}</span>
                  </div>
                  <div class="working-memory-content">{{ w.content }}</div>
                </div>
              </div>
            </div>
          </template>
          <EmptyState v-else size="panel" :title="t('chat.view.selectSessionMemory')" />
        </el-tab-pane>
      </el-tabs>
    </aside>
  </div>
</template>

<script setup>
/**
 * Chat page. The center column streams messages; the right pane holds conversations,
 * the character profile and memory. This component keeps the side-pane state and wiring.
 */
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  deleteConversation,
  fetchCharacterCard,
  advanceConversation,
  generateCharacterCard,
  fetchMemories,
  deleteMemory,
  extractCharacterMemories,
  fetchWorkingMemories
} from '@/shared/api'
// Read-only profile panel shared with the character page
import PersonaArchivePanel from '@/features/character/components/PersonaArchivePanel.vue'
// Side-pane empty state
import EmptyState from '@/shared/components/EmptyState.vue'
// Unified identity references
import { npcRef, isCommonMemberType } from '@/shared/npcRef'
import { isNpcGroup, useChatStream } from '../composables/useChatStream'
import { useAutoPlay } from '../composables/useAutoPlay'
import { useReplySuggestions } from '@/shared/dialogue/useReplySuggestions'
import ChatSessionList from '../components/ChatSessionList.vue'
import ChatHeaderBar from '../components/ChatHeaderBar.vue'
import ChatMessageStream from '../components/ChatMessageStream.vue'
import ChatComposer from '../components/ChatComposer.vue'
import { useShellLayout } from '@/shared/layout/useShellLayout'

const { t } = useI18n()
const route = useRoute()
const projectId = Number(route.params.id)

/**
 * Phone tier: the side column becomes an overlay drawer.
 *
 * At 390px the 280px side column squeezed the conversation into ~80px, so the page opened on the
 * side column's tabs and the chat itself was unusable. Below --bp-phone the column leaves the flow,
 * slides in from the right when the drawer handle above the header is tapped, and the conversation
 * owns the full width.
 */
const { isPhone } = useShellLayout()
const asideOpen = ref(false)
// Leaving the phone tier must close the drawer, or it stays open over a desktop layout that has no
// scrim to dismiss it.
watch(isPhone, (phone) => {
  if (!phone) asideOpen.value = false
})

// Child refs for creating conversations, editing scenes and scrolling
const sessionListRef = ref(null)
const headerRef = ref(null)
const streamRef = ref(null)

// Right-pane tabs: conversations, profile and memory
const currentRole = ref(null)
const roleCard = ref(null)
const roleList = ref([])
/** Current side-pane tab; defaults to conversations. */
const sideTab = ref('sessions')
// Loading state for local profile generation
const cardGenerating = ref(false)

// Long-term memory for the current character
const memories = ref([])
const memoryLoading = ref(false)
// L1 working memory items
const workingMemories = ref([])
const workingMemoryLoading = ref(false)
const extracting = ref(false)

const {
  conversations,
  currentConv,
  messages,
  characters,
  npcs,
  input,
  streaming,
  liveWatching,
  liveConnected,
  elapsedSec,
  forceSpeaker,
  liveGameTimeText,
  locationOptions,
  charName,
  loadWorldClock,
  loadLocationOptions,
  loadAll,
  reloadConversations,
  loadMessages,
  switchConv,
  send,
  stopGeneration,
  openStream,
  watchLive,
  closeLiveStream
} = useChatStream(projectId, {
  scrollToBottom,
  onConversationOpened: (c) => loadRoleInfo(c),
  onGenerationSettled: () => {
    if (currentRole.value) loadMemories()
  }
})

// Auto play: the loop runs on the server; this page starts, stops and watches it.
const {
  running: autoPlayRunning,
  turns: autoPlayTurns,
  maxTurns: autoPlayMaxTurns,
  busy: autoPlayBusy,
  refresh: refreshAutoPlay,
  start: startAutoPlay,
  stop: stopAutoPlay
} = useAutoPlay({
  conversationId: computed(() => (currentConv.value ? currentConv.value.id : null)),
  onRunning: () => watchLive(),
  onSettled: (silent) => {
    // A silent stop means the player just spoke: reloading here would drop that very message
    if (!silent) loadMessages()
    // After a performance the single chat no longer needs the subscription (an NPC inner group keeps it)
    if (!isNpcGroup(currentConv.value)) closeLiveStream()
  }
})

/** Header auto-play control state; a single chat with a character is the only place it can start */
const autoPlayState = computed(() => ({
  running: autoPlayRunning.value,
  turns: autoPlayTurns.value,
  maxTurns: autoPlayMaxTurns.value,
  busy: autoPlayBusy.value
}))
const autoPlayEnabled = computed(() => !!currentConv.value && currentConv.value.mode !== 'group')

/** Switching conversations restores that conversation's state; a running performance keeps playing in its own */
watch(
  () => (currentConv.value ? currentConv.value.id : null),
  () => refreshAutoPlay()
)

/** Starts a performance; an empty scenario means continue from the existing scene */
async function onAutoPlayStart(scenario) {
  // Subscribe before starting: the first beat can finish before the POST returns
  watchLive()
  const started = await startAutoPlay(scenario)
  if (!started) {
    if (!isNpcGroup(currentConv.value)) closeLiveStream()
    return
  }
  // The scenario is stored outside the transcript the page holds: reload once so its card shows up at once
  await loadMessages()
}

/** Stops a performance */
function onAutoPlayStop() {
  stopAutoPlay()
}

/**
 * The player sends a message: end the performance silently, then send as usual.
 *
 * Silent (no closing note) because the player speaking already says the performance is over; a note would
 * otherwise land between the player's line and the character's answer.
 */
async function onSend() {
  if (autoPlayRunning.value) {
    await stopAutoPlay({ silent: true })
  }
  await send()
}

/** Stop the current generation. */
function onStop() {
  stopGeneration()
}

/** Scroll the message stream to the bottom. */
function scrollToBottom() {
  streamRef.value?.scrollToBottom()
}

// Reply suggestions shown above the composer
const {
  options: suggestionOptions,
  loading: suggestionLoading,
  visible: suggestionsVisible,
  refresh: refreshSuggestions,
  apply: applySuggestion
} = useReplySuggestions({
  kind: 'conversation',
  projectId,
  sessionId: computed(() => (currentConv.value ? currentConv.value.id : null)),
  messages,
  busy: streaming,
  settle: [streaming],
  input,
  onFilled: onComposerResized,
  onChanged: scrollToBottom
})

/** Scroll after the composer resizes. */
function onComposerResized() {
  nextTick(() => scrollToBottom())
}

/** Write back the forced speaker. */
function onForceSpeakerChange(val) {
  forceSpeaker.value = val
}

/** Write back the input text. */
function onInputUpdate(val) {
  input.value = val
}

/** Ensure the lazy conversations pane is mounted before calling its methods. */
async function ensureSessionPane() {
  if (sideTab.value !== 'sessions') {
    sideTab.value = 'sessions'
    await nextTick()
  }
}

/** Open the new-conversation dialog. */
async function openCreateConversation() {
  await ensureSessionPane()
  sessionListRef.value?.openCreateConv()
}

/** Start a quick chat from a character shortcut. */
async function openQuickChat(ch) {
  currentConv.value = null
  await ensureSessionPane()
  sessionListRef.value?.quickChat(ch)
}

/** Open the edit-scene dialog. */
function openSceneDialog() {
  headerRef.value?.openSceneDialog()
}

/** Reload after a conversation was created and switch to it. */
async function onConversationCreated(conv) {
  await loadAll()
  await switchConv(conv)
}

/** Delete a conversation and its messages, then reload the list. */
async function onDeleteConversation(c) {
  try {
    await ElMessageBox.confirm(
      t('chat.view.convDeleteConfirm', { title: c.title || t('chat.side.unnamed') }),
      t('chat.view.deleteTitle'),
      {
      type: 'warning'
      }
    )
    await deleteConversation(c.id)
    ElMessage.success(t('chat.view.convDeleted'))
    await reloadConversations()
    if (currentConv.value?.id === c.id) {
      currentConv.value = null
      messages.value = []
      currentRole.value = null
      roleCard.value = null
      roleList.value = []
    }
  } catch (_) {
    /* Cancelled or failed. */
  }
}

/** Update the current conversation after the scene was saved. */
async function onSceneSaved(conv) {
  currentConv.value = conv
  await loadAll()
}

/** Load the current conversation's characters into the right pane. */
async function loadRoleInfo(c) {
  currentRole.value = null
  roleCard.value = null
  roleList.value = []
  const ms = (c && c.members) || []
  const ids = c && c.characterIds
  if (!ms.length && (!ids || ids.length === 0)) return
  roleList.value = ms.length
    ? ms
        .map((m) =>
          m
            ? {
                id: m.characterId,
                memberType: m.memberType,
                name: m.memberName || charName(m.characterId) || t('chat.view.characterFallback', { id: m.characterId })
              }
            : null
        )
        .filter(Boolean)
    : ids.map(
        (id) =>
          characters.value.find((x) => x.id === id) ||
          { id, name: t('chat.view.characterFallback', { id }) }
      )
  await selectRole(roleList.value[0])
}

/** Select the character shown in the right pane. */
async function selectRole(ch) {
  currentRole.value = ch
  roleCard.value = null
  // Ordinary NPCs also have profiles; missing profiles return null.
  try {
    roleCard.value = ch ? await fetchCharacterCard(ch.id) : null
  } catch (_) {
    /* Keep the empty state when no profile is available. */
  }
  await loadMemories()
}

/** Generate the selected character's profile in place. */
async function doGenerateCard() {
  const ch = currentRole.value
  if (!ch || cardGenerating.value) return
  cardGenerating.value = true
  try {
    const card = await generateCharacterCard(ch.id)
    roleCard.value = card || (await fetchCharacterCard(ch.id))
    if (roleCard.value) {
      ElMessage.success(t('chat.view.cardGenerated'))
    } else {
      ElMessage.warning(t('chat.view.cardEmpty'))
    }
  } catch (e) {
    ElMessage.error(e.message || t('chat.view.cardFailed'))
  } finally {
    cardGenerating.value = false
  }
}

// Long-term memory

/** Importance tag color. */
function impTag(i) {
  return i >= 4 ? 'danger' : i >= 3 ? 'warning' : 'info'
}

/** Memory type label. */
function typeLabel(m) {
  if (m.type === 'semantic') {
    return m.subtype === 'summary' ? t('chat.view.memoryTypes.summary') : t('chat.view.memoryTypes.fact')
  }
  if (m.type === 'episodic') return t('chat.view.memoryTypes.episode')
  if (m.type === 'reflection') return t('chat.view.memoryTypes.reflection')
  if (m.type === 'plan') return t('chat.view.memoryTypes.plan')
  return t('chat.view.memoryTypes.memory')
}

/** Memory type tag color. */
function typeTag(m) {
  if (m.type === 'semantic') return m.subtype === 'summary' ? 'primary' : 'info'
  if (m.type === 'episodic') return 'warning'
  if (m.type === 'reflection') return 'danger'
  if (m.type === 'plan') return 'success'
  return 'info'
}

/** Memory row class. */
function memoryClass(m) {
  if (m.type === 'semantic') return m.subtype === 'summary' ? 'summary' : 'fact'
  if (m.type === 'episodic') return 'observation'
  return m.type || 'fact'
}

/** Format a time as YYYY-MM-DD HH:mm. */
function fmtTime(t) {
  if (!t) return ''
  const d = new Date(t)
  if (Number.isNaN(d.getTime())) return String(t)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

/** Load the current character's memories. */
async function loadMemories() {
  if (!currentRole.value) {
    memories.value = []
    return
  }
  memoryLoading.value = true
  try {
    const params = isCommonMemberType(currentRole.value.memberType)
      ? { characterRef: npcRef(currentRole.value.id), page: 1, size: 50 }
      : { characterId: currentRole.value.id, page: 1, size: 50 }
    const page = await fetchMemories(projectId, params)
    memories.value = page.list || []
  } catch (e) {
    ElMessage.error(e.message || t('chat.view.loadMemoriesFailed'))
  } finally {
    memoryLoading.value = false
  }
  await loadWorkingMemories()
}

/** Load the current character's L1 working memory. */
async function loadWorkingMemories() {
  if (!currentRole.value) {
    workingMemories.value = []
    return
  }
  workingMemoryLoading.value = true
  try {
    const params = isCommonMemberType(currentRole.value.memberType)
      ? { characterRef: npcRef(currentRole.value.id), status: 'active', page: 1, size: 50 }
      : { characterId: currentRole.value.id, status: 'active', page: 1, size: 50 }
    const page = await fetchWorkingMemories(projectId, params)
    workingMemories.value = page.list || []
  } catch (_) {
    workingMemories.value = []
  } finally {
    workingMemoryLoading.value = false
  }
}

/** L1 working item type label. */
function workingTypeLabel(w) {
  const type = w.itemType || 'draft'
  const key = `chat.view.workingTypes.${type}`
  const label = t(key)
  return label === key ? type : label
}

/** L1 working item tag color. */
function workingTypeTag(w) {
  const type = w.itemType || 'draft'
  return { draft: 'info', task: 'primary', context: 'success', perception: 'warning' }[type] || 'info'
}

/** Reload memory when the Memory tab is opened. */
function onSideTabChange(name) {
  if (name === 'memory') loadMemories()
}

/** Delete one memory. */
async function doDeleteMemory(m) {
  try {
    await ElMessageBox.confirm(
      m.subtype === 'summary'
        ? t('chat.view.memoryDeleteConfirmSummary')
        : t('chat.view.memoryDeleteConfirmMemory'),
      t('chat.view.deleteTitle'),
      { type: 'warning' }
    )
    await deleteMemory(m.id)
    ElMessage.success(t('chat.view.deleted'))
    await loadMemories()
  } catch (_) {
    /* Cancelled. */
  }
}

/** Manually extract memories for the current character. */
async function doExtractMemories() {
  if (!currentRole.value) return
  extracting.value = true
  try {
    const res = await extractCharacterMemories(currentRole.value.id)
    ElMessage.success(t('chat.view.extractDone', { count: res.added || 0 }))
    await loadMemories()
  } catch (e) {
    ElMessage.error(e.message || t('chat.view.extractFailed'))
  } finally {
    extracting.value = false
  }
}

// World events: the dialog lives in ChatHeaderBar and this page wires the result

/** Open the world event dialog. */
function openEventDialog() {
  headerRef.value?.openEventDialog()
}

/** Reload messages and open the stream after an event injection. */
async function onEventInjected() {
  await loadMessages()
  // The same stream handles one-on-one and group chats.
  await openStream()
}

/** Advance one round without a player turn. */
async function doAdvance() {
  if (!currentConv.value || streaming.value) return
  try {
    await advanceConversation(currentConv.value.id)
    await openStream()
  } catch (e) {
    ElMessage.error(e.message || t('chat.view.advanceFailed'))
  }
}

/** Group member objects, preferring conversation member details. */
function groupMembers(c) {
  const ms = (c && c.members) || []
  if (ms.length) {
    return ms
      .map((m) => ({
        id: m.characterId,
        memberType: m.memberType,
        memberName: m.memberName,
        name: m.memberName || charName(m.characterId) || t('chat.view.characterFallback', { id: m.characterId })
      }))
      .filter(Boolean)
  }
  const ids = (c && c.characterIds) || []
  return ids.map((id) => characters.value.find((x) => x.id === id)).filter(Boolean)
}

/** Pretty-print character card JSON. */
function prettyJson(text) {
  if (!text) return ''
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch (_) {
    return text
  }
}
</script>

<style scoped>
/*
 * Two-column layout: conversation stream plus the three-tab side pane.
 */
.chat-view {
  display: flex;
  gap: 12px;
  height: 100%;
  min-height: 0;
}

/* Center column: conversation stream */
.chat-main {
  flex: 1;
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-shadow: var(--shadow-lv1);
  min-width: 0;
}

/* Right pane: conversations, profile and memory in one column. */
.chat-aside {
  width: 380px;
  flex-shrink: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  padding: 8px 12px 12px;
  overflow: hidden;
  box-shadow: var(--shadow-lv1);
}
.side-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.side-tabs :deep(.el-tabs__header) {
  margin: 0 0 8px;
  flex: 0 0 auto;
}
.side-tabs :deep(.el-tabs__item) {
  height: 36px;
  line-height: 36px;
  padding: 0 12px;
  font-size: var(--fs-body);
}
.side-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding-right: 2px;
  /* Reserve room for the floating assistant button. */
  padding-bottom: 56px;
}
.side-empty {
  color: var(--text-secondary);
  font-size: var(--fs-body);
  line-height: 1.7;
  padding: 12px 4px;
}
.card-missing {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 24px 8px;
  text-align: center;
}
.info-pre {
  margin: 0;
  padding: 10px;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  font-family: var(--font-mono);
  font-size: var(--fs-body-sm);
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: var(--panel-scroll-max, min(46vh, 520px));
  overflow-y: auto;
}
/* Compact structured character card */
.p-section {
  margin-bottom: 12px;
}
.p-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: var(--fs-body);
  margin-bottom: 6px;
}
.p-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px 10px;
}
.p-cell {
  min-width: 0;
}
.p-cell .k {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  display: block;
}
.p-cell .v {
  font-size: var(--fs-body);
  color: var(--text-primary);
  font-weight: 600;
  word-break: break-word;
}
.p-label {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  margin: 6px 0 3px;
}
.p-text {
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}
.p-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.p-tag {
  margin-left: 2px;
}
.p-blist {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.p-bitem {
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.5;
}
.role-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}
.role-tab {
  padding: 3px 10px;
  border-radius: var(--radius-md);
  font-family: inherit;
  font-size: var(--fs-body-sm);
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  cursor: pointer;
  border: 1px solid var(--border-l1);
}
.role-tab:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}
.role-tab.active {
  background: var(--accent-soft);
  color: var(--accent-text);
  border-color: var(--accent-border);
}

/* Long-term memory tab */
.memory-ops {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}
.memory-hint {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}
/* The side tab owns scrolling; the memory list does not scroll separately. */
.memory-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.memory-item {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  padding: 8px 10px;
}
.memory-item.summary {
  background: color-mix(in srgb, var(--state-success) 8%, transparent);
}
.memory-item.fact {
  background: var(--bg-layer-2);
}
.memory-item.observation {
  background: color-mix(in srgb, var(--state-warning) 8%, transparent);
}
.memory-item.reflection {
  background: color-mix(in srgb, var(--state-danger) 8%, transparent);
}
.memory-item.plan {
  background: color-mix(in srgb, var(--state-primary) 8%, transparent);
}
.memory-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.memory-del {
  margin-left: auto;
  opacity: 0;
  transition: opacity var(--duration-hover) var(--ease-standard);
}
/* Reveal the delete button on keyboard focus as well as hover. */
.memory-item:hover .memory-del,
.memory-item:focus-within .memory-del {
  opacity: 1;
}
.memory-content {
  font-size: var(--fs-body);
  color: var(--text-primary);
  margin-top: 6px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}

/* L1 working memory */
.working-memory-sec {
  margin-top: 14px;
  border-top: 1px dashed var(--border-light);
  padding-top: 10px;
}
.working-memory-title {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.working-memory-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.working-memory-item {
  border: 1px dashed var(--border-light);
  border-radius: var(--radius-sm);
  padding: 8px 10px;
  background: color-mix(in srgb, var(--state-primary) 4%, transparent);
}
.working-memory-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.working-memory-time {
  font-size: var(--fs-meta);
  color: var(--text-placeholder);
  margin-left: auto;
}
.working-memory-content {
  font-size: var(--fs-body-sm);
  color: var(--text-primary);
  margin-top: 5px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}

/* Narrow screens narrow the side pane but never hide it, since it owns conversation switching. */
@media (max-width: 1440px) {
  .chat-aside {
    width: 360px;
  }
}
@media (max-width: 1024px) {
  .chat-aside {
    width: 280px;
    padding: 8px;
  }
  .side-tabs :deep(.el-tabs__item) {
    padding: 0 8px;
    font-size: var(--fs-meta);
  }
}

/* Phone: the side pane becomes an overlay drawer. */
html[data-viewport='phone'] .chat-view {
  position: relative;
  flex-direction: column;
  gap: 8px;
}
html[data-viewport='phone'] .chat-main {
  flex: 1 1 auto;
  min-height: 0;
}
html[data-viewport='phone'] .chat-aside {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  z-index: var(--z-drawer, 40);
  width: min(340px, 92%);
  padding: 10px 12px 12px;
  box-shadow: var(--shadow-lv3);
  transform: translateX(100%);
  visibility: hidden;
  transition:
    transform var(--duration-panel) var(--ease-standard),
    visibility var(--duration-panel) var(--ease-standard);
}
html[data-viewport='phone'] .chat-view.is-aside-open .chat-aside {
  transform: none;
  visibility: visible;
}
html[data-viewport='phone'] .chat-scrim {
  position: absolute;
  inset: 0;
  z-index: calc(var(--z-drawer, 40) - 1);
  background: var(--bg-mask);
  border-radius: var(--radius-lg);
}

/* Phone drawer entry: one row above the conversation card, always reachable, and it shows the
   current conversation so switching away does not lose the sense of where you are. */
.chat-phone-entry {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  min-height: 40px;
  padding: 0 12px;
  font-size: var(--fs-body);
  color: var(--text-regular);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  cursor: pointer;
}
.chat-phone-current {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-align: right;
  color: var(--text-tertiary);
  font-size: var(--fs-body-sm);
}
/* Close button for the phone drawer: the drawer has no header of its own. */
.chat-aside-close {
  position: absolute;
  top: 6px;
  right: 8px;
  z-index: 1;
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--text-secondary);
  background: transparent;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  cursor: pointer;
}
</style>
