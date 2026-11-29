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
    消息流：她说的话一行一条（连发就是几个气泡），用户说的话靠右。
    「正在输入」是三个跳动的点，不是一句"正在输入…"文案——前者是聊天软件的语感，后者像状态栏。
  -->
  <div ref="scroller" class="cml">
    <div
      v-for="(message, index) in messages"
      :key="message.messageId || `live-${index}`"
      class="cml-row"
      :class="message.role === 'user' ? 'is-me' : 'is-her'"
    >
      <template v-if="message.role === 'user'">
        <div class="cml-bubble is-me">{{ message.content }}</div>
      </template>
      <template v-else>
        <div class="cml-bubbles">
          <div v-for="(segment, i) in segmentsOf(message)" :key="i" class="cml-bubble" :title="timeOf(segment)">
            {{ segment.text }}
          </div>
        </div>
      </template>
    </div>

    <div v-if="typing" class="cml-row is-her">
      <div class="cml-bubble cml-typing" :title="typingTitle">
        <span></span><span></span><span></span>
      </div>
    </div>

    <p v-if="!messages.length && !typing" class="cml-empty">{{ emptyText }}</p>
  </div>
</template>

<script setup>
/**
 * 陪伴消息流。
 *
 * <p>为什么「一行一条」在渲染层还要保留：数据库里一条消息存的是完整正文，分段只是发送方式；
 * 若渲染时把分段合并成一段，刷新一次页面，"她刚才连发三条"的观感就永远丢了。</p>
 */
import { computed, nextTick, ref, watch } from 'vue'

const props = defineProps({
  /** 消息列表（{messageId, role, content, segments}） */
  messages: { type: Array, default: () => [] },
  /** 她是否正在输入 */
  typing: { type: Boolean, default: false },
  /** 空会话时的提示 */
  emptyText: { type: String, default: '说第一句话吧' }
})

const scroller = ref(null)

/** 打字提示的悬浮文案（把"预计多久"告诉鼠标停留的人，界面本身不显示数字）。 */
const typingTitle = '她正在打字'

/** 一条消息要渲染的气泡：有分段用分段，没有就整段算一条。 */
function segmentsOf(message) {
  if (message.segments && message.segments.length) return message.segments
  return [{ text: message.content || '', atEpochMilli: message.atEpochMilli }]
}

function timeOf(segment) {
  if (!segment?.atEpochMilli) return ''
  const date = new Date(segment.atEpochMilli)
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}

/** 新消息/开始输入时滚到底（只滚容器，不动整页）。 */
watch(() => [props.messages.length, props.typing], async () => {
  await nextTick()
  const el = scroller.value
  if (el) el.scrollTop = el.scrollHeight
})

const hasMessages = computed(() => props.messages.length > 0)
defineExpose({ hasMessages })
</script>

<style scoped>
.cml {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px clamp(12px, 3vw, 28px);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.cml-row {
  display: flex;
  width: 100%;
}
.cml-row.is-me {
  justify-content: flex-end;
}
.cml-row.is-her {
  justify-content: flex-start;
}
.cml-bubbles {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  max-width: min(72%, 560px);
}
.cml-bubble {
  padding: 8px 12px;
  border-radius: 12px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  color: var(--text-primary);
  font-size: 14px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
}
.cml-bubble.is-me {
  max-width: min(72%, 560px);
  background: var(--brand-primary);
  border-color: transparent;
  color: var(--text-inverse);
}
.cml-typing {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 10px 12px;
}
.cml-typing span {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--text-tertiary);
  animation: cml-blink 1.2s infinite ease-in-out;
}
.cml-typing span:nth-child(2) {
  animation-delay: 0.2s;
}
.cml-typing span:nth-child(3) {
  animation-delay: 0.4s;
}
@keyframes cml-blink {
  0%, 80%, 100% { opacity: 0.25; transform: translateY(0); }
  40% { opacity: 1; transform: translateY(-2px); }
}
.cml-empty {
  margin: auto;
  color: var(--text-tertiary);
  font-size: 13px;
}
@media (prefers-reduced-motion: reduce) {
  .cml-typing span {
    animation: none;
  }
}
</style>
