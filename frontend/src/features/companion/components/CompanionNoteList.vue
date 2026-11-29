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
  <!-- 她自己的时间：独处时记下的东西，以及有没有跟你说过 -->
  <div class="note">
    <div class="note-tip">这些是她一个人的时候想到的。已经告诉过你的会标出来。</div>

    <div v-if="loading" class="note-empty">正在看她写的东西…</div>
    <div v-else-if="!items.length" class="note-empty">她还没有独处过。安静一段时间，她会自己找事情做。</div>

    <ul v-else class="note-list">
      <li v-for="item in items" :key="item.id" class="note-item">
        <div class="note-head">
          <span class="note-kind">{{ noteSourceLabel(item.sourceKind) }}</span>
          <span v-if="item.topic" class="note-topic">{{ item.topic }}</span>
          <span class="note-time">{{ formatTime(item.createdAtEpochMilli, '') }}</span>
        </div>
        <p class="note-text">{{ item.summary }}</p>
        <span v-if="item.shared" class="note-shared">已经跟你提过</span>
      </li>
    </ul>
  </div>
</template>

<script setup>
/**
 * 独处笔记列表。
 *
 * <p>为什么把"已经跟你提过"显示出来：否则用户会以为她藏着话没说；标出来之后，
 * 这一页同时是"她的生活痕迹"和"她说出口的部分"，两个视角才对得上。</p>
 *
 * <p>为什么独白不进这一页：{@code monologue} 是"没说出口的话"的落库形式，
 * 由主动服务在决定沉默时写入；把它混进笔记会让"她一个人的时候"变成读心面板。</p>
 */
import { onMounted, ref } from 'vue'
import { getCompanionNotes } from '@/shared/api/companion'
import { formatTime, noteSourceLabel } from '../lifeText'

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
    const rows = (await getCompanionNotes(props.companionId, 30)) || []
    items.value = rows.filter((row) => row.sourceKind !== 'monologue')
  } catch (_) {
    items.value = []
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.note { display: flex; flex-direction: column; gap: 10px; }
.note-tip { font-size: 0.74rem; color: var(--text-tertiary); }
.note-empty { color: var(--text-tertiary); font-size: 0.82rem; padding: 18px 0; text-align: center; }
.note-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 10px; }
.note-item { padding: 10px 12px; border: 1px solid var(--border-l1); border-radius: var(--radius-sm); background: var(--bg-layer-1); }
.note-head { display: flex; align-items: baseline; gap: 8px; }
.note-kind { font-size: 0.72rem; color: var(--brand-primary); }
.note-topic { font-size: 0.74rem; color: var(--text-secondary); }
.note-time { margin-left: auto; font-size: 0.7rem; color: var(--text-tertiary); }
.note-text { margin: 6px 0 0; font-size: 0.84rem; line-height: 1.65; color: var(--text-regular); }
.note-shared { display: inline-block; margin-top: 4px; font-size: 0.7rem; color: var(--text-tertiary); }
</style>
