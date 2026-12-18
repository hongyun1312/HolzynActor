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
 * Interface copy for the ordinary-character (crowd) page.
 *
 * Resident records and field dictionary entries are world data.
 */
export default {
  view: {
    title: 'Ordinary residents',
    desc: 'Ordinary resident roster and scheduling',
    generateRelations: 'Generate relations for all ordinary NPCs',
    fieldDict: 'Field dictionary',
    aiGenerate: 'Generate residents with AI',
    environmentTitle: 'Current resident environment',
    scheduleHint: 'Scheduled scheduling (programmatic advance of all resident states every 5 minutes)',
    lastSchedule: '· last {time}',
    scheduleRun: 'Programmatic scheduling',
    scheduleAi: 'Two-level AI scheduling'
  },
  fields: {
    name: 'Name',
    gender: 'Gender',
    race: 'Race',
    subRace: 'Subrace',
    age: 'Age',
    affiliation: 'Affiliation',
    occupation: 'Occupation',
    location: 'Location',
    currentLocation: 'Current location',
    detail: 'Character details',
    status: 'Status',
    actions: 'Actions',
    relation: 'Relations',
    generate: 'Generate',
    more: 'More actions',
    edit: 'Edit profile',
    delete: 'Delete'
  },
  filter: {
    keywordPlaceholder: 'Search name or character details',
    unlimited: 'Any',
    batchDelete: 'Delete selected ({count})'
  },
  table: {
    empty: 'No ordinary NPCs yet. Use "Generate residents with AI" in the top right to start.',
    located: 'Placed (matched a world location)'
  },
  status: {
    idle: 'Idle',
    walk: 'Walking',
    stop: 'Standing',
    talk: 'Talking',
    rest: 'Resting',
    sleeping: 'Sleeping',
    work: 'Working',
    eat: 'Eating',
    move: 'Moving'
  },
  gender: {
    male: 'Male',
    female: 'Female',
    neuter: 'Neuter',
    custom: 'Custom'
  },
  dialog: {
    createTitle: 'Add resident',
    editTitle: 'Edit resident · {name}',
    namePlaceholder: 'Follow the world naming conventions',
    detailPlaceholder: 'Background, personality, livelihood, family and ties to the world',
    nameRequired: 'Enter a name',
    saveFailed: 'Failed to save'
  },
  ai: {
    title: 'Generate residents with AI',
    noFieldDict: 'This project has no saved field dictionary. In Field dictionary, use AI draft and confirm the save, then generate residents.',
    countLabel: 'Count',
    countHint: '1–500 residents, generated in batches of 30',
    previewHint: 'Results are a preview until you confirm them. AI picks race, subrace, affiliation, occupation and location strictly from the field dictionary and location table to fit the world and avoid OOC.',
    generated: 'Generated {generated} / {total} residents',
    failedBatches: ' ({count} batches failed)',
    generating: 'AI generating…',
    start: 'Start generating',
    generatingButton: 'Generating, please wait…',
    previewTitle: 'Preview generation results · confirm to store',
    previewSummary: '{count} residents generated',
    previewSummaryFailed: ' ({count} batches failed; generate again to fill the gap)',
    previewConfirmHint: '. Select the ones to store.',
    selected: 'Selected {selected}/{total} (use the header checkbox to select all)',
    confirm: 'Confirm and store ({count})'
  },
  relation: {
    title: 'Relation management · {name}',
    desc1: 'Relations are written to actor_character_relation (shared with the character topology): link special NPCs, ordinary NPCs and off-screen NPCs by name.',
    desc2: 'Storage mode can be "Supplement" or "Rebuild"; rebuild clears this ordinary NPC\'s relations first.',
    generateAi: 'Generate this NPC\'s relations with AI',
    addManual: 'Add relation manually',
    supplement: 'Supplement',
    rebuild: 'Rebuild',
    existing: 'Existing relations ({count})',
    emptyExisting: 'This ordinary NPC has no relations yet (use "Generate with AI" or "Add manually").',
    drafts: 'Unsaved drafts ({count})',
    placeholderA: 'Character A (empty = this NPC)',
    placeholderB: 'Character B',
    placeholderType: 'Relation type',
    placeholderDescription: 'Description',
    emptyDrafts: 'No drafts yet. Click "Generate this NPC\'s relations with AI" or "Add relation manually".',
    saveButton: 'Save relations ({count})',
    allPreviewTitle: 'Generate relations for all ordinary NPCs · preview and confirm',
    allPreviewHint: 'AI drafted these relations from the worldview and the full project roster (covering special NPCs, ordinary NPCs and off-screen NPCs). Select the ones to store; storage mode: {mode}.',
    modeRebuild: 'Rebuild (clear project relations first)',
    modeSupplement: 'Supplement (keep existing relations)',
    selectedAll: 'Selected {selected}/{total} (use the header checkbox to select all)',
    columnA: 'Character A',
    columnB: 'Character B',
    columnType: 'Relation type',
    columnDescription: 'Description',
    confirmAll: 'Confirm and store ({count})'
  },
  dict: {
    previewTitle: 'AI-drafted field dictionary · preview and confirm',
    manageTitle: 'Standard field data (field dictionary)',
    desc1: 'AI drafts standard field data from the worldview once (races with subraces, affiliations and occupations; each entry cites its source and must not be invented),',
    desc2: 'for resident generation to draw from. Pick primary and secondary classification fields (one each) for grouping and scheduling.',
    previewHintBefore: 'This is the AI draft; check the sources and the primary/secondary fields. "Confirm and save" will',
    replaceWord: 'replace the whole',
    previewHintAfter: 'current field dictionary.',
    reGenerate: 'Regenerate',
    aiDraft: 'AI draft / regenerate',
    confirmSave: 'Confirm and save',
    saveCurrent: 'Save current',
    total: '{count} entries',
    primaryField: 'Primary field',
    secondaryField: 'Secondary field',
    groupRace: 'Races (including subraces)',
    groupCount: '{count} entries',
    placeholderRace: 'Race group (e.g. Human)',
    placeholderAffiliation: 'Affiliation (e.g. guild)',
    placeholderOccupation: 'Occupation (e.g. fisherman)',
    placeholderSubRace: 'Subrace (e.g. Han / cat spirit)',
    placeholderSource: 'Source (quote a field or passage of the worldview)',
    empty: 'This group has no entries yet; add one or let AI draft them.',
    warnPrimary: 'Select the primary and secondary fields (one each from race, affiliation and occupation).',
    warnSame: 'The primary and secondary fields must differ.',
    warnRequired: 'At least one race (with subrace) entry and one affiliation entry are required.'
  },
  stats: {
    total: 'Total residents',
    distribution: '{label} distribution',
    noPrimary: 'No primary field configured',
    noSecondary: 'No secondary field configured',
    affiliationDistribution: 'Affiliation distribution'
  },
  messages: {
    relations: {
      unknownType: 'Unknown relation',
      existingPrompt: '"{name}" already has {count} relations. Choose how to generate them:\n"Rebuild" clears this NPC\'s relations before regenerating;\n"Supplement" keeps existing relations and only adds newly detected ones.',
      modeTitle: 'Generation mode',
      rebuildAndGenerate: 'Rebuild and generate',
      supplementAndGenerate: 'Supplement',
      noneForNpc: 'AI found no relations for this ordinary NPC. Improve the worldview and character details, then try again.',
      generatedDrafts: 'AI generated {count} relations and added them to the draft list. Review and save.',
      generateFailed: 'Relation generation failed',
      validation: 'Select at least one complete relation (both A and B must be filled).',
      saved: 'Saved {count} relations',
      saveFailed: 'Failed to save relations',
      projectPrompt: 'The project already has relation data. Choose how to generate:\n"Rebuild" clears the whole project relation table before regenerating;\n"Supplement" keeps existing relations and only adds newly detected ones.',
      noneForProject: 'AI found no relations. Improve the worldview and character details, then try again.',
      selectOne: 'Select at least one relation',
      stored: 'Stored {count} relations (view them in the character relation topology).',
      storeFailed: 'Failed to store'
    },
    residents: {
      loadFailed: 'Failed to load residents',
      added: 'Resident added',
      updated: 'Resident updated',
      saveFailed: 'Failed to save',
      deleteConfirm: 'Delete resident "{name}"?',
      deleteTitle: 'Confirm deletion',
      deleted: 'Deleted',
      deleteFailed: 'Failed to delete',
      batchDeleteConfirm: 'Delete the {count} selected residents ({names})?',
      batchDeleteTitle: 'Confirm batch deletion',
      batchDeleted: 'Deleted {count} residents',
      batchDeleteFailed: 'Failed to delete the selected residents'
    },
    generation: {
      needDict: 'Save a field dictionary first (use AI draft in Field dictionary and confirm), then generate residents.',
      noneGenerated: 'AI did not generate any valid residents. Check the worldview and field dictionary, then try again.',
      generateFailed: 'AI generation failed',
      selectOne: 'Select at least one resident',
      stored: 'Stored {count} residents',
      storeFailed: 'Failed to store'
    },
    fieldDict: {
      generated: 'AI drafted {race} races, {affiliation} affiliations and {occupation} occupations. Review and confirm.',
      generateFailed: 'AI failed to draft the field dictionary',
      saved: 'Field dictionary saved ({count} entries, primary={primary}, secondary={secondary})',
      saveFailed: 'Failed to save the field dictionary'
    },
    schedule: {
      aiConfirm: 'Two-level AI scheduling calls AI several times (once for the project and once per affiliation), consuming tokens. Continue?',
      aiConfirmTitle: 'Confirm AI scheduling',
      done: 'Scheduling complete ({mode}): {summary}',
      modeAi: 'Two-level AI',
      modeProgrammatic: 'Programmatic',
      defaultSummary: 'Resident states advanced',
      failed: 'Scheduling failed',
      enabled: 'Scheduled scheduling enabled (programmatic advance every 5 minutes)',
      disabled: 'Scheduled scheduling disabled',
      settingsFailed: 'Failed to update the setting'
    }
  }
}
