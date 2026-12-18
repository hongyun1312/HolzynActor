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
    title: 'Prompt 模板',
    descProject:
      '项目级模板覆盖：解析顺序为项目覆盖 > 用户覆盖 > 内置，「恢复默认」删除项目覆盖回退低一级。',
    descGlobal:
      '用户级模板覆盖（全局）：所有项目在无项目覆盖时回退使用此处保存的覆盖。'
  },
  alerts: {
    projectTitle: 'Prompt 模板为项目级独立（随 .holzyn 包导入导出）。',
    projectDesc:
      '解析规则：项目覆盖 > 用户覆盖 > 内置；「恢复默认」删除项目覆盖回退低一级。可编辑角色卡生成/对话系统/群聊编排/世界事件/行动生成等模板。改版前保存的中文覆盖会标注「旧版中文模板」，可一键重置为英文内置。',
    userTitle: 'Prompt 模板为「用户级覆盖」（全局，首页/未进入项目时配置）。',
    userDesc:
      '解析规则：项目覆盖 > 用户覆盖 > 内置；此处保存/恢复的是用户级覆盖，所有项目回退使用。项目级覆盖在对应项目空间 → 设置 → Prompt 模板 中配置。改版前保存的中文覆盖会标注「旧版中文模板」，可一键重置为英文内置。'
  },
  table: {
    tabsAria: '模板功能分类',
    category: '分类',
    name: '模板名称',
    code: '编码',
    version: '版本',
    source: '来源',
    actions: '操作',
    sourceProject: '项目覆盖',
    sourceUser: '用户覆盖',
    sourceBuiltin: '内置',
    legacy: '旧版中文模板',
    edit: '编辑',
    resetLegacy: '重置为内置（英文）',
    reset: '恢复默认',
    empty: '该分类下暂无模板。',
    other: '其他'
  },
  dialog: {
    title: '编辑 Prompt 模板',
    name: '名称',
    content: '内容',
    contentPlaceholder: '模板内容，占位符如 {{world_setting}} {{character_input}} 会在渲染时替换',
    systemMessage: '系统提示词',
    systemPlaceholder:
      '可选：随模板落库的系统提示词（如「你只输出严格的 JSON，不输出任何其他文字。」），代码不再硬编码',
    placeholders: '占位符',
    saveProjectHint: '保存后将生成该模板的「项目覆盖」并立即生效（本项目优先）；「恢复默认」回退用户覆盖或内置。',
    saveUserHint: '保存后将生成该模板的「用户级覆盖」并立即生效（所有项目回退使用）；「恢复默认」回退内置。',
    cancel: '取消',
    save: '保存'
  },
  messages: {
    loadFailed: '模板加载失败',
    contentRequired: '模板内容不能为空',
    savedProject: '模板已保存（项目覆盖生效）',
    savedUser: '模板已保存（用户级覆盖生效）',
    saveFailed: '保存失败',
    resetTitle: '恢复确认',
    resetLegacyMessage:
      '确认将「{name}」重置为英文内置？将删除当前{scope}，回退到下一级（用户覆盖或内置）；若下一级仍是旧版中文覆盖，需再次重置。',
    resetMessage: '确认将「{name}」恢复默认？{scope}将被删除，回退到下一级。',
    scopeProject: '项目覆盖',
    scopeUser: '用户覆盖',
    resetLegacyDone: '已重置为英文内置',
    resetDone: '已恢复默认'
  }
}
