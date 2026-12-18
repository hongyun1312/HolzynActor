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
 * Turns engine events into one readable line for the UI.
 *
 * The engine stores machine-facing rows. The same change can appear as a relation ledger line, a
 * world-frame notice and an action with prompt annotations. Rendering those rows directly shows
 * numbers and boilerplate instead of what happened. This module keeps the narrative kinds, removes
 * prompt-only annotations and compresses each row to a short sentence.
 *
 * Only badges and sentence framing follow the interface language. Names, places and event prose
 * stay as stored because they belong to the world's own language.
 */
import { t } from '@/i18n'
import { formatWorldTimeMinute, formatWorldDateLabel, worldTimeParts } from '@/shared/worldClock'

/** Narrative event kinds and their badge keys. */
const KIND_LABEL_KEY = {
  action: 'narrative.badge.action',
  move_encounter: 'narrative.badge.encounter',
  dialog: 'narrative.badge.dialog',
  fact: 'narrative.badge.fact',
  world: 'narrative.badge.world'
}

/** Longest readable line before it is clipped. */
const MAX_TEXT = 46

/** One game moment as a short date label and HH:MM time. */
export function compactTime(gameSecond, calendarName) {
  const full = formatWorldTimeMinute(gameSecond, calendarName)
  const parts = worldTimeParts(gameSecond)
  return {
    dayLabel: formatWorldDateLabel(parts),
    time: `${parts.hour}:${parts.minute}`,
    full
  }
}

/** Whether an event kind belongs in the narrative feed. */
export function isNarrativeKind(kind) {
  return Object.prototype.hasOwnProperty.call(KIND_LABEL_KEY, String(kind || ''))
}

/** Remove prompt annotations that only the model needs. */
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

/** Clip to one sentence, preferring a punctuation boundary over cutting a word in half. */
export function clipSentence(text, max = MAX_TEXT) {
  const s = String(text || '').trim()
  if (s.length <= max) return s
  const head = s.slice(0, max)
  const marks = ['，', '。', '；', '、', ',', '.', ';']
  const cut = Math.max(...marks.map((mark) => head.lastIndexOf(mark)))
  return (cut >= 12 ? head.slice(0, cut) : head).replace(/[，、；,.;]$/, '') + '…'
}

/** Split a title shaped as "who: what happened". */
function splitTitle(title) {
  const m = /^([^：:]{1,14})[：:]([\s\S]+)$/.exec(String(title || '').trim())
  if (!m) return { who: '', body: String(title || '').trim() }
  return { who: m[1].trim(), body: m[2].trim() }
}

/** Replace internal npc references with resolved names when possible. */
function humanizeRefs(text, resolveName) {
  if (!resolveName || !text) return text
  return String(text).replace(/npc:(\d+)/g, (whole) => resolveName(whole) || whole)
}

/** Chinese numerals used by the compact crowd size phrasing. */
const CN_NUM = { 2: '两', 3: '三', 4: '四', 5: '五', 6: '六', 7: '七', 8: '八', 9: '九', 10: '十' }

/** Inline name limit; longer lists keep two names and a count. */
const NAMES_INLINE = 3

/** Compress a name list into two names plus the crowd size. */
function shortenNames(raw) {
  const list = String(raw || '')
    .replace(/^第\s*\d+\s*轮[：:]/, '')
    .split(/[、,，]/)
    .map((s) => s.replace(/\s+/g, '').trim())
    .filter(Boolean)
  if (!list.length) return t('narrative.feed.someone')
  const separator = t('common.text.listSeparator')
  const shown = list.slice(0, NAMES_INLINE).join(separator)
  if (list.length <= 1) return list[0]
  if (list.length <= NAMES_INLINE) return shown
  return t('narrative.feed.namesAndMore', {
    names: list.slice(0, 2).join(separator),
    others: list.length - 2,
    totalLabel: CN_NUM[list.length] || String(list.length)
  })
}

/** Catch-all action titles the decision layer uses when no concrete action is available. */
const GENERIC_ACTIONS = [
  ['找人说说话', 'narrative.action.lookForSomeone'],
  ['做手头的事', 'narrative.action.keepBusy'],
  ['停下歇一歇', 'narrative.action.stopToRest'],
  ['在附近走走', 'narrative.action.walkNearby'],
  ['四处看看', 'narrative.action.lookAround'],
  ['找点事做', 'narrative.action.findSomethingToDo']
]

/** Return the catalog key when an action title is one of the catch-all phrases. */
function genericAction(action) {
  const text = String(action || '').trim()
  for (const [phrase, key] of GENERIC_ACTIONS) {
    if (text.startsWith(phrase) || text === phrase) return key
  }
  return ''
}

/** Summarize a group conversation without listing every participant. */
function describeTalk(content, title) {
  const body = stripInternal(content)
  const round = /第\s*\d+\s*轮[：:]([\s\S]*)$/.exec(body)
  const seg = round ? round[1] : body
  const names = /^(.{1,120}?)\s*在\s*([^，。；]{1,20}?)\s*(?:交谈|说话|闲聊)/.exec(seg)
  const place = /·\s*(.+)$/.exec(String(title || ''))?.[1]?.trim()
  if (names) {
    const who = shortenNames(names[1])
    const where = names[2].replace(/\s+/g, '') || place
    return where
      ? t('narrative.feed.talkAt', { who, place: where })
      : t('narrative.feed.talkNoPlace', { who })
  }
  return place ? t('narrative.feed.talkAnonymousAt', { place }) : ''
}

/**
 * Describe one event as a sentence and a localized badge.
 *
 * Returns both the badge key and its current label: keyed consumers stay reactive when the
 * language changes, while list builders that only need a snapshot keep working.
 */
export function describeEvent(ev, { resolveName } = {}) {
  if (!ev) return null
  const kind = String(ev.kind || '')
  const badgeKey = KIND_LABEL_KEY[kind]
  if (!badgeKey) return null

  const title = humanizeRefs(ev.title || '', resolveName)
  const content = humanizeRefs(ev.content || '', resolveName)
  const { who, body } = splitTitle(title)
  let text

  if (kind === 'action') {
    // The title is usually shorter and has the same action as the body, which also carries
    // prompt annotations. A third-person body already naming the actor must not repeat the name.
    const action = body || stripInternal(content)
    text = who && !action.startsWith(who) ? `${who} ${action}` : action
    // Catch-all titles are not events. Anchoring them to the place makes the line concrete.
    const generic = genericAction(action)
    const place = ev.locationName ? String(ev.locationName).trim() : ''
    if (generic && place) {
      text = t('narrative.feed.genericActionAt', {
        who: who || t('narrative.feed.someone'),
        place,
        action: t(generic)
      })
    }
  } else if (kind === 'move_encounter') {
    // The title narrates the encounter while the body holds the spoken line; the line is what
    // makes the row feel like a moment instead of a log entry.
    const target =
      /遇见\s*([^，,。；]+)/.exec(body)?.[1]?.trim() ||
      /遇见\s*([^，,。；]+)/.exec(title)?.[1]?.trim() ||
      /[（(]([^）)]+)[）)]/.exec(title)?.[1]?.trim()
    const greet = stripInternal(content)
      .replace(/^[「“"]|[」”"]$/g, '')
      .trim()
    const actor = who || t('narrative.feed.someone')
    if (target) {
      text = greet
        ? t('narrative.feed.encounterWithGreeting', { who: actor, target, greeting: greet })
        : t('narrative.feed.encounter', { who: actor, target })
    } else {
      text = greet || (who ? t('narrative.feed.greetedOnTheWay', { who }) : '')
    }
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
  return { kind, badgeKey, badge: t(badgeKey), text, gameSecond, who: who || '' }
}

/**
 * Turn event rows into one deduplicated, time-ordered feed.
 *
 * The same actor and action can be published repeatedly for one game hour. Keeping one row per
 * sentence and capping each actor avoids a screen that reads like a retry log.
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
    const key = `${it.who}|${it.text.slice(0, 8)}`
    if (seen.has(key)) continue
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

/** Latest action per character, used by the side panels. */
export function latestActionByWho(feed) {
  const map = new Map()
  for (const it of feed || []) {
    if (it.kind !== 'action') continue
    const name = it.who || String(it.text || '').split(' ')[0]
    if (name && !map.has(name)) map.set(name, it)
  }
  return map
}
