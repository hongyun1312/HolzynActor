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
  <div :class="['dlg-msg', msg.role]" :data-key="msg._key">
    <!-- Speaker avatar: the player's side is told apart by right alignment and the accent bubble. -->
    <el-avatar v-if="isNpc" class="dlg-avatar" :size="28" :style="avatarStyle">{{ initial }}</el-avatar>

    <div class="dlg-col">
      <!-- Speaker and tags sit outside the bubble, as in mainstream IM: the bubble holds only the text. -->
      <div v-if="isNpc" class="dlg-msg-head">
        <span class="dlg-name">{{ msg.characterName || t('dialogue.common.character') }}</span>
        <el-tag v-if="msg.kind === 'greeting'" size="small" type="success" effect="plain">{{
          t('dialogue.common.greeting')
        }}</el-tag>
        <el-tag v-if="swipes.length" size="small" type="info" effect="plain">{{
          t('dialogue.message.alternate', { number: swipes.length + 1 })
        }}</el-tag>
      </div>

      <div class="dlg-bubble" :class="[msg.role, { 'is-streaming': msg.streaming }]">
        <!-- Content: inline editor for the player, plain text for the player, segmented reply for a character. -->
        <div v-if="editing" class="dlg-edit">
          <el-input v-model="draft" type="textarea" :rows="3" resize="none" maxlength="2000" />
          <div class="dlg-edit-ops">
            <el-button size="small" text @click="editing = false">{{ t('common.action.cancel') }}</el-button>
            <el-button size="small" type="primary" :disabled="!draft.trim()" @click="saveEdit">{{
              t('common.action.save')
            }}</el-button>
          </div>
        </div>
        <template v-else-if="isNpc">
          <!-- Action, speech and inner thought are separate blocks (shared with the chat page). -->
          <DialogueReplyBody :content="msg.content" :streaming="msg.streaming" />
        </template>
        <span v-else class="dlg-user-text">{{ msg.content }}</span>

        <!-- Typewriter cursor -->
        <span v-if="msg.streaming" class="dlg-cursor">▍</span>
      </div>

      <!--
        Action row: always visible at low contrast (opacity .5, raised to 1 on hover).
        Hover-only buttons are undiscoverable on touch and for new users.
      -->
      <div v-if="!msg.streaming" class="dlg-ops">
        <template v-if="msg.role === 'assistant'">
          <el-tooltip :content="t('dialogue.message.swipeTooltip')" :show-after="500">
            <button
              type="button"
              class="dlg-op"
              :disabled="swipes.length === 0"
              @click="$emit('swipe', msg)"
              :title="t('dialogue.message.swipe')"
            >
              <el-icon :size="13"><HIcon name="ic_public_refresh" /></el-icon>
            </button>
          </el-tooltip>
          <el-tooltip :content="t('dialogue.message.rewriteTooltip')" :show-after="500">
            <button
              type="button"
              class="dlg-op text"
              @click="$emit('rewrite', msg)"
              :title="t('dialogue.message.rewrite')"
            >
              {{ t('dialogue.message.rewrite') }}
            </button>
          </el-tooltip>
        </template>
        <template v-else-if="msg.role === 'group'">
          <!-- Group rewrite is a known limit: one round holds several replies, so say why instead of failing silently. -->
          <el-tooltip :content="t('dialogue.message.groupRewriteTooltip')" :show-after="300">
            <button
              type="button"
              class="dlg-op text is-off"
              disabled
              :title="t('dialogue.message.groupRewrite')"
            >
              {{ t('dialogue.message.rewrite') }}
            </button>
          </el-tooltip>
        </template>
        <template v-else>
          <el-tooltip :content="t('dialogue.message.editTooltip')" :show-after="500">
            <button type="button" class="dlg-op" @click="startEdit" :title="t('dialogue.message.edit')">
              <el-icon :size="13"><HIcon name="Edit" /></el-icon>
            </button>
          </el-tooltip>
        </template>
        <el-tooltip :content="t('dialogue.message.copyTooltip')" :show-after="500">
          <button type="button" class="dlg-op" @click="copy" :title="t('dialogue.message.copy')">
            <el-icon :size="13"><HIcon name="CopyDocument" /></el-icon>
          </button>
        </el-tooltip>
        <el-tooltip :content="t('dialogue.message.deleteTooltip')" :show-after="500">
          <button
            type="button"
            class="dlg-op danger"
            @click="$emit('delete', msg)"
            :title="t('dialogue.message.delete')"
          >
            <el-icon :size="13"><HIcon name="Delete" /></el-icon>
          </button>
        </el-tooltip>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * One dialogue bubble.
 *
 * Renders a character reply as separate action, speech and inner-thought blocks, or the player's
 * plain text; owns the typewriter cursor, greeting/alternate tags and the action row (swap,
 * rewrite, copy, edit, delete). Editing is local state and the view performs the backend call.
 *
 * The action row stays visible at low contrast instead of appearing on hover, because a hover-only
 * control is undiscoverable on touch. Group rewrite is a known limit and says so.
 */
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import DialogueReplyBody from '@/shared/components/DialogueReplyBody.vue'

const props = defineProps({
  /** Normalised local message (carries _key, swipes and kind). */
  msg: { type: Object, required: true }
})
const emit = defineEmits(['swipe', 'rewrite', 'delete', 'edit'])
const { t } = useI18n()

const editing = ref(false)
const draft = ref('')

/** True for a character message: single chat uses assistant, group chat uses group. */
const isNpc = computed(() => props.msg.role === 'assistant' || props.msg.role === 'group')

/** Avatar letter: first character of the character name. */
const initial = computed(() => (props.msg.characterName || t('dialogue.common.character')).charAt(0))

/** Alternate replies, already flattened from metaJson into msg.swipes by the view. */
const swipes = computed(() => (props.msg && Array.isArray(props.msg.swipes) ? props.msg.swipes : []))

/**
 * Avatar colour: hash the character key into a hue so one character keeps one colour and
 * different speakers stay distinguishable in a group chat.
 */
const avatarStyle = computed(() => {
  const key = props.msg.characterRef || props.msg.characterName || 'npc'
  let h = 0
  for (let i = 0; i < key.length; i++) h = (h * 31 + key.charCodeAt(i)) % 360
  return {
    background: `hsl(${h} 42% 90%)`,
    color: `hsl(${h} 45% 32%)`
  }
})

/** Starts inline editing; only the player's own message has the entry. */
function startEdit() {
  draft.value = props.msg.content || ''
  editing.value = true
}

/** Emits the edit; the view persists it. */
function saveEdit() {
  if (!draft.value.trim()) return
  editing.value = false
  emit('edit', props.msg, draft.value.trim())
}

/** Copies the stored text. */
async function copy() {
  try {
    await navigator.clipboard.writeText(props.msg.content || '')
    ElMessage.success(t('dialogue.message.copied'))
  } catch (_) {
    ElMessage.error(t('dialogue.message.copyFailed'))
  }
}
</script>

<style scoped>
.dlg-msg {
  display: flex;
  gap: 8px;
  align-items: flex-start;
}
.dlg-msg.user {
  flex-direction: row-reverse;
}

.dlg-avatar {
  flex-shrink: 0;
  margin-top: 1px;
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: var(--fs-body-sm);
  font-weight: 600;
}

/* The width cap sits on the column so bubbles do not each compute their own. */
.dlg-col {
  display: flex;
  flex-direction: column;
  min-width: 0;
  max-width: 84%;
}
.dlg-msg.user .dlg-col {
  align-items: flex-end;
}

.dlg-bubble {
  max-width: 100%;
  padding: 9px 13px;
  border-radius: var(--radius-md);
  font-size: var(--fs-body);
  line-height: 1.65;
  word-break: break-word;
  white-space: pre-wrap;
}
.dlg-bubble.user {
  background: color-mix(in srgb, var(--state-primary) 14%, var(--bg-layer-1));
  border: 1px solid color-mix(in srgb, var(--state-primary) 30%, transparent);
  border-bottom-right-radius: 4px;
}
.dlg-bubble.assistant,
.dlg-bubble.group {
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-bottom-left-radius: 4px;
}
.dlg-bubble.group {
  border-left: 2px solid color-mix(in srgb, var(--state-primary) 45%, transparent);
}
.dlg-bubble.is-streaming {
  box-shadow: 0 0 0 1px color-mix(in srgb, var(--state-primary) 30%, transparent);
}

.dlg-msg-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 4px 2px;
}
.dlg-name {
  font-weight: 600;
  color: var(--accent-text, var(--text-primary));
  font-size: var(--fs-body-sm);
}

.dlg-user-text {
  white-space: pre-wrap;
}
.dlg-cursor {
  color: var(--accent);
  animation: dlg-blink var(--anim-quick) steps(2) infinite;
}
@keyframes dlg-blink {
  50% {
    opacity: 0;
  }
}

/* Inline editor */
.dlg-edit {
  width: 320px;
  max-width: 100%;
}
.dlg-edit-ops {
  display: flex;
  justify-content: flex-end;
  gap: 4px;
  margin-top: 6px;
}

/* Action row: low contrast at rest, full contrast on hover or focus. */
.dlg-ops {
  display: inline-flex;
  align-items: center;
  gap: 1px;
  margin: 2px 0 0 2px;
  padding: 1px 2px;
  border-radius: var(--radius-sm);
  opacity: 0.5;
  transition:
    opacity var(--duration-control) var(--ease-standard),
    background-color var(--duration-control) var(--ease-standard);
}
.dlg-msg:hover .dlg-ops,
.dlg-ops:focus-within {
  opacity: 1;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  padding: 0 1px;
}
.dlg-op {
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--text-secondary);
  border-radius: var(--radius-xs);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 22px;
  padding: 0;
}
.dlg-op.text {
  width: auto;
  padding: 0 6px;
  font-size: var(--fs-meta);
}
.dlg-op:hover {
  color: var(--text-primary);
  background: var(--bg-layer-1);
}
.dlg-op.danger:hover {
  color: var(--state-error);
}
.dlg-op:disabled {
  color: var(--text-placeholder);
  cursor: not-allowed;
}
.dlg-op.is-off {
  text-decoration: line-through;
}
</style>
