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
 * Frozen world dialogue interface.
 *
 * Character lines, memories and world facts stay in the world language. Labels, editing
 * surfaces and notifications follow the interface language.
 */
export default {
  create: {
    title: '新建对话',
    type: '对话类型',
    single: '单聊',
    group: '群聊',
    character: '对话角色',
    characterPlaceholder: '选择角色（世界将冻结于当前时刻）',
    location: '场景地点',
    locationPlaceholder: '选择群聊地点（同地点角色自动在场）',
    locationAuto: '自动（在场最多的地点）',
    titleLabel: '标题',
    titlePlaceholder: '留空自动生成',
    warning:
      '创建即进入聊天模式：世界冻结并快照当前时刻，聊天期间零推进；点「恢复世界」会切回世界模式（冻结期间的时间不补推）。',
    groupHint: '群聊默认成员 = 冻结时刻同地点在场的角色，可换场/拉人。',
    createAndStart: '创建并开始'
  },
  rename: {
    title: '重命名对话'
  },
  common: {
    character: '角色',
    group: '群聊',
    groupInitial: '群',
    greeting: '开场白',
    untitled: '未命名对话',
    untitledChat: '未命名对谈',
    messageCount: '共 {count} 条'
  },
  session: {
    title: '对话',
    searchPlaceholder: '搜索标题 / 角色名 / 地点',
    emptyTitle: '还没有对话',
    noMatchTitle: '没有匹配的会话',
    branchCount: '{count} 分支',
    newGroup: '新建群聊',
    newBranchFor: '与{name}新建分支会话',
    close: '关闭会话'
  },
  header: {
    sessions: '会话列表',
    groupSummary: '群聊 · {location}',
    withCharacter: '与 {name}',
    frozenTitle: '冻结游戏秒：{second}',
    frozenAt: '世界已静止于 {time}',
    groupGreeting: '群聊开场',
    consolidateTitle: '沉淀：把本次对话写成关系与角色记忆（先出确认卡片）',
    consolidate: '沉淀',
    detailsTitle: '对谈详情（角色档案 / 关系 / 世界书）',
    details: '详情'
  },
  message: {
    alternate: '备选 {number}',
    swipeTooltip: '换一条（轮换备选回复）',
    swipe: '换一条',
    rewriteTooltip: '重写这条回复（其后消息作废并重新生成）',
    rewrite: '重写',
    groupRewriteTooltip: '群聊暂不支持重写：一轮回复包含多位角色，重写需整轮重来（单聊可用）',
    groupRewrite: '群聊暂不支持重写',
    editTooltip: '编辑这条发言（其后消息作废）',
    edit: '编辑',
    copyTooltip: '复制内容',
    copy: '复制',
    deleteTooltip: '删除这条发言（连同其后所有消息）',
    delete: '删除',
    copied: '已复制',
    copyFailed: '复制失败'
  },
  context: {
    guide: {
      title: '还没有选中对谈',
      lead: '选中后这里会显示角色的',
      profile: '档案',
      afterProfile: '、',
      relation: '你与他的关系',
      afterRelation: '，以及会注入对话的',
      worldbook: '世界书',
      conjunction: '与',
      authorNote: '作者注释',
      tail: '。'
    },
    frozen: {
      title: '冻结时刻',
      state: '世界已静止',
      noSnapshot: '（无冻结快照 · 实时读取）',
      live: '（实时读取）',
      hint: '聊天模式期间世界零推进；「恢复世界」即切回世界模式，冻结期间的时间不补推。',
      resumeTitle: '切回世界模式并解冻；本次对谈的冻结快照不变',
      resume: '恢复世界（切回世界模式）'
    },
    relation: {
      title: '与我的关系',
      affinity: '好感',
      trust: '信任',
      noGroupRelation: '群聊会话没有单角色关系；切换单聊会话后可查看与编辑。',
      hint: '关系设定会作为「你与他的过往/身份/态度」注入对话，影响角色对你的称呼与分寸。',
      note: '备注：{note}',
      recent: '近况：{summary}',
      empty: '暂无关系设定（缺省按「{stage} / 0 / 0」注入）。点上方「编辑」配置与{name}的关系。',
      profileLink: '在设置中编辑完整档案 →'
    },
    card: {
      title: '角色卡',
      groupNotice: '群聊会话没有单一角色档案；切到单聊会话即可查看该角色的 11 维档案。',
      missing: '该角色尚未生成角色档案（11 维），可到「角色」页生成。',
      hint: '角色的 11 维设定，对谈时作为人格与说话方式来源注入。',
      missingText: '档案文本缺失，可打开完整档案查看原始内容。',
      viewFull: '查看完整档案（11 维）',
      dialogTitle: '角色档案 · {name}',
      loadFailed: '角色档案未生成或加载失败'
    },
    identity: {
      name: '姓名',
      gender: '性别',
      birth: '出生',
      class: '阶层',
      livelihood: '谋生',
      reputation: '声望'
    },
    worldbook: {
      title: '世界书',
      count: '{count} 条',
      hint: '关键词命中最近消息时，自动把对应片段注入角色的背景知识（让角色「记得」这些设定）。',
      empty: '暂无条目。例如关键词「灵脉」+ 片段「灵脉是村中灵气的源头」，聊到灵脉时角色就会知道这件事。',
      emptyContent: '（空片段）',
      more: '更多操作',
      editTitle: '编辑世界书条目',
      addTitle: '添加世界书条目',
      keyword: '触发关键词（命中最近消息正文即注入）',
      keywordPlaceholder: '例如：灵脉 / 云来茶馆 / 掌门',
      content: '知识片段（注入内容，标注〔来源〕）',
      contentPlaceholder: '例如：灵脉是村中灵气的源头，靠近它修行事半功倍',
      enabled: '启用',
      priority: '优先级（同轮多条命中时升序注入）'
    },
    note: {
      title: '作者注释',
      set: '已设置',
      unset: '未设置',
      hint: '一段常驻提示，按你设定的位置与频率注入对话，用来引导氛围或剧情走向。',
      empty: '未设置。例如「本次对话氛围偏轻松，多用闲谈口吻」。',
      meta: '位置：{position} · 频率：每 {count} 条',
      summary: '超窗摘要（水位 {watermark} / 窗口 {window}）：{summary}',
      editTitle: '作者注释 · 编辑',
      content: '常驻提示（留空=清除，不再注入）',
      contentPlaceholder: '例如：本次对话氛围偏轻松，多用闲谈口吻',
      depth: '位置（深度）',
      frequency: '频率（每 N 条消息注入）',
      tip: '位置/频率对齐 SillyTavern Author\'s Note：深度控制注入在上下文的位置，频率控制每隔 N 条消息注入一次。'
    },
    depth: {
      systemStart: 'system 最前',
      systemEnd: 'system 末尾',
      dynamicStart: '动态段首',
      option0: '0 · system 最前',
      option1: '1 · system 末尾（默认）',
      option2: '2 · 动态段首'
    },
    usage: {
      title: '上下文用量',
      hint: '估算本轮发给模型的上下文规模（含摘要、世界书、作者注释）。',
      line: '{count} 条 · ≈{tokens} token',
      messagesLabel: '会话消息',
      messagesValue: '{count} 条',
      charsLabel: '正文字符',
      charsValue: '{count} 字',
      tokensLabel: '估算 token',
      tokensValue: '≈ {count}',
      summaryLabel: '其中摘要',
      summaryValue: '{count} 字',
      worldbookLabel: '其中世界书',
      worldbookValue: '{count} 字',
      authorNoteLabel: '其中作者注释',
      authorNoteValue: '{count} 字',
      note: '估算口径：CJK≈0.55 token/字 + ASCII≈0.28 + 单词开销；真实用量见用量日志（dialogue_chat）。'
    },
    relationEdit: {
      title: '与「{name}」的关系 · 编辑',
      pastLabel: '过往（你们之间发生过什么）',
      pastPlaceholder: '例如：幼时在村中相识',
      identityLabel: '身份关系（你们是什么关系）',
      identityPlaceholder: '例如：青梅竹马 / 旅伴',
      attitudeLabel: '他对你的态度（基线）',
      attitudePlaceholder: '例如：亲近而克制，愿意为你破例',
      stage: '关系阶段',
      noteLabel: '备注',
      notePlaceholder: '选填',
      tip: '设定注入对谈上下文的关系段；好感/信任/阶段为基线，沉淀（M6）前由你设定。'
    },
    stages: {
      stranger: '陌生',
      acquaintance: '相识',
      familiar: '相熟',
      close: '熟络',
      intimate: '亲密',
      confidant: '知己'
    },
    setting: {
      past: '过往：{value}',
      identity: '身份关系：{value}',
      attitude: '态度：{value}',
      separator: '；'
    },
    saveFailed: '保存失败，请稍后重试',
    deleteWorldbook: {
      title: '删除世界书条目',
      message: '删除世界书条目「{keyword}」？'
    },
    toast: {
      relationSaved: '关系已保存，将注入后续对谈上下文',
      worldbookUpdated: '世界书条目已更新',
      worldbookAdded: '世界书条目已添加',
      worldbookToggleFailed: '切换失败',
      worldbookDeleted: '已删除',
      worldbookDeleteFailed: '删除失败',
      noteSaved: '作者注释已保存，将按位置/频率注入上下文'
    }
  },
  composer: {
    opening: '开场白生成中…',
    typing: '角色正在输入…',
    countHint: '{count} 字 · Enter 发送 · Shift+Enter 换行',
    sendHint: 'Enter 发送 · Shift+Enter 换行',
    stopTitle: '停止生成（不保留半截回复）',
    stop: '停止',
    sendTitle: '发送 (Enter)',
    placeholderOpening: '开场白生成中…',
    placeholderTyping: '角色正在思考…',
    placeholderIdle: '输入消息…'
  },
  consolidate: {
    title: '沉淀确认',
    loading: '正在分析对话，抽取关系变化与记忆要点…',
    introLead: '将把本次对话',
    introBold: '沉淀',
    introTail:
      '为：角色对你的关系变化（好感/信任/阶段/状态摘要）+ 角色记住的 与你的活动（NPC 记忆）。玩家侧不写任何记忆，也不会写世界事件/编年史（零 OOC）。 世界保持冻结，沉淀只影响后续对谈。',
    empty: 'AI 判定本次对话暂无值得沉淀的变化，可继续聊一聊再试。',
    affinity: '好感',
    trust: '信任',
    stage: '关系阶段：',
    unchanged: '保持现状',
    stageFrom: '（由「{stage}」）',
    summary: '状态摘要',
    note: '备注',
    memory: 'NPC 记忆',
    confirm: '确认沉淀'
  },
  stream: {
    groupEmpty: '开始群聊吧。在场角色会接话：有人开口，也有人只是听着。',
    singleEmpty: '开始与 {name} 对话吧。世界停在此刻。',
    generateGroupGreeting: '生成群聊开场',
    generateGreeting: '生成开场白',
    groupTyping: '角色们正在接话…',
    characterThinking: '角色思考中…',
    elapsedMinutesSeconds: '{minutes} 分 {seconds} 秒',
    elapsedSeconds: '{seconds} 秒',
    noResponse: '本轮没有角色回应，请重试',
    generateFailed: '生成失败，请重试'
  },
  resume: {
    title: '恢复世界',
    message: '恢复世界会切回世界模式，世界时间从冻结处继续推进（本次对谈的冻结快照不变）。',
    confirm: '恢复并切回世界'
  },
  close: {
    title: '关闭对谈',
    message: '关闭对谈「{title}」？历史保留可查阅；世界保持暂停，可在本页或沙盘手动恢复。'
  },
  deleteMessage: {
    title: '删除消息',
    assistantPrompt: '删除这条回复（连同其后所有消息）？',
    userPrompt: '删除这条发言（连同其后所有消息）？'
  },
  group: {
    locationIdTitle: '场景地点 ID：{id}',
    noLocation: '未选地点',
    changeScene: '换场',
    emptyMembers: '暂无成员，请先换场或拉人',
    manualSourceTitle: '拉人加入（换场保留）',
    presentSourceTitle: '同地点在场（换场重算）',
    manualSourceShort: '拉',
    presentSourceShort: '在',
    removeMember: '移除成员',
    invite: '拉人',
    changeSceneTitle: '换场（重算在场成员）',
    changeSceneHint: '换场后：同地点在场角色重新入群；拉人加入的成员保留。',
    changeScenePlaceholder: '选择新地点（留空自动选在场最多的地点）',
    confirmSceneChange: '确认换场',
    inviteTitle: '拉人入群',
    invitePlaceholder: '选择要拉入的角色',
    characterGroup: '角色',
    residentGroup: '居民',
    inviteAction: '拉入',
    toast: {
      sceneChanged: '已换场，在场成员已更新',
      sceneFailed: '换场失败',
      invited: '已拉入群聊',
      inviteFailed: '拉人失败',
      removeFailed: '移除失败'
    }
  },
  toast: {
    sessionsLoadFailed: '对谈会话加载失败',
    createdGroup: '群聊已创建：已进入聊天模式，世界冻结于当前时刻',
    createdSingle: '对谈已创建：已进入聊天模式，世界冻结于当前时刻',
    createFailed: '创建失败',
    renameFailed: '重命名失败',
    closeFailed: '关闭失败',
    editFailed: '编辑失败',
    deleteFailed: '删除失败',
    swipeFailed: '换一条失败',
    consolidateAnalyzed: '沉淀分析失败，请稍后重试',
    consolidateFailed: '沉淀失败，请稍后重试',
    consolidateDone: '已沉淀 {count} 位角色的关系与记忆{version}',
    consolidateVersion: '（关系版本 v{version}）',
    messagesLoadFailed: '消息加载失败',
    greetingFailed: '开场白生成失败，可直接开始对话'
  }
}
