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
 * Navigation vocabulary.
 *
 * Keys mirror the identifiers in navModel.js one to one, so a lookup can be built
 * mechanically as `nav.item.${key}.name`. Keeping the identifier in the key makes
 * drift obvious when an entry is renamed or removed.
 */
export default {
  domain: {
    world: { name: '世界', desc: '地图、直播与时间' },
    cast: { name: '人物', desc: '角色、对话与关系' },
    mind: { name: '档案', desc: '记忆、知识与归档' },
    settings: { name: '设置', desc: '外观、模型与数据' }
  },
  mode: {
    world: { name: '世界模式', short: '世界', desc: '世界按引擎时钟推进 · 角色在其中生活' },
    chat: { name: '聊天模式', short: '聊天', desc: '世界冻结 · 只与角色对话' }
  },
  item: {
    sandbox: { name: '世界地图', desc: '现在这个世界正在发生什么' },
    live: { name: '世界直播', desc: '实时事件流与角色当前行动' },
    timeline: { name: '时间线', desc: '按时间回看事件与行动' },
    worldDetail: { name: '世界设定', desc: '世界观全文与结构化设定' },
    dashboard: { name: '项目概览', desc: '项目统计与最近动态' },
    worldGraph: { name: '世界图谱', desc: '时间、地点、角色、事件、关系、势力' },
    characters: { name: '角色', desc: '角色档案、记忆与状态' },
    chat: { name: '对话', desc: '与角色说话' },
    crowds: { name: '人群', desc: '普通角色名单与调度' },
    topology: { name: '关系', desc: '角色关系网络' },
    lineage: { name: '谱系', desc: '血缘谱系与基因档案' },
    worldMemory: { name: '项目记忆', desc: '编年史与实体状态' },
    knowledge: { name: '知识库', desc: '文档、检索与大事记' },
    archive: { name: '记忆归档', desc: '超龄记忆冷存储' },
    settingsEntry: { name: '设置', desc: '通用、模型、外观与数据' },
    usage: { name: 'AI 用量', desc: 'Token、场景与模型用量' }
  },
  settingsItem: {
    general: { name: '通用', desc: '账户、主题、世界时钟、导入导出' },
    apis: { name: 'API 配置', desc: '模型供应商与密钥' },
    decisionModel: { name: '决策模型', desc: '本地推理与远程 API' },
    prompts: { name: 'Prompt', desc: '场景模板与版本' },
    usage: { name: 'AI 用量', desc: 'Token 与模型用量' },
    appearance: { name: '界面', desc: '面板宽度、信息密度与导览' },
    assistant: { name: '助手', desc: '项目助手与 docs 索引' },
    playerProfile: { name: '玩家档案', desc: '你的 persona 与角色关系' },
    update: { name: '更新与备份', desc: '检查更新、备份与回滚' }
  },
  drawer: {
    cast: { title: '人物', hint: '角色 / 人群 / 关系 / 谱系' },
    mind: { title: '档案', hint: '项目记忆 / 知识库 / 归档' },
    world: { title: '世界', hint: '地图 / 直播 / 时间线' },
    aiRuntime: { title: 'AI 运行状态', hint: '推理中 / 最近调用 / 失败' },
    help: { title: '帮助与快捷键', hint: '快捷键与上手教程' }
  },
  topbar: {
    appearance: { name: '外观', hint: '信息密度 / 内容宽度 / 侧栏' },
    settings: { name: '设置', hint: '通用 / API / Prompt / 用量' }
  },
  interface: { name: '世界' },
  override: {
    daily: {
      sandbox: { name: '今日', desc: '今天这个世界里的日子' }
    }
  }
}
