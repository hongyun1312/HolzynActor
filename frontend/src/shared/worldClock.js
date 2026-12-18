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
 * World clock helpers shared by the map, the dashboard, the live view and the gallery.
 *
 * The backend keeps one continuous authoritative time and lets the engine catch up in steps. These
 * helpers reproduce that model locally: the flowing clock interpolates from an anchor, the engine
 * position interpolates but clamps to one perception tick, and both freeze while paused.
 *
 * Text is built from the message catalog and matches the backend formatWorldTimeMinute for the
 * active language, so an interpolated value and a backend string read the same.
 */
import { t } from '@/i18n'

/** One game day in seconds, matching WorldClockService.SECONDS_PER_DAY. */
const SECONDS_PER_DAY = 86400
/** One game month is 30 days. */
const SECONDS_PER_MONTH = 30 * SECONDS_PER_DAY
/** One game year is 12 months, 360 days. */
const SECONDS_PER_YEAR = 12 * SECONDS_PER_MONTH

/**
 * Interpolate the flowing game second: anchor plus elapsed real time times the rate.
 *
 * Paused freezes at the anchor, and a missing anchor or a non positive rate also falls back to it.
 * The result is floored because the backend reasons in whole seconds.
 */
export function gameSecondNow(anchorGameSecond, refRealTime, rate, paused, now) {
  const base = Math.max(0, Math.floor(Number(anchorGameSecond) || 0))
  if (Number(paused)) return base
  const r = Number(rate) || 0
  // Number(null) is 0, so the raw value is checked before conversion; a zero anchor is a valid
  // epoch timestamp and still interpolates.
  if (refRealTime == null || Number.isNaN(Number(refRealTime)) || Number(refRealTime) < 0 || r <= 0) return base
  const ref = Number(refRealTime)
  const elapsedMs = (now ?? Date.now()) - ref
  if (elapsedMs <= 0) return base
  return base + Math.floor((elapsedMs / 1000) * r)
}

/**
 * Interpolate the engine position.
 *
 * The engine advances in perception ticks, so interpolating the flowing clock would run ahead
 * whenever AI is slow. Clamping to one tick keeps the display smooth inside a scan and frozen
 * between scans, which is the moment the world has actually reached.
 */
export function engineSecondNow(engineGameSecond, engineRefRealTime, rate, paused, engineTickGameSeconds, now) {
  const base = Math.max(0, Math.floor(Number(engineGameSecond) || 0))
  if (Number(paused)) return base
  const r = Number(rate) || 0
  if (engineRefRealTime == null || Number.isNaN(Number(engineRefRealTime)) || Number(engineRefRealTime) < 0 || r <= 0) {
    return base
  }
  const ref = Number(engineRefRealTime)
  const elapsedMs = (now ?? Date.now()) - ref
  if (elapsedMs <= 0) return base
  const tick = Number(engineTickGameSeconds) > 0 ? Number(engineTickGameSeconds) : 300
  const elapsed = Math.floor((elapsedMs / 1000) * r)
  return base + Math.min(elapsed, tick)
}

/**
 * Calendar fields of a game moment, already padded to their display width.
 *
 * This is the single decomposition used by formatters, because the rendered date wording is
 * language dependent and must not be parsed back out of display text.
 */
export function worldTimeParts(gameSecond) {
  const gs = Math.max(0, Math.floor(Number(gameSecond) || 0))
  const p = (n) => String(n).padStart(2, '0')
  return {
    year: String(Math.floor(gs / SECONDS_PER_YEAR) + 1).padStart(4, '0'),
    month: p((Math.floor(gs / SECONDS_PER_MONTH) % 12) + 1),
    day: p((Math.floor(gs / SECONDS_PER_DAY) % 30) + 1),
    hour: p(Math.floor(gs / 3600) % 24),
    minute: p(Math.floor(gs / 60) % 60),
    second: p(gs % 60)
  }
}

/** Day label for a calendar decomposition, without the calendar name. */
export function formatWorldDateLabel(parts) {
  return t('common.clock.date', { year: parts.year, month: parts.month, day: parts.day })
}

/**
 * Full world calendar text down to the minute, for example the calendar name then the date.
 *
 * The calendar is 24 hours a day, 30 days a month and 12 months a year; second zero is year one,
 * month one, day one at midnight.
 */
export function formatWorldTimeMinute(gameSecond, calendarName) {
  const parts = worldTimeParts(gameSecond)
  const cal = (calendarName && String(calendarName).trim()) || t('common.clock.defaultCalendar')
  return t('common.clock.full', {
    calendar: cal,
    year: parts.year,
    month: parts.month,
    day: parts.day,
    hour: parts.hour,
    minute: parts.minute
  })
}

/** Compact form used when no calendar name is available: the day number plus the time of day. */
export function formatCompactDayTime(gameSecond) {
  const gs = Math.max(0, Math.floor(Number(gameSecond) || 0))
  const day = Math.floor(gs / SECONDS_PER_DAY) + 1
  const hour = Math.floor(gs / 3600) % 24
  const min = Math.floor(gs / 60) % 60
  const p = (n) => String(n).padStart(2, '0')
  return t('common.clock.compact', { day, time: `${p(hour)}:${p(min)}` })
}

/**
 * Day counter of a world as the player experiences it: created today means day 1, and two more
 * game days make day 3.
 *
 * The backend sends elapsed game seconds, not the calendar position: explicit clock changes
 * (initial anchoring, calibration in settings, test fast forward) shift the baseline by the same
 * amount, so a world moved forward ten years still shows the same day number.
 */
export function formatElapsedDay(elapsedGameSecond) {
  const s = Math.max(0, Math.floor(Number(elapsedGameSecond) || 0))
  return t('common.clock.elapsedDay', { day: Math.floor(s / SECONDS_PER_DAY) + 1 })
}

/**
 * Parse a server supplied calendar text in either supported language.
 *
 * The payload mixes the calendar name with the date, and the wording differs per language. Both
 * patterns are accepted so callers can work with fields instead of matching display text.
 */
export function parseWorldTimeText(text) {
  const value = String(text || '').trim()
  if (!value) return null
  const chinese = /^(.*?)\s+(\d{4})年(\d{2})月(\d{2})日\s+(\d{2})时(\d{2})分(?:(\d{2})秒)?$/.exec(value)
  if (chinese) {
    return {
      calendarName: chinese[1].trim(),
      year: chinese[2],
      month: chinese[3],
      day: chinese[4],
      hour: chinese[5],
      minute: chinese[6],
      second: chinese[7] || '00'
    }
  }
  const english = /^(.*?), year (\d{4}), month (\d{2}), day (\d{2}), (\d{2}):(\d{2})(?::(\d{2}))?$/.exec(value)
  if (english) {
    return {
      calendarName: english[1].trim(),
      year: english[2],
      month: english[3],
      day: english[4],
      hour: english[5],
      minute: english[6],
      second: english[7] || '00'
    }
  }
  return null
}

/**
 * Calendar name parsed from a full game time text.
 *
 * The payload is a single text such as the calendar name followed by the date, so the name is
 * everything before the first space. Null means the text carries no name and the caller should
 * use the compact form.
 */
export function calendarNameOf(gameTimeText) {
  if (!gameTimeText) return null
  const text = String(gameTimeText).trim()
  const parsed = parseWorldTimeText(text)
  if (parsed?.calendarName) return parsed.calendarName
  const idx = text.indexOf(' ')
  const prefix = (idx > 0 ? text.slice(0, idx) : text).trim()
  return prefix || null
}
