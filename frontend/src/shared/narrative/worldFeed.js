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
 * 世界事件 → 用户能读的一句话（shared/narrative）。
 *
 * <p><b>为什么要有这一层</b>：事件表是按机器可用的视角写的。同一件事会同时留下
 * {@code relation}（好感 100→100（Δ0））、{@code world_frame}（消息传到了西岸盐田）与
 * {@code action}（正文带「（目标：X） 理由：…」，那一整段是给提示词用的）。
 * 直接按 id 倒序上屏，用户看到的是数值账本和流程日志，而不是「谁做了什么」。
 * 这里只做两件事：只保留「有人动了」的事实类事件，把每条压成一句短话。</p>
 *
 * <p><b>口径</b>：场景层的展示需求，不改变任何事件语义；事件原样仍在库里，
 * 调试页/因果链读到的还是完整字段。</p>
 */
import { formatWorldTimeMinute } from '@/shared/worldClock'

/** 值得出现在「此刻动态」里的事件类别 → 徽标文案 */
const KIND_BADGE = {
  action: '行动',
  move_encounter: '相遇',
  dialog: '交谈',
  fact: '约定',
  world: '世界',
  event: '世界'
}

/** 一句话的最大长度（再长就截断；用户不需要读完整段推理） */
const MAX_TEXT = 46

/** 世界时间文本的拆分式：「潮汐历 1050年03月17日 08时05分」 */
const TIME_RE = /^(.*?)\s*(\d{4})年(\d{2})月(\d{2})日\s*(\d{2})时(\d{2})分$/

/**
 * 世界时间的短口径：日期进分组标题，行内只留时分。
 *
 * <p>逐个事件写全「潮汐岛·月相纪历 1050年03月19日 08时00分」时，一行里 20 多个字全是时间，
 * 事件本身反而被挤掉；同一屏里这些字段还完全重复。这里只保留「日期」做分组标题、
 * 「时:分」做行内时间，完整文本放在 title 里供悬停查看。</p>
 *
 * @param {number} gameSecond 游戏总秒数
 * @param {string} [calendarName] 历法名
 * @returns {{dayLabel: string, time: string, full: string}} 短日期 / 短时刻 / 完整文本
 */
export function compactTime(gameSecond, calendarName) {
  const full = formatWorldTimeMinute(gameSecond, calendarName)
  const m = TIME_RE.exec(full)
  if (!m) return { dayLabel: '', time: full, full }
  return {
    dayLabel: `${m[2]}年${m[3]}月${m[4]}日`,
    time: `${m[5]}:${m[6]}`,
    full
  }
}

/**
 * 该事件类别是否属于「有人做了什么」。
 *
 * @param {string} kind 事件类别
 * @returns {boolean} true=可进用户视角的动态流
 */
export function isNarrativeKind(kind) {
  return Object.prototype.hasOwnProperty.call(KIND_BADGE, String(kind || ''))
}

/**
 * 去掉只对模型有意义的字段：目标、理由、类型。
 *
 * @param {string} text 事件正文
 * @returns {string} 干净的一句话
 */
export function stripInternal(text) {
  return String(text || '')
    .replace(/（目标[:：][^）]*）/g, '')
    .replace(/\(目标[:：][^)]*\)/g, '')
    .replace(/（类型[:：][^）]*）/g, '')
    .replace(/\(类型[:：][^)]*\)/g, '')
    .replace(/\s*理由[:：][\s\S]*$/, '')
    .replace(/\s+/g, ' ')
    .trim()
}

/**
 * 截断到一句话（优先在标点处断开，避免把词切一半）。
 *
 * @param {string} text 文本
 * @param {number} [max] 最大长度
 * @returns {string} 截断结果
 */
export function clipSentence(text, max = MAX_TEXT) {
  const s = String(text || '').trim()
  if (s.length <= max) return s
  const head = s.slice(0, max)
  const cut = Math.max(head.lastIndexOf('，'), head.lastIndexOf('。'), head.lastIndexOf('；'), head.lastIndexOf('、'))
  return (cut >= 12 ? head.slice(0, cut) : head).replace(/[，、；]$/, '') + '…'
}

/**
 * 拆分标题里「谁：做了什么」的前缀。
 *
 * @param {string} title 事件标题
 * @returns {{who: string, body: string}} 人物与正文
 */
function splitTitle(title) {
  const m = /^([^：:]{1,14})[：:]([\s\S]+)$/.exec(String(title || '').trim())
  if (!m) return { who: '', body: String(title || '').trim() }
  return { who: m[1].trim(), body: m[2].trim() }
}

/**
 * 把 npc:12 这类内部引用换成人名（查不到就保留原文，宁可露出编号也不编名字）。
 *
 * @param {string} text 文本
 * @param {(ref: string) => string} [resolveName] 引用解析
 * @returns {string} 替换后的文本
 */
function humanizeRefs(text, resolveName) {
  if (!resolveName || !text) return text
  return String(text).replace(/npc:(\d+)/g, (whole) => resolveName(whole) || whole)
}

/**
 * 对话/闲聊事件：只留「谁和谁在哪儿说了几句话」。
 *
 * <p><b>为什么名单要先单独截出来</b>：一场群聊的参与角色能有十来个，正文里的名单
 * （「第 1 轮：沈伯年、陈老舵、阿禾……在 西侧农耕带 交谈」）轻易超过 30 字。
 * 早先的正则把「轮次 + 名单」当成一个整体限长 30，名单一长就整句匹配失败，
 * 于是每条群聊都退化成「有人在某地聊了几句」——用户读到的全是没有人名的流水。</p>
 *
 * @param {string} content 事件正文（形如「第 1 轮：甲、乙 在 祠堂 交谈；…」或「甲、乙 在 祠堂 交谈；…」）
 * @param {string} title 事件标题（形如「对话 · 祠堂」）
 * @returns {string} 一句话
 */
function describeTalk(content, title) {
  const body = stripInternal(content)
  const round = /第\s*\d+\s*轮[：:]([\s\S]*)$/.exec(body)
  const seg = round ? round[1] : body
  const names = /^(.{1,120}?)\s*在\s*([^，。；]{1,20}?)\s*(?:交谈|说话|闲聊)/.exec(seg)
  const place = /·\s*(.+)$/.exec(String(title || ''))?.[1]?.trim()
  if (names) {
    const who = shortenNames(names[1])
    const where = names[2].replace(/\s+/g, '') || place
    return where ? `${who} 在${where}聊了几句` : `${who} 聊了几句`
  }
  return place ? `有人在${place}聊了几句` : ''
}

/** 名单人数上限（再多就只报前两位 + 总人数，一行读得下去） */
const NAMES_INLINE = 3

/**
 * 把「甲、乙、丙、丁」压成一句读得顺的名单。
 *
 * @param {string} raw 正文里的名单片段（可能带「第 N 轮：」前缀）
 * @returns {string} 「甲、乙、丙」或「甲、乙等十人」
 */
function shortenNames(raw) {
  const list = String(raw || '')
    .replace(/^第\s*\d+\s*轮[：:]/, '')
    .split(/[、,，]/)
    .map((s) => s.replace(/\s+/g, '').trim())
    .filter(Boolean)
  if (list.length <= 1) return list[0] || '有人'
  if (list.length <= NAMES_INLINE) return list.join('、')
  return `${list.slice(0, 2).join('、')}等${CN_NUM[list.length] || list.length}人`
}

/** 人数中文（超出范围回落阿拉伯数字） */
const CN_NUM = { 2: '两', 3: '三', 4: '四', 5: '五', 6: '六', 7: '七', 8: '八', 9: '九', 10: '十' }

/**
 * 单条事件 → 用户视角的一句话。
 *
 * @param {object} ev 事件（后端 world-events 或 SSE scene:event 载荷）
 * @param {object} [opts] 选项
 * @param {(ref: string) => string} [opts.resolveName] npc 引用解析
 * @returns {{badge: string, text: string, gameSecond: number}|null} 不可展示时返回 null
 */
export function describeEvent(ev, { resolveName } = {}) {
  if (!ev) return null
  const kind = String(ev.kind || '')
  const badge = KIND_BADGE[kind]
  if (!badge) return null

  const title = humanizeRefs(ev.title || '', resolveName)
  const content = humanizeRefs(ev.content || '', resolveName)
  const { who, body } = splitTitle(title)
  let text

  if (kind === 'action') {
    // 标题是「阿蘅：叫住小满…」，正文是同一句 + 目标/理由；标题更短更稳。
    // 行动正文常以「阿蘅见天色不对，……」这种第三人称叙述开头——此时再拼一次人名，
    // 动态流里就会出现「阿蘅 阿蘅 见天色不对」。谁先出现就用谁，不重复。
    const action = body || stripInternal(content)
    text = who && !action.startsWith(who) ? `${who} ${action}` : action
  } else if (kind === 'move_encounter') {
    const target =
      /与([^搭]+?)(?:搭话|说话)/.exec(stripInternal(content))?.[1]?.trim() ||
      /[（(]([^）)]+)[）)]/.exec(title)?.[1]?.trim()
    text = target ? `${who || '有人'} 路上遇见 ${target}，打了声招呼` : who ? `${who} 在路上和人打了招呼` : ''
  } else if (kind === 'dialog') {
    text = describeTalk(content, title)
  } else if (kind === 'fact') {
    text = stripInternal(content) || body
  } else {
    text = humanizeRefs(body || stripInternal(content), resolveName)
  }

  text = clipSentence(text)
  if (!text) return null

  const gameSecond =
    Number(ev.gameSecond) > 0 ? Number(ev.gameSecond) : Number(ev.gameHour) > 0 ? Number(ev.gameHour) * 3600 : 0
  return { badge, text, gameSecond, who: who || '' }
}

/**
 * 事件列表 → 按世界时间倒序的动态流（已去重、已压成一句话）。
 *
 * <p><b>为什么去重</b>：实测同一角色同一游戏小时会重复发布同一条行动（最多 25 次），
 * 一条条铺出来像刷屏；同一件事对用户只需要出现一次，保留最新那条。</p>
 *
 * @param {object[]} rows 事件列表（可跨类别）
 * @param {object} [opts] 选项
 * @param {number} [opts.limit] 条数上限
 * @param {(ref: string) => string} [opts.resolveName] npc 引用解析
 * @param {string} [opts.calendarName] 历法名（缺省「世界历」）
 * @returns {object[]} 动态流（{time, dayLabel, badge, text, eventId, causeEventId, importance, gameSecond}）
 */
export function buildWorldFeed(rows, { limit = 40, resolveName, calendarName, perWho = 4 } = {}) {
  const items = []
  for (const ev of rows || []) {
    const described = describeEvent(ev, { resolveName })
    if (!described) continue
    items.push({
      ...described,
      eventId: ev.id ?? ev.eventId ?? null,
      causeEventId: ev.causeEventId ?? null,
      importance: ev.importance ?? null
    })
  }
  items.sort((a, b) => b.gameSecond - a.gameSecond)

  const seen = new Set()
  const perCharacter = new Map()
  const out = []
  for (const it of items) {
    // 同一个人 + 同一句话的开头 → 视为同一件事的重复发布
    const key = `${it.who}|${it.text.slice(0, 8)}`
    if (seen.has(key)) continue
    // 单个角色不能刷屏：同一屏里一个人最多四条，其余先让给别的角色
    const count = perCharacter.get(it.who) || 0
    if (it.who && count >= perWho) continue
    seen.add(key)
    if (it.who) perCharacter.set(it.who, count + 1)
    const short = it.gameSecond > 0 ? compactTime(it.gameSecond, calendarName) : { dayLabel: '', time: '', full: '' }
    out.push({
      ...it,
      time: short.time,
      dayLabel: short.dayLabel,
      fullTime: short.full
    })
    if (out.length >= limit) break
  }
  return out
}

/**
 * 每个角色最近一次行动（角色面板用；同一个人只留最新一条）。
 *
 * @param {object[]} feed {@link buildWorldFeed} 的结果
 * @returns {Map<string, object>} 角色名 → 动态行
 */
export function latestActionByWho(feed) {
  const map = new Map()
  for (const it of feed || []) {
    if (it.badge !== '行动') continue
    const name = it.text.split(' ')[0]
    if (name && !map.has(name)) map.set(name, it)
  }
  return map
}
