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
 * Settings entry bus.
 *
 * Every settings action outside a settings page asks here instead of deciding on its own; the
 * root host picks the surface, so a caller never needs to know whether settings opens as a dialog
 * or as a page. One decision point is also what keeps a third way to reach the same form from
 * appearing every time a feature needs a key configured.
 */
import { ref } from 'vue'

/** Pending request; `seq` makes two requests for the same tab distinguishable. */
export const settingsRequest = ref(null)

/** Bumped when the dialog closes, so hosts can re-check readiness after edits. */
export const settingsClosedTick = ref(0)

let seq = 0

/** Ask for settings at one sub-page; `tab` accepts the rel path or the entry key. */
export function openSettings(tab = 'general') {
  seq += 1
  settingsRequest.value = { tab, seq }
}

/** Drop a handled request so a later mount cannot replay it. */
export function clearSettingsRequest() {
  settingsRequest.value = null
}

/** Raise the closed signal. */
export function notifySettingsClosed() {
  settingsClosedTick.value += 1
}
