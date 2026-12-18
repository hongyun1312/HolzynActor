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
 * Token gate.
 *
 * Three scales are enforced: type (eight sizes), radius (four steps plus a pill and a circle) and
 * motion (five transition durations, five animation periods, three curves). Every declaration in
 * src must resolve to one of them; a literal is a failure, not a warning, because the app once
 * shipped 57 font sizes, 35 radii and 29 durations at the same time and nobody could tell
 * 12.5px from 13px by looking at a screenshot.
 *
 * Three exemptions, all deliberate:
 * - icon glyphs (--side-icon*) are graphic sizes, not type, and the spec gives them their own band;
 * - `linear` and `steps()` are the right curves for a spinner and a caret blink, so the keyword is
 *   allowed where easing is checked;
 * - durations under 10ms mean "off" — that is how the reduced-motion opt-out is written.
 *
 * Canvas text (G6 node labels, ECharts axis labels) is a drawing parameter handed to a canvas API,
 * so it cannot be a CSS token. Those values are counted and printed, so the gap stays visible
 * instead of the scale looking complete.
 */

import { readFileSync, readdirSync } from 'node:fs'
import { dirname, join, relative, sep } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const SRC = join(HERE, '..', 'src')

/* Changing a number in these tables is a design decision, not a bug fix. */
const TYPE = new Map([
  ['caption', 11],
  ['meta', 12],
  ['body-sm', 13],
  ['body', 14],
  ['subtitle', 16],
  ['title', 20],
  ['headline', 24],
  ['display', 32]
])
const RADIUS = new Map([
  ['xs', 6],
  ['sm', 8],
  ['md', 12],
  ['lg', 16]
])
const RADIUS_SHAPE = new Map([
  ['pill', '999px'],
  ['circle', '50%']
])
const DURATION = new Map([
  ['press', 90],
  ['hover', 140],
  ['control', 180],
  ['panel', 260],
  ['page', 300]
])
const ANIM = new Map([
  ['life', 600],
  ['quick', 900],
  ['pulse', 1200],
  ['breathe', 1600],
  ['drift', 3000]
])
const EASE = new Set(['standard', 'enter', 'exit'])

const TYPE_REF = /^var\(--fs-([a-z-]+)\)$/
const ICON_REF = /^var\(--side-icon(?:-head|-rail)?\)$/
const RADIUS_REF = /^var\(--radius-(xs|sm|md|lg|pill|circle)\)$/
const RADIUS_ALIAS = new Set(['var(--side-radius)', 'var(--el-border-radius-base)'])
const TIME_REF = /^var\(--(duration|anim)-([a-z-]+)\)$/
const RAW_TIME = /\d*\.?\d+m?s\b/
const EASE_REF = /var\(--ease-[a-z]+\)/
const EASE_KEYWORD = /(?<![-\w])(ease-in-out|ease-out|ease-in|ease)(?![-\w])/
const ALLOWED_CURVE = /(?<![-\w])(linear|steps\()/
/* A duration under 10ms is how "no motion" is written, so the reduced-motion block passes. */
const isOff = (value) => {
  const times = [...value.matchAll(/(?<![\w.-])(\d*\.?\d+)(ms|s)\b/g)]
  return times.length > 0 && times.every((t) => (t[2] === 'ms' ? parseFloat(t[1]) : parseFloat(t[1]) * 1000) < 10)
}

/* Retired names keep coming back in copy-paste, so the gate names them instead of failing vaguely. */
const RETIRED = [
  [/--density-font/, 'density no longer scales type, use --fs-*'],
  [/--side-font/, 'sidebar type comes from --fs-*, icons from --side-icon'],
  [/--dsw-ease/, 'use --ease-standard'],
  [/--radius-xl\b/, 'use --radius-lg'],
  [/--radius-s\b/, 'use --radius-xs']
]

/* Comments must not be scanned, but offsets and line numbers must survive, so comment characters
   are blanked out rather than removed. */
function stripComments(text) {
  return text
    .replace(/\/\*[\s\S]*?\*\//g, (m) => m.replace(/[^\n]/g, ' '))
    .replace(/<!--[\s\S]*?-->/g, (m) => m.replace(/[^\n]/g, ' '))
    .replace(/(^|\n)(\s*)\/\/[^\n]*/g, (m, head, indent) => head + indent + ' '.repeat(m.length - head.length - indent.length))
}

function walk(dir, out = []) {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) walk(full, out)
    else if (/\.(vue|css)$/.test(entry.name)) out.push(full)
  }
  return out
}

const problems = []
const add = (file, line, detail) => problems.push({ file, line, detail })
const used = { type: new Map(), radius: new Map(), duration: new Map(), anim: new Map(), ease: new Map() }
const declared = new Map()
const canvas = new Map()

const DECL =
  /(?:^|[;{}])\s*(--?[a-z-]+|font-size|border(?:-(?:top|right|bottom|left|start|end)(?:-start|-end)?)?-radius|transition(?:-duration|-timing-function|-delay)?|animation(?:-duration|-timing-function|-delay)?)\s*:\s*([^;{}]+)/g

for (const full of walk(SRC)) {
  const rel = relative(SRC, full).split(sep).join('/')
  const raw = readFileSync(full, 'utf8')
  const text = stripComments(raw)
  const lineOf = (offset) => text.slice(0, offset).split('\n').length

  for (const re of RETIRED) {
    const hit = text.match(re[0])
    if (hit) add(rel, lineOf(text.indexOf(hit[0])), `retired token ${hit[0]} — ${re[1]}`)
  }

  for (const m of text.matchAll(DECL)) {
    const prop = m[1]
    const value = m[2].trim().replace(/\s+/g, ' ')
    const line = lineOf(m.index)

    if (prop === 'font-size') {
      const tier = TYPE_REF.exec(value)
      if (tier) {
        if (!TYPE.has(tier[1])) add(rel, line, `unknown type tier --fs-${tier[1]}`)
        else used.type.set(tier[1], (used.type.get(tier[1]) || 0) + 1)
      } else if (!ICON_REF.test(value) && value !== 'inherit') {
        add(rel, line, `font-size ${value} is not on the scale (use var(--fs-*))`)
      }
    }

    if (prop.endsWith('-radius')) {
      for (const part of value.match(/var\([^)]*\)|\S+/g) || []) {
        if (part === '0' || RADIUS_ALIAS.has(part)) continue
        const ref = RADIUS_REF.exec(part)
        if (!ref) {
          add(rel, line, `border-radius ${part} is not on the scale (use var(--radius-*))`)
          continue
        }
        used.radius.set(ref[1], (used.radius.get(ref[1]) || 0) + 1)
      }
    }

    if (prop === 'transition' || prop === 'transition-duration') {
      /* `none` and a sub-10ms value both mean "no motion": one is a reset, the other is the
         reduced-motion opt-out, so neither needs a duration token. */
      const off = /^none\b/.test(value) || isOff(value)
      if (!off && prop === 'transition' && RAW_TIME.test(value)) add(rel, line, `transition ${value} keeps a literal duration`)
      if (!off && !value.includes('var(--duration-')) add(rel, line, `transition ${value} has no --duration-* token`)
    }
    if (prop.startsWith('transition') && prop !== 'transition-delay' && !isOff(value)) {
      const keyword = EASE_KEYWORD.exec(value)
      if (keyword) add(rel, line, `transition curve ${keyword[1]} is not a token (use var(--ease-*))`)
      if (!EASE_REF.test(value) && !ALLOWED_CURVE.test(value) && !/^none\b/.test(value)) {
        add(rel, line, `transition ${value} has no curve token`)
      }
    }

    if (prop === 'animation' || prop === 'animation-duration') {
      const times = [...value.matchAll(/(?<![\w.-])(\d*\.?\d+)(ms|s)\b/g)]
      for (const t of times) {
        const ms = t[2] === 'ms' ? parseFloat(t[1]) : parseFloat(t[1]) * 1000
        if (ms < 10) continue
        add(rel, line, `animation ${value} keeps a literal period ${t[0]}`)
      }
      if (!isOff(value) && !/^none\b/.test(value) && !/var\(--(?:duration|anim)-/.test(value)) {
        add(rel, line, `animation ${value} has no period token`)
      }
    }
    if (prop.startsWith('animation') && prop !== 'animation-delay' && !isOff(value) && !/^none\b/.test(value)) {
      const keyword = EASE_KEYWORD.exec(value)
      if (keyword) add(rel, line, `animation curve ${keyword[1]} is not a token (use var(--ease-*))`)
    }

    /* Usage counts drive the summary line, so a missing token shows up as a zero rather than as a
       silent gap. */
    for (const hit of value.matchAll(/(?:var\(--(duration|anim|ease)-([a-z]+)\))/g)) {
      const bucket = hit[1] === 'duration' ? 'duration' : hit[1] === 'anim' ? 'anim' : 'ease'
      used[bucket].set(hit[2], (used[bucket].get(hit[2]) || 0) + 1)
    }

    if (prop.startsWith('--fs-')) {
      const px = /^(\d+)px$/.exec(value)
      const expected = TYPE.get(prop.replace('--fs-', ''))
      if (!px || Number(px[1]) !== expected) add(rel, line, `${prop} must be ${expected ?? 'a known tier'}px`)
      declared.set(prop, (declared.get(prop) || 0) + 1)
    }
    if (prop.startsWith('--radius-')) {
      const name = prop.replace('--radius-', '')
      const ok = RADIUS.has(name) ? `${RADIUS.get(name)}px` : RADIUS_SHAPE.get(name)
      if (!ok || value !== ok) add(rel, line, `${prop} must be ${ok ?? 'a known radius step'}`)
      declared.set(prop, (declared.get(prop) || 0) + 1)
    }
    if (prop.startsWith('--duration-')) {
      const name = prop.replace('--duration-', '')
      if (!DURATION.has(name) || value !== `${DURATION.get(name)}ms`) {
        add(rel, line, `${prop} must be ${DURATION.get(name) ?? '(unknown)'}ms`)
      }
      declared.set(prop, (declared.get(prop) || 0) + 1)
    }
    if (prop.startsWith('--anim-')) {
      const name = prop.replace('--anim-', '')
      if (!ANIM.has(name) || value !== `${ANIM.get(name)}ms`) {
        add(rel, line, `${prop} must be ${ANIM.get(name) ?? '(unknown)'}ms`)
      }
      declared.set(prop, (declared.get(prop) || 0) + 1)
    }
    if (prop.startsWith('--ease-')) {
      const name = prop.replace('--ease-', '')
      if (!EASE.has(name) || !value.startsWith('cubic-bezier(')) add(rel, line, `${prop} must be one of the three curves`)
      declared.set(prop, (declared.get(prop) || 0) + 1)
    }

    const epStep = /^--el-(?:font-size|border-radius|transition-[a-z-]+)$/.exec(prop)
    if (epStep && !/^var\(--(?:fs|radius|duration|ease)-/.test(value)) {
      add(rel, line, `${prop} must point at a token, or Element Plus renders its own value`)
    }
  }

  /* Canvas labels are real text but not CSS; collect them so the gap stays measurable. */
  for (const m of text.matchAll(/(?:labelFontSize|fontSize)\s*:\s*(\d+)/g)) {
    canvas.set(m[1], (canvas.get(m[1]) || 0) + 1)
  }
}

const requireOnce = (names, prefix) => {
  for (const name of names) {
    const count = declared.get(prefix + name) || 0
    if (count !== 1) {
      problems.push({ file: 'shared/styles/variables.css', line: 0, detail: `${prefix}${name} declared ${count} times, expected once` })
    }
  }
}
requireOnce(TYPE.keys(), '--fs-')
requireOnce(RADIUS.keys(), '--radius-')
requireOnce(RADIUS_SHAPE.keys(), '--radius-')
requireOnce(DURATION.keys(), '--duration-')
requireOnce(ANIM.keys(), '--anim-')
requireOnce(EASE, '--ease-')

const out = (name, map) => [...map.entries()].map(([k, v]) => `${k}(${used[name].get(k) || 0})`).join(' ')
console.log(`tokens gate: type      ${out('type', TYPE)}`)
console.log(`tokens gate: radius    ${out('radius', RADIUS)} ${out('radius', RADIUS_SHAPE)}`)
console.log(`tokens gate: duration  ${out('duration', DURATION)}`)
console.log(`tokens gate: animation ${out('anim', ANIM)}`)
if (canvas.size) {
  console.log(`tokens gate: canvas text outside the scale (report only): ${[...canvas.entries()].map(([px, n]) => `${px}px x${n}`).join('  ')}`)
}

if (problems.length) {
  const ranked = problems.sort((a, b) => a.file.localeCompare(b.file) || a.line - b.line)
  console.error(`tokens gate: ${ranked.length} 条违规`)
  for (const p of ranked.slice(0, 60)) console.error(`  ${p.file}:${p.line} [${p.detail}]`)
  if (ranked.length > 60) console.error(`  ... 另有 ${ranked.length - 60} 条`)
  process.exit(1)
}
console.log('tokens gate: 通过')
