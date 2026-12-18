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
 * The provisional world name a new world starts with.
 *
 * A world created from one premise has no name until the model names it, so the gallery needs
 * something readable. The rule is deliberately narrow and shared, because it is the only place a name
 * is derived from the premise: dropping whitespace is harmless in Chinese and turns "Saltmere stands
 * on the ribs" into one unreadable word in English, and a hard character cut stops mid word.
 */

/**
 * Opening of the premise, cut to something that reads as a headline.
 *
 * Whitespace is normalised but never removed. A Latin cut is placed on the last space inside the
 * budget so the headline does not stop mid word; a cut with no usable space falls back to the hard
 * cut, which is what Chinese needs anyway.
 *
 * @param text premise written by the user
 * @param max characters allowed, counted as code points so emoji are not split
 * @returns the headline, or an empty string when the premise is blank
 */
export function worldHeadline(text, max) {
  const flat = String(text ?? '')
    .replace(/\s+/g, ' ')
    .trim()
  if (!flat) return ''
  const limit = Math.max(1, Number(max) || 1)
  const chars = Array.from(flat)
  if (chars.length <= limit) return flat
  const cut = chars.slice(0, limit).join('')
  const lastSpace = cut.lastIndexOf(' ')
  return (lastSpace > limit * 0.5 ? cut.slice(0, lastSpace) : cut).trim()
}

/**
 * Provisional name: the genre label plus that headline.
 *
 * @param genreLabel already localised genre label; empty falls back to the caller's placeholder
 * @param premise premise written by the user
 * @param fallbacks { genre, headline } placeholders used when a part is missing
 * @returns the composed name
 */
export function deriveWorldName(genreLabel, premise, fallbacks = {}) {
  const genre = String(genreLabel || fallbacks.genre || '')
    .trim()
    .slice(0, 50)
  const head = worldHeadline(premise, 20) || String(fallbacks.headline || '').trim()
  return `${genre} · ${head}`
}
