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
  <div class="dialogue-page project-col">
    <div class="dialogue-body" :class="{ 'is-narrow': narrow, 'is-very-narrow': veryNarrow }">
      <!-- 窄屏遮罩：点空白关掉覆盖式侧栏（P1-3） -->
      <div v-if="(narrow && ctxOpen) || (veryNarrow && listOpen)" class="dlg-scrim" @click="closeOverlays"></div>

      <!-- 左栏：会话列表（<1024px 收成覆盖式抽屉） -->
      <DialogueSessionList
        :class="{ 'is-open': listOpen }"
        :sessions="sessions"
        :current-id="currentSession ? currentSession.id : null"
        @create="createDialog.visible = true"
        @create-branch="openBranchCreate"
        @select="selectSession"
        @rename="openRename"
        @close="confirmClose"
      />

      <!-- 中栏：聊天流 -->
      <main class="dlg-main">
        <!-- Hero 空态：未选择会话 -->
        <div v-if="!currentSession" class="dlg-hero">
          <div class="dlg-hero-card">
            <div class="dlg-hero-art">
              <el-icon :size="24"><HIcon name="ChatDotRound" /></el-icon>
            </div>
            <h2 class="dlg-hero-title">与角色对话</h2>
            <p class="dlg-hero-sub">世界停在此刻。聊天期间不推进，随时可以回到世界地图继续。</p>
            <!-- data-tour：引导「对话：怎么开口」在「还没有会话」时的目标（此时输入框还不存在） -->
            <el-button
              type="primary"
              round
              class="dlg-hero-cta"
              data-tour="dlg-hero-new"
              @click="createDialog.visible = true"
            >
              <el-icon><HIcon name="Plus" /></el-icon>&nbsp;新建对话
            </el-button>
            <div v-if="characters.length" class="dlg-hero-chars">
              <div class="dlg-hero-chars-label">或直接从一位角色开始</div>
              <div class="dlg-hero-chars-row">
                <button
                  v-for="c in characters.slice(0, 8)"
                  :key="c.id"
                  type="button"
                  class="dlg-hero-char"
                  @click="quickCreate(c)"
                >
                  <el-avatar :size="22" class="dlg-hero-avatar">{{ c.name?.charAt(0) }}</el-avatar>
                  <span>{{ c.name }}</span>
                </button>
              </div>
            </div>
          </div>
        </div>

        <template v-else>
          <!-- 会话头部（R6-A4：拆为 DialogueHeader，动作经 emit 回父组件） -->
          <DialogueHeader
            :session="currentSession"
            :message-count="messages.length"
            :narrow="narrow"
            :very-narrow="veryNarrow"
            :greeting-loading="greetingLoading"
            :consolidating="consolidating"
            :streaming="streaming"
            @toggle-list="listOpen = !listOpen"
            @request-greeting="requestGreeting"
            @open-consolidate="openConsolidate"
            @rename="openRename(currentSession)"
            @toggle-context="ctxOpen = !ctxOpen"
          />

          <!-- 群聊场景条（M5：地点/成员/换场/拉人） -->
          <DialogueGroupBar
            v-if="currentSession.type === 'group'"
            :session="currentSession"
            :members="groupMembers"
            :locations="groupLocations"
            :characters="characters"
            @change-location="changeGroupLocation"
            @invite="inviteGroupMember"
            @remove="removeGroupMember"
          />

          <!-- 消息流（R6-A4：拆为 DialogueStream，滚动容器 ref 与「滚到底」归它） -->
          <DialogueStream
            ref="streamRef"
            :session="currentSession"
            :messages="messages"
            :streaming="streaming"
            :stream-mode="streamMode"
            :elapsed-sec="elapsedSec"
            :greeting-loading="greetingLoading"
            @swipe="swipeMsg"
            @rewrite="rewriteMsg"
            @delete="deleteMsg"
            @edit="editMsg"
            @request-greeting="requestGreeting"
          />

          <!-- 输入区（R6-A4：拆为 DialogueComposer；data-tour：新手引导「对谈：怎么开口」的聚光灯目标） -->
          <DialogueComposer ref="composerRef" v-model="input" :streaming="streaming" @send="send" @stop="stop" />
        </template>
      </main>

      <!-- 右栏：上下文面板（<1280px 收成覆盖式抽屉）；未选会话时不占位，把宽度留给对话 -->
      <DialogueContextPanel
        v-if="currentSession"
        :class="{ 'is-open': ctxOpen }"
        :session="currentSession"
        :card="roleCard"
        :messages-count="messages.length"
        :context-chars="contextChars"
        :resuming="resuming"
        @create="createDialog.visible = true"
        @resume-world="resumeWorld"
      />
    </div>

    <!-- 新建对谈对话框 -->
    <el-dialog v-model="createDialog.visible" title="新建对话" width="480px">
      <el-form label-width="90px">
        <el-form-item label="对话类型">
          <el-radio-group v-model="createDialog.type">
            <el-radio-button value="single">单聊</el-radio-button>
            <el-radio-button value="group">群聊</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="createDialog.type === 'single'" label="对话角色" required>
          <el-select
            v-model="createDialog.characterRef"
            filterable
            placeholder="选择角色（世界将冻结于当前时刻）"
            style="width: 100%"
          >
            <el-option v-for="c in characters" :key="'npc:' + c.id" :label="c.name" :value="'npc:' + c.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-else label="场景地点">
          <el-select
            v-model="createDialog.locationId"
            filterable
            placeholder="选择群聊地点（同地点角色自动在场）"
            style="width: 100%"
          >
            <el-option :value="null" label="自动（在场最多的地点）" />
            <el-option
              v-for="l in groupLocations"
              :key="l.locationId ?? l.locationName"
              :label="l.locationName"
              :value="l.locationId"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="标题">
          <el-input v-model="createDialog.title" placeholder="留空自动生成" maxlength="100" />
        </el-form-item>
      </el-form>
      <div class="dlg-create-tip">
        ⚠ 创建即进入聊天模式：世界冻结并快照当前时刻，聊天期间零推进；
        点「恢复世界」会切回世界模式（冻结期间的时间不补推）。
        {{ createDialog.type === 'group' ? '群聊默认成员 = 冻结时刻同地点在场的角色，可换场/拉人。' : '' }}
      </div>
      <template #footer>
        <el-button @click="createDialog.visible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="creating"
          :disabled="createDialog.type === 'single' && !createDialog.characterRef"
          @click="doCreate"
          >创建并开始</el-button
        >
      </template>
    </el-dialog>

    <!-- 重命名对话框 -->
    <el-dialog v-model="renameDialog.visible" title="重命名对话" width="420px">
      <el-input v-model="renameDialog.title" maxlength="100" @keyup.enter="doRename" />
      <template #footer>
        <el-button @click="renameDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="renaming" @click="doRename">保存</el-button>
      </template>
    </el-dialog>

    <!-- 沉淀确认卡片（M6：展示将写入的关系与角色记忆） -->
    <DialogueConsolidateCard
      v-model:visible="consolidateDialog.visible"
      :loading="consolidating"
      :card="consolidateCard"
      @confirm="doConsolidate"
      @cancel="consolidateDialog.visible = false"
    />
  </div>
</template>

<script setup>
/**
 * 对谈页（M2 前端单聊闭环）。
 * <p>职责：与「浮生」主模式同级的静止世界聊天页——三栏布局（会话列表 / 聊天流 / 上下文面板）、
 * AI 动态开场白、SSE 流式单聊（meta→token→done|error）、消息操作（换一条/重写/编辑/删除/停止）、
 * 冻结世界语义提示（创建即冻结 + 手动恢复）。</p>
 * <p>数据来源：/api/worlds/{id}/dialogue/*（M1 后端）。流式端点走统一
 * {@code streamFetch}（POST SSE；EventSource 仅支持 GET）。</p>
 * <p>停止语义：取消流 → 后端断流不落库（M2 后端增强），本地移除占位后重拉消息对齐。</p>
 *
 * <p><b>P1-3 响应式三档</b>：≥1280px 三栏并置；1024~1279px 上下文栏收为覆盖式抽屉
 * （表头「详情」按钮开关）；&lt;1024px 会话列表也收为覆盖式抽屉（表头「会话列表」按钮开关）。
 * 此前无任何断点——实测 900px 视口下中栏被挤到 2px 宽（等于无法对谈）。</p>
 */
import { ref, reactive, watch, onMounted, nextTick } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useShellLayout } from '@/shared/layout/useShellLayout'
import {
  fetchDialogueMessages,
  generateDialogueGreeting,
  fetchDialogueGroupMembers,
  fetchDialogueConsolidationPreview,
  applyDialogueConsolidation,
  fetchCharacterCard
} from '@/shared/api'
import { npcIdOf } from '@/shared/npcRef'
import DialogueSessionList from '@/features/dialogue/components/DialogueSessionList.vue'
import DialogueContextPanel from '@/features/dialogue/components/DialogueContextPanel.vue'
import DialogueGroupBar from '@/features/dialogue/components/DialogueGroupBar.vue'
import DialogueHeader from '@/features/dialogue/components/DialogueHeader.vue'
import DialogueStream from '@/features/dialogue/components/DialogueStream.vue'
import DialogueComposer from '@/features/dialogue/components/DialogueComposer.vue'
import DialogueConsolidateCard from '@/features/dialogue/components/DialogueConsolidateCard.vue'
import { useDialogueStream } from '../composables/useDialogueStream'
import { useDialogueSession } from '../composables/useDialogueSession'

const route = useRoute()
const projectId = Number(route.params.id)

// ==================== 响应式档位（P1-3） ====================
/** 窄屏：内容区不足 1152px → 上下文栏改为覆盖式抽屉 */
const narrow = ref(false)
/** 极窄：外壳进入覆盖式（视口 <960px）→ 会话列表也改为覆盖式抽屉 */
const veryNarrow = ref(false)
/** 覆盖式抽屉开关 */
const ctxOpen = ref(false)
const listOpen = ref(false)

/**
 * 窄屏档位读外壳的权威状态，但分两把尺子（16:9 基准 1280 校准）。
 *
 * <p>`narrow` 必须按**内容区宽度**判定（{@link useShellLayout} 的 `contentIsNarrow`）：
 * 桌面对话窗口基准 1280×720 下侧栏是常驻展开的（要吃掉 288px），若按视口宽度判定，
 * 1280 会被误判成"宽屏"→ 三栏（会话列表 260 + 对话流 + 角色信息 340）把中间对话流压成细条。
 * `veryNarrow` 仍按外壳形态（overlay = 视口 <960），此时会话列表也转抽屉兜底。</p>
 */
const { shellMode, contentIsNarrow } = useShellLayout()
watch(
  [shellMode, contentIsNarrow],
  ([mode, contentNarrow]) => {
    const n = contentNarrow
    const vn = mode === 'overlay'
    if (narrow.value !== n || veryNarrow.value !== vn) {
      // 回到宽屏时关掉覆盖式抽屉，避免「布局变了抽屉还开着」
      if (!n) ctxOpen.value = false
      if (!vn) listOpen.value = false
    }
    narrow.value = n
    veryNarrow.value = vn
  },
  { immediate: true }
)

function closeOverlays() {
  ctxOpen.value = false
  listOpen.value = false
}

// ==================== 会话数据 / 操作（R6-A4：搬进 useDialogueSession） ====================
/**
 * 会话列表 / 当前会话 / 消息 / 角色 / 群聊成员，以及会话增删改、消息操作、消息对齐。
 * <p>返回的就是拆分前同名的那批 ref 与函数：父组件与 useDialogueStream 共用同一份状态。
 * 仍借用父组件的 selectSession（新建成功后切会话）与 scrollBottom（消息对齐后滚到底），
 * 两者都是函数声明，调用发生在运行时，顺序与拆分前一致。</p>
 */
const {
  sessions,
  currentSession,
  messages,
  characters,
  roleCard,
  groupMembers,
  groupLocations,
  contextChars,
  createDialog,
  renameDialog,
  creating,
  renaming,
  resuming,
  loadSessions,
  loadCharacters,
  normalizeMessage,
  syncMessages,
  changeGroupLocation,
  inviteGroupMember,
  removeGroupMember,
  quickCreate,
  openBranchCreate,
  doCreate,
  openRename,
  doRename,
  confirmClose,
  resumeWorld,
  editMsg,
  deleteMsg,
  swipeMsg
} = useDialogueSession({ projectId, scrollBottom, selectSession })

// ==================== 输入 / 流 ====================
const input = ref('')
/** 消息流子组件（滚动容器与「滚到底」的 DOM 操作在子组件内） */
const streamRef = ref(null)
/** 输入区子组件（输入框自适应高度在子组件内） */
const composerRef = ref(null)
const greetingLoading = ref(false)

/**
 * 流式状态机（R6-A4：发送/重写/停止、SSE 接线、生成计时、卸载断流统一搬进 composable）。
 * <p>传入的都是父组件原有的同名 ref / 处理函数，不复制状态；SSE 订阅与解绑都只在
 * composable 内部一处，父组件不再保留第二个订阅点。</p>
 */
const { streaming, streamMode, elapsedSec, send, rewriteMsg, stop, closeStream } = useDialogueStream({
  projectId,
  session: currentSession,
  messages,
  input,
  scrollBottom,
  syncMessages,
  loadSessions,
  autoResize
})

// ==================== 沉淀（M6：确认卡片 → 应用） ====================
const consolidating = ref(false)
const consolidateCard = ref(null)
const consolidateDialog = reactive({ visible: false })

/** 沉淀：AI 抽取确认卡片（只读不落库），展示将写入的关系与角色记忆。 */
async function openConsolidate() {
  if (!currentSession.value || consolidating.value || streaming.value) return
  const sid = currentSession.value.id
  consolidating.value = true
  consolidateCard.value = null
  try {
    consolidateCard.value = await fetchDialogueConsolidationPreview(projectId, sid)
    if (currentSession.value && currentSession.value.id === sid) {
      consolidateDialog.visible = true
    }
  } catch (e) {
    ElMessage.error(e.message || '沉淀分析失败，请稍后重试')
  } finally {
    consolidating.value = false
  }
}

/** 确认沉淀：候选原样回传 → apply 落库（关系写回 + NPC 记忆 + 会话版本留痕）。 */
async function doConsolidate() {
  const sid = currentSession.value.id
  const card = consolidateCard.value
  if (!card || !card.characters || !card.characters.length || consolidating.value) return
  consolidating.value = true
  try {
    const characters = card.characters.map((c) => ({
      characterRef: c.characterRef,
      affinityDelta: c.affinityDelta ?? 0,
      trustDelta: c.trustDelta ?? 0,
      stage: c.stage || undefined,
      note: c.note || undefined,
      stateSummary: c.stateSummary || undefined,
      memoryPoints: c.memoryPoints || []
    }))
    const result = await applyDialogueConsolidation(projectId, sid, characters)
    consolidateDialog.visible = false
    const n = result && result.characters ? result.characters.length : 0
    ElMessage.success(
      `已沉淀 ${n} 位角色的关系与记忆${result && result.version ? `（关系版本 v${result.version}）` : ''}`
    )
    await loadSessions()
  } catch (e) {
    ElMessage.error(e.message || '沉淀失败，请稍后重试')
  } finally {
    consolidating.value = false
  }
}

// ==================== 会话切换（唯一横跨 session + stream 两个 composable 的编排点） ====================
async function selectSession(s) {
  closeStream()
  closeOverlays()
  currentSession.value = s
  roleCard.value = null
  groupMembers.value = []
  messages.value = []
  try {
    messages.value = (await fetchDialogueMessages(projectId, s.id)).map(normalizeMessage)
    scrollBottom()
  } catch (e) {
    ElMessage.error(e.message || '消息加载失败')
  }
  // 群聊：加载场景化成员（地点/在场/拉人）
  if (s.type === 'group') {
    try {
      groupMembers.value = await fetchDialogueGroupMembers(projectId, s.id)
    } catch (_) {
      groupMembers.value = []
    }
    // 空会话自动触发群聊开场（在场清醒角色按序）
    if (messages.value.length === 0) {
      requestGreeting()
    }
    return
  }
  // 单聊：角色卡（复用既有角色档案接口）
  const cid = npcIdOf(s.characterRef)
  if (cid) {
    try {
      roleCard.value = await fetchCharacterCard(cid)
    } catch (_) {
      roleCard.value = null
    }
  }
  // 空会话自动触发 AI 开场白（后端已有实质消息时自动跳过）
  if (messages.value.length === 0) {
    requestGreeting()
  }
}

// ==================== 开场白 ====================
async function requestGreeting() {
  if (!currentSession.value || greetingLoading.value || streaming.value) return
  const sid = currentSession.value.id
  greetingLoading.value = true
  try {
    await generateDialogueGreeting(projectId, sid)
    // 会话可能已切换：仅当仍是同一会话时应用结果
    if (currentSession.value && currentSession.value.id === sid) {
      await syncMessages()
    }
  } catch (e) {
    ElMessage.warning('开场白生成失败，可直接开始对话')
  } finally {
    greetingLoading.value = false
  }
}

// ==================== 工具 ====================
/**
 * 滚动到底：DOM 操作归 DialogueStream（flowRef 已随模板搬走）。
 * 这里保留拆分前的 nextTick 时机——DOM 更新完成后再转给子组件实例，否则拿到的是旧高度。
 */
function scrollBottom() {
  nextTick(() => {
    if (streamRef.value) streamRef.value.scrollToBottom()
  })
}

/** 输入框自适应高度：DOM 操作归 DialogueComposer（taRef 已随模板搬走）。 */
function autoResize() {
  if (composerRef.value) composerRef.value.autoResize()
}

// ==================== 生命周期 ====================
onMounted(() => {
  // V2.0：窄屏档位改为订阅外壳 shellMode（见上方 watch），不再各自 matchMedia 野断点
  loadSessions()
  loadCharacters()
})
// 卸载断流已随流式状态机搬进 useDialogueStream（它内部注册唯一的 onBeforeUnmount）
</script>

<style scoped>
/* 对谈页：三栏聊天专注布局（高度取外壳内容区 100%；宽度令牌 --page-aside-w / --page-info-w） */
.dialogue-page {
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  margin: 0 auto;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.dialogue-body {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  gap: 12px;
}

/* 中栏 */
.dlg-main {
  flex: 1;
  min-width: 0;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* ===== Hero 空态 ===== */
.dlg-hero {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  overflow-y: auto;
}
/* 内层块用次级表面色 + 无阴影：外层 .dlg-main 已是 12px 圆角卡片，
   内层再叠一张同色带阴影的卡会变成「卡片套卡片」（规范 §4：内层用更小圆角形成层级差，禁止大圆角堆叠） */
.dlg-hero-card {
  width: 100%;
  max-width: 520px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 12px;
  padding: 24px 20px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 8px);
  background: var(--bg-layer-2);
}
.dlg-hero-art {
  width: 52px;
  height: 52px;
  border-radius: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--accent-soft);
  color: var(--accent-text);
}
.dlg-hero-title {
  font-size: 1.22rem;
  font-weight: 700;
  color: var(--text-primary);
  margin: 0;
}
.dlg-hero-sub {
  max-width: 460px;
  color: var(--text-secondary);
  font-size: 0.82rem;
  line-height: 1.8;
  margin: 0;
}
.dlg-hero-facts {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px 14px;
  margin: 2px 0;
}
.dlg-fact {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 0.74rem;
  color: var(--text-tertiary);
}
.dlg-hero-cta {
  margin-top: 2px;
}
.dlg-hero-chars {
  width: 100%;
  margin-top: 8px;
  padding-top: 14px;
  border-top: 1px dashed var(--border-l1);
}
.dlg-hero-chars-label {
  font-size: 0.74rem;
  color: var(--text-tertiary);
  margin-bottom: 8px;
}
.dlg-hero-chars-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 8px;
}
.dlg-hero-char {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px 5px 6px;
  border-radius: 999px;
  cursor: pointer;
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  font-size: 0.8rem;
  color: var(--text-primary);
  transition: all 0.15s var(--dsw-ease);
}
.dlg-hero-char:hover {
  border-color: var(--accent-border);
  background: var(--accent-softer);
  color: var(--accent-text);
}
.dlg-hero-avatar {
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: 0.66rem;
  flex-shrink: 0;
}

/* 窄屏遮罩 */
.dlg-scrim {
  position: absolute;
  inset: 0;
  z-index: calc(var(--z-drawer, 40) - 1);
  background: var(--bg-mask);
  border-radius: var(--radius-lg);
}

/* 新建提示 */
.dlg-create-tip {
  font-size: 0.74rem;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border-radius: 8px;
  padding: 8px 12px;
  line-height: 1.6;
}

/* ============================================================
   P1-3 响应式三档
   ≥1280px：会话列表 + 聊天 + 上下文 三栏并置
   1024~1279px：上下文栏改为覆盖式抽屉（表头「详情」开关）
   <1024px：会话列表也改为覆盖式抽屉（表头「会话列表」开关）
   说明：只重定位两个子组件的根元素（Vue 会把父作用域 id 加到子组件根节点上），
   内部样式不受影响。
   ============================================================ */
.dialogue-body.is-narrow > .dialogue-context,
.dialogue-body.is-very-narrow > .dialogue-context {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  z-index: var(--z-drawer, 40);
  width: min(360px, 88%);
  box-shadow: var(--shadow-lv3);
  transform: translateX(calc(100% + 16px));
  transition: transform 0.22s var(--dsw-ease);
}
.dialogue-body.is-narrow > .dialogue-context.is-open,
.dialogue-body.is-very-narrow > .dialogue-context.is-open {
  transform: none;
}

.dialogue-body.is-very-narrow > .dialogue-session-list {
  position: absolute;
  top: 0;
  left: 0;
  bottom: 0;
  z-index: var(--z-drawer, 40);
  width: min(300px, 88%);
  box-shadow: var(--shadow-lv3);
  transform: translateX(calc(-100% - 16px));
  transition: transform 0.22s var(--dsw-ease);
}
.dialogue-body.is-very-narrow > .dialogue-session-list.is-open {
  transform: none;
}
</style>
