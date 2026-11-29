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
  <div class="dlg-flow" ref="flowRef">
    <div v-if="messages.length === 0" class="dlg-flow-empty">
      <p v-if="session.type === 'group'">开始群聊吧。在场角色会接话：有人开口，也有人只是听着。</p>
      <p v-else>开始与 {{ session.characterName || '角色' }} 对话吧。世界停在此刻。</p>
      <el-button size="small" type="primary" plain :loading="greetingLoading" @click="$emit('request-greeting')">
        {{ session.type === 'group' ? '生成群聊开场' : '生成开场白' }}
      </el-button>
    </div>
    <template v-for="m in messages" :key="m._key || m.id">
      <DialogueMessageBubble :msg="m" @swipe="onSwipe" @rewrite="onRewrite" @delete="onDelete" @edit="onEdit" />
    </template>
    <!-- 生成中状态 -->
    <div v-if="streaming" class="dlg-turn-status" role="status" aria-live="polite">
      <span class="dlg-ts-shimmer">{{ streamMode === 'group' ? '角色们正在接话…' : '角色思考中…' }}</span>
      <span v-if="elapsedSec >= 15" class="dlg-ts-clock">{{ fmtElapsed() }}</span>
    </div>
  </div>
</template>

<script setup>
/**
 * 对谈消息流（R6-A4 从 DialogueView 原样抽出）。
 * <p>职责：滚动容器 + 空态（开场白 CTA）+ 消息气泡循环 + 「生成中」状态条。</p>
 * <p><b>滚动归属</b>：滚动容器 ref（原 DialogueView.flowRef）现在只存在于本组件，
 * 父组件通过 {@code defineExpose({ scrollToBottom })} 触发「滚到底」；父组件仍在
 * nextTick 之后调用，保持拆分前「DOM 更新完成后再读 scrollHeight」的时机。</p>
 * <p>纯展示 + 事件转发：消息数据与后端调用仍由父组件持有。</p>
 */
import { ref } from 'vue'
import DialogueMessageBubble from '@/features/dialogue/components/DialogueMessageBubble.vue'

const props = defineProps({
  /** 当前会话（仅用于空态文案与群聊判断） */
  session: { type: Object, required: true },
  /** 已归一化的消息列表（含 _key/swipes/kind） */
  messages: { type: Array, default: () => [] },
  /** 正在流式生成 */
  streaming: { type: Boolean, default: false },
  /** 流式模式：single 单聊 / group 群聊（仅影响等待文案） */
  streamMode: { type: String, default: 'single' },
  /** 已生成秒数（≥15s 才显示计时） */
  elapsedSec: { type: Number, default: 0 },
  /** 开场白生成中 */
  greetingLoading: { type: Boolean, default: false }
})
const emit = defineEmits(['swipe', 'rewrite', 'delete', 'edit', 'request-greeting'])

/** 滚动容器（拆分前为 DialogueView.flowRef） */
const flowRef = ref(null)

/** 气泡事件转发（保持父组件原有处理函数与载荷不变） */
function onSwipe(msg) {
  emit('swipe', msg)
}
function onRewrite(msg) {
  emit('rewrite', msg)
}
function onDelete(msg) {
  emit('delete', msg)
}
function onEdit(msg, content) {
  emit('edit', msg, content)
}

/** 等待时长文案（原 DialogueView.fmtElapsed 原样搬入） */
function fmtElapsed() {
  const s = props.elapsedSec
  const m = Math.floor(s / 60)
  return m > 0 ? `${m} 分 ${s % 60} 秒` : `${s} 秒`
}

/** 滚动到底（DOM 操作只在持有 ref 的组件内；由父组件在 nextTick 后调用）。 */
function scrollToBottom() {
  const el = flowRef.value
  if (el) el.scrollTop = el.scrollHeight
}

defineExpose({ scrollToBottom })
</script>

<style scoped>
/* ===== 消息流 ===== */
.dlg-flow {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.dlg-flow-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: var(--text-secondary);
  font-size: 0.84rem;
  text-align: center;
}
.dlg-turn-status {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-tertiary);
  font-size: 0.76rem;
  padding: 2px 4px;
}
.dlg-ts-shimmer {
  color: var(--text-secondary);
  animation: dlg-pulse 1.6s ease-in-out infinite;
}
@keyframes dlg-pulse {
  50% {
    opacity: 0.4;
  }
}
.dlg-ts-clock {
  color: var(--text-tertiary);
}
</style>
