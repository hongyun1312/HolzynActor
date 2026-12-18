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
 * Interface copy for the world graph page.
 *
 * Entity names and event prose are world data; this catalog only carries labels,
 * table headers, filters and status messages.
 */
export default {
  header: {
    title: '世界图谱',
    desc: '按时间、地点、角色查世界',
    refresh: '刷新',
    errorHint: '该切面暂时取不到数据，其余切面不受影响；点击右上「刷新」重试。',
    tabs: {
      overview: '总览',
      locations: '地点',
      characters: '角色',
      events: '事件',
      relations: '关系',
      factions: '势力',
      macro: '宏观'
    }
  },
  labels: {
    overview: '总览',
    locations: '地点',
    locationsDetail: '地点详情',
    characters: '角色',
    charactersDetail: '角色详情',
    events: '事件',
    relations: '关系',
    factions: '势力',
    factionsDetail: '势力详情',
    macro: '宏观',
    child: '关联对象'
  },
  common: {
    none: '无',
    unknown: '未知',
    untitled: '（无标题）',
    player: '玩家',
    protagonist: '主角',
    character: '角色',
    faction: '势力',
    location: '地点',
    event: '事件',
    relation: '关系',
    affinity: '好感',
    trust: '信任',
    status: '状态',
    type: '类型',
    description: '说明',
    importance: '重要度',
    role: '角色',
    member: '成员',
    memberCount: '{count} 人',
    specialNpc: '特殊 NPC',
    commonNpc: '普通 NPC',
    specialType: '特殊型',
    commonType: '普通型',
    all: '全部',
    openInCharacterTab: '在「角色」切面打开',
    openInFactionTab: '在「势力」切面打开'
  },
  child: {
    title: '关联对象',
    emptyHint: '点开左侧详情里的关联对象，即在此并置查看（不影响左侧选中）。',
    relationSummary: '好感 {favor} · 信任 {trust}',
    noRelations: '无关系记录',
    factionRef: '势力 #{id}',
    noFactions: '无所属组织',
    noEvents: '无参与事件',
    position: '所在位置',
    importance: '重要度',
    relationCount: '关系数',
    organizations: '所属组织',
    memberCount: '成员数',
    orgRelations: '组织关系',
    sections: {
      relations: '关系',
      factions: '组织',
      events: '事件'
    }
  },
  filters: {
    locationPlaceholder: '按所在地点筛选',
    relationCharacterPlaceholder: '只看某角色的关系',
    eventKindPlaceholder: '事件类型（全部）',
    eventCharacterPlaceholder: '参与角色（全部）'
  },
  filterKinds: {
    relation: '关系变化',
    roleplay: '角色扮演',
    action: '角色行动',
    event: '世界事件',
    world: '世界演化',
    crowd: '人群事件',
    evolution: '演化里程碑'
  },
  kinds: {
    action: '角色行动',
    dialog: '对话',
    fact: '约定',
    relation: '关系变化',
    npcRoleplay: 'NPC 自发对话',
    event: '世界事件',
    world: '世界演化',
    birth: '出生',
    death: '死亡',
    evolutionArchive: '演化归档',
    crowd: '居民活动',
    memory: '记忆',
    system: '系统',
    stimulus: '刺激',
    scene: '场景',
    moveEncounter: '相遇',
    worldFrame: '世界帧',
    manual: '手动事件',
    fallback: '事件'
  },
  overview: {
    engineLocation: '引擎位置',
    clockPaused: '时钟暂停',
    clockRunning: '时钟推进',
    worldRunning: '世界运行中',
    worldIdle: '世界静止',
    macroTitle: '宏观物资',
    topFaction: '最强势力',
    topIssue: '当前议题',
    season: '季节',
    recentEvents: '最近事件',
    recentEventsTitle: '最近事件（{count}）',
    noEventsTitle: '暂无事件记录',
    noEventsHint: '世界推进后，剧情事件会汇总到这里',
    recentChronicles: '最近编年史',
    recentChroniclesTitle: '最近编年史（{count}）',
    noChroniclesTitle: '暂无编年史条目',
    noChroniclesHint: '积累若干游戏日后，编年史会自动归档',
    seasons: {
      spring: '春季',
      summer: '夏季',
      autumn: '秋季',
      fall: '秋季',
      winter: '冬季',
      monsoon: '雨季',
      dry: '旱季'
    },
    cadence: {
      daily: '每日归档',
      instant: '即时',
      hourly: '每小时',
      weekly: '每周',
      manual: '手动',
      ai: 'AI',
      evolution: '演化',
      system: '系统'
    }
  },
  character: {
    listEmpty: '无匹配角色',
    detailEmpty: '左侧选一个角色，查看「档案 / 所在位置 / 关系 / 所属组织 / 参与事件」。',
    title: '档案',
    titleLabel: '头衔',
    occupation: '职业',
    affiliation: '归属',
    location: '位置',
    relationsCount: '关系（{count}）',
    columnOther: '对方',
    columnRelation: '关系',
    columnAffinity: '好感',
    columnTrust: '信任',
    columnStatus: '状态',
    columnDescription: '说明',
    factionsCount: '所属组织（{count}）',
    openFactionHint: '点开：在右侧并置查看该势力（不影响当前角色）',
    memberSuffix: ' · {count} 人',
    eventsCount: '参与事件（{count}）'
  },
  location: {
    listEmpty: '暂无地点',
    detailEmpty: '左侧选一个地点，查看「在场角色 / 近期事件 / 关联实体」。',
    importance: '重要度 {value}',
    charactersTitle: '在场角色（{count}）',
    openCharacterHint: '点开：在右侧并置查看该角色（不影响当前地点）',
    eventsTitle: '近期事件（{count}）',
    entitiesTitle: '关联实体状态（{count}）',
    columnEntity: '实体',
    columnType: '类型',
    columnState: '当前状态',
    columnChange: '近期变化'
  },
  faction: {
    listEmpty: '暂无势力',
    detailEmpty: '左侧选一个势力，查看「成员 / 组织间关系」。',
    influence: '影响力 {value}',
    membersTitle: '成员（{count}）',
    memberColumn: '成员',
    openCharacterHint: '点开：在右侧并置查看该角色（不影响当前势力）',
    columnRef: '标识',
    columnRole: '角色',
    columnInfluence: '影响力',
    columnStatus: '状态',
    relationsTitle: '组织间关系分'
  },
  relation: {
    placeholder: '只看某角色的关系',
    limit: '前 {count} 条',
    countSummary: '共 {total} 条关系边（from → to，显示 {shown} 条）',
    columnFrom: '起点',
    columnTo: '终点',
    columnRelation: '关系',
    columnAffinity: '好感',
    columnTrust: '信任',
    columnStatus: '状态',
    columnDescription: '说明',
    empty: '无关系数据'
  },
  event: {
    kindPlaceholder: '事件类型（全部）',
    characterPlaceholder: '参与角色（全部）',
    limit: '最近 {count} 条',
    count: '共 {count} 条',
    empty: '无匹配事件',
    untitled: '（无标题）',
    causality: '因果链'
  },
  macro: {
    title: '物资与民心',
    population: '人口',
    grainPrice: '粮价',
    grainStock: '粮库存',
    grainProduction: '粮食产出',
    marketActivity: '市场活跃度',
    bankDeposit: '钱庄存款',
    currencySupply: '货币存量',
    grievance: '民怨',
    season: '季节',
    harvestFactor: '收成系数',
    topFaction: '最强势力：',
    topIssue: '当前议题：',
    footnote: '说明：宏观节点是「世界级快照」，由引擎按当前游戏时刻投影；数值口径以世界设定（世界详情）与演化控制台为准，图谱只做只读展示。'
  },
  time: {
    dayHour: '第 {day} 天 {hour}:00',
    dayOnly: '第 {day} 天',
    dayAndHour: '第 {day} 日 · 第 {hour} 小时'
  },
  menu: {
    title: '{kind} · {name}',
    openDetail: '打开详情',
    copyName: '复制名称',
    copyId: '复制标识（{id}）',
    nameWhat: '名称',
    idWhat: '标识',
    copied: '已复制{what}',
    nothingToCopy: '没有可复制的{what}',
    clipboardDenied: '当前环境不允许写剪贴板，请手动复制'
  },
  guard: {
    failed: '{label}加载失败：{message}',
    childFailed: '并置面板数据加载失败：{message}'
  },
  counts: {
    locations: '地点',
    characters: '角色',
    events: '事件',
    relations: '关系',
    factions: '势力'
  },
  macroCells: {
    population: '人口',
    grainPrice: '粮价',
    grainStock: '粮库存',
    marketActivity: '市场活跃',
    grievance: '民怨',
    harvestFactor: '收成系数'
  }
}
