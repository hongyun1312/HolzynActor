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
  <div class="dlg-composer" data-tour="dlg-composer">
    <div class="dlg-composer-card">
      <div class="dlg-composer-scroll">
        <textarea
          ref="taRef"
          v-model="text"
          class="dlg-composer-input"
          rows="1"
          :placeholder="streaming ? '角色正在思考…' : '输入消息…'"
          :disabled="streaming"
          @input="autoResize"
          @keydown.enter.exact.prevent="$emit('send')"
        ></textarea>
      </div>
      <div class="dlg-composer-row">
        <span class="dlg-hint">
          <template v-if="streaming">角色正在输入…</template>
          <template v-else-if="text.trim()">{{ text.trim().length }} 字 · Enter 发送 · Shift+Enter 换行</template>
          <template v-else>Enter 发送 · Shift+Enter 换行</template>
        </span>
        <button
          v-if="streaming"
          type="button"
          class="dlg-stop-btn"
          title="停止生成（不保留半截回复）"
          @click="$emit('stop')"
        >停止</button>
        <button
          v-else
          type="button"
          class="dlg-send-btn"
          title="发送 (Enter)"
          :disabled="!text.trim()"
          @click="$emit('send')"
        >
          <HIcon name="Send" :size="15" />
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 对谈输入区（R6-A4 从 DialogueView 原样抽出）。
 * <p>职责：多行输入框 + 自适应高度 + Enter 发送/Shift+Enter 换行 + 发送/停止按钮 + 字数提示。</p>
 * <p>输入文本仍由父组件持有（{@code v-model}）：拆分前 {@code input}/{@code taRef} 是同一份状态，
 * 这里只做「值转发 + 输入框自身高度计算」，不改变 {@code send()} 清空输入框的时序。</p>
 */
import { computed, ref } from 'vue'

const props = defineProps({
  /** 输入文本（父组件 input ref，v-model 接线） */
  modelValue: { type: String, default: '' },
  /** 正在流式生成：禁用输入并显示「停止」 */
  streaming: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue', 'send', 'stop'])

/** 输入框（拆分前为 DialogueView.taRef） */
const taRef = ref(null)

/** 输入文本：读写都转给父组件，避免出现第二份输入状态 */
const text = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})

/**
 * 自适应高度（原 DialogueView.autoResize 原样搬入）。
 * <p>父组件在发送清空输入框后经 {@code defineExpose} 调用，保持与拆分前同步调用的先后关系。</p>
 */
function autoResize() {
  const ta = taRef.value
  if (!ta) return
  ta.style.height = 'auto'
  ta.style.height = Math.min(ta.scrollHeight, 160) + 'px'
}

defineExpose({ autoResize })
</script>

<style scoped>
/* ===== 输入区 ===== */
.dlg-composer { padding: 10px 14px 12px; border-top: 1px solid var(--border-l1); }
.dlg-composer-card {
  background: var(--bg-layer-2); border: 1px solid var(--border-l2);
  border-radius: 14px; padding: 6px 10px 4px;
  transition: border-color .16s var(--dsw-ease), box-shadow .16s var(--dsw-ease);
}
.dlg-composer-card:focus-within { border-color: var(--accent-border); box-shadow: 0 0 0 3px var(--accent-softer); }
.dlg-composer-scroll { max-height: 160px; overflow-y: auto; }
.dlg-composer-input {
  /* V2.0 a11y：不再写裸 outline:none（键盘聚焦时由 global.css 的
     textarea:focus-visible 提供内缩实心焦点环，且特异性高于本规则） */
  width: 100%; border: none; resize: none;
  background: transparent; color: var(--text-primary);
  font-size: 0.88rem; line-height: 1.6; font-family: inherit;
  min-height: 24px; padding: 2px 0;
}
.dlg-composer-input::placeholder { color: var(--text-placeholder); }
.dlg-composer-row { display: flex; align-items: center; justify-content: flex-end; gap: 10px; margin-top: 2px; }
.dlg-hint { color: var(--text-tertiary); font-size: 0.72rem; }
.dlg-send-btn, .dlg-stop-btn {
  border: none; cursor: pointer; border-radius: 9px;
  display: inline-flex; align-items: center; justify-content: center;
  height: 30px; padding: 0 14px; font-size: 0.78rem;
  transition: background-color .16s var(--dsw-ease), opacity .16s var(--dsw-ease);
}
.dlg-send-btn { background: var(--state-primary); color: var(--accent-contrast, #fff); width: 34px; padding: 0; }
.dlg-send-btn:hover:not(:disabled) { background: var(--accent-strong); }
.dlg-send-btn:disabled { opacity: .4; cursor: not-allowed; }
.dlg-stop-btn { background: var(--state-danger-bg); color: var(--state-error); border: 1px solid color-mix(in srgb, var(--state-error) 40%, transparent); }
.dlg-stop-btn:hover { background: color-mix(in srgb, var(--state-error) 20%, transparent); }
</style>
