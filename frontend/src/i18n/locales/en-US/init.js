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
 * World initialisation: stage and step labels, console copy and run log lines.
 *
 * Step copy answers what the step produces, never how it is implemented, and the stage keys here
 * must line up with the codes in features/project/init/stages.js.
 */
export default {
  stage: {
    foundation: { name: 'Foundation', subtitle: 'Setting and geography' },
    cast: { name: 'Core cast', subtitle: 'Roster and records' },
    residents: { name: 'Residents', subtitle: 'Townsfolk and ties' },
    settle: { name: 'Settlement', subtitle: 'Family, homes and time' },
    polish: { name: 'Finishing', subtitle: 'Macro and knowledge' },
    polishDaily: { name: 'Finishing', subtitle: 'Knowledge and material' }
  },
  step: {
    worldview: {
      label: 'Finalise worldview',
      short: 'Worldview',
      hint: 'Check the name and three sections; no AI call'
    },
    locations: { label: 'Extract places', short: 'Places', hint: 'Cities, ruins and landmarks' },
    cast: { label: 'Cast and relation web', short: 'Cast', hint: 'Core roster and how they know each other' },
    characters: { label: 'Write cast records', short: 'Records', hint: 'Fill in eleven dimensions' },
    npcs: { label: 'Residents (fill slots)', short: 'Residents', hint: 'Open relation slots first, then new ties' },
    relations: { label: 'Validate and write ties', short: 'Relations', hint: 'Write edges, check the web, fix it' },
    family: { label: 'Family and genetics', short: 'Family', hint: 'Records and genomes only; no kinship' },
    worldMap: { label: 'Map and homes', short: 'Map', hint: 'Regions and one home per person' },
    worldTime: { label: 'Set world time', short: 'Time', hint: 'Infer the story start date' },
    macro: { label: 'Macro social template', short: 'Macro', hint: 'Generate the social baseline' },
    knowledge: { label: 'Vectorise knowledge', short: 'Knowledge', hint: 'Sync into the knowledge base' }
  },
  stepState: {
    done: 'Done',
    skipped: 'Skipped',
    failed: 'Failed',
    running: 'Running',
    ready: 'Ready',
    pending: 'Not started'
  },
  stageState: {
    done: 'Done',
    running: 'Running',
    failed: 'Has failures',
    ready: 'Partly done',
    pending: 'Not started'
  },
  rail: {
    label: 'Init stages',
    count: '{done}/{total}'
  },
  console: {
    eyebrow: 'World creation',
    worldFallback: 'This world',
    start: 'Start creating the world',
    resume: 'Continue creating the world',
    progressLabel: 'World init progress',
    required: 'Required steps {done}/{total}',
    elapsed: '{elapsed} elapsed',
    pausing: 'Pausing…',
    pauseTitle: 'Pause (takes effect when the current step finishes)',
    pause: 'Pause',
    refreshing: 'Refreshing status',
    refresh: 'Refresh status',
    railTitle: 'Creation flow',
    stageSummary: '{stages} stages, {steps} steps, run in order',
    ready: 'World is ready',
    readyDesc: 'All required steps are done',
    readyDegraded: ', some optional content was not generated (the world still runs)',
    enterWorld: 'Enter world',
    viewResult: 'View results',
    backSummary: 'Back to summary',
    optional: 'Optional',
    rerun: 'Redo',
    run: 'Run',
    skip: 'Skip',
    statusLoading: 'Reading world status…',
    statusRunning: 'Running {step}',
    statusRunningStage: 'Running {step} · {stage}',
    statusComplete: 'Initialisation complete',
    statusCompleteDegraded: 'Initialisation complete (some optional content was not generated)',
    statusPaused: 'Paused · next up is {step}',
    statusInProgress: 'In progress · next up is {step}',
    statusIdle: 'Not started yet; one click runs it through',
    nextEnterWorld: 'Enter world',
    itemCount: '{count} items',
    summary: {
      locations: 'Places',
      cast: 'Core cast',
      cards: 'Cast records',
      npcs: 'Residents',
      relations: 'Relations'
    }
  },
  duration: {
    seconds: '{value}s',
    minutes: '{minutes}m {seconds}s',
    hours: '{hours}h {minutes}m'
  },
  page: {
    eyebrow: 'World setup',
    start: 'Start setup',
    resume: 'Continue setup',
    backToWorld: 'Back to world',
    missingTitle: 'World not found',
    missingDesc: 'It may have been deleted. Browse the other worlds in the gallery.',
    backToGallery: 'Back to gallery'
  },
  log: {
    roundPrefix: 'Round {round}',
    waitingBackground: '{step} is already running in the background, waiting for it to finish…',
    waitFinished: '{step} finished in the background',
    waitUnfinished: '{step} ended without success',
    waitTimeout: '{step} timed out; refresh the status and retry',
    startStep: 'Starting {step}',
    startOptional: 'Starting {step} (optional step)',
    stageProgress: 'Stage {index}/{total} · {name}',
    doneWithCost: '{step} done in {cost}',
    disconnected: 'Connection lost',
    failed: 'failed',
    failedDetail: '{step} failed: {message}',
    disconnectedDetail: '{step} lost the connection: {message}',
    skipByOption: '{step} skipped by the current settings: {reason}',
    skipNoReason: '{step} skipped by the current settings',
    skipRejected: '{step} could not be skipped: {reason}',
    unknownReason: 'unknown reason',
    noWorld: 'No world selected yet',
    fullRebuild: 'Full rebuild; existing content is generated again',
    startInit: 'Starting initialisation; finished content is skipped',
    closedInSetup: 'you turned this step off in the creation settings',
    alreadyExists: '{step} already exists, skipping',
    requiredStopped: '{step} is required, so this round stops here. Resume from it once fixed.',
    optionalContinued: '{step} failed but the world still runs, continuing',
    paused: 'Paused: the current step finished and no new step started',
    finished: 'Initialisation complete, the world is ready',
    stepFailedCallback: '{step} failed',
    pauseRequested: 'Pause requested: it stops after the current step, because an AI call cannot be interrupted',
    rerunStep: 'Rerunning {step} on its own…',
    manualSkip: 'skipped manually',
    loadFailed: 'Failed to read the initialisation status',
    execFailed: 'Execution failed',
    panel: {
      title: 'Run log',
      live: 'Live',
      lines: '{count} lines',
      elapsed: '{elapsed} elapsed',
      levelAria: 'Log level',
      levels: { all: 'All', warn: 'Warnings', error: 'Errors' },
      followOn: 'Auto scroll: on',
      followOff: 'Auto scroll: paused',
      copyAll: 'Copy all lines',
      clear: 'Clear log',
      expand: 'Expand log',
      collapse: 'Collapse log',
      emptyFiltered: 'No lines match this filter',
      emptyIdle: 'Lines appear here once creation starts',
      jump: 'Back to latest ↓',
      copied: 'All lines copied',
      copyEmpty: 'No lines to copy',
      copyFailed: 'Copy failed: no clipboard in this environment'
    }
  }
}
