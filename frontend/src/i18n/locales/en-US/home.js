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
 * World home, map and roleplay surfaces.
 *
 * World content such as names, places, thoughts and dialogue is data. Only chrome,
 * labels and fixed notices live here.
 */
export default {
  topbar: {
    realtimeInactive: 'Realtime decisions inactive: the world is paused',
    realtimeActive: 'Realtime decisions active ({parts}): the world keeps advancing',
    realtimeManual: 'Manual always-on',
    realtimeSandbox: 'World running',
    realtimeEvolution: 'Roleplay in progress'
  },
  vitals: {
    population: { label: 'Population', unit: 'people', hint: 'Total population of this world' },
    grainPrice: { label: 'Grain price', unit: 'wen/stone', hint: 'Market grain price; higher means tighter supply' },
    grievance: { label: 'Grievance', unit: '/100', hint: '0–100; above 60 it starts to affect order' },
    cast: { label: 'Characters', unit: 'people', hint: 'Living characters in this world with a profile' }
  },
  strip: {
    noResidents: 'No one lives here yet',
    stopped: 'World running is off',
    paused: 'Paused · use the button above to resume',
    running: 'The world is advancing'
  },
  pause: {
    stoppedHint: 'World running is off; choose “Start world run” above to recover it',
    quietHint: 'The world is quiet; advance one round to see characters move'
  },
  dock: {
    openLive: 'Open the world livestream',
    live: 'Live ›',
    cast: 'Characters',
    openCast: 'Open the character roster',
    world: 'World',
    openWorld: 'Open world evolution and macro',
    intervene: 'Intervene',
    openIntervene: 'Interject, trigger actions, inject events',
    close: 'Close',
    worldHint: 'Macro, organizations and changes'
  },
  nextMove: {
    init: {
      kicker: 'Unfinished',
      title: 'This world still needs a few things before it can run on its own',
      next: 'Next: {label}',
      required: '{next} ({count} required steps left)',
      fallback: 'Some steps are still unfinished',
      primary: 'Finish setup'
    },
    emptyCast: {
      kicker: 'Empty',
      title: 'No one has moved into town yet',
      detail: 'Characters come first; their days follow.',
      primary: 'Bring people in'
    },
    stopped: {
      kicker: 'Stopped',
      title: 'The world is stopped right now',
      detail: 'Turn on advancing so characters can live on their own; while it is off only you can move time.',
      primary: 'Turn on advancing'
    },
    paused: {
      kicker: 'Paused',
      title: 'Time is frozen at this moment',
      detail: 'Resume and the days outside will keep going.',
      primary: 'Resume'
    },
    steady: {
      kicker: 'Running',
      title: 'What would you like to do now',
      detail: 'The world moves on while you are away; pick something to look at.',
      chipLive: 'See what happened today',
      chipChat: 'Say a few words to someone',
      chipCharacter: 'Spend a day with one character'
    },
    dismiss: 'Hide for now'
  },
  daily: {
    eyebrow: 'Daily · Today',
    framePending: "Today's world frame has not been generated yet",
    weatherUnknown: 'Weather unknown',
    residents: '{count} characters on record',
    resume: 'Resume daily life',
    pause: 'Pause',
    advance: 'Advance a moment',
    storyTitle: "The latest day's story",
    storyExpand: 'Show all',
    storyCollapse: 'Collapse',
    storyUnavailable: 'The story is unavailable right now',
    storyEmpty: 'The story will be written at the day boundary.',
    storyThreads: 'View threads',
    hooksTitle: 'Unfinished threads',
    dayLabel: 'Day {day}',
    mainLine: 'Main thread · {title}',
    stakes: 'Today’s stake · {stakes}',
    stakesBoth: '{intent} (obstacle: {obstacle})',
    today: 'Today',
    feedCount: '{count} entries',
    feedEmpty: 'Nothing is stirring today. Advance the world a little, or go talk to someone.',
    sourceAi: 'Narrative director',
    sourceTemplate: 'Template fallback',
    links: {
      chat: 'Go talk',
      characters: 'See the cast',
      timeline: 'Browse the timeline',
      topology: 'See relationships'
    }
  },
  activity: {
    title: 'Character activity',
    filters: {
      all: 'All',
      special: 'Special',
      showAllTitle: 'Show all characters',
      showSpecialTitle: 'Show only special NPCs'
    },
    searchPlaceholder: 'Search characters or actions',
    specialGroup: 'Special NPCs',
    crowdGroup: 'Residents',
    urgent: 'Urgent need',
    askAbout: 'Ask the assistant about this character',
    emptyNoMatchTitle: 'No matching characters',
    emptyNoMatchHint: 'Try another keyword',
    emptyTitle: 'No character state yet',
    emptyHint: 'Create characters on the Characters page, then come back to watch this world',
    deselect: 'Clear selection',
    emotion: 'Mood: {emotion}',
    intensity: 'Intensity {value}',
    health: 'Health: {value}',
    needs: {
      hunger: 'Hunger',
      bladder: 'Bladder',
      energy: 'Energy',
      mood: 'Mood',
      health: 'Health',
      tooltip: '{label} {value}',
      noData: 'No need data'
    },
    talkPlaceholder: 'Say something to them…',
    talk: 'Interject',
    triggerAction: 'Trigger action',
    crowdNoAction: 'Residents cannot trigger actions',
    ask: 'Ask the assistant',
    worldIntervene: 'World intervention',
    eventPlaceholder: 'Inject an event into the world…',
    inject: 'Inject',
    selectHint: 'Select a character to intervene on them alone',
    move: {
      idle: 'Idle',
      walking: 'Walking',
      acting: 'Acting',
      talking: 'Talking',
      resting: 'Resting'
    },
    emotionValues: {
      calm: 'Calm',
      happy: 'Happy',
      angry: 'Angry',
      sad: 'Sad',
      fearful: 'Fearful',
      surprised: 'Surprised',
      disgusted: 'Disgusted'
    }
  },
  evolution: {
    aiBusy: 'AI reasoning ({count})',
    aiIdle: 'AI idle',
    aiMeta: 'Last {window} min: {total} calls · {failed} failed',
    aiHint: 'AI runtime: {state}; {total} calls in the last {window} minutes, {failed} failed',
    aiHintBusy: '{count} reasoning',
    aiHintIdle: 'idle',
    macroTitle: 'Macro society',
    grainPrice: 'Grain price',
    grievance: 'Grievance',
    harvest: 'Harvest',
    settled: 'Settled per world day',
    settledHint:
      'Grain price, grievance and population settle once per world day at 00:05 and do not change within the day',
    uninitialized: 'Not initialized',
    curveEmpty: 'No curve data yet; daily snapshots appear as the simulation advances',
    orgTitle: 'Organizations and emergence',
    orgSummary: '{groups} groups · {events} emergent events',
    mesoTitle: 'Meso organizations',
    emergenceTitle: 'Emergent events',
    groupImpact: 'Influence {influence} · {count} members',
    feedTitle: 'World activity',
    feedCount: '{count} entries',
    clear: 'Clear',
    feedEmpty: 'As the world advances, what characters do and who they meet appears here one line at a time',
    showFewer: 'Show only the latest',
    showAll: 'Show all {count} entries',
    groupTypes: {
      family: 'Clan',
      sect: 'Sect',
      guild: 'Guild',
      community: 'Association',
      adhoc: 'Ad hoc'
    },
    chart: {
      grainPrice: 'Grain price',
      grievance: 'Grievance',
      market: 'Market'
    },
    seasons: {
      spring: 'Spring',
      summer: 'Summer',
      autumn: 'Autumn',
      winter: 'Winter'
    }
  },
  hud: {
    you: 'You',
    notLanded: 'Not in the world yet',
    bag: '{count} items carried',
    destination: 'Where to?',
    walk: 'Walk there',
    speakPlaceholder: 'Say something here',
    speak: 'Speak',
    companionPlaceholder: 'Who should come along?',
    bringCompanion: 'Bring her along',
    companionFallback: 'Her',
    companionNotLanded: 'Not in the world',
    sendBack: 'Send her back',
    leaveWorld: 'Leave this world',
    enterWorld: 'Enter this world',
    collapse: 'Collapse',
    namePlaceholder: 'Your name (optional)',
    enter: 'Enter',
    autoLeaveHint: 'You leave automatically five minutes after closing the page; the world keeps running.',
    companionFollowed: '{name} is following you',
    companionReturned: '{name} went back and will still remember this place',
    entered: 'You are in the world',
    left: 'You have left. The world keeps going.',
    movedTo: 'You walked to {place}',
    heard: '{names} heard you',
    unheard: 'Your words fell into silence',
    timedOut: 'You did not move for a while, so you are considered away',
    retryLater: 'Please try again later',
    errors: {
      bringFailed: 'Could not bring her in: {message}',
      returnFailed: 'Could not send her back: {message}',
      enterFailed: 'Could not enter: {message}',
      leaveFailed: 'Could not leave: {message}',
      moveFailed: 'Could not go there: {message}',
      speakFailed: 'Could not speak: {message}'
    }
  },
  roleplay: {
    title: 'Roleplay',
    sessions: 'Roleplay sessions',
    start: 'Start roleplay',
    fallbackTitle: 'Roleplay',
    meta: '{mode} · {count} characters · Day {day}',
    dayFormat: 'Day {day}',
    delete: 'Delete',
    emptyTitle: 'No roleplay sessions yet',
    emptyHint: 'Choose “Start roleplay” to create one, with manual or AI casting',
    participants: 'Participants ({count})',
    joinPlaceholder: '+ Join',
    streamEmpty: 'Select a session and choose “Start playback” to watch the scene live',
    dialogTitle: 'Start roleplay',
    form: {
      mode: 'Mode',
      manual: 'Manual casting',
      ai: 'AI casting',
      characters: 'Characters',
      charactersPlaceholder: 'Choose participants',
      scene: 'Scene',
      scenePlaceholder: 'Select a scene (optional)',
      background: 'Background',
      backgroundPlaceholder: 'Describe the background of this scene (optional)',
      cancel: 'Cancel',
      start: 'Start'
    },
    buttons: {
      play: 'Start playback',
      stop: 'Stop playback',
      finish: 'Finish and archive'
    },
    unknownCharacter: 'Character',
    unknownSpeaker: '?',
    schedule: '“{name}” wants to {kind} (desire {desire}): {reason}',
    scheduleAction: 'act',
    scheduleReply: 'reply',
    messages: {
      loadFailed: 'Failed to load the roleplay',
      selectCharacter: 'Select at least one character in manual mode',
      started: 'Roleplay “{title}” has started',
      startFailed: 'Failed to start',
      finished:
        'Only one character is left in the scene, so the roleplay finished and archived itself (participants gain character-level memories)',
      playbackFailed: 'Roleplay playback failed; try again',
      stopped: 'Playback stopped; the roleplay is still running and can be played again at any time',
      joined: 'Character joined',
      joinFailed: 'Failed to join',
      left: 'Character left the scene',
      leaveFailed: 'Failed to leave',
      finishConfirm:
        'End this roleplay and archive it as an event? Participants will gain character-level memories of the event that only they know.',
      finishTitle: 'Confirm finish',
      archived: 'Archived: {title} ({count} character-level memories, participants only)',
      archiveFailed: 'Failed to archive',
      deleteConfirm:
        'Delete the roleplay session “{title}”? Its participants and turns will be deleted too; archived events remain on the timeline.',
      deleteTitle: 'Confirm delete',
      deleted: 'Roleplay session deleted',
      deleteFailed: 'Failed to delete'
    }
  },
  intervene: {
    title: 'World intervention',
    character: 'Character intervention',
    selectCharacter: 'Select a character',
    special: 'Special',
    sayPlaceholder: 'Say something to them…',
    interject: 'Interject',
    triggerAction: 'Trigger action',
    crowdNoAction: 'Residents cannot trigger actions',
    eventTitle: 'Inject a world event',
    eventPlaceholder: 'Inject an event into the world…',
    injectEvent: 'Inject event',
    clockTitle: 'Clock intervention',
    resume: 'Resume',
    pause: 'Pause',
    advance: 'Advance one round',
    hint: 'Clock changes stay in sync with the top bar; the backend world clock is authoritative.'
  },
  map: {
    mapNameFallback: 'Unnamed place',
    unknownPlace: 'Unknown place',
    unknownLocation: 'Unknown location',
    residence: 'Home',
    roadFallback: 'Road',
    buildingFallback: 'Building',
    regionFallback: 'Area',
    floors: '{count} floors',
    sizeMeters: '{width}×{height} m',
    buildings: '{count} buildings',
    roads: '{count} roads',
    profileAi: 'AI profile',
    profileBuiltin: 'Built-in profile',
    generating: 'Generating the map',
    preparing: 'Preparing…',
    emptyTitle: 'This map has not been generated yet',
    emptyDesc:
      'The new map pipeline reads the worldview, then generates terrain, building types and roads, and finally places buildings on lots. It takes about 1–5 minutes and runs in the background, so you can leave this page.',
    generate: 'Generate map',
    loading: 'Loading the map…',
    webglFailed: 'WebGL failed to initialize (the browser is unsupported or the graphics driver is failing): {message}',
    ambient: {
      tide: 'Tide · {tide}'
    },
    toolbar: {
      zoomIn: 'Zoom in',
      zoomOut: 'Zoom out',
      fitSettlement: 'Fit the settlement (same as double-clicking the map)',
      fitMap: 'Fit the whole map',
      layers: 'Show layers',
      layersTitle: 'Layers',
      layersShort: 'Layers',
      more: 'More map actions',
      regenerate: 'Regenerate with a new seed',
      edit: 'Edit layout (drag buildings)',
      exitEdit: 'Exit layout editing'
    },
    layers: {
      base: 'Terrain base',
      roads: 'Roads',
      features: 'Buildings and land use',
      characters: 'Characters'
    },
    selection: {
      belongs: 'Part of {code}',
      kinds: {
        building: 'Building',
        field: 'Field',
        forest: 'Woodland',
        plaza: 'Plaza',
        pier: 'Pier',
        bridge: 'Bridge',
        wall: 'Courtyard wall',
        fallback: 'Feature'
      },
      categories: {
        residential: 'Residential',
        shop: 'Shop',
        workshop: 'Workshop',
        public: 'Public',
        production: 'Production',
        waterworks: 'Waterworks',
        natural: 'Natural',
        landmark: 'Landmark',
        store: 'Store',
        farm: 'Farmland',
        road: 'Road',
        other: 'Other'
      }
    },
    layout: {
      title: 'Layout editing',
      changes: '{count} changes',
      rotateCcw: 'Rotate 15° counterclockwise',
      rotateCw: 'Rotate 15° clockwise',
      reset: 'Put back in place',
      hint: 'Click a building to select it, then drag to move it',
      save: 'Save',
      saveWithCount: 'Save {count} changes',
      cancel: 'Cancel',
      tip: 'Positions snap to 0.5 m and rotations to 15°; the server revalidates and applies the whole batch on save.',
      errorLine: '{code}: {reason}'
    },
    legend: {
      title: 'Legend',
      debugTitle: 'Debug · Road grades',
      selectAll: 'Select all',
      selectNone: 'Select none',
      debugNote: 'Debug only: this changes the canvas road layer without touching generated data',
      grade: 'Grade {grade}',
      activity: {
        work: 'Working',
        meal: 'Eating',
        errand: 'Errands',
        chat: 'Chatting',
        chores: 'Chores',
        sleep: 'Sleeping (indoors)'
      }
    },
    labels: {
      roads: 'Roads',
      buildings: 'Buildings',
      homes: 'Homes',
      names: 'Names',
      namesTitle: 'Show character names (special characters are always shown; this turns all off)',
      namesOn: 'Character names shown',
      namesOff: 'Character names hidden',
      zoomIn: 'Zoom in',
      zoomOut: 'Zoom out',
      resetView: 'Reset',
      resetViewTitle: 'Reset the view (same as double-clicking the map)',
      special: 'Special',
      crowd: 'Residents',
      home: 'Homes',
      scrollHint: 'Scroll to zoom · drag to pan',
      gotIt: 'Got it',
      thought: 'Thought: {text}',
      moving: 'Moving'
    },
    errors: {
      loadFailed: 'Failed to load map data',
      noChanges: 'No changes',
      saved: 'Saved {count} changes',
      rejected: 'Save rejected; see each reason below',
      saveFailed: 'Failed to save',
      generateFailed: 'Failed to send the generation request',
      bundleFailed: 'The map was generated but its render bundle failed to load',
      generationFailed: 'Map generation failed'
    }
  },
  assistant: {
    aboutCharacter: 'Tell me about {name} ({ref}) and what they are doing right now'
  },
  actions: {
    manualActionReason: 'Triggered manually from the world map'
  },
  location: {
    nearby: '{count} characters present',
    homes: '{count} homes',
    placements: '{count} placed objects',
    nearbyNpc: 'Characters present'
  },
  status: {
    mapErrorTitle: 'Failed to load the world map',
    mapErrorDesc: 'The world map is temporarily unavailable; check the network and try again.',
    reload: 'Reload',
    uninitTitle: 'The world has not been initialized',
    uninitDesc:
      'No world map or character scene has been generated yet. Once initialized, characters can live and move across this land.',
    goInit: 'Go to setup'
  },
  weather: {
    unknown: 'Weather unknown',
    regionMain: 'Main region',
    condition: {
      sunny: 'Sunny',
      rainy: 'Rain',
      snowy: 'Snow',
      overcast: 'Overcast'
    }
  },
  toast: {
    clockFailed: 'Clock action failed',
    operationFailed: 'Action failed',
    advanceFailed: 'Failed to advance',
    rateSet: 'Speed set to ×{rate}',
    rateFailed: 'Failed to set the speed',
    talkSent: 'Interjection sent',
    talkFailed: 'Failed to interject',
    actionTriggered: 'Triggered {name}’s action ({status})',
    actionFailed: 'Failed to trigger the action',
    eventInjected: 'Event #{id} was injected into the world',
    eventInjectFailed: 'Failed to inject the event',
    rtToggleFailed: 'Failed to toggle realtime decisions',
    worldRunningOn: 'World running is on',
    worldRunningOff: 'World running is off',
    worldRunningStarted: 'World running is on: the world starts advancing',
    weatherSwitched: 'Weather switched to “{condition}”',
    weatherFailed: 'Failed to switch the weather',
    sandboxLoadFailed: 'Failed to load the sandbox',
    streamGaveUp: 'The sandbox stream reached its retry limit; refresh the page to reconnect'
  },
  feed: {
    youSaidTo: 'You told {name}: {content}',
    actionTriggered: '{name} triggered an action ({status})',
    injectedEvent: 'Event injected: {content}',
    worldRunningOn: 'World running turned on (always-on)',
    worldRunningOff: 'World running turned off (the engine no longer advances)',
    worldRunningStarted: 'World running turned on: the world starts advancing',
    advancedOneRound: 'Advanced one round ({hours} game hours)',
    weatherSwitched: 'Weather switched to “{condition}”',
    realtimeStarted: 'The world has started running',
    realtimeManualOn: 'Manual always-on: the world keeps advancing',
    realtimeManualOff: 'Manual off: the world advances only while this page is open'
  }
}
