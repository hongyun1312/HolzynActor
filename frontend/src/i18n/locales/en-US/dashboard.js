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
  init: {
    title: 'This world is not fully initialised yet',
    progress: 'Required {requiredDone}/{requiredTotal} · All {done}/{total}',
    defaultMessage:
      'The worldview, locations, character cards, ordinary NPCs, relationships, map and world time must be generated in order before the world can run normally.',
    go: 'Finish initialisation'
  },
  head: {
    projectFallback: 'Project',
    rtActive: 'Realtime decisions active',
    rtInactive: 'Realtime decisions inactive',
    manualTitle: 'Always on: the world keeps advancing even without the world map page open (manual overrides page state)',
    manualLabel: 'Always on',
    rate: 'Rate ×{rate} · game hours per real hour',
    summaryFallback: 'No worldview summary yet; open World details to complete it'
  },
  macro: {
    title: 'Macro society',
    uninitialized: 'Not initialised',
    tooltip:
      'AI intensity: {intensity}, the density of AI use by agents (independent of run mode); the world has run for {day} days',
    intensity: 'AI intensity: {intensity} · day {day}',
    initHint: 'Initialises after simulation advances (daily macro tick at 00:05)',
    population: 'Population',
    populationUnit: 'people (macro population pool)',
    grainPrice: 'Grain price',
    grainSub: 'cash per dan · market {activity}',
    grievance: 'Grievance',
    grievanceSub: 'livelihood → opinion → faction causal chain',
    season: 'Season · harvest',
    seasonSub: 'Harvest factor (season × weather × accumulation)',
    seasonLater: 'Generated after one full game day',
    detail: 'Macro details',
    detailLink: 'Sandbox macro panel →',
    detailSub: 'Grievance and recent macro events',
    seasons: {
      spring: 'Spring',
      summer: 'Summer',
      autumn: 'Autumn',
      winter: 'Winter'
    },
    templates: {
      xianxia: 'Xianxia · agrarian',
      ancient: 'Ancient · agrarian',
      wuxia: 'High martial · agrarian',
      modern: 'Modern · industrial',
      future: 'Future · information'
    },
    defaultIntensity: 'Standard'
  },
  stats: {
    characters: {
      label: 'Characters',
      unit: 'people',
      hint: 'Special characters have an 11-dimension profile and memory; ordinary characters are scheduled as groups',
      missing: 'No characters yet',
      breakdownSpecial: 'Special',
      breakdownCommon: 'Ordinary',
      action: 'Open characters'
    },
    knowledge: {
      label: 'Knowledge',
      unit: 'documents',
      hint: 'Documents such as the world setting and character knowledge; retrieval uses vector similarity',
      missing: 'No knowledge documents yet',
      breakdownChunks: 'Vector chunks',
      breakdownVectorized: 'Vectorized',
      action: 'Open knowledge'
    },
    memory: {
      label: 'Memory (active)',
      unit: 'entries',
      hint: 'Counts active long-term memory only (soft-deleted rows and type=plan excluded); character-level is personal experience, project-level is the world chronicle and milestones',
      hintPartial:
        'Counts active long-term memory only (soft-deleted rows and type=plan excluded); more than one page, breakdown hidden',
      missing: 'Accumulates as the world runs',
      breakdownCharacter: 'Character-level',
      breakdownProject: 'Project-level',
      action: 'Open world memory'
    },
    ai: {
      label: 'AI usage',
      unit: 'Tokens',
      hint: 'Cumulative inference usage for this project across decisions, dialogue, memory and every other scene',
      missing: 'No model calls yet',
      breakdownCalls: 'Calls',
      action: 'Open AI usage'
    }
  },
  recent: {
    title: 'Recent activity',
    empty: 'No activity yet; start a dialogue, trigger an action or advance the simulation to see events, actions and dialogues here.',
    types: {
      event: 'World event',
      action: 'Character action',
      dialog: 'Dialogue',
      memory: 'Memory'
    },
    memoryKinds: {
      summary: 'Summary',
      fact: 'Fact',
      episodic: 'Experience',
      reflection: 'Reflection',
      plan: 'Plan',
      memory: 'Memory'
    },
    conversation: 'Conversation: {title}',
    groupChat: 'Group chat',
    singleChat: 'Single chat',
    memory: 'Memory ({kind}): {content}'
  },
  status: {
    generated: 'Character cards generated',
    ongoing: 'In progress',
    draft: 'Draft',
    stopped: 'Stopped',
    paused: 'Paused',
    running: 'Advancing'
  },
  realtime: {
    manual: 'Always on',
    sandbox: 'World map page open',
    evolution: 'Evolution session running',
    source: 'Current source: {sources}',
    noSource: 'No current source (world time can be advanced manually from the world map)',
    hint: 'Realtime decisions let characters act on their own schedules. {why}',
    actions: {
      chat: 'Open dialogue',
      chatTitle: 'Single or group chat with characters while the world keeps advancing',
      sandbox: 'World map',
      sandboxTitle: 'See what is happening and control the world clock',
      characters: 'New character',
      charactersTitle: 'Create a special NPC and generate an 11-dimension profile',
      init: 'World initialisation',
      initTitle: 'Regenerate the world setting and cast (requires confirmation)'
    }
  },
  initConfirm: {
    title: 'World initialisation',
    body: 'You are about to open World initialisation.\nInitialisation runs five stages in order: 1 world foundation (worldview and locations), 2 core characters (cast and profiles), 3 residents (ordinary residents and relationships), 4 world assembly (families, map and world time), 5 completion (macro template and knowledge base).\n\nRequired: foundation, characters, residents and world time. Optional: families and genetics, world map, macro template and knowledge vectorization (incomplete optional items only downgrade).\nThe page only reads status and never calls AI by itself; use the play button at the top right to run it, pausing is allowed and you can resume later. Continue?',
    confirm: 'Open initialisation',
    cancel: 'Cancel'
  }
}
