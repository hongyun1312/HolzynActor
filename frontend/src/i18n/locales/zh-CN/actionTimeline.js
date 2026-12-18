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
  filters: {
    title: '筛选',
    character: '角色',
    allCharacters: '全部角色',
    timeRange: '时间范围',
    rangeSeparator: '至',
    startPlaceholder: '开始',
    endPlaceholder: '结束',
    status: '状态',
    allStatuses: '全部状态',
    statePlanned: '计划中',
    stateDone: '已完成',
    stateCancelled: '已取消',
    triggerType: '触发类型',
    allTriggers: '全部触发',
    triggerManual: '手动',
    triggerAfterDialog: '对话后',
    triggerScheduled: '定时',
    triggerEvent: '世界事件',
    query: '查询',
    reset: '重置'
  },
  actions: {
    trigger: '手动触发行动'
  },
  timeline: {
    title: '行动时间线',
    live: '实时订阅中',
    empty: '还没有行动记录——世界推进或手动触发一次行动后出现',
    world: '世界',
    nodeWithCharacter: '{name}：{text}'
  },
  detail: {
    title: '行动详情',
    type: '类型',
    target: '目标',
    reason: '决策理由',
    priority: '优先级',
    status: '状态',
    duration: '耗时',
    durationMinutes: '{minutes} 分钟',
    params: '参数',
    regenerate: '重新生成',
    changeStatus: '改状态 ▾',
    markDone: '标记完成',
    cancelAction: '取消该行动',
    export: '导出单条'
  },
  dialog: {
    title: '手动触发行动',
    character: '角色',
    characterPlaceholder: '选择角色',
    reason: '触发理由',
    reasonPlaceholder: '可选：为什么触发这次行动',
    plannedTime: '计划时间',
    plannedPlaceholder: '留空 = 立即执行（填未来时间 = 定时执行）',
    situation: '情境',
    situationPlaceholder: '可选：当前情境描述（缺省由系统组装）',
    cancel: '取消',
    submit: '触发'
  },
  kinds: {
    action: '行动',
    event: '世界事件',
    execution: '执行'
  },
  statuses: {
    planned: '计划中',
    executing: '执行中',
    done: '已完成',
    cancelled: '已取消'
  },
  messages: {
    loadFailed: '加载失败',
    selectCharacter: '请选择角色',
    scheduledCreated: '已创建定时行动计划',
    triggered: '行动已触发并执行',
    triggerFailed: '触发失败',
    regenerateReason: '重新生成',
    regenerated: '已重新生成行动决策',
    regenerateFailed: '重新生成失败',
    markConfirm: '确认将行动标记为「{status}」？',
    markTitle: '标记状态',
    statusUpdated: '状态已更新'
  }
}
