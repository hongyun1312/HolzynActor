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
 * Shared vocabulary: actions, states and generic labels.
 *
 * Keep wording neutral and short because these entries are reused everywhere.
 * Feature specific phrasing belongs in that feature's own namespace.
 */
export default {
  brand: {
    app: 'Holzyn',
    engine: 'HolzynActor',
    tagline: 'All Beings · Fusheng'
  },
  action: {
    ok: 'OK',
    cancel: 'Cancel',
    save: 'Save',
    delete: 'Delete',
    edit: 'Edit',
    create: 'New',
    add: 'Add',
    remove: 'Remove',
    close: 'Close',
    back: 'Back',
    refresh: 'Refresh',
    search: 'Search',
    query: 'Query',
    filter: 'Filter',
    reset: 'Reset',
    clear: 'Clear',
    retry: 'Retry',
    copy: 'Copy',
    view: 'View',
    more: 'More',
    confirm: 'Confirm',
    apply: 'Apply',
    next: 'Next',
    previous: 'Back',
    finish: 'Finish',
    skip: 'Skip',
    start: 'Start',
    pause: 'Pause',
    enable: 'Enable',
    disable: 'Disable',
    select: 'Select',
    preview: 'Preview',
    expand: 'Expand',
    collapse: 'Collapse',
    open: 'Open',
    download: 'Download',
    upload: 'Upload',
    import: 'Import',
    export: 'Export',
    rename: 'Rename',
    duplicate: 'Duplicate',
    settings: 'Settings',
    archive: 'Archive',
    expandFull: 'Show all'
  },
  state: {
    loading: 'Loading…',
    empty: 'No data',
    failed: 'Failed',
    success: 'Success',
    running: 'Running',
    paused: 'Paused',
    done: 'Done',
    pending: 'Pending',
    ready: 'Ready',
    saving: 'Saving…',
    notGenerated: 'Not generated yet',
    actionFailed: 'Action failed'
  },
  stepper: {
    decrease: 'Decrease {label}',
    increase: 'Increase {label}',
    steps: 'Steps'
  },
  text: {
    yes: 'Yes',
    no: 'No',
    all: 'All',
    any: 'Any',
    none: 'None',
    unknown: 'Unknown',
    optional: 'Optional',
    required: 'Required',
    details: 'Details',
    actions: 'Actions',
    progress: 'Progress',
    listSeparator: ', ',
    unknownError: 'Unknown error'
  },
  clock: {
    defaultCalendar: 'World calendar',
    full: '{calendar}, year {year}, month {month}, day {day}, {hour}:{minute}',
    date: 'year {year}, month {month}, day {day}',
    compact: 'Day {day} {time}',
    elapsedDay: 'Day {day}',
    dayNumber: 'Day {day}'
  },
  genre: {
    qihuan: 'Fantasy',
    kehuan: 'Science fiction',
    dushi: 'Urban',
    lishi: 'Historical',
    moshi: 'Post-apocalyptic',
    xianxia: 'Xianxia',
    richang: 'Slice of life',
    xuanyi: 'Mystery'
  },
  worldgenPreview: {
    unavailableTitle: 'Preview unavailable',
    unavailableDesc:
      'A dimension may have been skipped, leaving the output incomplete, or this task data has been cleaned up.',
    unnamed: 'Untitled world',
    sectionCount: '{count} sections',
    locationCount: '{count} places',
    expandFull: 'Read all ({count} characters)',
    locationsTitle: 'Key places ({count})',
    locationsHint: 'On confirm they merge into the place table, deduplicated by name.',
    columnName: 'Name',
    columnType: 'Terrain',
    columnIntro: 'Traits · Risks · Powers',
    rawTitle: 'Raw output ({count} dimensions, for debugging)',
    dialogTitle: 'Worldgen output preview (read only)',
    chapter: {
      magicSystem: 'Rules',
      geography: 'Geography',
      factions: 'Factions',
      culture: 'Culture',
      history: 'History',
      freeText: 'Full worldview'
    }
  },
  worldLocation: {
    count: '{count} places',
    extracting: 'Extracting… {count} generated',
    extract: 'AI extract',
    columnName: 'Place name',
    namePlaceholder: 'Place name (required)',
    columnType: 'Type',
    typePlaceholder: 'City, tavern…',
    columnIntro: 'Details',
    introPlaceholder: 'Describe the location, its look, purpose and link to the world',
    columnImportance: 'Importance',
    removeTitle: 'Delete this place',
    emptyTitle: 'No places yet',
    emptyDesc:
      'Places drive character movement, event targeting and map markers. Add them by hand, or let the AI pull them out of the worldview text.',
    emptyAdd: 'Add manually',
    emptyExtract: 'Extract from the worldview',
    add: 'Add place',
    addHint: 'Saved in the order shown; rows without a name are skipped.',
    message: {
      loadFailed: 'Failed to load places',
      saved: 'Places saved ({count})',
      saveFailed: 'Failed to save',
      extractDone: 'Extraction finished: {total} found, {added} places added',
      extractDoneShort: 'Extraction finished',
      extractEmpty: 'Extraction finished with no new places',
      extractFailed: 'Extraction failed'
    }
  }
}
