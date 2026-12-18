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
    title: 'Family lineage',
    desc: 'Bloodline and genetic records',
    selectPlaceholder: 'Choose a character (as self)',
    refresh: 'Refresh'
  },
  alerts: {
    loadErrorDesc: 'Lineage data comes from /api/debug/growth/lineage (backend 18080). If the frontend was just upgraded, confirm the backend restarted.'
  },
  tree: {
    title: 'Family tree (by generation: ancestors → parents → self and siblings → children)',
    refresh: 'Refresh',
    generations: {
      ancestors: 'Grandparents',
      parents: 'Parents',
      self: 'Self / spouse / siblings',
      children: 'Children'
    },
    age: '{age} years old',
    unknownAge: '?',
    deceased: 'Deceased',
    emptyCell: '(none)',
    hint: 'Click a node to focus on that character and reload their three-generation tree',
    empty: 'This character has no lineage yet (no marriage or parent-child edges recorded)'
  },
  independent: {
    title: 'Lineage edges ({count})',
    columns: {
      type: 'Type',
      relation: 'Relation',
      parties: 'Parties',
      gameTime: 'Game time',
      active: 'Active'
    },
    kinds: {
      marriage: 'Marriage',
      parentChild: 'Parent-child'
    },
    active: 'Active',
    ended: 'Ended',
    empty: 'No lineage edges yet; they appear once marriages or parent-child relations are recorded'
  },
  genome: {
    title: 'Genome record: {name}',
    present: 'Recorded',
    missing: 'Not recorded',
    source: 'Source: {value}',
    parents: ' | Parents: {a} × {b}',
    derivedTitle: 'Derived traits (midparent input for the heritability frame)',
    lociTitle: 'Loci ({count})',
    columns: {
      locus: 'Locus',
      alleles: 'Alleles',
      effect: 'Effect'
    },
    effects: {
      dominant: 'Dominant',
      additive: 'Additive'
    },
    epigeneticTitle: 'Epigenetic marks ({count}; decay with age before age 7)',
    noMarks: '(No epigenetic marks; they are left only when a parent experiences trauma, famine, loneliness or plenty within 90 game days of birth)',
    empty: 'Choose a character on the left to view the genome record'
  },
  pageEmpty: {
    title: 'Choose a character',
    desc: 'Select a character to view their three-generation tree'
  },
  characters: {
    unnamed: 'Unnamed character',
    withMeta: '{name} ({meta})',
    age: '{age}y'
  },
  stages: {
    INFANT: 'Infant',
    TODDLER: 'Toddler',
    CHILD: 'Child',
    ADOLESCENT: 'Adolescent',
    YOUTH: 'Youth',
    PRIME: 'Prime adult',
    MIDDLE: 'Middle-aged',
    ELDER: 'Elder',
    ANCIENT: 'Ancient',
    DECEASED: 'Deceased'
  },
  sources: {
    inherited: 'Parental inheritance (Mendelian recombination)',
    inferred: 'Procedural inference (existing characters)',
    random: 'Random initialisation'
  },
  traits: {
    OCEAN_OPENNESS: 'Openness',
    OCEAN_CONSCIENTIOUSNESS: 'Conscientiousness',
    OCEAN_EXTRAVERSION: 'Extraversion',
    OCEAN_AGREEABLENESS: 'Agreeableness',
    OCEAN_NEUROTICISM: 'Neuroticism',
    TEMPO_AROUSAL: 'Arousal threshold (temperament)',
    TEMPO_RECOVERY: 'Recovery rate (temperament)',
    LEARN_SOCIAL: 'Social learning tendency',
    LEARN_HABIT: 'Habit formation tendency',
    APTITUDE_GENERAL: 'General aptitude'
  },
  epigenetic: {
    NEUROTICISM: 'Neuroticism',
    METABOLISM: 'Baseline metabolism',
    EXTRAVERSION: 'Extraversion',
    AGREEABLENESS: 'Agreeableness'
  },
  relations: {
    self: 'Self',
    spouse: 'Spouse',
    father: 'Father',
    mother: 'Mother',
    child: 'Child',
    sibling: 'Sibling',
    grandfather: 'Grandfather',
    grandmother: 'Grandmother',
    stepmother: 'Stepmother',
    stepfather: 'Stepfather',
    relative: 'Relative',
    grandparent: 'Grandparent',
    maternalGrandfather: 'Maternal grandfather',
    maternalGrandmother: 'Maternal grandmother',
    grandparentSpouse: 'Grandparent spouse',
    fatherInLaw: 'Father-in-law',
    motherInLaw: 'Mother-in-law',
    husbandFather: 'Husband\'s father',
    husbandMother: 'Husband\'s mother',
    sonInLaw: 'Son-in-law',
    daughterInLaw: 'Daughter-in-law',
    grandchild: 'Grandchild',
    edgeFather: 'Father',
    edgeMother: 'Mother'
  },
  genders: {
    female: 'Female',
    male: 'Male'
  },
  messages: {
    charactersFailed: 'Failed to load characters: {message}',
    lineageFailed: 'Failed to load the lineage: {message}',
    unknownError: 'Unknown error'
  }
}
