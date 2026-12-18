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
 * Interface copy for the world graph page.
 *
 * Entity names and event prose are world data; this catalog only carries labels,
 * table headers, filters and status messages.
 */
export default {
  header: {
    title: 'World graph',
    desc: 'Browse the world by time, place and character',
    refresh: 'Refresh',
    errorHint: 'This facet could not load right now; other facets are unaffected. Use Refresh in the top right to retry.',
    tabs: {
      overview: 'Overview',
      locations: 'Locations',
      characters: 'Characters',
      events: 'Events',
      relations: 'Relations',
      factions: 'Factions',
      macro: 'Macro'
    }
  },
  labels: {
    overview: 'Overview',
    locations: 'Locations',
    locationsDetail: 'Location details',
    characters: 'Characters',
    charactersDetail: 'Character details',
    events: 'Events',
    relations: 'Relations',
    factions: 'Factions',
    factionsDetail: 'Faction details',
    macro: 'Macro',
    child: 'Related object'
  },
  common: {
    none: 'None',
    unknown: 'Unknown',
    untitled: '(untitled)',
    player: 'Player',
    protagonist: 'Protagonist',
    character: 'Character',
    faction: 'Faction',
    location: 'Location',
    event: 'Event',
    relation: 'Relation',
    affinity: 'Affinity',
    trust: 'Trust',
    status: 'Status',
    type: 'Type',
    description: 'Description',
    importance: 'Importance',
    role: 'Role',
    member: 'Member',
    memberCount: '{count} members',
    specialNpc: 'Special NPC',
    commonNpc: 'Common NPC',
    specialType: 'Special',
    commonType: 'Common',
    all: 'All',
    openInCharacterTab: 'Open in the Characters tab',
    openInFactionTab: 'Open in the Factions tab'
  },
  child: {
    title: 'Related object',
    emptyHint: 'Open a related object from the left details to show it here without changing the left selection.',
    relationSummary: 'Affinity {favor} · Trust {trust}',
    noRelations: 'No relation records',
    factionRef: 'Faction #{id}',
    noFactions: 'No factions',
    noEvents: 'No events',
    position: 'Location',
    importance: 'Importance',
    relationCount: 'Relations',
    organizations: 'Factions',
    memberCount: 'Members',
    orgRelations: 'Faction relations',
    sections: {
      relations: 'Relations',
      factions: 'Factions',
      events: 'Events'
    }
  },
  filters: {
    locationPlaceholder: 'Filter by location',
    relationCharacterPlaceholder: 'Filter by character',
    eventKindPlaceholder: 'Event type (all)',
    eventCharacterPlaceholder: 'Character (all)'
  },
  filterKinds: {
    relation: 'Relationship change',
    roleplay: 'Roleplay',
    action: 'Character action',
    event: 'World event',
    world: 'World evolution',
    crowd: 'Crowd event',
    evolution: 'Evolution milestone'
  },
  kinds: {
    action: 'Character action',
    dialog: 'Dialogue',
    fact: 'Pact',
    relation: 'Relationship change',
    npcRoleplay: 'NPC conversation',
    event: 'World event',
    world: 'World evolution',
    birth: 'Birth',
    death: 'Death',
    evolutionArchive: 'Evolution archive',
    crowd: 'Crowd activity',
    memory: 'Memory',
    system: 'System',
    stimulus: 'Stimulus',
    scene: 'Scene',
    moveEncounter: 'Encounter',
    worldFrame: 'World frame',
    manual: 'Manual event',
    fallback: 'Event'
  },
  overview: {
    engineLocation: 'Engine location',
    clockPaused: 'Clock paused',
    clockRunning: 'Clock running',
    worldRunning: 'World running',
    worldIdle: 'World idle',
    macroTitle: 'Macro supplies',
    topFaction: 'Leading faction',
    topIssue: 'Current issue',
    season: 'Season',
    recentEvents: 'Recent events',
    recentEventsTitle: 'Recent events ({count})',
    noEventsTitle: 'No events yet',
    noEventsHint: 'Story events collect here as the world advances',
    recentChronicles: 'Recent chronicles',
    recentChroniclesTitle: 'Recent chronicles ({count})',
    noChroniclesTitle: 'No chronicle entries yet',
    noChroniclesHint: 'Chronicles archive automatically after a few game days',
    seasons: {
      spring: 'Spring',
      summer: 'Summer',
      autumn: 'Autumn',
      fall: 'Autumn',
      winter: 'Winter',
      monsoon: 'Monsoon',
      dry: 'Dry season'
    },
    cadence: {
      daily: 'Daily archive',
      instant: 'Instant',
      hourly: 'Hourly',
      weekly: 'Weekly',
      manual: 'Manual',
      ai: 'AI',
      evolution: 'Evolution',
      system: 'System'
    }
  },
  character: {
    listEmpty: 'No matching characters',
    detailEmpty: 'Select a character on the left to view the profile, location, relations, factions and events.',
    title: 'Profile',
    titleLabel: 'Title',
    occupation: 'Occupation',
    affiliation: 'Affiliation',
    location: 'Location',
    relationsCount: 'Relations ({count})',
    columnOther: 'Character',
    columnRelation: 'Relation',
    columnAffinity: 'Affinity',
    columnTrust: 'Trust',
    columnStatus: 'Status',
    columnDescription: 'Description',
    factionsCount: 'Factions ({count})',
    openFactionHint: 'Open: show this faction in the right pane without changing the current character',
    memberSuffix: ' · {count} members',
    eventsCount: 'Events ({count})'
  },
  location: {
    listEmpty: 'No locations yet',
    detailEmpty: 'Select a location on the left to view present characters, recent events and related entities.',
    importance: 'Importance {value}',
    charactersTitle: 'Present characters ({count})',
    openCharacterHint: 'Open: show this character in the right pane without changing the current location',
    eventsTitle: 'Recent events ({count})',
    entitiesTitle: 'Related entity state ({count})',
    columnEntity: 'Entity',
    columnType: 'Type',
    columnState: 'Current state',
    columnChange: 'Recent change'
  },
  faction: {
    listEmpty: 'No factions yet',
    detailEmpty: 'Select a faction on the left to view its members and inter-faction relations.',
    influence: 'Influence {value}',
    membersTitle: 'Members ({count})',
    memberColumn: 'Member',
    openCharacterHint: 'Open: show this character in the right pane without changing the current faction',
    columnRef: 'Reference',
    columnRole: 'Role',
    columnInfluence: 'Influence',
    columnStatus: 'Status',
    relationsTitle: 'Inter-faction relation score'
  },
  relation: {
    placeholder: 'Filter by character',
    limit: 'First {count}',
    countSummary: '{total} relation edges (from → to, showing {shown})',
    columnFrom: 'From',
    columnTo: 'To',
    columnRelation: 'Relation',
    columnAffinity: 'Affinity',
    columnTrust: 'Trust',
    columnStatus: 'Status',
    columnDescription: 'Description',
    empty: 'No relation data'
  },
  event: {
    kindPlaceholder: 'Event type (all)',
    characterPlaceholder: 'Character (all)',
    limit: 'Latest {count}',
    count: '{count} events',
    empty: 'No matching events',
    untitled: '(untitled)',
    causality: 'Causal chain'
  },
  macro: {
    title: 'Supplies and public mood',
    population: 'Population',
    grainPrice: 'Grain price',
    grainStock: 'Grain stock',
    grainProduction: 'Grain output',
    marketActivity: 'Market activity',
    bankDeposit: 'Bank deposits',
    currencySupply: 'Money supply',
    grievance: 'Grievance',
    season: 'Season',
    harvestFactor: 'Harvest factor',
    topFaction: 'Leading faction:',
    topIssue: 'Current issue:',
    footnote: 'Note: the macro node is a world-level snapshot projected by the engine at the current game time. Definitions follow the world settings and the evolution console; the graph only displays them read-only.'
  },
  time: {
    dayHour: 'Day {day} {hour}:00',
    dayOnly: 'Day {day}',
    dayAndHour: 'Day {day} · hour {hour}'
  },
  menu: {
    title: '{kind} · {name}',
    openDetail: 'Open details',
    copyName: 'Copy name',
    copyId: 'Copy reference ({id})',
    nameWhat: 'name',
    idWhat: 'reference',
    copied: 'Copied {what}',
    nothingToCopy: 'No {what} to copy',
    clipboardDenied: 'Clipboard access is not allowed here; copy it manually'
  },
  guard: {
    failed: 'Failed to load {label}: {message}',
    childFailed: 'Failed to load the side pane: {message}'
  },
  counts: {
    locations: 'Locations',
    characters: 'Characters',
    events: 'Events',
    relations: 'Relations',
    factions: 'Factions'
  },
  macroCells: {
    population: 'Population',
    grainPrice: 'Grain price',
    grainStock: 'Grain stock',
    marketActivity: 'Market activity',
    grievance: 'Grievance',
    harvestFactor: 'Harvest factor'
  }
}
