/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * 对谈会话数据与操作状态机（R6-A4 从 DialogueView 原样抽出，纯搬迁、零行为变更）。
 *
 * <p>职责：会话列表 / 当前会话 / 消息 / 角色 / 群聊成员的数据持有，
 * 会话的增删改（新建、分支、重命名、关闭、恢复世界）、群聊场景操作（换场/拉人/移除）、
 * 消息操作（编辑/删除/换一条）与消息对齐（{@code syncMessages}）。</p>
 *
 * <p><b>为什么单独一个 composable</b>：只拆三个子组件 + 一个流式 composable 后，
 * DialogueView 仍有 762 行（门禁 &lt;600）。会话数据层与流式状态机是两组正交能力，
 * 拆开比把它们硬塞进 {@code useDialogueStream} 更诚实（本仓其它 A4 批次同样是
 * 「N 组件 + M composable」）。</p>
 *
 * <p><b>状态只有一份</b>：返回的 ref 就是拆分前 DialogueView 里的同名 ref，
 * 父组件与 {@code useDialogueStream} 共用同一批对象，不复制、不深拷贝。</p>
 */

import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  fetchDialogueSessions, createDialogueSession, renameDialogueSession, closeDialogueSession,
  fetchDialogueMessages,
  editDialogueMessage, deleteDialogueMessage, swipeDialogueMessage,
  fetchDialogueGroupMembers, inviteDialogueGroupMember, removeDialogueGroupMember,
  changeDialogueGroupLocation,
  fetchCharacters
} from '@/shared/api'
import { useModeStore } from '@/shared/store/mode'
import { useModeSwitch } from '@/shared/layout/useModeSwitch'

/**
 * @param {Object} options
 * @param {number} options.projectId 当前项目 id
 * @param {() => void} options.scrollBottom 滚动到底（父组件转给 DialogueStream）
 * @param {(session: Object) => Promise<void>} options.selectSession 父组件的会话切换编排
 *   （新建成功后复用；拆分会话数据层与流式层，避免两个 composable 互相 import）
 * @returns {Object} 会话数据 ref、计算属性与操作函数（父组件按名解构）
 */
export function useDialogueSession(options) {
  const { projectId, scrollBottom, selectSession } = options

  /** 运行模式缓存（进入对谈会把项目切到聊天模式，顶栏与侧栏都读这一份） */
  const modeStore = useModeStore()
  /** 模式切换的唯一副作用入口（恢复世界=切回世界模式并解冻，不再直接写时钟） */
  const { activate: switchOperatingMode } = useModeSwitch(() => projectId)

  // ==================== 数据 ====================
  const sessions = ref([])
  const currentSession = ref(null)
  const messages = ref([])
  const characters = ref([])
  const roleCard = ref(null)
  const groupMembers = ref([])

  /** 群聊可选地点（角色所在地点去重；换场/创建用） */
  const groupLocations = computed(() => {
    const map = new Map()
    for (const c of characters.value) {
      const key = c.locationId != null ? c.locationId : ('name:' + (c.location || ''))
      if (!c.location) continue
      if (!map.has(key)) map.set(key, { locationId: c.locationId ?? null, locationName: c.location })
    }
    return [...map.values()]
  })

  /** 全部正文累计字符（上下文用量 v1） */
  const contextChars = computed(() => messages.value.reduce((n, m) => n + (m.content ? m.content.length : 0), 0))

  // ==================== 对话框 ====================
  const createDialog = reactive({ visible: false, type: 'single', characterRef: null, locationId: null, title: '' })
  const renameDialog = reactive({ visible: false, session: null, title: '' })

  /** 会话级请求的忙碌态（新建 / 重命名 / 恢复世界） */
  const creating = ref(false)
  const renaming = ref(false)
  const resuming = ref(false)

  // ==================== 加载 ====================
  async function loadSessions() {
    try {
      sessions.value = await fetchDialogueSessions(projectId)
    } catch (e) {
      ElMessage.error(e.message || '对谈会话加载失败')
    }
  }

  async function loadCharacters() {
    try {
      characters.value = await fetchCharacters(projectId)
    } catch (_) { /* 角色列表失败不阻断对谈页 */ }
  }

  /** 消息归一化：metaJson → swipes/kind，并给稳定 _key（父组件 selectSession 复用同一实现） */
  function normalizeMessage(m) {
    let swipes = []
    let kind = null
    if (m.metaJson) {
      try {
        const meta = typeof m.metaJson === 'string' ? JSON.parse(m.metaJson) : m.metaJson
        if (Array.isArray(meta.swipes)) swipes = meta.swipes
        if (meta.kind) kind = meta.kind
      } catch (_) { /* 忽略损坏 meta */ }
    }
    return { ...m, swipes, kind, _key: `m${m.id}` }
  }

  /** 重拉当前会话消息并对齐（流式完成/停止/失败后由父组件与 composable 调用） */
  async function syncMessages() {
    if (!currentSession.value) return
    try {
      messages.value = (await fetchDialogueMessages(projectId, currentSession.value.id)).map(normalizeMessage)
      scrollBottom()
    } catch (_) { /* 重拉失败静默 */ }
  }

  // ==================== 群聊场景 ====================
  /** 群聊：重拉成员列表（换场/拉人/移除后）。 */
  async function loadGroupMembers() {
    if (!currentSession.value || currentSession.value.type !== 'group') return
    try {
      groupMembers.value = await fetchDialogueGroupMembers(projectId, currentSession.value.id)
    } catch (_) { /* 静默 */ }
  }

  /** 群聊：换场（切地点重算在场成员；manual 拉人保留）。 */
  async function changeGroupLocation(locationId) {
    const sid = currentSession.value.id
    const res = await changeDialogueGroupLocation(projectId, sid, locationId)
    if (res.session && currentSession.value && currentSession.value.id === sid) {
      currentSession.value = { ...currentSession.value, ...res.session }
    }
    groupMembers.value = res.members || []
    await loadSessions()
  }

  /** 群聊：拉人（manual 标记）。 */
  async function inviteGroupMember(characterRef) {
    groupMembers.value = await inviteDialogueGroupMember(projectId, currentSession.value.id, characterRef)
  }

  /** 群聊：移除成员（在场或拉人均可）。 */
  async function removeGroupMember(characterRef) {
    await removeDialogueGroupMember(projectId, currentSession.value.id, characterRef)
    await loadGroupMembers()
  }

  // ==================== 新建 / 重命名 / 关闭 / 恢复 ====================
  /** 快捷开始：选中角色 → 直接新建（世界冻结） */
  async function quickCreate(c) {
    createDialog.type = 'single'
    createDialog.characterRef = `npc:${c.id}`
    createDialog.locationId = null
    createDialog.title = ''
    await doCreate()
  }

  /** 会话列表「分支 +」：按该角色（或群聊）预填新建对话框——同一角色可开多个会话（分支，M6 打磨）。 */
  function openBranchCreate(g) {
    createDialog.type = g.type === 'group' ? 'group' : 'single'
    createDialog.characterRef = g.type === 'group' ? null : (g.characterRef || null)
    createDialog.locationId = null
    createDialog.title = ''
    createDialog.visible = true
  }

  async function doCreate() {
    if (creating.value) return
    if (createDialog.type === 'single' && !createDialog.characterRef) return
    creating.value = true
    try {
      const payload = {
        type: createDialog.type,
        title: createDialog.title ? createDialog.title.trim() : undefined
      }
      if (createDialog.type === 'single') {
        payload.characterRef = createDialog.characterRef
      } else {
        payload.locationId = createDialog.locationId
      }
      const s = await createDialogueSession(projectId, payload)
      // 进入对谈即进入聊天模式：刷新模式缓存，顶栏徽标与侧栏裁剪立刻跟着变
      await modeStore.load(projectId, { force: true })
      createDialog.visible = false
      createDialog.characterRef = null
      createDialog.locationId = null
      createDialog.title = ''
      await loadSessions()
      await selectSession(s)
      ElMessage.success(createDialog.type === 'group'
        ? '群聊已创建：已进入聊天模式，世界冻结于当前时刻'
        : '对谈已创建：已进入聊天模式，世界冻结于当前时刻')
    } catch (e) {
      ElMessage.error(e.message || '创建失败')
    } finally {
      creating.value = false
    }
  }

  function openRename(s) {
    renameDialog.session = s
    renameDialog.title = s.title || ''
    renameDialog.visible = true
  }

  async function doRename() {
    const s = renameDialog.session
    if (!s) return
    renaming.value = true
    try {
      const vo = await renameDialogueSession(projectId, s.id, renameDialog.title ? renameDialog.title.trim() : '')
      if (currentSession.value && currentSession.value.id === s.id) {
        currentSession.value = { ...currentSession.value, ...vo }
      }
      renameDialog.visible = false
      await loadSessions()
    } catch (e) {
      ElMessage.error(e.message || '重命名失败')
    } finally {
      renaming.value = false
    }
  }

  async function confirmClose(s) {
    try {
      await ElMessageBox.confirm(
        `关闭对谈「${s.title || '未命名对谈'}」？历史保留可查阅；世界保持暂停，可在本页或沙盘手动恢复。`,
        '关闭对谈',
        { type: 'warning' }
      )
    } catch (_) { return }
    try {
      await closeDialogueSession(projectId, s.id)
      if (currentSession.value && currentSession.value.id === s.id) {
        currentSession.value = null
        messages.value = []
        roleCard.value = null
      }
      await loadSessions()
    } catch (e) {
      ElMessage.error(e.message || '关闭失败')
    }
  }

  /**
   * 恢复世界：切回世界模式并解冻（世界时间从冻结处继续推进）。
   *
   * <p><b>为什么不直接写时钟</b>：{@code PUT /world-clock {paused:false}} 只会改一个开关，
   * 而模式仍停在聊天模式——引擎闸门照样不推进，界面却提示「世界已恢复运行」。恢复世界是
   * 一次模式切换，必须走模式这条唯一写入口，界面的徽标与运行态才不会分叉。</p>
   */
  async function resumeWorld() {
    try {
      await ElMessageBox.confirm(
        '恢复世界会切回世界模式，世界时间从冻结处继续推进（本次对谈的冻结快照不变）。',
        '恢复世界',
        { type: 'warning', confirmButtonText: '恢复并切回世界', cancelButtonText: '留在聊天模式' }
      )
    } catch (_) { return }
    resuming.value = true
    try {
      await switchOperatingMode({ mode: 'world', confirmThaw: true, source: 'page' })
    } finally {
      resuming.value = false
    }
  }

  // ==================== 消息操作 ====================
  async function editMsg(msg, content) {
    if (!currentSession.value || typeof msg.id !== 'number') return
    const idx = messages.value.findIndex(m => m.id === msg.id)
    if (idx < 0) return
    const old = messages.value[idx].content
    messages.value[idx].content = content
    messages.value.splice(idx + 1) // 本地作废后续链
    try {
      await editDialogueMessage(projectId, currentSession.value.id, msg.id, content)
      await loadSessions()
    } catch (e) {
      messages.value[idx].content = old
      ElMessage.error(e.message || '编辑失败')
    }
  }

  async function deleteMsg(msg) {
    if (!currentSession.value || typeof msg.id !== 'number') return
    try {
      await ElMessageBox.confirm(
        msg.role === 'assistant'
          ? '删除这条回复（连同其后所有消息）？'
          : '删除这条发言（连同其后所有消息）？',
        '删除消息',
        { type: 'warning' }
      )
    } catch (_) { return }
    const idx = messages.value.findIndex(m => m.id === msg.id)
    if (idx < 0) return
    messages.value.splice(idx)
    try {
      await deleteDialogueMessage(projectId, currentSession.value.id, msg.id)
      await loadSessions()
    } catch (e) {
      ElMessage.error(e.message || '删除失败')
    }
  }

  async function swipeMsg(msg) {
    if (!currentSession.value || typeof msg.id !== 'number') return
    try {
      const vo = await swipeDialogueMessage(projectId, currentSession.value.id, msg.id)
      const idx = messages.value.findIndex(m => m.id === msg.id)
      if (idx >= 0) {
        messages.value[idx].content = vo.content
        messages.value[idx].metaJson = vo.metaJson
        messages.value[idx].swipes = parseSwipes(vo.metaJson)
      }
    } catch (e) {
      ElMessage.error(e.message || '换一条失败')
    }
  }

  function parseSwipes(metaJson) {
    if (!metaJson) return []
    try {
      const meta = typeof metaJson === 'string' ? JSON.parse(metaJson) : metaJson
      return Array.isArray(meta.swipes) ? meta.swipes : []
    } catch (_) {
      return []
    }
  }

  return {
    sessions, currentSession, messages, characters, roleCard, groupMembers,
    groupLocations, contextChars,
    createDialog, renameDialog, creating, renaming, resuming,
    loadSessions, loadCharacters, normalizeMessage, syncMessages,
    changeGroupLocation, inviteGroupMember, removeGroupMember,
    quickCreate, openBranchCreate, doCreate, openRename, doRename, confirmClose, resumeWorld,
    editMsg, deleteMsg, swipeMsg
  }
}
