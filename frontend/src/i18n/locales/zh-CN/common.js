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
 * Shared vocabulary: actions, states and generic labels.
 *
 * Every entry here is reused across features, so wording must stay neutral and
 * short. Feature specific phrasing belongs in that feature's own namespace.
 */
export default {
  brand: {
    app: 'Holzyn',
    engine: 'HolzynActor',
    tagline: '全境众生 · 浮生'
  },
  action: {
    ok: '确定',
    cancel: '取消',
    save: '保存',
    delete: '删除',
    edit: '编辑',
    create: '新建',
    add: '添加',
    remove: '移除',
    close: '关闭',
    back: '返回',
    refresh: '刷新',
    search: '搜索',
    query: '查询',
    filter: '筛选',
    reset: '重置',
    clear: '清空',
    retry: '重试',
    copy: '复制',
    view: '查看',
    more: '更多操作',
    confirm: '确认',
    apply: '应用',
    next: '下一步',
    previous: '上一步',
    finish: '完成',
    skip: '跳过',
    start: '开始',
    pause: '暂停',
    enable: '启用',
    disable: '停用',
    select: '选择',
    preview: '预览',
    expand: '展开',
    collapse: '收起',
    open: '打开',
    download: '下载',
    upload: '上传',
    import: '导入',
    export: '导出',
    rename: '重命名',
    duplicate: '复制一份',
    settings: '设置',
    archive: '归档',
    expandFull: '展开全文'
  },
  state: {
    loading: '加载中…',
    empty: '暂无数据',
    failed: '失败',
    success: '成功',
    running: '进行中',
    paused: '已暂停',
    done: '已完成',
    pending: '待处理',
    ready: '就绪',
    saving: '保存中…',
    notGenerated: '尚未生成',
    actionFailed: '操作失败'
  },
  stepper: {
    decrease: '减少{label}',
    increase: '增加{label}',
    steps: '步骤'
  },
  text: {
    yes: '是',
    no: '否',
    all: '全部',
    any: '不限',
    none: '无',
    unknown: '未知',
    optional: '选填',
    required: '必填',
    details: '详情',
    actions: '操作',
    progress: '进度',
    listSeparator: '、',
    unknownError: '未知错误'
  },
  clock: {
    defaultCalendar: '世界历',
    full: '{calendar} {year}年{month}月{day}日 {hour}时{minute}分',
    date: '{year}年{month}月{day}日',
    compact: '第{day}日 {time}',
    elapsedDay: '第 {day} 天',
    dayNumber: '第{day}日'
  },
  genre: {
    qihuan: '奇幻',
    kehuan: '科幻',
    dushi: '都市',
    lishi: '历史',
    moshi: '末世',
    xianxia: '仙侠',
    richang: '日常',
    xuanyi: '悬疑'
  },
  worldgenPreview: {
    unavailableTitle: '预览暂不可用',
    unavailableDesc: '可能某个维度被跳过导致产物不完整，或该任务的数据已被清理。',
    unnamed: '未命名世界',
    sectionCount: '{count} 个分节',
    locationCount: '{count} 处地点',
    expandFull: '展开全文（{count} 字）',
    locationsTitle: '关键地点（{count} 处）',
    locationsHint: '确认后按名称去重合并写入地点表。',
    columnName: '名称',
    columnType: '地形',
    columnIntro: '特征 · 风险 · 势力',
    rawTitle: '生成原始数据（{count} 个维度，排障用）',
    dialogTitle: 'worldgen 生成预览（只读）',
    chapter: {
      magicSystem: '规则体系',
      geography: '地理设定',
      factions: '势力阵营',
      culture: '文化风俗',
      history: '历史背景',
      freeText: '完整世界观'
    }
  },
  worldLocation: {
    count: '共 {count} 个地点',
    extracting: 'AI 提取中… 已生成 {count} 个',
    extract: 'AI 提取',
    columnName: '地点名称',
    namePlaceholder: '地点名称（必填）',
    columnType: '类型',
    typePlaceholder: '城市/酒馆…',
    columnIntro: '详细简介',
    introPlaceholder: '描述位置/风貌/功能/与世界观的关联',
    columnImportance: '重要度',
    removeTitle: '删除该地点',
    emptyTitle: '还没有地点',
    emptyDesc: '地点用于角色移动、事件定位与地图标记。可以手动添加，也可以让 AI 从世界观文本里提取。',
    emptyAdd: '手动添加',
    emptyExtract: 'AI 提取现有世界观',
    add: '新增地点',
    addHint: '保存后按当前顺序入库；空名称行会被跳过。',
    message: {
      loadFailed: '地点加载失败',
      saved: '地点已保存（{count} 条）',
      saveFailed: '保存失败',
      extractDone: 'AI 提取完成：提取 {total} 个，新增 {added} 个地点',
      extractDoneShort: 'AI 提取完成',
      extractEmpty: '提取结束（未识别到新地点）',
      extractFailed: 'AI 提取失败'
    }
  }
}
