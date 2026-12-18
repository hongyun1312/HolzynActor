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
 * Read-only support for the 11-dimension character profile.
 *
 * Splits the server-rendered profile text by dimension using the exact backend titles.
 * The title strings stay Chinese for matching; display titles come from titleKey.
 */

import { t } from '@/i18n'

/**
 * The 11 dimensions in display order. Keys match PersonaSchema.Dims and `title` matches
 * DIM_TITLES exactly because splitting depends on it; display labels use titleKey.
 */
export const PERSONA_DIMS = [
  { key: 'identity', no: '①', title: '身份与社会', titleKey: 'character.persona.dimensions.identity', shards: 'S1 S11', kind: 'MIXED' },
  { key: 'appearance', no: '②', title: '外貌与体质', titleKey: 'character.persona.dimensions.appearance', shards: 'S10', kind: 'PERSONA' },
  { key: 'physio', no: '③', title: '生理基线', titleKey: 'character.persona.dimensions.physio', shards: 'S4', kind: 'MODULE' },
  { key: 'personality', no: '④', title: '气质与人格', titleKey: 'character.persona.dimensions.personality', shards: 'S2', kind: 'PERSONA' },
  { key: 'values', no: '⑤', title: '价值观与动机', titleKey: 'character.persona.dimensions.values', shards: 'S2', kind: 'MIXED' },
  { key: 'ability', no: '⑥', title: '能力与知识', titleKey: 'character.persona.dimensions.ability', shards: 'S5', kind: 'MIXED' },
  { key: 'voice', no: '⑦', title: '语言与表达', titleKey: 'character.persona.dimensions.voice', shards: 'S3', kind: 'PERSONA' },
  { key: 'habits', no: '⑧', title: '习惯与日常', titleKey: 'character.persona.dimensions.habits', shards: 'S6', kind: 'MIXED' },
  { key: 'experience', no: '⑨', title: '经历与创伤', titleKey: 'character.persona.dimensions.experience', shards: 'S7', kind: 'MIXED' },
  { key: 'development', no: '⑩', title: '发育·遗传·谱系', titleKey: 'character.persona.dimensions.development', shards: 'S9', kind: 'MIXED' },
  { key: 'mask', no: '⑪', title: '社会面具', titleKey: 'character.persona.dimensions.mask', shards: 'S8', kind: 'PERSONA' }
]

/** Backend title to dimension definition for splitting. */
const DIM_BY_TITLE = new Map(PERSONA_DIMS.map(d => [d.title, d]))

/** Display label for a profile source. Unknown values pass through. */
export function sourceLabel(source) {
  if (!source) return '—'
  const known = ['ai_bootstrap', 'ai', 'manual', 'edited', 'imported', 'dev', 'migrated']
  return known.includes(source) ? t(`character.persona.archive.source.${source}`) : source
}

/** Display label for a profile generation scene. Unknown values pass through. */
export function sceneLabel(scene) {
  if (!scene) return ''
  const known = ['character_card_gen', 'persona_bootstrap_fill_a', 'persona_bootstrap_fill_b', 'manual', 'baseline_fixture']
  return known.includes(scene) ? t(`character.persona.archive.scene.${scene}`) : scene
}

/** Parse profile JSON, including legacy double-encoded values. */
export function parsePersonaJson(raw) {
  let v = raw
  if (typeof v === 'string') {
    if (!v.trim()) return {}
    try { v = JSON.parse(v) } catch (_) { return {} }
  }
  if (typeof v === 'string') {
    try { v = JSON.parse(v) } catch (_) { return {} }
  }
  return v && typeof v === 'object' ? v : {}
}

/** Whether a dimension in raw profile JSON has any content. */
export function hasDimContent(dims, key) {
  const v = dims ? dims[key] : null
  if (v === null || v === undefined) return false
  if (typeof v === 'string') return v.trim() !== ''
  if (Array.isArray(v)) return v.length > 0
  if (typeof v === 'object') {
    return Object.values(v).some(x => {
      if (x === null || x === undefined) return false
      if (typeof x === 'string') return x.trim() !== ''
      if (Array.isArray(x)) return x.length > 0
      if (typeof x === 'object') return Object.keys(x).length > 0
      return true
    })
  }
  return true
}

/**
 * Split server-rendered profile text by dimension. Only a full line wrapped in brackets
 * and matching one of the 11 backend titles opens a section; shard titles are ignored.
 */
export function splitPersonaRenderText(renderText) {
  const out = {}
  for (const d of PERSONA_DIMS) out[d.key] = []
  if (typeof renderText !== 'string' || !renderText.trim()) return out
  let current = null
  for (const rawLine of renderText.split(/\r?\n/)) {
    const line = rawLine.trim()
    if (!line) continue
    const m = /^【(.+?)】$/.exec(line)
    if (m && DIM_BY_TITLE.has(m[1])) {
      current = DIM_BY_TITLE.get(m[1]).key
      continue
    }
    // Text before the first marker and unknown headings are ignored.
    if (current) out[current].push(line)
  }
  return out
}

/** Split one rendered line into label and value at the first full-width colon. */
export function splitDimLine(line) {
  const text = String(line ?? '')
  const i = text.indexOf('：')
  if (i <= 0) return { label: '', value: text }
  return { label: text.slice(0, i), value: text.slice(i + 1) }
}

/** Build the 11-dimension display structure with rendered lines and raw JSON fallback. */
export function buildArchive(card) {
  const persona = parsePersonaJson(card?.personaJson)
  const dimsJson = persona?.dims && typeof persona.dims === 'object' ? persona.dims : {}
  const renderText = typeof card?.personaRenderText === 'string' ? card.personaRenderText : ''
  const sections = splitPersonaRenderText(renderText)
  const dims = PERSONA_DIMS.map(def => {
    const lines = sections[def.key] || []
    return {
      ...def,
      lines,
      hasContent: lines.length > 0,
      // Fall back to raw JSON when rendered text is missing.
      rawDimJson: hasDimContent(dimsJson, def.key) ? safeStringify(dimsJson[def.key]) : ''
    }
  })
  return {
    dims,
    rawJson: card?.personaJson ? prettyJson(card.personaJson) : '',
    hasRenderText: sections != null && renderText.trim() !== '',
    meta: {
      // Character name, preferring the view object value.
      characterName: card?.characterName || '',
      version: card?.version ?? persona?.persona_version ?? null,
      // The view object's source mirrors generated_by; read JSON as a fallback.
      source: card?.source || persona?.generated_by || '',
      scene: persona?.generated_scene || '',
      schemaVersion: persona?.schema_version ?? null,
      updatedAt: card?.updatedAt || '',
      createdAt: card?.createdAt || ''
    }
  }
}

/** Pretty-print JSON without throwing; malformed input is returned unchanged. */
export function prettyJson(raw) {
  if (raw === null || raw === undefined || raw === '') return ''
  if (typeof raw === 'object') return safeStringify(raw)
  try { return JSON.stringify(JSON.parse(raw), null, 2) } catch (_) { return String(raw) }
}

/** Serialize safely; cycles fall back to the string form. */
export function safeStringify(v) {
  try { return JSON.stringify(v, null, 2) } catch (_) { return String(v) }
}

/** Format a backend timestamp as YYYY-MM-DD HH:mm. */
export function fmtDateTime(value) {
  if (!value) return '—'
  return String(value).slice(0, 16).replace('T', ' ')
}
