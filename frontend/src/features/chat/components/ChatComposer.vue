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
  <!-- 输入区（DSH 输入框：圆角卡片、自动增高、Enter 发送） -->
  <div class="composer-wrap">
    <div class="composer-card">
      <div class="composer-scroll">
        <textarea
          ref="taRef"
          v-model="text"
          class="composer-input"
          rows="2"
          :placeholder="streaming ? '角色正在思考…' : '输入消息，Enter 发送，Shift+Enter 换行'"
          :disabled="streaming"
          @input="autoResize"
          @keydown.enter.exact.prevent="$emit('send')"
        ></textarea>
      </div>
      <div class="composer-row">
        <div class="composer-tools">
          <el-tooltip content="注入世界事件" placement="top" :show-after="500">
            <button class="tool-btn" type="button" title="注入世界事件" @click="$emit('inject-event')">
              <el-icon :size="15"><HIcon name="AlarmClock" /></el-icon>
            </button>
          </el-tooltip>
        </div>
        <div class="composer-trailing">
          <span class="hint">{{ streaming ? '角色正在输入…' : 'Enter 发送' }}</span>
          <el-tooltip :content="'发送'" placement="top" :show-after="500">
            <button
              class="send-btn"
              type="button"
              :title="'发送 (Enter)'"
              :disabled="!text.trim() || streaming"
              @click="$emit('send')"
            >
              <HIcon name="Send" :size="16" />
            </button>
          </el-tooltip>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 对话页输入区（R6-A4 施工图 §4.4.2，从 ChatView.vue 纯提取）。
 * <p>职责：输入框（v-model 透传父组件 input）、自动增高（DSH 输入框行为，最多撑到
 * --composer-text-max-height）、Enter 发送 / Shift+Enter 换行、发送按钮与停止态、
 * 世界事件注入入口。滚动到底由父组件监听 resized 后转交 ChatMessageStream。</p>
 */
import { computed, ref } from 'vue'

const props = defineProps({
  /** 输入内容（v-model 透传父组件 input） */
  modelValue: { type: String, default: '' },
  /** 生成中：禁用输入并切换提示文案 */
  streaming: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue', 'send', 'inject-event', 'resized'])

const taRef = ref(null)

/** 输入双向绑定代理（保持 v-model 语义，状态仍由父组件/useChatStream 持有） */
const text = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

/** 输入框自动增高（DSH 输入框行为：最多撑到 --composer-text-max-height） */
function autoResize() {
  const el = taRef.value
  if (!el) return
  el.style.height = 'auto'
  const max = 336 // --composer-text-max-height
  el.style.height = Math.min(el.scrollHeight, max) + 'px'
  emit('resized')
}
</script>

<style scoped>
/* --- 输入区（DSH 输入框：居中卡片） --- */
.composer-wrap {
  flex-shrink: 0; padding: 10px var(--composer-side-clearance) 14px;
  display: flex; justify-content: center; position: relative; z-index: 2;
  background: linear-gradient(180deg, transparent 0px, var(--bg-layer-1) 36px);
}
.composer-card {
  width: 100%; max-width: var(--composer-max-width);
  background: var(--bg-layer-1); border: 1px solid var(--border-l2);
  border-radius: 22px; padding: 12px 14px 8px;
  box-shadow: var(--shadow-lv2);
  display: flex; flex-direction: column; gap: 6px;
  transition: border-color .15s var(--dsw-ease), box-shadow .15s var(--dsw-ease);
}
.composer-card:focus-within { border-color: var(--accent-border); box-shadow: var(--shadow-lv3); }
.composer-scroll { max-height: var(--composer-text-max-height); overflow-y: auto; }
.composer-input {
  /* V2.0 a11y：不写裸 outline:none（键盘聚焦由 global.css 的 textarea:focus-visible 提供） */
  width: 100%; border: none; resize: none;
  background: transparent; color: var(--text-primary);
  font-size: 16px; line-height: 24px; font-family: inherit;
  padding: 2px 2px 4px;
}
.composer-input::placeholder { color: var(--text-placeholder); }
.composer-input:disabled { cursor: not-allowed; opacity: .6; }
.composer-row { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.composer-tools { display: flex; align-items: center; gap: 4px; }
.tool-btn {
  width: 30px; height: 30px; display: inline-flex; align-items: center; justify-content: center;
  color: var(--text-tertiary); background: transparent; border: none; border-radius: 999px;
  cursor: pointer; transition: all .15s var(--dsw-ease);
}
.tool-btn:hover { background: var(--bg-hover); color: var(--text-secondary); }
.composer-trailing { display: flex; align-items: center; gap: 8px; }
.hint { font-size: 12px; color: var(--text-tertiary); }
.send-btn {
  width: 34px; height: 34px; display: inline-flex; align-items: center; justify-content: center;
  background: var(--accent); color: var(--accent-contrast); border: none; border-radius: 999px;
  cursor: pointer; transition: all .15s var(--dsw-ease); box-shadow: var(--shadow-lv1);
}
.send-btn:hover:not(:disabled) { background: var(--accent-strong); transform: translateY(-1px); }
.send-btn:disabled { background: var(--bg-layer-3); color: var(--text-placeholder); cursor: not-allowed; }
</style>
