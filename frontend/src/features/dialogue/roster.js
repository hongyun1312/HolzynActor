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
 * Conversation roster helpers.
 *
 * The character endpoint returns every row of a project: special NPCs, ordinary residents and the
 * player's own avatar. A conversation only ever accepts NPCs as speakers, so the player is dropped
 * everywhere; single chat keeps special NPCs only, while a group offers special NPCs and residents
 * as two labelled groups.
 *
 * Duplicate names are collapsed because one person can be represented twice (a special row created
 * for a resident, for example). A special row wins over a resident with the same name, which is also
 * what keeps the group member list from showing the same person under two categories.
 *
 * @param {Array<Object>} list character view rows
 * @returns {Array<Object>} special NPCs, unique by name, player excluded
 */
export function dialogueSpecialCharacters(list = []) {
  const seen = new Set()
  return (Array.isArray(list) ? list : [])
    .filter((c) => c && c.controller !== 'player' && c.type === 'special')
    .filter((c) => {
      const name = String(c.name || '').trim()
      if (!name || seen.has(name)) return false
      seen.add(name)
      return true
    })
}

/**
 * Group roster split into characters and residents.
 *
 * Residents whose name already appears as a special NPC are omitted, so the same person cannot be
 * picked twice from two different groups.
 *
 * @param {Array<Object>} list character view rows
 * @returns {{characters: Array<Object>, residents: Array<Object>}} grouped candidates
 */
export function dialogueGroupRoster(list = []) {
  const characters = dialogueSpecialCharacters(list)
  const characterNames = new Set(characters.map((c) => String(c.name || '').trim()))
  const seen = new Set()
  const residents = (Array.isArray(list) ? list : [])
    .filter((c) => c && c.controller !== 'player' && c.type !== 'special')
    .filter((c) => {
      const name = String(c.name || '').trim()
      if (!name || characterNames.has(name) || seen.has(name)) return false
      seen.add(name)
      return true
    })
  return { characters, residents }
}
