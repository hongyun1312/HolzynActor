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
  <!-- Roleplay drawer: session list, manual or AI casting, SSE playback, joins and leaves,
       finishing and archiving, and deletion. -->
  <el-drawer
    v-model="open"
    :title="t('home.roleplay.title')"
    size="520px"
    :destroy-on-close="false"
    class="hm-roleplay"
  >
    <div class="rp-body">
      <!-- Roleplay session list -->
      <div class="rp-head">
        <span class="rp-title">{{ t('home.roleplay.sessions') }}</span>
        <el-button size="small" type="primary" @click="openStart()">{{ t('home.roleplay.start') }}</el-button>
      </div>
      <div class="rp-list">
        <div
          v-for="ev in evolutions"
          :key="ev.id"
          class="rp-item"
          :class="{ active: current?.id === ev.id }"
          @click="selectEvolution(ev)"
        >
          <div class="rp-item-head">
            <span class="rp-item-title">{{ ev.title || t('home.roleplay.fallbackTitle') }}</span>
            <el-tag size="small" effect="plain">{{ ev.status }}</el-tag>
          </div>
          <div class="rp-item-meta">
            {{
              t('home.roleplay.meta', {
                mode: ev.mode,
                count: ev.participantCount || 0,
                day: (ev.gameDay || 0) + 1
              })
            }}
            <el-button text size="small" class="rp-item-del" @click.stop="doDelete(ev)">{{
              t('home.roleplay.delete')
            }}</el-button>
          </div>
        </div>
        <div v-if="!evolutions.length" class="rp-empty">
          {{ t('home.roleplay.emptyTitle') }}<br /><span>{{ t('home.roleplay.emptyHint') }}</span>
        </div>
      </div>

      <!-- Current roleplay: participants, playback controls and the turn stream -->
      <template v-if="current">
        <div class="rp-current">
          <div class="rp-current-head">
            <span class="rp-title">{{ current.title || t('home.roleplay.fallbackTitle') }}</span>
            <div class="rp-ops">
              <el-button
                v-if="current.status === 'running'"
                size="small"
                :type="streaming ? 'warning' : 'success'"
                @click="streaming ? stopPlayback() : startPlayback()"
                >{{ streaming ? t('home.roleplay.buttons.stop') : t('home.roleplay.buttons.play') }}</el-button
              >
              <el-button size="small" :loading="finishing" @click="doFinish()">{{
                t('home.roleplay.buttons.finish')
              }}</el-button>
            </div>
          </div>
          <!-- Participants -->
          <div class="rp-participants">
            <span class="rp-sub">{{ t('home.roleplay.participants', { count: activeParticipants.length }) }}</span>
            <div class="rp-p-list">
              <el-tag
                v-for="p in activeParticipants"
                :key="p.characterId"
                size="small"
                closable
                @close="doLeave(p.characterId)"
                >{{ p.characterName || charName(p.characterId) }}</el-tag
              >
              <el-select
                v-model="joinCharId"
                size="small"
                :placeholder="t('home.roleplay.joinPlaceholder')"
                clearable
                class="rp-join"
                @change="doJoin"
              >
                <el-option v-for="c in notInSceneChars" :key="c.id" :label="c.name" :value="c.id" />
              </el-select>
            </div>
          </div>
          <!-- Turn stream -->
          <div ref="streamRef" class="rp-stream">
            <div v-for="t in turns" :key="t.id" class="rp-turn" :class="'type-' + t.type">
              <span v-if="t.type === 'schedule'" class="rp-schedule">{{ t.content }}</span>
              <span v-else-if="t.type === 'system'" class="rp-system">{{ t.content }}</span>
              <template v-else>
                <span class="rp-turn-name">{{ t.characterName || charName(t.characterId) }}</span>
                <span class="rp-turn-text">{{ t.content }}<span v-if="t.streaming" class="rp-cursor">▍</span></span>
              </template>
            </div>
            <div v-if="!turns.length" class="rp-empty">{{ t('home.roleplay.streamEmpty') }}</div>
          </div>
        </div>
      </template>

      <!-- Start roleplay dialog -->
      <el-dialog v-model="startDialog.visible" :title="t('home.roleplay.dialogTitle')" width="460px" append-to-body>
        <el-form label-width="90px">
          <el-form-item :label="t('home.roleplay.form.mode')">
            <el-radio-group v-model="startDialog.mode">
              <el-radio value="manual">{{ t('home.roleplay.form.manual') }}</el-radio>
              <el-radio value="ai">{{ t('home.roleplay.form.ai') }}</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="startDialog.mode === 'manual'" :label="t('home.roleplay.form.characters')">
            <el-select
              v-model="startDialog.characterIds"
              multiple
              :placeholder="t('home.roleplay.form.charactersPlaceholder')"
              style="width: 100%"
            >
              <el-option v-for="c in characters" :key="c.id" :label="c.name" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('home.roleplay.form.scene')">
            <el-select
              v-model="startDialog.sceneId"
              clearable
              :placeholder="t('home.roleplay.form.scenePlaceholder')"
              style="width: 100%"
            >
              <el-option v-for="s in scenes" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('home.roleplay.form.background')">
            <el-input
              v-model="startDialog.background"
              type="textarea"
              :rows="3"
              :placeholder="t('home.roleplay.form.backgroundPlaceholder')"
            />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="startDialog.visible = false">{{ t('home.roleplay.form.cancel') }}</el-button>
          <el-button type="primary" :loading="starting" @click="doStart()">{{
            t('home.roleplay.form.start')
          }}</el-button>
        </template>
      </el-dialog>
    </div>
  </el-drawer>
</template>

<script setup>
/** Roleplay drawer backed by the evolution API and the shared SSE client. */
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { SSE_EVENTS } from '@/shared/sse/sseClient'
import { findActiveEvolutionStream, runEvolutionStream, subscribeEvolutionTask } from '@/shared/api/evolutionRuns'
import {
  fetchEvolutions,
  startEvolution,
  fetchEvolutionDetail,
  joinEvolution,
  leaveEvolution,
  finishEvolution,
  deleteEvolution,
  fetchCharacters,
  fetchScenes
} from '@/shared/api'

const props = defineProps({
  /** 项目 ID */
  projectId: { type: Number, default: null },
  /** 抽屉开关（v-model） */
  modelValue: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])

const open = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

// ===== 演化会话 =====
const evolutions = ref([])
const current = ref(null)
const turns = ref([])
const activeParticipants = ref([])
const characters = ref([])
const scenes = ref([])
const joinCharId = ref(null)
const finishing = ref(false)
const starting = ref(false)
const startDialog = reactive({ visible: false, mode: 'manual', sceneId: null, background: '', characterIds: [] })

import { reactive } from 'vue'

const { t } = useI18n()

/** Characters not currently in the scene. */
const notInSceneChars = computed(() => {
  const inIds = new Set(activeParticipants.value.map((p) => p.characterId))
  return characters.value.filter((c) => !inIds.has(c.id))
})

const streamRef = ref(null)
const streaming = ref(false)
let genClient = null

/** Display name for a character reference. */
function charName(id) {
  const ch = characters.value.find((c) => c.id === id)
  return ch ? ch.name : t('home.roleplay.unknownCharacter')
}

function scrollStream() {
  nextTick(() => {
    streamRef.value?.scrollTo({ top: streamRef.value.scrollHeight })
  })
}

/** Load base data whenever the drawer opens. */
watch(open, async (v) => {
  if (!v) {
    closePlayback()
    return
  }
  await loadBase()
  if (current.value) {
    await loadDetail(current.value.id)
    await resumeActivePlayback(current.value.id)
  }
})

async function loadBase() {
  try {
    characters.value = await fetchCharacters(props.projectId)
  } catch (_) {
    characters.value = []
  }
  try {
    scenes.value = await fetchScenes(props.projectId)
  } catch (_) {
    scenes.value = []
  }
  await loadEvolutions()
}

async function loadEvolutions() {
  try {
    evolutions.value = await fetchEvolutions(props.projectId)
    if (current.value) {
      const fresh = evolutions.value.find((e) => e.id === current.value.id)
      if (fresh) current.value = fresh
    }
  } catch (_) {
    evolutions.value = []
  }
}

async function selectEvolution(ev) {
  closePlayback()
  current.value = ev
  joinCharId.value = null
  await loadDetail(ev.id)
  await resumeActivePlayback(ev.id)
}

async function loadDetail(id) {
  try {
    const detail = await fetchEvolutionDetail(id)
    current.value = detail
    turns.value = detail.turns || []
    activeParticipants.value = (detail.participants || []).filter((p) => p.status === 'active')
    scrollStream()
  } catch (e) {
    ElMessage.error(e.message || t('home.roleplay.messages.loadFailed'))
  }
}

function openStart() {
  Object.assign(startDialog, { visible: true, mode: 'manual', sceneId: null, background: '', characterIds: [] })
}

async function doStart() {
  if (startDialog.mode === 'manual' && startDialog.characterIds.length === 0) {
    return ElMessage.warning(t('home.roleplay.messages.selectCharacter'))
  }
  starting.value = true
  try {
    const ev = await startEvolution(props.projectId, {
      mode: startDialog.mode,
      sceneId: startDialog.sceneId || undefined,
      background: startDialog.background || undefined,
      characterIds: startDialog.mode === 'ai' ? undefined : startDialog.characterIds
    })
    ElMessage.success(
      t('home.roleplay.messages.started', {
        title: ev.title || t('home.roleplay.fallbackTitle')
      })
    )
    startDialog.visible = false
    await loadEvolutions()
    await selectEvolution(ev)
    if (ev.status === 'running') startPlayback()
  } catch (e) {
    ElMessage.error(e.message || t('home.roleplay.messages.startFailed'))
  } finally {
    starting.value = false
  }
}

// ===== Continuous playback backed by the task runtime =====

function playbackHandlers() {
  return {
    onEvent: (name, d) => handlePlaybackEvent(name, d),
    onFinished: (d) => handlePlaybackFinished(d),
    onError: (err) => handlePlaybackError(err)
  }
}

function startPlayback() {
  if (!current.value || current.value.status !== 'running') return
  if (streaming.value) return
  closePlayback()
  streaming.value = true
  genClient = runEvolutionStream(current.value.id, playbackHandlers())
}

async function resumeActivePlayback(evolutionId) {
  if (!current.value || current.value.id !== evolutionId || streaming.value) return
  let task
  try {
    task = await findActiveEvolutionStream(evolutionId)
  } catch (_) {
    return
  }
  if (!task || !current.value || current.value.id !== evolutionId || streaming.value) return
  streaming.value = true
  genClient = subscribeEvolutionTask(
    task.taskId,
    playbackHandlers(),
    Number(task.lastSequence || 0),
    () => current.value?.id === evolutionId,
    () => {
      genClient = null
    }
  )
}

function handlePlaybackEvent(name, d) {
  if (!d || typeof d !== 'object') return
  if (name === SSE_EVENTS.SCHEDULE) {
    const nameText = d.characterId ? charName(d.characterId) : t('home.roleplay.unknownSpeaker')
    const kind = d.beatType === 'action' ? t('home.roleplay.scheduleAction') : t('home.roleplay.scheduleReply')
    turns.value.push({
      id: `sch-${Date.now()}-${Math.random()}`,
      type: 'schedule',
      streaming: false,
      content: t('home.roleplay.schedule', {
        name: nameText,
        kind,
        desire: d.desire,
        reason: d.reason || ''
      })
    })
    scrollStream()
  } else if (name === SSE_EVENTS.SYSTEM) {
    turns.value.push({ id: `sys-${Date.now()}-${Math.random()}`, type: 'system', streaming: false, content: d.content })
    scrollStream()
  } else if (name === SSE_EVENTS.MESSAGE_START) {
    turns.value.push({
      id: `s-${Date.now()}`,
      type: d.type === 'action' ? 'action' : 'text',
      streaming: true,
      characterId: d.characterId,
      characterName: d.characterName,
      content: ''
    })
    scrollStream()
  } else if (name === SSE_EVENTS.TOKEN) {
    const row = [...turns.value].reverse().find((t) => t.streaming && t.characterId === d.characterId)
    if (row) {
      row.content += d.delta
      scrollStream()
    }
  } else if (name === SSE_EVENTS.DONE) {
    const row = [...turns.value].reverse().find((t) => t.streaming && t.characterId === d.characterId)
    if (row) {
      row.streaming = false
      row.content = d.content || row.content
    } else if (d.content) {
      turns.value.push({
        id: `d-${Date.now()}-${Math.random()}`,
        type: d.type === 'action' ? 'action' : 'text',
        streaming: false,
        characterId: d.characterId,
        characterName: charName(d.characterId),
        content: d.content
      })
    }
    scrollStream()
  }
}

async function handlePlaybackFinished() {
  closePlayback()
  ElMessage.success(t('home.roleplay.messages.finished'))
  await loadEvolutions()
  if (current.value) await loadDetail(current.value.id)
}

async function handlePlaybackError(err) {
  let msg = err?.message || t('home.roleplay.messages.playbackFailed')
  if (err && err.kind === 'event' && err.data && err.data.message) msg = err.data.message
  closePlayback()
  ElMessage.error(msg)
  if (current.value) await loadDetail(current.value.id)
}

function stopPlayback() {
  if (genClient && typeof genClient.cancel === 'function') genClient.cancel()
  closePlayback()
  ElMessage.info(t('home.roleplay.messages.stopped'))
}

function closePlayback() {
  if (genClient) {
    genClient.close()
    genClient = null
  }
  streaming.value = false
}

async function doJoin() {
  if (!joinCharId.value || !current.value) return
  try {
    await joinEvolution(current.value.id, joinCharId.value)
    ElMessage.success(t('home.roleplay.messages.joined'))
    joinCharId.value = null
    await loadDetail(current.value.id)
  } catch (e) {
    ElMessage.error(e.message || t('home.roleplay.messages.joinFailed'))
  }
}

async function doLeave(characterId) {
  if (!current.value) return
  try {
    await leaveEvolution(current.value.id, characterId)
    ElMessage.success(t('home.roleplay.messages.left'))
    await loadDetail(current.value.id)
  } catch (e) {
    ElMessage.error(e.message || t('home.roleplay.messages.leaveFailed'))
  }
}

async function doFinish() {
  if (!current.value) return
  try {
    await ElMessageBox.confirm(t('home.roleplay.messages.finishConfirm'), t('home.roleplay.messages.finishTitle'), {
      type: 'warning'
    })
  } catch (_) {
    return
  }
  finishing.value = true
  try {
    const res = await finishEvolution(current.value.id)
    ElMessage.success(
      t('home.roleplay.messages.archived', {
        title: res.event?.title || t('home.roleplay.fallbackTitle'),
        count: res.memoryCount
      })
    )
    await loadEvolutions()
    if (current.value) await loadDetail(current.value.id)
  } catch (e) {
    ElMessage.error(e.message || t('home.roleplay.messages.archiveFailed'))
  } finally {
    finishing.value = false
  }
}

async function doDelete(ev) {
  try {
    await ElMessageBox.confirm(
      t('home.roleplay.messages.deleteConfirm', {
        title: ev.title || t('home.roleplay.fallbackTitle')
      }),
      t('home.roleplay.messages.deleteTitle'),
      { type: 'warning' }
    )
  } catch (_) {
    return
  }
  try {
    await deleteEvolution(ev.id)
    ElMessage.success(t('home.roleplay.messages.deleted'))
    if (current.value?.id === ev.id) {
      closePlayback()
      current.value = null
      turns.value = []
      activeParticipants.value = []
    }
    await loadEvolutions()
  } catch (e) {
    ElMessage.error(e.message || t('home.roleplay.messages.deleteFailed'))
  }
}

onBeforeUnmount(() => closePlayback())
</script>

<style scoped>
.rp-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
  height: 100%;
  min-height: 0;
}
.rp-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.rp-title {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--text-primary, #e8f0ff);
}
.rp-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 30%;
  overflow-y: auto;
}
.rp-item {
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  border: 1px solid var(--border-light, rgba(120, 160, 255, 0.22));
  transition: all var(--duration-hover) var(--ease-standard);
}
.rp-item:hover {
  border-color: var(--brand-primary, #409eff);
}
.rp-item.active {
  border-color: var(--brand-primary, #409eff);
  background: var(--brand-gradient-soft, rgba(77, 159, 255, 0.14));
}
.rp-item-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.rp-item-title {
  font-size: var(--fs-body-sm);
  font-weight: 600;
  color: var(--text-primary, #e8f0ff);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rp-item-meta {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary, #9db8e8);
  display: flex;
  align-items: center;
  gap: 6px;
}
.rp-item-del {
  margin-left: auto;
}
.rp-current {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
  min-height: 0;
}
.rp-current-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.rp-ops {
  display: flex;
  align-items: center;
  gap: 6px;
}
.rp-participants {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.rp-sub {
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--text-secondary, #9db8e8);
}
.rp-p-list {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
}
.rp-join {
  width: 120px;
}
.rp-stream {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  border: 1px solid var(--border-light, var(--hm-border));
  border-radius: var(--radius-sm);
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  background: var(--bg-layer-1, var(--hm-panel));
}
.rp-turn {
  font-size: var(--fs-body-sm);
  line-height: 1.7;
}
.rp-schedule {
  color: var(--text-secondary, var(--hm-text-dim));
  font-size: var(--fs-body-sm);
}
.rp-system {
  color: var(--hm-orange, #ff8f6b);
  font-size: var(--fs-body-sm);
}
.rp-turn-name {
  font-weight: 700;
  color: var(--hm-gold, #ffd45c);
  margin-right: 6px;
}
.rp-turn-text {
  color: var(--text-primary, var(--hm-text));
  word-break: break-word;
}
.rp-cursor {
  color: var(--hm-green, #52d68a);
  animation: blink var(--anim-quick) infinite;
}
.rp-empty {
  font-size: var(--fs-body-sm);
  color: var(--text-placeholder, #6b7fa8);
  text-align: center;
  padding: 16px 8px;
  line-height: 1.8;
}
.rp-empty span {
  font-size: var(--fs-meta);
}
.rp-stream::-webkit-scrollbar {
  width: 5px;
}
.rp-stream::-webkit-scrollbar-thumb {
  background: var(--hm-border, rgba(120, 160, 255, 0.3));
  border-radius: var(--radius-xs);
}
@keyframes blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.2;
  }
}
</style>
