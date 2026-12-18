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
 * Interface copy for the ordinary-character (crowd) page.
 *
 * Resident records and field dictionary entries are world data.
 */
export default {
  view: {
    title: '普通型人群',
    desc: '普通居民名单与调度',
    generateRelations: '为全部普通 NPC 生成关系',
    fieldDict: '字段字典',
    aiGenerate: 'AI 生成居民',
    environmentTitle: '当前居民环境',
    scheduleHint: '定时调度（每 5 分钟程序化推进全部居民状态）',
    lastSchedule: '· 最近 {time}',
    scheduleRun: '程序化调度',
    scheduleAi: 'AI 两级调度'
  },
  fields: {
    name: '名称',
    gender: '性别',
    race: '种族',
    subRace: '次级种族',
    age: '年龄',
    affiliation: '归属',
    occupation: '职业',
    location: '所在地',
    currentLocation: '当前所在地',
    detail: '角色详情',
    status: '状态',
    actions: '操作',
    relation: '关系',
    generate: '生成',
    more: '更多操作',
    edit: '编辑档案',
    delete: '删除'
  },
  filter: {
    keywordPlaceholder: '搜索名称 / 角色详情',
    unlimited: '不限',
    batchDelete: '批量删除（{count}）'
  },
  table: {
    empty: '暂无普通型 NPC，点击右上角「AI 生成居民」开始',
    located: '已落位（匹配世界观地点表）'
  },
  status: {
    idle: '空闲',
    walk: '行走',
    stop: '驻足',
    talk: '交谈',
    rest: '休息',
    sleeping: '睡觉',
    work: '劳作',
    eat: '进食',
    move: '移动'
  },
  gender: {
    male: '男',
    female: '女',
    neuter: '无性',
    custom: '自定义'
  },
  dialog: {
    createTitle: '新增居民',
    editTitle: '编辑居民 · {name}',
    namePlaceholder: '严格符合世界观命名习惯',
    detailPlaceholder: '背景/性格/谋生方式/家庭/与世界观的联系',
    nameRequired: '请输入名称',
    saveFailed: '保存失败'
  },
  ai: {
    title: 'AI 生成居民',
    noFieldDict: '当前项目还没有保存的标准字段数据（字段字典），请先到「字段字典」中「AI 拟定」并确认保存，再生成居民。',
    countLabel: '生成数量',
    countHint: '1~500 人，AI 分批生成（每批 30）',
    previewHint: '生成结果仅作预览，确认后才会入库；AI 严格从字段字典与地点表中选取种族/次级种族/归属/职业/所在地，符合世界观、避免 OOC。',
    generated: '已生成 {generated} / {total} 名居民',
    failedBatches: '（失败批次 {count}）',
    generating: 'AI 生成中…',
    start: '开始生成',
    generatingButton: '生成中，请稍候…',
    previewTitle: '生成结果预览 · 确认入库',
    previewSummary: '已生成 {count} 名居民',
    previewSummaryFailed: '（{count} 批失败，可再次生成补齐）',
    previewConfirmHint: '，勾选后确认入库。',
    selected: '已选 {selected}/{total}（表头复选框可全选）',
    confirm: '确认入库（{count}）'
  },
  relation: {
    title: '关系管理 · {name}',
    desc1: '关系写入 actor_character_relation（与角色拓扑共用）：可关联特殊 NPC / 普通 NPC / 未出现 NPC（按名幽灵）。',
    desc2: '入库方式可选「追加」或「重建」（重建将清空该普通 NPC 的相关关系后写入）。',
    generateAi: 'AI 生成该 NPC 的关系',
    addManual: '手动新增关系',
    supplement: '追加',
    rebuild: '重建',
    existing: '现有关系（{count}）',
    emptyExisting: '该普通 NPC 暂无关系（可「AI 生成」或「手动新增」）。',
    drafts: '待保存草稿（{count}）',
    placeholderA: '角色 A（可空=本 NPC）',
    placeholderB: '角色 B',
    placeholderType: '关系类型',
    placeholderDescription: '描述',
    emptyDrafts: '暂无草稿，点击「AI 生成该 NPC 的关系」或「手动新增关系」。',
    saveButton: '保存关系（{count}）',
    allPreviewTitle: 'AI 生成全部普通 NPC 关系 · 预览确认',
    allPreviewHint: '以下关系由 AI 依据世界观 + 全项目名单拟定（覆盖特殊 NPC / 普通 NPC / 幽灵），勾选后确认入库；保存方式：{mode}。',
    modeRebuild: '重建（清空项目关系后写入）',
    modeSupplement: '追加（保留已有关系）',
    selectedAll: '已选 {selected}/{total}（表头复选框可全选）',
    columnA: '角色 A',
    columnB: '角色 B',
    columnType: '关系类型',
    columnDescription: '描述',
    confirmAll: '确认入库（{count}）'
  },
  dict: {
    previewTitle: 'AI 拟定字段字典 · 预览确认',
    manageTitle: '标准字段数据（字段字典）管理',
    desc1: '标准字段数据由 AI 依据世界观一次性拟定（种族含次级种族 / 归属 / 职业，每条含出处、禁止编造），',
    desc2: '供居民生成时选取；同时选出主/次分类字段（一主一次，供人群分组与调度）。',
    previewHintBefore: '以下为 AI 拟定预览，请核对出处与主/次分类字段；「确认并保存」将',
    replaceWord: '整体替换',
    previewHintAfter: '当前字段字典。',
    reGenerate: '重新生成',
    aiDraft: 'AI 拟定 / 重新生成',
    confirmSave: '确认并保存',
    saveCurrent: '保存当前',
    total: '当前 {count} 条',
    primaryField: '主分类字段',
    secondaryField: '次分类字段',
    groupRace: '种族（含次级种族）',
    groupCount: '{count} 条',
    placeholderRace: '种族大类（如 人族）',
    placeholderAffiliation: '归属名（如 会馆）',
    placeholderOccupation: '职业名（如 渔夫）',
    placeholderSubRace: '次级种族（如 汉族/猫妖）',
    placeholderSource: '出处（引用世界观具体字段/段落）',
    empty: '这一组还没有词条——可「新增」或让 AI 拟定',
    warnPrimary: '请选择主/次分类字段（从 种族/归属/职业 中各选一个）',
    warnSame: '主分类字段与次分类字段不能相同',
    warnRequired: '至少需要种族（含次级种族）与归属各一条标准值'
  },
  stats: {
    total: '居民总数',
    distribution: '{label}分布',
    noPrimary: '未配置主分类字段',
    noSecondary: '未配置次分类字段',
    affiliationDistribution: '归属分布'
  },
  messages: {
    relations: {
      unknownType: '未知关系',
      existingPrompt: '「{name}」已存在 {count} 条关系，请选择生成方式：\n「重建」将清空该 NPC 的相关关系后重新生成；\n「补充」保留已有关系，仅追加新识别到的。',
      modeTitle: '生成方式',
      rebuildAndGenerate: '重建并生成',
      supplementAndGenerate: '补充生成',
      noneForNpc: 'AI 未识别到该普通 NPC 的关系，可完善世界观与角色信息后重试',
      generatedDrafts: 'AI 生成 {count} 条关系，已加入待保存草稿，请核对后保存',
      generateFailed: '关系生成失败',
      validation: '请至少勾选并填写一条完整的关系（A 与 B 均非空）',
      saved: '已保存 {count} 条关系',
      saveFailed: '关系保存失败',
      projectPrompt: '项目已存在关系数据，请选择生成方式：\n「重建」将清空整个项目的关系表后重新生成；\n「补充」保留已有关系，仅追加新识别到的。',
      noneForProject: 'AI 未识别到任何关系，可先完善世界观与角色信息后重试',
      selectOne: '请至少勾选一条关系',
      stored: '已入库 {count} 条关系（可在「角色关系拓扑」中查看）',
      storeFailed: '入库失败'
    },
    residents: {
      loadFailed: '加载居民失败',
      added: '居民已新增',
      updated: '居民已更新',
      saveFailed: '保存失败',
      deleteConfirm: '确认删除居民「{name}」？',
      deleteTitle: '删除确认',
      deleted: '已删除',
      deleteFailed: '删除失败',
      batchDeleteConfirm: '确认删除选中的 {count} 名居民（{names}）？',
      batchDeleteTitle: '批量删除确认',
      batchDeleted: '已删除 {count} 名居民',
      batchDeleteFailed: '批量删除失败'
    },
    generation: {
      needDict: '请先在「字段字典」中 AI 拟定并确认保存标准字段数据，再生成居民',
      noneGenerated: 'AI 未生成有效居民，请检查世界观/字段字典后重试',
      generateFailed: 'AI 生成失败',
      selectOne: '请至少勾选一名居民',
      stored: '已入库 {count} 名居民',
      storeFailed: '入库失败'
    },
    fieldDict: {
      generated: 'AI 已拟定：种族 {race} 条、归属 {affiliation} 条、职业 {occupation} 条，请核对后确认保存',
      generateFailed: 'AI 拟定字段字典失败',
      saved: '字段字典已保存（{count} 条，主={primary} 次={secondary}）',
      saveFailed: '保存字段字典失败'
    },
    schedule: {
      aiConfirm: 'AI 两级调度将调用多次 AI（项目级 1 次 + 每个归属各 1 次），会产生 token 消耗。继续？',
      aiConfirmTitle: 'AI 调度确认',
      done: '调度完成（{mode}）：{summary}',
      modeAi: '两级 AI',
      modeProgrammatic: '程序化',
      defaultSummary: '已推进居民状态',
      failed: '调度失败',
      enabled: '已开启定时调度（每 5 分钟程序化推进）',
      disabled: '已关闭定时调度',
      settingsFailed: '设置失败'
    }
  }
}
