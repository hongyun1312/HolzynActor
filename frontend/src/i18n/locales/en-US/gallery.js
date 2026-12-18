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
 * Gallery vocabulary: the world library landing page and its dialogs.
 *
 * Card meta labels, menu entries and the confirmation messages share one namespace because they
 * all describe the same object; splitting them per component would duplicate the wording.
 */
export default {
  library: {
    title: 'World gallery',
    descActive:
      'Opening a world mounts it: only one world runs at a time, and closing it flushes the world database and writes the summary back.',
    descEmpty:
      'Every world keeps its own setting, cast, time and memory. Creating one opens it right away and starts world initialization.',
    importArchive: 'Import archive',
    newWorld: 'New world',
    apiBanner: {
      title:
        'No model connected yet: characters can only repeat a simple routine and will not think or act on their own',
      desc: 'Connect an OpenAI compatible model endpoint and the world starts running for real.',
      action: 'Connect a model'
    },
    empty: {
      title: 'No worlds yet',
      desc: 'Every world keeps its own setting, cast, time and memory, independent of the others.',
      primary: 'Create your first world',
      secondary: 'Connect a model in settings'
    },
    section: {
      title: 'All worlds',
      count: '{count} worlds',
      search: 'Search world names…',
      empty: 'No matching world'
    },
    card: {
      running: 'Running',
      characters: '{count} characters',
      untitled: 'Untitled world',
      continueInit: 'Continue setup →',
      initDegraded: 'Setup done, optional steps skipped',
      initDone: 'Setup done',
      initNotStarted: 'Setup not started',
      initPending: 'Setup unfinished',
      initProgress: 'Setup unfinished {done}/{total}',
      noSummary: 'No description',
      notStarted: 'Not started',
      resume: 'Resume',
      open: 'Open world',
      classify: '{genre} · {mode}'
    },
    meta: {
      gameTime: 'Days this world has run (hover for the world calendar)',
      size: 'World directory size, databases and assets included',
      lastOpened: 'Last opened',
      title: 'World settings',
      name: 'World name',
      summary: 'Summary',
      summaryPlaceholder: 'Describe this world in one sentence'
    },
    menu: {
      init: 'World setup…',
      rename: 'World settings (name and summary)',
      changeCover: 'Change cover…',
      uploadCover: 'Upload cover…',
      removeCover: 'Remove cover',
      manifest: 'View world manifest',
      export: 'Export world…',
      delete: 'Archive and delete…'
    },
    manifest: {
      title: 'World manifest'
    },
    delete: {
      confirm:
        'The whole world directory of {name} moves to archive/deleted-worlds/ and the world leaves the list. Nothing is really deleted, so it can still be recovered from the archive directory.',
      title: 'Archive and delete',
      confirmButton: 'Archive and delete'
    },
    cover: {
      confirm:
        'The cover of {name} is removed and the card falls back to the default back. The image file is deleted from the world directory and no longer travels inside exported packages.',
      title: 'Remove cover',
      remove: 'Remove'
    },
    time: {
      neverOpened: 'Never opened',
      justNow: 'Just now',
      minutesAgo: '{count} min ago',
      hoursAgo: '{count} hr ago',
      daysAgo: '{count} d ago'
    },
    message: {
      loadFailed: 'Failed to read the world list: {error}',
      notMountable: 'This world is in state {status} and cannot be opened',
      opened: 'Opened {name}',
      openFailed: 'Failed to open',
      manifestFailed: 'Failed to read the world manifest: {error}',
      deleted: 'Archived and deleted',
      deletedWithPath: 'Archived and deleted: {path}',
      deleteFailed: 'Archive delete failed: {error}',
      exportBusy: 'This world is running; go back to the gallery and close it before exporting',
      exporting: 'Packing {name}…',
      exported: 'Exported {file} ({size})',
      exportFailed: 'Export failed: {error}',
      reading: 'Reading {file}…',
      imported: 'Imported {name}{conflict}: {characters} characters, world time {gameTime}',
      importedConflict: ' (identifier conflict, added as a new world)',
      importNothing: 'The package holds nothing importable ({kind})',
      importFailed: 'Import failed: {error}',
      savingCover: 'Saving the cover…',
      coverUpdated: 'Cover updated',
      coverFailed: 'Cover upload failed: {error}',
      coverRemoved: 'Cover removed',
      coverRemoveFailed: 'Cover removal failed: {error}',
      saved: 'Saved',
      saveFailed: 'Save failed: {error}'
    }
  },
  newWorld: {
    back: 'Back to world gallery',
    breadcrumb: 'New world',
    untitled: 'Untitled world',
    stagesAria: 'Creation stages',
    phase: {
      mode: { title: 'World mode', desc: 'Daily or normal' },
      idea: { title: 'Idea', desc: 'Pick a starting point' },
      world: { title: 'Setting', desc: 'Review and edit' },
      plan: { title: 'Setup', desc: 'Set the world scale' },
      build: { title: 'Finish', desc: 'Generate and enter' }
    },
    head: {
      mode: { title: 'Choose a world mode', desc: 'This cannot be changed later' },
      idea: { title: 'New world', desc: 'Pick a starting point' },
      world: { title: 'Confirm the setting', desc: 'Edit each section, then save' },
      plan: { title: 'World scale', desc: 'Set the cast and resident counts' },
      build: { title: 'World generation', desc: 'Progress and logs live here' }
    },
    tip: {
      mode: 'Step 1 / 5 · The mode cannot be changed after creation',
      idea: 'Step 2 / 5',
      world: 'Saved changes can still be edited in the world',
      plan: 'The next step starts generating',
      build: 'Generating: progress and logs update live'
    },
    mode: {
      title: 'How does this world run',
      desc: 'The mode is fixed at creation time: it decides whether a macro layer and factions exist, which setup steps run, and which pages you see afterwards.',
      aria: 'World mode',
      start: 'Start with this mode',
      tipDaily: 'Daily: everyday life only, no factions or macro layer',
      tipNormal: 'Normal: the whole world is running',
      daily: {
        label: 'Daily',
        badge: 'Life simulation',
        summary:
          'Live your own days: relationships, talks, work and small things, with no factions or macro evolution.',
        point1: 'Time, weather, places and homes keep running',
        point2: 'Relations, dialogue, memory and chronicle all included',
        point3: 'No factions, wars or regime changes'
      },
      normal: {
        label: 'Normal',
        badge: 'Full world',
        summary: 'The whole world runs: factions, conflict and macro social evolution advance by the rules.',
        point1: 'Population, economy, culture and technology all on',
        point2: 'Faction play, wars and disasters',
        point3: 'World frames and graphs carry the macro view'
      }
    },
    method: {
      aria: 'Creation method',
      worldgen: { name: 'Creative draft', desc: 'Write a brief and get a full setting' },
      manual: { name: 'Write it myself', desc: 'Fill in the seven sections yourself' },
      file: { name: 'Parse a file', desc: 'Upload txt / md and let AI split it into sections' },
      switchConfirm:
        'Switching the method discards the setting you have not saved yet. The draft world you already created stays in the gallery and can be deleted later.',
      switchTitle: 'Switch creation method',
      switchOk: 'Switch anyway',
      switchCancel: 'Stay on this method'
    },
    manual: {
      name: 'World name',
      nameTip: 'Shown in the gallery, 2-{max} characters',
      namePlaceholder: 'For example: Mistveil Continent',
      genre: 'Genre',
      genreTip: 'Can be changed later',
      genreAria: 'Genre',
      summary: 'One-line summary',
      summaryTip: 'Can be left empty',
      summaryPlaceholder: 'Describe this world in a sentence or two',
      foot: 'Pick this when the setting is already clear',
      next: 'Next: fill in the setting',
      nameRequired: 'Give the world a name first',
      createFailed: 'Failed to create the world'
    },
    meta: {
      name: 'World name',
      nameTip: 'Gallery card title, 2-{max} characters',
      namePlaceholder: 'Name this world',
      summary: 'World summary',
      summaryTip: 'One or two lines on the gallery card',
      summaryPlaceholder: 'State the setting and the conflict in one line',
      suggest: 'AI naming',
      suggesting: 'AI is naming…',
      sections: 'Sections filled',
      sectionsHint: '{filled}/6 · at least 3 sections filled',
      section: {
        geography: 'Geography',
        factions: 'Factions',
        magicSystem: 'Rules',
        culture: 'Culture',
        history: 'History',
        freeText: 'Extra'
      },
      formTitle: 'World setting',
      formDesc: 'Generated content is filled in; edit any section',
      sectionReady: 'Ready to save',
      sectionMissing: '{count} more sections to go',
      previous: 'Back',
      saveNext: 'Save and continue',
      notCreated: 'No world yet; go back to step 1',
      nameFirst: 'Fill in the world name first',
      saved: 'Setting saved',
      saveFailed: 'Save failed'
    },
    scale: {
      title: 'How many people live in this world',
      desc: 'More people means more AI time and cost; you can add more inside the world later.',
      cast: 'Core cast',
      castHint: 'Protagonist and key supporting roles',
      castTip: 'Each one gets a deep profile and a character card',
      npc: 'Residents',
      npcHint: 'Follows the cast size by default',
      npcTip: 'The relation web leaves open slots, so residents fill those first; at least 1',
      unit: 'people',
      flow: 'Setup pipeline',
      optional: 'optional',
      required: 'Required',
      estimatePrefix: 'About ',
      estimateSuffix: ' minutes, and you can pause at any time.',
      foot: 'Progress and logs are on the next page',
      start: 'Start building the world',
      notCreated: 'No world yet'
    },
    build: {
      resumeTitle: 'The last run stopped halfway',
      resumeDesc:
        'The log was cleared and nothing resumes on its own. Press "Continue building the world" to carry on, or start a new world.',
      resumeAction: 'Start a new world instead',
      restartConfirm:
        'This returns to step 1 to pick the mode and genre again. The generated world stays in the gallery; you can finish its setup or delete it later.',
      restartTitle: 'Start a new world',
      restartOk: 'Start over',
      restartCancel: 'Keep this world',
      restarted: 'Back at the start; you can begin again',
      eyebrow: 'World setup',
      completed: 'World created'
    },
    aside: {
      aria: 'World profile',
      current: 'This world',
      noName: 'No name yet',
      mode: 'Mode',
      genre: 'Genre',
      sections: 'Sections',
      cast: 'Core cast',
      npc: 'Residents',
      estimate: 'Estimate',
      pending: 'Undecided',
      unit: 'people',
      minutes: 'About {min}–{max} min',
      next: 'What comes next'
    },
    leave: {
      title: 'The world is still being built',
      desc: 'Leaving this page interrupts the remaining steps; the current step finishes in the background and everything generated is kept.',
      stay: 'Stay here',
      confirm: 'Leave and keep progress'
    },
    message: {
      parsed: 'File parsed, setting loaded',
      generated: 'Setting generated and filled in',
      generatedNaming: 'Setting generated, AI is naming it',
      metaGenerated: 'Name and summary generated',
      metaSuggested: 'Suggestion generated',
      metaFailed: 'AI naming failed, fill in the name yourself',
      metaSuggestFailed: 'AI naming failed'
    }
  },
  console: {
    title: 'Run log',
    live: '(streaming backend log…)',
    copy: 'Copy',
    clear: 'Clear',
    empty: 'Waiting for backend output…',
    copied: 'Copied',
    copyFailed: 'Copy failed',
    nothing: 'No log to copy yet',
    noClipboard: 'This environment has no clipboard access'
  },
  node: {
    pending: 'Waiting',
    running: 'Running',
    succeeded: 'Done',
    failed: 'Failed',
    skipped: 'Skipped',
    pipelineRunning: 'In progress',
    pipelineWarn: 'Unfinished',
    pipelinePending: 'Waiting',
    retryTimes: 'Retried {count} times',
    retryTip: 'Attempts made after this node failed'
  },
  failure: {
    title: 'Task interrupted: these nodes failed',
    nodeId: '({id})',
    attempts: 'Tried {count} times',
    retry: 'Retry this node',
    skip: 'Skip',
    unknown: 'Unknown error',
    tip: 'Retrying re-runs the failed node and everything after it, keeping what was already generated. Skipping marks the node and continues from the next one, but a skipped dimension leaves the six part output incomplete, so it cannot be previewed or confirmed.'
  },
  preview: {
    title: 'Six part output preview',
    tip: '(confirm against the text below: sections are written into the setting and places merge into the location table by name, both keeping history)',
    refresh: 'Refresh preview',
    confirm: 'Confirm and save',
    adopt: 'Continue with this setting (editable next)',
    adoptShort: 'Continue with this setting',
    footHint: 'Read the sections above before confirming; everything stays editable on the world page afterwards.'
  },
  worldgen: {
    api: {
      title: 'No AI connected yet',
      desc: 'The creative draft needs a text model. Connect one to start.',
      configure: 'Configure API',
      recheck: 'I have configured it'
    },
    field: {
      premiseDaily: 'What is this place',
      premiseTipDaily: 'Who lives here, how they make a living, how the neighbours get along',
      premisePlaceholderDaily:
        'For example: a riverside town in the lower Yangtze delta, three families sharing one well, an old woman weaving baskets for rice, a tea shed by the town gate where news collects, and a ferry landing busy with laundry before dawn…',
      premise: 'Story premise',
      premiseTip: 'One paragraph on the world and its conflict',
      premisePlaceholder:
        'For example: a continent where spirit energy flows along mist veins, sects monopolise the resources for cultivation, commoners struggle in the mist sea, and the empire and the sects hold a fragile alliance while the veins run dry…',
      genre: 'Genre',
      genreTip: 'Shapes how the world is generated',
      genreTipDaily: 'A daily world usually picks slice of life or urban',
      genreAria: 'Genre',
      name: 'World name',
      nameTip: 'At most {max} characters',
      namePlaceholder: 'Leave empty and let the AI name it',
      advanced: 'Advanced options',
      advancedHint: 'Output language and workflow template',
      collapse: 'Collapse',
      language: 'Output language',
      languagePlaceholder: 'Chinese by default',
      workflow: 'Workflow template',
      workflowTipDaily: 'Daily mode only has the life oriented dimensions',
      workflowPlaceholder: 'Pick a generation workflow',
      workflowOption: '{name} ({count} nodes)',
      submit: 'Generate the setting',
      submitDaily: 'Generate the daily world',
      formTitleFallback: 'World setting',
      draftFallback: 'Creative draft'
    },
    progress: {
      generating: 'Generating',
      generated: 'Setting generated',
      tokens: 'Tokens {input}/{output}',
      duration: 'Took {time}',
      backToForm: 'Back to the form',
      nodesTitle: 'Generation steps',
      nodesTip: 'Runs in order',
      pipelineTitle: 'Generation chain',
      pipelineTip: 'Runs automatically in order',
      pipelineName: 'Full project generation',
      entering: 'Opening the setting review…',
      packing: 'Collecting the result…'
    },
    status: {
      succeeded: 'Generation finished',
      failed: 'Generation interrupted',
      canceled: 'Canceled',
      running: 'Generating the setting'
    },
    pipelineStatus: {
      running: 'Running',
      done: 'Done',
      interrupted: 'Interrupted'
    },
    pipeline: {
      step1: 'World setting (six dimensions generated and saved)',
      step2: 'Core cast generation (character workflow)',
      step3: 'Story planning (three layer mechanics and style profile)',
      step4: 'World setup (foundation, cast, residents, completion)',
      step5: 'Birth chronicle of the world'
    },
    message: {
      premiseRequired: 'Write down the premise of this world first',
      genreRequired: 'Pick a genre',
      workflowRequired: 'Pick a workflow template',
      submitFailed: 'Submit failed',
      apiNeededTitle: 'An AI API is required',
      apiNeededBody:
        '{message}\n\nOpen Settings, then API configuration, and add a user level API. You can come back to this page afterwards.',
      apiGo: 'Configure API',
      apiLater: 'Later',
      retryTitle: 'Retry this node',
      retryConfirm:
        'Retry "{label}"?\n\nThis node and everything after it run again; output already generated is kept.',
      retryOk: 'Retry',
      retryLog: '[worldgen] retry requested: {label}',
      retryFailed: 'Retry failed',
      skipTitle: 'Skip this node',
      skipConfirm:
        'Skip "{label}"?\n\nIf it is a dimension the output stays incomplete and may not be previewable or savable.',
      skipOk: 'Skip',
      skipLog: '[worldgen] skipped: {label}',
      skipFailed: 'Skip failed',
      previewFailed: 'Failed to load the preview, which is usually incomplete because a dimension was skipped',
      confirmTitle: 'Confirm and save',
      confirmBody:
        'Write this setting into the world "{name}"?\n\nThis overwrites the current sections while keeping history, and merges {count} places.',
      confirmOk: 'Save it',
      confirmCancel: 'Not yet',
      confirmed: 'Saved: {count} places added',
      confirmFailed: 'Save failed',
      previewNotReady: 'The preview is not ready yet, please wait',
      cancel: 'Cancel',
      pipelineDone:
        'Project generated: setting, core cast, story plan, residents, relations, clock and knowledge are all ready',
      pipelineDoneStory:
        'Project generated: the story plan is unfinished but does not block running, so finish it later from the world page. Setting, core cast, residents, relations, clock and knowledge are ready',
      pipelineFailedTitle: 'Generation interrupted',
      pipelineFailedBody:
        'Full project generation stopped: {message}\n\nWhat was generated is kept. You can finish the rest from the project space:\n- character task in the task console\n- story planning on the world page\n- the world setup button\n- retry the save to continue the chain',
      pipelineGo: 'Go to project space',
      pipelineStay: 'Stay on this page',
      pipelineLog:
        '[pipeline] save confirmed, chaining character workflow, story planning and the five setup stages (build task #{id})',
      pipelineInterrupted: '[pipeline] interrupted: {message}',
      streamStarted: '[worldgen] task started: world "{project}", workflow "{workflow}" (task #{id})',
      streamInterrupted: '[worldgen] progress stream interrupted: {message}',
      connectFailed: 'Connection failed',
      disconnected: 'Connection lost'
    }
  },
  fileParse: {
    title: 'Parse a file',
    desc: 'Upload a world setting as txt or md and the AI splits it into sections (geography, factions, rules, culture, history, extras, cast), expands them, creates the world and separates the cast. The console below streams the backend log.',
    embeddedTip:
      'Upload txt or md files, several at once is fine. The AI splits and expands them, creates the world, and the next step edits the setting.',
    choose: 'Choose files',
    parse: 'Parse',
    startParse: 'Start parsing',
    expandLabel: 'Expand sections under 1500 characters with AI',
    expandOn: 'On: any section under 1500 characters is expanded by the AI, which takes longer',
    expandOff: 'Off by default: sections are stored as they are, and short ones keep their text',
    apiTitle: 'No AI API configured, and parsing calls the AI',
    apiDesc:
      'Add and enable a user level API with the main chat purpose, such as DeepSeek, then come back to this page. You can also create the world by hand instead.',
    configure: 'Configure the API',
    recheck: 'I have configured it, check again',
    filesTitle: 'Selected files ({count})',
    unknownExt: 'Unknown',
    message: {
      noFiles: 'Choose a file first',
      started: '[file parse] started: {count} file(s) ({names}), auto expand {expand}',
      expandOnShort: 'on',
      expandOffShort: 'off by default',
      done: '[file parse] done: world "{project}" created (setting {setting}, {cast} characters, {docs} knowledge documents)',
      success: 'World "{project}" parsed',
      failed: '[file parse] failed: {message}',
      failedShort: 'Parse failed',
      notReturned: 'Parsing returned no result',
      apiNeededTitle: 'An AI API is required',
      apiNeededBody:
        '{message}\n\nOpen Settings, then API configuration, and add a user level API. You can come back to this page afterwards.',
      initTitle: 'World setup',
      initBody:
        'World "{project}" is parsed and saved. Run the default setup now?\n\nThe default setup runs six steps: setting locations, character cards, field dictionary and residents, relation graph, world clock, and knowledge vectorisation. Progress is visible on the setup page.',
      initOk: 'Run setup',
      initLater: 'Not now'
    }
  },
  settingForm: {
    sectionsFilled: 'Sections filled {filled}/6',
    missingName: 'Setting name missing',
    tab: {
      basic: 'Basics',
      geography: 'Geography',
      factions: 'Factions',
      magic: 'Rules',
      culture: 'Culture',
      history: 'History',
      supplement: 'Extras',
      locations: 'Places'
    },
    name: 'Setting name',
    namePlaceholder: 'For example: City of Fallen Stars',
    nameHint:
      'The setting title, which also titles the setting page. The name on the gallery card comes from the world name, and saving keeps both in step.',
    genre: 'Genre',
    genrePlaceholder: 'Pick one of the eight fixed genres',
    genreHint:
      'The genre is a fixed enumeration of eight, and it shapes setting generation, character cards and judgements. A world that stored free text must pick one again.',
    era: 'Era',
    eraPlaceholder: 'For example: age of the old gods, or the near future',
    mode: 'World mode',
    modeHint:
      'The mode is fixed when the world is created and cannot change: it decides whether the macro layer exists, which setup steps run, and which page set you see. Changing it means creating another world.',
    modeSummary: {
      daily: 'Only your own days: no macro social evolution and no factions',
      normal: 'The whole world runs: factions, conflict and macro evolution advance by the rules'
    },
    geography: {
      label: 'Geography',
      placeholder: 'Geography, maps, terrain, ecology, borders… step two of setup extracts places from here',
      hint: 'The more concrete it is, the more reliable the extracted places, which later anchor the map, where characters stay and what they can do'
    },
    factions: { label: 'Factions', placeholder: 'Factions, camps, organisations, political order…' },
    magic: { label: 'Rules', placeholder: 'Rules, systems, abilities, laws, magic, technology…' },
    culture: { label: 'Culture', placeholder: 'Culture, customs, society, tradition, belief…' },
    history: { label: 'History', placeholder: 'History, eras, key events, timeline…' },
    supplement: {
      label: 'Extras and full setting',
      placeholder:
        'Anything outside the sections above. It also feeds character card generation, so more detail makes cards fit better'
    },
    locations: { label: 'Setting places', tag: 'AI extracted, editable' }
  }
}
