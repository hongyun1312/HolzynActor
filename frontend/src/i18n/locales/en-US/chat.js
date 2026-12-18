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
  side: {
    conversations: 'Conversations',
    new: 'New',
    empty: 'No conversations yet',
    searchPlaceholder: 'Search conversations or locations',
    noMatch: 'No matching conversations',
    mine: 'My conversations',
    unnamed: 'Unnamed conversation',
    group: 'Group',
    archived: 'Archived',
    remote: 'Remote communication',
    deleteTitle: 'Delete conversation',
    npcGroups: 'NPC inner groups',
    activeCount: '{count} active',
    ongoing: 'Ongoing',
    characters: 'Project characters',
    noCharacters: 'No characters yet',
    npcGroupSuffix: 'NPC inner group'
  },
  create: {
    titleGroup: 'New group conversation',
    titleSingle: 'New one-on-one conversation',
    type: 'Conversation type',
    single: 'One-on-one (1 character)',
    group: 'Group (multiple characters)',
    membersGroup: 'Participants',
    member: 'Member',
    selectSingle: 'Choose a character or resident to talk to',
    selectGroup: 'Choose group members (at least 2)',
    resident: 'Resident',
    location: 'Conversation location',
    locationPlaceholder: 'Choose or type a location, such as the capital tavern or the academy library',
    locationTip: 'Leave empty to talk through remote messaging; this directly affects how NPCs answer',
    time: 'Current time',
    loading: 'Loading…',
    timePlaceholder: 'Read world time',
    refresh: 'Refresh',
    timeTip: 'Reads the world clock and saves a snapshot for the conversation, injected into NPC answers',
    title: 'Title',
    titlePlaceholder: 'Generated from the character, location and world time; edit freely',
    aiRewrite: 'AI rewrite',
    titleTip: 'Generated from character, location and world time; group chats do not support single-character AI titles, so edit manually',
    submit: 'Create and start talking',
    roles: {
      npc: 'NPC character',
      resident: 'Resident'
    },
    gameTimeShort: '{month}/{day} {hour}:{minute}',
    warnNoCharacters: 'Add a character or resident in project settings first',
    warnSelectGroup: 'Choose the group participants',
    warnSelectMember: 'Choose a member',
    warnGroupMin: 'Choose at least 2 members for a group chat',
    createdGroup: 'Group conversation created',
    created: 'Conversation created',
    failed: 'Creation failed',
    aiTitleGroupUnsupported: 'Group chats do not support single-character AI titles; edit manually',
    aiTitleNeedSpecial: 'Choose a special NPC first (residents do not support AI titles yet; edit manually)',
    aiTitleDone: 'AI title generated',
    aiTitleFailed: 'AI title generation failed; the current title was kept'
  },
  view: {
    sideTabsLabel: 'Conversations · Profile · Memory',
    tabs: {
      sessions: 'Conversations',
      card: 'Character profile',
      memory: 'Memory'
    },
    groupMembers: 'Group members',
    noCard: 'This character has no 11-dimension profile yet',
    generateCard: 'Generate character profile',
    selectSessionCard: 'Choose a conversation under Conversations to see the other side’s 11-dimension profile here',
    selectSessionMemory: 'Choose a conversation under Conversations to see the other side’s memory here',
    noCardMemory: 'This character has no profile yet (memory still works)',
    memoryHint: 'AI extracts key facts and summaries after each conversation',
    extract: 'Extract now',
    memoryEmpty: 'No memories yet; a few rounds of conversation generate them automatically',
    memoryDeleteTitle: 'Delete this memory',
    workingTitle: 'Working memory (L1 buffer)',
    workingEmpty: 'No active working items; conversation drafts, action focus and perception snapshots are consolidated into long-term memory after a session ends',
    memoryDeleteConfirmSummary: 'Delete this summary? It will no longer be injected into later conversations.',
    memoryDeleteConfirmMemory: 'Delete this memory? It will no longer be injected into later conversations.',
    deleteTitle: 'Confirm delete',
    deleted: 'Deleted',
    extractDone: 'Extraction finished, {count} new facts',
    extractFailed: 'Extraction failed',
    loadMemoriesFailed: 'Failed to load memories',
    advanceFailed: 'Could not advance the conversation',
    convDeleteConfirm: 'Delete conversation “{title}”? Its messages will be deleted too.',
    convDeleted: 'Conversation deleted',
    cardGenerated: 'Character profile generated',
    cardEmpty: 'No valid profile was returned; try again later',
    cardFailed: 'Character profile generation failed',
    characterFallback: 'Character {id}',
    memoryTypes: {
      summary: 'Summary',
      fact: 'Fact',
      episode: 'Experience',
      reflection: 'Reflection',
      plan: 'Plan',
      memory: 'Memory'
    },
    workingTypes: {
      draft: 'Draft',
      task: 'Task',
      context: 'Context',
      perception: 'Perception'
    }
  },
  header: {
    titleFallback: 'Conversation',
    locationTitle: 'Conversation location (empty means talking through remote messaging)',
    watching: 'Watching',
    reconnecting: 'Reconnecting…',
    archivedClosed: 'Archived (closed)',
    participated: 'You joined',
    npcGroupTip: 'NPCs are talking on their own · send a message to join in',
    liveTimeTitle: 'Current world time (live, updated with the clock)',
    editScene: 'Edit scene',
    sceneDialogTitle: 'Edit conversation scene',
    sceneLocationTip: 'Leave empty to talk through remote messaging; saving affects later NPC answers',
    sceneTimeTip: 'Reads world time and saves it as the conversation snapshot',
    saveScene: 'Save scene',
    sceneSaved: 'Conversation scene updated; later NPC answers will use it',
    saveFailed: 'Failed to save',
    eventDialogTitle: 'Inject world event',
    eventContent: 'Event content',
    eventPlaceholder: 'Describe what happened: time, place, event and effects on characters present',
    aiGenerate: 'Generate with AI',
    aiGenerateTip: 'AI generates an event from the world template; either or both can be used (manual text wins, AI applies only when empty)',
    eventSubmit: 'Inject and trigger replies',
    eventNeedInput: 'Enter event text or enable AI generation',
    eventInjected: 'World event injected; characters are responding…',
    eventFailed: 'Event injection failed'
  },
  group: {
    speakerPlaceholder: 'AI scheduler',
    speakerTitle: 'Speaker for this round (empty = AI schedules by speaking drive; residents are always scheduled by AI)',
    repliesLabel: 'Round limit',
    repliesTitle: 'Maximum replies per group round (maximum characters AI may answer as)',
    worldEvent: 'World event',
    repliesSaved: 'Round limit set to {count}',
    saveFailed: 'Failed to save'
  },
  composer: {
    thinkingPlaceholder: 'The character is thinking…',
    inputPlaceholder: 'Type a message; Enter sends, Shift+Enter adds a line',
    injectEvent: 'Inject world event',
    generating: 'Generating…',
    enterToSend: 'Enter to send',
    stop: 'Stop generating',
    send: 'Send',
    sendTitle: 'Send (Enter)'
  },
  autoplay: {
    pill: 'Performing {turns}/{maxTurns}',
    pillTitle: 'Auto performance: part {turns}/{maxTurns}; press Stop to end, or just send a message to take over',
    stop: 'Stop',
    start: 'Auto performance',
    idleTitle: 'Give a scenario and let the character keep acting',
    singleOnly: 'Auto performance is available only in one-on-one conversations',
    dialogTitle: 'Start auto performance',
    dialogTip: 'Give a scenario and the character acts it out turn by turn until you press Stop or send a message to take over.',
    scenarioPlaceholder: 'For example: late at night, only the two of you remain in the tavern while rain falls outside. She is silent for a long time, then finally speaks…',
    scenarioHint: 'The scenario stays in the conversation as a Scene message and is included in exports; leave empty to continue from the current scene.',
    cancel: 'Cancel',
    startButton: 'Start performance',
    started: 'Auto performance started; press Stop at any time',
    startFailed: 'Auto performance failed to start',
    stopFailed: 'Failed to stop'
  },
  messages: {
    heroTitle: 'Talk to your characters',
    heroSub: 'Choose a conversation, or start from a character below',
    newConversation: 'New conversation',
    startWith: 'Start talking with {name}',
    characterFallback: 'the character',
    scene: 'Scene',
    event: 'World event',
    interrupted: 'Generation interrupted; you can retry',
    stopped: 'Stopped',
    generating: 'Responding…',
    thinking: 'Thinking…'
  },
  types: {
    narrative: 'Narrative',
    fact: 'Fact'
  },
  errors: {
    loadFailed: 'Load failed',
    loadMessagesFailed: 'Failed to load messages',
    sendFailed: 'Failed to send',
    stopFailed: 'Failed to stop',
    sessionNotReady: 'The conversation is not ready; create or choose one first',
    generateFailed: 'Conversation generation failed; please retry',
    connectionLost: 'Connection lost; waiting for this turn to finish…',
    streamInterrupted: 'The generation stream was interrupted; please retry',
    timeout: 'Generation timed out; please retry'
  }
}
