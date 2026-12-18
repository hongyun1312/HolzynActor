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
 * Navigation vocabulary.
 *
 * Keys mirror the identifiers in navModel.js one to one, so a lookup can be built
 * mechanically as `nav.item.${key}.name`. Keeping the identifier in the key makes
 * drift obvious when an entry is renamed or removed.
 *
 * Labels stay single words where possible: the sidebar is 232px wide and a
 * multi-word label gets truncated before the collapse threshold is reached.
 */
export default {
  domain: {
    world: { name: 'World', desc: 'Map, live feed and time' },
    cast: { name: 'Cast', desc: 'Characters, dialogue and relations' },
    mind: { name: 'Records', desc: 'Memory, knowledge and archive' },
    settings: { name: 'Settings', desc: 'Appearance, models and data' }
  },
  mode: {
    world: {
      name: 'World Mode',
      short: 'World',
      desc: 'The world advances on the engine clock while characters live inside it'
    },
    chat: { name: 'Chat Mode', short: 'Chat', desc: 'World frozen, talk to characters only' }
  },
  item: {
    sandbox: { name: 'World Map', desc: 'What is happening in this world right now' },
    live: { name: 'World Live', desc: 'Live event stream and current actions' },
    timeline: { name: 'Timeline', desc: 'Replay events and actions over time' },
    worldDetail: { name: 'World Setting', desc: 'Full worldview and structured settings' },
    dashboard: { name: 'Overview', desc: 'Project statistics and recent activity' },
    worldGraph: { name: 'World Graph', desc: 'Time, places, characters, events, relations, factions' },
    characters: { name: 'Characters', desc: 'Profiles, memory and state' },
    chat: { name: 'Dialogue', desc: 'Talk with characters' },
    crowds: { name: 'Crowd', desc: 'Ordinary character roster and scheduling' },
    topology: { name: 'Relations', desc: 'Character relation network' },
    lineage: { name: 'Lineage', desc: 'Bloodline and genetic profile' },
    worldMemory: { name: 'World Memory', desc: 'Chronicle and entity state' },
    knowledge: { name: 'Knowledge', desc: 'Documents, retrieval and milestones' },
    archive: { name: 'Memory Archive', desc: 'Cold storage for aged memory' },
    settingsEntry: { name: 'Settings', desc: 'General, models, appearance and data' },
    usage: { name: 'AI Usage', desc: 'Tokens, scenes and model usage' }
  },
  settingsItem: {
    general: { name: 'General', desc: 'Account, theme, world clock, import and export' },
    apis: { name: 'API Configuration', desc: 'Model providers and keys' },
    decisionModel: { name: 'Decision Model', desc: 'Local inference and remote API' },
    prompts: { name: 'Prompt', desc: 'Scene templates and versions' },
    usage: { name: 'AI Usage', desc: 'Tokens and model usage' },
    appearance: { name: 'Appearance', desc: 'Panel widths, density and tour' },
    assistant: { name: 'Assistant', desc: 'Project assistant and docs index' },
    playerProfile: { name: 'Player Profile', desc: 'Your persona and character relations' },
    update: { name: 'Updates & Backup', desc: 'Check updates, backup and rollback' }
  },
  drawer: {
    cast: { title: 'Cast', hint: 'Characters / crowd / relations / lineage' },
    mind: { title: 'Records', hint: 'World memory / knowledge / archive' },
    world: { title: 'World', hint: 'Map / live / timeline' },
    aiRuntime: { title: 'AI Runtime', hint: 'Running / recent calls / failures' },
    help: { title: 'Help & Shortcuts', hint: 'Shortcuts and getting started' }
  },
  topbar: {
    appearance: { name: 'Appearance', hint: 'Density / content width / sidebar' },
    settings: { name: 'Settings', hint: 'General / API / prompts / usage' }
  },
  interface: { name: 'World' },
  override: {
    daily: {
      sandbox: { name: 'Today', desc: 'A day in this world' }
    }
  }
}
