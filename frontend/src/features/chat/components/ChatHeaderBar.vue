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
  <header class="chat-header">
    <!-- Title and chat-specific actions -->
    <div class="header-top">
      <span class="chat-title" :title="currentConv?.title || t('chat.header.titleFallback')">{{ currentConv?.title || t('chat.header.titleFallback') }}</span>
      <div class="header-ops">
        <!-- Group controls and world event injection -->
        <ChatGroupControls
          :model-value="forceSpeaker"
          :conversation="currentConv"
          :role-list="roleList"
          @update:model-value="$emit('update:forceSpeaker', $event)"
          @inject-event="openEventDialog"
        />
        <!-- Export reads the same message array the flow renders. -->
        <DialogueExportButton :messages="messages" :title="currentConv?.title || ''" />
        <!-- Auto play dialog and running badge -->
        <ChatAutoPlayBar
          :state="autoPlayState"
          :can-start="autoPlayEnabled"
          @start="$emit('auto-play-start', $event)"
          @stop="$emit('auto-play-stop')"
        />
      </div>
    </div>
    <!-- Conversation details: location and live world time -->
    <div v-if="currentConv" class="header-scene">
      <span class="scene-item" :title="t('chat.header.locationTitle')"
        >📍 {{ currentConv.location || t('chat.side.remote') }}</span
      >
      <!-- NPC group watching state -->
      <span v-if="isNpcGroup(currentConv)" class="scene-item npc-group-status">
        <el-tag size="small" type="primary" effect="plain">{{ t('chat.side.npcGroups') }}</el-tag>
        <span v-if="liveWatching" class="live-dot" :class="{ on: liveConnected }"></span>
        <span v-if="liveWatching" class="live-text">{{ liveConnected ? t('chat.header.watching') : t('chat.header.reconnecting') }}</span>
        <el-tag v-if="isArchived(currentConv)" size="small" type="info" effect="plain">{{ t('chat.header.archivedClosed') }}</el-tag>
        <el-tag v-else-if="isPlayerParticipated(currentConv)" size="small" type="success" effect="plain"
          >{{ t('chat.header.participated') }}</el-tag
        >
        <span class="npc-group-tip">{{ t('chat.header.npcGroupTip') }}</span>
      </span>
      <span v-if="liveGameTimeText" class="scene-item" :title="t('chat.header.liveTimeTitle')"
        >🕐 {{ liveGameTimeText }}</span
      >
      <el-button size="small" text type="primary" @click="openSceneDialog">{{ t('chat.header.editScene') }}</el-button>
    </div>
  </header>

  <!-- Edit conversation scene -->
  <el-dialog v-model="sceneDialog.visible" :title="t('chat.header.sceneDialogTitle')" width="540px">
    <el-form label-width="82px">
      <el-form-item :label="t('chat.create.location')">
        <el-select
          v-model="sceneDialog.location"
          filterable
          allow-create
          clearable
          default-first-option
          :placeholder="t('chat.create.locationPlaceholder')"
          style="width: 100%"
        >
          <el-option v-for="loc in locationOptions" :key="loc" :label="loc" :value="loc" />
        </el-select>
        <div class="scene-tip">{{ t('chat.header.sceneLocationTip') }}</div>
      </el-form-item>
      <el-form-item :label="t('chat.create.time')">
        <div class="time-row">
          <el-input :model-value="sceneDialog.gameTimeText || t('chat.create.loading')" readonly :placeholder="t('chat.create.timePlaceholder')">
            <template #append>
              <el-button :loading="timeLoading" @click="refreshSceneEditTime">{{ t('chat.create.refresh') }}</el-button>
            </template>
          </el-input>
        </div>
        <div class="scene-tip">{{ t('chat.header.sceneTimeTip') }}</div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="sceneDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
      <el-button type="primary" :loading="sceneDialog.saving" @click="saveScene">{{ t('chat.header.saveScene') }}</el-button>
    </template>
  </el-dialog>

  <!-- World event injection -->
  <el-dialog v-model="eventDialog.visible" :title="t('chat.header.eventDialogTitle')" width="520px">
    <el-form label-width="90px">
      <el-form-item :label="t('chat.header.eventContent')">
        <el-input
          v-model="eventDialog.text"
          type="textarea"
          :rows="5"
          resize="none"
          :placeholder="t('chat.header.eventPlaceholder')"
          maxlength="2000"
          show-word-limit
        />
      </el-form-item>
      <el-form-item :label="t('chat.header.aiGenerate')">
        <el-switch v-model="eventDialog.generate" />
        <span class="event-tip"
          >{{ t('chat.header.aiGenerateTip') }}</span
        >
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="eventDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
      <el-button type="warning" :loading="eventDialog.loading" @click="submitWorldEvent">{{ t('chat.header.eventSubmit') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Chat header: title, location, NPC group watching state, live world time and the
 * scene and event dialogs. The parent updates the conversation and stream.
 */
import { reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { injectWorldEvent, updateConversationScene } from '@/shared/api'
import { isArchived, isNpcGroup, isPlayerParticipated } from '../composables/useChatStream'
import ChatGroupControls from './ChatGroupControls.vue'
import ChatAutoPlayBar from './ChatAutoPlayBar.vue'
import DialogueExportButton from '@/shared/components/DialogueExportButton.vue'

const { t } = useI18n()

const props = defineProps({
  /** Current conversation. */
  currentConv: { type: Object, default: null },
  /** Messages of the current conversation, forwarded to the export button unchanged. */
  messages: { type: Array, default: () => [] },
  /** Auto-play state snapshot: { running, turns, maxTurns, busy }. */
  autoPlayState: {
    type: Object,
    default: () => ({ running: false, turns: 0, maxTurns: 12, busy: false })
  },
  /** Whether the current conversation can start a performance (single chat only). */
  autoPlayEnabled: { type: Boolean, default: false },
  /** Group members for the speaker selector. */
  roleList: { type: Array, default: () => [] },
  /** Forced speaker; the parent owns the state. */
  forceSpeaker: { type: [Number, String, null], default: null },
  /** Whether watching an NPC group. */
  liveWatching: { type: Boolean, default: false },
  /** Whether the NPC group subscription is connected. */
  liveConnected: { type: Boolean, default: false },
  /** Live world time text from the parent's clock poll. */
  liveGameTimeText: { type: String, default: '' },
  /** Location choices shared with the creation dialog. */
  locationOptions: { type: Array, default: () => [] },
  /** Loads location choices in the parent. */
  loadLocationOptions: { type: Function, default: null },
  /** Reads the world clock and updates the parent cache. */
  loadWorldClock: { type: Function, default: null }
})
const emit = defineEmits(['update:forceSpeaker', 'scene-saved', 'event-injected', 'auto-play-start', 'auto-play-stop'])

// Edit-scene dialog state
const sceneDialog = reactive({ visible: false, location: '', gameTimeText: '', saving: false })
// World event dialog state
const eventDialog = reactive({ visible: false, text: '', generate: false, loading: false })
const timeLoading = ref(false)

/** Open the edit-scene dialog. */
function openSceneDialog() {
  if (!props.currentConv) return
  sceneDialog.location = props.currentConv.location || ''
  sceneDialog.gameTimeText = props.currentConv.gameTimeText || ''
  sceneDialog.visible = true
  // Use the shared location choices and allow free input
  if (props.loadLocationOptions) props.loadLocationOptions()
  refreshSceneEditTime()
}

/** Refresh world time in the scene dialog. */
async function refreshSceneEditTime() {
  timeLoading.value = true
  try {
    const clock = props.loadWorldClock ? await props.loadWorldClock() : null
    sceneDialog.gameTimeText = clock?.gameTimeText || ''
  } catch (_) {
    /* Ignore clock errors. */
  } finally {
    timeLoading.value = false
  }
}

/** Save the conversation scene. */
async function saveScene() {
  if (!props.currentConv) return
  sceneDialog.saving = true
  try {
    const conv = await updateConversationScene(props.currentConv.id, {
      location: (sceneDialog.location || '').trim(),
      gameTimeText: (sceneDialog.gameTimeText || '').trim()
    })
    ElMessage.success(t('chat.header.sceneSaved'))
    sceneDialog.visible = false
    emit('scene-saved', conv)
  } catch (e) {
    ElMessage.error(e.message || t('chat.header.saveFailed'))
  } finally {
    sceneDialog.saving = false
  }
}

/** Open the world event dialog. */
function openEventDialog() {
  eventDialog.text = ''
  eventDialog.generate = false
  eventDialog.visible = true
}

/** Inject the event; the parent reloads messages and opens the stream. */
async function submitWorldEvent() {
  if (!eventDialog.text.trim() && !eventDialog.generate) {
    return ElMessage.warning(t('chat.header.eventNeedInput'))
  }
  eventDialog.loading = true
  try {
    await injectWorldEvent(props.currentConv.id, {
      text: eventDialog.text.trim() || undefined,
      generate: eventDialog.generate
    })
    ElMessage.success(t('chat.header.eventInjected'))
    eventDialog.visible = false
    eventDialog.text = ''
    eventDialog.generate = false
    // The parent reloads messages and opens the stream.
    emit('event-injected')
  } catch (e) {
    ElMessage.error(e.message || t('chat.header.eventFailed'))
  } finally {
    eventDialog.loading = false
  }
}

defineExpose({ openSceneDialog, openEventDialog })
</script>

<style scoped>
.chat-header {
  padding: 12px 20px;
  border-bottom: 1px solid var(--border-l1);
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 6px;
  flex-shrink: 0;
}
.header-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-width: 0;
}
/* Title takes the remaining width and truncates only when narrow. */
.chat-title {
  font-weight: 600;
  color: var(--text-primary);
  font-size: var(--fs-subtitle);
  flex: 1;
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
/* Actions never shrink; they wrap to a second row when space runs out. */
.header-ops {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
  flex-wrap: wrap;
  justify-content: flex-end;
}
/* Scene row: location, world time and edit entry */
.header-scene {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.scene-item {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-pill);
  padding: 2px 10px;
  white-space: nowrap;
}

/* NPC group watching state */
.npc-group-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.live-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  background: var(--text-placeholder);
  display: inline-block;
  transition: background var(--duration-page) var(--ease-standard);
}
.live-dot.on {
  background: #67c23a;
  box-shadow: 0 0 0 3px rgba(103, 194, 58, 0.18);
}
.live-text {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.npc-group-tip {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}

/* Scene dialog helpers */
.scene-tip {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  line-height: 1.5;
  margin-top: 4px;
  width: 100%;
}
.time-row {
  width: 100%;
}
.event-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-left: 10px;
}

/* Phone tier: the scene pills are single-line by design, which at 390px pushed the world-time pill
   past the card edge and hid the group controls entirely. Let the pills wrap their own text, let the
   the title row wrap, and drop the inline NPC-group explainer because the tag already says it. */
html[data-viewport='phone'] .chat-header {
  padding: 10px 12px;
}
html[data-viewport='phone'] .header-top {
  flex-wrap: wrap;
  gap: 8px;
}
html[data-viewport='phone'] .chat-title {
  flex: 1 1 100%;
}
html[data-viewport='phone'] .header-ops {
  flex: 1 1 100%;
  justify-content: flex-start;
}
html[data-viewport='phone'] .header-scene {
  gap: 6px;
}
html[data-viewport='phone'] .scene-item {
  max-width: 100%;
  white-space: normal;
  line-height: 1.5;
}
html[data-viewport='phone'] .npc-group-tip {
  display: none;
}
</style>
