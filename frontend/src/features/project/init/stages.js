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
 * 世界初始化的「阶段」视图模型（纯数据，无 Vue 依赖）。
 *
 * <p>后端有 11 个严格顺序的初始化步骤（{@code WorldInitStep}），但把它们逐个摊给用户
 * 会得到一条 11 节点的长清单：用户既记不住「角色卡」和「生成角色」为什么要分两次点，
 * 也看不出这 11 步其实只回答 5 个问题。这里把这 11 步按「用户能理解的目标」合并成 5 段，
 * <b>不改变执行顺序，也不改变任何后端语义</b>——分组只是显示与编排的粒度。</p>
 *
 * <p>为什么分组必须保持后端顺序连续（而不是按主题重排）：后端门禁只保证「前面的必需步骤已完成」，
 * 重排会让「世界时间」跑到「家族/地图」之前，而后者会写入住所与代际数据，先跑时间再补数据
 * 会让观测口径前后不一致。因此 {@link INIT_STAGES} 的 steps 数组必须与后端枚举同序。</p>
 */

/**
 * 初始化步骤元信息（编码与后端 {@code WorldInitStep.code()} 一一对应）。
 *
 * <p>文案面向用户写「这一步会得到什么」，不写实现细节（提示词、AI 调用次数）。</p>
 */
export const INIT_STEP_META = {
  worldview: {
    label: '世界观定稿',
    short: '世界观',
    hint: '检查名称与 3 个分节，不调用 AI',
    optional: false,
    weight: 1
  },
  locations: {
    label: '提取地点',
    short: '地点',
    hint: '得到城市、遗迹、地标',
    optional: false,
    weight: 8
  },
  cast: {
    label: '设计角色阵容',
    short: '阵容',
    hint: '确定核心角色名单',
    optional: false,
    weight: 8
  },
  characters: {
    label: '生成角色档案',
    short: '档案',
    hint: '补全 11 个维度',
    optional: false,
    weight: 12
  },
  npcs: {
    label: '生成普通居民',
    short: '居民',
    hint: '路人、守卫、商贩等',
    optional: false,
    weight: 25
  },
  relations: {
    label: '生成关系网络',
    short: '关系',
    hint: '亲疏、合作、敌对',
    optional: false,
    weight: 22
  },
  family: {
    label: '家族与基因',
    short: '家族',
    hint: '补婚姻与亲子关系',
    optional: true,
    weight: 2
  },
  world_map: {
    label: '世界地图与住所',
    short: '地图',
    hint: '区域、住所与入住角色',
    optional: true,
    weight: 20
  },
  world_time: {
    label: '设定世界时间',
    short: '时间',
    hint: '推断故事开始的日期',
    optional: false,
    weight: 3
  },
  macro: {
    label: '宏观社会模板',
    short: '宏观',
    hint: '生成宏观社会基线',
    optional: true,
    weight: 30
  },
  knowledge: {
    label: '知识向量化',
    short: '知识库',
    hint: '同步到知识库',
    optional: true,
    weight: 20
  }
}

/**
 * 5 段式阶段定义（顺序 = 后端 11 步的连续切片）。
 */
export const INIT_STAGES = [
  {
    key: 'foundation',
    name: '世界地基',
    subtitle: '设定与地理落点',
    icon: 'Location',
    steps: ['worldview', 'locations']
  },
  {
    key: 'cast',
    name: '核心角色',
    subtitle: '角色阵容与档案',
    icon: 'User',
    steps: ['cast', 'characters']
  },
  {
    key: 'residents',
    name: '世界居民',
    subtitle: '普通居民与关系网',
    icon: 'Connection',
    steps: ['npcs', 'relations']
  },
  {
    key: 'settle',
    name: '世界落成',
    subtitle: '家族、住所与世界时间',
    icon: 'Clock',
    steps: ['family', 'world_map', 'world_time']
  },
  {
    key: 'polish',
    name: '世界补全',
    subtitle: '宏观模板与知识库',
    icon: 'Collection',
    steps: ['macro', 'knowledge']
  }
]

/** 后端执行顺序（扁平） */
export const INIT_STEP_ORDER = INIT_STAGES.flatMap((s) => s.steps)

/** 步骤编码 → 所属阶段 */
export const STAGE_BY_STEP = INIT_STAGES.reduce((map, stage) => {
  stage.steps.forEach((code) => {
    map[code] = stage
  })
  return map
}, {})

/** 可选步骤编码集合 */
export const OPTIONAL_STEP_CODES = INIT_STEP_ORDER.filter((code) => INIT_STEP_META[code]?.optional)

/** 取出某阶段的步骤元信息列表（顺序与后端一致） */
export function stepsOfStage(stage) {
  return (stage?.steps || []).map((code) => ({
    code,
    label: INIT_STEP_META[code]?.label || code,
    short: INIT_STEP_META[code]?.short || code,
    hint: INIT_STEP_META[code]?.hint || '',
    optional: !!INIT_STEP_META[code]?.optional
  }))
}

/** 步骤中文名（状态接口偶尔缺 label 时兜底） */
export function stepLabel(code) {
  return INIT_STEP_META[code]?.label || code || ''
}

/**
 * 粗略耗时估计（分钟，向上取整）。
 *
 * <p>只用于「开始前给个预期」：AI 生成的实际耗时与模型、世界观长度强相关，
 * 这里按各步的典型耗时加权求和，宁可给区间也不给精确数字。</p>
 *
 * @param {object} options 运行参数：{ castCount, npcCount, includeFamily, includeMap, includeMacro, includeKnowledge }
 * @returns {{min:number,max:number}} 预计耗时区间（分钟）
 */
export function estimateMinutes(options = {}) {
  const cast = Number(options.castCount) > 0 ? Number(options.castCount) : 6
  const npc = Number(options.npcCount) >= 0 ? Number(options.npcCount) : 5
  let seconds = INIT_STEP_META.worldview.weight
  seconds += INIT_STEP_META.locations.weight
  // 单角色深度档案与单居民实测约 17s / 35s（真实模型、中等长度世界观），固定开销另计
  seconds += INIT_STEP_META.cast.weight + cast * 17
  seconds += INIT_STEP_META.characters.weight + cast * 3
  seconds += INIT_STEP_META.npcs.weight + npc * 35
  seconds += INIT_STEP_META.relations.weight
  if (options.includeFamily !== false) seconds += INIT_STEP_META.family.weight
  if (options.includeMap !== false) seconds += INIT_STEP_META.world_map.weight
  seconds += INIT_STEP_META.world_time.weight
  if (options.includeMacro) seconds += INIT_STEP_META.macro.weight
  if (options.includeKnowledge) seconds += INIT_STEP_META.knowledge.weight
  return {
    min: Math.max(1, Math.round(seconds / 60)),
    max: Math.max(2, Math.round((seconds * 1.7) / 60))
  }
}

/**
 * 步骤在界面上的归一状态。
 *
 * <p>后端同时给 {@code status} 与 {@code satisfied}：前者是「这次点过执行没有」，
 * 后者是「实时数据是否已经存在」。界面只关心后者——用户看到的世界里有没有这些东西，
 * 而不是我们记没记过一笔执行记录。</p>
 *
 * @param {object} step 状态接口返回的步骤对象
 * @returns {'done'|'skipped'|'failed'|'running'|'ready'|'pending'}
 */
export function normalizeStepState(step) {
  if (!step) return 'pending'
  if (step.status === 'FAILED') return 'failed'
  if (step.status === 'RUNNING') return 'running'
  if (step.status === 'SKIPPED') return 'skipped'
  if (step.status === 'DONE' || step.satisfied === true) return 'done'
  return 'pending'
}

/** 该步骤是否已经「有结果」（完成或显式跳过都算） */
export function isStepSettled(step) {
  const state = normalizeStepState(step)
  return state === 'done' || state === 'skipped'
}

/**
 * 聚合某阶段的状态：整段完成 / 正在跑 / 有失败 / 待执行。
 *
 * @param {object} stage 阶段定义
 * @param {Map<string, object>} stepMap 步骤编码 → 状态对象
 * @param {string} runningCode 当前正在执行的步骤编码
 * @returns {'done'|'running'|'failed'|'ready'|'pending'}
 */
export function stageState(stage, stepMap, runningCode) {
  const list = stage?.steps || []
  if (runningCode && list.includes(runningCode)) return 'running'
  let done = 0
  let failed = false
  let running = false
  for (const code of list) {
    const step = stepMap?.get?.(code)
    const state = normalizeStepState(step)
    if (state === 'running') running = true
    if (state === 'failed') failed = true
    if (state === 'done' || state === 'skipped') done += 1
  }
  if (running) return 'running'
  if (done === list.length) return 'done'
  if (failed) return 'failed'
  return done > 0 ? 'ready' : 'pending'
}
