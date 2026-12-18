/*
 * Copyright (c) 2026 HONGYUN
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * Single implementation of spotlight (search highlight) semantics.
 *
 * Highlighting used to be reimplemented per page, so the same keyword matched
 * differently in different places: some were case sensitive, some concatenated
 * `v-html` strings so a keyword containing `<` or `&` injected markup, and some threw
 * on regular expression metacharacters such as `[` or `(` and blanked the page.
 * This module fixes the rules and leaves rendering to the component layer:
 *
 * - Case insensitive, in both Chinese and Latin text, so QING matches qing.
 * - Multiple keywords, split on whitespace, each marked independently.
 * - Metacharacters are literal, never interpreted as a pattern.
 * - Output is plain data (`{ text, hit }` segments) for the caller to render with
 *   `<mark>`; no HTML string is ever produced, so injection is impossible.
 * - Overlapping matches merge into one range, which also avoids nested marks.
 * - Windowing centres the first hit instead of truncating the head, otherwise a hit
 *   late in the text would look like it never matched.
 *
 * @module shared/components/spotlight
 */

/** Single-character ellipsis, matching CJK typography rather than three dots */
const ELLIPSIS = '…'

/**
 * Normalise a keyword string or array into a de-duplicated list.
 *
 * A string is split on whitespace; empty entries are dropped and order is preserved.
 */
export function normalizeKeywords(keywords) {
  const raw = Array.isArray(keywords) ? keywords : String(keywords ?? '').split(/\s+/)
  const out = []
  for (const k of raw) {
    const t = String(k ?? '').trim()
    if (t && !out.includes(t)) out.push(t)
  }
  return out
}

/**
 * Escape regular expression metacharacters.
 *
 * Keywords are treated as literals here; this helper exists for a future regex mode.
 */
export function escapeRegExp(s) {
  return String(s ?? '').replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

/**
 * Split text into segments by keyword. Returns data only, never HTML.
 *
 * Without keywords the whole text comes back as one non-matching segment; empty text
 * yields an empty array.
 */
export function splitHighlights(text, keywords) {
  const src = String(text ?? '')
  const terms = normalizeKeywords(keywords)
  if (!src || !terms.length) return src ? [{ text: src, hit: false }] : []

  const lower = src.toLowerCase()
  const lowerTerms = terms.map((t) => t.toLowerCase())

  // Collect every hit range using case insensitive literal matching
  const ranges = []
  for (const term of lowerTerms) {
    let from = 0
    for (;;) {
      const at = lower.indexOf(term, from)
      if (at < 0) break
      ranges.push([at, at + term.length])
      from = at + term.length
    }
  }
  if (!ranges.length) return [{ text: src, hit: false }]

  // Sort then merge overlapping or adjacent ranges; merging yields the longest coverage
  ranges.sort((a, b) => a[0] - b[0] || b[1] - a[1])
  const merged = [ranges[0]]
  for (let i = 1; i < ranges.length; i++) {
    const last = merged[merged.length - 1]
    const cur = ranges[i]
    if (cur[0] <= last[1]) last[1] = Math.max(last[1], cur[1])
    else merged.push(cur)
  }

  const out = []
  let cursor = 0
  for (const [s, e] of merged) {
    if (s > cursor) out.push({ text: src.slice(cursor, s), hit: false })
    out.push({ text: src.slice(s, e), hit: true })
    cursor = e
  }
  if (cursor < src.length) out.push({ text: src.slice(cursor), hit: false })
  return out
}

/**
 * Window the segments around the first hit and add ellipses at the cut edges.
 *
 * `maxLength` of zero or less disables truncation.
 */
export function windowSegments(segments, maxLength) {
  if (!maxLength || maxLength <= 0) return segments
  const total = segments.reduce((n, s) => n + s.text.length, 0)
  if (total <= maxLength) return segments

  // Locate the absolute offset of the first matching segment
  let firstHitAt = -1
  let acc = 0
  for (const s of segments) {
    if (s.hit) {
      firstHitAt = acc
      break
    }
    acc += s.text.length
  }
  // No hit at all: fall back to a plain head truncation
  if (firstHitAt < 0) {
    const head = segments[0].text.slice(0, Math.max(0, maxLength - ELLIPSIS.length))
    return [{ text: head + ELLIPSIS, hit: false }]
  }

  // Centre the hit: a quarter of the window goes to leading context, the rest follows
  const lead = Math.floor(maxLength / 4)
  const start = Math.max(0, firstHitAt - lead)
  const end = Math.min(
    total,
    start + maxLength - (start > 0 ? ELLIPSIS.length : 0) - (start + maxLength < total ? ELLIPSIS.length : 0)
  )

  const out = []
  let acc2 = 0
  for (const s of segments) {
    const s0 = acc2
    const s1 = acc2 + s.text.length
    acc2 = s1
    if (s1 <= start || s0 >= end) continue
    const from = Math.max(0, start - s0)
    const to = Math.min(s.text.length, end - s0)
    out.push({ text: s.text.slice(from, to), hit: s.hit })
  }
  if (start > 0) out.unshift({ text: ELLIPSIS, hit: false })
  if (end < total) out.push({ text: ELLIPSIS, hit: false })
  return out
}

/**
 * Convenience wrapper: text plus keywords to renderable segments, truncated and marked.
 *
 * `maxLength` defaults to zero, which disables truncation.
 */
export function spotlight(text, keywords, maxLength = 0) {
  return windowSegments(splitHighlights(text, keywords), maxLength)
}

/**
 * Whether the text matches any keyword, for list filtering.
 *
 * Shares the highlight rules so a filtered row can never fail to show a mark.
 */
export function matchesKeywords(text, keywords) {
  const terms = normalizeKeywords(keywords)
  if (!terms.length) return true
  const lower = String(text ?? '').toLowerCase()
  return terms.some((t) => lower.includes(t.toLowerCase()))
}
