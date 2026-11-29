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
  <!-- 她的日记：按日期倒序，正文折叠展示，可手动让她补写今天 -->
  <div class="diary">
    <div class="diary-ops">
      <el-button size="small" :loading="writing" @click="writeToday">让她写今天的</el-button>
      <span class="diary-hint">每天一篇 · 写的是刚过去的那一天</span>
    </div>

    <div v-if="loading" class="diary-empty">正在翻她的本子…</div>
    <div v-else-if="!items.length" class="diary-empty">本子还是空的。等一天过去，她会自己写。</div>

    <ul v-else class="diary-list">
      <li v-for="item in items" :key="item.id" class="diary-item">
        <div class="diary-head">
          <span class="diary-date">{{ dayText(item) }}</span>
          <span v-if="item.moodSummary" class="diary-mood">{{ item.moodSummary }}</span>
        </div>
        <p class="diary-body" :class="{ folded: isFolded(item) }">{{ item.content }}</p>
        <button v-if="isFolded(item)" class="diary-more" @click="expand(item)">展开</button>
      </li>
    </ul>
  </div>
</template>

<script setup>
/**
 * 日记列表。
 *
 * <p>为什么默认折叠长正文：一篇日记可能三四百字，展开后一屏只装得下一篇——
 * 而用户打开这个抽屉的第一诉求是"她最近写了什么"，不是读完全部。</p>
 *
 * <p>为什么"写今天的"不传日期：补写历史日期属于调试动作，界面只提供
 * "今天"这一个自然意图；日期补写走接口参数，不在这里占一个日期选择器。</p>
 */
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getCompanionDiaries, writeCompanionDiary } from '@/shared/api/companion'
import { formatLocalDate } from '../lifeText'

const props = defineProps({
  /** 角色 ID */
  companionId: { type: Number, required: true }
})

const items = ref([])
const loading = ref(true)
const writing = ref(false)
const expanded = ref(new Set())

/** 折叠阈值：超过这个长度就只显示前几行。 */
const FOLD_LENGTH = 90

onMounted(load)

async function load() {
  loading.value = true
  try {
    items.value = (await getCompanionDiaries(props.companionId, 30)) || []
  } catch (_) {
    items.value = []
  } finally {
    loading.value = false
  }
}

async function writeToday() {
  writing.value = true
  try {
    const diary = await writeCompanionDiary(props.companionId)
    if (diary?.id) {
      const rest = items.value.filter((d) => d.id !== diary.id)
      items.value = [diary, ...rest]
      expanded.value.add(diary.id)
    }
    ElMessage.success('她写好了')
  } catch (e) {
    ElMessage.error('没能让她写：' + (e?.message || '请稍后重试'))
  } finally {
    writing.value = false
  }
}

function dayText(item) {
  return formatLocalDate(item.localDate) || '某一天'
}

function isFolded(item) {
  return (item.content || '').length > FOLD_LENGTH && !expanded.value.has(item.id)
}

function expand(item) {
  expanded.value.add(item.id)
}
</script>

<style scoped>
.diary { display: flex; flex-direction: column; gap: 12px; }
.diary-ops { display: flex; align-items: center; gap: 10px; }
.diary-hint { font-size: 0.72rem; color: var(--text-tertiary); }
.diary-empty { color: var(--text-tertiary); font-size: 0.82rem; padding: 18px 0; text-align: center; }
.diary-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 14px; }
.diary-item { padding: 12px 14px; border: 1px solid var(--border-l1); border-radius: var(--radius-sm); background: var(--bg-layer-1); }
.diary-head { display: flex; align-items: baseline; gap: 8px; margin-bottom: 6px; }
.diary-date { font-size: 0.84rem; font-weight: 600; color: var(--text-primary); }
.diary-mood { margin-left: auto; font-size: 0.72rem; color: var(--text-tertiary); }
.diary-body { margin: 0; font-size: 0.84rem; line-height: 1.7; color: var(--text-regular); white-space: pre-wrap; }
.diary-body.folded { display: -webkit-box; -webkit-line-clamp: 4; -webkit-box-orient: vertical; overflow: hidden; }
.diary-more { margin-top: 4px; border: none; background: none; padding: 0; color: var(--brand-primary); font-size: 0.76rem; cursor: pointer; }
</style>
