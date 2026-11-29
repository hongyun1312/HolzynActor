<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  You may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0

  WorldgenPreviewDialog：worldgen 生成产物只读预览弹窗（features/world/components）。
  请求由父级 useWorldDetail.openWorldgenPreview 发起，本组件只接收 preview/loading 并交给
  共享渲染体 WorldgenPreviewBody——与创意发散面板内联预览共用同一套排版。
-->
<template>
  <el-dialog
    :model-value="modelValue"
    title="worldgen 生成预览（只读）"
    width="920px"
    top="6vh"
    @update:model-value="onUpdate"
  >
    <div class="wg-body">
      <WorldgenPreviewBody :preview="preview" :loading="loading" />
    </div>
    <template #footer>
      <el-button @click="onUpdate(false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * worldgen 生成预览弹窗（只读）。
 * <p>props：modelValue（可见性，v-model）、loading（预览加载中）、preview（WorldGenPreviewVO，null = 不可用）。
 * emits：update:modelValue（关闭/遮罩关闭都回到父级）。</p>
 */
import WorldgenPreviewBody from '@/shared/components/WorldgenPreviewBody.vue'

defineProps({
  /** 弹窗可见性（v-model） */
  modelValue: { type: Boolean, default: false },
  /** 预览加载中（v-loading） */
  loading: { type: Boolean, default: false },
  /** 预览 VO（null = 尚未加载或不可用） */
  preview: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue'])

function onUpdate(v) {
  emit('update:modelValue', v)
}
</script>

<style scoped>
.wg-body {
  min-height: 160px;
  max-height: 68vh;
  overflow-y: auto;
  padding-right: 4px;
}
</style>
