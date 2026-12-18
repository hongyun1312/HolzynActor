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
 * View model for world initialisation stages: plain data with no Vue dependency.
 *
 * The backend runs eleven strictly ordered steps, but a flat list of eleven would ask the user to remember
 * why a cast roster and character generation are separate clicks, and to work out that eleven steps really
 * answer five questions. Grouping into five stages changes neither the execution order nor any backend
 * semantics; it only sets the granularity of display and orchestration.
 *
 * The grouping must stay a contiguous slice of backend order. Backend gates only guarantee that earlier
 * required steps are done, so reordering by theme would run world time before family and map, whose writes
 * would then land after the clock and make observation inconsistent. The steps arrays here must therefore
 * match the backend enum order.
 *
 * Text lives in the init locale namespace; the resolvers below take the translator so this module stays free
 * of framework imports.
 */

/** Locale namespace holding every stage and step label */
const NS = 'init'

/**
 * Step metadata keyed by step code, matching WorldInitStep.code() in the backend.
 *
 * Copy is written for users and answers what this step produces, never how it is implemented.
 */
export const INIT_STEP_META = {
  worldview: {
    labelKey: `${NS}.step.worldview.label`,
    shortKey: `${NS}.step.worldview.short`,
    hintKey: `${NS}.step.worldview.hint`,
    optional: false,
    weight: 1
  },
  locations: {
    labelKey: `${NS}.step.locations.label`,
    shortKey: `${NS}.step.locations.short`,
    hintKey: `${NS}.step.locations.hint`,
    optional: false,
    weight: 8
  },
  cast: {
    labelKey: `${NS}.step.cast.label`,
    shortKey: `${NS}.step.cast.short`,
    hintKey: `${NS}.step.cast.hint`,
    optional: false,
    weight: 8
  },
  characters: {
    labelKey: `${NS}.step.characters.label`,
    shortKey: `${NS}.step.characters.short`,
    hintKey: `${NS}.step.characters.hint`,
    optional: false,
    weight: 12
  },
  npcs: {
    labelKey: `${NS}.step.npcs.label`,
    shortKey: `${NS}.step.npcs.short`,
    hintKey: `${NS}.step.npcs.hint`,
    optional: false,
    weight: 25
  },
  relations: {
    labelKey: `${NS}.step.relations.label`,
    shortKey: `${NS}.step.relations.short`,
    hintKey: `${NS}.step.relations.hint`,
    optional: false,
    weight: 22
  },
  family: {
    labelKey: `${NS}.step.family.label`,
    shortKey: `${NS}.step.family.short`,
    hintKey: `${NS}.step.family.hint`,
    optional: true,
    weight: 2
  },
  world_map: {
    labelKey: `${NS}.step.worldMap.label`,
    shortKey: `${NS}.step.worldMap.short`,
    hintKey: `${NS}.step.worldMap.hint`,
    optional: true,
    weight: 20
  },
  world_time: {
    labelKey: `${NS}.step.worldTime.label`,
    shortKey: `${NS}.step.worldTime.short`,
    hintKey: `${NS}.step.worldTime.hint`,
    optional: false,
    weight: 3
  },
  macro: {
    labelKey: `${NS}.step.macro.label`,
    shortKey: `${NS}.step.macro.short`,
    hintKey: `${NS}.step.macro.hint`,
    optional: true,
    weight: 30
  },
  knowledge: {
    labelKey: `${NS}.step.knowledge.label`,
    shortKey: `${NS}.step.knowledge.short`,
    hintKey: `${NS}.step.knowledge.hint`,
    optional: true,
    weight: 20
  }
}

/** The five stages, each a contiguous slice of the eleven backend steps */
export const INIT_STAGES = [
  {
    key: 'foundation',
    nameKey: `${NS}.stage.foundation.name`,
    subtitleKey: `${NS}.stage.foundation.subtitle`,
    icon: 'Location',
    steps: ['worldview', 'locations']
  },
  {
    key: 'cast',
    nameKey: `${NS}.stage.cast.name`,
    subtitleKey: `${NS}.stage.cast.subtitle`,
    icon: 'User',
    steps: ['cast', 'characters']
  },
  {
    key: 'residents',
    nameKey: `${NS}.stage.residents.name`,
    subtitleKey: `${NS}.stage.residents.subtitle`,
    icon: 'Connection',
    steps: ['npcs', 'relations']
  },
  {
    key: 'settle',
    nameKey: `${NS}.stage.settle.name`,
    subtitleKey: `${NS}.stage.settle.subtitle`,
    icon: 'Clock',
    steps: ['family', 'world_map', 'world_time']
  },
  {
    key: 'polish',
    nameKey: `${NS}.stage.polish.name`,
    subtitleKey: `${NS}.stage.polish.subtitle`,
    icon: 'Collection',
    steps: ['macro', 'knowledge']
  }
]

/** Backend execution order, flattened */
export const INIT_STEP_ORDER = INIT_STAGES.flatMap((s) => s.steps)

/**
 * Steps a daily world never shows: the macro social template.
 *
 * It does not exist there rather than being skipped. A daily world has no macro layer, so WorldInitStep.MACRO
 * reports visibleIn(DAILY) as false and the status endpoint never returns it. Drawing the step anyway would
 * leave the user facing a to do item that can never complete.
 */
const DAILY_HIDDEN_STEPS = new Set(['macro'])

/**
 * Stage copy that changes with the world mode.
 *
 * Dropping the macro step leaves the polish stage holding only the knowledge base, so its subtitle can no
 * longer promise a macro template; a name that still says so is what makes the user ask why the macro step
 * is missing. Only stages whose meaning actually changes get an override.
 */
const DAILY_STAGE_COPY = {
  polish: { nameKey: `${NS}.stage.polishDaily.name`, subtitleKey: `${NS}.stage.polishDaily.subtitle` }
}

/** Stage list for a world mode; daily worlds drop the macro step and any stage left empty */
export function stagesForMode(mode) {
  if (mode !== 'daily') return INIT_STAGES
  return INIT_STAGES.map((stage) => ({
    ...stage,
    ...(DAILY_STAGE_COPY[stage.key] || {}),
    steps: stage.steps.filter((code) => !DAILY_HIDDEN_STEPS.has(code))
  })).filter((stage) => stage.steps.length > 0)
}

/** Step codes of a world mode in backend order, flattened */
export function stepOrderForMode(mode) {
  return stagesForMode(mode).flatMap((s) => s.steps)
}

/** Step code to its owning stage */
export const STAGE_BY_STEP = INIT_STAGES.reduce((map, stage) => {
  stage.steps.forEach((code) => {
    map[code] = stage
  })
  return map
}, {})

/** Codes of the optional steps */
export const OPTIONAL_STEP_CODES = INIT_STEP_ORDER.filter((code) => INIT_STEP_META[code]?.optional)

/** Locale key of a step field, so callers can translate without reaching into the table */
export function stepKey(code, field = 'label') {
  const meta = INIT_STEP_META[code]
  return meta?.[`${field}Key`] || ''
}

/** Full step name; falls back to the code when the status endpoint omits a label */
export function stepLabel(code, t) {
  const key = stepKey(code)
  return (key && t ? t(key) : '') || code || ''
}

/** Short step name used where space is tight */
export function stepShort(code, t) {
  const key = stepKey(code, 'short')
  return (key && t ? t(key) : '') || code || ''
}

/** Stage name translated through the given translator */
export function stageName(stage, t) {
  return (stage?.nameKey && t ? t(stage.nameKey) : '') || ''
}

/** Stage subtitle translated through the given translator */
export function stageSubtitle(stage, t) {
  return (stage?.subtitleKey && t ? t(stage.subtitleKey) : '') || ''
}

/** Steps of a stage with their labels resolved, in backend order */
export function stepsOfStage(stage, t) {
  return (stage?.steps || []).map((code) => ({
    code,
    label: stepLabel(code, t),
    short: stepShort(code, t),
    hint: (stepKey(code, 'hint') && t ? t(stepKey(code, 'hint')) : '') || '',
    optional: !!INIT_STEP_META[code]?.optional
  }))
}

/**
 * Rough duration estimate in minutes, rounded up.
 *
 * It only sets an expectation before starting. Real duration depends heavily on the model and worldview
 * length, so this sums a typical cost per step and always answers with a range rather than one number.
 */
export function estimateMinutes(options = {}) {
  const cast = Number(options.castCount) > 0 ? Number(options.castCount) : 6
  // Residents default to the cast size, the same rule the backend applies when no count is sent
  const npc = Number(options.npcCount) > 0 ? Number(options.npcCount) : cast
  let seconds = INIT_STEP_META.worldview.weight
  seconds += INIT_STEP_META.locations.weight
  // Measured on a real model with a medium worldview: about 17s per detailed character and 35s per resident
  seconds += INIT_STEP_META.cast.weight + cast * 17
  seconds += INIT_STEP_META.characters.weight + cast * 3
  seconds += INIT_STEP_META.npcs.weight + npc * 35
  seconds += INIT_STEP_META.relations.weight
  if (options.includeFamily !== false) seconds += INIT_STEP_META.family.weight
  if (options.includeMap !== false) seconds += INIT_STEP_META.world_map.weight
  seconds += INIT_STEP_META.world_time.weight
  if (options.includeMacro) seconds += INIT_STEP_META.macro.weight
  if (options.includeKnowledge) seconds += INIT_STEP_META.knowledge.weight
  return {
    min: Math.max(1, Math.round(seconds / 60)),
    max: Math.max(2, Math.round((seconds * 1.7) / 60))
  }
}

/**
 * Normalised display state of one step.
 *
 * The backend reports both status and satisfied. Status says whether this run executed the step, satisfied
 * says whether the data exists now, and the interface only cares about the latter: the user wants to know
 * whether the world has these things, not whether an execution record was written.
 */
export function normalizeStepState(step) {
  if (!step) return 'pending'
  if (step.status === 'FAILED') return 'failed'
  if (step.status === 'RUNNING') return 'running'
  if (step.status === 'SKIPPED') return 'skipped'
  if (step.status === 'DONE' || step.satisfied === true) return 'done'
  return 'pending'
}

/** Whether the step already has a result, whether it completed or was explicitly skipped */
export function isStepSettled(step) {
  const state = normalizeStepState(step)
  return state === 'done' || state === 'skipped'
}

/** Aggregate state of a stage: fully done, running, failed or waiting */
export function stageState(stage, stepMap, runningCode) {
  const list = stage?.steps || []
  if (runningCode && list.includes(runningCode)) return 'running'
  let done = 0
  let failed = false
  let running = false
  for (const code of list) {
    const step = stepMap?.get?.(code)
    const state = normalizeStepState(step)
    if (state === 'running') running = true
    if (state === 'failed') failed = true
    if (state === 'done' || state === 'skipped') done += 1
  }
  if (running) return 'running'
  if (done === list.length) return 'done'
  if (failed) return 'failed'
  return done > 0 ? 'ready' : 'pending'
}
