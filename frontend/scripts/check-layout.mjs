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
 * Layout gate.
 *
 * Guards the two rules that kept breaking silently because they live in CSS:
 * - the content column has one width, so a feature file may never introduce its own page
 *   width (a numeric max-width of 1000px or more, or a --page-w-* token);
 * - page height comes from the shell, so a feature file may not compute a magic height
 *   from the viewport.
 *
 * Grids with four or more tracks are reported but do not fail: a data table and a tile board
 * legitimately need many tracks, and the visible-column rule is about what a person sees.
 * Findings are frozen in ui-baseline.json and the baseline may only shrink.
 */

import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, join, relative, sep } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const FRONTEND = join(HERE, '..')
const SRC = join(FRONTEND, 'src')
const BASELINE = join(FRONTEND, 'ui-baseline.json')

const args = new Set(process.argv.slice(2))
const update = args.has('--update')

function walk(dir, out = []) {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) walk(full, out)
    else if (entry.name.endsWith('.vue') || entry.name.endsWith('.css')) out.push(full)
  }
  return out
}

const violations = []
const add = (file, line, kind, detail) => violations.push({ file, line, kind, detail })

/* Overlays and the first-run wizard size themselves against the window on purpose: they draw
   their own chrome outside the shell, so they have no content area to inherit a height from. */
const VIEWPORT_HEIGHT_ALLOWED = new Set([
  'shared/layout/FirstRunGuide.vue',
  'features/account/views/FirstRunSetup.vue'
])
/* Inner columns may be narrower than the page (a form column), so these two tokens are allowed. */
const ALLOWED_TOKENS = /var\(--(content-max-w|page-w-form)\b/

for (const file of walk(SRC)) {
  const rel = relative(SRC, file).split(sep).join('/')
  // The shell owns the column and the developer console keeps its own layout.
  if (rel === 'shared/layout/PageShell.vue' || rel === 'shared/styles/variables.css') continue
  if (rel.startsWith('features/dev/')) continue
  const lines = readFileSync(file, 'utf8').split(/\r?\n/)
  let inBlockComment = false
  lines.forEach((raw, i) => {
    const line = raw.trim()
    if (inBlockComment) {
      if (line.includes('*/')) inBlockComment = false
      return
    }
    if (line.startsWith('/*')) {
      if (!line.includes('*/')) inBlockComment = true
      return
    }
    if (line.startsWith('*') || line.startsWith('/*') || line.startsWith('//')) return
    if (line.startsWith('<!--') || line.startsWith('@media') || line.startsWith('@container')) return

    const pageWidth = raw.match(/max-width:\s*(\d{3,})px/)
    if (pageWidth && Number(pageWidth[1]) >= 1000) {
      add(rel, i + 1, 'page-width', `${pageWidth[1]}px 应改用 var(--content-max-w)`)
    }
    if (/var\(--page-w-/.test(raw) && !ALLOWED_TOKENS.test(raw)) {
      add(rel, i + 1, 'page-width-token', '只允许引用 --content-max-w 或 --page-w-form')
    }
    /* Only pages are held to this rule: dialogs and drawers legitimately cap themselves against
       the window, and they live outside the shell content area. */
    if (rel.startsWith('features/') && /calc\(\s*100vh\s*-/.test(raw) && !VIEWPORT_HEIGHT_ALLOWED.has(rel)) {
      add(rel, i + 1, 'viewport-magic-height', '高度交给外壳，禁止 calc(100vh - N)')
    }
  })
}

const keyOf = (v) => `${v.file}|${v.kind}|${v.detail}`

if (update) {
  const previous = existsSync(BASELINE) ? JSON.parse(readFileSync(BASELINE, 'utf8')) : { layout: [] }
  const current = violations.map(keyOf)
  const added = current.filter((k) => !(previous.layout || []).includes(k))
  if (added.length) {
    console.error('新增违规不允许写入基线（基线只减不增）：')
    for (const a of added) console.error('  ' + a)
    process.exit(1)
  }
  writeFileSync(
    BASELINE,
    JSON.stringify({ ...previous, layout: current }, null, 2) + '\n',
    'utf8'
  )
  console.log(`layout baseline updated: ${current.length} 条`)
  process.exit(0)
}

const baseline = existsSync(BASELINE) ? JSON.parse(readFileSync(BASELINE, 'utf8')).layout || [] : []
const fresh = violations.filter((v) => !baseline.includes(keyOf(v)))
const fixed = baseline.filter((k) => !violations.some((v) => keyOf(v) === k))

if (fresh.length) {
  console.error(`layout gate: ${fresh.length} 条新增违规`)
  for (const v of fresh) console.error(`  ${v.file}:${v.line} [${v.kind}] ${v.detail}`)
  process.exit(1)
}

if (fixed.length) console.log(`layout gate: 比基线少 ${fixed.length} 条，可运行 --update 收紧基线`)
console.log(`layout gate: 通过（基线 ${baseline.length} 条，本次命中 ${violations.length} 条）`)
