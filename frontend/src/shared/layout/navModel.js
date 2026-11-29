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
 * 前端导航模型（项目空间信息架构的**唯一权威**）。
 *
 * <p>职责：把「项目空间有哪些功能入口、归属哪个区、用什么图标、排在什么位置」集中成一份纯数据，
 * 供 `<DomainSidebar>` / `<ShellTopbar>` / `<CommandPalette>` / 快捷键共用——任何新增入口只改本文件，
 * 不在组件里另写一份清单。</p>
 *
 * <p>组织方式按**用户想做的事**分组，而不是按数据表分组：</p>
 * <ul>
 *   <li>世界：看世界怎么运转——地图、直播、时间线、设定；</li>
 *   <li>人物：看人——角色、对话、人群、关系、谱系；</li>
 *   <li>档案：看沉淀下来的东西——记忆、知识、归档；</li>
 *   <li>设置：外观、模型、数据。</li>
 * </ul>
 *
 * <p>约束：</p>
 * <ul>
 *   <li>只描述**相对路径**（不含 /world/:id 前缀），由 {@link itemPath} 拼装，切换世界自动跟随；</li>
 *   <li>`aliases` 用于「同一入口吸纳旧路由」：旧深链仍可直接访问，但侧栏高亮落回主入口；</li>
 *   <li>`hiddenInSidebar` 的入口不进侧栏，仍可从命令面板与深链到达（一次性流程、低频页）；</li>
 *   <li>图标名必须是已注册名称（Element Plus 兼容名或 ic_public_* 文件名），否则渲染为空；</li>
 *   <li>本文件**零依赖**（不 import vue / router），可在任何环境安全引用。</li>
 * </ul>
 */

/**
 * 运行模式（**运行契约**，与界面不是同一层概念）。
 *
 * <p>模式回答「这一层在运行什么」：世界的时钟走不走、这一层的写入边界在哪、每 tick 的 AI 预算是谁的。
 * 模式能力矩阵的唯一来源是后端 `GET /api/modes/capabilities`，前端不复制一份，避免后端调整后界面仍按旧清单裁剪。</p>
 *
 * <p>`routeReady=false` 表示这一模式暂时没有可进入的页面：切换器仍显示它（用户需要知道有这个模式、
 * 以及为什么现在进不去），但点击置灰而不是跳到一个不存在的路由。</p>
 */
export const MODES = [
  {
    key: 'world',
    name: '世界模式',
    short: '世界',
    icon: 'ic_public_worldclock',
    desc: '世界按引擎时钟推进 · 角色在其中生活',
    landing: 'sandbox',
    routeReady: true
  },
  {
    key: 'chat',
    name: '聊天模式',
    short: '聊天',
    icon: 'ic_public_message',
    desc: '世界冻结 · 只与角色对话',
    landing: 'chat',
    routeReady: true
  },
  {
    key: 'companion',
    name: '陪伴模式',
    short: '陪伴',
    icon: 'ic_public_contacts',
    desc: '没有世界 · 角色按真实时间生活',
    landing: '/companion',
    routeReady: true
  }
]

/** 取模式元信息（未知 key 回退到世界模式） */
export function modeInfo(key) {
  return MODES.find((m) => m.key === key) || MODES[0]
}

/**
 * 陪伴空间的顶层路径。
 *
 * <p>它是**项目外**的路径（不挂在 `/world/:id` 下）：陪伴角色可以不属于任何世界，
 * 把项目塞进 URL 就等于宣称"必须先打开一个世界才能陪她说话"。</p>
 */
export const COMPANION_HOME = '/companion'

/**
 * 四个功能区的顺序即侧栏分组顺序。
 * <p>`desc` 只用于命令面板与抽屉提示，不渲染成侧栏副标题——侧栏保持一行一名。</p>
 */
export const DOMAINS = [
  { key: 'world', name: '世界', icon: 'ic_public_worldclock', order: 1, desc: '地图、直播与时间' },
  { key: 'cast', name: '人物', icon: 'ic_public_contacts', order: 2, desc: '角色、对话与关系' },
  { key: 'mind', name: '档案', icon: 'ic_public_folder', order: 3, desc: '记忆、知识与归档' },
  { key: 'settings', name: '设置', icon: 'ic_public_settings', order: 4, desc: '外观、模型与数据' }
]

/** 兼容旧调用方：项目空间已无「置顶项」这一层，保留空数组避免引用方报错 */
export const PINNED_ITEMS = []

/**
 * 项目空间导航项（侧栏按 {@link DOMAINS} 的顺序分组渲染）。
 *
 * <p>字段：key 唯一标识；domain 归属区；path 相对路径；aliases 可直达的等价路径；
 * hiddenInSidebar 不进侧栏（仅命令面板与深链可达）；capability 受运行模式能力矩阵裁剪。</p>
 */
export const NAV_ITEMS = [
  // ===== 区① 世界 =====
  {
    key: 'sandbox',
    domain: 'world',
    name: '世界地图',
    icon: 'ic_gallery_map_all',
    path: 'sandbox',
    capability: 'world.advance',
    desc: '现在这个世界正在发生什么'
  },
  {
    key: 'live',
    domain: 'world',
    name: '世界直播',
    icon: 'ic_public_play',
    path: 'live',
    capability: 'world.advance',
    desc: '实时事件流与角色当前行动'
  },
  {
    key: 'timeline',
    domain: 'world',
    name: '时间线',
    icon: 'ic_public_clock',
    path: 'timeline',
    capability: 'world.advance',
    desc: '按时间回看事件与行动'
  },
  {
    key: 'world-detail',
    domain: 'world',
    name: '世界设定',
    icon: 'ic_public_file',
    path: 'world',
    aliases: ['world/edit'],
    desc: '世界观全文与结构化设定'
  },
  // 概览与图谱是低频只读页：保留路由与命令面板入口，不占用侧栏行。
  {
    key: 'dashboard',
    domain: 'world',
    name: '项目概览',
    icon: 'ic_public_home',
    path: 'dashboard',
    capability: 'world.advance',
    hiddenInSidebar: true,
    desc: '项目统计与最近动态'
  },
  {
    key: 'world-graph',
    domain: 'world',
    name: '世界图谱',
    icon: 'ic_public_connection',
    path: 'graph',
    capability: 'world.advance',
    hiddenInSidebar: true,
    desc: '时间、地点、角色、事件、关系、势力'
  },

  // ===== 区② 人物 =====
  {
    key: 'characters',
    domain: 'cast',
    name: '角色',
    icon: 'ic_public_contacts',
    path: 'characters',
    desc: '角色档案、记忆与状态'
  },
  // 对话：世界运行中的对话与冻结后的对谈是同一件事的两种状态，入口合并为一个。
  {
    key: 'chat',
    domain: 'cast',
    name: '对话',
    icon: 'ic_public_message',
    path: 'chat',
    aliases: ['dialogue'],
    desc: '与角色说话'
  },
  {
    key: 'crowds',
    domain: 'cast',
    name: '人群',
    icon: 'ic_public_comments',
    path: 'crowds',
    desc: '普通角色名单与调度'
  },
  {
    key: 'topology',
    domain: 'cast',
    name: '关系',
    icon: 'ic_public_connection',
    path: 'topology',
    capability: 'relation.multi-role',
    desc: '角色关系网络'
  },
  {
    key: 'lineage',
    domain: 'cast',
    name: '谱系',
    icon: 'ic_public_albums',
    path: 'lineage',
    desc: '血缘谱系与基因档案'
  },

  // ===== 区③ 档案 =====
  {
    key: 'world-memory',
    domain: 'mind',
    name: '项目记忆',
    icon: 'ic_public_time',
    path: 'world-memory',
    capability: 'memory.tiered',
    desc: '编年史与实体状态'
  },
  {
    key: 'knowledge',
    domain: 'mind',
    name: '知识库',
    icon: 'ic_public_highlight',
    path: 'knowledge',
    capability: 'memory.tiered',
    desc: '文档、检索与大事记'
  },
  {
    key: 'archive',
    domain: 'mind',
    name: '记忆归档',
    icon: 'ic_public_folder',
    path: 'archive',
    capability: 'memory.tiered',
    desc: '超龄记忆冷存储'
  },

  // ===== 区④ 设置 =====
  // 设置是一个入口：进入后由设置页自己的页内标签切换子页，侧栏不再被 8 个设置子项淹没。
  {
    key: 'settings-entry',
    domain: 'settings',
    name: '设置',
    icon: 'ic_public_settings',
    path: 'settings/general',
    aliases: [
      'settings/apis',
      'settings/decision-model',
      'settings/prompts',
      'settings/usage',
      'settings/appearance',
      'settings/assistant',
      'settings/player-profile',
      'settings/update',
      'dialogue/settings/general',
      'dialogue/settings/apis',
      'dialogue/settings/decision-model',
      'dialogue/settings/prompts',
      'dialogue/settings/usage',
      'dialogue/settings/appearance',
      'dialogue/settings/assistant',
      'dialogue/settings/update',
      'dialogue/player-profile'
    ],
    desc: '通用、模型、外观与数据'
  },
  {
    key: 'usage',
    domain: 'settings',
    name: 'AI 用量',
    icon: 'ic_public_view_list',
    path: 'settings/usage',
    hiddenInSidebar: true,
    desc: 'Token、场景与模型用量'
  }
]

/**
 * 设置子页清单（**唯一事实来源**）。
 * <p>设置页的页内标签、命令面板条目都从这里派生，避免两处各写一份而漂移。</p>
 * <p>{@code rel} 为相对 `settings/` 的路径段，绝对路径由使用方按界面前缀拼接。</p>
 */
export const SETTINGS_SUB_ITEMS = [
  { key: 'general', rel: 'general', name: '通用', icon: 'ic_public_settings', desc: '账户、主题、世界时钟、导入导出' },
  { key: 'apis', rel: 'apis', name: 'API 配置', icon: 'ic_public_connection', desc: '模型供应商与密钥' },
  {
    key: 'decision-model',
    rel: 'decision-model',
    name: '决策模型',
    icon: 'ic_public_security',
    desc: '本地推理与远程 API'
  },
  { key: 'prompts', rel: 'prompts', name: 'Prompt', icon: 'ic_public_edit', desc: '场景模板与版本' },
  { key: 'usage', rel: 'usage', name: 'AI 用量', icon: 'ic_public_view_list', desc: 'Token 与模型用量' },
  { key: 'appearance', rel: 'appearance', name: '界面', icon: 'ic_public_highlight', desc: '面板宽度、信息密度与导览' },
  { key: 'assistant', rel: 'assistant', name: '助手', icon: 'ic_public_message', desc: '项目助手与 docs 索引' },
  {
    key: 'player-profile',
    rel: 'player-profile',
    name: '玩家档案',
    icon: 'ic_public_contacts',
    desc: '你的 persona 与角色关系'
  },
  { key: 'update', rel: 'update', name: '更新与备份', icon: 'ic_public_download', desc: '检查更新、备份与回滚' }
]

/** 兼容旧调用方：项目空间已不使用独立界面，保留空数组避免引用方报错 */
export const DIALOGUE_ITEMS = []
export const DIALOGUE_SETTINGS_ITEMS = []
export const DIALOGUE_SECTIONS = []

/**
 * 抽屉面板清单（**唯一事实来源**）。
 *
 * <p>AppShell 用它构建全部抽屉，ShellTopbar 用它渲染顶栏「面板」下拉；
 * 两处共用同一份元数据，避免"顶栏列了一组、侧栏列了另一组"的漂移。</p>
 */
export const DRAWER_PANELS = [
  {
    id: 'cast',
    title: '人物',
    icon: 'ic_public_contacts',
    hint: '角色 / 人群 / 关系 / 谱系',
    side: 'left',
    width: 320
  },
  { id: 'mind', title: '档案', icon: 'ic_public_folder', hint: '项目记忆 / 知识库 / 归档', side: 'left', width: 320 },
  { id: 'world', title: '世界', icon: 'ic_public_worldclock', hint: '地图 / 直播 / 时间线', side: 'left', width: 320 },
  {
    id: 'ai-runtime',
    title: 'AI 运行状态',
    icon: 'ic_public_spinner',
    hint: '推理中 / 最近调用 / 失败',
    side: 'right',
    width: 380
  },
  { id: 'help', title: '帮助与快捷键', icon: 'ic_public_file', hint: '快捷键与上手教程', side: 'right', width: 360 }
]

/**
 * 顶部图标抽屉栏入口（酒馆式肌肉记忆的载体）。
 *
 * <p>常驻无标签图标按 3 组分（PatternFly：工具条内完整展示的动作 ≤3；Apple HIG：分组 ≤3）：
 * 1 = 定位（面板）；2 = 运行观测（AI 状态）；3 = 显示与帮助（密度/主题/帮助）。</p>
 */
export const TOPBAR_ENTRIES = [
  { key: 'panels', name: '面板', icon: 'ic_public_view_list', kind: 'panels', group: 1, hint: '人物 / 档案 / 世界' },
  {
    key: 'ai-runtime',
    name: 'AI 运行状态',
    icon: 'ic_public_spinner',
    kind: 'panel',
    target: 'ai-runtime',
    group: 2,
    hint: '推理中 / 排队 / 今日失败'
  },
  {
    key: 'help',
    name: '帮助与快捷键',
    icon: 'ic_public_file',
    kind: 'panel',
    target: 'help',
    group: 3,
    hotkey: '?',
    hint: '快捷键与上手教程'
  }
]

/** 取某区下的导航项（按 NAV_ITEMS 声明顺序，默认排除不进侧栏的项） */
export function itemsOfDomain(domain, { includeHidden = false } = {}) {
  return NAV_ITEMS.filter((i) => i.domain === domain && (includeHidden || !i.hiddenInSidebar))
}

/** 判断某导航项是否对应当前路由路径（含 aliases 与子路径前缀匹配） */
export function isItemActive(item, currentPath, projectId) {
  const paths = [item.path, ...(item.aliases || [])]
  return paths.some((p) => {
    const full = itemPath(projectId, p)
    return currentPath === full || currentPath.startsWith(full + '/')
  })
}

/** 拼装项目内绝对路径（`/world/:id/<rel>`）；projectId 为空时返回 `#`（调用方应避免渲染） */
export function itemPath(projectId, relPath) {
  if (projectId === null || projectId === undefined || projectId === '') return '#'
  return `/world/${projectId}/${relPath}`
}

/** 由当前路由路径反查命中的导航项（用于侧栏高亮与顶栏标题） */
export function findItemByPath(currentPath, projectId) {
  const hits = NAV_ITEMS.filter((i) => isItemActive(i, currentPath, projectId))
  if (!hits.length) return null
  // 按「命中路径长度」降序：最具体的条目优先，避免前缀遮蔽更具体的条目
  hits.sort((a, b) => matchPathLen(b, currentPath, projectId) - matchPathLen(a, currentPath, projectId))
  return hits[0]
}

/** 条目命中的最长路径长度（用于 findItemByPath 的优先级排序） */
function matchPathLen(item, currentPath, projectId) {
  const paths = [item.path, ...(item.aliases || [])]
  let max = 0
  for (const p of paths) {
    const full = itemPath(projectId, p)
    if (full !== '#' && currentPath.startsWith(full)) max = Math.max(max, full.length)
  }
  return max
}

/** 取区元信息 */
export function domainOf(key) {
  return DOMAINS.find((d) => d.key === key) || null
}

/**
 * 侧栏分组（世界 / 人物 / 档案 / 设置）。
 * <p>单条目分组（设置）由 SideNav 扁平化为直达项，不渲染「组头 + 同名子项」两层。</p>
 */
export function sectionsOfInterface() {
  return DOMAINS.map((d) => ({
    key: d.key,
    name: d.name,
    icon: d.icon,
    items: itemsOfDomain(d.key).map((i) => ({ ...i }))
  })).filter((s) => s.items.length > 0)
}

/** 全部导航项（含不进侧栏的低频页），供命令面板与快捷键使用 */
export function allNavItems() {
  return [...NAV_ITEMS]
}

/**
 * 兼容旧调用方：界面（浮生 / 对谈）不再是导航分层。
 * <p>返回固定值，调用方按「项目空间单壳」理解即可。</p>
 */
export function interfaceOfPath() {
  return 'fusheng'
}

export function interfaceInfo() {
  return { key: 'fusheng', name: '世界', desc: '' }
}

export function itemsOfInterface() {
  return allNavItems()
}
