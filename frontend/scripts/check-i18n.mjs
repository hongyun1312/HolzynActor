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
 * i18n catalog gate.
 *
 * Four checks, all of which must pass:
 * - key parity: every key exists in both locales, with no empty value;
 * - English purity: no English message may contain CJK characters;
 * - key usage: every literal key referenced from source exists in the catalog;
 * - dead entries: keys defined but never referenced are reported, not failed,
 *   because backend mapping tables are addressed dynamically.
 *
 * Why a script instead of a unit test: the catalog is plain data with no Vue
 * dependency, so this runs in a second and can guard every commit.
 */

import { readFileSync, readdirSync, statSync } from 'node:fs'
import { dirname, join, relative, sep } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const FRONTEND = join(HERE, '..')
const SRC = join(FRONTEND, 'src')

/** Locales that must stay in sync. */
const LOCALES = ['zh-CN', 'en-US']

/** Load a locale tree through its index module. */
async function loadLocale(code) {
  const file = join(SRC, 'i18n', 'locales', code, 'index.js')
  const mod = await import(pathToFileURL(file).href)
  return mod.default
}

/** Flatten a nested message tree into dotted keys. */
function flatten(tree, prefix = '', out = new Map()) {
  for (const [key, value] of Object.entries(tree)) {
    const path = prefix ? `${prefix}.${key}` : key
    if (value && typeof value === 'object' && !Array.isArray(value)) flatten(value, path, out)
    else out.set(path, value)
  }
  return out
}

/** Collect source files that may reference message keys. */
function collect(dir, out = []) {
  for (const entry of readdirSync(dir)) {
    if (entry === 'node_modules' || entry === 'dist' || entry === 'generated') continue
    const full = join(dir, entry)
    if (statSync(full).isDirectory()) collect(full, out)
    else if (/\.(vue|js)$/.test(entry)) out.push(full)
  }
  return out
}

/**
 * Extract literal keys passed to a translator.
 *
 * Only literals are collected: dynamic keys built from identifiers (backend
 * enumerations, route names) cannot be checked statically and are excluded from
 * the unused-entry report. A dot is required because every catalog key is
 * namespaced; this keeps local helpers named `t` (state-to-label maps) out.
 */
function extractUsedKeys(files) {
  const used = new Set()
  const literal = /(?:\$t|\bt)\(\s*'([A-Za-z][\w-]*\.[\w.-]*)'/g
  for (const file of files) {
    const text = readFileSync(file, 'utf8')
    for (const m of text.matchAll(literal)) used.add(m[1])
  }
  return used
}

const trees = {}
for (const code of LOCALES) trees[code] = flatten(await loadLocale(code))

const problems = []
const [base, ...others] = LOCALES
for (const code of others) {
  for (const key of trees[base].keys()) {
    if (!trees[code].has(key)) problems.push(`missing in ${code}: ${key}`)
  }
  for (const key of trees[code].keys()) {
    if (!trees[base].has(key)) problems.push(`missing in ${base}: ${key}`)
  }
}

for (const code of LOCALES) {
  for (const [key, value] of trees[code]) {
    if (value === '' || value === null || value === undefined) problems.push(`empty value in ${code}: ${key}`)
  }
}

const CJK = /[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]/
for (const [key, value] of trees['en-US']) {
  if (typeof value === 'string' && CJK.test(value)) {
    problems.push(`CJK text in en-US: ${key} = ${JSON.stringify(value)}`)
  }
}

const files = collect(SRC)
const used = extractUsedKeys(files)
const defined = trees[base]
for (const key of used) {
  if (!defined.has(key)) problems.push(`used but not defined: ${key}`)
}

const unused = [...defined.keys()].filter((key) => {
  if (used.has(key)) return false
  // Backend mapping tables and route titles are addressed dynamically.
  if (key.startsWith('backend.')) return false
  if (key.startsWith('route.')) return false
  return true
})

const counts = LOCALES.map((code) => `${code}=${trees[code].size}`).join(' ')
console.log(`[i18n] keys ${counts}  used=${used.size}`)

if (unused.length) {
  console.log(`[i18n] defined but unreferenced (${unused.length}), review before removing:`)
  for (const key of unused.slice(0, 40)) console.log(`  - ${key}`)
  if (unused.length > 40) console.log(`  ... ${unused.length - 40} more`)
}

if (problems.length) {
  console.error(`\n[i18n] failed with ${problems.length} problem(s):`)
  for (const line of problems.slice(0, 80)) console.error(`  x ${line}`)
  if (problems.length > 80) console.error(`  ... ${problems.length - 80} more`)
  process.exit(1)
}

console.log(`[i18n] passed (${relative(FRONTEND, SRC).split(sep).join('/')})`)
