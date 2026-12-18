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
    title: 'Prompt templates',
    descProject:
      'Project-level template overrides: resolution order is project override, user override, built-in; Reset removes the project override and falls back one level.',
    descGlobal:
      'Global (user-level) template overrides: projects without a project override fall back to the overrides saved here.'
  },
  alerts: {
    projectTitle: 'Prompt templates are project-scoped and travel in .holzyn packages.',
    projectDesc:
      'Resolution: project override, user override, built-in. Reset removes the project override and falls back one level. Editable templates cover character card generation, dialogue, group chat, world events and action generation. Chinese overrides saved before the rewrite are marked "legacy Chinese template" and can be reset to the English built-in with one click.',
    userTitle: 'Prompt templates are user-level overrides, configured globally outside a project.',
    userDesc:
      'Resolution: project override, user override, built-in. Saving and resetting here changes user-level overrides used by all projects as a fallback. Project overrides live under the corresponding project, Settings, Prompt templates. Chinese overrides saved before the rewrite are marked "legacy Chinese template" and can be reset to the English built-in with one click.'
  },
  table: {
    tabsAria: 'Template categories',
    category: 'Category',
    name: 'Template name',
    code: 'Code',
    version: 'Version',
    source: 'Source',
    actions: 'Actions',
    sourceProject: 'Project override',
    sourceUser: 'User override',
    sourceBuiltin: 'Built-in',
    legacy: 'Legacy Chinese template',
    edit: 'Edit',
    resetLegacy: 'Reset to built-in (English)',
    reset: 'Reset',
    empty: 'No templates in this category.',
    other: 'Other'
  },
  dialog: {
    title: 'Edit prompt template',
    name: 'Name',
    content: 'Content',
    contentPlaceholder: 'Template content; placeholders such as {{world_setting}} {{character_input}} are replaced at render time',
    systemMessage: 'System prompt',
    systemPlaceholder:
      'Optional system prompt stored with the template (for example "Output only strict JSON and no other text"); it is no longer hardcoded',
    placeholders: 'Placeholders',
    saveProjectHint: 'Saving creates a project override for this template and takes effect immediately for this project; Reset falls back to the user override or built-in.',
    saveUserHint: 'Saving creates a user-level override for this template used by all projects as a fallback; Reset falls back to the built-in.',
    cancel: 'Cancel',
    save: 'Save'
  },
  messages: {
    loadFailed: 'Failed to load templates',
    contentRequired: 'Template content is required',
    savedProject: 'Template saved; the project override is active',
    savedUser: 'Template saved; the user-level override is active',
    saveFailed: 'Failed to save',
    resetTitle: 'Confirm reset',
    resetLegacyMessage:
      'Reset "{name}" to the English built-in? The current {scope} is deleted and resolution falls back one level (user override or built-in); if that level is still a legacy Chinese override, reset again.',
    resetMessage: 'Reset "{name}" to the default? The {scope} is deleted and resolution falls back one level.',
    scopeProject: 'project override',
    scopeUser: 'user override',
    resetLegacyDone: 'Reset to the English built-in',
    resetDone: 'Reset to the default'
  }
}
