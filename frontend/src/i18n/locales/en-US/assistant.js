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
    title: 'Project AI assistant',
    resize: 'Drag to resize',
    newSession: 'New conversation',
    collapse: 'Collapse (Esc)'
  },
  session: {
    new: 'New conversation',
    factSuffix: ' · Fact',
    defaultModeTitle: 'Default mode: {mode}',
    modeFact: 'Strict fact',
    modeNarrative: 'Narrative',
    fact: 'Fact',
    narrative: 'Narrative',
    confirmGranularity: 'Intervention confirmation level',
    standard: 'Standard',
    strict: 'Strict',
    trust: 'Trusted execution'
  },
  panel: {
    placeholder: 'Ask about the world, characters or project… (Enter sends, Shift+Enter adds a line)',
    send: 'Send',
    stop: 'Stop'
  },
  message: {
    thinking: 'Thinking…',
    sources: 'Sources ({count})',
    emptyIntro: 'I am your world guide assistant. Try asking:',
    example1: '“What is a character doing right now?”',
    example2: '“What happened in the town recently?”',
    example3: '“Introduce this world / how do I use this project?”',
    example4: '“Why did a character make that decision?” (runtime observation)',
    example5: '“Change the weather to rain” (intervention, needs confirmation)'
  },
  card: {
    fallback: 'Data',
    types: {
      world: 'World overview',
      character: 'Character',
      location: 'Location',
      macro: 'Macro',
      event: 'Event',
      guide: 'Feature guide',
      trace: 'Decision chain',
      stats: 'AI call statistics',
      result: 'Intervention result'
    }
  },
  confirm: {
    type: 'Intervention confirmation',
    worldIntervention: 'World intervention',
    riskLow: 'Low',
    riskHigh: 'High',
    riskSuffix: ' risk',
    operation: 'Operation',
    impact: 'Impact',
    editTitle: 'Edit the operation and execute',
    weather: 'Weather',
    weatherOptions: {
      sunny: 'Sunny',
      rain: 'Rain',
      snow: 'Snow',
      overcast: 'Overcast'
    },
    object: 'Target',
    talkPlaceholder: 'Message content (required)',
    actionPlaceholder: 'Trigger reason (optional)',
    eventTitlePlaceholder: 'Event title (optional)',
    eventPlaceholder: 'Event content (required)',
    clockAdvance: 'Manually advance the world one round',
    clockRate: 'Speed multiplier',
    clockRatePlaceholder: 'Keep current value',
    paused: 'Pause',
    keepValue: 'Keep current value',
    pause: 'Pause advancement',
    resume: 'Resume advancement',
    persistent: 'Persistent',
    persistentOn: 'Enable persistent running',
    persistentOff: 'Disable persistent running',
    applyEdit: 'Apply and execute',
    collapse: 'Collapse',
    confirmButton: 'Confirm and execute',
    revise: 'Edit then execute',
    cancel: 'Cancel',
    completed: 'Completed'
  },
  history: {
    handled: 'This intervention was already handled (history message)',
    fieldDetail: 'Operation details',
    fieldImpact: 'Impact scope',
    fieldRisk: 'Risk level',
    riskHigh: 'High',
    titlePrefix: 'Intervention confirmation',
    worldIntervention: 'World intervention'
  },
  messages: {
    sessionLoadFailed: 'Failed to load conversations',
    newSessionFailed: 'Failed to create a conversation',
    messageLoadFailed: 'Failed to load messages',
    answerFailed: 'Failed to generate an answer',
    confirmModeFailed: 'Failed to update the confirmation level',
    interventionFailed: 'Intervention failed',
    executed: 'Executed',
    cancelFailed: 'Cancellation failed',
    canceled: 'Canceled',
    reviseInvalidParams: 'Edit-and-execute failed (invalid parameters)',
    reviseFailed: 'Edit-and-execute failed'
  },
  launcher: {
    title: 'Project AI assistant (Ctrl+Shift+A)'
  }
}
