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
  init: {
    title: '这个世界还没初始化完成',
    progress: '必需 {requiredDone}/{requiredTotal} · 全部 {done}/{total}',
    defaultMessage: '世界观设定、地点、角色卡、普通 NPC、关系、地图与世界时间需要按顺序生成后，世界才能正常运转。',
    go: '去完成初始化'
  },
  head: {
    projectFallback: '项目',
    rtActive: '实时决策已激活',
    rtInactive: '实时决策未激活',
    manualTitle: '常开：即使不打开世界地图页，世界也持续推进（手动优先于页面自动态）',
    manualLabel: '手动常开',
    rate: '速率 ×{rate} · 每真实小时推进的游戏小时',
    summaryFallback: '暂无世界观概要，点击「世界详情」补全设定'
  },
  macro: {
    title: '宏观社会',
    uninitialized: '未初始化',
    tooltip:
      'AI 强度：{intensity} —— 智能体使用 AI 的密度档位（与运行模式正交）；世界已运行至第 {day} 日',
    intensity: 'AI 强度：{intensity} · 第 {day} 日',
    initHint: '世界模拟推进后自动初始化（每日 00:05 宏观 tick）',
    population: '人口',
    populationUnit: '口（宏观人口池）',
    grainPrice: '粮价',
    grainSub: '文/石 · 市集 {activity}',
    grievance: '民怨',
    grievanceSub: '生计→舆论→势力因果链',
    season: '季节 · 收成',
    seasonSub: '收成系数（季节×天气×累积）',
    seasonLater: '世界运行满 1 天后生成',
    detail: '宏观详情',
    detailLink: '沙盘宏观面板 →',
    detailSub: '民怨 / 最近宏观事件',
    seasons: {
      spring: '春季',
      summer: '夏季',
      autumn: '秋季',
      winter: '冬季'
    },
    templates: {
      xianxia: '仙侠·农耕',
      ancient: '古代·农耕',
      wuxia: '高武·农耕',
      modern: '现代·工业',
      future: '未来·信息'
    },
    defaultIntensity: '标准'
  },
  stats: {
    characters: {
      label: '角色',
      unit: '位',
      hint: '特殊型拥有独立 11 维档案与记忆；普通型按群体调度',
      missing: '尚未创建角色',
      breakdownSpecial: '特殊型',
      breakdownCommon: '普通型',
      action: '前往角色详情'
    },
    knowledge: {
      label: '知识库',
      unit: '篇文档',
      hint: '世界设定、角色知识等文档；检索时按向量相似度召回',
      missing: '尚未导入知识文档',
      breakdownChunks: '向量块',
      breakdownVectorized: '已向量化',
      action: '前往知识库'
    },
    memory: {
      label: '记忆（有效）',
      unit: '条',
      hint: '只计有效长期记忆（不含软删与日计划 type=plan）；角色级=角色个人经历，项目级=世界编年史与大事记',
      hintPartial:
        '只计有效长期记忆（不含软删与日计划 type=plan）；已超过一页，分项暂不显示',
      missing: '世界运行后开始沉淀',
      breakdownCharacter: '角色级',
      breakdownProject: '项目级',
      action: '查看世界大事记'
    },
    ai: {
      label: 'AI 用量',
      unit: 'Tokens',
      hint: '本项目累计推理消耗（含决策/对话/记忆等全部场景）',
      missing: '还没有调用过模型',
      breakdownCalls: '调用次数',
      action: '前往 AI 用量'
    }
  },
  recent: {
    title: '最近动态',
    empty: '暂无动态——开始对话、触发行动或推进世界模拟后，这里会展示事件/行动/对话记录。',
    types: {
      event: '世界事件',
      action: '角色行动',
      dialog: '对话',
      memory: '记忆'
    },
    memoryKinds: {
      summary: '摘要',
      fact: '事实',
      episodic: '经历',
      reflection: '反思',
      plan: '计划',
      memory: '记忆'
    },
    conversation: '会话：{title}',
    groupChat: '群聊',
    singleChat: '单聊',
    memory: '记忆（{kind}）：{content}'
  },
  status: {
    generated: '已生成角色卡',
    ongoing: '进行中',
    draft: '草稿',
    stopped: '已停止',
    paused: '已暂停',
    running: '推进中'
  },
  realtime: {
    manual: '手动常开',
    sandbox: '世界地图页已打开',
    evolution: '演化会话进行中',
    source: '当前来源：{sources}',
    noSource: '当前没有来源（世界时间可在世界地图页手动推进）',
    hint: '实时决策：让角色按自己的日程自动行动。{why}',
    actions: {
      chat: '进入对话',
      chatTitle: '与角色单聊 / 群聊（世界继续推进）',
      sandbox: '世界地图',
      sandboxTitle: '看世界正在发生什么，并控制世界时钟',
      characters: '新增角色',
      charactersTitle: '创建特殊 NPC 并生成 11 维档案',
      init: '世界初始化',
      initTitle: '重新生成世界设定与角色阵容（需二次确认）'
    }
  },
  initConfirm: {
    title: '世界初始化',
    body: '即将进入「世界初始化」页面。\n初始化按顺序完成 5 个阶段：① 世界地基（世界观定稿 + 地点）② 核心角色（角色阵容 + 档案）③ 世界居民（普通居民 + 关系网）④ 世界落成（家族/地图/世界时间）⑤ 世界补全（宏观模板 + 知识库）。\n\n必需内容：地基、角色、居民、世界时间；可选内容：家族与基因、世界地图、宏观模板、知识向量化（未完成只算降级）。\n进页只读状态、不会自动调用 AI；点右上角的播放按钮一次跑完，中途可暂停，之后回来继续。是否继续？',
    confirm: '进入初始化',
    cancel: '取消'
  }
}
