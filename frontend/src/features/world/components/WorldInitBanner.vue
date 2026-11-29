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

  WorldInitBanner：世界未初始化完成时的横幅（features/world/components）。
  纯提取自 WorldDetailView：文案、进度文案、`v-if` 条件与按钮层级保持原样；
  进度派生（complete / initProgressText）随横幅一起搬，父级只传 initStatus。
-->
<template>
  <div v-if="initStatus && !initComplete" class="init-banner tech-card">
    <div class="ib-text">
      <div class="ib-title">
        这个世界还没初始化完成
        <el-tag size="small" type="warning" effect="plain">{{ initProgressText }}</el-tag>
      </div>
      <div class="ib-desc">
        {{ initStatus.message || '世界观、角色、地点、关系、世界时间等运行内容需要按顺序生成后，世界才能正常运转。' }}
      </div>
    </div>
    <div class="ib-ops">
      <el-button size="small" @click="emit('refresh')">刷新状态</el-button>
      <el-button size="small" type="primary" @click="emit('go-init')">
        <el-icon><HIcon name="VideoPlay" /></el-icon>&nbsp;去完成初始化
      </el-button>
    </div>
  </div>
</template>

<script setup>
/**
 * 世界初始化状态横幅。
 * <p>props：initStatus（世界初始化状态 VO；null = 没取到，按「已完成」处理，不打扰用户）。
 * emits：refresh（重读状态）、go-init（跳初始化页）。</p>
 * <p>父级保留 v-if 的等价语义：横幅只在「有状态且没完成」时出现。</p>
 */
import { computed } from 'vue'

const props = defineProps({
  /** 世界初始化状态 VO（null = 未取到） */
  initStatus: { type: Object, default: null }
})

const emit = defineEmits(['refresh', 'go-init'])

const initComplete = computed(() => {
  const s = props.initStatus
  if (!s) return true
  return !!s.complete
})

const initProgressText = computed(() => {
  const s = props.initStatus
  if (!s) return ''
  return `必需 ${s.requiredDoneCount}/${s.requiredTotalCount} · 全部 ${s.doneCount}/${s.totalCount}`
})
</script>

<style scoped>
.init-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 18px;
  margin-bottom: 12px;
  border-left: 3px solid var(--el-color-warning, #e6a23c);
}
.ib-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.ib-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 0.9rem;
  font-weight: 700;
  color: var(--text-primary);
}
.ib-desc {
  font-size: 0.78rem;
  color: var(--text-secondary);
  line-height: 1.6;
}
.ib-ops {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}
@media (max-width: 900px) {
  .init-banner {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
