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
 * Gallery vocabulary: the world library landing page and its dialogs.
 *
 * Card meta labels, menu entries and the confirmation messages share one namespace because they
 * all describe the same object; splitting them per component would duplicate the wording.
 */
export default {
  library: {
    title: '世界画廊',
    descActive: '打开一个世界即挂载它：同一时刻只有一个世界在运行，关闭时会把世界库压盘并回写摘要。',
    descEmpty: '每个世界都有自己的世界观、角色、时间与记忆。新建之后会自动打开它，并进入世界初始化。',
    importArchive: '导入存档',
    newWorld: '新建世界',
    apiBanner: {
      title: '还没接上模型：角色暂时只会重复简单作息，不会自己思考和行动',
      desc: '接入一个 OpenAI 兼容的模型接口后，世界才会真正运转。',
      action: '去接入模型'
    },
    empty: {
      title: '还没有世界',
      desc: '每个世界都有自己的世界观、角色、时间与记忆，互不干扰。',
      primary: '新建你的第一个世界',
      secondary: '去设置里接上模型'
    },
    section: {
      title: '全部世界',
      count: '共 {count} 个世界',
      search: '搜索世界名称…',
      empty: '没有匹配的世界'
    },
    card: {
      running: '运行中',
      characters: '{count} 角色',
      untitled: '未命名世界',
      continueInit: '继续初始化 →',
      initDegraded: '初始化完成 · 可选步骤跳过',
      initDone: '初始化完成',
      initNotStarted: '未开始初始化',
      initPending: '初始化未完成',
      initProgress: '初始化未完成 {done}/{total}',
      noSummary: '暂无描述',
      notStarted: '未开始',
      resume: '继续游戏',
      open: '打开世界',
      classify: '{genre} · {mode}'
    },
    meta: {
      gameTime: '已运行游戏天数（悬浮查看世界历时间）',
      size: '世界目录体积（含库与资源）',
      lastOpened: '最近一次打开时间',
      title: '世界设置',
      name: '世界名',
      summary: '概要',
      summaryPlaceholder: '一句话介绍这个世界'
    },
    menu: {
      init: '世界初始化…',
      rename: '世界设置（改名/概要）',
      changeCover: '更换封面…',
      uploadCover: '上传封面…',
      removeCover: '移除封面',
      manifest: '查看世界清单',
      export: '导出世界…',
      delete: '归档删除…'
    },
    manifest: {
      title: '世界清单'
    },
    delete: {
      confirm:
        '将把「{name}」的整个世界目录移入 归档目录（archive/deleted-worlds/），并从世界列表移除。数据不会被真正删除，需要时仍可从归档目录找回。',
      title: '归档删除',
      confirmButton: '归档删除'
    },
    cover: {
      confirm: '将移除「{name}」的封面，卡片改用默认背面显示。封面文件会从世界目录删除（随包导出时也不再携带）。',
      title: '移除封面',
      remove: '移除'
    },
    time: {
      neverOpened: '从未打开',
      justNow: '刚刚',
      minutesAgo: '{count} 分钟前',
      hoursAgo: '{count} 小时前',
      daysAgo: '{count} 天前'
    },
    message: {
      loadFailed: '读取世界列表失败：{error}',
      notMountable: '这个世界当前状态为「{status}」，不能打开',
      opened: '已打开「{name}」',
      openFailed: '打开失败',
      manifestFailed: '读取世界清单失败：{error}',
      deleted: '已归档删除',
      deletedWithPath: '已归档删除：{path}',
      deleteFailed: '归档删除失败：{error}',
      exportBusy: '这个世界正在运行中，请先「返回画廊」关闭后再导出',
      exporting: '正在打包「{name}」…',
      exported: '已导出 {file}（{size}）',
      exportFailed: '导出失败：{error}',
      reading: '正在读取「{file}」…',
      imported: '已导入「{name}」{conflict}：角色 {characters} 位，世界时间 {gameTime}',
      importedConflict: '（世界标识冲突，已作为新世界）',
      importNothing: '包里没有能导入的内容（{kind}）',
      importFailed: '导入失败：{error}',
      savingCover: '正在保存封面…',
      coverUpdated: '封面已更新',
      coverFailed: '上传封面失败：{error}',
      coverRemoved: '封面已移除',
      coverRemoveFailed: '移除封面失败：{error}',
      saved: '已保存',
      saveFailed: '保存失败：{error}'
    }
  },
  newWorld: {
    back: '返回世界画廊',
    breadcrumb: '新建世界',
    untitled: '未命名世界',
    stagesAria: '创建阶段',
    phase: {
      mode: { title: '世界模式', desc: '日常还是正常' },
      idea: { title: '灵感', desc: '选择一种开始方式' },
      world: { title: '世界观', desc: '确认并修改设定' },
      plan: { title: '创建', desc: '设定世界规模' },
      build: { title: '完成', desc: '生成并进入世界' }
    },
    head: {
      mode: { title: '选择世界模式', desc: '这一步定下之后不能改' },
      idea: { title: '新建世界', desc: '选一种方式开始' },
      world: { title: '确认设定', desc: '逐节修改后保存' },
      plan: { title: '世界规模', desc: '设定角色与居民数量' },
      build: { title: '世界生成', desc: '进度与日志在此页' }
    },
    tip: {
      mode: '第 1 / 5 步 · 模式创建后不可更改',
      idea: '第 2 / 5 步',
      world: '保存后仍可在世界详情修改',
      plan: '下一步开始生成',
      build: '生成中，进度与日志实时更新'
    },
    mode: {
      title: '这个世界按哪种方式运转',
      desc: '模式在创建时定下，之后不能更改：它决定有没有宏观层与势力、初始化做哪些步骤，以及你进去之后看到的是哪一套页面。',
      aria: '世界模式',
      start: '用这个模式开始',
      tipDaily: '日常：只过日子，不出现势力与宏观',
      tipNormal: '正常：整个世界都在运行',
      daily: {
        label: '日常',
        badge: '生活模拟',
        summary: '只过自己的日子：关系、谈话、营生与琐事，没有势力与宏观演化。',
        point1: '时间、天气、地点、住所照常',
        point2: '关系、对话、记忆、编年史全在',
        point3: '不生成势力、战争与政权更替'
      },
      normal: {
        label: '正常',
        badge: '全量世界',
        summary: '整个世界都在运行：势力、冲突与宏观社会演化按规则推进。',
        point1: '宏观人口/经济/文化/科技全开',
        point2: '势力与组织博弈、战争灾变',
        point3: '世界帧与图谱带宏观切面'
      }
    },
    method: {
      aria: '创建方式',
      worldgen: { name: '创意发散', desc: '写一段创意，生成完整世界观' },
      manual: { name: '手动填写', desc: '自己写七个分节' },
      file: { name: '文件解析', desc: '上传 txt / md，AI 拆成分节' },
      switchConfirm: '切换创建方式会丢掉当前未保存的世界观内容；已创建的草稿世界仍会留在画廊里，可稍后删除。',
      switchTitle: '切换创建方式',
      switchOk: '继续切换',
      switchCancel: '留在当前方式'
    },
    manual: {
      name: '世界名',
      nameTip: '画廊显示，2-{max} 字',
      namePlaceholder: '例：雾隐大陆',
      genre: '题材类型',
      genreTip: '可稍后修改',
      genreAria: '题材类型',
      summary: '一句话简介',
      summaryTip: '可留空',
      summaryPlaceholder: '一两句话说明这个世界',
      foot: '设定已想清楚时选这个',
      next: '下一步：填写世界观',
      nameRequired: '先给这个世界起个名字',
      createFailed: '创建世界失败'
    },
    meta: {
      name: '世界名',
      nameTip: '画廊卡片标题，2-{max} 字',
      namePlaceholder: '给这个世界起个名字',
      summary: '世界简介',
      summaryTip: '画廊卡片上的一两句话',
      summaryPlaceholder: '一句话说明设定与冲突',
      suggest: 'AI 起名',
      suggesting: 'AI 起名中…',
      sections: '已填写分节',
      sectionsHint: '{filled}/6 · 至少 3 个分节非空',
      section: {
        geography: '地理',
        factions: '势力',
        magicSystem: '规则',
        culture: '文化',
        history: '历史',
        freeText: '补充'
      },
      formTitle: '世界观设定',
      formDesc: '生成的内容已回填，可逐节修改',
      sectionReady: '可以保存了',
      sectionMissing: '还差 {count} 个分节',
      previous: '上一步',
      saveNext: '保存并继续',
      notCreated: '还没有创建世界，请回到第 1 阶段',
      nameFirst: '请先填写世界名',
      saved: '世界观已保存',
      saveFailed: '保存失败'
    },
    scale: {
      title: '这个世界要造多少人',
      desc: '人数越多，AI 耗时与费用越高；之后可在世界里补充。',
      cast: '核心角色',
      castHint: '主角与重要配角',
      castTip: '每位单独生成深度档案与角色卡',
      npc: '普通居民',
      npcHint: '默认与核心角色人数一致',
      npcTip: '关系网会留下空位，居民优先补位；至少 1 位',
      unit: '位',
      flow: '创建流程',
      optional: '可选',
      required: '必做',
      estimatePrefix: '预计耗时约 ',
      estimateSuffix: ' 分钟，可随时暂停。',
      foot: '进度与日志在下一页',
      start: '开始创建世界',
      notCreated: '还没有创建世界'
    },
    build: {
      resumeTitle: '上次创建停在半路',
      resumeDesc: '日志已清空，不会自动续跑。点「继续创建世界」接着生成，或重新开始一个新世界。',
      resumeAction: '重新开始一个新世界',
      restartConfirm: '会回到第 1 步重新选模式与题材；已生成的世界仍留在画廊里，可稍后继续初始化或删除。',
      restartTitle: '重新开始一个新世界',
      restartOk: '重新开始',
      restartCancel: '留在当前世界',
      restarted: '已回到起点，可以重新开始',
      eyebrow: '世界创建',
      completed: '世界已创建完成'
    },
    aside: {
      aria: '世界档案',
      current: '这个世界',
      noName: '还没有名字',
      mode: '模式',
      genre: '题材',
      sections: '分节',
      cast: '核心角色',
      npc: '普通居民',
      estimate: '预计耗时',
      pending: '待定',
      unit: '位',
      minutes: '约 {min}–{max} 分钟',
      next: '接下来'
    },
    leave: {
      title: '世界还在创建中',
      desc: '离开本页会中断后续步骤，当前这一步会在后台跑完。已生成的内容会保留。',
      stay: '留在这里',
      confirm: '离开并保留进度'
    },
    message: {
      parsed: '文件已解析，世界观已载入',
      generated: '世界观已生成并回填',
      generatedNaming: '世界观已生成，AI 起名中',
      metaGenerated: '已生成名称与简介',
      metaSuggested: '已生成建议',
      metaFailed: 'AI 起名失败，请手动填写世界名',
      metaSuggestFailed: 'AI 起名失败'
    }
  },
  console: {
    title: '运行日志',
    live: '（实时输出后端日志…）',
    copy: '复制',
    clear: '清空',
    empty: '等待后端输出日志…',
    copied: '已复制',
    copyFailed: '复制失败',
    nothing: '暂无日志可复制',
    noClipboard: '当前环境不支持剪贴板'
  },
  node: {
    pending: '等待执行',
    running: '执行中',
    succeeded: '已完成',
    failed: '失败',
    skipped: '已跳过',
    pipelineRunning: '进行中',
    pipelineWarn: '未完成',
    pipelinePending: '等待',
    retryTimes: '重试 {count} 次',
    retryTip: '该节点失败后的尝试次数'
  },
  failure: {
    title: '任务中断：以下节点执行失败',
    nodeId: '（{id}）',
    attempts: '已尝试 {count} 次',
    retry: '重试本节点',
    skip: '跳过',
    unknown: '未知错误',
    tip: '重试将重新执行该失败节点及其后续节点（已生成产物保留）；跳过将标记该节点后从下一节点继续——注意：跳过某维度后 6 维产物不完整，将无法预览 / 确认落库。'
  },
  preview: {
    title: '6 维产物预览',
    tip: '（按下方内容确认：分节写入世界观、地点按名合并入地点表，均保留历史版本）',
    refresh: '刷新预览',
    confirm: '确认落库',
    adopt: '用这份世界观继续（下一步可改）',
    adoptShort: '用这份世界观继续',
    footHint: '确认前请通读上方分节，落库后可到世界详情页继续修改。'
  },
  worldgen: {
    api: {
      title: '还没接入 AI',
      desc: '创意发散需要文本模型，接入后即可开始。',
      configure: '去配置 API',
      recheck: '我已配置'
    },
    field: {
      premiseDaily: '这是什么地方',
      premiseTipDaily: '谁在这儿过日子、靠什么营生、街坊关系如何',
      premisePlaceholderDaily:
        '例：江南水乡一个临河小镇。镇上有三户人家共一口井，李家阿婆编竹篮换米，镇口茶棚是消息集散地，河埠头天不亮就有人来洗衣取水……',
      premise: '题材创意',
      premiseTip: '一段话说明世界与冲突',
      premisePlaceholder:
        '例：灵气循雾脉流转的架空大陆，宗门垄断修炼资源，凡人在雾海中挣扎求生。帝国与宗门维持着脆弱的同盟，而雾脉正在枯竭……',
      genre: '题材类型',
      genreTip: '影响生成口径',
      genreTipDaily: '日常世界多半选「日常」或「都市」',
      genreAria: '题材类型',
      name: '世界名',
      nameTip: '{max} 字以内',
      namePlaceholder: '留空由 AI 起名',
      advanced: '高级选项',
      advancedHint: '输出语言 / 工作流模板',
      collapse: '收起',
      language: '输出语言',
      languagePlaceholder: '默认中文',
      workflow: '工作流模板',
      workflowTipDaily: '日常模式只有生活向六维',
      workflowPlaceholder: '选择生成工作流',
      workflowOption: '{name}（{count} 节点）',
      submit: '生成世界观',
      submitDaily: '生成日常世界',
      formTitleFallback: '世界观',
      draftFallback: '创意发散'
    },
    progress: {
      generating: '正在生成',
      generated: '世界观已生成',
      tokens: 'Token {input}/{output}',
      duration: '耗时 {time}',
      backToForm: '返回修改',
      nodesTitle: '生成步骤',
      nodesTip: '按顺序执行',
      pipelineTitle: '生成链路',
      pipelineTip: '按顺序自动执行',
      pipelineName: '完整项目生成',
      entering: '正在进入设定确认…',
      packing: '正在整理结果…'
    },
    status: {
      succeeded: '生成完成',
      failed: '生成中断',
      canceled: '已取消',
      running: '正在生成世界观'
    },
    pipelineStatus: {
      running: '运行中',
      done: '已完成',
      interrupted: '已中断'
    },
    pipeline: {
      step1: '世界观设定（6 维生成 + 落库）',
      step2: '核心角色生成（character 工作流）',
      step3: '故事规划（三层力学 + 风格档案）',
      step4: '世界初始化（地基 / 角色 / 居民 / 落成 / 补全）',
      step5: '世界诞生编年史记录'
    },
    message: {
      premiseRequired: '请先写下这个世界的创意',
      genreRequired: '请选择题材类型',
      workflowRequired: '请选择工作流模板',
      submitFailed: '提交失败',
      apiNeededTitle: '需要配置 AI API',
      apiNeededBody: '{message}\n\n是否现在去「设置 → API 配置」添加用户级 API？配置后可返回本页继续。',
      apiGo: '去配置 API',
      apiLater: '稍后再说',
      retryTitle: '重试本节点',
      retryConfirm: '确认重试「{label}」？\n\n将重新执行该节点及其后续节点；已生成的产物会保留。',
      retryOk: '重试',
      retryLog: '[世界观生成] 已发起重试：{label}',
      retryFailed: '重试失败',
      skipTitle: '跳过节点',
      skipConfirm: '确认跳过「{label}」？\n\n跳过的若是某个维度，产物将不完整，可能无法预览与落库。',
      skipOk: '跳过',
      skipLog: '[世界观生成] 已跳过：{label}',
      skipFailed: '跳过失败',
      previewFailed: '预览加载失败（可能因某维度被跳过而不完整）',
      confirmTitle: '确认落库',
      confirmBody:
        '确认把这套世界观写入项目「{name}」？\n\n会覆盖该项目现有世界观分节（保留历史版本），并合并 {count} 处地点。',
      confirmOk: '确认落库',
      confirmCancel: '再想想',
      confirmed: '已落库：地点新增 {count} 处',
      confirmFailed: '落库失败',
      previewNotReady: '预览尚未就绪，请稍等',
      cancel: '取消',
      pipelineDone: '完整项目已生成：世界观 + 核心角色 + 故事规划 + 居民 + 关系 + 时钟 + 知识库全部就绪',
      pipelineDoneStory:
        '完整项目已生成（故事规划未完成、不阻塞运行，可到世界详情「生成故事规划」补跑）：世界观 + 核心角色 + 居民 + 关系 + 时钟 + 知识库已就绪',
      pipelineFailedTitle: '生成中断',
      pipelineFailedBody:
        '完整项目生成中断：{message}\n\n已生成部分保留。可返回本项目空间手动补齐：\n- 角色任务（任务控制台）\n- 故事规划（世界详情「生成故事规划」）\n- 「世界初始化」按钮\n- 重试「确认落库」续跑串接',
      pipelineGo: '去项目空间',
      pipelineStay: '留在本页',
      pipelineLog: '[完整项目] 已确认落库，开始串接：角色工作流 → 故事规划 → 世界初始化 5 阶段（build 任务 #{id}）',
      pipelineInterrupted: '[完整项目] 流水线中断：{message}',
      streamStarted: '[世界观生成] 任务开始：项目「{project}」，工作流「{workflow}」（任务 #{id}）',
      streamInterrupted: '[世界观生成] 进度流中断：{message}',
      connectFailed: '连接失败',
      disconnected: '连接中断'
    }
  },
  fileParse: {
    title: '文件解析',
    desc: '上传世界观 txt / md 文件，AI 自动分段（地理/势力/规则/文化/历史/补充/角色）→ 扩写 → 建项目落库 → 角色分离入库，下方控制台实时输出后端解析日志（工作流进度）。',
    embeddedTip: '上传世界观 txt / md 文件（可多选），AI 自动分段、扩写并建库；解析完成后进入下一步改世界观。',
    choose: '选择文件',
    parse: '解析',
    startParse: '开始解析',
    expandLabel: '自动 AI 扩写不足 1500 字的分段',
    expandOn: '开启：分段后不足 1500 字将调用 AI 扩写（更耗时）',
    expandOff: '关闭（默认）：分段后原样入库，不足 1500 字的分段保留原文',
    apiTitle: '尚未配置 AI API — 解析文件需要调用 AI 能力',
    apiDesc:
      '请先添加并启用「主 AI 对话」用途的用户级 API（如 DeepSeek），配置完成后返回本页即可继续解析；也可改用「手动添加」手动创建项目。',
    configure: '立即去配置 API',
    recheck: '我已配置，刷新检测',
    filesTitle: '已选文件（{count}）',
    unknownExt: '未知',
    message: {
      noFiles: '请先选择文件',
      started: '[文件解析] 任务开始：文件 {count} 个（{names}），自动扩写={expand}',
      expandOnShort: '开启',
      expandOffShort: '关闭（默认）',
      done: '[文件解析] 完成：项目「{project}」已创建（世界观={setting}，角色 {cast} 位，知识文档 {docs} 条）',
      success: '项目「{project}」解析完成',
      failed: '[文件解析] 失败：{message}',
      failedShort: '解析失败',
      notReturned: '解析未返回结果',
      apiNeededTitle: '需要配置 AI API',
      apiNeededBody: '{message}\n\n是否现在去「设置 → API 配置」添加用户级 API？配置后可返回本页继续。',
      initTitle: '默认世界初始化',
      initBody:
        '项目「{project}」已解析并落库完成。是否进行默认世界初始化？\n\n默认初始化将自动执行 6 步：世界观地点 → 角色卡 → 字段字典与普通 NPC → 关系拓扑 → 世界时间 → 知识向量化（可在独立初始化页实时查看进度）。',
      initOk: '进行初始化',
      initLater: '暂不初始化'
    }
  },
  settingForm: {
    sectionsFilled: '分节已填 {filled}/6',
    missingName: '缺世界观名称',
    tab: {
      basic: '基本信息',
      geography: '地理设定',
      factions: '势力格局',
      magic: '规则体系',
      culture: '社会文化',
      history: '历史脉络',
      supplement: '补充设定',
      locations: '地点详情'
    },
    name: '世界观名称',
    namePlaceholder: '如：星陨之都',
    nameHint: '世界观标题，也是世界观详情页的标题（世界画廊卡片上的名字以「世界名」为准，保存时两者同步）',
    genre: '世界类别',
    genrePlaceholder: '从固定八类中选择',
    genreHint: '类别是固定枚举（八类），决定世界观生成、角色卡与判定的口径；旧世界的自由文本题材需重新选一次',
    era: '时代背景',
    eraPlaceholder: '如：上古诸神时代 / 近未来',
    mode: '世界模式',
    modeHint:
      '模式在创建世界时定下，之后不可更改：它决定这个世界关不关宏观层、初始化有哪些步骤、以及页面是哪一套。要换模式只能新建一个世界。',
    modeSummary: {
      daily: '只过自己的日子：不调度宏观社会演化，不生成势力',
      normal: '整个世界都在运行：势力、冲突与宏观演化按规则推进'
    },
    geography: {
      label: '地理设定',
      placeholder: '地理/地图/地貌/生态/版图…（初始化第 2 步会从这里提取「世界观地点」）',
      hint: '越具体，初始化时提取出的地点越可信（地点是后续地图、角色驻留、行动的底座）'
    },
    factions: { label: '势力格局', placeholder: '势力/阵营/组织/政治格局…' },
    magic: { label: '规则体系', placeholder: '规则/体系/能力/法则/魔法/科技…' },
    culture: { label: '社会文化', placeholder: '文化/风俗/民俗/社会/传统/信仰…' },
    history: { label: '历史脉络', placeholder: '历史/脉络/纪元/大事/时间线…' },
    supplement: {
      label: '补充设定 / 完整世界观',
      placeholder: '上述分类之外的其他设定；也是角色卡生成的知识库注入源，越详细角色卡越贴合'
    },
    locations: { label: '世界观地点表', tag: 'AI 提取 · 增删改查' }
  }
}
