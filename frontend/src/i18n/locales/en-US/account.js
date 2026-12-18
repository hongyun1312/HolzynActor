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
 * English account and first-run wizard vocabulary.
 *
 * The field labels are shared by the wizard and the standalone account form, since both
 * edit the same record. Wizard-only wording stays under `firstRun`, and form-only
 * wording under `form`.
 */
export default {
  field: {
    nickname: 'Nickname (display name)',
    nicknamePlaceholder: 'For example: Lin Wan',
    avatar: 'Avatar',
    avatarPlaceholder: 'Avatar image URL (optional)',
    signature: 'Signature',
    signaturePlaceholder: 'One line about yourself (optional)',
    identity: 'Identity',
    identityPlaceholder: 'For example: student, traveller, editor',
    occupation: 'Occupation',
    occupationPlaceholder: 'For example: freelance writer',
    hobbies: 'Interests',
    hobbiesPlaceholder: 'For example: coffee, mystery novels, late night walks',
    taboos: 'Taboos (what characters should avoid)',
    taboosPlaceholder: 'For example: do not ask about my age',
    profileText: 'Personal profile (free form)',
    profileTextPlaceholder:
      'Your background, experience, temperament, current state. Characters treat this as what they know about you (optional)',
    personaIdentityPlaceholder: 'For example: travel editor',
    voice: 'Speaking style',
    voicePlaceholder: 'For example: unhurried, quotes classics',
    personality: 'Personality',
    personalityPlaceholder: 'For example: gentle, slow to warm up',
    goals: 'Goals',
    goalsPlaceholder: 'For example: collect folk tales from every province',
    ability: 'Abilities',
    abilityPlaceholder: 'For example: good with words, good ear for voices',
    background: 'Background',
    backgroundPlaceholder: 'Where you come from and what shaped you…'
  },
  message: {
    needIntro: 'Write a short introduction first',
    generated: 'Six persona facets generated, please review before saving',
    generateFailed: 'Generation failed, please try again later',
    cleared: 'Persona facets cleared',
    saveFailed: 'Save failed, please try again later'
  },
  firstRun: {
    splash: {
      slogan: 'Let the world live like real people',
      sub: 'Every character carries their own memories, feelings and life',
      skip: 'Click anywhere to continue'
    },
    stepsLabel: 'Setup steps',
    filled: 'Filled {done}/{total}',
    filledTitle: '{done} of {total} fields filled (all optional)',
    apiConfigured: '{count} endpoints configured',
    stage: {
      api: {
        title: 'Connect a model',
        desc: 'Configure a user-level model endpoint (skippable)',
        sub: 'Configure one user-level model endpoint shared by every project; you can change it later under Settings, API'
      },
      persona: {
        title: 'My profile',
        desc: 'Let characters know the real you',
        sub: 'Let characters remember the real you. Everything is optional, and AI can expand a short introduction for you'
      }
    },
    note: {
      apiTitle: 'Why configure a model first?',
      apiBody:
        'World progression, character decisions and dialogue all rely on model calls. What you configure here is a user-level model endpoint shared by every project, and you can change it, add more or test them later under Settings, API.',
      apiFallback:
        'Without a model the world falls back to a mechanical schedule: characters wake and sleep by the clock, which feels stiff and lifeless.'
    },
    api: {
      title: 'Model providers',
      state: '{count} providers configured · {names}',
      empty: 'No providers configured yet',
      desc: 'Connect one model provider first; you can change it later'
    },
    section: {
      base: 'Basics',
      npc: 'How characters see you',
      npcDesc:
        'Characters treat these as what they know about you: they shape how they address you, what they bring up and what they avoid.',
      persona: 'Player persona (conversation)',
      personaDesc:
        'Conversation mode chats with you as the player profile. These six facets are injected into the conversation context; fill them by hand or let AI expand a short introduction below.',
      ai: 'AI fill-in',
      aiNeedsModel: 'Configure a model endpoint first',
      aiDesc:
        'Describe the character you want to be, or simply yourself. AI expands it into the six persona facets and fills the sections above, and you review before saving.',
      aiPlaceholder:
        'For example: I edit travel stories, collect folk tales from every province, I am gentle and slow to warm up, and I speak deliberately…',
      aiHint: 'Review the result, then save and open the gallery',
      aiClear: 'Clear generated result'
    },
    action: {
      prev: 'Back',
      skipToPersona: 'Skip and set up my profile',
      next: 'Next',
      later: 'Later',
      save: 'Save and open the gallery'
    },
    tip: 'Your data stays on this computer. After saving we walk you through a sample world in the gallery, and everything here can be changed later in Settings.',
    saved: 'Account set up, enjoy exploring your world'
  },
  page: {
    brand: 'Local account',
    title: 'Local account settings',
      desc: 'Your account and how characters see you'
  },
  form: {
    section: {
      base: 'Basics',
      npc: 'How characters see you (shapes what they know and how they answer)',
      persona: 'Player persona (how characters meet you in conversation)',
      personaDesc:
        'Conversation mode chats with you as the player profile, and these six facets are injected into its context. Fill them by hand, or write a short introduction and let AI fill them in below.',
      ai: 'AI fill-in',
      aiNeedsModel: 'Configure a model endpoint first',
      aiDesc:
        'Describe the character you want to be, or simply yourself. AI expands it into the six persona facets and fills the form above, and you review before saving.',
      aiPlaceholder:
        'For example: I edit travel stories, collect folk tales from every province, I am gentle and slow to warm up, and I speak deliberately…',
      aiHint: 'Review the result, then save',
      aiClear: 'Clear generated result'
    },
    save: 'Save account',
    saved: 'Account settings saved'
  }
}
