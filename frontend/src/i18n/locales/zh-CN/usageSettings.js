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
    title: 'AI 用量',
    descProject:
      '项目级 AI 用量统计：调用次数、Token 与缓存命中，支持近 7/30 天与自定义范围，含角色与场景维度。',
    descGlobal:
      '全部项目的用户级用量聚合：按项目 / 场景 / 模型 / 日期维度查看，支持近 7/30 天与自定义范围。'
  },
  alerts: {
    projectTitle: 'AI 用量为项目级统计（随 .holzyn 包导入导出）。',
    projectDesc:
      '本页默认统计当前项目的用量（usage/stats 按 projectId 过滤，明细含角色维度），支持近 7/30 天与自定义时间范围筛选。',
    userTitle: 'AI 用量为全部项目的总用量（用户级聚合）。',
    userDesc:
      '本页统计当前用户所有项目的 AI 用量合计（不按项目过滤），支持按项目 / 场景 / 模型 / 日期维度查看，支持近 7/30 天与自定义时间范围筛选。'
  },
  cards: {
    calls: '调用次数',
    tokenIn: '输入 Token',
    tokenOut: '输出 Token',
    cacheHitRate: '缓存命中率',
    cacheHit: '命中 Token',
    cacheMiss: '未命中 Token',
    totalDuration: '总耗时'
  },
  filters: {
    last7: '近 7 天',
    last30: '近 30 天',
    custom: '自定义',
    rangeSeparator: '至',
    startPlaceholder: '开始',
    endPlaceholder: '结束',
    query: '查询',
    sceneHint:
      '场景：dialog=对话 / card_gen=角色卡 / action=行动 / crowd=人群 / title_gen=标题 / location_extract=地点 / memory=记忆 / import=导入 / embedding=向量化 / world_event=世界事件生成'
  },
  tabs: {
    project: '按项目',
    scene: '按场景',
    model: '按模型',
    date: '按日期',
    character: '按角色',
    characterNote: '按角色聚合同样由服务端返回（无世界挂载时来自跨世界用量归档）'
  },
  columns: {
    project: '项目',
    scene: '场景',
    model: '模型',
    date: '日期',
    character: '角色',
    count: '次数',
    tokenIn: '输入 Token',
    tokenOut: '输出 Token',
    hitRate: '命中率',
    duration: '耗时(ms)',
    time: '时间',
    tokenInShort: '输入',
    tokenOutShort: '输出',
    hit: '命中',
    miss: '未命中',
    durationShort: '耗时(ms)'
  },
  detail: {
    title: '明细',
    characterIdTitle: '角色ID: {id}',
    sceneTitle: '场景: {scene}',
    projectLevel: '项目级',
    characterFallback: '角色 {id}',
    truncated: '明细仅展示最近 {count} 条；上方汇总与各维度统计覆盖全部调用'
  },
  messages: {
    loadFailed: '用量加载失败'
  }
}
