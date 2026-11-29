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
    陪伴会话（/companion/:id）：单栏 IM 形态。
    没有项目侧栏、没有域导航——这里只有她、她的状态和输入框。
    她自己那部分（此刻 / 心情 / 日记 / 惦记 / 独处）收在右上角的抽屉里，不占对话宽度。
  -->
  <div class="cchat">
    <header class="cchat-head">
      <button class="cchat-back" title="返回陪伴空间" @click="back">
        <el-icon :size="16"><HIcon name="ArrowLeft" /></el-icon>
      </button>
      <span class="cchat-avatar">{{ initialOf(name) }}</span>
      <div class="cchat-id">
        <span class="cchat-name">{{ name }}</span>
        <span class="cchat-phase">{{ phaseText }}<template v-if="moodText"> · {{ moodText }}</template></span>
      </div>
      <div class="cchat-actions">
        <el-button text @click="lifeVisible = true">她的生活</el-button>
        <el-button text @click="settingsVisible = true">设定</el-button>
        <el-button text :disabled="sending" @click="chat.changeThread()">换会话</el-button>
        <el-button text :disabled="sending" @click="chat.regenerate()">重说</el-button>
      </div>
    </header>

    <div v-if="chat.loading.value" class="cchat-hint">正在把她叫醒…</div>
    <div v-else-if="chat.error.value" class="cchat-hint">
      {{ chat.error.value }}
      <el-button text type="primary" @click="chat.load()">重试</el-button>
    </div>
    <CompanionMessageList
      v-else
      :messages="chat.messages.value"
      :typing="chat.typing.value"
      :empty-text="`和${name}说第一句话吧`"
    />

    <CompanionComposer
      :busy="chat.sending.value"
      :disabled="Boolean(chat.error.value) || chat.loading.value"
      @send="chat.send"
    />

    <CompanionLifePanel
      v-model:visible="lifeVisible"
      :companion-id="companionId"
      :name="name"
      @spoke="chat.load()"
    />

    <CompanionFormDialog v-model="settingsVisible" :companion="companionView" @saved="onSettingsSaved" />
  </div>
</template>

<script setup>
/**
 * 陪伴会话页。
 *
 * <p>为什么返回按钮指向 `/companion` 而不是浏览器后退：从世界模式切过来的人，后退会回到
 * 那个世界的页面；他真正想去的"她住的地方"是陪伴空间。</p>
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useCompanionChat } from '../useCompanionChat'
import CompanionMessageList from '../components/CompanionMessageList.vue'
import CompanionComposer from '../components/CompanionComposer.vue'
import CompanionLifePanel from '../components/CompanionLifePanel.vue'
import CompanionFormDialog from '../components/CompanionFormDialog.vue'

const route = useRoute()
const router = useRouter()

const companionId = Number(route.params.id)
const chat = useCompanionChat(companionId)
const lifeVisible = ref(false)
const settingsVisible = ref(false)

const name = computed(() => chat.detail.value?.companion?.name || '她')

/** 设定表单要编辑的角色主档（含人设 JSON 与补充设定）。 */
const companionView = computed(() => chat.detail.value?.companion || null)

/** 相位 → 中文。 */
const PHASE_TEXT = {
  asleep: '在睡觉',
  waking: '刚醒',
  awake: '醒着',
  sleepy: '快睡了'
}

const phaseText = computed(() => {
  const phase = chat.status.value?.phase
  // 契约里的相位是枚举名（ASLEEP / AWAKE…），PHASE_TEXT 的键是落库用小写 token；
  // 不归一化就永远命中不了，状态条会恒显示「醒着」——她在睡觉这件事反而看不见。
  const raw = typeof phase === 'string' ? phase : phase?.token
  const token = raw ? String(raw).toLowerCase() : ''
  const base = PHASE_TEXT[token] || '醒着'
  return chat.status.value?.woken ? `${base}（被吵醒）` : base
})

const moodText = computed(() => {
  const status = chat.status.value
  if (!status) return ''
  const dims = (status.dims || []).slice(0, 1).map(d => d.label).join('')
  return `${status.moodEmoji || ''}${status.moodLabel || ''}${dims ? `·${dims}` : ''}`
})

onMounted(() => chat.load())
onBeforeUnmount(() => chat.dispose())

function initialOf(value) {
  return (value || '她').trim().slice(0, 1)
}

function back() {
  router.push('/companion')
}

/**
 * 设定保存后重载详情：名字、称呼、人设都参与渲染，界面上的状态条与标题要跟着变。
 */
async function onSettingsSaved() {
  ElMessage.success('已保存，下一句起生效')
  await chat.load()
}
</script>

<style scoped>
.cchat {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: var(--bg-base);
  color: var(--text-primary);
  box-sizing: border-box;
}
.cchat-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px clamp(12px, 3vw, 28px);
  border-bottom: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
}
.cchat-back {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  background: var(--bg-layer-2);
  color: var(--text-regular);
  cursor: pointer;
}
.cchat-back:hover {
  border-color: var(--brand-primary);
  color: var(--text-primary);
}
.cchat-avatar {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: var(--brand-gradient-soft);
  color: var(--brand-primary);
  font-size: 15px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.cchat-id {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}
.cchat-name {
  font-size: 15px;
  font-weight: 600;
}
.cchat-phase {
  font-size: 12px;
  color: var(--text-secondary);
}
.cchat-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}
.cchat-hint {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: var(--text-secondary);
  font-size: 13px;
}
</style>
