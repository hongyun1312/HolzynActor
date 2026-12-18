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
 * Simplified Chinese message catalog.
 *
 * Namespaces are merged into one tree because vue-i18n resolves dotted keys
 * against a single message object. Adding a namespace means adding one import
 * here and the matching file in en-US.
 */
import common from './common.js'
import nav from './nav.js'
import shell from './shell.js'
import route from './route.js'
import backend from './backend.js'
import account from './account.js'
import settings from './settings.js'
import gallery from './gallery.js'
import init from './init.js'
import world from './world.js'
import narrative from './narrative.js'
import dialogue from './dialogue.js'
import home from './home.js'
import character from './character.js'
import chat from './chat.js'
import assistant from './assistant.js'
import worldDetail from './worldDetail.js'
import worldMemory from './worldMemory.js'
import knowledge from './knowledge.js'
import archive from './archive.js'
import shared from './shared.js'
import firstRunGuide from './firstRunGuide.js'
import updateSettings from './updateSettings.js'
import decisionModel from './decisionModel.js'
import playerProfile from './playerProfile.js'
import promptSettings from './promptSettings.js'
import usageSettings from './usageSettings.js'
import actionTimeline from './actionTimeline.js'
import dashboard from './dashboard.js'
import causality from './causality.js'
import tutorial from './tutorial.js'
import lineage from './lineage.js'
import observe from './observe.js'
import crowd from './crowd.js'

export default {
  common,
  nav,
  shell,
  route,
  backend,
  account,
  settings,
  gallery,
  init,
  world,
  narrative,
  dialogue,
  home,
  character,
  chat,
  assistant,
  worldDetail,
  worldMemory,
  knowledge,
  archive,
  shared,
  firstRunGuide,
  updateSettings,
  decisionModel,
  playerProfile,
  promptSettings,
  usageSettings,
  actionTimeline,
  dashboard,
  causality,
  tutorial,
  lineage,
  observe,
  crowd
}
