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
    title: '记忆归档',
    desc: '已归档的记忆原文',
    scanAge: '超龄扫描',
    scanAgeTitle: '扫描并归档超龄（重要度≥阈值且超 N 游戏日未复核、长期无访问）的长期记忆',
    export: '导出',
    exportJson: '导出 JSON（全量）',
    exportMarkdown: '导出 Markdown（阅读版）'
  },
  filters: {
    allCharacters: '全部角色',
    allTypes: '全部类型',
    allReasons: '全部原因',
    keyword: '搜索归档内容',
    query: '查询'
  },
  empty: '暂无归档条目',
  columns: {
    content: '内容',
    type: '类型',
    reason: '原因',
    owner: '归属',
    importance: '重要度',
    archivedAt: '归档时间',
    state: '状态',
    actions: '操作'
  },
  types: {
    semantic: '语义',
    episodic: '情节',
    reflection: '反思',
    plan: '计划',
    core: '核心块',
    working: '工作项'
  },
  reasons: {
    age: '超龄',
    superseded: '被覆盖',
    downgraded: '反思降级',
    evicted: '预算淘汰',
    manual: '手动归档'
  },
  state: {
    restored: '已还原',
    unrestored: '未还原'
  },
  actions: {
    restore: '还原',
    delete: '删除'
  },
  ownerProject: '项目级',
  confirm: {
    restoreTitle: '还原确认',
    restoreMessage: '确认还原归档条目？将按来源表新建一条记录（{owner} · {type}），原归档标记为已还原。',
    deleteTitle: '删除确认',
    deleteMessage: '确认删除该归档条目（软删，超保留期后将物理清理）？',
    restoreTargetCore: '核心块',
    restoreTargetLongTerm: '长期记忆',
    restored: '已还原到 {target}（id={id}）',
    deleted: '归档条目已删除',
    scanDone: '超龄扫描完成，归档 {count} 条',
    exportStarted: '导出已开始下载'
  },
  messages: {
    loadFailed: '加载归档失败',
    restoreFailed: '还原失败',
    deleteFailed: '删除失败',
    scanFailed: '超龄扫描失败',
    exportFailed: '导出失败'
  }
}
