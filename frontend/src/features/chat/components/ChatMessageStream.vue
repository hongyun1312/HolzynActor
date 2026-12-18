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
  <div class="chat-body" ref="bodyRef">
    <!-- Empty state: no conversation selected -->
    <div v-if="!currentConv" class="chat-hero">
      <h2 class="hero-title">{{ t('chat.messages.heroTitle') }}</h2>
      <p class="hero-sub">{{ t('chat.messages.heroSub') }}</p>
      <div v-if="characters.length" class="hero-chars">
        <button v-for="ch in characters.slice(0, 6)" :key="ch.id" class="hero-char" @click="$emit('quick-chat', ch)">
          <el-avatar :size="26" class="hero-char-avatar">{{ ch.name?.charAt(0) }}</el-avatar>
          <span>{{ ch.name }}</span>
        </button>
      </div>
      <el-button type="primary" round @click="$emit('create-conversation')">{{ t('chat.messages.newConversation') }}</el-button>
    </div>
    <!-- Empty state: conversation selected, no messages yet -->
    <div v-else-if="messages.length === 0" class="chat-hero compact">
      <p class="hero-sub">{{ t('chat.messages.startWith', { name: currentRole?.name || t('chat.messages.characterFallback') }) }}</p>
      <div v-if="currentConv" class="hero-scene">
        <span>📍 {{ currentConv.location || t('chat.side.remote') }}</span>
        <span v-if="liveGameTimeText">🕐 {{ liveGameTimeText }}</span>
        <el-button size="small" text type="primary" @click="$emit('edit-scene')">{{ t('chat.header.editScene') }}</el-button>
      </div>
    </div>
    <!-- Message flow in a centred column -->
    <div v-else class="chat-flow">
      <template v-for="m in messages" :key="m.id || m._key">
        <!-- Scenario of an auto-play performance: the situation the player set up, centred like a stage cue -->
        <div v-if="m.type === 'scene'" class="event-row">
          <div class="event-card scene-card">
            <div class="event-label">🎬 {{ t('chat.messages.scene') }}</div>
            <div class="event-content">{{ m.content }}</div>
          </div>
        </div>
        <!-- World event card, centred -->
        <div v-else-if="m.type === 'event'" class="event-row">
          <div class="event-card">
            <div class="event-label">📣 {{ t('chat.messages.event') }}</div>
            <div class="event-content">{{ m.content }}</div>
          </div>
        </div>
        <!-- System note (leaving the scene, closing narration), centred and muted -->
        <div v-else-if="m.role === 'system'" class="system-row">
          <div class="system-note">{{ m.content }}</div>
        </div>
        <!-- Ordinary message: the player on the right, the character on the left -->
        <div v-else :class="['msg-row', m.role]">
          <div class="msg-bubble" :class="m.role">
            <div v-if="m.role === 'assistant' && m.characterName" class="msg-name">{{ m.characterName }}</div>
            <DialogueReplyBody v-if="m.role === 'assistant'" :content="m.content" :streaming="m.streaming" />
            <span v-else class="msg-text">{{ m.content }}</span>
            <span v-if="m.streaming" class="cursor">▍</span>
            <!-- Interrupted turn: a stored fragment is labelled, never presented as a complete reply -->
            <div v-else-if="m.role === 'assistant' && m.status === 'failed'" class="msg-interrupted">
              {{ t('chat.messages.interrupted') }}
            </div>
            <!-- Stopped turn: the player ended this line on purpose, so it reads as stopped, not as a defect -->
            <div v-else-if="m.role === 'assistant' && m.status === 'stopped'" class="msg-interrupted is-stopped">
              {{ t('chat.messages.stopped') }}
            </div>
          </div>
        </div>
      </template>
      <!-- Generating: shimmer text, then a timer after 15s -->
      <div v-if="streaming" class="turn-status" role="status" aria-live="polite">
        <span class="ts-shimmer">{{ t('chat.messages.generating') }}</span>
        <span v-if="elapsedSec >= 15" class="ts-clock">{{ fmtElapsed() }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Message flow of the chat page: the scroll host plus three render branches — a world event card,
 * a muted system note, and an ordinary message (the player on the right, the character on the left
 * as segmented blocks). It also owns both empty states and the generating status.
 *
 * Scrolling belongs here: the template ref and the scrollTop/scrollHeight reads stay in this
 * component, and the parent triggers scrollToBottom() through defineExpose after nextTick.
 */
import { nextTick, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import DialogueReplyBody from '@/shared/components/DialogueReplyBody.vue'

const { t } = useI18n()

const props = defineProps({
  /** Current conversation (null = nothing selected, shows the empty state) */
  currentConv: { type: Object, default: null },
  /** Messages, including event cards and system notes */
  messages: { type: Array, default: () => [] },
  /** Project characters, offered as shortcuts in the empty state */
  characters: { type: Array, default: () => [] },
  /** Character being viewed, used by the empty state of a conversation without messages */
  currentRole: { type: Object, default: null },
  /** Live world time, shown as a capsule in the empty state */
  liveGameTimeText: { type: String, default: '' },
  /** True while a reply is being generated */
  streaming: { type: Boolean, default: false },
  /** Seconds already spent generating, shown only after 15s */
  elapsedSec: { type: Number, default: 0 }
})
defineEmits(['quick-chat', 'create-conversation', 'edit-scene'])

const bodyRef = ref(null)

/** Scrolls to the newest message. */
function scrollToBottom() {
  nextTick(() => {
    bodyRef.value?.scrollTo({ top: bodyRef.value.scrollHeight })
  })
}

/** Elapsed time as mm:ss. */
function fmtElapsed() {
  const s = Math.max(0, props.elapsedSec)
  const mm = String(Math.floor(s / 60)).padStart(2, '0')
  const ss = String(s % 60).padStart(2, '0')
  return `${mm}:${ss}`
}

defineExpose({ scrollToBottom })
</script>

<style scoped>
.chat-body {
  flex: 1;
  overflow-y: auto;
  min-height: 0;
}
/* Centred content column */
.chat-flow {
  max-width: var(--chat-content-width);
  margin: 0 auto;
  padding: 20px 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* --- Messages: the player on the right, the character on the left --- */
.msg-row {
  display: flex;
  min-width: 0;
}
.msg-row.user {
  justify-content: flex-end;
}
.msg-row.assistant {
  justify-content: flex-start;
}
.msg-bubble {
  max-width: min(525px, 82%);
  border-radius: var(--radius-md);
  padding: 10px 16px;
  font-size: var(--fs-subtitle);
  line-height: 24px;
  word-break: break-word;
  white-space: pre-wrap;
}
.msg-bubble.user {
  background: var(--accent);
  color: var(--accent-contrast);
  border-bottom-right-radius: 6px;
}
.msg-bubble.assistant {
  background: var(--bg-layer-3);
  color: var(--text-primary);
  border: 1px solid var(--border-l1);
  border-bottom-left-radius: 6px;
}
.msg-bubble.assistant :deep(.markdown-body) {
  white-space: normal;
}
.msg-text {
  white-space: pre-wrap;
}
.msg-name {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  margin-bottom: 3px;
  font-weight: 500;
}
.cursor {
  animation: blink var(--anim-quick) infinite;
  color: var(--accent);
}
/* Interrupted turn marker: the stored fragment is labelled so it is never read as a complete reply */
.msg-interrupted {
  margin-top: 6px;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  font-style: italic;
}
/* A stop is not a failure: neutral wording, a small stop glyph, no "retry" invitation */
.msg-interrupted.is-stopped {
  font-style: normal;
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.msg-interrupted.is-stopped::before {
  content: '';
  width: 7px;
  height: 7px;
  border-radius: var(--radius-xs);
  background: var(--text-placeholder);
}
@keyframes blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0;
  }
}

/* --- World event card, centred --- */
.event-row {
  display: flex;
  justify-content: center;
}
.event-card {
  background: var(--accent-softer);
  border: 1px solid var(--accent-border);
  border-radius: var(--radius-md);
  padding: 10px 16px;
  max-width: min(560px, 90%);
}
.event-label {
  font-size: var(--fs-meta);
  color: var(--accent-text);
  font-weight: 600;
  margin-bottom: 4px;
}
.event-content {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
}
/* Scenario card: same geometry as a world event, tinted as a stage direction rather than a world happening */
.scene-card {
  background: var(--bg-layer-2);
  border-style: dashed;
  border-color: var(--border-l2);
}
.scene-card .event-label {
  color: var(--text-secondary);
}

/* --- System note (leaving the scene, closing narration), centred and muted --- */
.system-row {
  display: flex;
  justify-content: center;
}
.system-note {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  line-height: 1.6;
  background: var(--bg-layer-2);
  border-left: 3px solid var(--border-l2);
  border-radius: var(--radius-sm);
  padding: 6px 14px;
  max-width: min(520px, 88%);
  white-space: pre-wrap;
  word-break: break-word;
  text-align: center;
}

/* --- Generating status: shimmer text plus a timer --- */
.turn-status {
  height: 26px;
  font-size: var(--fs-body);
  font-weight: 500;
  line-height: 24px;
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  flex: none;
}
.ts-shimmer {
  background: linear-gradient(
    90deg,
    var(--accent) 0%,
    var(--accent) 40%,
    color-mix(in srgb, var(--accent) 60%, var(--text-primary)) 50%,
    var(--accent) 60%,
    var(--accent) 100%
  );
  color: transparent;
  -webkit-background-clip: text;
  background-clip: text;
  background-position: 100% 0;
  background-size: 250% 100%;
  animation: ts-shimmer var(--anim-breathe) linear infinite;
  white-space: nowrap;
}
@keyframes ts-shimmer {
  to {
    background-position: 0 0;
  }
}
.ts-clock {
  font-size: var(--fs-meta);
  font-variant-numeric: tabular-nums;
  color: var(--text-tertiary);
  margin-left: 8px;
  font-weight: 400;
}
@media (prefers-reduced-motion: reduce) {
  .ts-shimmer {
    animation: none;
    background: var(--text-tertiary);
    -webkit-text-fill-color: var(--text-tertiary);
  }
}

/* --- Empty state --- */
.chat-hero {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  padding: 0 24px;
  text-align: center;
}
.chat-hero.compact {
  height: 100%;
}
.hero-title {
  font-size: var(--fs-headline);
  font-weight: 500;
  line-height: 32px;
  color: var(--text-primary);
}
.hero-sub {
  font-size: var(--fs-body);
  color: var(--text-tertiary);
}
/* Scene capsule in the empty state: location, world time and the edit entry */
.hero-scene {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: center;
  font-size: var(--fs-body);
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  padding: 8px 16px;
}
.hero-chars {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: center;
  max-width: 480px;
  margin: 6px 0 4px;
}
.hero-char {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  color: var(--text-secondary);
  border-radius: var(--radius-pill);
  padding: 4px 12px 4px 4px;
  cursor: pointer;
  font-size: var(--fs-body-sm);
  transition: all var(--duration-hover) var(--ease-standard);
}
.hero-char:hover {
  border-color: var(--accent-border);
  color: var(--text-primary);
  background: var(--accent-soft);
}
.hero-char-avatar {
  flex-shrink: 0;
  background: var(--accent);
}
</style>
