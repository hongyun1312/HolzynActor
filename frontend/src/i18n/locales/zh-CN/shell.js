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
 * Shell vocabulary: topbar, sidebar, drawers, command palette, onboarding.
 *
 * Navigation entry labels are not here; they live in nav.js so the navigation
 * model stays the single owner of its own wording.
 */
export default {
  mode: {
    currentHint: '当前：{name}（{desc}）· 点击切换运行模式',
    customized: '自定义',
    customizedHint: '底层开关已偏离预设：{deviations}',
    head: '运行模式',
    currentTag: '当前',
    deviationFoot: '偏离预设：{deviations}',
    none: '无',
    unavailable: '该模式暂不可进入',
    thawTitle: '确认解冻世界',
    thawMessage: '切回世界模式会把世界时间从冻结处恢复运行（冻结期间的时间不补推）。',
    thawConfirm: '解冻并切换',
    thawCancel: '留在聊天模式'
  },
  navigate: {
    devLocked: '开发者模式未解锁：设置 → 更新与版本 → 连点版本号 5 次',
    worldOpenFailed: '打开世界失败：{message}',
    worldOpenHint: '请先在世界画廊里打开它',
    modeSwitched: '已切换到{mode}',
    modeSwitchFailed: '切换运行模式失败：{message}',
    retryLater: '请稍后重试',
    pageUnavailable: '当前运行模式下这个页面不可用，已回到可用的入口',
    switchPrompt: '{consequence}要现在切换吗？',
    switchTitle: '切换到{name}',
    switchConfirm: '切换并进入',
    switchCancel: '留在当前模式',
    chatConsequence: '切到聊天模式会冻结世界时间：世界停止推进，只保留与角色的对话。',
    sentenceEnd: '。',
    routeLoadFailed: '页面加载失败：{message}',
    reloadPrompt: '未知错误，请刷新重试'
  },
  sidebar: {
    title: '导航',
    expand: '展开侧栏（Ctrl+B）',
    collapse: '收起侧栏（Ctrl+B）',
    resize: '拖拽调整侧栏宽度（双击恢复默认）',
    characters: '{count} 角色',
    copyLink: '已复制链接',
    copyFailed: '当前环境不允许写剪贴板，请手动复制地址栏'
  },
  context: {
    openNewTab: '在新标签页打开',
    copyLink: '复制直达链接',
    replayTour: '重看界面导览'
  },
  projectStatus: {
    draft: '草稿',
    generated: '已生成角色卡',
    running: '进行中'
  },
  locale: {
    label: '语言',
    switched: '已切换到{language}'
  },
  topbar: {
    backToLibrary: '返回世界画廊',
    expandSidebar: '展开侧栏（Ctrl+B）',
    collapseSidebar: '收起侧栏（Ctrl+B）',
    switchWorld: '切换世界',
    worldFallback: '世界',
    recentWorlds: '最近世界',
    noOtherWorlds: '暂无其它世界',
    backToGallery: '返回世界画廊…',
    searchHint: '搜索与命令（Ctrl+K）',
    searchPlaceholder: '搜索页面、角色、记忆与命令',
    withHotkey: '{name}（{hotkey}）',
    console: '控制台'
  },
  more: {
    trigger: '更多：面板、AI 运行、帮助与设置',
    group: {
      panels: '面板',
      runtime: '运行',
      settings: '设置',
      support: '帮助'
    }
  },
  aiRuntime: {
    window: { w30: '30 分钟', w360: '6 小时', w1440: '24 小时', w10080: '7 天' },
    noScene: '未标注场景',
    unknown: '未知',
    unknownError: '未知错误',
    degraded: '统计查询失败（后端已降级返回空窗口）',
    metric: {
      inFlight: '推理中',
      failed: '失败',
      calls: '{window}调用',
      token: 'Token',
      cache: '缓存命中',
      latency: '均值 / P95'
    },
    degradedWarn: '暂时读不到运行状态（后端未就绪或统计查询降级）。恢复后会自动刷新。',
    traceOffBefore: 'AI 调用留痕未开启，此处看不到调用统计（开启',
    traceOffAfter: '后生效）。世界仍在正常运行。',
    taskCenter: 'AI 任务中心',
    refresh: '刷新',
    sampledBefore: '窗口内调用数超过扫描上限，以上统计基于',
    sampledStrong: '最近 20000 次调用样本',
    sampledAfter: '（不是窗口全量）。',
    tab: {
      recent: '最近调用',
      failures: '失败',
      failuresCount: '失败 ({n})',
      scenes: '场景分布'
    },
    emptyRecent: '窗口内没有调用记录。',
    emptyFailures: '窗口内没有失败调用。',
    character: '角色 #{id}',
    cacheHit: '缓存命中',
    noErrorInfo: '无错误信息（可到调试台看该次调用详情）',
    failuresHint:
      '失败调用不会中断世界：决策链在 AI 失败时回退程序化路径（fail-open）。需要排查细节请到调试台 AI Trace。',
    scenesHint:
      '场景分布反映「这一段时间角色们在忙什么」。AI 成本不作为本项目约束，调用的多少只用于观测世界是否在真实地运转。',
    sceneCount: '{n} 次',
    sceneFailed: ' · 失败 {n}',
    goUsage: '前往 AI 用量',
    goDebug: '打开调试台',
    windowText: '近 {n} 分钟',
    tokenTenThousand: '{v} 万',
    neverUpdated: '尚未刷新',
    updatedAt: '{time} 更新',
    readFailed: '读取失败：{error}'
  },
  aiStatus: {
    success: '成功',
    failed: '失败',
    timeout: '超时',
    degraded: '降级',
    running: '推理中',
    pending: '排队中',
    streaming: '流式输出'
  },
  scene: {
    dialog: '对话',
    group_chat: '群聊',
    action: '行动',
    action_gen: '决策行动',
    perception: '感知',
    reflection: '反思',
    interrupt_probe: '打断判定',
    decision_sample: '决策模型 判定',
    card_gen: '角色卡生成',
    fill_b: '档案补全',
    worldgen: '世界观生成',
    embedding: '向量化',
    macro: '宏观推演',
    knowledge_bridge: '知识桥接',
    proactive_retrieval: '主动检索',
    self_efficacy_update: '能力自评',
    muse_strategy_check: '策略复核',
    world_outlook: '世界预测',
    self_check: '自省校验'
  },
  workspace: {
    resizeHint: '拖拽调整左侧面板宽度（双击恢复默认）',
    expand: '展开「{title}」',
    collapse: '折叠「{title}」',
    close: '关闭「{title}」'
  },
  runtime: {
    running: '运行中',
    paused: '已暂停',
    stopped: '已停止',
    blocked: '未就绪',
    idle: '未开始',
    start: '开始推进',
    pause: '暂停',
    advance: '推进一轮',
    advanceHint: '只推进一轮：走完当前这一拍后停下（与「开始推进」的持续运行不同）',
    pausedTitle: '世界时间已暂停：角色不会自主推进',
    runningTitle: '世界正在推进：角色会按自己的日程行动',
    stoppedTitle: '世界运行已关闭：引擎完全不推进本项目',
    startTitle: '世界运行已关闭：点击开启世界运行（引擎恢复推进本项目）',
    resumeTitle: '让角色重新开始自主行动（恢复推进）',
    pauseTitle: '停下世界时间：角色立即停止自主推进'
  },
  updateBanner: {
    available: '发现新版本 v{version} · 真实世界再进化',
    ready: '新版 v{version} 已就绪，真实世界再进化',
    portable: '发现新版本 v{version} · 前往下载页更新',
    later: '稍后'
  },
  modeSwitch: {
    failed: '切换运行模式失败：{error}',
    retry: '请稍后重试'
  },
  window: {
    minimize: '最小化',
    minimizeLabel: '最小化窗口',
    maximize: '最大化',
    maximizeLabel: '最大化窗口',
    restore: '向下还原',
    restoreLabel: '向下还原窗口',
    close: '关闭（可在「设置 → 更新与版本」改为直接退出程序）',
    closeLabel: '关闭窗口'
  },
  tour: {
    skip: '跳过',
    prev: '上一步',
    next: '下一步',
    start: '开始使用',
    steps: {
      sidebar: {
        title: '域侧栏：按功能域分区',
        desc: '导航不再是一长串平铺项，而是按「世界 / 人物 / 档案 / 设置」四个域分组。点击组名可折叠；侧栏右缘可拖拽调宽，宽度会被记住。'
      },
      pinned: {
        title: '主工作区固定在顶部',
        desc: '「世界地图」与「对话」是浮生界面最高频的两个入口，固定在侧栏最上方，任何页面都能一键回到。'
      },
      mode: {
        title: '运行模式：世界 / 聊天',
        desc: '顶部切换世界与聊天模式'
      },
      topbar: {
        title: '顶栏右侧：只有两个常驻入口',
        desc: '更多与应用菜单。低频的东西都在「更多」里，顶栏不再是一排认不出的图标。'
      },
      search: {
        title: '命令面板（Ctrl + K）',
        desc: '记不住页面在哪就用它：输入「角色」「密度」「主题」等关键词，直接跳到页面或执行动作。'
      },
      more: {
        title: '更多：低频操作收在一处',
        desc: '面板抽屉、AI 运行状态、帮助与快捷键、外观与设置都在这里。弹出的面板一次只开一个，再点一次关闭，想让面板常驻就点面板头部的钥匙图标。'
      }
    }
  },
  contextDrawer: {
    title: '详情',
    close: '关闭（Esc）',
    empty: '未选择对象'
  },
  quickNav: {
    tip: '提示：等长的面板都可用面板头部的「钥匙图标」固定为常驻，固定后不会被 Esc 或点击空白关闭。',
    dialogueName: '对谈',
    dialogueDesc: '与角色对谈 · 世界静止',
    workspaceName: '主工作区',
    workspaceDesc: '世界地图与对话',
    fallbackName: '快捷入口'
  },
  drawer: {
    pin: '固定常驻（不参与互斥、不被 Esc 与点空白关闭）',
    unpin: '取消固定（恢复为自动关闭）',
    close: '关闭'
  },
  help: {
    title: '快速上手',
    tutorial: '新手上手教程',
    replayTour: '重看界面导览',
    appearance: '界面与布局设置',
    tutorialTip:
      '「新手上手教程」按「它是什么 → 怎么跑起来 → 六个域 → 怎么互动 → 怎么看它是否在跑」六章走一遍，每章都带直达入口；「界面导览」则是跟着高亮走的 6 步，解释界面为什么长这样。',
    panelTip:
      '侧栏负责「去哪一页」，顶栏「更多」里是面板抽屉与开关。面板头部的钥匙图标可把面板固定为常驻——固定后不会被 Esc 或点击空白关闭。'
  },
  shortcutGroup: {
    global: '全局',
    chat: '对话页'
  },
  shortcuts: {
    command: { title: '命令面板', desc: '搜索页面、动作与命令', when: '任意页面' },
    help: { title: '快捷键速查', desc: '打开 / 关闭本面板', when: '不在输入框内' },
    sidebar: { title: '收起 / 展开侧栏', desc: '窄屏下为滑入 / 滑出', when: '任意页面' },
    theme: { title: '浅色 / 深色主题', desc: '与设置里的主题切换等效', when: '任意页面' },
    density: { title: '循环信息密度', desc: '紧凑 → 舒适 → 宽松', when: '任意页面' },
    escape: { title: '逐层关闭', desc: '命令面板 → 右键菜单 → 未固定面板（固定的不关）', when: '任意页面' },
    domain: { title: '跳到第 N 个功能域', desc: '世界 / 人物 / 档案 / 设置', when: '项目空间内' },
    tour: { title: '重看界面导览', desc: '新布局上手引导', when: '任意页面' },
    assistant: { title: '项目级 AI 助手', desc: '唤起 / 收起世界讲解助手', when: '项目空间内' },
    chatSend: { title: '发送消息', desc: '输入框聚焦时，Shift+Enter 换行', when: '对话页输入框' },
    chatRegen: { title: '重新生成', desc: '对最后一条 AI 回复', when: '对话页' },
    chatContinue: { title: '续写', desc: '让角色继续往下写', when: '对话页' },
    chatJump: { title: '跳到上下文分隔行 / 底部', desc: '长对话快速定位', when: '对话页' },
    chatEdit: { title: '编辑最后一条消息', desc: '输入框为空时，Ctrl+↑ 仅最后一条用户消息', when: '对话页输入框为空' }
  },
  palette: {
    title: '命令面板',
    placeholder: '输入以搜索页面、动作与命令…',
    searching: '正在搜索角色 / 地点 / 事件 / 知识…',
    empty: '没有匹配的命令与结果。',
    emptyHint: '试试「世界」「角色」「密度」「主题」。',
    searchError: '搜索服务暂不可用（仍可使用上方命令）',
    move: '选择',
    run: '执行',
    close: '关闭',
    count: '{n} 条命令',
    results: '{n} 条结果',
    other: '其它',
    searchGroup: '搜索 · {label}',
    untitled: '（无标题）'
  },
  density: {
    compact: { name: '紧凑', desc: '行高最小、留白最少' },
    cozy: { name: '舒适', desc: '默认档位，密度与呼吸感平衡' },
    comfortable: { name: '宽松', desc: '留白充足，长时间阅读更轻松' }
  },
  content: {
    centered: { name: '居中列', desc: '内容限宽居中，长文更易读' },
    wide: { name: '全宽', desc: '内容铺满可用宽度，表格与图谱更实用' }
  },
  theme: {
    system: { name: '跟随系统', desc: '与操作系统的深浅设置同步' },
    light: { name: '浅色', desc: '始终使用浅色界面' },
    dark: { name: '深色', desc: '始终使用深色界面' }
  },
  projectLayout: {
    backToGallery: '返回画廊',
    saving: '正在保存世界…',
    savingHint: '世界库压盘、镜像同步、摘要回写，完成后回到世界画廊',
    closeError: '关闭世界时出错，已返回世界画廊：{error}'
  },
  appMenu: {
    trigger: '应用菜单：关于 · 设置 · 更新',
    groupApp: '应用',
    groupWorkspace: '工作区',
    footerLocal: '本地应用 · 数据存于本机',
    slogan: '让世界像真人一样生活',
    localEdition: '单机本地版',
    aboutDesc: 'AI 世界模拟引擎 · 全境众生 · 浮生',
    envDesktop: '桌面版',
    envWeb: 'Web 版',
    navOverview: '项目总览',
    navNewProject: '新建项目',
    about: { label: '关于 Holzyn', hint: '版本与版权信息' },
    update: { label: '更新与版本', hint: '检查更新 · 数据备份' },
    settings: { label: '偏好设置', hint: '主题 · 云间列车 · 引擎' }
  },
  command: {
    group: {
      navigate: '导航',
      ui: '界面',
      help: '帮助',
      panel: '面板'
    },
    gotoDomain: '前往「{name}」域首项',
    openPalette: '打开命令面板',
    switchToWorld: '切换世界模式（世界继续推进）',
    switchToChat: '切换聊天模式（世界停在此刻）',
    expandSidebar: '展开侧栏',
    collapseSidebar: '收起侧栏',
    toggleTheme: '切换浅色 / 深色主题',
    density: '信息密度：{name}',
    resetWidth: '侧栏宽度恢复默认',
    replayTour: '重看界面导览',
    openTutorial: '打开新手上手教程',
    openDrawer: '打开「{title}」面板',
    refreshAi: '刷新 AI 运行状态',
    kw: {
      palette: '命令,搜索',
      interface: '世界模式,聊天模式,模式,切换,冻结',
      sidebar: '侧栏,折叠',
      theme: '主题,深色,浅色',
      density: '密度',
      width: '宽度,重置',
      tour: '导览,教程',
      tutorial: '教程,新手,入门,怎么用,上手',
      drawer: '面板',
      aiRuntime: 'ai,状态'
    }
  }
}
