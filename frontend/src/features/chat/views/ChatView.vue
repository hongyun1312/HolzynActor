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
  <div class="chat-view project-col">
    <ChatSessionList
      ref="sessionListRef"
      :project-id="projectId"
      :conversations="conversations"
      :characters="characters"
      :npcs="npcs"
      :current-conv-id="currentConv?.id ?? null"
      :location-options="locationOptions"
      :load-location-options="loadLocationOptions"
      :load-world-clock="loadWorldClock"
      @select="switchConv"
      @delete="onDeleteConversation"
      @created="onConversationCreated"
      @quick-chat="openQuickChat"
    />

    <!-- 中栏：对话流（DeepSeek Harness 风格：居中列 + 气泡 + DSH 输入框） -->
    <div class="chat-main">
      <ChatHeaderBar
        ref="headerRef"
        :current-conv="currentConv"
        :role-list="roleList"
        :force-speaker="forceSpeaker"
        :live-watching="liveWatching"
        :live-connected="liveConnected"
        :live-game-time-text="liveGameTimeText"
        :location-options="locationOptions"
        :load-location-options="loadLocationOptions"
        :load-world-clock="loadWorldClock"
        @update:force-speaker="onForceSpeakerChange"
        @scene-saved="onSceneSaved"
        @event-injected="onEventInjected"
      />

      <!-- 对话流容器（滚动宿主在 ChatMessageStream 内部） -->
      <ChatMessageStream
        ref="streamRef"
        :current-conv="currentConv"
        :current-role="currentRole"
        :messages="messages"
        :characters="characters"
        :live-game-time-text="liveGameTimeText"
        :streaming="streaming"
        :elapsed-sec="elapsedSec"
        @quick-chat="openQuickChat"
        @create-conversation="openCreateConversation"
        @edit-scene="openSceneDialog"
      />

      <!-- 输入区（输入状态在 useChatStream，发送/注入事件经父组件接线） -->
      <ChatComposer
        v-if="currentConv"
        :model-value="input"
        :streaming="streaming"
        @update:model-value="onInputUpdate"
        @send="send"
        @inject-event="openEventDialog"
        @resized="onComposerResized"
      />
    </div>

    <!-- 右栏：角色个人信息（角色卡 + Prompt），群聊支持角色切换；未选会话时整栏收起，把宽度还给对话 -->
    <div v-if="currentRole" class="chat-info">
      <div class="info-header">
        <span>角色信息</span>
        <el-tag v-if="currentRole" size="small" effect="plain">{{ currentRole.name }}</el-tag>
      </div>
      <template v-if="currentRole">
        <!-- 群聊多角色切换 -->
        <div v-if="roleList.length > 1" class="role-tabs">
          <div
            v-for="r in roleList"
            :key="r.id"
            class="role-tab"
            :class="{ active: r.id === currentRole.id }"
            @click="selectRole(r)"
          >
            {{ r.name }}
          </div>
        </div>
        <el-tabs v-model="infoTab" class="info-tabs" @tab-change="onInfoTabChange">
          <el-tab-pane label="角色档案（11 维）" name="card">
            <!-- 只读 11 维档案（与 NPC 角色页同源组件；服务端 personaRenderText 按维切分，含原始 JSON 折叠面板） -->
            <PersonaArchivePanel v-if="roleCard" :card="roleCard" :character-name="currentRole?.name" />
            <!-- 没建档的角色不该只剩一句「未生成」：就地给出建档入口（复用角色页同一个生成接口） -->
            <div v-else class="side-empty card-missing">
              <div>该角色尚未生成 11 维档案</div>
              <el-button size="small" type="primary" :loading="cardGenerating" @click="doGenerateCard"
                >生成角色档案</el-button
              >
            </div>
          </el-tab-pane>
          <!-- 长期记忆 Tab：角色记忆列表（fact/summary 分色、重要度标签、可删除）+ 手动抽取 -->
          <el-tab-pane label="记忆" name="memory">
            <div v-if="!roleCard" class="side-empty">该角色尚未生成角色档案（不影响长期记忆功能）</div>
            <div class="memory-ops">
              <span class="memory-hint">对话后 AI 自动抽取关键事实/摘要</span>
              <el-button size="small" text type="primary" :loading="extracting" @click="doExtractMemories"
                >手动抽取</el-button
              >
            </div>
            <div v-loading="memoryLoading" class="memory-list">
              <div v-if="memories.length === 0" class="side-empty">暂无记忆，对话几轮后自动生成</div>
              <div v-for="m in memories" :key="m.id" class="memory-item" :class="memoryClass(m)">
                <div class="memory-head">
                  <el-tag size="small" :type="typeTag(m)" effect="plain">
                    {{ typeLabel(m) }}
                  </el-tag>
                  <el-tag size="small" :type="impTag(m.importance)" effect="light">重要度 {{ m.importance }}</el-tag>
                  <el-button
                    class="memory-del"
                    size="small"
                    text
                    type="danger"
                    @click="doDeleteMemory(m)"
                    title="删除该记忆"
                  >
                    <el-icon><HIcon name="Delete" /></el-icon>
                  </el-button>
                </div>
                <div class="memory-content">{{ m.content }}</div>
              </div>
            </div>
            <!-- L1 工作记忆（热缓冲：草稿/任务/上下文/感知，会话结束后巩固进长期记忆） -->
            <div class="working-memory-sec">
              <div class="working-memory-title">工作记忆（L1 热缓冲）</div>
              <div v-loading="workingMemoryLoading" class="working-memory-list">
                <div v-if="workingMemories.length === 0" class="side-empty">
                  暂无进行中的工作项（对话抽取草稿、行动关注点、感知快照将在会话结束后巩固为长期记忆）
                </div>
                <div v-for="w in workingMemories" :key="w.id" class="working-memory-item">
                  <div class="working-memory-head">
                    <el-tag size="small" :type="workingTypeTag(w)" effect="plain">{{ workingTypeLabel(w) }}</el-tag>
                    <el-tag v-if="w.importanceHint" size="small" effect="light"
                      >建议重要度 {{ w.importanceHint }}</el-tag
                    >
                    <span class="working-memory-time">{{ fmtTime(w.createdAt) }}</span>
                  </div>
                  <div class="working-memory-content">{{ w.content }}</div>
                </div>
              </div>
            </div>
          </el-tab-pane>
        </el-tabs>
      </template>
    </div>
  </div>
</template>

<script setup>
/**
 * 对话页。
 * <p>职责：实现设计文档 §7.3 ③ 对话——左会话/角色、中对话流（气泡 + SSE 打字机）、右角色信息。
 * 支持：单聊/群聊创建；群聊 AI 按发言欲望逐角色流式回复（message-start/token/done 事件）；
 * 世界事件注入（手填或 AI 生成）并触发在场角色回应；群聊「无玩家轮次」自主推进。</p>
 * <p>R6-A4：左栏/顶栏/群控/消息流/输入区与会话流式状态已拆到 components/ 与 composables/，
 * 本组件只保留右栏角色信息 + 接线。</p>
 */
import { nextTick, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  deleteConversation,
  fetchCharacterCard,
  advanceConversation,
  generateCharacterCard,
  fetchMemories,
  deleteMemory,
  extractCharacterMemories,
  fetchWorkingMemories
} from '@/shared/api'
// 角色档案（11 维）只读面板（与 NPC 角色页同源组件）
import PersonaArchivePanel from '@/features/character/components/PersonaArchivePanel.vue'
// 统一身份引用
import { npcRef, isCommonMemberType } from '@/shared/npcRef'
import { useChatStream } from '../composables/useChatStream'
import ChatSessionList from '../components/ChatSessionList.vue'
import ChatHeaderBar from '../components/ChatHeaderBar.vue'
import ChatMessageStream from '../components/ChatMessageStream.vue'
import ChatComposer from '../components/ChatComposer.vue'

const route = useRoute()
const projectId = Number(route.params.id)

// 子组件 ref（父组件负责接线：新建会话 / 编辑场景 / 滚动到底）
const sessionListRef = ref(null)
const headerRef = ref(null)
const streamRef = ref(null)

// 右栏角色信息：群聊支持角色列表切换
const currentRole = ref(null)
const roleCard = ref(null)
const roleList = ref([])
const infoTab = ref('card')
// 角色档案补建中的 loading（避免重复点）
const cardGenerating = ref(false)

// 长期记忆：当前角色的记忆列表
const memories = ref([])
const memoryLoading = ref(false)
// L1 工作记忆（active 工作项：草稿/任务/上下文/感知）
const workingMemories = ref([])
const workingMemoryLoading = ref(false)
const extracting = ref(false)

const {
  conversations,
  currentConv,
  messages,
  characters,
  npcs,
  input,
  streaming,
  liveWatching,
  liveConnected,
  elapsedSec,
  forceSpeaker,
  liveGameTimeText,
  locationOptions,
  charName,
  loadWorldClock,
  loadLocationOptions,
  loadAll,
  reloadConversations,
  loadMessages,
  switchConv,
  send,
  openStream
} = useChatStream(projectId, {
  scrollToBottom,
  onConversationOpened: (c) => loadRoleInfo(c),
  onGenerationSettled: () => {
    if (currentRole.value) loadMemories()
  }
})

/** 滚动到底（ChatMessageStream 持有 bodyRef，父组件通过 ref 调用） */
function scrollToBottom() {
  streamRef.value?.scrollToBottom()
}

/** 输入框自动增高后滚动到底（保持原 nextTick 时序） */
function onComposerResized() {
  nextTick(() => scrollToBottom())
}

/** 群聊指定发言人 v-model 回写 */
function onForceSpeakerChange(val) {
  forceSpeaker.value = val
}

/** 输入内容 v-model 回写 */
function onInputUpdate(val) {
  input.value = val
}

/** 顶栏「新建会话」/ Hero「新建会话」：打开 ChatSessionList 的新建弹窗 */
function openCreateConversation() {
  sessionListRef.value?.openCreateConv()
}

/** Hero/左栏角色快捷入口：先清空当前会话（原 quickChat 首行），再由左栏预选角色并打开弹窗 */
function openQuickChat(ch) {
  currentConv.value = null
  sessionListRef.value?.quickChat(ch)
}

/** 顶栏/Hero「编辑场景」：打开 ChatHeaderBar 的编辑场景弹窗 */
function openSceneDialog() {
  headerRef.value?.openSceneDialog()
}

/** 新建会话成功：刷新列表并切到新会话（原 doCreateConv 尾段） */
async function onConversationCreated(conv) {
  await loadAll()
  await switchConv(conv)
}

/** 删除会话（连同消息）并刷新列表 */
async function onDeleteConversation(c) {
  try {
    await ElMessageBox.confirm(`确认删除会话「${c.title || '未命名会话'}」？相关消息将一并删除。`, '删除确认', {
      type: 'warning'
    })
    await deleteConversation(c.id)
    ElMessage.success('会话已删除')
    await reloadConversations()
    if (currentConv.value?.id === c.id) {
      currentConv.value = null
      messages.value = []
      currentRole.value = null
      roleCard.value = null
      roleList.value = []
    }
  } catch (_) {
    /* 用户取消或失败 */
  }
}

/** 编辑场景保存成功：更新当前会话并刷新列表（原 saveScene 尾段） */
async function onSceneSaved(conv) {
  currentConv.value = conv
  await loadAll()
}

/** 加载当前会话角色信息（右栏：角色卡 + Prompt），群聊支持多角色切换（B5：含普通 NPC 成员） */
async function loadRoleInfo(c) {
  currentRole.value = null
  roleCard.value = null
  roleList.value = []
  const ms = (c && c.members) || []
  const ids = c && c.characterIds
  if (!ms.length && (!ids || ids.length === 0)) return
  roleList.value = ms.length
    ? ms
        .map((m) =>
          m
            ? {
                id: m.characterId,
                memberType: m.memberType,
                name: m.memberName || charName(m.characterId) || '角色' + m.characterId
              }
            : null
        )
        .filter(Boolean)
    : ids.map((id) => characters.value.find((x) => x.id === id) || { id, name: '角色' + id })
  await selectRole(roleList.value[0])
}

/** 选择右栏查看的角色 */
async function selectRole(ch) {
  currentRole.value = ch
  roleCard.value = null
  // ：普通型 NPC 同样有 11 维档案（建档两条 Prompt 均产出 v2 视图），故不再按成员类型跳过请求；
  // 确实无档案时接口返回 data=null（角色不存在才 404），失败静默保持"尚未生成档案"空态。
  try {
    roleCard.value = ch ? await fetchCharacterCard(ch.id) : null
  } catch (_) {
    /* 无档案/无权限时保持空 */
  }
  await loadMemories()
}

/**
 * 就地补建当前角色的 11 维档案。
 *
 * <p>世界初始化「角色卡」那一步整步跳过时只写工作流日志，页面看不出来——结果就是玩家点开角色
 * 只看到「未生成」，还得自己去角色页找入口。这里直接调角色页同一个生成接口，把死胡同补成一步操作。</p>
 */
async function doGenerateCard() {
  const ch = currentRole.value
  if (!ch || cardGenerating.value) return
  cardGenerating.value = true
  try {
    const card = await generateCharacterCard(ch.id)
    roleCard.value = card || (await fetchCharacterCard(ch.id))
    if (roleCard.value) {
      ElMessage.success('角色档案已生成')
    } else {
      ElMessage.warning('本次未返回有效档案，可稍后重试')
    }
  } catch (e) {
    ElMessage.error(e.message || '角色档案生成失败')
  } finally {
    cardGenerating.value = false
  }
}

// ==================== 长期记忆 ====================

/** 重要度颜色映射（记忆标签） */
function impTag(i) {
  return i >= 4 ? 'danger' : i >= 3 ? 'warning' : 'info'
}

/** 记忆类型显示名 */
function typeLabel(m) {
  if (m.type === 'semantic') return m.subtype === 'summary' ? '摘要' : '事实'
  if (m.type === 'episodic') return '经历'
  if (m.type === 'reflection') return '反思'
  if (m.type === 'plan') return '计划'
  return '记忆'
}

/** 记忆类型标签色（摘要=primary / 事实=info / 经历=warning / 反思=danger / 计划=success） */
function typeTag(m) {
  if (m.type === 'semantic') return m.subtype === 'summary' ? 'primary' : 'info'
  if (m.type === 'episodic') return 'warning'
  if (m.type === 'reflection') return 'danger'
  if (m.type === 'plan') return 'success'
  return 'info'
}

/** 记忆条目样式类 */
function memoryClass(m) {
  if (m.type === 'semantic') return m.subtype === 'summary' ? 'summary' : 'fact'
  if (m.type === 'episodic') return 'observation'
  return m.type || 'fact'
}

/** 时间格式化（工作记忆展示用，YYYY-MM-DD HH:mm） */
function fmtTime(t) {
  if (!t) return ''
  const d = new Date(t)
  if (Number.isNaN(d.getTime())) return String(t)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

/** 加载当前角色的记忆列表 */
async function loadMemories() {
  if (!currentRole.value) {
    memories.value = []
    return
  }
  memoryLoading.value = true
  try {
    const params = isCommonMemberType(currentRole.value.memberType)
      ? { characterRef: npcRef(currentRole.value.id), page: 1, size: 50 }
      : { characterId: currentRole.value.id, page: 1, size: 50 }
    const page = await fetchMemories(projectId, params)
    memories.value = page.list || []
  } catch (e) {
    ElMessage.error(e.message || '加载记忆失败')
  } finally {
    memoryLoading.value = false
  }
  await loadWorkingMemories()
}

/** 加载当前角色 L1 工作记忆 */
async function loadWorkingMemories() {
  if (!currentRole.value) {
    workingMemories.value = []
    return
  }
  workingMemoryLoading.value = true
  try {
    const params = isCommonMemberType(currentRole.value.memberType)
      ? { characterRef: npcRef(currentRole.value.id), status: 'active', page: 1, size: 50 }
      : { characterId: currentRole.value.id, status: 'active', page: 1, size: 50 }
    const page = await fetchWorkingMemories(projectId, params)
    workingMemories.value = page.list || []
  } catch (_) {
    workingMemories.value = []
  } finally {
    workingMemoryLoading.value = false
  }
}

/** L1 工作项类型显示名 */
function workingTypeLabel(w) {
  const t = w.itemType || 'draft'
  return { draft: '草稿', task: '任务', context: '上下文', perception: '感知' }[t] || t
}

/** L1 工作项类型标签色 */
function workingTypeTag(w) {
  const t = w.itemType || 'draft'
  return { draft: 'info', task: 'primary', context: 'success', perception: 'warning' }[t] || 'info'
}

/**
 * 右栏 Tab 切换回调：切到「记忆」Tab 时重新拉取记忆列表。
 * <p>背景：记忆为「对话回复完成后异步抽取」（后端约数秒落库），而记忆列表仅在
 * 选中角色时加载一次——若用户停留在对话页连续多轮对话，Tab 会一直显示陈旧数据
 * （如最初的「暂无记忆」）。切 Tab 时重新拉取保证所见即最新。</p>
 *
 * @param name 切换到的 Tab 名称（card/prompt/memory）
 */
function onInfoTabChange(name) {
  if (name === 'memory') loadMemories()
}

/** 删除单条记忆（软删） */
async function doDeleteMemory(m) {
  try {
    await ElMessageBox.confirm(
      `确认删除该条${m.subtype === 'summary' ? '摘要' : '记忆'}？删除后不再注入后续对话。`,
      '删除确认',
      { type: 'warning' }
    )
    await deleteMemory(m.id)
    ElMessage.success('已删除')
    await loadMemories()
  } catch (_) {
    /* 用户取消 */
  }
}

/** 手动触发当前角色记忆抽取（调试/补抽） */
async function doExtractMemories() {
  if (!currentRole.value) return
  extracting.value = true
  try {
    const res = await extractCharacterMemories(currentRole.value.id)
    ElMessage.success(`抽取完成，新增 ${res.added || 0} 条事实`)
    await loadMemories()
  } catch (e) {
    ElMessage.error(e.message || '抽取失败')
  } finally {
    extracting.value = false
  }
}

// ==================== 世界事件（弹窗在 ChatHeaderBar，这里只做接线） ====================

/** 输入区工具按钮「注入世界事件」：打开 ChatHeaderBar 的世界事件弹窗（顶栏按钮由该组件内部直接打开） */
function openEventDialog() {
  headerRef.value?.openEventDialog()
}

/** 世界事件注入成功：刷新消息并打开 SSE 触发在场角色回应（原 submitWorldEvent 尾段） */
async function onEventInjected() {
  await loadMessages()
  // 打开 SSE 触发在场角色回应（单聊/群聊共用链路）
  await openStream()
}

/** 「无玩家轮次」自主推进一轮 */
async function doAdvance() {
  if (!currentConv.value || streaming.value) return
  try {
    await advanceConversation(currentConv.value.id)
    await openStream()
  } catch (e) {
    ElMessage.error(e.message || '自主推进失败')
  }
}

/** 群聊成员角色对象列表（B5：优先会话 members 详情——memberType/memberName 支持普通 NPC） */
function groupMembers(c) {
  const ms = (c && c.members) || []
  if (ms.length) {
    return ms
      .map((m) => ({
        id: m.characterId,
        memberType: m.memberType,
        memberName: m.memberName,
        name: m.memberName || charName(m.characterId) || '角色' + m.characterId
      }))
      .filter(Boolean)
  }
  const ids = (c && c.characterIds) || []
  return ids.map((id) => characters.value.find((x) => x.id === id)).filter(Boolean)
}

/** 角色卡 JSON 美化显示 */
function prettyJson(text) {
  if (!text) return ''
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch (_) {
    return text
  }
}
</script>

<style scoped>
/*
 * ===== 三栏布局（令牌化，随深浅主题） =====
 * 高度取父级 .proj-content 内容区 100%（自动适应顶栏/内边距），替代旧的 magic calc(100vh-140px)：
 * 保证消息流始终占满剩余高度，不会因头部被撑高而压成细条。
 */
.chat-view {
  display: flex;
  gap: 16px;
  height: 100%;
  min-height: 0;
}

/* ===== 中栏：对话流（DSH 风格） ===== */
.chat-main {
  flex: 1;
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-shadow: var(--shadow-lv1);
  min-width: 0;
}

/* ===== 右栏：角色信息（宽度统一取页内双栏令牌）===== */
.chat-info {
  width: var(--page-info-w, 340px);
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
  box-shadow: var(--shadow-lv1);
  flex-shrink: 0;
}
.info-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
  color: var(--text-primary);
  padding: 4px 2px 8px;
}
.side-empty {
  color: var(--text-secondary);
  font-size: 0.82rem;
  padding: 12px 4px;
}
.card-missing {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 24px 8px;
  text-align: center;
}
.info-tabs {
  flex: 1;
  min-height: 0;
}
.info-pre {
  margin: 0;
  padding: 10px;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-sm);
  font-family: var(--font-mono);
  font-size: 0.78rem;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: var(--panel-scroll-max, min(46vh, 520px));
  overflow-y: auto;
}
/* 结构化角色卡分节渲染（右栏紧凑版） */
.p-section {
  margin-bottom: 12px;
}
.p-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: 0.82rem;
  margin-bottom: 6px;
}
.p-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px 10px;
}
.p-cell {
  min-width: 0;
}
.p-cell .k {
  font-size: 0.7rem;
  color: var(--text-secondary);
  display: block;
}
.p-cell .v {
  font-size: 0.8rem;
  color: var(--text-primary);
  font-weight: 600;
  word-break: break-word;
}
.p-label {
  font-size: 0.72rem;
  color: var(--text-secondary);
  margin: 6px 0 3px;
}
.p-text {
  font-size: 0.8rem;
  color: var(--text-regular);
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}
.p-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.p-tag {
  margin-left: 2px;
}
.p-blist {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.p-bitem {
  font-size: 0.8rem;
  color: var(--text-regular);
  line-height: 1.5;
}
.role-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}
.role-tab {
  padding: 3px 10px;
  border-radius: 12px;
  font-size: 0.78rem;
  background: var(--bg-layer-2);
  color: var(--text-secondary);
  cursor: pointer;
  border: 1px solid var(--border-l1);
}
.role-tab.active {
  background: var(--accent-soft);
  color: var(--accent-text);
  border-color: var(--accent-border);
}

/* 长期记忆 Tab */
.memory-ops {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}
.memory-hint {
  font-size: 0.72rem;
  color: var(--text-secondary);
}
.memory-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: var(--panel-scroll-max, min(46vh, 520px));
  overflow-y: auto;
}
.memory-item {
  border: 1px solid var(--border-l1);
  border-radius: 8px;
  padding: 8px 10px;
}
.memory-item.summary {
  background: color-mix(in srgb, var(--state-success) 8%, transparent);
}
.memory-item.fact {
  background: var(--bg-layer-2);
}
.memory-item.observation {
  background: color-mix(in srgb, var(--state-warning) 8%, transparent);
}
.memory-item.reflection {
  background: color-mix(in srgb, var(--state-danger) 8%, transparent);
}
.memory-item.plan {
  background: color-mix(in srgb, var(--state-primary) 8%, transparent);
}
.memory-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.memory-del {
  margin-left: auto;
  opacity: 0;
  transition: opacity 0.15s;
}
.memory-item:hover .memory-del {
  opacity: 1;
}
.memory-content {
  font-size: 0.8rem;
  color: var(--text-primary);
  margin-top: 6px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}

/* L1 工作记忆（热缓冲） */
.working-memory-sec {
  margin-top: 14px;
  border-top: 1px dashed var(--border-light);
  padding-top: 10px;
}
.working-memory-title {
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.working-memory-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 30vh;
  overflow-y: auto;
}
.working-memory-item {
  border: 1px dashed var(--border-light);
  border-radius: 8px;
  padding: 8px 10px;
  background: color-mix(in srgb, var(--state-primary) 4%, transparent);
}
.working-memory-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.working-memory-time {
  font-size: 0.7rem;
  color: var(--text-placeholder);
  margin-left: auto;
}
.working-memory-content {
  font-size: 0.78rem;
  color: var(--text-primary);
  margin-top: 5px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}

/* ===== 窄屏自适应：收缩左右固定列，避免把中栏对话流压成细竖条 =====
   V2.0 批次二：断点收敛到全站三档（1024 / 1440）。原先 1320 / 1160 两个野值
   分别并入 1440 / 1024 —— 在采集覆盖的 1280 与 1024 两档行为完全一致。 */
@media (max-width: 1440px) {
  .chat-info {
    width: calc(var(--page-info-w, 340px) - 40px);
  }
}
@media (max-width: 1024px) {
  /* 窗口过窄时隐藏右栏角色信息，保证对话流可用（角色卡在「NPC 角色」页仍可查看） */
  .chat-info {
    display: none;
  }
}
</style>
