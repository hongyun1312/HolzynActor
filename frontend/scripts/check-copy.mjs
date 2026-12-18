#!/usr/bin/env node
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
 * Page copy gate.
 *
 * Two rules, both measured on what a user reads first:
 * - a page or section description is one short sentence, at most 24 CJK characters or 72
 *   English characters, so a header never turns into a paragraph;
 * - the copy avoids the filler vocabulary that made earlier descriptions explain the
 *   implementation instead of the task.
 *
 * Existing violations live in ui-baseline.json and are frozen: the baseline may only shrink.
 * `--update` rewrites it after a cleanup, and refuses to add entries, matching the way
 * backend/archunit_store freezes legacy findings.
 */

import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, join, relative, sep } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const FRONTEND = join(HERE, '..')
const SRC = join(FRONTEND, 'src')
const BASELINE = join(FRONTEND, 'ui-baseline.json')

/* Two tiers, matching the copy rules the pages are built on: a page description is one short
   sentence, a section description may take two lines. */
const PAGE_ZH_MAX = 24
const PAGE_EN_MAX = 72
const SECTION_ZH_MAX = 60
const FILLER = [
  '赋能',
  '一站式',
  '全方位',
  '无缝',
  '闭环',
  '抓手',
  '智能化',
  '极致',
  '跃迁',
  '值得注意',
  '温馨提示',
  '旨在',
  '致力于',
  '一站式',
  '赋能',
  '导演视角',
  '三层力学'
]

const args = new Set(process.argv.slice(2))
const update = args.has('--update')

function walk(dir, out = []) {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) walk(full, out)
    else if (entry.name.endsWith('.vue')) out.push(full)
  }
  return out
}

const cjk = (s) => (s.match(/[\u4e00-\u9fa5]/g) || []).length
const plain = (s) =>
  String(s)
    .replace(/\{\{[^}]*\}\}/g, '')
    .replace(/\s+/g, ' ')
    .trim()

const violations = []
const add = (file, line, kind, detail) => violations.push({ file, line, kind, detail })

// Literal desc="..." attributes in templates.
for (const file of walk(SRC)) {
  const rel = relative(SRC, file).split(sep).join('/')
  // The developer console is a debugging surface with its own density rules.
  if (rel.startsWith('features/dev/')) continue
  const lines = readFileSync(file, 'utf8').split(/\r?\n/)
  lines.forEach((raw, i) => {
    const m = raw.match(/\bdesc="([^"]{2,})"/)
    if (!m) return
    const value = plain(m[1])
    if (!value || value.startsWith('t(') || value.includes('${')) return
    const len = cjk(value)
    if (len > PAGE_ZH_MAX) add(rel, i + 1, 'page-desc-too-long', `${len} 字：${value}`)
    for (const word of FILLER) {
      if (value.includes(word)) add(rel, i + 1, 'desc-filler', `${word}：${value}`)
    }
  })
}

// Locale values: page descriptions in both languages plus the same filler list.
const LOCALES = join(SRC, 'i18n', 'locales')
const flatten = (obj, prefix = '') => {
  const out = {}
  for (const [key, value] of Object.entries(obj || {})) {
    const next = prefix ? `${prefix}.${key}` : key
    if (value && typeof value === 'object') Object.assign(out, flatten(value, next))
    else out[next] = value
  }
  return out
}
const loadCatalog = async (locale) => {
  const dir = join(LOCALES, locale)
  const catalog = {}
  for (const name of readdirSync(dir).filter((n) => n.endsWith('.js') && n !== 'index.js')) {
    const mod = await import(pathToFileURL(join(dir, name)).href)
    Object.assign(catalog, flatten(mod.default, name.replace(/\.js$/, '')))
  }
  return catalog
}

const PAGE_KEY = /(^|\.)(page\.desc|descProject|descGlobal)$|(^|\.)page\.desc$/
const SECTION_KEY = /(^|\.)desc$/
const zh = await loadCatalog('zh-CN')
const en = await loadCatalog('en-US')
for (const [key, value] of Object.entries(zh)) {
  if (typeof value !== 'string' || (!SECTION_KEY.test(key) && !PAGE_KEY.test(key))) continue
  const len = cjk(value)
  const isPage = PAGE_KEY.test(key)
  if (isPage && len > PAGE_ZH_MAX) add('i18n/zh-CN', 0, 'page-desc-too-long', `${key} ${len} 字`)
  else if (!isPage && len > SECTION_ZH_MAX) add('i18n/zh-CN', 0, 'section-desc-too-long', `${key} ${len} 字`)
  for (const word of FILLER) {
    if (value.includes(word)) add('i18n/zh-CN', 0, 'desc-filler', `${key} 命中「${word}」`)
  }
}
for (const [key, value] of Object.entries(en)) {
  if (typeof value !== 'string' || !PAGE_KEY.test(key)) continue
  if (value.length > PAGE_EN_MAX) add('i18n/en-US', 0, 'page-desc-too-long', `${key} ${value.length} chars`)
}

const keyOf = (v) => `${v.file}|${v.kind}|${v.detail.split(/[：:]/)[0]}`

if (update) {
  const previous = existsSync(BASELINE) ? JSON.parse(readFileSync(BASELINE, 'utf8')) : { copy: [] }
  const current = violations.map(keyOf)
  const added = current.filter((k) => !(previous.copy || []).includes(k))
  if (added.length) {
    console.error('新增违规不允许写入基线（基线只减不增）：')
    for (const a of added) console.error('  ' + a)
    process.exit(1)
  }
  writeFileSync(BASELINE, JSON.stringify({ ...previous, copy: current }, null, 2) + '\n', 'utf8')
  console.log(`copy baseline updated: ${current.length} 条`)
  process.exit(0)
}

const baseline = existsSync(BASELINE) ? JSON.parse(readFileSync(BASELINE, 'utf8')).copy || [] : []
const fresh = violations.filter((v) => !baseline.includes(keyOf(v)))
const fixed = baseline.filter((k) => !violations.some((v) => keyOf(v) === k))

if (fresh.length) {
  console.error(`copy gate: ${fresh.length} 条新增违规`)
  for (const v of fresh) console.error(`  ${v.file}:${v.line} [${v.kind}] ${v.detail}`)
  process.exit(1)
}

if (fixed.length) {
  console.log(`copy gate: 比基线少 ${fixed.length} 条，可运行 --update 收紧基线`)
}
console.log(`copy gate: 通过（基线 ${baseline.length} 条，本次命中 ${violations.length} 条）`)
