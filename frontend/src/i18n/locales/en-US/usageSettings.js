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

export default {
  header: {
    title: 'AI usage',
    descProject:
      'Project-level AI usage: call count, tokens and cache hits over the last 7 or 30 days or a custom range, with character and scene dimensions.',
    descGlobal:
      'User-level usage aggregated across all projects by project, scene, model and date, over the last 7 or 30 days or a custom range.'
  },
  alerts: {
    projectTitle: 'AI usage is tracked per project and travels in .holzyn packages.',
    projectDesc:
      'This page counts the current project (usage/stats filtered by projectId, with a character dimension in the detail rows) and supports the last 7 or 30 days or a custom range.',
    userTitle: 'AI usage is the total across all projects (user-level aggregate).',
    userDesc:
      'This page totals AI usage across all projects of the current user without a project filter, with project, scene, model and date dimensions and a last 7 or 30 days or custom range filter.'
  },
  cards: {
    calls: 'Calls',
    tokenIn: 'Input tokens',
    tokenOut: 'Output tokens',
    cacheHitRate: 'Cache hit rate',
    cacheHit: 'Hit tokens',
    cacheMiss: 'Missed tokens',
    totalDuration: 'Total duration'
  },
  filters: {
    last7: 'Last 7 days',
    last30: 'Last 30 days',
    custom: 'Custom',
    rangeSeparator: 'to',
    startPlaceholder: 'Start',
    endPlaceholder: 'End',
    query: 'Search',
    sceneHint:
      'Scenes: dialog=dialogue / card_gen=character card / action=action / crowd=crowd / title_gen=title / location_extract=location / memory=memory / import=import / embedding=embedding / world_event=world event generation'
  },
  tabs: {
    project: 'By project',
    scene: 'By scene',
    model: 'By model',
    date: 'By date',
    character: 'By character',
    characterNote: 'Character aggregation also comes from the server; without a mounted world it uses the cross-world usage archive.'
  },
  columns: {
    project: 'Project',
    scene: 'Scene',
    model: 'Model',
    date: 'Date',
    character: 'Character',
    count: 'Calls',
    tokenIn: 'Input tokens',
    tokenOut: 'Output tokens',
    hitRate: 'Hit rate',
    duration: 'Duration (ms)',
    time: 'Time',
    tokenInShort: 'In',
    tokenOutShort: 'Out',
    hit: 'Hit',
    miss: 'Miss',
    durationShort: 'Duration (ms)'
  },
  detail: {
    title: 'Details',
    characterIdTitle: 'Character ID: {id}',
    sceneTitle: 'Scene: {scene}',
    projectLevel: 'Project-level',
    characterFallback: 'Character {id}',
    truncated: 'Only the latest {count} detail rows are shown; totals and aggregates above cover every call'
  },
  messages: {
    loadFailed: 'Failed to load usage'
  }
}
