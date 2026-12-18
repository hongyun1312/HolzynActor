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
 * Desktop shell locale sync.
 *
 * The renderer owns the switch, but the native shell renders the splash screen and
 * the tray before any window exists, so it must be told explicitly. The main
 * process is authoritative at boot; this direction only mirrors later changes.
 */

import { onLocaleChange } from './index'

/**
 * Push locale changes to the desktop main process.
 *
 * No-op in a browser. Failures are swallowed on purpose: a missing IPC handler
 * must not break language switching inside the page.
 */
export function installDesktopLocaleSync() {
  const bridge = typeof window !== 'undefined' ? window.holzynDesktop?.i18n : null
  if (!bridge?.setLocale) return () => {}
  return onLocaleChange((code) => {
    Promise.resolve(bridge.setLocale(code)).catch(() => {
      /* Older desktop builds may not expose this channel yet. */
    })
  })
}
