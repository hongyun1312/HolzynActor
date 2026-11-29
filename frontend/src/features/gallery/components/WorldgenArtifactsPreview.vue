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
-->
<template>
  <div class="preview-block">
    <div class="preview-head">
      <div class="preview-title">
        6 维产物预览<span class="preview-tip"
          >（按下方内容确认：分节写入世界观、地点按名合并入地点表，均保留历史版本）</span
        >
      </div>
      <div class="preview-ops">
        <el-button size="small" :loading="loading" @click="emit('refresh')">
          <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;刷新预览
        </el-button>
        <template v-if="!embedded">
          <el-button size="small" type="primary" :loading="confirming" :disabled="!preview" @click="emit('confirm')">
            <el-icon><HIcon name="Check" /></el-icon>&nbsp;确认落库
          </el-button>
        </template>
        <el-button v-else size="small" type="primary" :disabled="!preview" @click="emit('adopt')">
          <el-icon><HIcon name="Back" /></el-icon>&nbsp;用这份世界观继续（下一步可改）
        </el-button>
      </div>
    </div>

    <WorldgenPreviewBody :preview="preview" :loading="loading" />

    <!-- 正文较长，滚到底部不必再翻回顶部才能确认 -->
    <div v-if="preview" class="preview-foot">
      <span class="preview-foot-hint">确认前请通读上方分节，落库后可到世界详情页继续修改。</span>
      <div class="preview-ops">
        <el-button size="small" :loading="loading" @click="emit('refresh')">刷新预览</el-button>
        <el-button v-if="!embedded" size="small" type="primary" :loading="confirming" @click="emit('confirm')">
          确认落库
        </el-button>
        <el-button v-else size="small" type="primary" @click="emit('adopt')">用这份世界观继续</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * worldgen 6 维产物预览（面板内联形态）。
 *
 * <p>职责：提供预览区的操作外壳——标题与口径说明、「刷新预览」「确认落库 / 用这份世界观继续」
 * 两组动作，正文交给 {@link WorldgenPreviewBody} 渲染；组件内不发请求、不改任务状态，
 * 动作一律以事件交给父级。</p>
 */
import WorldgenPreviewBody from '@/shared/components/WorldgenPreviewBody.vue'

defineProps({
  /** 6 维产物预览 VO（WorldGenPreviewVO：dimensions / sections / locations） */
  preview: { type: Object, default: null },
  /** 预览加载中（「刷新预览」按钮加载态） */
  loading: { type: Boolean, default: false },
  /** 确认落库进行中（「确认落库」按钮加载态） */
  confirming: { type: Boolean, default: false },
  /** 嵌入向导：隐藏「确认落库」，改渲染「用这份世界观继续」 */
  embedded: { type: Boolean, default: false }
})

const emit = defineEmits(['refresh', 'confirm', 'adopt'])
</script>

<style scoped>
.preview-block {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.preview-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.preview-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: 0.95rem;
}
.preview-tip {
  font-size: 0.72rem;
  color: var(--text-tertiary);
  font-weight: 400;
  margin-left: 8px;
}
.preview-ops {
  display: flex;
  gap: 8px;
  flex: none;
}
.preview-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--border-l1);
}
.preview-foot-hint {
  font-size: 0.75rem;
  color: var(--text-tertiary);
}
</style>
