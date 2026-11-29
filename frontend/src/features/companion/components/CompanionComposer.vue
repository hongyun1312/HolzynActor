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
    输入区：Enter 发送、Shift+Enter 换行（聊天软件的肌肉记忆）。
    她正在说话时允许继续输入——第二条会排队，等她这一轮说完再发出去。
  -->
  <div class="ccomposer">
    <el-input
      v-model="text"
      type="textarea"
      :rows="1"
      :autosize="{ minRows: 1, maxRows: 5 }"
      resize="none"
      maxlength="2000"
      placeholder="说点什么…（Enter 发送，Shift+Enter 换行）"
      @keydown.enter.exact.prevent="submit"
    />
    <el-button
      type="primary"
      :loading="busy"
      :disabled="!canSend"
      @click="submit"
    >
      发送
    </el-button>
  </div>
</template>

<script setup>
/**
 * 陪伴输入区。
 *
 * <p>它只负责"把一句话交出去"，不碰网络：发送失败/排队/打断都属于会话状态，
 * 放在输入框里会让"这句话到底发出去了没有"变成两处判断。</p>
 */
import { computed, ref } from 'vue'

const props = defineProps({
  /** 是否有一轮正在进行（按钮显示加载态） */
  busy: { type: Boolean, default: false },
  /** 是否禁用（例如角色已删除） */
  disabled: { type: Boolean, default: false }
})

const emit = defineEmits(['send'])

const text = ref('')

const canSend = computed(() => !props.disabled && text.value.trim().length > 0)

/**
 * 提交：清空输入框并把内容交给上层（上层决定是立刻发还是排队）。
 */
function submit() {
  const content = text.value.trim()
  if (!content) return
  text.value = ''
  emit('send', content)
}
</script>

<style scoped>
.ccomposer {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  padding: 12px clamp(12px, 3vw, 28px);
  border-top: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
}
.ccomposer :deep(.el-textarea__inner) {
  border-radius: var(--radius-md);
  background: var(--bg-layer-2);
}
</style>
