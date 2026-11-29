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
  <header class="chat-header">
    <!-- 顶部：对话标题（单行省略、悬浮显示完整标题；操作区仅保留聊天专属功能） -->
    <div class="header-top">
      <span class="chat-title" :title="currentConv?.title || '对话'">{{ currentConv?.title || '对话' }}</span>
      <div class="header-ops">
        <!-- 群聊专属：指定发言人（空 = AI 调度）+ 每轮回复上限；世界事件注入入口 -->
        <ChatGroupControls
          :model-value="forceSpeaker"
          :conversation="currentConv"
          :role-list="roleList"
          @update:model-value="$emit('update:forceSpeaker', $event)"
          @inject-event="openEventDialog"
        />
      </div>
    </div>
    <!-- 下方：对话详细信息（所在地 + 世界时间，可编辑；：世界时间实时随时钟刷新，快照仅作历史） -->
    <div v-if="currentConv" class="header-scene">
      <span class="scene-item" title="对话所在地（留空=通过手机等远程通讯软件对话）">📍 {{ currentConv.location || '远程通讯' }}</span>
      <!-- NPC 内群围观状态（实时订阅，断线自动重连；发消息即插话参与） -->
      <span v-if="isNpcGroup(currentConv)" class="scene-item npc-group-status">
        <el-tag size="small" type="primary" effect="plain">NPC 内群</el-tag>
        <span v-if="liveWatching" class="live-dot" :class="{ on: liveConnected }"></span>
        <span v-if="liveWatching" class="live-text">{{ liveConnected ? '围观中' : '围观重连中…' }}</span>
        <el-tag v-if="isArchived(currentConv)" size="small" type="info" effect="plain">已归档（收尾关闭）</el-tag>
        <el-tag v-else-if="isPlayerParticipated(currentConv)" size="small" type="success" effect="plain">你已参与</el-tag>
        <span class="npc-group-tip">NPC 自发对话中 · 发送消息即可插话</span>
      </span>
      <span v-if="liveGameTimeText" class="scene-item" title="当前世界时间（实时，随时钟刷新；C-15）">🕐 {{ liveGameTimeText }}</span>
      <el-button size="small" text type="primary" @click="openSceneDialog">编辑场景</el-button>
    </div>
  </header>

  <!-- 编辑对话场景对话框：修改所在地 / 世界时间（影响后续 NPC 回答） -->
  <el-dialog v-model="sceneDialog.visible" title="编辑对话场景" width="540px">
    <el-form label-width="82px">
      <el-form-item label="对话所在地">
        <el-select
          v-model="sceneDialog.location"
          filterable allow-create clearable default-first-option
          placeholder="选择或输入地点（如：王都酒馆、学院图书馆）"
          style="width: 100%"
        >
          <el-option v-for="loc in locationOptions" :key="loc" :label="loc" :value="loc" />
        </el-select>
        <div class="scene-tip">留空 = 通过手机等远程通讯软件进行对话（保存后影响后续 NPC 回答）</div>
      </el-form-item>
      <el-form-item label="当前时间">
        <div class="time-row">
          <el-input :model-value="sceneDialog.gameTimeText || '加载中…'" readonly placeholder="调用世界时间">
            <template #append>
              <el-button :loading="timeLoading" @click="refreshSceneEditTime">刷新</el-button>
            </template>
          </el-input>
        </div>
        <div class="scene-tip">调用世界时间，保存后作为对话场景快照</div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="sceneDialog.visible = false">取消</el-button>
      <el-button type="primary" :loading="sceneDialog.saving" @click="saveScene">保存场景</el-button>
    </template>
  </el-dialog>

  <!-- 世界事件注入对话框 -->
  <el-dialog v-model="eventDialog.visible" title="注入世界事件" width="520px">
    <el-form label-width="90px">
      <el-form-item label="事件内容">
        <el-input v-model="eventDialog.text" type="textarea" :rows="5" resize="none" placeholder="描述发生了什么（时间/地点/事件/对在场角色的影响）" maxlength="2000" show-word-limit />
      </el-form-item>
      <el-form-item label="AI 生成">
        <el-switch v-model="eventDialog.generate" />
        <span class="event-tip">开启后由 AI 按世界观模板生成事件；两者可同时（优先手填，AI 生成仅在文本为空时生效）</span>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="eventDialog.visible = false">取消</el-button>
      <el-button type="warning" :loading="eventDialog.loading" @click="submitWorldEvent">注入并触发回应</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 对话页顶栏（R6-A4 施工图 §4.4.2，从 ChatView.vue 纯提取）。
 * <p>职责：当前会话标题 / 所在地 / NPC 内群围观状态（watching/connected 由父组件流式状态透传）/
 * 实时世界时间 + 编辑场景入口；群控区委托 ChatGroupControls。编辑场景弹窗与世界事件注入弹窗随顶栏
 * 一起搬走：保存成功 emit('scene-saved', conv)、注入成功 emit('event-injected')，由父组件更新
 * currentConv 并重载列表 / 打开 SSE。</p>
 */
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { injectWorldEvent, updateConversationScene } from '@/shared/api'
import { isArchived, isNpcGroup, isPlayerParticipated } from '../composables/useChatStream'
import ChatGroupControls from './ChatGroupControls.vue'

const props = defineProps({
  /** 当前会话 */
  currentConv: { type: Object, default: null },
  /** 群聊成员角色列表（群控指定发言人候选用） */
  roleList: { type: Array, default: () => [] },
  /** 群聊指定发言人（v-model 透传，父组件流式状态持有） */
  forceSpeaker: { type: [Number, String, null], default: null },
  /** NPC 内群围观订阅状态 */
  liveWatching: { type: Boolean, default: false },
  /** NPC 内群围观连接状态 */
  liveConnected: { type: Boolean, default: false },
  /** 实时世界时间文本（父组件轮询世界时钟） */
  liveGameTimeText: { type: String, default: '' },
  /** 对话所在地候选（父组件共享：与新建会话弹窗同一份） */
  locationOptions: { type: Array, default: () => [] },
  /** 加载对话所在地候选（父组件实现，避免地点候选出现第二份实现） */
  loadLocationOptions: { type: Function, default: null },
  /** 读取世界时钟并回填父组件缓存（父组件实现，避免世界时钟出现第二个读口径） */
  loadWorldClock: { type: Function, default: null }
})
const emit = defineEmits(['update:forceSpeaker', 'scene-saved', 'event-injected'])

// 编辑对话场景弹窗（创建后修改所在地/世界时间）
const sceneDialog = reactive({ visible: false, location: '', gameTimeText: '', saving: false })
// 世界事件注入对话框
const eventDialog = reactive({ visible: false, text: '', generate: false, loading: false })
const timeLoading = ref(false)

/** 打开编辑对话场景弹窗（会话创建后修改所在地/世界时间） */
function openSceneDialog() {
  if (!props.currentConv) return
  sceneDialog.location = props.currentConv.location || ''
  sceneDialog.gameTimeText = props.currentConv.gameTimeText || ''
  sceneDialog.visible = true
  // 候选与创建弹窗一致：地点表优先 + 自由输入（候选由父组件共享）
  if (props.loadLocationOptions) props.loadLocationOptions()
  refreshSceneEditTime()
}

/** 刷新世界时间（编辑场景弹窗） */
async function refreshSceneEditTime() {
  timeLoading.value = true
  try {
    const clock = props.loadWorldClock ? await props.loadWorldClock() : null
    sceneDialog.gameTimeText = clock?.gameTimeText || ''
  } catch (_) { /* 忽略 */ }
  finally { timeLoading.value = false }
}

/** 保存对话场景：更新会话（location 空串=清空为远程通讯），并刷新列表与头部展示 */
async function saveScene() {
  if (!props.currentConv) return
  sceneDialog.saving = true
  try {
    const conv = await updateConversationScene(props.currentConv.id, {
      location: (sceneDialog.location || '').trim(),
      gameTimeText: (sceneDialog.gameTimeText || '').trim()
    })
    ElMessage.success('对话场景已更新，将影响后续 NPC 回答')
    sceneDialog.visible = false
    emit('scene-saved', conv)
  } catch (e) { ElMessage.error(e.message || '保存失败') }
  finally { sceneDialog.saving = false }
}

/** 打开世界事件对话框（顶栏按钮与输入区工具按钮共用：输入区经父组件 ref 调本方法） */
function openEventDialog() {
  eventDialog.text = ''
  eventDialog.generate = false
  eventDialog.visible = true
}

/** 注入世界事件并触发在场角色回应（刷新消息 + 打开 SSE 由父组件经 event-injected 接线） */
async function submitWorldEvent() {
  if (!eventDialog.text.trim() && !eventDialog.generate) {
    return ElMessage.warning('请填写事件文本或开启 AI 生成')
  }
  eventDialog.loading = true
  try {
    await injectWorldEvent(props.currentConv.id, {
      text: eventDialog.text.trim() || undefined,
      generate: eventDialog.generate
    })
    ElMessage.success('世界事件已注入，角色开始回应…')
    eventDialog.visible = false
    eventDialog.text = ''
    eventDialog.generate = false
    // 打开 SSE 触发在场角色回应（单聊/群聊共用链路）由父组件接线（loadMessages + openStream）
    emit('event-injected')
  } catch (e) { ElMessage.error(e.message || '事件注入失败') }
  finally { eventDialog.loading = false }
}

defineExpose({ openSceneDialog, openEventDialog })
</script>

<style scoped>
.chat-header {
  padding: 12px 20px; border-bottom: 1px solid var(--border-l1);
  display: flex; flex-direction: column; align-items: stretch; gap: 6px; flex-shrink: 0;
}
.header-top {
  display: flex; align-items: center; justify-content: space-between; gap: 12px; min-width: 0;
}
/* 顶部：对话标题 —— flex:1 吃满剩余空间 + 单行省略（仅窗口极窄时才截断，悬浮可看全文） */
.chat-title {
  font-weight: 600; color: var(--text-primary); font-size: 1rem;
  flex: 1; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
/* 头部操作区：不参与收缩（避免把标题挤没），空间不足时整体换行到第二行 */
.header-ops {
  display: flex; align-items: center; gap: 8px; flex-shrink: 0;
  flex-wrap: wrap; justify-content: flex-end;
}
/* 对话场景展示（头部第二行：所在地 + 世界时间 + 编辑入口） */
.header-scene { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.scene-item {
  font-size: 0.78rem; color: var(--text-secondary);
  background: var(--bg-layer-2); border: 1px solid var(--border-l1);
  border-radius: 999px; padding: 2px 10px; white-space: nowrap;
}

/* ---：NPC 内群围观状态（头部） --- */
.npc-group-status { display: inline-flex; align-items: center; gap: 6px; }
.live-dot {
  width: 8px; height: 8px; border-radius: 50%;
  background: var(--text-placeholder); display: inline-block;
  transition: background .3s;
}
.live-dot.on { background: #67c23a; box-shadow: 0 0 0 3px rgba(103, 194, 58, .18); }
.live-text { font-size: 0.74rem; color: var(--text-secondary); }
.npc-group-tip { font-size: 0.72rem; color: var(--text-tertiary); }

/* 编辑场景弹窗辅助样式 */
.scene-tip { font-size: 0.72rem; color: var(--text-tertiary); line-height: 1.5; margin-top: 4px; width: 100%; }
.time-row { width: 100%; }
.event-tip { font-size: 0.75rem; color: var(--text-secondary); margin-left: 10px; }
</style>
