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
    action: '行动',
    encounter: '相遇',
    dialog: '交谈',
    fact: '约定',
    world: '世界',
    thought: '想法',
    talk: '对话',
    walking: '移动',
    arrived: '到达',
    join: '登场',
    leave: '退场',
    clock: '时钟',
    weather: '天气',
    moved: '移动',
    state: '状态',
    injected: '注入',
    interject: '插话',
    realtime: '实时决策',
    event: '事件',
    worldRun: '世界运行',
    advance: '推进'
  },
  feed: {
    someone: '有人',
    unknownCharacter: '未知角色',
    somewhere: '某处',
    spokenLine: '{name}：{text}',
    namesAndMore: '{names}等{totalLabel}人',
    talkAt: '{who} 在{place}聊了几句',
    talkNoPlace: '{who} 聊了几句',
    talkAnonymousAt: '有人在{place}聊了几句',
    groupTalkAt: '在{place}聊了几句',
    groupTalk: '众人聊了几句',
    genericActionAt: '{who} 在{place}{action}',
    encounter: '{who} 路上遇见 {target}',
    encounterWithGreeting: '{who} 路上遇见 {target}，{greeting}',
    greetedOnTheWay: '{who} 在路上和人打了招呼',
    startedMoving: '{name} 开始移动',
    walkingTo: '{name} 正走向 {target}',
    arrivedAt: '{name} 到达（{place}）',
    arrived: '{name} 到达',
    enteredScene: '{name} 进入场景',
    leftScene: '{name} 离开场景',
    worldPaused: '世界已暂停',
    worldContinued: '世界继续运行',
    weatherChanged: '天气变化：{condition}',
    eventWithContent: '{title} — {content}',
    reason: '起因：{reason}',
    clauseSeparator: '；'
  },
  action: {
    lookForSomeone: '找人说说话',
    keepBusy: '做手头的事',
    stopToRest: '停下歇一歇',
    walkNearby: '在附近走走',
    lookAround: '四处看看',
    findSomethingToDo: '找点事做'
  }
}
