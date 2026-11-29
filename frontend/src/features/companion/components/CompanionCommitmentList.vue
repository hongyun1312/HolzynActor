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
  <!-- 惦记：她答应你的事、她挂着要问你的话，以及"到点她会自己说" -->
  <div class="cmt">
    <div class="cmt-ops">
      <el-input
        v-model="draft"
        size="small"
        maxlength="80"
        show-word-limit
        placeholder="记一件要她惦记的事，比如：明天问我面试怎么样"
        @keyup.enter="submit"
      />
      <el-date-picker
        v-model="dueAt"
        size="small"
        type="datetime"
        placeholder="到点提醒（可空）"
        value-format="x"
        class="cmt-picker"
      />
      <el-button size="small" type="primary" :loading="saving" :disabled="!draft.trim()" @click="submit">
        记下
      </el-button>
    </div>

    <div v-if="loading" class="cmt-empty">正在翻她的备忘…</div>
    <div v-else-if="!items.length" class="cmt-empty">她暂时没有挂着的事。</div>

    <ul v-else class="cmt-list">
      <li v-for="item in items" :key="item.id" class="cmt-item" :class="`is-${item.status}`">
        <div class="cmt-head">
          <el-tag size="small" effect="plain" :type="item.kind === 'owner' ? 'success' : 'primary'">
            {{ commitmentKindLabel(item.kind) }}
          </el-tag>
          <span class="cmt-status">{{ commitmentStatusLabel(item.status) }}</span>
          <span v-if="item.dueAtEpochMilli" class="cmt-due">{{ formatTime(item.dueAtEpochMilli, '') }}</span>
          <el-button
            v-if="item.status === 'pending'"
            text
            size="small"
            class="cmt-cancel"
            :loading="cancelling === item.id"
            @click="cancel(item)"
          >不说了</el-button>
        </div>
        <p class="cmt-text">{{ item.content }}</p>
        <span v-if="item.postponeCount" class="cmt-postpone">已经往后推了 {{ item.postponeCount }} 次</span>
      </li>
    </ul>
  </div>
</template>

<script setup>
/**
 * 惦记列表 + 手记一条。
 *
 * <p>为什么类别不可选：`owner`（她答应你的事）与 `care`（她惦记着问你的）是两种**语气**，
 * 由她从对话里自己判断出来的；让用户在表单里勾选"这算哪一类"等于把她的心思变成配置项。
 * 手动记的一律按 `care`——用户写下的都是"希望她到时候惦记一下"。</p>
 *
 * <p>为什么只提供"不说了"这一个动作：到点触发、推迟都是她的行为，用户能做的只有撤回。
 * 把 status 做成下拉会让界面暗示"你可以替她决定什么时候说"。</p>
 */
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  addCompanionCommitment,
  cancelCompanionCommitment,
  getCompanionCommitments
} from '@/shared/api/companion'
import { commitmentKindLabel, commitmentStatusLabel, formatTime } from '../lifeText'

const props = defineProps({
  /** 角色 ID */
  companionId: { type: Number, required: true }
})

const items = ref([])
const loading = ref(true)
const saving = ref(false)
const cancelling = ref(0)
const draft = ref('')
const dueAt = ref(null)

onMounted(load)

async function load() {
  loading.value = true
  try {
    items.value = (await getCompanionCommitments(props.companionId)) || []
  } catch (_) {
    items.value = []
  } finally {
    loading.value = false
  }
}

async function submit() {
  const content = draft.value.trim()
  if (!content) return
  saving.value = true
  try {
    const row = await addCompanionCommitment(props.companionId, {
      kind: 'care',
      content,
      dueAtEpochMilli: dueAt.value ? Number(dueAt.value) : null
    })
    if (row?.id) items.value = [row, ...items.value]
    draft.value = ''
    dueAt.value = null
    ElMessage.success('记下了')
  } catch (e) {
    ElMessage.error('没记上：' + (e?.message || '请稍后重试'))
  } finally {
    saving.value = false
  }
}

async function cancel(item) {
  cancelling.value = item.id
  try {
    const row = await cancelCompanionCommitment(props.companionId, item.id)
    if (row?.id) items.value = items.value.map((it) => (it.id === row.id ? row : it))
  } catch (e) {
    ElMessage.error('取消失败：' + (e?.message || '请稍后重试'))
  } finally {
    cancelling.value = 0
  }
}
</script>

<style scoped>
.cmt { display: flex; flex-direction: column; gap: 12px; }
.cmt-ops { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.cmt-picker { width: 176px; }
.cmt-empty { color: var(--text-tertiary); font-size: 0.82rem; padding: 18px 0; text-align: center; }
.cmt-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 10px; }
.cmt-item { padding: 10px 12px; border: 1px solid var(--border-l1); border-radius: var(--radius-sm); background: var(--bg-layer-1); }
.cmt-item.is-done, .cmt-item.is-cancelled { opacity: 0.62; }
.cmt-head { display: flex; align-items: center; gap: 8px; }
.cmt-status { font-size: 0.72rem; color: var(--text-tertiary); }
.cmt-due { font-size: 0.72rem; color: var(--text-tertiary); }
.cmt-cancel { margin-left: auto; }
.cmt-text { margin: 6px 0 0; font-size: 0.84rem; line-height: 1.6; color: var(--text-regular); }
.cmt-postpone { font-size: 0.7rem; color: var(--text-tertiary); }
</style>
