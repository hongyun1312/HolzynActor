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
  <!-- 群聊专属：指定发言人（空 = AI 调度）+ 每轮回复上限 -->
  <div v-if="isGroup(conversation)" class="replies-ctl">
    <el-select :model-value="modelValue" size="small" clearable placeholder="AI 调度" style="width: 130px" :title="'指定本轮发言人（空 = AI 按发言欲望调度；普通居民由 AI 调度）'" @update:model-value="$emit('update:modelValue', $event)">
      <!--
        修( )：v-if 与 v-for 同元素时 v-if 优先求值、r 未定义 → 渲染崩溃（点击群聊会话无响应）；
        template 包裹后 v-for 作用域正常，crowd 普通居民不参与指定发言人
      -->
      <template v-for="r in roleList" :key="r.id">
        <!-- memberType 兼容 crowd/common 两种契约值（历史 crowd / 新 common 都排除在指定发言人外） -->
        <el-option v-if="r.memberType !== 'crowd' && r.memberType !== 'common'" :label="r.name" :value="r.id" />
      </template>
    </el-select>
    <span class="replies-label">每轮上限</span>
    <el-input-number v-model="groupReplies" :min="1" :max="20" size="small" :controls="false" style="width: 58px" :title="'群聊每轮回复上限（AI 最多回复角色数）'" @change="saveGroupReplies" />
  </div>
  <!-- 世界事件注入按钮（聊天专属功能，保留；世界时钟/速率已移至世界演化） -->
  <el-button v-if="conversation" size="small" type="warning" text @click="$emit('inject-event')">
    <el-icon><HIcon name="AlarmClock" /></el-icon>&nbsp;世界事件
  </el-button>
</template>

<script setup>
/**
 * 对话页顶栏群控区（R6-A4 施工图 §4.4.2，从 ChatView.vue 纯提取）。
 * <p>职责：群聊「指定发言人」（空 = AI 调度）与「每轮回复上限」的展示/持久化，以及世界事件注入入口
 * （点击 emit('inject-event')，弹窗由 ChatHeaderBar 持有，与输入区工具按钮共用同一弹窗）。</p>
 * <p>v-model 语义：:model-value + emit('update:modelValue') 透传指定发言人，与父组件 forceSpeaker 双向绑定一致。</p>
 */
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchGroupChatConfig, saveGroupChatConfig } from '@/shared/api'
import { isGroup } from '../composables/useChatStream'

defineProps({
  /** 指定本轮发言人（空 = AI 调度），v-model 透传 */
  modelValue: { type: [Number, String, null], default: null },
  /** 当前会话（仅群聊展示群控；有会话才展示世界事件按钮） */
  conversation: { type: Object, default: null },
  /** 群聊成员角色列表（含 memberType，用于过滤普通居民） */
  roleList: { type: Array, default: () => [] }
})
defineEmits(['update:modelValue', 'inject-event'])

// 群聊每轮回复上限（默认 12，前端可改）
const groupReplies = ref(12)

/** 加载群聊每轮回复上限配置 */
async function loadGroupConfig() {
  try {
    const res = await fetchGroupChatConfig()
    groupReplies.value = res.maxReplies || 12
  } catch (_) { /* 默认 12 */ }
}

/** 保存群聊每轮回复上限（前端可改，持久化） */
async function saveGroupReplies(val) {
  try {
    const res = await saveGroupChatConfig({ maxReplies: val })
    groupReplies.value = res.maxReplies
    ElMessage.success(`每轮回复上限已设为 ${res.maxReplies}`)
  } catch (e) { ElMessage.error(e.message || '保存失败') }
}

onMounted(() => { loadGroupConfig() })
</script>

<style scoped>
.replies-ctl { display: inline-flex; align-items: center; gap: 4px; margin-right: 8px; }
.replies-label { font-size: 0.78rem; color: var(--text-secondary); }
</style>
