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
    title: '知识库',
    desc: '知识文档与大事记',
    newDoc: '新建文档',
    upload: '上传 txt/md',
    embeddingAlert:
      '未配置 embedding 供应商：当前按文本关键词检索。在「设置 · API 配置」启用 embedding 后，可对文档「重新向量化」。'
  },
  tabs: {
    docs: '知识文档',
    search: '检索预览',
    memory: '项目大事记'
  },
  docs: {
    filterPlaceholder: '筛选文档（标题或内容，支持多词）',
    count: '{shown} / {total} 篇',
    empty: '还没有知识文档，新建或上传 txt/md 开始建立知识库',
    columns: {
      title: '标题',
      summary: '摘要',
      owner: '归属',
      length: '字数',
      vector: '向量化',
      updated: '更新时间',
      actions: '操作'
    },
    ownerCharacter: '角色级',
    ownerProject: '项目级',
    chunks: '{count} 块',
    notConfigured: '未配置',
    vectorFailed: '向量化失败',
    emptyDoc: '空文档',
    notVectorized: '未向量化',
    view: '查看',
    more: '更多操作',
    reindex: '重新向量化',
    delete: '删除'
  },
  search: {
    placeholder: '输入要检索的内容（将注入对话的知识片段）',
    characterFilter: '角色级过滤',
    submit: '检索',
    modeVector: '向量检索',
    modeText: '文本关键词降级',
    empty: '无命中结果',
    relevance: '相关度 {score}',
    hitTitle: '【{title}】'
  },
  memory: {
    empty: '暂无项目级记忆',
    summary: '摘要',
    fact: '事实',
    importance: '重要度 {value}',
    deleteTitle: '删除该记忆',
    deleteConfirm: '确认删除该条记忆？删除后不再注入所有角色对话。',
    deleteBoxTitle: '删除确认',
    deleted: '已删除'
  },
  dialog: {
    editTitle: '编辑文档',
    createTitle: '新建知识文档',
    title: '标题',
    owner: '归属角色',
    ownerPlaceholder: '不选 = 项目级（所有角色可检索）',
    ownerOption: '{name}（角色级）',
    content: '内容',
    contentPlaceholder: '粘贴知识内容（世界设定、事件记录、角色资料等），保存时自动分块向量化',
    cancel: '取消',
    save: '保存'
  },
  upload: {
    title: '上传知识文档（txt / md）',
    owner: '归属角色',
    ownerPlaceholder: '不选 = 项目级',
    ownerOption: '{name}（角色级）',
    file: '选择文件',
    dropText: '拖拽文件到此处，或 ',
    dropAction: '点击选择',
    tip: '仅支持 txt / md / markdown 文本文件（≤5MB），文件名作为文档标题',
    cancel: '取消',
    submit: '上传并入库'
  },
  validation: {
    titleRequired: '请输入标题',
    contentRequired: '请输入内容'
  },
  messages: {
    loadDocsFailed: '加载知识库失败',
    loadMemoriesFailed: '加载大事记失败',
    savedAndVectorized: '已保存并向量化',
    updatedAndVectorized: '已更新（正文变化已重新向量化）',
    saveFailed: '保存失败',
    reindexed: '已重新向量化',
    reindexFailed: '重新向量化失败',
    deleteConfirm: '确认删除知识文档「{title}」？',
    deleteBoxTitle: '删除确认',
    deleted: '已删除',
    deleteFailed: '删除失败',
    uploaded: '已上传「{title}」并向量化',
    uploadFailed: '上传失败',
    searchRequired: '请输入检索内容',
    searchFailed: '检索失败'
  }
}
