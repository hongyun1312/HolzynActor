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
 * Shell vocabulary: topbar, sidebar, drawers, command palette, onboarding.
 *
 * Navigation entry labels are not here; they live in nav.js so the navigation
 * model stays the single owner of its own wording.
 */
export default {
  mode: {
    currentHint: 'Current: {name} ({desc}). Click to switch mode',
    customized: 'Custom',
    customizedHint: 'Underlying switches differ from the preset: {deviations}',
    head: 'Operating mode',
    currentTag: 'Current',
    deviationFoot: 'Deviations: {deviations}',
    none: 'None',
    unavailable: 'This mode is not available yet',
    thawTitle: 'Unfreeze the world?',
    thawMessage: 'Switching back to world mode resumes world time from where it froze. Frozen time is not replayed.',
    thawConfirm: 'Unfreeze and switch',
    thawCancel: 'Stay in chat mode'
  },
  navigate: {
    devLocked: 'Developer mode is locked: Settings → Updates → click the version number five times',
    worldOpenFailed: 'Could not open the world: {message}',
    worldOpenHint: 'open it from the gallery first',
    modeSwitched: 'Switched to {mode}',
    modeSwitchFailed: 'Could not switch the operating mode: {message}',
    retryLater: 'try again shortly',
    pageUnavailable: 'This page is unavailable in the current mode, so you were returned to an available entry',
    switchPrompt: '{consequence} Switch now?',
    switchTitle: 'Switch to {name}',
    switchConfirm: 'Switch and go',
    switchCancel: 'Stay in the current mode',
    chatConsequence:
      'Switching to chat mode freezes world time: the world stops advancing and only conversations with characters remain.',
    sentenceEnd: '.',
    routeLoadFailed: 'The page failed to load: {message}',
    reloadPrompt: 'Unknown error. Reload the page and try again.'
  },
  sidebar: {
    title: 'Navigation',
    expand: 'Expand sidebar (Ctrl+B)',
    collapse: 'Collapse sidebar (Ctrl+B)',
    resize: 'Drag to resize, double-click to reset',
    characters: '{count} characters',
    copyLink: 'Link copied',
    copyFailed: 'Clipboard is blocked here; copy the address bar manually'
  },
  context: {
    openNewTab: 'Open in new tab',
    copyLink: 'Copy direct link',
    replayTour: 'Replay interface tour'
  },
  projectStatus: {
    draft: 'Draft',
    generated: 'Character cards ready',
    running: 'Running'
  },
  locale: {
    label: 'Language',
    switched: 'Switched to {language}'
  },
  topbar: {
    backToLibrary: 'Back to gallery',
    expandSidebar: 'Expand sidebar (Ctrl+B)',
    collapseSidebar: 'Collapse sidebar (Ctrl+B)',
    switchWorld: 'Switch world',
    worldFallback: 'World',
    recentWorlds: 'Recent worlds',
    noOtherWorlds: 'No other worlds',
    backToGallery: 'Back to gallery…',
    searchHint: 'Search and commands (Ctrl+K)',
    searchPlaceholder: 'Search pages, characters, memory and commands',
    withHotkey: '{name} ({hotkey})',
    console: 'Console'
  },
  more: {
    trigger: 'More: panels, AI runtime, help and settings',
    group: {
      panels: 'Panels',
      runtime: 'Runtime',
      settings: 'Settings',
      support: 'Help'
    }
  },
  aiRuntime: {
    window: { w30: '30 minutes', w360: '6 hours', w1440: '24 hours', w10080: '7 days' },
    noScene: 'Untagged scene',
    unknown: 'Unknown',
    unknownError: 'Unknown error',
    degraded: 'Statistics query failed, the backend degraded to an empty window',
    metric: {
      inFlight: 'In flight',
      failed: 'Failed',
      calls: 'calls in {window}',
      token: 'Token',
      cache: 'Cache hits',
      latency: 'Avg / P95'
    },
    degradedWarn:
      'Runtime status is unavailable, either because the backend is not ready or the statistics query degraded. It refreshes automatically once recovered.',
    traceOffBefore: 'AI call tracing is off, so no call statistics appear here. It takes effect after enabling',
    traceOffAfter: '. The world keeps running normally.',
    taskCenter: 'AI task centre',
    refresh: 'Refresh',
    sampledBefore: 'The window holds more calls than the scan limit, so these figures are based on the',
    sampledStrong: 'latest 20000 calls',
    sampledAfter: ' rather than the full window.',
    tab: {
      recent: 'Recent calls',
      failures: 'Failures',
      failuresCount: 'Failures ({n})',
      scenes: 'Scene mix'
    },
    emptyRecent: 'No calls in this window.',
    emptyFailures: 'No failed calls in this window.',
    character: 'Character #{id}',
    cacheHit: 'cache hit',
    noErrorInfo: 'No error message; see the call detail in the debug console',
    failuresHint:
      'A failed call never interrupts the world: the decision chain falls back to the procedural path when AI fails (fail-open). Use AI Trace in the debug console to dig into details.',
    scenesHint:
      'The scene mix shows what characters were busy with during this period. AI cost is not a constraint here; call volume only measures whether the world is really running.',
    sceneCount: '{n} calls',
    sceneFailed: ' · {n} failed',
    goUsage: 'Open AI usage',
    goDebug: 'Open debug console',
    windowText: 'last {n} min',
    tokenTenThousand: '{v}0k',
    neverUpdated: 'Not refreshed yet',
    updatedAt: 'updated {time}',
    readFailed: 'Read failed: {error}'
  },
  aiStatus: {
    success: 'Succeeded',
    failed: 'Failed',
    timeout: 'Timed out',
    degraded: 'Degraded',
    running: 'Running',
    pending: 'Queued',
    streaming: 'Streaming'
  },
  scene: {
    dialog: 'Dialogue',
    group_chat: 'Group chat',
    action: 'Action',
    action_gen: 'Decision action',
    perception: 'Perception',
    reflection: 'Reflection',
    interrupt_probe: 'Interrupt check',
    decision_sample: 'Decision model call',
    card_gen: 'Character card',
    fill_b: 'Profile completion',
    worldgen: 'World generation',
    embedding: 'Embedding',
    macro: 'Macro simulation',
    knowledge_bridge: 'Knowledge bridge',
    proactive_retrieval: 'Proactive retrieval',
    self_efficacy_update: 'Self assessment',
    muse_strategy_check: 'Strategy review',
    world_outlook: 'World outlook',
    self_check: 'Self check'
  },
  workspace: {
    resizeHint: 'Drag to resize the left pane, double-click to reset',
    expand: 'Expand {title}',
    collapse: 'Collapse {title}',
    close: 'Close {title}'
  },
  runtime: {
    running: 'Running',
    paused: 'Paused',
    stopped: 'Stopped',
    blocked: 'Not ready',
    idle: 'Not started',
    start: 'Start running',
    pause: 'Pause',
    advance: 'Advance one round',
    advanceHint: 'Advances a single round and stops after the current beat, unlike Start running which keeps going',
    pausedTitle: 'World time is paused, so characters do not act on their own',
    runningTitle: 'The world is running, and characters act on their own schedules',
    stoppedTitle: 'World running is off, so the engine does not advance this project at all',
    startTitle: 'World running is off. Click to turn it on and let the engine advance this project again',
    resumeTitle: 'Let characters resume acting on their own',
    pauseTitle: 'Stop world time, so characters stop acting immediately'
  },
  updateBanner: {
    available: 'Version {version} is available · the world evolves again',
    ready: 'Version {version} is ready, the world evolves again',
    portable: 'Version {version} is available · open the download page',
    later: 'Later'
  },
  modeSwitch: {
    failed: 'Failed to switch run mode: {error}',
    retry: 'please try again later'
  },
  window: {
    minimize: 'Minimize',
    minimizeLabel: 'Minimize window',
    maximize: 'Maximize',
    maximizeLabel: 'Maximize window',
    restore: 'Restore down',
    restoreLabel: 'Restore window',
    close: 'Close (switchable to quit in Settings > Updates)',
    closeLabel: 'Close window'
  },
  tour: {
    skip: 'Skip',
    prev: 'Back',
    next: 'Next',
    start: 'Start',
    steps: {
      sidebar: {
        title: 'Domain sidebar, grouped by function',
        desc: 'Navigation is no longer one long flat list but four groups: World, Cast, Records and Settings. Click a group name to fold it, drag the right edge to resize, and the width is remembered.'
      },
      pinned: {
        title: 'Main workspace pinned on top',
        desc: 'The world map and the dialogue are the two most used entries in Fusheng, so they stay at the top of the sidebar and are one click away from any page.'
      },
      mode: {
        title: 'Run mode: world or chat',
        desc: 'The switcher sits right of the world name. World mode advances the world on the engine clock (Fusheng); chat mode freezes the world and only talks to characters (Dialogue). A mode is not a skin: it decides whether the world runs and where this layer may write.'
      },
      topbar: {
        title: 'Topbar right: two resident controls',
        desc: 'More and the application menu. Everything rarer lives under More, so the strip is no longer a row of unreadable glyphs.'
      },
      search: {
        title: 'Command palette (Ctrl + K)',
        desc: 'Use it when you cannot remember where a page lives: type a keyword such as cast, density or theme to jump straight there or run the action.'
      },
      more: {
        title: 'More: the low frequency actions in one place',
        desc: 'Panel drawers, AI runtime, help and shortcuts, appearance and settings all sit here. Drawers open one at a time; click again to close, or pin one with the key icon in its header.'
      }
    }
  },
  contextDrawer: {
    title: 'Details',
    close: 'Close (Esc)',
    empty: 'Nothing selected'
  },
  quickNav: {
    tip: 'Tip: any panel can be pinned with the key icon in its header, and a pinned panel ignores Escape and outside clicks.',
    dialogueName: 'Dialogue',
    dialogueDesc: 'Talk with characters · world paused',
    workspaceName: 'Main workspace',
    workspaceDesc: 'World map and dialogue',
    fallbackName: 'Shortcuts'
  },
  drawer: {
    pin: 'Pin open (ignores Escape and outside clicks)',
    unpin: 'Unpin (close automatically again)',
    close: 'Close'
  },
  help: {
    title: 'Getting started',
    tutorial: 'Getting-started tutorial',
    replayTour: 'Replay the interface tour',
    appearance: 'Appearance and layout',
    tutorialTip:
      'The tutorial walks six chapters: what this is, how the world runs, the six domains, how to interact, and how to tell whether it is running. Every chapter links straight in. The interface tour is six spotlight steps that explain why the layout looks the way it does.',
    panelTip:
      'The sidebar answers "which page"; the topbar More menu holds the panel drawers and switches. The key icon in a panel header pins it open, and a pinned panel ignores Escape and outside clicks.'
  },
  shortcutGroup: {
    global: 'Global',
    chat: 'Dialogue'
  },
  shortcuts: {
    command: { title: 'Command palette', desc: 'Search pages, actions and commands', when: 'Any page' },
    help: { title: 'Shortcut reference', desc: 'Open or close this panel', when: 'Not in an input' },
    sidebar: { title: 'Collapse or expand the sidebar', desc: 'Slides in and out on narrow screens', when: 'Any page' },
    theme: { title: 'Light or dark theme', desc: 'Same as the theme switch in settings', when: 'Any page' },
    density: { title: 'Cycle information density', desc: 'Compact, cozy, comfortable', when: 'Any page' },
    escape: { title: 'Close one layer', desc: 'Palette, then context menu, then unpinned panels', when: 'Any page' },
    domain: { title: 'Jump to the Nth domain', desc: 'World, Cast, Records, Settings', when: 'Inside a project' },
    tour: { title: 'Replay the interface tour', desc: 'A walkthrough of the new layout', when: 'Any page' },
    assistant: { title: 'Project AI assistant', desc: 'Summon or dismiss the world guide', when: 'Inside a project' },
    chatSend: {
      title: 'Send message',
      desc: 'While the input is focused, Shift+Enter adds a line',
      when: 'Dialogue input'
    },
    chatRegen: { title: 'Regenerate', desc: 'For the last AI reply', when: 'Dialogue page' },
    chatContinue: { title: 'Continue writing', desc: 'Let the character keep going', when: 'Dialogue page' },
    chatJump: {
      title: 'Jump to the context divider or bottom',
      desc: 'Move around a long conversation',
      when: 'Dialogue page'
    },
    chatEdit: {
      title: 'Edit the last message',
      desc: 'When the input is empty, Ctrl+Up targets the last user message',
      when: 'Empty dialogue input'
    }
  },
  palette: {
    title: 'Command palette',
    placeholder: 'Search pages, actions and commands…',
    searching: 'Searching characters, locations, events and knowledge…',
    empty: 'No matching commands or results.',
    emptyHint: 'Try "world", "cast", "density" or "theme".',
    searchError: 'Search is unavailable; the commands above still work',
    move: 'Move',
    run: 'Run',
    close: 'Close',
    count: '{n} commands',
    results: '{n} results',
    other: 'Other',
    searchGroup: 'Search · {label}',
    untitled: '(untitled)'
  },
  density: {
    compact: { name: 'Compact', desc: 'Smallest rows and least padding' },
    cozy: { name: 'Cozy', desc: 'Default balance of density and breathing room' },
    comfortable: { name: 'Comfortable', desc: 'Generous padding, easier for long reading' }
  },
  content: {
    centered: { name: 'Centered', desc: 'Constrained and centred, easier for long text' },
    wide: { name: 'Full width', desc: 'Fill the width, better for tables and graphs' }
  },
  theme: {
    system: { name: 'System', desc: 'Follow the operating system setting' },
    light: { name: 'Light', desc: 'Always use the light theme' },
    dark: { name: 'Dark', desc: 'Always use the dark theme' }
  },
  projectLayout: {
    backToGallery: 'Back to gallery',
    saving: 'Saving world…',
    savingHint: 'Compacting the world database, syncing the mirror and writing summaries, then back to the gallery',
    closeError: 'Closing the world failed, returned to the gallery: {error}'
  },
  appMenu: {
    trigger: 'Application menu: about, settings, updates',
    groupApp: 'Application',
    groupWorkspace: 'Workspace',
    footerLocal: 'Local app · data stays on this machine',
    slogan: 'A world that lives like real people',
    localEdition: 'Local edition',
    aboutDesc: 'AI world simulation engine · All Beings · Fusheng',
    envDesktop: 'Desktop',
    envWeb: 'Web',
    navOverview: 'Projects',
    navNewProject: 'New project',
    about: { label: 'About Holzyn', hint: 'Version and copyright' },
    update: { label: 'Updates', hint: 'Check updates · data backup' },
    settings: { label: 'Preferences', hint: 'Theme · cloud train · engine' }
  },
  command: {
    group: {
      navigate: 'Navigation',
      ui: 'Interface',
      help: 'Help',
      panel: 'Panels'
    },
    gotoDomain: 'Go to the first {name} entry',
    openPalette: 'Open the command palette',
    switchToWorld: 'Switch to world mode (the world keeps running)',
    switchToChat: 'Switch to chat mode (the world freezes here)',
    expandSidebar: 'Expand sidebar',
    collapseSidebar: 'Collapse sidebar',
    toggleTheme: 'Toggle light and dark theme',
    density: 'Density: {name}',
    resetWidth: 'Reset sidebar width',
    replayTour: 'Replay the interface tour',
    openTutorial: 'Open the getting-started tutorial',
    openDrawer: 'Open the {title} panel',
    refreshAi: 'Refresh AI runtime status',
    kw: {
      palette: 'command,search',
      interface: 'world mode,chat mode,mode,switch,freeze',
      sidebar: 'sidebar,collapse',
      theme: 'theme,dark,light',
      density: 'density',
      width: 'width,reset',
      tour: 'tour,walkthrough',
      tutorial: 'tutorial,onboarding,getting started,how to',
      drawer: 'panel',
      aiRuntime: 'ai,status'
    }
  }
}
