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

export default {
  side: {
    conversations: '会话',
    new: '新建',
    empty: '暂无会话',
    searchPlaceholder: '搜索会话或地点',
    noMatch: '没有匹配的会话',
    mine: '我的会话',
    unnamed: '未命名会话',
    group: '群聊',
    archived: '已归档',
    remote: '远程通讯',
    deleteTitle: '删除会话',
    npcGroups: 'NPC 内群',
    activeCount: '{count} 进行中',
    ongoing: '进行中',
    characters: '项目角色',
    noCharacters: '暂无角色',
    npcGroupSuffix: 'NPC 内群'
  },
  create: {
    titleGroup: '新建群聊会话',
    titleSingle: '新建单聊会话',
    type: '会话类型',
    single: '单聊（1 个角色）',
    group: '群聊（多角色）',
    membersGroup: '参与成员',
    member: '成员',
    selectSingle: '选择要对话的角色 / 普通居民',
    selectGroup: '选择参与群聊的成员（至少 2 个）',
    resident: '居民',
    location: '对话所在地',
    locationPlaceholder: '选择或输入地点（如：王都酒馆、学院图书馆）',
    locationTip: '留空 = 默认通过手机等远程通讯软件进行对话（非面对面），直接影响 NPC 的回答',
    time: '当前时间',
    loading: '加载中…',
    timePlaceholder: '调用世界时间',
    refresh: '刷新',
    timeTip: '调用世界时间（世界时钟），创建时快照保存，随对话注入 NPC 回答',
    title: '标题',
    titlePlaceholder: '自动生成专属标题，可手动修改',
    aiRewrite: 'AI 重写',
    titleTip: '根据 角色 + 所在地 + 世界时间 自动生成；群聊不支持单角色 AI 标题，可直接手改',
    submit: '创建并开始对话',
    roles: {
      npc: 'NPC 角色',
      resident: '普通居民'
    },
    gameTimeShort: '{month}月{day}日 {hour}时{minute}分',
    warnNoCharacters: '请先在项目设置中添加角色或普通居民',
    warnSelectGroup: '请选择参与群聊的成员',
    warnSelectMember: '请选择成员',
    warnGroupMin: '群聊至少选择 2 个成员',
    createdGroup: '群聊已创建',
    created: '会话已创建',
    failed: '创建失败',
    aiTitleGroupUnsupported: '群聊暂不支持单角色 AI 标题，可直接手动修改',
    aiTitleNeedSpecial: '请先选择特殊 NPC 角色（普通居民暂不支持 AI 标题，可手改）',
    aiTitleDone: 'AI 标题已生成',
    aiTitleFailed: 'AI 标题生成失败，已保留当前标题'
  },
  view: {
    sideTabsLabel: '会话 · 档案 · 记忆',
    tabs: {
      sessions: '会话',
      card: '角色档案',
      memory: '记忆'
    },
    groupMembers: '群聊成员',
    noCard: '该角色尚未生成 11 维档案',
    generateCard: '生成角色档案',
    selectSessionCard: '先在「会话」里选一个对话，这里会显示对方的 11 维档案',
    selectSessionMemory: '先在「会话」里选一个对话，这里会显示对方的记忆',
    noCardMemory: '该角色尚未生成角色档案（不影响长期记忆功能）',
    memoryHint: '对话后 AI 自动抽取关键事实/摘要',
    extract: '手动抽取',
    memoryEmpty: '暂无记忆，对话几轮后自动生成',
    memoryDeleteTitle: '删除该记忆',
    workingTitle: '工作记忆（L1 热缓冲）',
    workingEmpty: '暂无进行中的工作项（对话抽取草稿、行动关注点、感知快照将在会话结束后巩固为长期记忆）',
    memoryDeleteConfirmSummary: '确认删除该条摘要？删除后不再注入后续对话。',
    memoryDeleteConfirmMemory: '确认删除该条记忆？删除后不再注入后续对话。',
    deleteTitle: '删除确认',
    deleted: '已删除',
    extractDone: '抽取完成，新增 {count} 条事实',
    extractFailed: '抽取失败',
    loadMemoriesFailed: '加载记忆失败',
    advanceFailed: '自主推进失败',
    convDeleteConfirm: '确认删除会话「{title}」？相关消息将一并删除。',
    convDeleted: '会话已删除',
    cardGenerated: '角色档案已生成',
    cardEmpty: '本次未返回有效档案，可稍后重试',
    cardFailed: '角色档案生成失败',
    characterFallback: '角色{id}',
    memoryTypes: {
      summary: '摘要',
      fact: '事实',
      episode: '经历',
      reflection: '反思',
      plan: '计划',
      memory: '记忆'
    },
    workingTypes: {
      draft: '草稿',
      task: '任务',
      context: '上下文',
      perception: '感知'
    }
  },
  header: {
    titleFallback: '对话',
    locationTitle: '对话所在地（留空=通过手机等远程通讯软件对话）',
    watching: '围观中',
    reconnecting: '围观重连中…',
    archivedClosed: '已归档（收尾关闭）',
    participated: '你已参与',
    npcGroupTip: 'NPC 自发对话中 · 发送消息即可插话',
    liveTimeTitle: '当前世界时间（实时，随时钟刷新；C-15）',
    editScene: '编辑场景',
    sceneDialogTitle: '编辑对话场景',
    sceneLocationTip: '留空 = 通过手机等远程通讯软件进行对话（保存后影响后续 NPC 回答）',
    sceneTimeTip: '调用世界时间，保存后作为对话场景快照',
    saveScene: '保存场景',
    sceneSaved: '对话场景已更新，将影响后续 NPC 回答',
    saveFailed: '保存失败',
    eventDialogTitle: '注入世界事件',
    eventContent: '事件内容',
    eventPlaceholder: '描述发生了什么（时间/地点/事件/对在场角色的影响）',
    aiGenerate: 'AI 生成',
    aiGenerateTip: '开启后由 AI 按世界观模板生成事件；两者可同时（优先手填，AI 生成仅在文本为空时生效）',
    eventSubmit: '注入并触发回应',
    eventNeedInput: '请填写事件文本或开启 AI 生成',
    eventInjected: '世界事件已注入，角色开始回应…',
    eventFailed: '事件注入失败'
  },
  group: {
    speakerPlaceholder: 'AI 调度',
    speakerTitle: '指定本轮发言人（空 = AI 按发言欲望调度；普通居民由 AI 调度）',
    repliesLabel: '每轮上限',
    repliesTitle: '群聊每轮回复上限（AI 最多回复角色数）',
    worldEvent: '世界事件',
    repliesSaved: '每轮回复上限已设为 {count}',
    saveFailed: '保存失败'
  },
  composer: {
    thinkingPlaceholder: '角色正在思考…',
    inputPlaceholder: '输入消息，Enter 发送，Shift+Enter 换行',
    injectEvent: '注入世界事件',
    generating: '生成中…',
    enterToSend: 'Enter 发送',
    stop: '停止生成',
    send: '发送',
    sendTitle: '发送 (Enter)'
  },
  autoplay: {
    pill: '演出中 {turns}/{maxTurns}',
    pillTitle: '自动演出中：第 {turns}/{maxTurns} 段，点「停止」结束，也可以直接发消息接过来',
    stop: '停止',
    start: '自动演出',
    idleTitle: '给一个情景，让角色自己往下演',
    singleOnly: '自动演出仅支持单聊会话',
    dialogTitle: '开始自动演出',
    dialogTip: '给一个情景，角色会顺着它自己往下演，一句接一句，直到你点「停止」或直接发消息接过来。',
    scenarioPlaceholder: '例如：深夜，酒馆里只剩你们两人，外面下着雨。她沉默了很久，终于开口…',
    scenarioHint: '情景会作为一条「情景」消息留在对话里，也计入导出；留空则接着当前场景继续演。',
    cancel: '取消',
    startButton: '开始演出',
    started: '自动演出已开始，点「停止」随时结束',
    startFailed: '自动演出启动失败',
    stopFailed: '停止失败'
  },
  messages: {
    heroTitle: '与你的角色对话',
    heroSub: '选择一个会话，或从下方角色快捷开始',
    newConversation: '新建会话',
    startWith: '开始和 {name} 对话吧',
    characterFallback: '角色',
    scene: '情景',
    event: '世界事件',
    interrupted: '生成中断，可重试',
    stopped: '已停止',
    generating: '正在回应…',
    thinking: '正在思考…'
  },
  types: {
    narrative: '叙事',
    fact: '事实'
  },
  errors: {
    loadFailed: '加载失败',
    loadMessagesFailed: '加载消息失败',
    sendFailed: '发送失败',
    stopFailed: '停止失败',
    sessionNotReady: '会话尚未就绪，请先创建或选择会话',
    generateFailed: '对话生成失败，请重试',
    connectionLost: '连接已断开，正在等待本轮生成完成…',
    streamInterrupted: '生成连接已中断，请重试',
    timeout: '生成超时，请重试'
  }
}
