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
 * Settings vocabulary, starting with the model provider page.
 *
 * Role labels appear in chips, selects, radio groups and messages, so they are defined
 * once here and resolved through helpers in modelApiMeta.js.
 */
export default {
  general: {
    page: {
      title: '通用设置',
      descProject: '基本信息、世界时钟与数据操作',
      descGlobal: '账户、外观与界面语言'
    },
    account: {
      title: '本地账户',
      desc: '昵称、头像与角色眼中的你',
      edit: '编辑本地账户',
      dialogTitle: '编辑本地账户',
      dialogDesc: '保存后立即生效，角色下次对话就会用上'
    },
    contentLanguage: {
      title: '世界输出语言',
      desc: '这个世界生成内容所用的语言',
      label: '输出语言',
      hint: '与界面语言互不影响',
      noSetting: '这个世界还没有保存过世界观设定，语言暂不可改。',
      saved: '已切换世界输出语言，下一次生成即生效',
      failed: '切换世界输出语言失败'
    },
    appearance: {
      title: '主题与外观',
      descProject: '主题、主色与界面语言',
      descGlobal: '主题、主色与界面语言',
      language: '界面语言',
      languageHint: '全站偏好，切换后立即生效并记住选择；桌面端的托盘菜单与窗口标题同步切换。',
      mode: '深浅模式',
      modeSystem: '跟随系统',
      modeLight: '浅色',
      modeDark: '深色',
      accent: '个性化主色',
      accentCurrent: '当前主色：{color}',
      genreFollow: '世界题材换肤',
      genreCurrentApplied: '当前题材：{genre}（已自动应用题材主色）',
      genreCurrentOff: '当前题材：{genre}（未启用）',
      genreNone: '本项目暂无世界观题材',
      genreGlobal: '进入项目后按世界观题材自动换肤',
      projectAccent: '本项目主色',
      resetAccent: '重置为默认/题材色',
      projectAccentHint: '仅影响本项目的界面主色（覆盖题材联动）',
      background: '界面背景',
      bgSolid: '纯色',
      bgCloud: '云间列车',
      bgGrid: '网格方块',
      bgSolidHint: '背景为纯色（跟随深浅主题），最省性能',
      bgCloudHint: '全站动态背景：浅色=落日云间 / 深色=夜空',
      bgGridHint: '10px 网格 + 鼠标掠过留下的彩色方块（约 0.6 秒消散），方块颜色跟随当前主色',
      bgReduced: '系统已开启「减少动态效果」，方块动效已停用（静态网格线保留）',
      resolution: '背景渲染分辨率',
      resolutionHint: '{percent}%（调低可降低 GPU 负担；GPU 吃力时渲染器还会自动降低噪点细节）'
    },
    preset: {
      deepseek: 'DeepSeek 蓝',
      cyan: '星云青',
      violet: '紫罗兰',
      pink: '恋爱粉',
      rose: '玫瑰红',
      green: '竹林绿',
      teal: '都市青绿',
      amber: '历史琥珀',
      red: '悬疑暗红',
      indigo: '霓虹靛'
    },
    info: {
      title: '基本信息',
      name: '项目名称',
      code: '项目编码',
      summary: '项目概要',
      save: '保存项目信息',
      nameRequired: '项目名称不能为空',
      saved: '项目信息已保存'
    },
    clock: {
      title: '世界时钟',
      desc: '开关世界运行、调整时间流速',
      status: {
        running: { text: '运行中', desc: '世界正在按流速自动推进（关闭页面也在运行）' },
        paused: { text: '已暂停', desc: '世界时间已暂停（在世界地图页顶栏点「开始推进」恢复）' },
        stopped: { text: '已停止', desc: '世界运行已关闭：引擎完全不推进本项目' }
      },
      worldRunning: '世界运行',
      runningOn: '开启：关闭页面世界也会按流速自动推进',
      runningOff: '关闭：引擎完全不推进本项目，需重新开启',
      rate: '时间流速',
      rateHint: '×{rate}：1 真实小时推进 {rate} 个游戏小时（默认 24 = 1 真实小时推进 1 游戏日）',
      adv: '高级设置：世界时间锚点',
      advTip:
        '一般无需修改。锚点用于校准「真实时刻 ↔ 世界时间」的对应关系：修改「起始游戏时刻」会把世界时间直接拨到指定时刻。',
      anchorAt: '锚点真实时刻',
      anchorPlaceholder: '锚点时间（世界时间起算点）',
      startHour: '起始游戏时刻',
      startHourHint: '锚点对应的游戏起始小时数',
      save: '保存锚点设置',
      saved: '世界时钟锚点已保存'
    },
    engine: {
      title: '智能体运行模式',
      desc: '决定这个项目用多少 AI：运行模式管节奏，AI 强度管密度',
      runMode: '运行模式',
      current: '当前：{name}',
      aiIntensity: 'AI 强度',
      save: '保存运行模式 / AI 强度',
      mode: { minimal: '极简（省钱优先）', standard: '普通（标准）', ultimate: '极致（全量 AI）' },
      intensity: {
        programmatic: '纯规则（零 AI）',
        light: '轻 AI（预算减半）',
        full: '标准（默认）',
        max: '全 AI（叙事拉满）'
      },
      saved: '运行模式「{runMode}」· AI 强度「{intensity}」已保存'
    },
    group: {
      title: '群聊配置',
      desc: '群聊每轮回复上限（1~20）。',
      maxReplies: '每轮回复上限',
      saved: '每轮回复上限已设为 {count}'
    },
    suggestions: {
      title: '候选回复',
      desc: '角色说完一轮后，在输入框上方给出三条可接的话（推进 / 试探 / 回避），点一条即填入输入框。',
      label: '自动生成',
      on: '已开启：每轮回复后自动生成，可点「换一批」重来',
      off: '已关闭：不再自动生成，需要时点输入框上方的「帮我想想」',
      saved: '候选回复设置已保存'
    },
    backup: {
      title: '世界备份（导出 / 导入）',
      desc: '把世界打包成 .holzyn 文件，先关闭世界才能导出',
      action: '返回世界画廊'
    },
    danger: {
      title: '危险区',
      desc: '删除后这个世界的数据将无法访问',
      delete: '删除项目',
      confirm: '确认删除项目「{name}」？此操作不可恢复。',
      confirmTitle: '删除确认',
      deleted: '项目已删除'
    },
    message: {
      saveFailed: '保存失败',
      actionFailed: '操作失败',
      runningOn: '世界运行已开启：世界常驻自转',
      runningOff: '世界运行已关闭：引擎不再推进本项目',
      rateSaved: '时间流速已设为 ×{rate}'
    }
  },
  dialog: {
    title: '设置 · 全局（用户级）',
    alertTitle: '全局（用户级）设置，所有项目共享',
    alertDesc:
      '此处配置用户级 API / Prompt 默认值，并查看全部项目的 AI 用量总览；项目专属设置（基本信息 / 世界时钟 / 导入导出 / 危险区）请进入对应项目空间 → 设置 中配置。',
    close: '关闭'
  },
  apiPage: {
    title: 'API 配置',
    descProject: '按供应商填地址与 Key，再给每个供应商添加模型。',
    descGlobal: '用户级默认接口，所有项目共用。',
    projectScopeTitle: '项目级优先，未配置时回退到用户级。',
    projectScopeDesc: '标记「用户级」的供应商对所有项目生效。Key 加密存储，只显示尾 4 位。',
    globalScopeTitle: '这里是所有项目的默认接口。',
    globalScopeDesc: '项目内可单独覆盖。Key 加密存储，只显示尾 4 位。'
  },
  assistant: {
    title: '助手设置',
    desc: '项目级 AI 助手（M1+M2）：讲解项目 / 世界 / 角色 / 宏观，检索世界知识与项目文档，双模式回答（叙事 / 事实）。',
    introTitle: '项目级 AI 助手',
    introRoleLabel: '定位',
    introRole: '：世界与你之间的对话入口——既能讲解项目本身，也能讲述你所在世界正在发生的一切。',
    introEntryLabel: '入口',
    introEntry: '：右下角浮窗（可拖拽），或快捷键 {shortcut}；{esc} 收起，跨页面保持。',
    introAbilityLabel: '能力',
    introAbility: '：项目导览 · 世界状态 · 角色解读 · 宏观讲解 · 知识检索（世界知识 + 项目文档）。',
    introModeLabel: '双模式',
    introMode:
      '：默认叙事（事实为骨、文学为肉）；提问含「多少 / 数值 / 数据」等自动切严格事实模式，也可在单轮中说「用数据说话」显式切换；会话默认模式见助手侧边栏右上角徽标。',
    docsTitle: '项目文档索引（docs/ 向量检索）',
    docsDesc:
      '助手回答「项目功能 / 设计文档怎么说」时从 docs/ 目录检索：首次使用自动全量切片 + 向量化，之后按文件变更增量重建；向量供应商未配置或向量化失败时自动降级关键词检索（来源标注「检索降级」）。',
    enabled: '已启用',
    disabled: '未启用',
    docCount: '文档 {count} 篇',
    chunkCount: '切片 {count} 段',
    vectorChunks: '向量库 {count} 条',
    lastError: '最近一次索引异常：{message}',
    rebuilding: '重建中…',
    rebuild: '重建文档索引',
    toolsTitle: '对话工具（只读数据源）',
    toolsDesc: '助手工具循环可调用的数据源；全部只读，不修改任何世界状态。',
    toolsLoading: '工具清单加载中…'
  },
  appearance: {
    title: '界面与布局',
    desc: '侧栏宽度、信息密度、面板固定与导览。所有偏好保存在本地浏览器，不影响项目数据。',
    restartTour: '重看界面导览',
    reset: '恢复默认',
    sidebarTitle: '域侧栏',
    sidebarTip: '用于「去哪一页」；窄屏（<1024）会自动改为滑入式',
    sidebarWidth: '侧栏宽度',
    sidebarCollapsed: '默认折叠',
    sidebarCollapsedHint: '折叠后仅显示图标（收起 56px）',
    sidebarDrag: '允许拖拽改宽',
    sidebarDragHint: '关闭后侧栏右缘的拖拽手柄隐藏（避免误触）',
    densityTitle: '信息密度',
    densityTip: '同时影响行高、间距与内容区留白',
    contentWidth: '内容宽度',
    contentHintWide: '表格/图谱类页面更实用',
    contentHintCentered: '长文阅读更舒适（推荐）',
    drawersTitle: '面板固定',
    drawersTip: '固定后的面板常驻显示并挤压内容区，不会被 Esc 或点击空白关闭',
    drawerLeft: '左侧',
    drawerRight: '右侧',
    drawerPinned: '已常驻',
    drawerOpening: '打开中',
    drawerClose: '关闭',
    drawerOpen: '打开',
    drawerUnpin: '取消固定',
    drawerPin: '固定',
    helpTitle: '上手辅助',
    helpTip: '新布局的入口变了，这些辅助能帮你快速找回肌肉记忆',
    tourLabel: '界面导览',
    tourPlay: '播放导览',
    tourSeen: '已观看过（可随时重看）',
    tourUnseen: '尚未观看',
    hotkeyLabel: '快捷键速查',
    openHelp: '打开帮助面板',
    hotkeyList: '命令面板 Ctrl+K · 侧栏 Ctrl+B · 密度 Ctrl+Shift+D',
    drawer: {
      workspace: '主工作区',
      cast: '角色',
      mind: '记忆与知识',
      world: '世界设定',
      aiRuntime: 'AI 运行状态',
      help: '帮助与快捷键'
    }
  },
  modelApi: {
    title: '模型供应商',
    addProvider: '新增供应商',
    test: '测试连接',
    edit: '编辑',
    more: '更多操作',
    default: '默认',
    userScope: '用户级',
    disabled: '已停用',
    keyUnset: '未设置',
    keyValue: 'API Key {value}',
    modelCount: '{count} 个模型',
    setDefault: '设为默认供应商',
    deleteProvider: '删除供应商',
    expand: '展开模型',
    collapse: '收起模型',
    descProject:
      '一个供应商填一次地址与 Key，其下添加模型',
    descUser:
      '供应商是配置单位：一个供应商填一次 Base URL 与 Key，其下可添加文本 / 向量 / 决策模型并标注上下文容量。API Key 加密存储，仅显示末 4 位。',
    roleBar: {
      all: '全部模型',
      allHint: '显示所有类别的模型行',
      hint: '按类别过滤；决策模型未配置时判定层会回退到文本模型',
      only: '仅显示「{label}」，再点一次取消过滤',
      tip: '{label}：{hint}'
    },
    role: {
      text: {
        label: '文本模型',
        short: '文本',
        hint: '文本＝主 AI：对话 / 角色卡 / 行动 / 事件 / 群聊 / 生成'
      },
      embedding: {
        label: '向量模型',
        short: '向量',
        hint: '向量＝知识库 RAG 与记忆向量化（OpenAI 兼容 /embeddings）'
      },
      decision: {
        label: '决策模型',
        short: '决策',
        hint: '决策＝实时决策 / 判定类调用；未配置时自动回退到文本模型'
      }
    },
    empty: {
      title: '还没有供应商',
      desc: '供应商是配置单位：一个供应商填一次 Base URL 与 API Key，其下再挂文本 / 向量 / 决策模型。',
      action: '添加第一个供应商'
    },
    dialog: {
      addTitle: '新增供应商',
      editTitle: '编辑供应商',
      name: '名称',
      namePlaceholder: '如：DeepSeek / 智谱 / 本地网关',
      nameRequired: '请输入供应商名称',
      baseUrl: 'Base URL',
      baseUrlPlaceholder: 'OpenAI 兼容地址，如 https://api.deepseek.com/v1',
      baseUrlRequired: '请输入 Base URL',
      baseUrlHint: '同一供应商下的所有模型共用这个地址与 Key；末尾会自动去掉多余斜杠。',
      apiKey: 'API Key',
      keyKeepPlaceholder: '留空表示保持原 Key 不变',
      keyPlaceholder: '填写该供应商的 API Key',
      keyRequired: '请填写 API Key',
      stream: '流式支持',
      streamHint: '该供应商是否支持 SSE 流式输出（对话页使用）',
      remark: '备注',
      remarkPlaceholder: '用途 / 计费说明（选填）'
    },
    modelDialog: {
      addTitle: '添加模型',
      editTitle: '编辑模型',
      name: '模型名',
      namePlaceholder: '选择接口返回的模型，或直接输入模型名',
      nameHint: '「获取列表」读取该供应商接口的 /models；也可以手动输入接口未列出的模型名。',
      fetchList: '获取列表',
      role: '类别',
      nameRequired: '请选择或输入模型名',
      roleRequired: '请选择类别',
      ctx: '上下文容量',
      ctxPlaceholder: '如 128K / 1M',
      ctxHint: '留空表示未知。仅展示与记录，不参与运行时上下文裁剪——输入预算仍由各场景的 inject / budget 配置决定。',
      defaultLabel: '默认模型',
      defaultHint: '设为该类别下的默认模型',
      defaultNote: '同类别只能有一个默认；不设则自动用第一个启用的。',
      enabled: '启用',
      enabledHint: '参与运行时选择',
      enabledNote: '停用后配置保留，但不会被运行时选中。',
      remark: '备注',
      remarkPlaceholder: '如：主力对话 / 便宜快速（选填）'
    },
    table: {
      colModel: '模型',
      colRole: '类别',
      colCtx: '上下文',
      colEnabled: '启用',
      ctxPlaceholder: '如 128K',
      saving: '保存中…',
      empty: '还没有模型：点下方「获取接口模型」一次导入，或「添加模型」手动填。',
      filteredEmpty: '该供应商下没有「{label}」，点上方「全部」查看其它类别。',
      testConnection: '测试连接',
      setRoleDefault: '设为该类别默认',
      editNameRemark: '编辑名称 / 备注',
      deleteModel: '删除模型'
    },
    import: {
      title: '接口返回 {count} 个模型',
      titlePending: '接口返回 {count} 个模型，待添加 {pending}',
      hint: '· 上下文容量可填 128K / 1M，留空表示未知',
      selectAll: '全选',
      clearAll: '取消全选',
      collapse: '收起',
      addSelected: '添加所选',
      addSelectedCount: '添加所选 {count}',
      ctxPlaceholder: '上下文，如 128K',
      none: '接口返回的模型都已在下面了。'
    },
    footer: {
      fetchRemote: '获取接口模型',
      addModel: '添加模型'
    },
    message: {
      loadFailed: '加载失败',
      testOk: '连接成功（{method}，耗时 {ms}ms）',
      connectFailed: '连接失败',
      testFailed: '测试失败',
      setDefaultOk: '已将「{name}」设为默认供应商',
      setFailed: '设置失败',
      deleteProviderConfirm: '确认删除供应商「{name}」？其下 {count} 个模型会一起删除，且不可恢复。',
      deleteConfirm: '删除确认',
      deleted: '删除成功',
      deleteFailed: '删除失败',
      saveFailed: '保存失败',
      saved: '保存成功',
      providerCreated: '供应商已创建，接着添加模型',
      ctxInvalid: '上下文容量填数字即可，可用 128K / 1M 写法',
      roleDefaultOk: '「{name}」已设为{role}的默认',
      modelTestOk: '「{name}」连接成功（耗时 {ms}ms）',
      deleteModelConfirm: '确认删除模型「{name}」？',
      fetchEmpty: '该接口没有返回模型列表，可点「添加模型」手动填',
      fetchEmptyManual: '该接口没有返回模型列表，可手动输入模型名',
      fetchedCount: '已获取 {count} 个模型',
      modelAdded: '模型已添加',
      fetchAllListed: '接口返回 {count} 个模型，都已在列表里了',
      fetchSome: '接口返回 {count} 个模型，其中 {pending} 个待添加',
      fetchFailed: '获取模型列表失败',
      pickFirst: '请先勾选要添加的模型',
      ctxFormat: '「{name}」上下文容量格式不对',
      addFailed: '添加失败',
      imported: '已添加 {count} 个模型',
      importPartial: '部分未添加：{error}'
    }
  }
}
