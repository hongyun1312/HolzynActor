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
  <!-- 她的一天：说过的话、睡下、醒来，按时间正序 -->
  <div class="time">
    <div v-if="loading" class="time-empty">正在对时间…</div>
    <div v-else-if="!items.length" class="time-empty">今天还什么都没发生。</div>

    <ul v-else class="time-list">
      <li v-for="(item, index) in items" :key="`${item.kind}-${item.atEpochMilli}-${index}`" class="time-item">
        <span class="time-clock">{{ clockOf(item.atEpochMilli) }}</span>
        <span class="time-dot" :class="`is-${item.kind}`"></span>
        <span class="time-text" :class="{ 'is-me': item.role === 'user' }">{{ item.summary }}</span>
      </li>
    </ul>
  </div>
</template>

<script setup>
/**
 * 个人时间线。
 *
 * <p>为什么只取"今天"：时间线回答的是"她今天怎么过的"，跨天之后信息密度会被
 * 睡醒记录冲淡；跨天回顾由日记承担，两者不重复。</p>
 *
 * <p>为什么这里不再按时间二次排序：后端已经按时间正序给出并混合了消息与作息事件，
 * 前端再排一次会在同一毫秒的两个事件上翻车（排序不稳定）。</p>
 */
import { onMounted, ref } from 'vue'
import { getCompanionTimeline } from '@/shared/api/companion'

const props = defineProps({
  /** 角色 ID */
  companionId: { type: Number, required: true }
})

const items = ref([])
const loading = ref(true)

onMounted(load)

async function load() {
  loading.value = true
  try {
    items.value = (await getCompanionTimeline(props.companionId)) || []
  } catch (_) {
    items.value = []
  } finally {
    loading.value = false
  }
}

function clockOf(epochMilli) {
  if (!epochMilli) return ''
  const date = new Date(epochMilli)
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}
</script>

<style scoped>
.time { display: flex; flex-direction: column; }
.time-empty { color: var(--text-tertiary); font-size: 0.82rem; padding: 18px 0; text-align: center; }
.time-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
.time-item { display: flex; align-items: baseline; gap: 8px; padding: 6px 0; font-size: 0.82rem; }
.time-clock { flex-shrink: 0; width: 40px; font-variant-numeric: tabular-nums; color: var(--text-tertiary); }
.time-dot { flex-shrink: 0; width: 6px; height: 6px; border-radius: 50%; background: var(--border-l2); align-self: center; }
.time-dot.is-message { background: var(--brand-primary); }
.time-dot.is-sleep { background: var(--border-l2); }
.time-dot.is-wake { background: var(--success-color, #00b42a); }
.time-text { flex: 1; min-width: 0; color: var(--text-regular); }
.time-text.is-me { color: var(--text-secondary); }
</style>
