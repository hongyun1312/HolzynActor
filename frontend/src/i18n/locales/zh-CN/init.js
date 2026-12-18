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
 * World initialisation: stage and step labels, console copy and run log lines.
 *
 * Step copy answers what the step produces, never how it is implemented, and the stage keys here
 * must line up with the codes in features/project/init/stages.js.
 */
export default {
  stage: {
    foundation: { name: '世界地基', subtitle: '设定与地理落点' },
    cast: { name: '核心角色', subtitle: '角色阵容与档案' },
    residents: { name: '世界居民', subtitle: '普通居民与关系网' },
    settle: { name: '世界落成', subtitle: '家族、住所与世界时间' },
    polish: { name: '世界补全', subtitle: '宏观模板与知识库' },
    polishDaily: { name: '世界补全', subtitle: '知识库与素材' }
  },
  step: {
    worldview: { label: '世界观定稿', short: '世界观', hint: '检查名称与 3 个分节，不调用 AI' },
    locations: { label: '提取地点', short: '地点', hint: '得到城市、遗迹、地标' },
    cast: { label: '角色阵容与关系网', short: '阵容', hint: '核心角色名单与彼此的关系' },
    characters: { label: '生成角色档案', short: '档案', hint: '补全 11 个维度' },
    npcs: { label: '普通居民（补位）', short: '居民', hint: '先补关系网的空位，再添新关系居民' },
    relations: { label: '关系校验与落边', short: '关系', hint: '落边、校验并修正整张关系网' },
    family: { label: '家族与基因', short: '家族', hint: '只补档案与基因，不建亲缘关系' },
    worldMap: { label: '世界地图与住所', short: '地图', hint: '区域与每人的住所' },
    worldTime: { label: '设定世界时间', short: '时间', hint: '推断故事开始的日期' },
    macro: { label: '宏观社会模板', short: '宏观', hint: '生成宏观社会基线' },
    knowledge: { label: '知识向量化', short: '知识库', hint: '同步到知识库' }
  },
  stepState: {
    done: '已完成',
    skipped: '已跳过',
    failed: '失败',
    running: '进行中',
    ready: '待执行',
    pending: '未开始'
  },
  stageState: {
    done: '已完成',
    running: '进行中',
    failed: '有失败',
    ready: '部分完成',
    pending: '未开始'
  },
  rail: {
    label: '初始化阶段',
    count: '{done}/{total}'
  },
  console: {
    eyebrow: '世界创建',
    worldFallback: '这个世界',
    start: '开始创建世界',
    resume: '继续创建世界',
    progressLabel: '世界初始化进度',
    required: '必需步骤 {done}/{total}',
    elapsed: '已用 {elapsed}',
    pausing: '正在暂停…',
    pauseTitle: '暂停（当前步骤跑完才会暂停）',
    pause: '暂停',
    refreshing: '刷新状态',
    refresh: '刷新状态',
    railTitle: '创建流程',
    stageSummary: '{stages} 段 {steps} 步，按顺序执行',
    ready: '世界已就绪',
    readyDesc: '必需步骤已完成',
    readyDegraded: '，部分可选内容未生成（不影响世界运行）',
    enterWorld: '进入世界',
    viewResult: '查看生成结果',
    backSummary: '返回摘要',
    optional: '可选',
    rerun: '重做',
    run: '执行',
    skip: '跳过',
    statusLoading: '正在读取世界状态…',
    statusRunning: '正在执行「{step}」',
    statusRunningStage: '正在执行「{step}」 · {stage}',
    statusComplete: '初始化已完成',
    statusCompleteDegraded: '初始化已完成（部分可选内容未生成）',
    statusPaused: '已暂停 · 下一步是「{step}」',
    statusInProgress: '进行中 · 下一步是「{step}」',
    statusIdle: '还没有开始，点按钮一次跑完',
    nextEnterWorld: '进入世界',
    itemCount: '{count} 项',
    summary: {
      locations: '地点',
      cast: '核心角色',
      cards: '角色档案',
      npcs: '普通居民',
      relations: '关系'
    }
  },
  duration: {
    seconds: '{value} 秒',
    minutes: '{minutes} 分 {seconds} 秒',
    hours: '{hours} 小时 {minutes} 分'
  },
  page: {
    eyebrow: '世界初始化',
    start: '开始初始化',
    resume: '继续初始化',
    backToWorld: '返回世界',
    missingTitle: '找不到这个世界',
    missingDesc: '它可能已经被删除。回世界画廊看看其它世界。',
    backToGallery: '返回世界画廊'
  },
  log: {
    roundPrefix: '第 {round} 轮',
    waitingBackground: '「{step}」正在后台执行，等待它结束…',
    waitFinished: '「{step}」已在后台完成',
    waitUnfinished: '「{step}」已结束（未成功）',
    waitTimeout: '「{step}」等待超时，请刷新状态后重试',
    startStep: '开始「{step}」',
    startOptional: '开始「{step}」（可选步骤）',
    stageProgress: '阶段 {index}/{total} · {name}',
    doneWithCost: '「{step}」完成（耗时 {cost}）',
    disconnected: '连接中断',
    failed: '失败',
    failedDetail: '「{step}」失败：{message}',
    disconnectedDetail: '「{step}」连接中断：{message}',
    skipByOption: '「{step}」按当前设置跳过：{reason}',
    skipNoReason: '「{step}」按当前设置跳过',
    skipRejected: '「{step}」跳过未生效：{reason}',
    unknownReason: '未知原因',
    noWorld: '还没有选择世界',
    fullRebuild: '全量重建（已完成的内容会被重新生成）',
    startInit: '开始初始化（已生成的内容会自动跳过）',
    closedInSetup: '你在创建设置里关闭了这一步',
    alreadyExists: '「{step}」已存在，跳过',
    requiredStopped: '「{step}」是必需步骤，本轮在此停住。修复后可从这里继续。',
    optionalContinued: '「{step}」失败但不影响世界运行，继续下一步',
    paused: '已暂停：当前步骤已完成，未开始新的步骤',
    finished: '初始化完成，世界已就绪',
    stepFailedCallback: '「{step}」执行失败',
    pauseRequested: '已请求暂停：当前步骤结束后停止（AI 调用进行中，无法立即中断）',
    rerunStep: '单独重跑「{step}」…',
    manualSkip: '手动跳过',
    loadFailed: '读取初始化状态失败',
    execFailed: '执行失败',
    panel: {
      title: '运行日志',
      live: '实时',
      lines: '{count} 行',
      elapsed: '已用 {elapsed}',
      levelAria: '日志级别',
      levels: { all: '全部', warn: '警告', error: '错误' },
      followOn: '自动滚动：开',
      followOff: '自动滚动：已暂停',
      copyAll: '复制全部日志',
      clear: '清空日志',
      expand: '展开日志',
      collapse: '收起日志',
      emptyFiltered: '当前筛选下没有日志',
      emptyIdle: '开始创建后，这里显示每一步日志',
      jump: '回到最新 ↓',
      copied: '已复制全部日志',
      copyEmpty: '暂无日志可复制',
      copyFailed: '复制失败：当前环境不支持剪贴板'
    }
  }
}
