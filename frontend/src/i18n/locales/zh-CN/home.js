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
 * World home, map and roleplay surfaces.
 *
 * World content such as names, places, thoughts and dialogue is data. Only chrome,
 * labels and fixed notices live here.
 */
export default {
  topbar: {
    realtimeInactive: '实时决策未激活：世界暂停',
    realtimeActive: '实时决策已激活（{parts}）：世界持续推进',
    realtimeManual: '手动常开',
    realtimeSandbox: '世界运行中',
    realtimeEvolution: '演化进行中'
  },
  vitals: {
    population: { label: '人口', unit: '口', hint: '当前世界总人口' },
    grainPrice: { label: '粮价', unit: '文/石', hint: '粮食市价，越高越紧张' },
    grievance: { label: '民怨', unit: '/100', hint: '0–100，超过 60 会开始影响秩序' },
    cast: { label: '角色', unit: '人', hint: '这个世界里活着并有档案的角色数' }
  },
  strip: {
    noResidents: '还没有人住进来',
    stopped: '世界运行已关闭',
    paused: '已暂停 · 用上方按钮继续',
    running: '世界正在推进'
  },
  pause: {
    stoppedHint: '世界运行已关闭，点上方「开启世界运行」',
    quietHint: '世界安静着，推进一轮就能看到角色动起来'
  },
  dock: {
    openLive: '查看世界直播',
    live: '直播 ›',
    cast: '角色',
    openCast: '打开角色名单',
    world: '世界',
    openWorld: '打开世界演化与宏观',
    intervene: '干预',
    openIntervene: '插话 / 触发行动 / 注入事件',
    close: '关闭',
    worldHint: '宏观、组织与动态'
  },
  nextMove: {
    init: {
      kicker: '还没搭完',
      title: '这个世界还差点东西才能自己转起来',
      next: '下一步：{label}',
      required: '{next}（还有 {count} 个必需步骤）',
      fallback: '还有步骤没完成',
      primary: '接着搭完'
    },
    emptyCast: {
      kicker: '还没人',
      title: '镇上还没有人住进来',
      detail: '先有角色，才有他们的日子可看。',
      primary: '让这里有人'
    },
    stopped: {
      kicker: '停着',
      title: '这个世界此刻是停的',
      detail: '打开推进，角色才会自己过日子；关掉时只有你能让它动。',
      primary: '打开推进'
    },
    paused: {
      kicker: '暂停中',
      title: '时间停在这一刻',
      detail: '继续推进，外面的日子会接着走。',
      primary: '继续推进'
    },
    steady: {
      kicker: '在运转',
      title: '现在可以做什么',
      detail: '世界在你自己不在的时候也会往前走，挑一样看。',
      chipLive: '看今天发生了什么',
      chipChat: '找个人说句话',
      chipCharacter: '挑一个人过完这一天'
    },
    dismiss: '先不看'
  },
  daily: {
    eyebrow: '日常 · 今日',
    framePending: '今天的世界帧还没生成',
    weatherUnknown: '天气未知',
    residents: '{count} 人在册',
    resume: '继续过日子',
    pause: '暂停',
    advance: '推进一刻',
    storyTitle: '最近一天的故事',
    storyExpand: '展开全文',
    storyCollapse: '收起',
    storyUnavailable: '故事暂时读不到',
    storyEmpty: '故事将在日界生成。',
    storyThreads: '看线索',
    hooksTitle: '未了之事',
    dayLabel: '第 {day} 日',
    mainLine: '主线 · {title}',
    stakes: '今日悬念 · {stakes}',
    stakesBoth: '{intent}（难处：{obstacle}）',
    today: '今天',
    feedCount: '{count} 条',
    feedEmpty: '今天还没有什么动静。世界推进一点，或者去找个人说说话。',
    sourceAi: '叙事导演',
    sourceTemplate: '模板兜底',
    links: {
      chat: '去说话',
      characters: '看人物',
      timeline: '翻时间线',
      topology: '看关系'
    }
  },
  activity: {
    title: '角色活动流',
    filters: {
      all: '全部',
      special: '特殊',
      showAllTitle: '显示全部角色',
      showSpecialTitle: '只看特殊 NPC'
    },
    searchPlaceholder: '搜索角色 / 行动',
    specialGroup: '特殊 NPC',
    crowdGroup: '普通人群',
    urgent: '有紧急需求',
    askAbout: '问问助手：讲这个角色的情况',
    emptyNoMatchTitle: '无匹配的角色',
    emptyNoMatchHint: '换个关键字试试',
    emptyTitle: '暂无角色状态',
    emptyHint: '去「角色 / 普通人群」页创建后回到本页观察',
    deselect: '取消选中',
    emotion: '情绪：{emotion}',
    intensity: '强度 {value}',
    health: '健康：{value}',
    needs: {
      hunger: '饥饿',
      bladder: '如厕',
      energy: '精力',
      mood: '心情',
      health: '健康',
      tooltip: '{label} {value}',
      noData: '无需求数据'
    },
    talkPlaceholder: '对 TA 说一句话…',
    talk: '插话',
    triggerAction: '触发行动',
    crowdNoAction: '人群无行动触发',
    ask: '问问助手',
    worldIntervene: '世界干预',
    eventPlaceholder: '向世界注入一条事件…',
    inject: '注入',
    selectHint: '选中一位角色可单独干预',
    move: {
      idle: '空闲',
      walking: '移动中',
      acting: '行动中',
      talking: '交谈中',
      resting: '歇息中'
    },
    emotionValues: {
      calm: '平静',
      happy: '高兴',
      angry: '愤怒',
      sad: '悲伤',
      fearful: '恐惧',
      surprised: '惊讶',
      disgusted: '厌恶'
    }
  },
  evolution: {
    aiBusy: 'AI 推理中（{count}）',
    aiIdle: 'AI 空闲',
    aiMeta: '近 {window} 分钟 {total} 次 · 失败 {failed}',
    aiHint: 'AI 运行状态：{state}；近 {window} 分钟 {total} 次调用，失败 {failed} 次',
    aiHintBusy: '{count} 推理中',
    aiHintIdle: '空闲',
    macroTitle: '宏观社会',
    grainPrice: '粮价',
    grievance: '民怨',
    harvest: '收成',
    settled: '按世界日结算',
    settledHint: '粮价 / 民怨 / 人口按世界日结算（每日 00:05）一次，日内不随行动变化',
    uninitialized: '未初始化',
    curveEmpty: '暂无曲线数据（世界模拟推进后每日快照产生）',
    orgTitle: '组织与涌现',
    orgSummary: '{groups} 个组织 · {events} 条涌现',
    mesoTitle: '中观组织',
    emergenceTitle: '二阶涌现',
    groupImpact: '影响 {influence} · {count} 人',
    feedTitle: '世界动态',
    feedCount: '{count} 条',
    clear: '清空',
    feedEmpty: '世界推进时，角色做了什么、遇见了谁，会一条条出现在这里',
    showFewer: '只看最近几条',
    showAll: '查看全部 {count} 条',
    groupTypes: {
      family: '宗族',
      sect: '门派',
      guild: '行会',
      community: '结社',
      adhoc: '自发'
    },
    chart: {
      grainPrice: '粮价',
      grievance: '民怨',
      market: '市场'
    },
    seasons: {
      spring: '春季',
      summer: '夏季',
      autumn: '秋季',
      winter: '冬季'
    }
  },
  hud: {
    you: '你',
    notLanded: '还没落地',
    bag: '身上 {count} 件',
    destination: '去哪儿',
    walk: '走过去',
    speakPlaceholder: '在这里说一句话',
    speak: '说',
    companionPlaceholder: '带谁一起走',
    bringCompanion: '带上她',
    companionFallback: '她',
    companionNotLanded: '未落地',
    sendBack: '让她回去',
    leaveWorld: '离开这个世界',
    enterWorld: '进入这个世界',
    collapse: '收起',
    namePlaceholder: '你的名字（可空）',
    enter: '进入',
    autoLeaveHint: '离开页面五分钟后自动离场，世界照常推进。',
    companionFollowed: '{name}跟上来了',
    companionReturned: '{name}回去了，她还会记得这里',
    entered: '你进来了',
    left: '你已经离开了。世界还在继续。',
    movedTo: '你走到了{place}',
    heard: '{names}听见了',
    unheard: '这句话落在了空处',
    timedOut: '太久没动，你已经被算作离开了',
    retryLater: '请稍后重试',
    errors: {
      bringFailed: '带不进来：{message}',
      returnFailed: '回不去：{message}',
      enterFailed: '进不去：{message}',
      leaveFailed: '离场失败：{message}',
      moveFailed: '去不了：{message}',
      speakFailed: '说不出口：{message}'
    }
  },
  roleplay: {
    title: '对戏 / 演绎',
    sessions: '演化会话',
    start: '开始演化',
    fallbackTitle: '演化',
    meta: '{mode} · {count} 人 · 第 {day} 日',
    dayFormat: '第 {day} 日',
    delete: '删除',
    emptyTitle: '暂无演化会话',
    emptyHint: '「开始演化」新建一场（手动选角或 AI 自动选角）',
    participants: '参与者（{count}）',
    joinPlaceholder: '+ 加入',
    streamEmpty: '选择一场演化并「开始播放」查看实时对戏流',
    dialogTitle: '开始演化',
    form: {
      mode: '模式',
      manual: '手动选角',
      ai: 'AI 自动选角',
      characters: '参与角色',
      charactersPlaceholder: '选择参与角色',
      scene: '场景',
      scenePlaceholder: '（可选）选择场景',
      background: '背景',
      backgroundPlaceholder: '（可选）描述这场演绎的背景',
      cancel: '取消',
      start: '开始'
    },
    buttons: {
      play: '开始播放',
      stop: '停止播放',
      finish: '结束归档'
    },
    unknownCharacter: '角色',
    unknownSpeaker: '？',
    schedule: '「{name}」想{kind}（欲望 {desire}）：{reason}',
    scheduleAction: '行动',
    scheduleReply: '接话',
    messages: {
      loadFailed: '加载演化失败',
      selectCharacter: '手动模式请至少选择 1 位参与角色',
      started: '演化「{title}」已开始',
      startFailed: '开始失败',
      finished: '场景只剩 1 人，演化已自动收尾并归档（参与者获得角色级记忆）',
      playbackFailed: '演化播放失败，请重试',
      stopped: '已停止播放，演化保持进行中（可随时再次「开始播放」）',
      joined: '角色已加入',
      joinFailed: '加入失败',
      left: '角色已退场',
      leaveFailed: '退场失败',
      finishConfirm: '确认结束这场演化并归档为事件？参与者将获得该事件的角色级记忆（仅当事人知晓）。',
      finishTitle: '结束确认',
      archived: '已归档：{title}（{count} 条角色级记忆，仅当事人）',
      archiveFailed: '归档失败',
      deleteConfirm: '确认删除演化会话「{title}」？相关参与者与轮次消息将一并删除（已归档事件保留在时间线）。',
      deleteTitle: '删除确认',
      deleted: '演化会话已删除',
      deleteFailed: '删除失败'
    }
  },
  intervene: {
    title: '世界干预',
    character: '角色干预',
    selectCharacter: '选择角色',
    special: '特殊',
    sayPlaceholder: '对 TA 说一句话…',
    interject: '插话',
    triggerAction: '触发行动',
    crowdNoAction: '人群无行动触发',
    eventTitle: '世界事件注入',
    eventPlaceholder: '向世界注入一条事件…',
    injectEvent: '注入事件',
    clockTitle: '时钟干预',
    resume: '继续',
    pause: '暂停',
    advance: '推进一轮',
    hint: '时钟干预与顶栏同步（世界时钟权威在后端 actor_world_clock）。'
  },
  map: {
    mapNameFallback: '未命名之地',
    unknownPlace: '未知之地',
    unknownLocation: '未知位置',
    residence: '住所',
    roadFallback: '道路',
    buildingFallback: '建筑',
    regionFallback: '区域',
    floors: '{count} 层',
    sizeMeters: '{width}×{height} 米',
    buildings: '{count} 栋',
    roads: '{count} 条路',
    profileAi: 'AI 档案',
    profileBuiltin: '内置档案',
    generating: '正在生成地图',
    preparing: '准备中…',
    emptyTitle: '这张地图还没生成过',
    emptyDesc:
      '新的地图管线会先读世界观，再生成地形、建筑类型、路网，最后把房子按地块摆上去。整个过程约 1~5 分钟（后台跑，可离开本页）。',
    generate: '生成地图',
    loading: '正在载入地图…',
    webglFailed: 'WebGL 初始化失败（浏览器不支持或显卡驱动异常）：{message}',
    ambient: {
      tide: '潮·{tide}'
    },
    toolbar: {
      zoomIn: '放大',
      zoomOut: '缩小',
      fitSettlement: '对准聚落（双击地图同效）',
      fitMap: '看全图',
      layers: '图层显示',
      layersTitle: '图层',
      layersShort: '图',
      more: '更多地图操作',
      regenerate: '换一个种子重生成',
      edit: '布局编辑（拖动建筑）',
      exitEdit: '退出布局编辑'
    },
    layers: {
      base: '写实底图',
      roads: '道路',
      features: '建筑与地类',
      characters: '角色'
    },
    selection: {
      belongs: '属 {code}',
      kinds: {
        building: '建筑',
        field: '农田',
        forest: '林地',
        plaza: '广场',
        pier: '码头',
        bridge: '桥',
        wall: '院墙',
        fallback: '要素'
      },
      categories: {
        residential: '民居',
        shop: '商铺',
        workshop: '工坊',
        public: '公共',
        production: '生产',
        waterworks: '水工',
        natural: '自然',
        landmark: '地标',
        store: '店铺',
        farm: '农田',
        road: '道路',
        other: '其他'
      }
    },
    layout: {
      title: '布局编辑',
      changes: '{count} 处改动',
      rotateCcw: '逆时针 15°',
      rotateCw: '顺时针 15°',
      reset: '放回原位',
      hint: '点一栋房子选中它，拖动即可改位置',
      save: '保存',
      saveWithCount: '保存 {count} 项',
      cancel: '取消',
      tip: '位置吸附 0.5 米、朝向吸附 15°；保存时服务端会复校验并整批生效。',
      errorLine: '{code}：{reason}'
    },
    legend: {
      title: '图例',
      debugTitle: '调试 · 道路等级',
      selectAll: '全选',
      selectNone: '全不选',
      debugNote: '仅调试用：不影响生成数据，只改画布上的道路图层',
      grade: '等级 {grade}',
      activity: {
        work: '干活',
        meal: '吃饭',
        errand: '跑腿',
        chat: '闲聊',
        chores: '家务',
        sleep: '睡觉（屋里）'
      }
    },
    labels: {
      roads: '道路',
      buildings: '建筑',
      homes: '住所',
      names: '姓名',
      namesTitle: '显示角色姓名（特殊角色常显；此处可全关）',
      namesOn: '已显示角色姓名',
      namesOff: '已隐藏角色姓名',
      zoomIn: '放大',
      zoomOut: '缩小',
      resetView: '复位',
      resetViewTitle: '复位视图（双击地图同效）',
      special: '特殊',
      crowd: '人群',
      home: '住所',
      scrollHint: '滚轮缩放 · 拖拽平移',
      gotIt: '知道了',
      thought: '想法：{text}',
      moving: '移动中'
    },
    errors: {
      loadFailed: '地图数据加载失败',
      noChanges: '没有改动',
      saved: '已保存 {count} 处改动',
      rejected: '保存被拒绝：逐条原因见下',
      saveFailed: '保存失败',
      generateFailed: '生成请求失败',
      bundleFailed: '地图已生成，但载入渲染包失败',
      generationFailed: '地图生成失败'
    }
  },
  assistant: {
    aboutCharacter: '讲讲{name}（{ref}）现在的情况'
  },
  actions: {
    manualActionReason: '从世界地图手动触发'
  },
  location: {
    nearby: '在场 {count} 人',
    homes: '住所 {count} 间',
    placements: '摆放 {count} 处',
    nearbyNpc: '在场 NPC'
  },
  status: {
    mapErrorTitle: '世界地图加载失败',
    mapErrorDesc: '暂时无法获取世界地图，请检查网络后重试。',
    reload: '重新加载',
    uninitTitle: '世界尚未初始化',
    uninitDesc: '还没有生成世界地图与角色场景。初始化后，角色才会在这片大地上生活、移动。',
    goInit: '去初始化'
  },
  weather: {
    unknown: '天气未知',
    regionMain: '主区域',
    condition: {
      sunny: '晴',
      rainy: '雨',
      snowy: '雪',
      overcast: '阴'
    }
  },
  toast: {
    clockFailed: '时钟操作失败',
    operationFailed: '操作失败',
    advanceFailed: '推进失败',
    rateSet: '速率已设为 ×{rate}',
    rateFailed: '速率设置失败',
    talkSent: '插话已发送',
    talkFailed: '插话失败',
    actionTriggered: '已触发 {name} 的行动（{status}）',
    actionFailed: '触发行动失败',
    eventInjected: '事件 #{id} 已注入世界',
    eventInjectFailed: '事件注入失败',
    rtToggleFailed: '实时决策开关操作失败',
    worldRunningOn: '世界运行已开启',
    worldRunningOff: '世界运行已关闭',
    worldRunningStarted: '世界运行已开启：世界开始推进',
    weatherSwitched: '天气已切换为「{condition}」',
    weatherFailed: '天气切换失败',
    sandboxLoadFailed: '加载沙盘失败',
    streamGaveUp: '沙盘实时连接重试达上限，请刷新页面重连'
  },
  feed: {
    youSaidTo: '你对{name}说：{content}',
    actionTriggered: '{name} 触发行动（{status}）',
    injectedEvent: '事件已注入：{content}',
    worldRunningOn: '世界运行已开启（常驻自转）',
    worldRunningOff: '世界运行已关闭（引擎不再推进）',
    worldRunningStarted: '世界运行已开启：世界开始推进',
    advancedOneRound: '推进一轮（{hours} 游戏小时）',
    weatherSwitched: '天气已切换为「{condition}」',
    realtimeStarted: '世界已开始运行',
    realtimeManualOn: '手动常开：世界持续推进',
    realtimeManualOff: '手动关闭：仅页面打开时世界推进'
  }
}
