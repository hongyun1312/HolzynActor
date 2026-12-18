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
 * Splits a character reply into action, speech and inner thought.
 *
 * Mirrors the backend contract (DialogueFormat): one kind per line, a whole line in parentheses is
 * an action, a whole line in square brackets is an inner thought, everything else is speech.
 * Inline brackets are cut out as a fallback for replies generated before the contract, and an
 * unclosed bracket is kept as the current segment so a half-arrived stream never drops text.
 */

/** Segment kinds, matching the backend enum names. */
export const SEGMENT_ACTION = 'action'
export const SEGMENT_SPEECH = 'speech'
export const SEGMENT_THOUGHT = 'thought'

/** Longest inline bracket pair still read as an action; longer pairs stay in the spoken line. */
const MAX_INLINE_MARKER_CHARS = 40

const CLOSING = { '（': '）', '(': ')', '【': '】', '[': ']' }

function kindOf(open) {
  return open === '【' || open === '[' ? SEGMENT_THOUGHT : SEGMENT_ACTION
}

function addSpeech(text, out) {
  const trimmed = (text || '').trim()
  if (trimmed) out.push({ kind: SEGMENT_SPEECH, text: trimmed })
}

function wrappedKind(line) {
  const close = CLOSING[line[0]]
  if (!close || line.length < 2) return null
  if (line[line.length - 1] !== close) return null
  const inner = line.slice(1, -1)
  return inner.includes(close) ? null : kindOf(line[0])
}

function splitInline(line, out) {
  let index = 0
  let start = 0
  while (index < line.length) {
    const open = line[index]
    const close = CLOSING[open]
    if (!close) {
      index++
      continue
    }
    const end = line.indexOf(close, index + 1)
    if (end < 0) {
      addSpeech(line.slice(start, index), out)
      const tail = line.slice(index + 1).trim()
      if (tail) out.push({ kind: kindOf(open), text: tail })
      return
    }
    if (end - index - 1 > MAX_INLINE_MARKER_CHARS) {
      index = end + 1
      continue
    }
    addSpeech(line.slice(start, index), out)
    const inner = line.slice(index + 1, end).trim()
    if (inner) out.push({ kind: kindOf(open), text: inner })
    index = end + 1
    start = index
  }
  addSpeech(line.slice(start), out)
}

/**
 * Parses one reply into ordered segments.
 *
 * @param {string} content reply text (may be null while a turn is still being written)
 * @returns {Array<{kind: string, text: string}>} segments in display order
 */
export function parseSegments(content) {
  const out = []
  if (content === null || content === undefined) return out
  const text = String(content)
  if (!text.trim()) return out
  const lines = text.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n')
  for (const raw of lines) {
    const line = raw.trim()
    if (!line) continue
    const whole = wrappedKind(line)
    if (whole) {
      const inner = line.slice(1, -1).trim()
      if (inner) out.push({ kind: whole, text: inner })
      continue
    }
    splitInline(line, out)
  }
  return out
}

/**
 * Speech only, for previews and copy actions that must not surface a character's inner voice.
 *
 * @param {string} content reply text
 * @returns {string} spoken lines joined by newline
 */
export function speechOnly(content) {
  return parseSegments(content)
    .filter((segment) => segment.kind === SEGMENT_SPEECH)
    .map((segment) => segment.text)
    .join('\n')
    .trim()
}
