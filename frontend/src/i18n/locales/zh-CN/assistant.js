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
  header: {
    title: '项目级 AI 助手',
    resize: '拖拽调宽',
    newSession: '新建会话',
    collapse: '收起（Esc）'
  },
  session: {
    new: '新会话',
    factSuffix: ' · 事实',
    defaultModeTitle: '默认模式：{mode}',
    modeFact: '严格事实',
    modeNarrative: '叙事',
    fact: '事实',
    narrative: '叙事',
    confirmGranularity: '干预确认粒度',
    standard: '标准确认',
    strict: '严格确认',
    trust: '信任执行'
  },
  panel: {
    placeholder: '问世界、问角色、问项目…（Enter 发送，Shift+Enter 换行）',
    send: '发送',
    stop: '停止'
  },
  message: {
    thinking: '正在思考…',
    sources: '来源（{count}）',
    emptyIntro: '我是你的世界讲解助手：可以问我——',
    example1: '「沈守拙现在在做什么？」',
    example2: '「青屿镇最近发生了什么？」',
    example3: '「介绍一下这个世界 / 这个项目怎么用？」',
    example4: '「为什么沈守拙做了这个决定？」（运行观测）',
    example5: '「把天气切成雨天」（干预，需确认）'
  },
  card: {
    fallback: '数据',
    types: {
      world: '世界概览',
      character: '角色',
      location: '地点',
      macro: '宏观',
      event: '事件',
      guide: '功能导览',
      trace: '决策链路',
      stats: 'AI 调用统计',
      result: '干预结果'
    }
  },
  confirm: {
    type: '干预确认',
    worldIntervention: '世界干预',
    riskLow: '低',
    riskHigh: '高',
    riskSuffix: '风险',
    operation: '操作',
    impact: '影响',
    editTitle: '修改操作内容后执行',
    weather: '天气',
    weatherOptions: {
      sunny: '晴',
      rain: '雨',
      snow: '雪',
      overcast: '阴'
    },
    object: '对象',
    talkPlaceholder: '插话内容（必填）',
    actionPlaceholder: '触发理由（可选）',
    eventTitlePlaceholder: '事件标题（可选）',
    eventPlaceholder: '事件内容（必填）',
    clockAdvance: '手动推进世界一轮',
    clockRate: '倍速',
    clockRatePlaceholder: '保持原值',
    paused: '暂停',
    keepValue: '保持原值',
    pause: '暂停推进',
    resume: '恢复推进',
    persistent: '常驻',
    persistentOn: '开启常驻运行',
    persistentOff: '关闭常驻运行',
    applyEdit: '修改并执行',
    collapse: '收起',
    confirmButton: '确认执行',
    revise: '修改后执行',
    cancel: '取消',
    completed: '已完成'
  },
  history: {
    handled: '该干预已处理（历史消息）',
    fieldDetail: '操作详情',
    fieldImpact: '影响范围',
    fieldRisk: '风险等级',
    riskHigh: '高',
    titlePrefix: '干预确认',
    worldIntervention: '世界干预'
  },
  messages: {
    sessionLoadFailed: '会话加载失败',
    newSessionFailed: '新建会话失败',
    messageLoadFailed: '消息加载失败',
    answerFailed: '回答生成失败',
    confirmModeFailed: '确认粒度更新失败',
    interventionFailed: '干预执行失败',
    executed: '已执行',
    cancelFailed: '取消失败',
    canceled: '已取消',
    reviseInvalidParams: '修改后执行失败（参数不合法）',
    reviseFailed: '修改后执行失败'
  },
  launcher: {
    title: '项目级 AI 助手（Ctrl+Shift+A）'
  }
}
