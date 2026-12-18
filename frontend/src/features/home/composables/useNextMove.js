/*
 * Copyright (c) 2026 HONGYUN
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * Derives the landing page's next step.
 *
 * The page already says what is happening; this answers what the player can do about it.
 * A rule table keeps each state's message in one place and returns only the first match,
 * so two contradictory prompts can never appear together. Missing state returns null to
 * avoid flashing a wrong message before the data arrives.
 */

import { computed } from 'vue'
import { t } from '@/i18n'

/** First matching rule wins; build returns null when the rule does not apply. */
const RULES = [
  {
    id: 'init',
    when: (s) => s.initStatus && s.initStatus.complete === false,
    build: (s) => {
      const st = s.initStatus
      const steps = Array.isArray(st.steps) ? st.steps : []
      const pending = steps.filter((x) => !x.satisfied && x.status !== 'SKIPPED')
      const requiredLeft = pending.filter((x) => x.required).length
      const next = pending[0]
      const nextText = next ? t('home.nextMove.init.next', { label: next.label }) : ''
      return {
        tone: 'warn',
        kicker: t('home.nextMove.init.kicker'),
        title: t('home.nextMove.init.title'),
        detail: next
          ? requiredLeft > 1
            ? t('home.nextMove.init.required', { next: nextText, count: requiredLeft })
            : nextText
          : st.message || t('home.nextMove.init.fallback'),
        primary: { label: t('home.nextMove.init.primary'), to: `/world/${s.projectId}/init` }
      }
    }
  },
  {
    id: 'empty-cast',
    when: (s) => s.npcCount === 0,
    build: (s) => ({
      tone: 'warn',
      kicker: t('home.nextMove.emptyCast.kicker'),
      title: t('home.nextMove.emptyCast.title'),
      detail: t('home.nextMove.emptyCast.detail'),
      primary: { label: t('home.nextMove.emptyCast.primary'), to: `/world/${s.projectId}/characters` }
    })
  },
  {
    id: 'stopped',
    when: (s) => s.worldRunning === 0,
    build: () => ({
      tone: 'warn',
      kicker: t('home.nextMove.stopped.kicker'),
      title: t('home.nextMove.stopped.title'),
      detail: t('home.nextMove.stopped.detail'),
      primary: { label: t('home.nextMove.stopped.primary'), act: 'enable-run' }
    })
  },
  {
    id: 'paused',
    when: (s) => s.worldRunning === 1 && s.paused === true,
    build: () => ({
      tone: 'info',
      kicker: t('home.nextMove.paused.kicker'),
      title: t('home.nextMove.paused.title'),
      detail: t('home.nextMove.paused.detail'),
      primary: { label: t('home.nextMove.paused.primary'), act: 'resume' }
    })
  },
  {
    id: 'steady',
    when: () => true,
    build: (s) => ({
      tone: 'ok',
      kicker: t('home.nextMove.steady.kicker'),
      title: t('home.nextMove.steady.title'),
      detail: t('home.nextMove.steady.detail'),
      chips: [
        { label: t('home.nextMove.steady.chipLive'), to: `/world/${s.projectId}/live` },
        { label: t('home.nextMove.steady.chipChat'), to: `/world/${s.projectId}/chat` },
        { label: t('home.nextMove.steady.chipCharacter'), to: `/world/${s.projectId}/characters` }
      ]
    })
  }
]

/**
 * Derive the next step from a state snapshot. A missing init status yields null,
 * because deriving from it would flash a false conclusion.
 */
export function buildNextMove(state) {
  if (!state || state.initStatus === undefined) return null
  for (const rule of RULES) {
    if (!rule.when(state)) continue
    const move = rule.build(state)
    if (move) return { id: rule.id, ...move }
    return null
  }
  return null
}

/** Component wrapper that recomputes when the source state or locale changes. */
export function useNextMove(source) {
  return computed(() => buildNextMove(source()))
}
