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
    desc: '只读，修改请走编辑页',
    fallbackName: '世界详情',
    previewTitle: '点击回看生成产物预览',
    generated: 'worldgen 生成 · 回看',
    generate: '生成',
    generateCharacter: '生成角色',
    generateStory: '生成故事规划',
    edit: '修改'
  },
  init: {
    title: '这个世界还没初始化完成',
    defaultMessage: '世界观、角色、地点、关系、世界时间等运行内容需要按顺序生成后，世界才能正常运转。',
    refresh: '刷新状态',
    goInit: '去完成初始化',
    progress: '必需 {requiredDone}/{requiredTotal} · 全部 {done}/{total}'
  },
  tabs: {
    basic: '基本信息',
    geography: '地理设定',
    locations: '地点详情',
    factions: '势力阵营',
    magic: '规则体系',
    culture: '文化风俗',
    history: '历史背景',
    freeText: '完整世界观',
    memories: '项目大事记',
    storyPlan: '故事规划'
  },
  labels: {
    name: '名称',
    genre: '世界类别',
    era: '时代背景',
    worldMode: '世界模式',
    immutable: '模式在创建时定下，之后不可更改。',
    geography: '地理设定',
    factions: '势力阵营',
    magic: '规则体系',
    culture: '文化风俗',
    history: '历史背景',
    freeText: '自由文本（完整世界观）',
    noGenre: '未选择（请到「修改」里从固定八类中选一类）'
  },
  load: {
    failedTitle: '世界观读取失败',
    reload: '重新加载',
    emptyTitle: '这个项目还没有世界观设定',
    emptyDesc: '先写一段世界观，或让 AI 生成',
    create: '创建世界观',
    fallbackError: '读取世界观时发生未知错误，请重试'
  },
  memories: {
    title: '项目级记忆（世界大事记）',
    count: '{count} 条',
    hint: '由对话抽取 + 世界模拟自动生成，所有角色知晓。此区与「知识库 · 项目大事记」同源。',
    empty: '暂无项目级记忆',
    summary: '摘要',
    fact: '事实',
    importance: '重要度 {value}',
    deleteTitle: '删除该记忆',
    deleteConfirm: '确认删除该条记忆？删除后不再注入所有角色对话。',
    deleteConfirmTitle: '删除确认',
    deleted: '已删除'
  },
  workflows: {
    characterTitle: '生成角色',
    characterConfirm:
      '将按本项目世界观自动生成核心角色（角色阵容 + 逐角色深度档案：骨架/信念/深层/声线）并写入角色列表。\n\n生成后如需补齐角色档案、关系拓扑与世界时钟，请再运行「世界初始化」。',
    characterStarted: '角色生成任务已启动',
    characterCreateFailed: '角色生成任务创建失败',
    storyTitle: '生成故事规划',
    storyConfirm:
      '将按本项目世界观与核心角色自动生成「故事宏观规划」：三层力学引擎（显性层/引擎层/兑现层）+ 风格档案（世界风格宪法）。\n\n产出为导演视角档案（角色不感知，零 OOC），其「世界氛围片段」将注入环境描述 / 宏观叙事 / 世界事件。',
    storyStarted: '故事规划生成任务已启动',
    storyCreateFailed: '故事规划任务创建失败',
    characterTaskTitle: '角色生成任务',
    characterFailureTitle: '角色生成失败',
    characterFailureFallback: '任务失败，详见服务端日志',
    characterSuccessTitle: '角色已生成并落库',
    characterSuccessDesc: '核心角色已生成；补齐档案与关系请运行世界初始化',
    characterDone: '去世界初始化',
    storyTaskTitle: '故事规划生成任务',
    storyFailureTitle: '故事规划生成失败',
    storyFailureFallback: '任务失败，可在任务控制台重试/跳过节点后续跑',
    storySuccessTitle: '故事规划已生成并落库',
    storySuccessDesc: '叙事风格与氛围已写入档案',
    storyDone: '查看故事规划',
    startGenerate: '开始生成'
  },
  task: {
    workflowLine: '工作流「{name}」· 任务 #{id} · 状态',
    waiting: '等待执行',
    retryCount: '重试 {count} 次',
    close: '关闭',
    status: {
      running: '运行中',
      succeeded: '已完成',
      failed: '已中断',
      canceled: '已取消'
    },
    node: {
      succeeded: '已完成',
      running: '执行中',
      failed: '失败',
      skipped: '已跳过',
      waiting: '等待执行'
    },
    nodeError: '{label}：{error}',
    failureSeparator: '；'
  },
  modes: {
    daily: {
      label: '日常',
      desc: '生活向：只过自己的日子。不调度宏观社会演化、不生成势力与战争，NPC 目标停在个人、家庭与营生。'
    },
    normal: {
      label: '正常',
      desc: '整个世界都在运行：势力、冲突与宏观演化按既定规则推进。'
    }
  },
  messages: {
    previewFailed: '预览加载失败'
  },
  edit: {
    title: '修改世界 · {name}',
    desc: '就地编辑，保存后覆盖当前版本',
    save: '保存世界观',
    back: '返回世界详情',
    formTitle: '世界观设定',
    formDesc: '各区块就地编辑；地点用表格维护',
    nameRequired: '请填写世界观名称',
    saved: '世界观已保存（覆盖更新）',
    saveFailed: '保存失败'
  },
  locations: {
    title: '世界观地点表',
    badge: '从地理设定提取 · 对话所在地候选',
    hint: '由 AI 从「地理设定」文本识别地点并生成简介（也可在「新建项目解析」时自动提取）；点击「修改」进入增删改查；此处地点将作为对话创建「对话所在地」的候选下拉来源。'
  },
  story: {
    title: '故事宏观规划（导演视角档案）',
    versionCount: '{count} 个版本',
    desc: '世界叙事力学与风格档案——只定义「力的性质与规律」，不定义具体事件；角色不感知此档案（零 OOC）。其「世界氛围」已注入环境描述 / 宏观叙事 / 世界事件。',
    emptyTitle: '还没有故事宏观规划',
    emptyDesc: '世界的氛围与冲突倾向',
    point1: '按世界观 + 现有角色自动生成',
    point2: '只影响世界氛围与事件倾向',
    point3: '可保留多个版本对比',
    generate: '生成故事规划',
    latest: '（最新）',
    engineTitle: '故事引擎（三层力学）',
    styleTitle: '风格档案（世界风格宪法）',
    styleEmpty: '（风格档案未生成）',
    atmosphereTitle: '世界氛围片段（已注入运行）',
    atmosphereEmpty: '（无氛围片段）'
  }
}
