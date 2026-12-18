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
 * English settings vocabulary, starting with the model provider page.
 *
 * Role labels appear in chips, selects, radio groups and messages, so they are defined
 * once here and resolved through helpers in modelApiMeta.js.
 */
export default {
  general: {
    page: {
      title: 'General',
      descProject: 'Basics, world clock and data',
      descGlobal: 'Account, appearance and language'
    },
    account: {
      title: 'Local account',
      desc: 'Nickname, avatar and how characters see you',
      edit: 'Edit local account',
      dialogTitle: 'Edit local account',
      dialogDesc: 'Applies right away; characters use it from their next reply'
    },
    contentLanguage: {
      title: 'World output language',
      desc: 'Language this world writes its content in',
      label: 'Output language',
      hint: 'Independent of the interface language',
      noSetting: 'This world has no saved setting yet, so the language cannot be changed.',
      saved: 'World output language switched; the next generation uses it',
      failed: 'Could not switch the world output language'
    },
    appearance: {
      title: 'Theme and appearance',
      descProject: 'Theme, accent colour and language',
      descGlobal: 'Theme, accent colour and language',
      language: 'Language',
      languageHint:
        'Applies site wide, takes effect immediately and is remembered. The desktop tray menu and window title follow.',
      mode: 'Light or dark',
      modeSystem: 'Follow system',
      modeLight: 'Light',
      modeDark: 'Dark',
      accent: 'Accent colour',
      accentCurrent: 'Current accent: {color}',
      genreFollow: 'Genre palette',
      genreCurrentApplied: 'Genre: {genre} (palette applied)',
      genreCurrentOff: 'Genre: {genre} (palette off)',
      genreNone: 'This project has no world genre yet',
      genreGlobal: 'Genre palettes apply once you enter a project',
      projectAccent: 'Project accent',
      resetAccent: 'Reset to default or genre',
      projectAccentHint: 'Changes this project accent only and overrides the genre palette',
      background: 'Background',
      bgSolid: 'Solid',
      bgCloud: 'Cloud train',
      bgGrid: 'Grid tiles',
      bgSolidHint: 'A flat colour that follows the light or dark theme, the cheapest option',
      bgCloudHint: 'Animated site background: sunset clouds in light mode, night sky in dark mode',
      bgGridHint:
        'A 10px grid plus coloured tiles that fade about 0.6 seconds after the pointer passes, tinted by the accent colour',
      bgReduced: 'Reduce motion is enabled system wide, so tiles are paused; the static grid stays',
      resolution: 'Render resolution',
      resolutionHint:
        '{percent}% (lower costs less GPU; the renderer also drops noise detail automatically when the GPU struggles)'
    },
    preset: {
      deepseek: 'DeepSeek blue',
      cyan: 'Nebula cyan',
      violet: 'Violet',
      pink: 'Romance pink',
      rose: 'Rose',
      green: 'Bamboo green',
      teal: 'Urban teal',
      amber: 'Historical amber',
      red: 'Mystery crimson',
      indigo: 'Neon indigo'
    },
    info: {
      title: 'Basics',
      name: 'Project name',
      code: 'Project code',
      summary: 'Summary',
      save: 'Save project info',
      nameRequired: 'Project name is required',
      saved: 'Project info saved'
    },
    clock: {
      title: 'World clock',
      desc: 'Turn the world on and set its time rate',
      status: {
        running: { text: 'Running', desc: 'The world advances by the time rate even with the page closed' },
        paused: { text: 'Paused', desc: 'World time is paused (resume with Start in the world map topbar)' },
        stopped: { text: 'Stopped', desc: 'World running is off: the engine does not advance this project' }
      },
      worldRunning: 'World running',
      runningOn: 'On: the world keeps advancing by the time rate with the page closed',
      runningOff: 'Off: the engine stops advancing this project until you turn it back on',
      rate: 'Time rate',
      rateHint: 'x{rate}: one real hour advances {rate} game hours (the default 24 makes one real hour one game day)',
      adv: 'Advanced: world time anchor',
      advTip:
        'Rarely needs changing. The anchor calibrates real time against world time: editing the start game hour jumps world time straight to that hour.',
      anchorAt: 'Anchor real time',
      anchorPlaceholder: 'Anchor time, the world clock origin',
      startHour: 'Start game hour',
      startHourHint: 'Game hour the anchor corresponds to',
      save: 'Save anchor',
      saved: 'World clock anchor saved'
    },
    engine: {
      title: 'Agent engine mode',
      desc: 'How much AI this project spends: mode sets the rhythm, intensity sets the density',
      runMode: 'Engine mode',
      current: 'Current: {name}',
      aiIntensity: 'AI intensity',
      save: 'Save engine mode and AI intensity',
      mode: { minimal: 'Minimal (cheapest)', standard: 'Standard (default)', ultimate: 'Ultimate (full AI)' },
      intensity: {
        programmatic: 'Pure rules (no AI)',
        light: 'Light AI (half budget)',
        full: 'Standard (default)',
        max: 'Full AI (maximum narration)'
      },
      saved: 'Engine mode {runMode} and AI intensity {intensity} saved'
    },
    group: {
      title: 'Group chat',
      desc: 'Reply cap per round in group chat, from 1 to 20.',
      maxReplies: 'Replies per round',
      saved: 'Reply cap set to {count}'
    },
    suggestions: {
      title: 'Reply suggestions',
      desc: 'After a character speaks, three lines you could say next (advance, probe, retreat) appear above the composer. Click one to put it in the input box.',
      label: 'Generate automatically',
      on: 'On: generated after every round, with a Refresh button for another three',
      off: 'Off: nothing is generated automatically; use the help button above the composer when you want three',
      saved: 'Reply suggestion setting saved'
    },
    backup: {
      title: 'World backup (export and import)',
      desc: 'Packs the world into a .holzyn file; close the world first',
      action: 'Back to world gallery'
    },
    danger: {
      title: 'Danger zone',
      desc: 'Deleting removes this world and everything in it',
      delete: 'Delete project',
      confirm: 'Delete project "{name}"? This cannot be undone.',
      confirmTitle: 'Confirm delete',
      deleted: 'Project deleted'
    },
    message: {
      saveFailed: 'Save failed',
      actionFailed: 'Action failed',
      runningOn: 'World running is on: the world advances continuously',
      runningOff: 'World running is off: the engine no longer advances this project',
      rateSaved: 'Time rate set to x{rate}'
    }
  },
  dialog: {
    title: 'Settings · Global (user level)',
    alertTitle: 'Global (user level) settings shared by every project',
    alertDesc:
      'Configure user level API and prompt defaults here and review AI usage across all projects. Project specific settings such as basics, world clock, import and export, and the danger zone live in that project space under Settings.',
    close: 'Close'
  },
  apiPage: {
    title: 'API configuration',
      descProject: 'Fill the base URL and key, then add models under it',
    descGlobal: 'User level default endpoints, shared by every project.',
    projectScopeTitle: 'Project level wins, falling back to user level when unset.',
    projectScopeDesc:
      'Providers marked user level apply to every project. Keys are stored encrypted and only the last 4 characters show.',
    globalScopeTitle: 'These are the default endpoints for every project.',
    globalScopeDesc: 'A project can override them. Keys are stored encrypted and only the last 4 characters show.'
  },
  assistant: {
    title: 'Assistant settings',
    desc: 'The project level AI assistant: explains the project, the world, its characters and the macro layer, searches world knowledge and project documents, and answers in narrative or factual mode.',
    introTitle: 'Project level AI assistant',
    introRoleLabel: 'Role',
    introRole:
      ': the conversational door between you and the world. It explains the project itself and narrates what is happening in your world.',
    introEntryLabel: 'Entry',
    introEntry:
      ': the floating panel in the bottom right, draggable, or the {shortcut} shortcut; {esc} collapses it and it persists across pages.',
    introAbilityLabel: 'Abilities',
    introAbility:
      ': project tour, world state, character readings, macro explanations and knowledge search across world knowledge and project documents.',
    introModeLabel: 'Two modes',
    introMode:
      ': narrative by default, facts for bones and literature for flesh. A question carrying how many, a number or data switches it to strict factual mode automatically, and saying use data in a single turn switches it explicitly; the session default shows as a badge in the assistant sidebar.',
    docsTitle: 'Project document index (docs/ vector search)',
    docsDesc:
      'When the assistant answers what a feature or design document says, it searches the docs/ directory. The first use chunks and vectorises everything, later runs rebuild incrementally from changed files, and when no vector provider is configured or vectorising fails it falls back to keyword search and marks the source as degraded.',
    enabled: 'Enabled',
    disabled: 'Disabled',
    docCount: '{count} documents',
    chunkCount: '{count} chunks',
    vectorChunks: '{count} vectors',
    lastError: 'Last indexing error: {message}',
    rebuilding: 'Rebuilding…',
    rebuild: 'Rebuild document index',
    toolsTitle: 'Conversation tools (read only sources)',
    toolsDesc: 'Data sources the assistant tool loop can call. All of them are read only and change no world state.',
    toolsLoading: 'Loading the tool list…'
  },
  appearance: {
    title: 'Appearance and layout',
    desc: 'Sidebar width, information density, pinned panels and the tour. Every preference stays in this browser and never touches project data.',
    restartTour: 'Replay the tour',
    reset: 'Restore defaults',
    sidebarTitle: 'Domain sidebar',
    sidebarTip: 'Decides which page you go to; below 1024px wide it slides in instead',
    sidebarWidth: 'Sidebar width',
    sidebarCollapsed: 'Collapsed by default',
    sidebarCollapsedHint: 'Collapsed shows icons only, 56px wide',
    sidebarDrag: 'Allow drag to resize',
    sidebarDragHint: 'Turning this off hides the drag handle on the right edge to avoid accidental drags',
    densityTitle: 'Information density',
    densityTip: 'Affects row height, spacing and content padding together',
    contentWidth: 'Content width',
    contentHintWide: 'Better for tables and graphs',
    contentHintCentered: 'Better for reading long text (recommended)',
    drawersTitle: 'Pinned panels',
    drawersTip: 'A pinned panel stays open and squeezes the content area; Esc or clicking away will not close it',
    drawerLeft: 'Left',
    drawerRight: 'Right',
    drawerPinned: 'Pinned',
    drawerOpening: 'Open',
    drawerClose: 'Close',
    drawerOpen: 'Open',
    drawerUnpin: 'Unpin',
    drawerPin: 'Pin',
    helpTitle: 'Getting started aids',
    helpTip: 'Entries moved in the new layout, so these aids help you rebuild muscle memory quickly',
    tourLabel: 'Interface tour',
    tourPlay: 'Play the tour',
    tourSeen: 'Watched already; replay any time',
    tourUnseen: 'Not watched yet',
    hotkeyLabel: 'Shortcut reference',
    openHelp: 'Open the help panel',
    hotkeyList: 'Command palette Ctrl+K · sidebar Ctrl+B · density Ctrl+Shift+D',
    drawer: {
      workspace: 'Main workspace',
      cast: 'Cast',
      mind: 'Memory and knowledge',
      world: 'World setting',
      aiRuntime: 'AI runtime',
      help: 'Help and shortcuts'
    }
  },
  modelApi: {
    title: 'Model providers',
    addProvider: 'Add provider',
    test: 'Test connection',
    edit: 'Edit',
    more: 'More actions',
    default: 'Default',
    userScope: 'User level',
    disabled: 'Disabled',
    keyUnset: 'not set',
    keyValue: 'API Key {value}',
    modelCount: '{count} models',
    setDefault: 'Set as default provider',
    deleteProvider: 'Delete provider',
    expand: 'Expand models',
    collapse: 'Collapse models',
    descProject:
      'One provider, one Base URL and key; models hang under it',
    descUser:
      'A provider is the unit of configuration: enter a Base URL and key once, then attach text, embedding and decision models and record each context window. API keys are stored encrypted and only the last four characters are shown.',
    roleBar: {
      all: 'All models',
      allHint: 'Show model rows of every role',
      hint: 'Filter by role; without a decision model the judge falls back to the text model',
      only: 'Showing {label} only, click again to clear the filter',
      tip: '{label}: {hint}'
    },
    role: {
      text: {
        label: 'Text model',
        short: 'Text',
        hint: 'Text drives the main AI: dialogue, character cards, actions, events, group chat and generation'
      },
      embedding: {
        label: 'Embedding model',
        short: 'Embedding',
        hint: 'Embedding powers knowledge RAG and memory vectors over the OpenAI compatible /embeddings endpoint'
      },
      decision: {
        label: 'Decision model',
        short: 'Decision',
        hint: 'Decision handles real-time and judging calls, and falls back to the text model when unset'
      }
    },
    empty: {
      title: 'No providers yet',
      desc: 'A provider is the unit of configuration: enter a Base URL and API key once, then attach text, embedding and decision models to it.',
      action: 'Add the first provider'
    },
    dialog: {
      addTitle: 'Add provider',
      editTitle: 'Edit provider',
      name: 'Name',
      namePlaceholder: 'For example: DeepSeek, Zhipu, local gateway',
      nameRequired: 'Enter a provider name',
      baseUrl: 'Base URL',
      baseUrlPlaceholder: 'OpenAI compatible URL, for example https://api.deepseek.com/v1',
      baseUrlRequired: 'Enter the Base URL',
      baseUrlHint:
        'Every model under this provider shares this URL and key; trailing slashes are removed automatically.',
      apiKey: 'API Key',
      keyKeepPlaceholder: 'Leave empty to keep the current key',
      keyPlaceholder: 'Enter this provider API key',
      keyRequired: 'Enter the API key',
      stream: 'Streaming',
      streamHint: 'Whether this provider supports SSE streaming, which the chat page uses',
      remark: 'Note',
      remarkPlaceholder: 'Purpose or billing note (optional)'
    },
    modelDialog: {
      addTitle: 'Add model',
      editTitle: 'Edit model',
      name: 'Model name',
      namePlaceholder: 'Pick a model the endpoint returned, or type a name',
      nameHint: 'Fetch list reads /models from this provider; you can also type a name the endpoint does not list.',
      fetchList: 'Fetch list',
      role: 'Role',
      nameRequired: 'Select or type a model name',
      roleRequired: 'Select a role',
      ctx: 'Context window',
      ctxPlaceholder: 'For example 128K or 1M',
      ctxHint:
        'Empty means unknown. It is displayed and stored only and never trims runtime context; the input budget still comes from each scene inject and budget setting.',
      defaultLabel: 'Default model',
      defaultHint: 'Make it the default for this role',
      defaultNote: 'Only one default per role; without one the first enabled model is used.',
      enabled: 'Enabled',
      enabledHint: 'Available at runtime',
      enabledNote: 'Disabling keeps the configuration, but the runtime will not pick it.',
      remark: 'Note',
      remarkPlaceholder: 'For example: main dialogue, cheap and fast (optional)'
    },
    table: {
      colModel: 'Model',
      colRole: 'Role',
      colCtx: 'Context',
      colEnabled: 'Enabled',
      ctxPlaceholder: 'e.g. 128K',
      saving: 'Saving…',
      empty: 'No models yet: fetch them from the endpoint below, or add one by hand.',
      filteredEmpty: 'This provider has no {label}, use All above to see other roles.',
      testConnection: 'Test connection',
      setRoleDefault: 'Set as role default',
      editNameRemark: 'Edit name and note',
      deleteModel: 'Delete model'
    },
    import: {
      title: 'The endpoint returned {count} models',
      titlePending: 'The endpoint returned {count} models, {pending} pending',
      hint: '· Context accepts 128K or 1M, empty means unknown',
      selectAll: 'Select all',
      clearAll: 'Clear selection',
      collapse: 'Collapse',
      addSelected: 'Add selected',
      addSelectedCount: 'Add selected {count}',
      ctxPlaceholder: 'Context, e.g. 128K',
      none: 'Every model the endpoint returned is already listed below.'
    },
    footer: {
      fetchRemote: 'Fetch endpoint models',
      addModel: 'Add model'
    },
    message: {
      loadFailed: 'Load failed',
      testOk: 'Connected via {method} in {ms}ms',
      connectFailed: 'Connection failed',
      testFailed: 'Test failed',
      setDefaultOk: '{name} is now the default provider',
      setFailed: 'Update failed',
      deleteProviderConfirm: 'Delete provider {name}? Its {count} models are deleted too and cannot be recovered.',
      deleteConfirm: 'Confirm delete',
      deleted: 'Deleted',
      deleteFailed: 'Delete failed',
      saveFailed: 'Save failed',
      saved: 'Saved',
      providerCreated: 'Provider created, now add a model',
      ctxInvalid: 'Context takes a number; 128K and 1M are also accepted',
      roleDefaultOk: '{name} is now the default {role}',
      modelTestOk: '{name} connected in {ms}ms',
      deleteModelConfirm: 'Delete model {name}?',
      fetchEmpty: 'The endpoint returned no models; add one by hand instead',
      fetchEmptyManual: 'The endpoint returned no models; type a model name instead',
      fetchedCount: 'Fetched {count} models',
      modelAdded: 'Model added',
      fetchAllListed: 'The endpoint returned {count} models, all already listed',
      fetchSome: 'The endpoint returned {count} models, {pending} pending',
      fetchFailed: 'Failed to fetch the model list',
      pickFirst: 'Select the models to add first',
      ctxFormat: '{name} has an invalid context format',
      addFailed: 'Add failed',
      imported: 'Added {count} models',
      importPartial: 'Not everything was added: {error}'
    }
  }
}
