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
 * Interface framing for the narrative feed.
 *
 * Badges and sentence templates follow the interface language. Names, places
 * and event prose stay in the world language because they are world data.
 */
export default {
  badge: {
    action: 'Action',
    encounter: 'Encounter',
    dialog: 'Conversation',
    fact: 'Pact',
    world: 'World',
    thought: 'Thought',
    talk: 'Dialogue',
    walking: 'Moving',
    arrived: 'Arrived',
    join: 'Enters',
    leave: 'Exits',
    clock: 'Clock',
    weather: 'Weather',
    moved: 'Moving',
    state: 'State',
    injected: 'Injected',
    interject: 'Interjection',
    realtime: 'Realtime decisions',
    event: 'Event',
    worldRun: 'World running',
    advance: 'Advance'
  },
  feed: {
    someone: 'Someone',
    unknownCharacter: 'Unknown character',
    somewhere: 'somewhere',
    spokenLine: '{name}: {text}',
    namesAndMore: '{names} and {others} more',
    talkAt: '{who} chatted at {place}',
    talkNoPlace: '{who} chatted for a while',
    talkAnonymousAt: 'Someone chatted at {place}',
    groupTalkAt: 'The group chatted at {place}',
    groupTalk: 'The group chatted for a while',
    genericActionAt: 'At {place}, {who} {action}',
    encounter: '{who} met {target} on the way',
    encounterWithGreeting: '{who} met {target} on the way: {greeting}',
    greetedOnTheWay: '{who} greeted someone on the way',
    startedMoving: '{name} started moving',
    walkingTo: '{name} is heading to {target}',
    arrivedAt: '{name} arrived at {place}',
    arrived: '{name} arrived',
    enteredScene: '{name} entered the scene',
    leftScene: '{name} left the scene',
    worldPaused: 'The world paused',
    worldContinued: 'The world is running again',
    weatherChanged: 'Weather changed: {condition}',
    eventWithContent: '{title} — {content}',
    reason: 'Reason: {reason}',
    clauseSeparator: '; '
  },
  action: {
    lookForSomeone: 'looked for someone to talk to',
    keepBusy: 'kept busy with the task at hand',
    stopToRest: 'stopped to rest',
    walkNearby: 'took a short walk nearby',
    lookAround: 'looked around',
    findSomethingToDo: 'found something to do'
  }
}
