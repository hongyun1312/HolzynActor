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
  shell: {
    brandLabel: 'Tutorial',
    breadcrumb: 'Getting started'
  },
  header: {
    title: 'Getting started tutorial',
    desc: 'Chapter by chapter, get this world running',
    replayTour: 'Replay interface tour',
    replayGuide: 'Replay getting started guide',
    resetProgress: 'Reset progress'
  },
  progress: {
    text: '{done} / {total} chapters complete',
    allDone: 'All done; enjoy the world.',
    done: 'Done',
    markDone: 'Mark done',
    undoChip: 'Mark undone'
  },
  chapters: {
    concept: {
      title: 'What this actually is',
      desc: 'Not "chatting with AI", but "letting a group of AI characters live in a world that keeps running".',
      step1: 'The world has its own clock: it keeps running even when you close the page (real time × rate).',
      step2: 'Each character has memory, emotions, physiological needs, a relationship network and long-term goals.',
      step3: 'AI cost is not a constraint of this project; call volume only shows whether the world is really running.',
      actionGallery: 'Open world gallery'
    },
    start: {
      title: 'Start a world in three steps',
      desc: 'New project, world initialisation, resume the clock; then the world runs on its own.',
      step1: 'Create a project: write the worldview yourself or upload a novel or setting file and let AI parse it into a structured world.',
      step2: 'World initialisation generates locations, character cards, relationships and initial events; progress is visible live.',
      step3: 'The clock starts paused; after entering the project press Advance at the top for the world to start running.',
      actionNew: 'New project',
      actionDemoSkip: 'Skip this with the demo project'
    },
    domains: {
      title: 'What the six domains cover',
      desc: 'The sidebar is grouped by what you want to do now, not by code modules.',
      step1: 'World: details, evolution, sandbox and timeline cover what is happening in the world itself.',
      step2: 'Cast: NPC cards, ordinary crowds, relationship topology and lineage cover who people are and how they are connected.',
      step3: 'Records: world memory, memory archive and knowledge cover what is inside the world and its characters.',
      step4: 'Observe: the project dashboard and AI usage show how healthy the world is.',
      step5: 'Settings: general, API configuration, prompt templates and appearance and layout.',
      step6: 'The pinned World map and Dialogue are the most frequent entries, one click away from any page.',
      actionWorld: 'Open world details',
      actionCharacters: 'Open characters'
    },
    interact: {
      title: 'How to interact with the world',
      desc: 'Three ways: watch, talk and intervene.',
      step1: 'Watch: see where characters are and what they do on the world map, and read past events on the timeline.',
      step2: 'Talk: open a private or group dialogue; characters reply with their memory, emotions and physiological state.',
      step3: 'Intervene: advance time or inject events on the world evolution or dashboard pages, or rewrite the world setting.',
      actionChat: 'Talk to villagers',
      actionMap: 'Open world map'
    },
    observe: {
      title: 'Check that it is really running',
      desc: 'The AI status in the top bar is the main gauge; the debug console has single-call detail.',
      step1: 'The activity dot and status drawer show calls, tokens, cache hits, mean and P95 latency and scene breakdown for the last 30 minutes.',
      step2: 'Failed calls do not stop the world: the decision chain falls back to the procedural path when AI fails (fail-open).',
      step3: 'The debug console (/debug/) is a separate troubleshooting frontend with AI trace text, database browsing, live logs and event streams.',
      actionUsage: 'Open AI usage',
      actionDebug: 'Open debug console'
    },
    keys: {
      title: 'Shortcuts and interface preferences',
      desc: 'Many pages and deep features; these keys save a lot of back-and-forth clicking.',
      step1: 'Ctrl+K: command palette and a global search over characters, locations, events and knowledge; Enter opens the result.',
      step2: 'Ctrl+B collapses or expands the sidebar; Ctrl+Shift+L switches light and dark themes.',
      step3: 'Ctrl+Shift+T replays the interface tour; Alt+1 to Alt+5 jump to the first five domains.',
      step4: 'Drag the sidebar width, change information density in Appearance and layout (three levels) and pin frequently used panels.',
      actionAppearance: 'Open appearance and layout settings',
      actionShortcuts: 'Show all shortcuts'
    }
  },
  demo: {
    label: 'Demo project: ',
    name: 'Fusheng Town · Qingyu Town',
    descLead: 'Do not want to build a world from scratch? Project ID ',
    descAfterCode:
      ' is the built-in demo town: a cozy island life simulation with 12 characters, a realistic world map and a full relationship network. The entries below open it directly, and nothing you click can break its data since it exists for you to try.',
    openDashboard: 'Open demo dashboard',
    chat: 'Talk to villagers',
    map: 'Open world map',
    timeline: 'Browse timeline'
  },
  note: {
    whyTitle: 'Why the interface looks like this:',
    whyBody:
      'The sidebar is persistent navigation grouped by domain (World, Cast, Records, Observe, Settings), and the icon row at the top opens drawers at any time (sandbox, dialogue, command palette, AI status, help). It follows familiar SillyTavern muscle memory: frequent entries always sit in the same place, pages use layered tabs rather than going back to switch.',
    tavernBody:
      'If you are used to SillyTavern: this project has no freely dragged panels and no unmodified single-key shortcuts, to avoid conflicts with input fields, but every old link still works; saved bookmarks do not 404.'
  }
}
