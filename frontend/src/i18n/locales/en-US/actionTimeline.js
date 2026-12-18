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
  filters: {
    title: 'Filters',
    character: 'Character',
    allCharacters: 'All characters',
    timeRange: 'Time range',
    rangeSeparator: 'to',
    startPlaceholder: 'Start',
    endPlaceholder: 'End',
    status: 'Status',
    allStatuses: 'All statuses',
    statePlanned: 'Planned',
    stateDone: 'Done',
    stateCancelled: 'Cancelled',
    triggerType: 'Trigger type',
    allTriggers: 'All triggers',
    triggerManual: 'Manual',
    triggerAfterDialog: 'After dialogue',
    triggerScheduled: 'Scheduled',
    triggerEvent: 'World event',
    query: 'Search',
    reset: 'Reset'
  },
  actions: {
    trigger: 'Trigger an action manually'
  },
  timeline: {
    title: 'Action timeline',
    live: 'Live subscription',
    empty: 'No actions yet; advance the world or trigger one manually',
    world: 'World',
    nodeWithCharacter: '{name}: {text}'
  },
  detail: {
    title: 'Action details',
    type: 'Type',
    target: 'Target',
    reason: 'Decision reason',
    priority: 'Priority',
    status: 'Status',
    duration: 'Duration',
    durationMinutes: '{minutes} min',
    params: 'Parameters',
    regenerate: 'Regenerate',
    changeStatus: 'Change status ▾',
    markDone: 'Mark done',
    cancelAction: 'Cancel this action',
    export: 'Export this entry'
  },
  dialog: {
    title: 'Trigger an action manually',
    character: 'Character',
    characterPlaceholder: 'Choose a character',
    reason: 'Trigger reason',
    reasonPlaceholder: 'Optional: why trigger this action',
    plannedTime: 'Planned time',
    plannedPlaceholder: 'Empty = run now; a future time = scheduled',
    situation: 'Situation',
    situationPlaceholder: 'Optional: current situation; assembled by the system when empty',
    cancel: 'Cancel',
    submit: 'Trigger'
  },
  kinds: {
    action: 'Action',
    event: 'World event',
    execution: 'Execution'
  },
  statuses: {
    planned: 'Planned',
    executing: 'Executing',
    done: 'Done',
    cancelled: 'Cancelled'
  },
  messages: {
    loadFailed: 'Failed to load',
    selectCharacter: 'Choose a character',
    scheduledCreated: 'Scheduled action plan created',
    triggered: 'Action triggered and executed',
    triggerFailed: 'Failed to trigger',
    regenerateReason: 'Regenerate',
    regenerated: 'Action decision regenerated',
    regenerateFailed: 'Failed to regenerate',
    markConfirm: 'Mark the action as "{status}"?',
    markTitle: 'Mark status',
    statusUpdated: 'Status updated'
  }
}
