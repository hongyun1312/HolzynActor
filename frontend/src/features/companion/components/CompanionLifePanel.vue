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
    她的生活抽屉：此刻 / 心情 / 日记 / 惦记 / 独处。
    对话是"我们之间发生的事"，这个抽屉是"她自己的那部分"——两侧不重复。
  -->
  <el-drawer
    :model-value="visible"
    size="520px"
    :with-header="false"
    class="life-drawer"
    @update:model-value="(v) => emit('update:visible', v)"
  >
    <div class="life">
      <header class="life-head">
        <span class="life-title">{{ name }}的生活</span>
        <button class="life-close" title="关闭" @click="emit('update:visible', false)">
          <el-icon :size="14"><HIcon name="Close" /></el-icon>
        </button>
      </header>

      <div class="life-ops">
        <el-button size="small" :loading="nudging" @click="nudge">看看她现在会不会找你</el-button>
        <span class="life-tip">{{ nudgeText }}</span>
      </div>

      <el-tabs v-model="tab" class="life-tabs">
        <el-tab-pane label="此刻" name="now" lazy>
          <CompanionTimelineList :companion-id="companionId" />
        </el-tab-pane>
        <el-tab-pane label="心情" name="mood" lazy>
          <CompanionMoodChart :companion-id="companionId" :days="7" />
        </el-tab-pane>
        <el-tab-pane label="养成" name="bond" lazy>
          <CompanionBondPanel :companion-id="companionId" :days="7" />
        </el-tab-pane>
        <el-tab-pane label="日记" name="diary" lazy>
          <CompanionDiaryList :companion-id="companionId" />
        </el-tab-pane>
        <el-tab-pane label="惦记" name="commitment" lazy>
          <CompanionCommitmentList :companion-id="companionId" />
        </el-tab-pane>
        <el-tab-pane label="独处" name="notes" lazy>
          <CompanionNoteList :companion-id="companionId" />
        </el-tab-pane>
      </el-tabs>
    </div>
  </el-drawer>
</template>

<script setup>
/**
 * 陪伴生活抽屉。
 *
 * <p>为什么是抽屉而不是第六个页面：这些内容只在"我正在和她说话"这个语境里有意义，
 * 离开对话去看一张孤立的心情曲线，用户看不出它和哪句话有关。</p>
 *
 * <p>为什么六个标签都加 {@code lazy}：抽屉打开时一次只可能看一个切面，
 * 预渲染五个会把五个请求同时打出去（其中三个是空列表），首屏反而更慢。</p>
 *
 * <p>为什么"看她现在会不会找你"要给一句解释：主动是概率行为，
 * 按了没反应不代表坏了，不解释就成了"按钮无效"。</p>
 */
import { ref, watch } from 'vue'
import { triggerCompanionProactive } from '@/shared/api/companion'
import CompanionTimelineList from './CompanionTimelineList.vue'
import CompanionMoodChart from './CompanionMoodChart.vue'
import CompanionBondPanel from './CompanionBondPanel.vue'
import CompanionDiaryList from './CompanionDiaryList.vue'
import CompanionCommitmentList from './CompanionCommitmentList.vue'
import CompanionNoteList from './CompanionNoteList.vue'

const props = defineProps({
  /** 是否显示 */
  visible: { type: Boolean, default: false },
  /** 角色 ID */
  companionId: { type: Number, required: true },
  /** 角色名（标题用） */
  name: { type: String, default: '她' }
})

const emit = defineEmits(['update:visible', 'spoke'])

const tab = ref('now')
const nudging = ref(false)
const nudgeText = ref('')

watch(
  () => props.visible,
  (open) => {
    if (!open) nudgeText.value = ''
  }
)

async function nudge() {
  nudging.value = true
  nudgeText.value = ''
  try {
    const outcome = await triggerCompanionProactive(props.companionId)
    if (outcome?.spoken) {
      nudgeText.value = '她说话了'
      emit('spoke')
    } else if (outcome?.fired) {
      nudgeText.value = outcome.note || '她想说，这次忍住了'
    } else {
      nudgeText.value = '现在不是时候（在睡、刚说过、或者今天说够了）'
    }
  } catch (e) {
    nudgeText.value = '没问成：' + (e?.message || '请稍后重试')
  } finally {
    nudging.value = false
  }
}
</script>

<style scoped>
.life {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.life-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.life-title {
  font-size: 0.95rem;
  font-weight: 600;
  color: var(--text-primary);
}
.life-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-tertiary);
  cursor: pointer;
}
.life-close:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.life-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.life-tip {
  font-size: 0.74rem;
  color: var(--text-tertiary);
}
.life-tabs :deep(.el-tabs__header) {
  margin-bottom: 10px;
}
</style>
