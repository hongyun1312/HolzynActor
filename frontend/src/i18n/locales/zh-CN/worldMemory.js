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
  view: {
    title: '项目记忆',
    desc: '编年史、实体状态与事实',
    actions: {
      addChronicle: '补充编年史',
      updateEntity: '更新实体状态'
    },
    cards: {
      chronicleCount: '编年史条目',
      activeEntityCount: '实体当前态',
      entityTotalCount: '实体总版本行',
      archiveCount: '编年史归档',
      latestChronicle: '最新编年史',
      recentEntityChanges: '近期实体变化',
      none: '（暂无）',
      changeChip: '{type}·{name}：{change}'
    },
    tabs: {
      chronicle: '世界编年史',
      entity: '实体状态（三域）',
      fact: '世界事实',
      item: '物品与装备'
    },
    filters: {
      fromDay: '起始日',
      toDay: '结束日',
      entityKey: '关联实体键（location:村口牌坊）',
      importanceAtLeast: '重要度≥',
      importanceOption: '≥{value}',
      query: '查询',
      allTypes: '全部类型',
      asOfGameDay: '按游戏日查（空=当前态）'
    },
    columns: {
      worldDate: '世界历',
      title: '标题',
      content: '内容',
      importance: '重要度',
      entities: '涉及实体',
      source: '来源',
      actions: '操作',
      type: '类型',
      entityKey: '实体键',
      currentState: '当前状态',
      recentChange: '最近变化',
      validWindow: '有效窗口'
    },
    empty: {
      chronicle: '暂无编年史条目',
      entity: '暂无实体状态'
    },
    macro: '宏观',
    detailButton: '详情',
    historyButton: '版本链',
    openEnded: '至今',
    entityTypes: {
      location: '地点',
      person: '人物',
      faction: '势力',
      fallback: '实体'
    },
    sources: {
      instant: '即时',
      daily: '每日批量',
      consolidation: '巩固补漏',
      manual: '手动'
    },
    provenance: {
      chronicle: '编年史',
      event: '事件',
      manual: '手动',
      consolidation: '巩固',
      dialog: '对话路由'
    },
    detail: {
      title: '编年史详情',
      worldDate: '世界历',
      importance: '重要度',
      source: '来源',
      content: '内容',
      entities: '涉及实体',
      eventIds: '关联事件 id',
      weatherSnapshot: '天气快照',
      weatherEmpty: '—（第二轮时间季节系统填充）',
      hourValue: '{hour} 时'
    },
    history: {
      title: '实体版本链 · {key}',
      currentState: '当前状态',
      fromDay: '第 {day} 日 起',
      toDay: ' 至 第 {day} 日',
      present: '（至今）'
    },
    add: {
      title: '补充编年史条目',
      gameDay: '游戏日',
      titleLabel: '标题',
      titlePlaceholder: '留空=取内容前 40 字',
      content: '内容',
      contentPlaceholder: '发生了什么+影响',
      importance: '重要度',
      entities: '涉及实体',
      entitiesPlaceholder: 'JSON 数组，如 ["location:村口牌坊"]',
      cancel: '取消',
      save: '保存'
    },
    update: {
      title: '更新实体状态（Zep 式失效更新）',
      entityKey: '实体键',
      entityKeyPlaceholder: 'location:村口牌坊 / person:npc:110 / faction:村名',
      currentState: '当前状态',
      currentStatePlaceholder: '变化后的世界视角公共状态',
      recentChange: '最近变化',
      recentChangePlaceholder: '一句话变化描述（可空）',
      gameDay: '游戏日',
      cancel: '取消',
      save: '保存'
    },
    messages: {
      loadChronicleFailed: '编年史加载失败',
      loadEntityFailed: '实体状态加载失败',
      detailFailed: '详情加载失败',
      historyFailed: '版本链加载失败',
      contentRequired: '内容不能为空',
      chronicleAdded: '编年史条目已补充',
      addFailed: '补充失败',
      entityFieldsRequired: '实体键与当前状态不能为空',
      entityUpdated: '实体状态已更新（旧状态行已失效归档保留）',
      updateFailed: '更新失败'
    }
  },
  fact: {
    status: {
      active: '生效中',
      expired: '已过期',
      void: '已作废',
      all: '全部状态'
    },
    labels: {
      active: '生效',
      expired: '过期',
      void: '作废'
    },
    filters: {
      allTypes: '全部类型',
      keyword: '搜索事实键 / 名称 / 状态文本',
      query: '查询',
      count: '{count} 条'
    },
    types: {
      facility: '设施',
      route: '路线',
      stock: '库存',
      prop: '物品',
      land: '土地',
      contract: '契约',
      reputation: '声望',
      office: '职位',
      secret: '秘密',
      fallback: '事实'
    },
    empty: '暂无世界事实（对话承诺、传闻、设施状态等写入后会出现在这里）',
    unnamed: '（未命名事实）',
    columns: {
      fact: '事实',
      type: '类型',
      status: '状态',
      visibility: '可见性',
      authority: '权威',
      version: '版本',
      location: '地点',
      updated: '更新',
      actions: '操作'
    },
    actions: {
      detail: '详情',
      close: '关闭'
    },
    drawer: {
      unnamed: '未命名事实',
      visibility: '可见性：{value}',
      authority: '权威：{value}',
      location: '地点',
      sourceEvent: '来源事件',
      validFrom: '生效',
      validTo: '失效',
      updatedAt: '更新时间',
      permanent: '永久',
      currentState: '当前状态',
      attributes: '属性',
      versions: '版本链',
      versionCount: '{count} 条',
      loading: '加载中…',
      noVersions: '暂无版本日志',
      after: '后',
      before: '前',
      delta: '差'
    },
    visibilities: {
      public: '公开',
      location: '同地点',
      private: '私密'
    },
    authorities: {
      engine: '引擎',
      brain: '大脑'
    },
    operations: {
      create: '创建',
      update: '更新',
      expire: '过期',
      void: '作废'
    },
    messages: {
      loadFailed: '世界事实加载失败',
      versionsFailed: '版本链加载失败'
    }
  },
  item: {
    holderPlaceholder: '选择角色 / 货架',
    holderOption: '{name}（{kind} · {count} 件）',
    refresh: '刷新',
    provision: '补发开局供给',
    holderCount: '{count} 个持有者',
    emptyTitle: '这个世界还没有任何物品。',
    emptyDescLead: '物品域可能没开（',
    emptyDescTail: '），或者还没跑过开局供给。点「补发开局供给」可以按职业与店铺幂等补一次。',
    carry: '随身物品',
    carrySummary: '{layers} 层 · 共 {total} 件',
    emptyItems: '身上空空的，什么也没带',
    columns: {
      item: '物品',
      quantity: '数量',
      condition: '成色',
      category: '分类',
      slot: '槽位',
      delta: '增减',
      reason: '原因',
      direction: '方向'
    },
    equipment: '装备',
    equipmentHint: '手上 / 身上',
    equipmentDisabled: '损耗域未启用',
    emptySlot: '空着',
    recentLedger: '最近流水',
    ledgerOrder: '新 → 旧',
    emptyLedger: '还没有进出记录',
    kinds: {
      weapon: '武器',
      food: '吃的',
      drink: '喝的'
    },
    slots: {
      hand: '手上',
      body: '身上'
    },
    kindsByHolder: {
      location: '货架',
      npc: '角色',
      other: '其它'
    },
    reasons: {
      spawn: '开局',
      initial: '初始',
      craft: '制作',
      loot: '拾取',
      trade: '交易',
      gift: '赠予',
      consume: '消耗',
      drink: '饮用',
      decay: '腐坏',
      wear: '磨损',
      break: '折断',
      repair: '修理'
    },
    produced: '产出',
    consumed: '消耗',
    messages: {
      holdersFailed: '物品清单加载失败',
      holderFailed: '背包加载失败',
      provisionSkipped: '未发放：{reason}（物品域或供给开关关着）',
      provisionDone: '发放 {grants} 条（角色 {characters} / 地点 {locations} / 穿上 {worn}）',
      provisionFailed: '补发失败'
    }
  }
}
