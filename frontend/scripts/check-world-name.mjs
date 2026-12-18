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
 * Provisional world name gate.
 *
 * The rule is small enough that nobody notices it breaking, and it is the only place a name is
 * derived rather than typed: dropping whitespace or cutting mid word produced
 * `Saltmerestandsonther` in the gallery, which is unreadable and unsearchable. A unit test would need
 * a runner this frontend does not have, so the cases run here and the command is part of `npm run
 * check`.
 */

import { deriveWorldName, worldHeadline } from '../src/shared/worldName.js'

const failures = []

/** Records a mismatch without stopping, so one run reports every broken case. */
function expect(actual, expected, label) {
  if (actual !== expected) {
    failures.push(`${label}\n  expected: ${JSON.stringify(expected)}\n  actual:   ${JSON.stringify(actual)}`)
  }
}

const PREMISE = 'Saltmere stands on the ribs of a dead leviathan in tidal marsh'
expect(
  worldHeadline(PREMISE, 20),
  'Saltmere stands on',
  'English cut falls on a word boundary'
)
expect(worldHeadline(PREMISE, 20).includes('  '), false, 'no doubled spaces survive'
)
expect(worldHeadline('  暖绒市坐落在枯骨之上，潮水昼夜冲刷  ', 20), '暖绒市坐落在枯骨之上，潮水昼夜冲刷', 'Chinese is unchanged')
expect(worldHeadline('奇幻', 20), '奇幻', 'short text passes through')
expect(worldHeadline('', 20), '', 'blank premise yields empty')
expect(worldHeadline(null, 20), '', 'null premise yields empty')
expect(worldHeadline('a b', 3), 'a b', 'text inside the budget is untouched')
expect(worldHeadline('abcdefghij klmnop', 6), 'abcdef', 'no usable space falls back to a hard cut')
expect(Array.from(worldHeadline('🙂'.repeat(10), 4)).length, 4, 'code points, not UTF-16 units')

expect(
  deriveWorldName('Fantasy', PREMISE, { genre: 'World', headline: 'Untitled draft' }),
  'Fantasy · Saltmere stands on',
  'name joins the genre label and the headline'
)
expect(
  deriveWorldName('', '', { genre: 'World', headline: 'Untitled draft' }),
  'World · Untitled draft',
  'placeholders cover a missing genre and premise'
)

if (failures.length) {
  console.error(`world name check failed (${failures.length})`)
  for (const line of failures) console.error(`- ${line}`)
  process.exit(1)
}
console.log('world name check passed')
