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
 * Vocabulary of the in-world pages (clock bar, timeline, world live, dialogue hero).
 *
 * Grouped per page so one surface can be translated and reviewed on its own. Units follow the
 * world rather than the interface: a society counted in 口 or grain priced in 文/石 has to be
 * spelled out for a reader who has neither. Page titles and descriptions are not here; they come
 * from nav.item.* , the single source of the navigation names.
 */
export default {
  clock: {
    title: 'World clock',
    liveOn: 'Live',
    reconnecting: 'Reconnecting',
    worldRunningLabel: 'World running',
    runningOnHint: 'World running: it keeps advancing at its own rate even with no page open.',
    runningOffHint: 'World stopped: the engine does not advance this world at all until you start it.',
    stateStopped: 'Stopped',
    statePaused: 'Paused',
    stateRunning: 'Running',
    stateHintStopped:
      'World stopped: the engine does not advance this world at all. Start it to let the world run on its own.',
    stateHintPaused: 'World time is paused: characters do not act on their own. Resume to continue.',
    stateHintRunning: 'The world is advancing: characters act on their own schedules.',
    realtimeOn: 'realtime decisions on',
    realtimeOff: 'realtime decisions off',
    stateHintJoin: '{base}; {realtime}.',
    startRun: '▶ Start the world',
    startRunHint: 'The world is stopped. Start it and the engine resumes advancing this world, unpausing it too.',
    resume: '▶ Resume',
    resumeHint: 'Resume: world time continues from where it froze while the world keeps running on its own.',
    pause: '⏸ Pause',
    pauseHint: 'Pause the world: time freezes and characters stop acting. You can resume at any time.',
    advance: 'Advance',
    advanceHint: 'Advance a single game hour (one step), unlike the continuous run behind Resume.',
    intervene: 'Intervene',
    interveneHint: 'Speak up / trigger an action / inject an event / adjust the clock',
    moreHint: 'More: weather · roleplay · keep realtime decisions on manually',
    roleplay: 'Roleplay',
    realtimeManual: 'Realtime decisions, always on',
    weatherWith: 'Weather (now {condition})',
    weather: 'Weather',
    current: ' (current)',
    rateHint: 'World time rate: game hours advanced per real hour',
    weatherNotLoaded: 'Weather not loaded yet',
    weatherPending: 'The world has not finished its first game day; weather appears with the first world frame.',
    weatherNow: 'Weather now: {detail} (region: {region}) · click to change',
    mainRegion: 'main region'
  },
  timeline: {
    aiDetect: 'Detect via AI',
    addEvent: 'New event',
    addEventTitle: 'New event (manual)',
    filterEvent: 'World events',
    filterAction: 'Character actions',
    filterMemory: 'Memory milestones',
    now: 'Now',
    emptyTitle: 'No timeline entries yet',
    emptyDesc: 'World events and character actions, in time order',
    emptyPoint1: 'Added automatically as the world advances',
    emptyPoint2: 'You can add events by hand',
    emptyPoint3: 'Or let the AI pick them out of memory',
    precisionYear: 'Year',
    precisionMonth: 'Month',
    precisionDay: 'Day',
    groupTime: 'By time',
    groupThread: 'By storyline',
    dateTime: '{month}/{day} {hour}:{minute}',
    dayPeriod: 'Day {day} · {period}',
    group: {
      year: 'Year {year}',
      month: '{year}-{month}',
      day: '{month}/{day}'
    },
    threadCount: '{status} · {count} entries',
    threadStatus: {
      open: 'Open',
      escalating: 'Escalating',
      turning: 'Turning',
      closed: 'Resolved',
      stalled: 'Stalled',
      archived: 'Archived',
      fallback: 'Thread'
    },
    looseLabel: 'Loose events',
    looseHint: 'Not part of a thread · {count} entries',
    shown: 'Showing {shown} of {total}',
    loadMore: 'Load more',
    loadingMore: 'Loading…',
    earliest: 'This is the earliest entry',
    detailTitle: 'Event detail',
    fieldType: 'Type',
    fieldWorldTime: 'World time',
    fieldRealTime: 'Real time',
    fieldCharacter: 'Character',
    fieldSource: 'Triggered by',
    worldFallback: 'the world',
    fieldTitle: 'Title',
    fieldContent: 'What happened',
    titlePlaceholder: 'e.g. imperial troops reach the border',
    contentPlaceholder: 'What happened, when and where, and who it affected; it is stored on the project timeline',
    cancel: 'Cancel',
    confirmAdd: 'Add',
    label: {
      worldEvent: 'World event',
      manualEvent: 'Manual entry',
      evolution: 'Evolution archive',
      system: 'System',
      characterAction: 'Character action',
      crowdActivity: 'Crowd activity',
      memoryMilestone: 'Memory milestone',
      npcConversation: 'NPC conversation',
      worldFrame: 'World frame',
      dialog: 'Dialogue',
      agreement: 'Agreement',
      encounter: 'Encounter',
      worldAffair: 'World affair',
      storyBeat: 'Story beat',
      climax: 'Climax paid off',
      worldActivity: 'World activity',
      manual: 'Manual',
      ai: 'AI detected',
      simulation: 'Simulation',
      npcShort: 'NPC',
      director: 'Narrative director'
    },
    message: {
      loadFailed: 'Failed to load the timeline',
      contentRequired: 'Enter what happened',
      defaultTitle: 'Project event',
      added: 'Event added to the timeline',
      addFailed: 'Failed to add the event',
      aiGenerated: 'AI generated an event: {title}',
      aiEventFallback: 'World event',
      aiFailed: 'AI detection failed'
    }
  },
  live: {
    connected: 'Live',
    disconnected: 'Live stream offline (retrying)',
    statusConnecting: 'Connecting',
    statusStopped: 'Stopped',
    rate: 'World clock rate ×{rate}',
    chainHint: 'Click an event to see what caused it',
    feedTitle: 'Right now',
    feedCount: '{count} entries',
    clear: 'Clear',
    feedEmptyTitle: 'Nothing has happened yet',
    feedEmptyDesc: 'Every action and line in this world',
    feedEmptyAction: 'Advance the world on the map',
    clearAction: 'Clear',
    actorsTitle: 'What characters are doing',
    actorsEmptyTitle: 'No characters in the scene',
    actorsEmptyDesc: 'This fills in once the world starts advancing',
    allActors: 'All characters →',
    special: 'special',
    noAction: 'No action recorded yet',
    macroTitle: 'World at a glance',
    worldGraph: 'World graph →',
    population: 'Population',
    populationUnit: 'people',
    populationHint: 'Total population pool',
    grainPrice: 'Grain price',
    grainPriceUnit: 'coins/stone',
    marketActivity: 'Market activity {value}',
    marketActivityUnknown: 'Market activity —',
    grievance: 'Grievance',
    topIssue: 'Main issue: {issue}',
    noIssue: 'No notable issue',
    seasonHarvest: 'Season · harvest',
    seasonMissing: 'Appears after one full game day',
    topFaction: 'Leading faction: {faction}',
    seasonSpring: 'Spring',
    seasonSummer: 'Summer',
    seasonAutumn: 'Autumn',
    seasonWinter: 'Winter',
    causeKicker: 'Because of this…',
    causeTitleFallback: 'Something happened in the world',
    causeOf: 'Because of “{title}”',
    causeAction: 'See the causal chain →',
    causeEarlier: 'What happened before',
    collapse: 'Collapse',
    now: 'Now {time}',
    clockTooltipPending: 'Reading world time from the live stream…',
    clockTooltip:
      '{time} (world clock rate ×{rate}; time is projected from the anchor and the rate, refreshed every second)',
    duplicateHint:
      '{count} characters share this name and state (shown as one here: {refs}); the full roster is on the crowd page',
    clickForChain: 'Click to see what caused this',
    message: {
      connecting: 'The live stream is still connecting; try again shortly',
      runStarted: 'The world is now running: time will advance',
      resumed: 'The world resumed',
      paused: 'The world is paused (time is frozen)',
      clockFailed: 'Time control failed: {message}',
      advanceFailed: 'Failed to advance: {message}',
      streamGaveUp:
        'The live connection reached its retry limit: this page has stopped refreshing. Reload to reconnect.'
    }
  },
  dialogue: {
    heroTitle: 'Talk with a character',
    heroDesc: 'The world holds still here: nothing advances while you talk, and the map is one click away.',
    newChat: 'New conversation',
    orPick: 'Or start with a character'
  }
}
