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
  <!--
    地图左下的「你」：在不在场、站在哪、身上有什么、能不能说句话。
    这些东西只有在地图页才成立——它回答的是"我此刻在这个世界的哪里"，离开地图就没有所指。
  -->
  <div class="phud" :class="{ 'is-out': !present, 'is-collapsed': !present && !enterOpen }">
    <template v-if="present">
      <div class="phud-head">
        <span class="phud-dot"></span>
        <span class="phud-name">{{ avatar.name || '你' }}</span>
        <span class="phud-place">{{ avatar.locationKey || '还没落地' }}</span>
        <span v-if="bagCount" class="phud-bag">身上 {{ bagCount }} 件</span>
      </div>

      <div class="phud-row">
        <el-select
          v-model="target"
          size="small"
          class="phud-select"
          placeholder="去哪儿"
          filterable
          allow-create
          :loading="placesLoading"
        >
          <el-option v-for="p in places" :key="p" :label="p" :value="p" />
        </el-select>
        <el-button size="small" :loading="busy" :disabled="!target" @click="go">走过去</el-button>
      </div>

      <div class="phud-row">
        <el-input v-model="words" size="small" maxlength="200" placeholder="在这里说一句话" @keyup.enter="speak" />
        <el-button size="small" type="primary" :loading="busy" :disabled="!words.trim()" @click="speak"> 说 </el-button>
      </div>

      <div class="phud-row">
        <el-select
          v-model="companionPick"
          size="small"
          class="phud-select"
          placeholder="带谁一起走"
          filterable
          clearable
          :loading="companionsLoading"
        >
          <el-option v-for="c in companionChoices" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
        <el-button size="small" :loading="busy" :disabled="!companionPick" @click="bringCompanion"> 带上她 </el-button>
      </div>

      <div v-if="companions.length" class="phud-companions">
        <span v-for="c in companions" :key="c.companionId" class="phud-chip">
          {{ c.displayName || '她' }} · {{ c.locationKey || '未落地' }}
          <button type="button" class="phud-chip-x" title="让她回去" @click="sendBack(c)">×</button>
        </span>
      </div>

      <div v-if="hint" class="phud-hint">{{ hint }}</div>

      <div class="phud-foot">
        <el-button text size="small" @click="leave">离开这个世界</el-button>
      </div>
    </template>

    <template v-else>
      <!-- 不在场时只留一颗「进入」药丸：地图底部要留给事件条，不能先摆一张大卡 -->
      <button v-if="!enterOpen" type="button" class="phud-pill" @click="enterOpen = true">
        <span class="phud-dot is-off"></span>
        <span>进入这个世界</span>
      </button>
      <template v-else>
        <div class="phud-head">
          <span class="phud-dot is-off"></span>
          <span class="phud-name">进入这个世界</span>
          <button type="button" class="phud-x" title="收起" @click="enterOpen = false">×</button>
        </div>
        <div class="phud-row">
          <el-input
            v-model="enterName"
            size="small"
            maxlength="64"
            placeholder="你的名字（可空）"
            @keyup.enter="enter"
          />
          <el-button size="small" type="primary" :loading="busy" @click="enter">进入</el-button>
        </div>
        <div class="phud-hint">离开页面五分钟后自动离场，世界照常推进。</div>
      </template>
    </template>
  </div>
</template>

<script setup>
/**
 * 玩家化身的 HUD（地图左下角）。
 *
 * <p><b>为什么位置展示用地点名而不是坐标</b>：用户关心的是「我在集市」，「我在 (312.4, 88.1)」
 * 是给机器看的。坐标只用于在地图上画那个点，由父级管线拉数据后交给舞台。</p>
 *
 * <p><b>为什么动作之后要回调父级刷新</b>：图上的点与这里的地点名必须来自同一次快照。
 * 这里自己再拉一份，就会出现「HUD 说在东边、图上还画在西边」的两份状态。</p>
 *
 * <p><b>为什么「带谁一起」也在这块 UI 上</b>：入场的前提是你已经在世界里（她跟着你走），
 * 而「你在不在」只有这块 UI 知道。把它放到陪伴页，用户就得先跳到另一个页面、再回来确认她跟上了。</p>
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { enterWorld, heartbeatPlayer, leaveWorld, movePlayer, sayInWorld } from '@/shared/api/player'
import { listCompanions } from '@/shared/api/companion'
import { enterCompanionWorld, leaveCompanionWorld } from '@/shared/api/companionPresence'
import { fetchWorldLocations } from '@/shared/api/world'

const props = defineProps({
  /** 项目 ID */
  projectId: { type: [Number, String], required: true },
  /** 父级拉到的在场快照（{@code {present, avatar}}；null=还没拉到） */
  player: { type: Object, default: null },
  /** 父级拉到的在场影子（{@code CompanionPresenceView} 列表；空数组=没人在跟） */
  companions: { type: Array, default: () => [] }
})

const emit = defineEmits(['changed'])

/** 心跳间隔（毫秒）：超时阈值的五分之一，留足重试。 */
const HEARTBEAT_MS = 30_000

const busy = ref(false)
const words = ref('')
const target = ref('')
const enterName = ref('')
/** 「进入这个世界」面板是否展开（默认收起，只显示药丸） */
const enterOpen = ref(false)
const hint = ref('')
const places = ref([])
const placesLoading = ref(false)
const companionPick = ref('')
const companionOptions = ref([])
const companionsLoading = ref(false)
let timer = null

const present = computed(() => Boolean(props.player?.present))
const avatar = computed(() => props.player?.avatar || {})
const bagCount = computed(() => (avatar.value.items || []).length)

/** 已在这个世界里的人不再出现在下拉框里（否则点一次就是一次无意义的重复入场）。 */
const companionChoices = computed(() => {
  const here = new Set((props.companions || []).map((c) => Number(c.companionId)))
  return companionOptions.value.filter((c) => !here.has(Number(c.id)))
})

onMounted(async () => {
  loadPlaces()
  loadCompanions()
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
    companionPick.value = ''
    loadPlaces()
    loadCompanions()
  }
)

watch(present, (value) => {
  if (value) loadCompanions()
})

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

/** 可带进世界的角色：陪伴插件没装/没启用时这里空着，界面自然只留下「进入世界」。 */
async function loadCompanions() {
  companionsLoading.value = true
  try {
    const list = await listCompanions()
    companionOptions.value = (list || []).filter((c) => c && c.id)
  } catch (_) {
    companionOptions.value = []
  } finally {
    companionsLoading.value = false
  }
}

async function bringCompanion() {
  const id = Number(companionPick.value)
  if (!id) return
  busy.value = true
  hint.value = ''
  try {
    const view = await enterCompanionWorld(props.projectId, id)
    companionPick.value = ''
    hint.value = (view?.displayName || '她') + '跟上来了'
    emit('changed')
  } catch (e) {
    ElMessage.error('带不进来：' + (e?.message || '请稍后重试'))
  } finally {
    busy.value = false
  }
}

async function sendBack(companion) {
  const id = Number(companion?.companionId)
  if (!id) return
  busy.value = true
  try {
    await leaveCompanionWorld(props.projectId, id)
    hint.value = (companion?.displayName || '她') + '回去了，她还会记得这里'
    emit('changed')
  } catch (e) {
    ElMessage.error('回不去：' + (e?.message || '请稍后重试'))
  } finally {
    busy.value = false
  }
}

async function enter() {
  busy.value = true
  hint.value = ''
  try {
    const draft = enterName.value.trim() ? { name: enterName.value.trim() } : undefined
    await enterWorld(props.projectId, draft)
    emit('changed')
    ElMessage.success('你进来了')
  } catch (e) {
    ElMessage.error('进不去：' + (e?.message || '请稍后重试'))
  } finally {
    busy.value = false
  }
}

async function leave() {
  busy.value = true
  try {
    await leaveWorld(props.projectId)
    emit('changed')
    hint.value = '你已经离开了。世界还在继续。'
  } catch (e) {
    ElMessage.error('离场失败：' + (e?.message || '请稍后重试'))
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
    hint.value = '你走到了' + (view?.locationKey || place)
    target.value = ''
    emit('changed')
  } catch (e) {
    ElMessage.error('去不了：' + (e?.message || '请稍后重试'))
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
    hint.value = heard.length ? `${heard.join('、')}听见了` : '这句话落在了空处'
    emit('changed')
  } catch (e) {
    ElMessage.error('说不出口：' + (e?.message || '请稍后重试'))
  } finally {
    busy.value = false
  }
}

/** 心跳：只刷新在场时间，不改变其它状态。 */
async function beat() {
  if (!present.value) return
  try {
    const result = await heartbeatPlayer(props.projectId)
    if (result && result.present === false) {
      hint.value = '太久没动，你已经被算作离开了'
      emit('changed')
    }
  } catch (_) {
    // 心跳失败不打扰用户：下一次再试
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
/* 收起态：只剩一颗药丸，不占地图版面 */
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
  border-radius: 10px;
  background: var(--hm-panel-strong, var(--bg-layer-1));
  box-shadow: var(--shadow-lv1, var(--shadow-sm));
  color: var(--text-primary);
  font-family: inherit;
  font-size: 0.82rem;
  cursor: pointer;
  transition:
    border-color 0.15s var(--dsw-ease),
    background 0.15s var(--dsw-ease);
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
  font-size: 0.9rem;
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
  border-radius: 50%;
  background: #2f6bff;
  flex-shrink: 0;
}
.phud-dot.is-off {
  background: var(--text-tertiary);
}
.phud-name {
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--text-primary);
}
.phud-place {
  font-size: 0.76rem;
  color: var(--text-secondary);
}
.phud-bag {
  margin-left: auto;
  font-size: 0.72rem;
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
  font-size: 0.72rem;
  color: var(--text-tertiary);
}
.phud-companions {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.phud-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 1px 6px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  font-size: 0.72rem;
  color: var(--text-secondary);
}
.phud-chip-x {
  border: none;
  background: transparent;
  padding: 0;
  cursor: pointer;
  line-height: 1;
  color: var(--text-tertiary);
}
.phud-chip-x:hover {
  color: var(--text-primary);
}
.phud-foot {
  display: flex;
  justify-content: flex-end;
}
</style>
