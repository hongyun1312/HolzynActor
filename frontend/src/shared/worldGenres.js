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
 * World genre options and their display labels.
 *
 * The list is the fallback the backend catalog replaces when it answers. The API ships the genre as a
 * stable code (`qihuan`) and the world stores the Chinese label, so both spellings reach this module:
 * `genreCode` normalises either one to the code and `genreLabel` renders it in the active language.
 */
import { t } from '@/i18n'

/** Genre options, matching the backend enum codes. */
export const WORLD_GENRES = [
  { code: 'qihuan', label: '奇幻' },
  { code: 'kehuan', label: '科幻' },
  { code: 'dushi', label: '都市' },
  { code: 'lishi', label: '历史' },
  { code: 'moshi', label: '末世' },
  { code: 'xianxia', label: '仙侠' },
  { code: 'richang', label: '日常' },
  { code: 'xuanyi', label: '悬疑' }
]

/** Reverse index from the stored label to the option code. */
const CODE_BY_LABEL = new Map(WORLD_GENRES.map((g) => [g.label, g.code]))

/** Reverse index from the English label to the option code, so a localised value survives a reload. */
const CODE_BY_EN_LABEL = new Map([
  ['fantasy', 'qihuan'],
  ['science fiction', 'kehuan'],
  ['sci-fi', 'kehuan'],
  ['urban', 'dushi'],
  ['historical', 'lishi'],
  ['post-apocalyptic', 'moshi'],
  ['xianxia', 'xianxia'],
  ['slice of life', 'richang'],
  ['mystery', 'xuanyi']
])

/**
 * Option code of a genre value.
 *
 * Accepts a code, the stored Chinese label or an English label. An unknown value is returned
 * unchanged, so free text imported from an old world still shows something readable.
 */
export function genreCode(value) {
  const raw = String(value ?? '').trim()
  if (!raw) return ''
  const lower = raw.toLowerCase()
  return (
    CODE_BY_LABEL.get(raw) || CODE_BY_EN_LABEL.get(lower) || WORLD_GENRES.find((g) => g.code === lower)?.code || raw
  )
}

/**
 * Display label of a genre value.
 *
 * Accepts either a code or the stored label. An unknown value is returned unchanged so a genre
 * added by a newer backend still shows something readable instead of a key path.
 */
export function genreLabel(value) {
  const raw = String(value ?? '').trim()
  if (!raw) return ''
  const code = genreCode(raw)
  return WORLD_GENRES.some((g) => g.code === code) ? t(`common.genre.${code}`) : raw
}
