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
 * Shared display metadata for the crowd page.
 *
 * The stats bar, filter bar, resident dialog and field dictionary dialog all read
 * these lists so labels and option order cannot drift apart.
 */
import { t } from '@/i18n'

/** Stored gender values; the dropdown also allows free text. */
export const GENDER_OPTIONS = ['男', '女', '无性', '自定义']

/** Interface label for a stored gender value. */
export function genderLabel(value) {
  if (value === '男') return t('crowd.gender.male')
  if (value === '女') return t('crowd.gender.female')
  if (value === '无性') return t('crowd.gender.neuter')
  if (value === '自定义') return t('crowd.gender.custom')
  return value || ''
}

/** Primary/secondary classification field candidates. */
export const CLASSIFY_FIELD_OPTIONS = ['race', 'affiliation', 'occupation'].map((value) => ({ value }))

/** Field dictionary groups in render order. */
export const DICT_GROUPS = ['race', 'affiliation', 'occupation'].map((field) => ({ field }))

/** Interface label for a classification field code; unknown codes stay raw. */
export function fieldLabel(f) {
  if (f === 'race') return t('crowd.fields.race')
  if (f === 'affiliation') return t('crowd.fields.affiliation')
  if (f === 'occupation') return t('crowd.fields.occupation')
  return f || ''
}

/** Field tree group title; the race group also carries subraces. */
export function fieldGroupTitle(f) {
  return f === 'race' ? t('crowd.dict.groupRace') : fieldLabel(f)
}

/** Deduplicate while keeping order and dropping null, undefined and blank values. */
export function unique(arr) {
  return [...new Set(arr.filter((v) => v !== null && v !== undefined && String(v).trim() !== ''))]
}
