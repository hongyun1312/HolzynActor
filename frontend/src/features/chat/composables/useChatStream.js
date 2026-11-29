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
 * 对话页会话与流式状态（R6-A4 施工图 §4.4.2，从 ChatView.vue 纯提取）。
 * <p>职责：会话列表 / 当前会话 / 历史消息加载，NPC 内群围观订阅（订阅型），发送与生成流
 * （生成型 SSE）、生成计时与中断；另含头部实时世界时钟与 30s 轮询、新建/编辑场景弹窗共用的
 * 所在地候选。会话/群聊/归档等纯判定函数一并在此导出，避免子组件各写一份。</p>
 * <p>滚动定位归 ChatMessageStream.vue 所有（模板 ref + scrollTop/scrollHeight 都在子组件里），
 * 本模块只在原本调用「滚动到底」的同一位置回调 {@code options.scrollToBottom}。</p>
 * <p>生命周期一对一集中在本模块：onMounted 加载会话 + 世界时钟并启动 30s 轮询；
 * onBeforeUnmount 关闭生成流 + 围观订阅 + 时钟轮询。父组件不得再建第二个订阅点或定时器。</p>
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  fetchConversations,
  fetchMessages,
  sendMessage,
  fetchCharacters,
  conversationStreamUrl,
  conversationLiveStreamUrl,
  fetchOrdinaryNpcs,
  fetchWorldClock,
  fetchWorldSetting,
  fetchWorldLocations
} from '@/shared/api'
import { createGeneration, createSubscription, SSE_EVENTS } from '@/shared/sse/sseClient'

/** 是否群聊会话 */
export function isGroup(c) {
  return c && c.mode === 'group'
}

/** 是否 NPC 内群会话（conversation_type=npc_group， 自主对话承载会话） */
export function isNpcGroup(c) {
  return c && c.conversationType === 'npc_group'
}

/** NPC 内群地点名（优先会话 location，回退标题去「 · NPC 内群」后缀） */
export function npcGroupLocation(c) {
  if (!c) return ''
  if (c.location) return c.location
  const t = c.title || ''
  return t.replace(/\s*·\s*NPC 内群\s*$/, '').trim() || ''
}

/** NPC 内群是否已归档（收尾关闭，下次触发重新建会话） */
export function isArchived(c) {
  return c && c.status === 'archived'
}

/** NPC 内群玩家是否已参与（发过消息即参与，player_participated_at 非空） */
export function isPlayerParticipated(c) {
  return c && !!c.playerParticipatedAt
}

/** 会话时间显示 */
export function convTime(t) {
  if (!t) return ''
  return String(t).slice(0, 16).replace('T', ' ')
}

/**
 * 对话页会话 / 流式状态。
 *
 * @param {number} projectId 项目 ID
 * @param {{ scrollToBottom?: () => void, onConversationOpened?: (conv: object) => void, onGenerationSettled?: () => void }} [options]
 *        scrollToBottom：滚动到底（ChatMessageStream.vue 通过 defineExpose 提供）；
 *        onConversationOpened：切换会话后加载右栏角色信息（右栏状态仍在父组件）；
 *        onGenerationSettled：一轮生成完成 3s 后刷新记忆（父组件持有 currentRole / memories）
 */
export function useChatStream(projectId, options = {}) {
  const { scrollToBottom = () => {}, onConversationOpened = () => {}, onGenerationSettled = () => {} } = options

  const conversations = ref([])
  const currentConv = ref(null)
  const messages = ref([])
  const characters = ref([])
  // B5（普通 NPC 参与通道）：普通 NPC 列表（可与特殊角色并列创建单聊/群聊）
  const npcs = ref([])
  const input = ref('')
  const streaming = ref(false)
  // ：生成流统一客户端（对话 SSE，生成型：断线不重连）+ NPC 内群围观订阅（订阅型：自动重连）
  let genClient = null
  let liveSub = null
  const liveWatching = ref(false)
  const liveConnected = ref(false)
  // 生成中计时（DSH TurnStatus：15s 后显示耗时）
  let streamStartAt = null
  const elapsedSec = ref(0)
  let streamTimer = null
  // 群聊指定发言人（可选，空 = AI 调度）
  const forceSpeaker = ref(null)
  // 单聊本地流式占位
  let aiMsg = null
  // 世界时钟：当前项目游戏时刻与推进控制
  const worldClock = ref(null)
  // （B2）：对话头部世界时间实时随时钟刷新——优先显示世界时钟实时时间，回退会话快照
  const liveGameTimeText = computed(() => worldClock.value?.gameTimeText || currentConv.value?.gameTimeText || '')
  // ：世界时钟轮询定时器（实时刷新头部时间，默认每 30 秒）
  let clockTimer = null
  // 对话所在地候选（从世界观地理文本启发式提取；新建/编辑场景弹窗共享同一份）
  const locationOptions = ref([])

  /**
   * 消息归属角色名（按当前会话成员解析：memberName 优先[含普通居民快照]，回退特殊角色表）。
   * <p>修：历史消息/围观消息加载时若 characterId 存在需要显示角色名——此前引用未定义的
   * memberNameOfMsg 会导致整批消息加载失败（catch 吞掉显示「加载消息失败」）。</p>
   */
  function memberNameOfMsg(cid) {
    if (cid == null) return null
    const ms = (currentConv.value && currentConv.value.members) || []
    const m = ms.find((x) => x.characterId === cid)
    if (m && m.memberName) return m.memberName
    return charName(cid)
  }

  /** 角色名（按 ID 从角色列表解析） */
  function charName(cid) {
    const ch = characters.value.find((x) => x.id === cid)
    return ch ? ch.name : null
  }

  /** 加载会话列表与角色（恢复群聊：不再过滤 group 会话；B5：一并加载普通 NPC 供创建会话选择） */
  async function loadAll() {
    try {
      conversations.value = await fetchConversations(projectId)
      characters.value = await fetchCharacters(projectId)
      try {
        const npcPage = await fetchOrdinaryNpcs(projectId, { page: 1, size: 200 })
        npcs.value = npcPage.list || []
      } catch (_) {
        npcs.value = []
      }
      // 首屏不留空态：没有选中会话就直接打开最近活跃的那一条。
      // 服务端按 updatedAt 倒序返回，[0] 即「最后有动静的会话」——NPC 自发群聊会自动进入实时围观，
      // 玩家一进「对话」页就能看到世界里正在发生的对话，而不是一片空白。
      if (!currentConv.value && conversations.value.length) {
        await switchConv(conversations.value[0])
      }
    } catch (e) {
      ElMessage.error(e.message || '加载失败')
    }
  }

  /** 只刷新会话列表（删除/新建会话后由父组件调用，与原 removeConv 的刷新口径一致） */
  async function reloadConversations() {
    conversations.value = await fetchConversations(projectId)
  }

  /** 加载当前会话历史消息 */
  async function loadMessages() {
    if (!currentConv.value) {
      messages.value = []
      return
    }
    try {
      const list = await fetchMessages(currentConv.value.id)
      messages.value = list.map((m) => ({
        ...m,
        characterName: m.characterId ? memberNameOfMsg(m.characterId) : null,
        _key: `h${m.id}`
      }))
    } catch (e) {
      ElMessage.error(e.message || '加载消息失败')
    }
  }

  /** 切换会话并加载历史（：NPC 内群打开实时围观订阅，其余会话关闭订阅） */
  async function switchConv(c) {
    closeStream()
    closeLiveStream()
    forceSpeaker.value = null
    currentConv.value = c
    await loadMessages()
    onConversationOpened(c)
    scrollToBottom()
    if (isNpcGroup(c)) openLiveStream()
  }

  /**
   * 打开 NPC 内群实时围观订阅：订阅型长连接（15s 心跳），断线自动重连（指数退避）。
   * 后端将无玩家群聊轮逐条消息实时广播（event:message 载荷自描述类型——见 handleLiveEvent；
   * 另有 connected/ping 心跳事件），玩家打开页面即可实时围观 NPC 自发对话；
   * 玩家直接发消息即插话（sendMessage 自动标记参与，NPC 正常群聊回应）。
   */
  function openLiveStream() {
    closeLiveStream()
    const conv = currentConv.value
    if (!conv || !isNpcGroup(conv)) return
    liveWatching.value = true
    liveSub = createSubscription({
      url: conversationLiveStreamUrl(conv.id),
      events: [SSE_EVENTS.ERROR, SSE_EVENTS.CONNECTED],
      heartbeatTimeoutMs: 45000, // 15s 心跳 ×3：超时视为死连自动重连
      onConnected: () => {
        liveConnected.value = true
      },
      onPing: () => {
        liveConnected.value = true
      },
      onReconnect: () => {
        liveConnected.value = false
      },
      onGiveUp: () => {
        liveConnected.value = false
      },
      onEvent: (name, d) => handleLiveEvent(name, d)
    })
  }

  /** 关闭围观订阅 */
  function closeLiveStream() {
    if (liveSub) {
      liveSub.close()
      liveSub = null
    }
    liveWatching.value = false
    liveConnected.value = false
  }

  /**
   * 围观事件分发（与后端 ConversationLiveSseHub 载荷对齐）。
   * <p><b>契约说明</b>：无玩家轮经 {@code HubSink} 广播时<b>事件名统一为 message</b>（事件名被丢弃），
   * 事件类型由载荷结构自描述：{@code {assistantMessageId, characterName, 无 content}} = 新消息开始；
   * {@code {delta, characterId}} = token 增量；{@code {assistantMessageId, content}} = 消息完成；
   * {@code {messageId, role:'system', content}} = 系统消息（退场/收尾叙述）。</p>
   */
  function handleLiveEvent(name, d) {
    if (!d || typeof d !== 'object') return
    // 系统消息（退场/收尾叙述，role=system）：居中展示，按 messageId 防重复
    if (d.role === 'system') {
      if (d.content) {
        if (!messages.value.some((m) => m._liveMsgId === d.messageId)) {
          messages.value.push({
            id: `live-sys-${d.messageId}`,
            _liveMsgId: d.messageId,
            role: 'system',
            type: d.type || 'text',
            content: d.content,
            streaming: false,
            _key: `live-sys-${d.messageId}`
          })
          scrollToBottom()
        }
      }
      return
    }
    // token 增量
    if (typeof d.delta === 'string') {
      const row = [...messages.value].reverse().find((m) => m.streaming && m.characterId === d.characterId)
      if (row) {
        row.content += d.delta
        scrollToBottom()
      }
      return
    }
    // 新消息开始（有 assistantMessageId 但尚无 content）
    if (d.assistantMessageId != null && d.content == null) {
      messages.value.push({
        id: d.assistantMessageId,
        characterId: d.characterId,
        characterName: d.characterName || memberNameOfMsg(d.characterId),
        role: 'assistant',
        type: 'text',
        content: '',
        streaming: true,
        _key: `live-s${d.assistantMessageId}`
      })
      scrollToBottom()
      return
    }
    // 消息完成（assistantMessageId + content）
    if (d.assistantMessageId != null) {
      const row = messages.value.find((m) => m.id === d.assistantMessageId)
      if (row) {
        row.streaming = false
        row.content = d.content || row.content
        scrollToBottom()
      }
      return
    }
    // 未知载荷：忽略
  }

  /** 开始生成计时（流光 + 时钟） */
  function startStreamTimer() {
    stopStreamTimer()
    streamStartAt = Date.now()
    elapsedSec.value = 0
    streamTimer = setInterval(() => {
      elapsedSec.value = Math.floor((Date.now() - streamStartAt) / 1000)
    }, 1000)
  }

  /** 停止生成计时 */
  function stopStreamTimer() {
    if (streamTimer) {
      clearInterval(streamTimer)
      streamTimer = null
    }
    streamStartAt = null
    elapsedSec.value = 0
  }

  /** 发送消息：单聊预建占位；群聊交由 SSE 动态创建多角色消息 */
  async function send() {
    const content = input.value.trim()
    if (!content || !currentConv.value || streaming.value) return
    input.value = ''
    streaming.value = true

    // 本地先推 user 消息
    const userMsg = {
      id: `u${Date.now()}`,
      role: 'user',
      type: 'text',
      content,
      streaming: false,
      _key: `u${Date.now()}`
    }
    messages.value.push(userMsg)
    scrollToBottom()

    try {
      const data = await sendMessage(currentConv.value.id, {
        content,
        forceCharacterId: isGroup(currentConv.value) ? forceSpeaker.value || undefined : undefined
      })
      if (isGroup(currentConv.value)) {
        // 群聊：不预建占位，靠 SSE message-start 动态创建
        await openStream(data.forceCharacterId || undefined)
      } else {
        aiMsg = {
          id: data.assistantMessageId,
          role: 'assistant',
          type: 'text',
          content: '',
          streaming: true,
          _key: 'ai'
        }
        messages.value.push(aiMsg)
        scrollToBottom()
        await openStream()
      }
    } catch (e) {
      streaming.value = false
      stopStreamTimer()
      ElMessage.error(e.message || '发送失败')
    }
  }

  /** 打开 SSE 流式通道（单聊/群聊共用， 统一生成型客户端：断线标记失败不重连） */
  async function openStream(forceCharacterId) {
    closeStream()
    const convId = currentConv.value && currentConv.value.id
    if (!convId) {
      // 会话尚未就绪（如创建中/未选择）：直接终止，避免请求 /api/conversations/null/stream 触发后端 400
      streaming.value = false
      ElMessage.warning('会话尚未就绪，请先创建或选择会话')
      return
    }
    streaming.value = true
    startStreamTimer()
    genClient = createGeneration({
      url: conversationStreamUrl(convId, forceCharacterId),
      events: [SSE_EVENTS.MESSAGE_START, SSE_EVENTS.TOKEN, SSE_EVENTS.DONE, SSE_EVENTS.ERROR],
      // 终止判定：单聊 done / 群聊「整轮结束」done（group=true）才是终止；单角色回复完成不算
      isTerminal: (name, d) => name === SSE_EVENTS.DONE && (!isGroup(currentConv.value) || (d && d.group === true)),
      onEvent: (name, d) => handleGenEvent(name, d),
      onDone: (finalData) => handleGenDone(finalData),
      onError: (err) => handleGenError(err)
    })
  }

  /** 生成流事件分发（message-start/token/done） */
  function handleGenEvent(name, d) {
    if (!d || typeof d !== 'object') return
    if (name === SSE_EVENTS.MESSAGE_START) {
      // 群聊：新角色消息动态创建
      messages.value.push({
        id: d.assistantMessageId,
        characterId: d.characterId,
        characterName: d.characterName || charName(d.characterId),
        role: 'assistant',
        type: 'text',
        content: '',
        streaming: true,
        _key: `s${d.assistantMessageId}`
      })
      scrollToBottom()
    } else if (name === SSE_EVENTS.TOKEN) {
      const row = isGroup(currentConv.value)
        ? [...messages.value].reverse().find((m) => m.streaming && m.characterId === d.characterId)
        : aiMsg
      if (row) {
        row.content += d.delta
        scrollToBottom()
      }
    } else if (name === SSE_EVENTS.DONE) {
      if (isGroup(currentConv.value)) {
        // 单角色回复完成（整轮结束由 isTerminal 判定走 onDone）：回填最终内容
        if (!d.group && d.characterId) {
          const row = messages.value.find((m) => m.id === d.assistantMessageId)
          if (row) {
            row.streaming = false
            row.content = d.content || row.content
          }
          scrollToBottom()
        }
      } else if (aiMsg) {
        aiMsg.streaming = false
        aiMsg.content = d.content || aiMsg.content
      }
    }
  }

  /** 生成流正常结束（单聊 done / 群聊整轮 done）：收尾 + 刷新消息 + 延迟刷新记忆 */
  async function handleGenDone(finalData) {
    const convId = currentConv.value && currentConv.value.id
    try {
      if (!isGroup(currentConv.value) && aiMsg) {
        aiMsg.streaming = false
        if (finalData && finalData.content) aiMsg.content = finalData.content
        try {
          const fresh = await fetchMessages(convId)
          const last = fresh[fresh.length - 1]
          if (last) {
            aiMsg.content = last.content || aiMsg.content
            aiMsg.id = last.id
          }
        } catch (_) {
          /* 忽略刷新失败 */
        }
        scrollToBottom()
      } else {
        await loadMessages()
      }
      // ：对话轮次完成后，后端会异步抽取长期记忆（AI 抽取约数秒后才落库），
      // 延迟刷新右栏「记忆」Tab，避免一直显示陈旧空数据（如最初的「暂无记忆」）。
      setTimeout(() => {
        onGenerationSettled()
      }, 3000)
    } finally {
      // 终止帧到达即复位 streaming：否则输入框会一直停在「角色正在思考…」的禁用态（刷新页面才恢复）
      closeStream()
    }
  }

  /** 生成流失败（后端 error 事件 / 断线 / 超时：统一分类提示，不自动重连防重复生成） */
  function handleGenError(err) {
    let msg = '对话生成失败，请重试'
    if (err && err.kind === 'event' && err.data && err.data.message) {
      msg = err.data.message
    } else if (err && err.kind === 'connection') {
      msg = '生成连接已中断，请重试'
    } else if (err && err.kind === 'timeout') {
      msg = '生成超时，请重试'
    } else if (err && err.message) {
      msg = err.message
    }
    if (!isGroup(currentConv.value) && aiMsg) {
      aiMsg.streaming = false
      aiMsg.content = aiMsg.content || msg
    }
    closeStream()
    ElMessage.error(msg)
    scrollToBottom()
  }

  /** 关闭当前生成流 */
  function closeStream() {
    if (genClient) {
      genClient.close()
      genClient = null
    }
    streaming.value = false
    stopStreamTimer()
  }

  // ==================== 世界时钟（头部实时时间 + 场景弹窗快照） ====================

  /** 加载项目世界时钟状态（创建/编辑对话场景时读取世界时间快照；同时回填头部实时时间） */
  async function loadWorldClock() {
    try {
      worldClock.value = await fetchWorldClock(projectId)
    } catch (_) {
      /* 无权限/失败时静默 */
    }
    return worldClock.value
  }

  /** 启动世界时钟轮询（头部世界时间实时刷新，每 30 秒；仅对话页打开时） */
  function startClockPolling() {
    stopClockPolling()
    clockTimer = setInterval(loadWorldClock, 30000)
  }

  /** 停止世界时钟轮询 */
  function stopClockPolling() {
    if (clockTimer) {
      clearInterval(clockTimer)
      clockTimer = null
    }
  }

  // ==================== 对话场景（所在地候选） ====================

  /**
   * 从世界观地理文本启发式提取地点候选（按换行/常见分隔符切分，去重，限长）。
   *
   * @param geography 世界观「地理/地图设定」文本
   *
   * @return 候选地点数组（≤30 条）
   */
  function parseLocationOptions(geography) {
    if (!geography) return []
    const set = new Set()
    String(geography)
      .split(/[\n\r、，,；;。.]+/)
      .forEach((s) => {
        const t = (s || '').trim()
        if (t.length >= 2 && t.length <= 24) set.add(t)
      })
    return [...set].slice(0, 30)
  }

  /** 加载对话所在地候选：地点表优先（名称列表），地点表为空时回退启发式切分；保留自由输入 */
  async function loadLocationOptions() {
    try {
      const locs = await fetchWorldLocations(projectId)
      const names = (locs || []).map((l) => l && l.name).filter(Boolean)
      if (names.length) {
        locationOptions.value = names
        return
      }
    } catch (_) {
      /* 地点表不可用则回退 */
    }
    try {
      const w = await fetchWorldSetting(projectId)
      locationOptions.value = parseLocationOptions(w?.geography)
    } catch (_) {
      locationOptions.value = []
    }
  }

  // 生命周期一对一：加载会话 + 启动时钟轮询；卸载时关闭生成流、围观订阅、时钟轮询
  onMounted(() => {
    loadAll()
    loadWorldClock()
    startClockPolling()
  })
  onBeforeUnmount(() => {
    closeStream()
    closeLiveStream()
    stopClockPolling()
  })

  return {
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
    openStream,
    closeStream,
    openLiveStream,
    closeLiveStream
  }
}
