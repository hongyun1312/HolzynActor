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
 * Frozen world dialogue interface.
 *
 * Character lines, memories and world facts stay in the world language. Labels, editing
 * surfaces and notifications follow the interface language.
 */
export default {
  create: {
    title: 'New conversation',
    type: 'Conversation type',
    single: 'One on one',
    group: 'Group',
    character: 'Character',
    characterPlaceholder: 'Choose a character (the world freezes at the current moment)',
    location: 'Scene location',
    locationPlaceholder: 'Choose a group location (characters there join automatically)',
    locationAuto: 'Automatic (location with the most characters)',
    titleLabel: 'Title',
    titlePlaceholder: 'Leave empty to generate one',
    warning:
      'Creating a conversation enters chat mode: the world freezes and snapshots the current moment, and no time advances while you chat. “Resume world” switches back to world mode (time frozen meanwhile is not replayed).',
    groupHint:
      'Group members default to the characters present at the frozen location; you can switch scenes or invite others.',
    createAndStart: 'Create and start'
  },
  rename: {
    title: 'Rename conversation'
  },
  common: {
    character: 'Character',
    group: 'Group',
    groupInitial: 'G',
    greeting: 'Opening line',
    untitled: 'Untitled conversation',
    untitledChat: 'Untitled conversation',
    messageCount: '{count} messages'
  },
  session: {
    title: 'Conversations',
    searchPlaceholder: 'Search title, character or location',
    emptyTitle: 'No conversations yet',
    noMatchTitle: 'No matching conversations',
    branchCount: '{count} branches',
    newGroup: 'New group chat',
    newBranchFor: 'Start a new branch with {name}',
    close: 'Close conversation'
  },
  header: {
    sessions: 'Conversation list',
    groupSummary: 'Group · {location}',
    withCharacter: 'with {name}',
    frozenTitle: 'Frozen game second: {second}',
    frozenAt: 'World frozen at {time}',
    groupGreeting: 'Generate group opening',
    consolidateTitle:
      'Consolidate: write this conversation into relations and character memories (a confirmation card appears first)',
    consolidate: 'Consolidate',
    detailsTitle: 'Conversation details (character profile / relationship / worldbook)',
    details: 'Details'
  },
  message: {
    alternate: 'Alternate {number}',
    swipeTooltip: 'Show another (cycle alternate replies)',
    swipe: 'Show another',
    rewriteTooltip: 'Rewrite this reply (later messages are discarded and regenerated)',
    rewrite: 'Rewrite',
    groupRewriteTooltip:
      'Group chats cannot rewrite yet: one round holds replies from several characters, so rewriting restarts the whole round (available in one-on-one chats)',
    groupRewrite: 'Group chats cannot rewrite yet',
    editTooltip: 'Edit this message (later messages are discarded)',
    edit: 'Edit',
    copyTooltip: 'Copy content',
    copy: 'Copy',
    deleteTooltip: 'Delete this message (and every later message)',
    delete: 'Delete',
    copied: 'Copied',
    copyFailed: 'Copy failed'
  },
  context: {
    guide: {
      title: 'No conversation selected',
      lead: 'Once selected, this panel shows the character’s ',
      profile: 'profile',
      afterProfile: ', ',
      relation: 'your relationship with them',
      afterRelation: ', and the ',
      worldbook: 'worldbook',
      conjunction: ' and ',
      authorNote: 'author’s note',
      tail: ' that are injected into the conversation.'
    },
    frozen: {
      title: 'Frozen moment',
      state: 'World paused',
      noSnapshot: '(no frozen snapshot; live read)',
      live: '(live read)',
      hint: 'The world does not advance while you are in chat mode. “Resume world” switches back to world mode; time frozen meanwhile is not replayed.',
      resumeTitle: 'Switch back to world mode and unfreeze; the frozen snapshot of this conversation stays the same',
      resume: 'Resume world (switch to world mode)'
    },
    relation: {
      title: 'Your relationship',
      affinity: 'Affinity',
      trust: 'Trust',
      noGroupRelation: 'A group conversation has no single-character relationship; switch to a one-on-one conversation to view or edit it.',
      hint: 'The relationship setting is injected as your shared past, roles and attitude, shaping how the character addresses you and where they hold back.',
      note: 'Note: {note}',
      recent: 'Recent: {summary}',
      empty: 'No relationship setting yet (defaults to “{stage} / 0 / 0”). Use “Edit” above to configure your relationship with {name}.',
      profileLink: 'Edit the full profile in settings →'
    },
    card: {
      title: 'Character card',
      groupNotice: 'A group conversation has no single-character profile; switch to a one-on-one conversation to view that character’s 11 dimensions.',
      missing: 'This character does not have a character card yet (11 dimensions). You can create one on the Characters page.',
      hint: 'The character’s 11 dimensions are injected as the source of personality and speech style during conversations.',
      missingText: 'The card text is missing; open the full card to view the raw content.',
      viewFull: 'View full card (11 dimensions)',
      dialogTitle: 'Character card · {name}',
      loadFailed: 'The character card was not generated or failed to load'
    },
    identity: {
      name: 'Name',
      gender: 'Gender',
      birth: 'Birth',
      class: 'Class',
      livelihood: 'Livelihood',
      reputation: 'Reputation'
    },
    worldbook: {
      title: 'Worldbook',
      count: '{count} entries',
      hint: 'When a keyword matches the recent messages, the matching snippet is injected into the character’s background knowledge (so the character “remembers” it).',
      empty: 'No entries yet. For example, keyword “spirit vein” plus snippet “the spirit vein is the source of the village’s qi; cultivating near it works twice as well” lets the character know this when the topic comes up.',
      emptyContent: '(empty snippet)',
      more: 'More actions',
      editTitle: 'Edit worldbook entry',
      addTitle: 'Add worldbook entry',
      keyword: 'Trigger keyword (injected when a recent message matches)',
      keywordPlaceholder: 'For example: spirit vein / Yunlai teahouse / sect leader',
      content: 'Knowledge snippet (injected content, marked with the source)',
      contentPlaceholder: 'For example: the spirit vein is the source of the village’s qi; cultivating near it works twice as well',
      enabled: 'Enabled',
      priority: 'Priority (lower values are injected first when several match in one round)'
    },
    note: {
      title: 'Author’s note',
      set: 'Set',
      unset: 'Not set',
      hint: 'A standing instruction injected by the position and frequency you choose, used to steer the mood or plot.',
      empty: 'Not set. For example: “Keep this conversation light and casual, with a chatty tone.”',
      meta: 'Position: {position} · Frequency: every {count} messages',
      summary: 'Over-window summary (watermark {watermark} / window {window}): {summary}',
      editTitle: 'Author’s note · Edit',
      content: 'Standing instruction (leave empty to clear; it will not be injected)',
      contentPlaceholder: 'For example: keep this conversation light and casual, with a chatty tone',
      depth: 'Position (depth)',
      frequency: 'Frequency (inject every N messages)',
      tip: 'Position and frequency follow SillyTavern Author’s Note: depth controls where it is injected in the context, and frequency controls how often it is injected.'
    },
    depth: {
      systemStart: 'Start of system',
      systemEnd: 'End of system',
      dynamicStart: 'Start of dynamic block',
      option0: '0 · Start of system',
      option1: '1 · End of system (default)',
      option2: '2 · Start of dynamic block'
    },
    usage: {
      title: 'Context usage',
      hint: 'Estimated size of the context sent to the model this round (including summary, worldbook and author’s note).',
      line: '{count} messages · ≈{tokens} tokens',
      messagesLabel: 'Message count',
      messagesValue: '{count}',
      charsLabel: 'Body characters',
      charsValue: '{count} characters',
      tokensLabel: 'Estimated tokens',
      tokensValue: '≈ {count}',
      summaryLabel: 'Of which summary',
      summaryValue: '{count} characters',
      worldbookLabel: 'Of which worldbook',
      worldbookValue: '{count} characters',
      authorNoteLabel: 'Of which author’s note',
      authorNoteValue: '{count} characters',
      note: 'Estimate basis: CJK ≈ 0.55 tokens/character + ASCII ≈ 0.28 + word overhead; actual usage is in the usage log (dialogue_chat).'
    },
    relationEdit: {
      title: 'Relationship with “{name}” · Edit',
      pastLabel: 'Past (what has happened between you)',
      pastPlaceholder: 'For example: met as children in the village',
      identityLabel: 'Roles (how you are related)',
      identityPlaceholder: 'For example: childhood friends / travelling companions',
      attitudeLabel: 'Attitude toward you (baseline)',
      attitudePlaceholder: 'For example: close but restrained, willing to make an exception for you',
      stage: 'Relationship stage',
      noteLabel: 'Note',
      notePlaceholder: 'Optional',
      tip: 'This setting is injected into the relationship section of the conversation context. Affinity, trust and stage are baselines that you set until consolidation (M6).'
    },
    stages: {
      stranger: 'Stranger',
      acquaintance: 'Acquaintance',
      familiar: 'Familiar',
      close: 'Close',
      intimate: 'Intimate',
      confidant: 'Confidant'
    },
    setting: {
      past: 'Past: {value}',
      identity: 'Relationship: {value}',
      attitude: 'Attitude: {value}',
      separator: '; '
    },
    saveFailed: 'Failed to save. Try again shortly.',
    deleteWorldbook: {
      title: 'Delete worldbook entry',
      message: 'Delete the worldbook entry “{keyword}”?'
    },
    toast: {
      relationSaved: 'Relationship saved; it will be injected into later conversations',
      worldbookUpdated: 'Worldbook entry updated',
      worldbookAdded: 'Worldbook entry added',
      worldbookToggleFailed: 'Failed to switch the entry',
      worldbookDeleted: 'Deleted',
      worldbookDeleteFailed: 'Failed to delete',
      noteSaved: 'Author’s note saved; it will be injected by position and frequency'
    }
  },
  composer: {
    opening: 'Generating opening line…',
    typing: 'Character is typing…',
    countHint: '{count} characters · Enter to send · Shift+Enter for a new line',
    sendHint: 'Enter to send · Shift+Enter for a new line',
    stopTitle: 'Stop generating (the partial reply is not kept)',
    stop: 'Stop',
    sendTitle: 'Send (Enter)',
    placeholderOpening: 'Generating opening line…',
    placeholderTyping: 'Character is thinking…',
    placeholderIdle: 'Type a message…'
  },
  consolidate: {
    title: 'Confirm consolidation',
    loading: 'Analyzing the conversation for relation changes and memory points…',
    introLead: 'This conversation will be ',
    introBold: 'consolidated',
    introTail:
      ' into: relation changes toward you (affinity, trust, stage, state summary) plus the activities with you that the character remembers (NPC memory). Nothing is written on the player side, and no world events or chronicles are written (no out-of-character writes). The world stays frozen; consolidation only affects later conversations.',
    empty: 'AI found no changes worth consolidating in this conversation. Keep chatting and try again.',
    affinity: 'Affinity',
    trust: 'Trust',
    stage: 'Relation stage: ',
    unchanged: 'Keep current',
    stageFrom: ' (was “{stage}”)',
    summary: 'State summary',
    note: 'Note',
    memory: 'NPC memory',
    confirm: 'Confirm consolidation'
  },
  stream: {
    groupEmpty: 'Start the group conversation. Characters present will speak up; some may just listen.',
    singleEmpty: 'Start talking with {name}. The world is paused at this moment.',
    generateGroupGreeting: 'Generate group opening',
    generateGreeting: 'Generate opening line',
    groupTyping: 'Characters are replying…',
    characterThinking: 'Character is thinking…',
    elapsedMinutesSeconds: '{minutes} min {seconds} sec',
    elapsedSeconds: '{seconds} sec',
    noResponse: 'No character replied this round; try again',
    generateFailed: 'Generation failed; try again'
  },
  resume: {
    title: 'Resume world',
    message:
      'Resuming the world switches back to world mode and continues world time from the freeze (the frozen snapshot of this conversation stays the same).',
    confirm: 'Resume and switch to world'
  },
  close: {
    title: 'Close conversation',
    message:
      'Close “{title}”? The history stays available; the world stays paused and you can resume it here or on the map.'
  },
  deleteMessage: {
    title: 'Delete message',
    assistantPrompt: 'Delete this reply (and every message after it)?',
    userPrompt: 'Delete this message (and every message after it)?'
  },
  group: {
    locationIdTitle: 'Scene location id: {id}',
    noLocation: 'No location selected',
    changeScene: 'Change scene',
    emptyMembers: 'No members yet; change the scene or invite someone',
    manualSourceTitle: 'Invited (kept when the scene changes)',
    presentSourceTitle: 'Present at this location (recomputed when the scene changes)',
    manualSourceShort: 'Invited',
    presentSourceShort: 'Here',
    removeMember: 'Remove member',
    invite: 'Invite',
    changeSceneTitle: 'Change scene (recompute present members)',
    changeSceneHint:
      'After a scene change, characters present at the new location join again; invited members stay.',
    changeScenePlaceholder: 'Choose a new location (leave empty for the one with the most characters)',
    confirmSceneChange: 'Confirm scene change',
    inviteTitle: 'Invite to group',
    invitePlaceholder: 'Choose a character to invite',
    characterGroup: 'Characters',
    residentGroup: 'Residents',
    inviteAction: 'Invite',
    toast: {
      sceneChanged: 'Scene changed; present members updated',
      sceneFailed: 'Failed to change scene',
      invited: 'Invited to the group',
      inviteFailed: 'Failed to invite',
      removeFailed: 'Failed to remove'
    }
  },
  toast: {
    sessionsLoadFailed: 'Failed to load conversations',
    createdGroup: 'Group conversation created: chat mode is active and the world is frozen at the current moment',
    createdSingle: 'Conversation created: chat mode is active and the world is frozen at the current moment',
    createFailed: 'Failed to create the conversation',
    renameFailed: 'Failed to rename the conversation',
    closeFailed: 'Failed to close the conversation',
    editFailed: 'Failed to edit the message',
    deleteFailed: 'Failed to delete the message',
    swipeFailed: 'Failed to switch the reply',
    consolidateAnalyzed: 'Could not analyze the conversation for consolidation. Try again shortly.',
    consolidateFailed: 'Could not consolidate. Try again shortly.',
    consolidateDone: 'Consolidated relations and memories for {count} characters{version}',
    consolidateVersion: ' (relation version v{version})',
    messagesLoadFailed: 'Failed to load messages',
    greetingFailed: 'Could not generate the opening line. You can still start chatting.'
  }
}
