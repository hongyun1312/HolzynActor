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
  header: {
    title: 'Player profile',
    descProject:
      'Dialogue mode speaks with you as this player profile: structured like a special NPC profile (identity, background, personality, voice, goals, ability) but without memory, state or autonomous action. You can also set each character\'s relationship with you (history, identity, attitude) and the affinity, trust and stage baselines.',
    descGlobal:
      'Global (user-level) player profile: edit your six persona dimensions that are injected into dialogue context. Relationships, affinity, trust and stage are configured per character inside the matching project under Dialogue · Player profile.'
  },
  relations: {
    title: 'Relationships with characters',
    descLead: 'Each relationship setting (history, identity, attitude) and the affinity, trust and stage baselines are configured per character; edit them ',
    insideProject: 'inside a project',
    descAfterProject: ' (open any project, then Dialogue · Player profile). Existing settings for ',
    descAfterCount: ' characters are injected into dialogue context as they are.',
    tag: 'Per character · inside project',
    projectDesc:
      'Relationship settings (history, identity, attitude) are injected into the relationship section of dialogue context. Affinity, trust, stage and note are baselines (affinity and trust 0-100) that you set before consolidation; the AI evolves them afterwards.',
    empty: 'This project has no characters yet; dialogue uses the default relationship (stranger / 0 / 0). Create characters under NPC characters first.',
    past: 'History (what happened between you)',
    pastPlaceholder: 'For example: met in the village as children',
    identity: 'Relationship (what you are to each other)',
    identityPlaceholder: 'For example: childhood friend, travel companion, creditor',
    attitude: 'Their attitude toward you (baseline)',
    attitudePlaceholder: 'For example: warm but reserved; makes exceptions for you',
    affinity: 'Affinity',
    trust: 'Trust',
    stage: 'Relationship stage',
    note: 'Note',
    notePlaceholder: 'Optional',
    recent: 'Recent: {value}',
    save: 'Save this relationship',
    hint: 'Settings live in your player profile; baselines live in this project'
  },
  persona: {
    title: 'Player persona',
    tag: 'Injected into dialogue · no memory, state or actions',
    desc: 'Characters know you through these fields in the "about you" section. They mirror a special NPC profile but only keep identity, background, personality, voice, goals and ability. Every field is optional.',
    nameLabel: 'Player name (how characters address you)',
    namePlaceholder: 'For example: Aran',
    identityLabel: 'Identity',
    identityPlaceholder: 'For example: travel editor',
    voiceLabel: 'Voice',
    voicePlaceholder: 'For example: measured, fond of quotations',
    personalityLabel: 'Personality',
    personalityPlaceholder: 'For example: gentle, slow to warm up',
    goalsLabel: 'Goals',
    goalsPlaceholder: 'For example: collect folk tales from the nine provinces',
    abilityLabel: 'Abilities',
    abilityPlaceholder: 'For example: good writer, sharp ear',
    backgroundLabel: 'Background',
    backgroundPlaceholder: 'Your past and where you come from…',
    save: 'Save player profile'
  },
  stages: {
    stranger: 'Stranger',
    acquainted: 'Acquainted',
    familiar: 'Familiar',
    close: 'Close',
    intimate: 'Intimate',
    confidant: 'Confidant'
  },
  messages: {
    loadFailed: 'Failed to load the player profile: {message}',
    unknownError: 'Unknown error',
    saved: 'Player profile saved',
    saveFailed: 'Failed to save; try again later',
    relationSaved: 'Saved the relationship with "{name}"'
  }
}
