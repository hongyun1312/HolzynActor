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
  <!-- Player marker card: presence, location, carried items, movement and speech. -->
  <div class="phud" :class="{ 'is-out': !present, 'is-collapsed': !present && !enterOpen }">
    <template v-if="present">
      <div class="phud-head">
        <span class="phud-dot"></span>
        <span class="phud-name">{{ avatar.name || t('home.hud.you') }}</span>
        <span class="phud-place">{{ avatar.locationKey || t('home.hud.notLanded') }}</span>
        <span v-if="bagCount" class="phud-bag">{{ t('home.hud.bag', { count: bagCount }) }}</span>
      </div>

      <div class="phud-row">
        <el-select
          v-model="target"
          size="small"
          class="phud-select"
          :placeholder="t('home.hud.destination')"
          filterable
          allow-create
          :loading="placesLoading"
        >
          <el-option v-for="p in places" :key="p" :label="p" :value="p" />
        </el-select>
        <el-button size="small" :loading="busy" :disabled="!target" @click="go">{{
          t('home.hud.walk')
        }}</el-button>
      </div>

      <div class="phud-row">
        <el-input
          v-model="words"
          size="small"
          maxlength="200"
          :placeholder="t('home.hud.speakPlaceholder')"
          @keyup.enter="speak"
        />
        <el-button size="small" type="primary" :loading="busy" :disabled="!words.trim()" @click="speak">
          {{ t('home.hud.speak') }}
        </el-button>
      </div>

      <div v-if="hint" class="phud-hint">{{ hint }}</div>

      <div class="phud-foot">
        <el-button text size="small" @click="leave">{{ t('home.hud.leaveWorld') }}</el-button>
      </div>
    </template>

    <template v-else>
      <!-- When absent, keep only an Enter pill so the map's event row stays visible. -->
      <button v-if="!enterOpen" type="button" class="phud-pill" @click="enterOpen = true">
        <span class="phud-dot is-off"></span>
        <span>{{ t('home.hud.enterWorld') }}</span>
      </button>
      <template v-else>
        <div class="phud-head">
          <span class="phud-dot is-off"></span>
          <span class="phud-name">{{ t('home.hud.enterWorld') }}</span>
          <button type="button" class="phud-x" :title="t('home.hud.collapse')" @click="enterOpen = false">
            ×
          </button>
        </div>
        <div class="phud-row">
          <el-input
            v-model="enterName"
            size="small"
            maxlength="64"
            :placeholder="t('home.hud.namePlaceholder')"
            @keyup.enter="enter"
          />
          <el-button size="small" type="primary" :loading="busy" @click="enter">{{
            t('home.hud.enter')
          }}</el-button>
        </div>
        <div class="phud-hint">{{ t('home.hud.autoLeaveHint') }}</div>
      </template>
    </template>
  </div>
</template>

<script setup>
/**
 * Player HUD in the bottom-left of the map.
 *
 * Shows the location name rather than coordinates, and asks the parent to refresh after
 * each action so the HUD and map always describe one snapshot.
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { enterWorld, heartbeatPlayer, leaveWorld, movePlayer, sayInWorld } from '@/shared/api/player'
import { fetchWorldLocations } from '@/shared/api/world'

const { t } = useI18n()

const props = defineProps({
  /** Project id */
  projectId: { type: [Number, String], required: true },
  /** Presence snapshot from the parent (`{ present, avatar }`), or null before loading */
  player: { type: Object, default: null }
})

const emit = defineEmits(['changed'])

/** Heartbeat interval in milliseconds. */
const HEARTBEAT_MS = 30_000

const busy = ref(false)
const words = ref('')
const target = ref('')
const enterName = ref('')
/** Whether the Enter panel is expanded. */
const enterOpen = ref(false)
const hint = ref('')
const places = ref([])
const placesLoading = ref(false)
let timer = null

const present = computed(() => Boolean(props.player?.present))
const avatar = computed(() => props.player?.avatar || {})
const bagCount = computed(() => (avatar.value.items || []).length)

onMounted(async () => {
  loadPlaces()
  timer = setInterval(beat, HEARTBEAT_MS)
  if (present.value) beat()
})

onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
  timer = null
})

watch(
  () => props.projectId,
  () => {
    hint.value = ''
    words.value = ''
    target.value = ''
    loadPlaces()
  }
)

async function loadPlaces() {
  placesLoading.value = true
  try {
    const list = await fetchWorldLocations(props.projectId)
    places.value = (list || []).map((l) => l.name).filter(Boolean)
  } catch (_) {
    places.value = []
  } finally {
    placesLoading.value = false
  }
}

async function enter() {
  busy.value = true
  hint.value = ''
  try {
    const draft = enterName.value.trim() ? { name: enterName.value.trim() } : undefined
    await enterWorld(props.projectId, draft)
    emit('changed')
    ElMessage.success(t('home.hud.entered'))
  } catch (e) {
    ElMessage.error(
      t('home.hud.errors.enterFailed', { message: e?.message || t('home.hud.retryLater') })
    )
  } finally {
    busy.value = false
  }
}

async function leave() {
  busy.value = true
  try {
    await leaveWorld(props.projectId)
    emit('changed')
    hint.value = t('home.hud.left')
  } catch (e) {
    ElMessage.error(
      t('home.hud.errors.leaveFailed', { message: e?.message || t('home.hud.retryLater') })
    )
  } finally {
    busy.value = false
  }
}

async function go() {
  const place = String(target.value || '').trim()
  if (!place) return
  busy.value = true
  hint.value = ''
  try {
    const view = await movePlayer(props.projectId, place)
    hint.value = t('home.hud.movedTo', { place: view?.locationKey || place })
    target.value = ''
    emit('changed')
  } catch (e) {
    ElMessage.error(
      t('home.hud.errors.moveFailed', { message: e?.message || t('home.hud.retryLater') })
    )
  } finally {
    busy.value = false
  }
}

async function speak() {
  const text = words.value.trim()
  if (!text) return
  busy.value = true
  hint.value = ''
  try {
    const result = await sayInWorld(props.projectId, text)
    words.value = ''
    const heard = result?.heardBy || []
    hint.value = heard.length
      ? t('home.hud.heard', { names: heard.join(t('common.text.listSeparator')) })
      : t('home.hud.unheard')
    emit('changed')
  } catch (e) {
    ElMessage.error(
      t('home.hud.errors.speakFailed', { message: e?.message || t('home.hud.retryLater') })
    )
  } finally {
    busy.value = false
  }
}

/** Heartbeat refreshes presence time only. */
async function beat() {
  if (!present.value) return
  try {
    const result = await heartbeatPlayer(props.projectId)
    if (result && result.present === false) {
      hint.value = t('home.hud.timedOut')
      emit('changed')
    }
  } catch (_) {
    // A failed heartbeat is silent; the next tick retries.
  }
}
</script>

<style scoped>
.phud {
  position: absolute;
  left: 12px;
  bottom: 12px;
  width: 320px;
  padding: 10px 12px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
  gap: 8px;
  z-index: var(--z-sidebar);
}
.phud.is-out {
  opacity: 0.96;
}
/* Collapsed: only a pill remains, leaving the map open. */
.phud.is-collapsed {
  width: auto;
  padding: 0;
  border: none;
  background: transparent;
  box-shadow: none;
}
.phud-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 14px;
  border: 1px solid var(--hm-border-soft, var(--border-l1));
  border-radius: var(--radius-md);
  background: var(--hm-panel-strong, var(--bg-layer-1));
  box-shadow: var(--shadow-lv1, var(--shadow-sm));
  color: var(--text-primary);
  font-family: inherit;
  font-size: var(--fs-body);
  cursor: pointer;
  transition:
    border-color var(--duration-hover) var(--ease-standard),
    background var(--duration-hover) var(--ease-standard);
}
.phud-pill:hover {
  border-color: var(--accent-border, var(--accent));
}
.phud-pill:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring);
}
.phud-x {
  margin-left: auto;
  border: none;
  background: transparent;
  padding: 0 2px;
  color: var(--text-tertiary);
  font-size: var(--fs-subtitle);
  line-height: 1;
  cursor: pointer;
}
.phud-x:hover {
  color: var(--text-primary);
}

.phud-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.phud-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  background: #2f6bff;
  flex-shrink: 0;
}
.phud-dot.is-off {
  background: var(--text-tertiary);
}
.phud-name {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.phud-place {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.phud-bag {
  margin-left: auto;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.phud-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.phud-select {
  flex: 1;
  min-width: 0;
}
.phud-hint {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.phud-foot {
  display: flex;
  justify-content: flex-end;
}

/* Phone portrait: the expanded card is 320px wide, which leaves no map visible behind it. */
html[data-viewport='phone'] .phud {
  left: 8px;
  bottom: 8px;
  width: min(320px, calc(100% - 80px));
}
</style>
