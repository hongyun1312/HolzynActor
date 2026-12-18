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
 * 世界内页面词汇（时钟条、时间线、世界直播、对谈首屏）。
 *
 * 按页面分组，一组对应一个自己组文的界面，方便逐页翻译与复核。单位跟着世界自己说：
 * 中文世界人口论「口」、粮价论「文/石」，英文世界必须写出来。页面标题与说明不在这里，
 * 它们来自 nav.item.*（导航模型是名称的单一来源）。
 */
export default {
  clock: {
    title: '世界时钟',
    liveOn: '实时',
    reconnecting: '重连中',
    worldRunningLabel: '世界运行',
    runningOnHint: '世界运行已开启：即使不打开页面，世界也会按流速自动推进（关闭页面也在运行）',
    runningOffHint: '世界运行已关闭：引擎完全不推进本项目（开启后自动恢复推进）',
    stateStopped: '已停止',
    statePaused: '已暂停',
    stateRunning: '运行中',
    stateHintStopped: '世界运行已关闭：引擎完全不推进本项目（点「开启世界运行」恢复常驻自转）',
    stateHintPaused: '世界时间已暂停：角色不会自主推进（点「开始推进」恢复）',
    stateHintRunning: '世界正在推进：角色会按自己的日程行动',
    realtimeOn: '实时决策已激活',
    realtimeOff: '实时决策未激活',
    stateHintJoin: '{base}；{realtime}',
    startRun: '▶ 开启世界运行',
    startRunHint: '世界运行已关闭。点击开启：引擎恢复推进本项目（同时恢复暂停）',
    resume: '▶ 开始推进',
    resumeHint: '恢复推进：世界时间从冻结处继续（常驻运行已开启）',
    pause: '⏸ 暂停',
    pauseHint: '暂停世界：世界时间临时冻结，角色停止行动（可随时恢复）',
    advance: '推进一轮',
    advanceHint: '只推进一个游戏小时（单步）；与「开始推进」的持续运行不同',
    intervene: '干预',
    interveneHint: '插话 / 触发行动 / 注入事件 / 调时钟',
    moreHint: '更多：天气 · 对戏 / 演绎 · 实时决策手动常开',
    roleplay: '对戏 / 演绎',
    realtimeManual: '实时决策·手动常开',
    weatherWith: '天气（当前 {condition}）',
    weather: '天气',
    current: '（当前）',
    rateHint: '世界时间流速：每真实小时推进多少游戏小时',
    weatherNotLoaded: '天气数据未加载',
    weatherPending: '世界还没过完第一个游戏日，天气会在第一份世界帧生成后出现',
    weatherNow: '当前天气：{detail}（区域：{region}）· 点击切换',
    mainRegion: '主区域'
  },
  timeline: {
    aiDetect: 'AI 识别事件',
    addEvent: '新增事件',
    addEventTitle: '新增事件（手动）',
    filterEvent: '世界事件',
    filterAction: '角色行动',
    filterMemory: '记忆里程碑',
    now: '现在',
    emptyTitle: '时间线上还没有节点',
    emptyDesc: '世界事件与角色行动按时间排列',
    emptyPoint1: '世界推进时自动新增',
    emptyPoint2: '可手动补录事件',
    emptyPoint3: '也可让 AI 从记忆里识别事件',
    precisionYear: '年',
    precisionMonth: '月',
    precisionDay: '日',
    groupTime: '按时间',
    groupThread: '按线索',
    dateTime: '{month}月{day}日 {hour}:{minute}',
    dayPeriod: '第 {day} 日 · {period}',
    group: {
      year: '{year}年',
      month: '{year}年{month}月',
      day: '{month}月{day}日'
    },
    threadCount: '{status} · {count} 条',
    threadStatus: {
      open: '进行中',
      escalating: '升级中',
      turning: '转向中',
      closed: '已收束',
      stalled: '停滞',
      archived: '已归档',
      fallback: '线索'
    },
    looseLabel: '零散事件',
    looseHint: '未归入线索 · {count} 条',
    shown: '已显示 {shown} / 共 {total} 条',
    loadMore: '加载更多',
    loadingMore: '加载中…',
    earliest: '已到最早一条',
    detailTitle: '事件详情',
    fieldType: '类型',
    fieldWorldTime: '世界时间',
    fieldRealTime: '现实时间',
    fieldCharacter: '所属角色',
    fieldSource: '触发来源',
    worldFallback: '世界',
    fieldTitle: '事件标题',
    fieldContent: '事件内容',
    titlePlaceholder: '如：帝国军队进驻边境',
    contentPlaceholder: '描述事件经过（含时间地点影响），将持久化到项目时间线',
    cancel: '取消',
    confirmAdd: '添加',
    label: {
      worldEvent: '世界事件',
      manualEvent: '手动事件',
      evolution: '演化归档',
      system: '系统',
      characterAction: '角色行动',
      crowdActivity: '居民活动',
      memoryMilestone: '记忆里程碑',
      npcConversation: 'NPC 自发对话',
      worldFrame: '世界帧',
      dialog: '对话',
      agreement: '约定',
      encounter: '相遇',
      worldAffair: '世界大事',
      storyBeat: '剧情推进',
      climax: '高潮兑现',
      worldActivity: '世界动态',
      manual: '手动',
      ai: 'AI 识别',
      simulation: '世界模拟',
      npcShort: 'NPC 自发',
      director: '叙事导演'
    },
    message: {
      loadFailed: '时间线加载失败',
      contentRequired: '请填写事件内容',
      defaultTitle: '项目事件',
      added: '事件已添加到时间线',
      addFailed: '添加失败',
      aiGenerated: 'AI 已生成事件：{title}',
      aiEventFallback: '世界事件',
      aiFailed: 'AI 识别失败'
    }
  },
  live: {
    connected: '实时连接中',
    disconnected: '未连接实时流（正在重试）',
    statusConnecting: '连接中',
    statusStopped: '已停止',
    rate: '世界时钟速率 ×{rate}',
    chainHint: '点击一条事件可看因果链',
    feedTitle: '此刻动态',
    feedCount: '{count} 条',
    clear: '清空',
    feedEmptyTitle: '还没有动态',
    feedEmptyDesc: '世界每一步的行动与对话',
    feedEmptyAction: '去世界地图推进世界',
    clearAction: '清空',
    actorsTitle: '角色当前行动',
    actorsEmptyTitle: '没有在场景里的角色',
    actorsEmptyDesc: '世界开始推进后这里会有内容',
    allActors: '全部角色 →',
    special: '特殊',
    noAction: '暂无行动记录',
    macroTitle: '宏观快照',
    worldGraph: '世界图谱 →',
    population: '人口',
    populationUnit: '口',
    populationHint: '宏观人口池总量',
    grainPrice: '粮价',
    grainPriceUnit: '文/石',
    marketActivity: '市集活跃度 {value}',
    marketActivityUnknown: '市集活跃度 —',
    grievance: '民怨',
    topIssue: '当前主要议题：{issue}',
    noIssue: '暂无显著议题',
    seasonHarvest: '季节 · 收成',
    seasonMissing: '世界运行满 1 天后生成',
    topFaction: '主导势力：{faction}',
    seasonSpring: '春季',
    seasonSummer: '夏季',
    seasonAutumn: '秋季',
    seasonWinter: '冬季',
    causeKicker: '因为…所以…',
    causeTitleFallback: '世界上发生了一件事',
    causeOf: '因为「{title}」',
    causeAction: '查看因果链 →',
    causeEarlier: '先前发生的事',
    collapse: '收起',
    now: '现在 {time}',
    clockTooltipPending: '正在从实时流获取世界时间…',
    clockTooltip: '{time}（世界时钟速率 ×{rate}；时间由锚点 + 速率在前端推算，每秒刷新）',
    duplicateHint: '同名且当前状态相同的 {count} 个角色（本页合并显示：{refs}）；完整名单见「普通人群」页',
    clickForChain: '点击查看这件事的因果链',
    message: {
      connecting: '正在连接世界实时流，稍后再试',
      runStarted: '世界运行已开启：世界开始推进',
      resumed: '世界已恢复推进',
      paused: '世界已暂停（时间冻结）',
      clockFailed: '时间控制失败：{message}',
      advanceFailed: '推进失败：{message}',
      streamGaveUp: '实时连接重试达上限：本页数据已停止刷新，可刷新页面重连'
    }
  },
  dialogue: {
    heroTitle: '与角色对话',
    heroDesc: '世界停在此刻。聊天期间不推进，随时可以回到世界地图继续。',
    newChat: '新建对话',
    orPick: '或直接从一位角色开始'
  }
}
