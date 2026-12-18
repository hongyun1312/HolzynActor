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
  <!-- Conversations and characters: standalone left column or embedded in the chat side pane -->
  <!-- embedded removes the outer card skin so the pane does not nest cards -->
  <div class="chat-side" :class="{ 'is-embedded': embedded }">
    <div class="side-header" :class="{ 'is-embedded': embedded }">
      <span v-if="!embedded">{{ t('chat.side.conversations') }}</span>
      <el-button size="small" type="primary" text @click="openCreateConv"
        ><el-icon><HIcon name="Plus" /></el-icon>{{ t('chat.side.new') }}</el-button
      >
    </div>
    <div v-if="conversations.length === 0" class="side-empty">{{ t('chat.side.empty') }}</div>
    <template v-else>
      <!-- Search before grouping when many conversations exist -->
      <el-input v-model="keyword" size="small" class="conv-search" :placeholder="t('chat.side.searchPlaceholder')" clearable />
      <div v-if="!myConvs.length && !npcConvs.length" class="side-empty">{{ t('chat.side.noMatch') }}</div>

      <div v-if="myConvs.length" class="conv-group">
        <div class="conv-group-head">
          <span>{{ t('chat.side.mine') }}</span>
          <span class="conv-group-count">{{ myConvs.length }}</span>
        </div>
        <div class="conv-list">
          <div
            v-for="c in myConvs"
            :key="c.id"
            class="conv-item"
            :class="{ active: c.id === currentConvId }"
            @click="$emit('select', c)"
          >
            <div class="conv-text">
              <div class="conv-title">
                {{ c.title || t('chat.side.unnamed') }}
                <el-tag v-if="isGroup(c)" size="small" type="warning" effect="plain" class="conv-mode-tag">{{ t('chat.side.group') }}</el-tag>
                <el-tag v-if="isArchived(c)" size="small" type="info" effect="plain" class="conv-mode-tag"
                  >{{ t('chat.side.archived') }}</el-tag
                >
              </div>
              <div class="conv-sub">📍 {{ c.location || t('chat.side.remote') }}</div>
            </div>
            <el-button
              class="conv-del"
              size="small"
              text
              type="danger"
              @click.stop="$emit('delete', c)"
              :title="t('chat.side.deleteTitle')"
            >
              <el-icon><HIcon name="Delete" /></el-icon>
            </el-button>
          </div>
        </div>
      </div>

      <div v-if="npcConvs.length" class="conv-group">
        <button type="button" class="conv-group-head is-toggle" :aria-expanded="npcOpen" @click="toggleNpcOpen">
          <span>{{ t('chat.side.npcGroups') }}</span>
          <span class="conv-group-count">{{ npcConvs.length }}</span>
          <span v-if="activeNpcConvs.length" class="conv-live-count">{{ t('chat.side.activeCount', { count: activeNpcConvs.length }) }}</span>
          <span class="conv-caret">{{ npcOpen ? '▾' : '▸' }}</span>
        </button>
        <div v-show="npcOpen" class="conv-list">
          <div
            v-for="c in npcConvs"
            :key="c.id"
            class="conv-item"
            :class="{ active: c.id === currentConvId }"
            @click="$emit('select', c)"
          >
            <div class="conv-text">
              <div class="conv-title">
                {{ c.title || t('chat.side.unnamed') }}
                <el-tag v-if="!isArchived(c)" size="small" type="success" effect="plain" class="conv-mode-tag"
                  >{{ t('chat.side.ongoing') }}</el-tag
                >
                <el-tag v-if="isArchived(c)" size="small" type="info" effect="plain" class="conv-mode-tag"
                  >{{ t('chat.side.archived') }}</el-tag
                >
              </div>
              <div class="conv-sub">📍 {{ npcGroupLocation(c) || c.location || t('chat.side.remote') }}</div>
            </div>
            <el-button
              class="conv-del"
              size="small"
              text
              type="danger"
              @click.stop="$emit('delete', c)"
              :title="t('chat.side.deleteTitle')"
            >
              <el-icon><HIcon name="Delete" /></el-icon>
            </el-button>
          </div>
        </div>
      </div>
    </template>
    <el-divider />
    <div class="side-header"><span>{{ t('chat.side.characters') }}</span></div>
    <div v-if="characters.length === 0" class="side-empty">{{ t('chat.side.noCharacters') }}</div>
    <div v-else class="conv-list">
      <div v-for="ch in characters" :key="ch.id" class="conv-item" @click="$emit('quick-chat', ch)">
        <el-avatar :size="24" class="char-avatar">{{ ch.name?.charAt(0) }}</el-avatar>
        <span class="conv-title">{{ ch.name }}</span>
      </div>
    </div>
  </div>

  <!-- New conversation dialog: one-on-one or group -->
  <el-dialog
    v-model="createDialog.visible"
    :title="createDialog.mode === 'group' ? t('chat.create.titleGroup') : t('chat.create.titleSingle')"
    width="560px"
  >
    <el-form label-width="82px">
      <el-form-item :label="t('chat.create.type')">
        <el-radio-group v-model="createDialog.mode" @change="onModeChange">
          <el-radio value="single">{{ t('chat.create.single') }}</el-radio>
          <el-radio value="group">{{ t('chat.create.group') }}</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item :label="createDialog.mode === 'group' ? t('chat.create.membersGroup') : t('chat.create.member')" required>
        <!-- Both chat modes accept special NPCs and ordinary residents -->
        <el-select
          v-if="createDialog.mode === 'single'"
          v-model="createDialog.memberRef"
          filterable
          :placeholder="t('chat.create.selectSingle')"
          style="width: 100%"
          @change="applyRuleTitle"
        >
          <el-option-group v-for="g in memberOptions" :key="g.label" :label="g.label">
            <el-option
              v-for="opt in g.options"
              :key="opt.ref"
              :label="opt.name + (opt.sub ? ' · ' + opt.sub : '')"
              :value="opt.ref"
            >
              <span>{{ opt.name }}</span>
              <el-tag
                v-if="opt.type === 'crowd' || opt.type === 'common'"
                size="small"
                type="warning"
                effect="plain"
                style="margin-left: 6px"
                >{{ t('chat.create.resident') }}</el-tag
              >
            </el-option>
          </el-option-group>
        </el-select>
        <!-- Group chat: select at least two members of either kind -->
        <el-select
          v-else
          v-model="createDialog.memberRefs"
          multiple
          filterable
          collapse-tags
          collapse-tags-tooltip
          :placeholder="t('chat.create.selectGroup')"
          style="width: 100%"
          @change="applyRuleTitle"
        >
          <el-option-group v-for="g in memberOptions" :key="g.label" :label="g.label">
            <el-option
              v-for="opt in g.options"
              :key="opt.ref"
              :label="opt.name + (opt.sub ? ' · ' + opt.sub : '')"
              :value="opt.ref"
            >
              <span>{{ opt.name }}</span>
              <el-tag
                v-if="opt.type === 'crowd' || opt.type === 'common'"
                size="small"
                type="warning"
                effect="plain"
                style="margin-left: 6px"
                >{{ t('chat.create.resident') }}</el-tag
              >
            </el-option>
          </el-option-group>
        </el-select>
      </el-form-item>
      <el-form-item :label="t('chat.create.location')">
        <el-select
          v-model="createDialog.location"
          filterable
          allow-create
          clearable
          default-first-option
          :placeholder="t('chat.create.locationPlaceholder')"
          style="width: 100%"
          @change="applyRuleTitle"
        >
          <el-option v-for="loc in locationOptions" :key="loc" :label="loc" :value="loc" />
        </el-select>
        <div class="scene-tip">{{ t('chat.create.locationTip') }}</div>
      </el-form-item>
      <el-form-item :label="t('chat.create.time')">
        <div class="time-row">
          <el-input :model-value="createDialog.gameTimeText || t('chat.create.loading')" readonly :placeholder="t('chat.create.timePlaceholder')">
            <template #append>
              <el-button :loading="timeLoading" @click="refreshSceneTime">{{ t('chat.create.refresh') }}</el-button>
            </template>
          </el-input>
        </div>
        <div class="scene-tip">{{ t('chat.create.timeTip') }}</div>
      </el-form-item>
      <el-form-item :label="t('chat.create.title')">
        <el-input
          v-model="createDialog.title"
          :placeholder="t('chat.create.titlePlaceholder')"
          maxlength="100"
          @input="createDialog.titleTouched = true"
        >
          <template #append>
            <el-button
              :disabled="createDialog.mode === 'group'"
              :loading="createDialog.aiTitleLoading"
              @click="doAiRewriteTitle"
              >{{ t('chat.create.aiRewrite') }}</el-button
            >
          </template>
        </el-input>
        <div class="scene-tip">{{ t('chat.create.titleTip') }}</div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="createDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
      <el-button type="primary" :loading="creating" @click="doCreateConv">{{ t('chat.create.submit') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Chat sidebar: conversation list plus the new-conversation dialog.
 * The parent owns data through useChatStream; this component renders the list,
 * handles the creation form and emits created.
 */
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { createConversation, generateConversationTitle } from '@/shared/api'
import { npcRef, npcIdOf } from '@/shared/npcRef'
import { isArchived, isGroup, isNpcGroup, npcGroupLocation } from '../composables/useChatStream'

const { t } = useI18n()

const props = defineProps({
  /** Project id used for creation and title generation. */
  projectId: { type: Number, required: true },
  /** Conversations. */
  conversations: { type: Array, default: () => [] },
  /** Project characters. */
  characters: { type: Array, default: () => [] },
  /** Ordinary residents available as members. */
  npcs: { type: Array, default: () => [] },
  /** Selected conversation id. */
  currentConvId: { type: [Number, String, null], default: null },
  /** Location choices shared with the edit-scene dialog. */
  locationOptions: { type: Array, default: () => [] },
  /** Loads location choices in the parent. */
  loadLocationOptions: { type: Function, default: null },
  /** Reads the world clock and updates the parent cache. */
  loadWorldClock: { type: Function, default: null },
  /** Embedded mode removes the outer card skin and lets the parent scroll. */
  embedded: { type: Boolean, default: false }
})
const emit = defineEmits(['select', 'delete', 'quick-chat', 'created'])

// Creation form member selection: one ref for single chat, many for group chat
const createDialog = reactive({
  visible: false,
  mode: 'single',
  memberRef: null,
  memberRefs: [],
  title: '',
  titleTouched: false,
  location: '',
  gameTimeText: '',
  aiTitleLoading: false
})
const creating = ref(false)
// World clock loading in the creation dialog
const timeLoading = ref(false)

/** Search text filtering by title and location. */
const keyword = ref('')
/** Whether NPC inner groups are expanded. */
const npcOpen = ref(false)
/** Whether the player has toggled NPC inner groups manually. */
const npcOpenTouched = ref(false)

/** Conversations matching the search text. */
const filteredConvs = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return props.conversations || []
  return (props.conversations || []).filter((c) => `${c.title || ''} ${c.location || ''}`.toLowerCase().includes(kw))
})

/** Player conversations: one-on-one and self-created groups. */
const myConvs = computed(() => filteredConvs.value.filter((c) => !isNpcGroup(c)))
/** NPC-initiated group conversations. */
const npcConvs = computed(() => filteredConvs.value.filter((c) => isNpcGroup(c)))
/** Active NPC group conversations. */
const activeNpcConvs = computed(() => npcConvs.value.filter((c) => !isArchived(c)))

/** Toggle NPC groups; a manual toggle disables auto-expand. */
function toggleNpcOpen() {
  npcOpen.value = !npcOpen.value
  npcOpenTouched.value = true
}

// Auto-expand once when active NPC groups exist.
watch(
  () => activeNpcConvs.value.length,
  (n) => {
    if (!npcOpenTouched.value && n > 0) npcOpen.value = true
  },
  { immediate: true }
)

// Member options: special NPCs and ordinary residents
const memberOptions = computed(() => {
  const specials = (props.characters || []).map((ch) => ({
    ref: npcRef(ch.id),
    name: ch.name,
    type: 'special',
    sub: ch.title || t('chat.create.roles.npc')
  }))
  const crowds = (props.npcs || []).map((n) => ({
    ref: npcRef(n.id),
    name: n.name,
    type: 'common',
    sub: n.occupation || n.affiliation || t('chat.create.roles.resident')
  }))
  return [
    { label: t('chat.create.roles.npc'), options: specials },
    { label: t('chat.create.roles.resident'), options: crowds }
  ]
})

/** Resolve a member name from its unified reference. */
function memberNameOf(ref) {
  const id = npcIdOf(ref)
  if (id == null) return null
  const ch = props.characters.find((x) => x.id === id)
  if (ch) return ch.name
  const n = props.npcs.find((x) => x.id === id)
  return n ? n.name : null
}

/** Compact world time for conversation titles. */
function shortGameTime(value) {
  if (!value) return ''
  const m = String(value).match(/(\d{2})月(\d{2})日\s*(\d{2})时(\d{2})分/)
  return m
    ? t('chat.create.gameTimeShort', { month: m[1], day: m[2], hour: m[3], minute: m[4] })
    : String(value)
}

/** Build a rule-based title from members, location and world time. */
function buildRuleTitle() {
  let name
  if (createDialog.mode === 'group') {
    name = (createDialog.memberRefs || [])
      .map((r) => memberNameOf(r))
      .filter(Boolean)
      .join(t('common.text.listSeparator'))
  } else {
    name = createDialog.memberRef ? memberNameOf(createDialog.memberRef) : null
  }
  const loc = createDialog.location?.trim() || t('chat.side.remote')
  const time = shortGameTime(createDialog.gameTimeText)
  return [name, loc, time].filter(Boolean).join(' · ')
}

/** Apply the generated title unless the player edited it. */
function applyRuleTitle() {
  if (createDialog.titleTouched) return
  createDialog.title = buildRuleTitle()
}

/** Refresh world time and the generated title. */
async function refreshSceneTime() {
  timeLoading.value = true
  try {
    const clock = props.loadWorldClock ? await props.loadWorldClock() : null
    createDialog.gameTimeText = clock?.gameTimeText || ''
  } catch (_) {
    /* Keep the previous value when the clock is unavailable. */
  } finally {
    timeLoading.value = false
  }
  applyRuleTitle()
}

/** Open the new-conversation dialog with a fresh scene. */
function openCreateConv() {
  if (props.characters.length === 0 && props.npcs.length === 0)
    return ElMessage.warning(t('chat.create.warnNoCharacters'))
  createDialog.mode = 'single'
  createDialog.memberRef = null
  createDialog.memberRefs = []
  createDialog.title = ''
  createDialog.titleTouched = false
  createDialog.location = ''
  createDialog.gameTimeText = ''
  createDialog.visible = true
  // Load location choices and world time
  if (props.loadLocationOptions) props.loadLocationOptions()
  refreshSceneTime()
}

/** Start a one-on-one conversation from a character shortcut. */
function quickChat(ch) {
  openCreateConv()
  createDialog.mode = 'single'
  createDialog.memberRef = npcRef(ch.id)
  applyRuleTitle()
}

/** Switch chat mode and reset the other member field. */
function onModeChange() {
  if (createDialog.mode === 'single') {
    createDialog.memberRefs = []
  } else {
    createDialog.memberRef = null
  }
  applyRuleTitle()
}

/** Create a conversation with its scene snapshot. */
async function doCreateConv() {
  const isGrp = createDialog.mode === 'group'
  const refs = isGrp ? createDialog.memberRefs || [] : createDialog.memberRef ? [createDialog.memberRef] : []
  if (!refs.length) {
    return ElMessage.warning(isGrp ? t('chat.create.warnSelectGroup') : t('chat.create.warnSelectMember'))
  }
  if (isGrp && refs.length < 2) return ElMessage.warning(t('chat.create.warnGroupMin'))
  creating.value = true
  try {
    const conv = await createConversation(props.projectId, {
      mode: createDialog.mode,
      title: createDialog.title || null,
      memberRefs: refs,
      location: createDialog.location?.trim() || null,
      gameTimeText: createDialog.gameTimeText?.trim() || null
    })
    ElMessage.success(isGrp ? t('chat.create.createdGroup') : t('chat.create.created'))
    createDialog.visible = false
    // The parent reloads the list and switches to the new conversation.
    emit('created', conv)
  } catch (e) {
    ElMessage.error(e.message || t('chat.create.failed'))
  } finally {
    creating.value = false
  }
}

/** Generate an AI title; the button is disabled for group chats. */
async function doAiRewriteTitle() {
  if (createDialog.mode === 'group') return ElMessage.info(t('chat.create.aiTitleGroupUnsupported'))
  // Check the option type because member refs no longer encode it.
  const opt = memberOptions.value.flatMap((g) => g.options).find((o) => o.ref === createDialog.memberRef)
  if (!opt || opt.type !== 'special') {
    return ElMessage.warning(t('chat.create.aiTitleNeedSpecial'))
  }
  createDialog.aiTitleLoading = true
  try {
    // AI titles use the special NPC profile; residents edit manually.
    const characterId = npcIdOf(createDialog.memberRef)
    const res = await generateConversationTitle(props.projectId, {
      characterId,
      location: createDialog.location?.trim() || undefined,
      gameTimeText: createDialog.gameTimeText?.trim() || undefined
    })
    createDialog.title = res.title
    createDialog.titleTouched = true // Treat the AI result as confirmed.
    ElMessage.success(t('chat.create.aiTitleDone'))
  } catch (e) {
    ElMessage.error(e.message || t('chat.create.aiTitleFailed'))
  } finally {
    createDialog.aiTitleLoading = false
  }
}

defineExpose({ openCreateConv, quickChat })
</script>

<style scoped>
/* Left column: conversations and characters */
.chat-side {
  width: var(--page-aside-w, 260px);
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
  box-shadow: var(--shadow-lv1);
  flex-shrink: 0;
}
/* Embedded: no second card and the parent owns scrolling. */
.chat-side.is-embedded {
  width: auto;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  box-shadow: none;
  overflow: visible;
  gap: 8px;
}
.side-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
  color: var(--text-primary);
  padding: 4px 2px 8px;
}
/* Embedded: the tab label already says Conversations, so only keep the New button. */
.side-header.is-embedded {
  justify-content: flex-end;
  padding: 0 0 4px;
}
.side-empty {
  color: var(--text-secondary);
  font-size: var(--fs-body);
  padding: 12px 4px;
}
.conv-search {
  margin-bottom: 8px;
}
.conv-group + .conv-group {
  margin-top: 10px;
}
.conv-group-head {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 2px 4px 6px;
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  font-family: inherit;
  font-size: var(--fs-caption);
  font-weight: 600;
  letter-spacing: 0.06em;
  text-align: left;
}
.conv-group-head.is-toggle {
  cursor: pointer;
}
.conv-group-head.is-toggle:hover {
  color: var(--text-primary);
}
.conv-group-head:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring-inset);
}
.conv-group-count {
  color: var(--text-faint, var(--text-tertiary));
  font-weight: 400;
}
.conv-live-count {
  color: var(--el-color-success);
  font-weight: 600;
  letter-spacing: 0;
}
.conv-caret {
  margin-left: auto;
}
.conv-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.conv-item {
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
}
.conv-text {
  flex: 1;
  min-width: 0;
}
.conv-del {
  flex-shrink: 0;
  opacity: 0;
  transition: opacity var(--duration-hover) var(--ease-standard);
}
/* Reveal the row button on keyboard focus too. */
.conv-item:hover .conv-del,
.conv-item:focus-within .conv-del {
  opacity: 1;
}
.conv-item:hover {
  background: var(--bg-hover);
}
.conv-item.active {
  background: var(--accent-soft);
}
.conv-title {
  font-size: var(--fs-body);
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.conv-mode-tag {
  margin-left: 4px;
  transform: translateY(-1px);
}
.conv-sub {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.char-avatar {
  flex-shrink: 0;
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

/* Narrow screens shrink the fixed column so the conversation keeps readable width. */
@media (max-width: 1440px) {
  .chat-side {
    width: calc(var(--page-aside-w, 260px) - 40px);
  }
}
@media (max-width: 1024px) {
  .chat-side {
    width: calc(var(--page-aside-w, 260px) - 60px);
  }
}
</style>
