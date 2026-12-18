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

import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from '@/shared/router'
import '@/shared/styles/fonts.css'
import '@/shared/styles/variables.css'
import '@/shared/styles/global.css'
import { initTheme } from '@/shared/theme'
import { i18n, initI18n } from '@/i18n'
import { installDocumentTitles } from '@/shared/router/titles'
import { installElementLocale } from '@/i18n/element'
import { installDesktopLocaleSync } from '@/i18n/desktop'
import HIcon from '@/shared/components/HIcon.vue'

// Theme first: applying the persisted light/dark mode before mount avoids a flash.
initTheme()

/**
 * Boot sequence.
 *
 * The locale is resolved before mount because two things depend on it: the
 * Element Plus pack and the document language attribute. Mounting first would
 * render one frame in the wrong language whenever the desktop shell and the
 * renderer disagree.
 */
async function bootstrap() {
  await initI18n()

  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  app.use(i18n)
  // No locale option here: the pack is provided below and refreshed on every
  // switch, which is also what imperative helpers such as ElMessageBox read.
  app.use(ElementPlus)
  installElementLocale(app)
  installDesktopLocaleSync()
  installDocumentTitles(router)
  app.component('HIcon', HIcon)
  app.mount('#app')
}

bootstrap()

// Font diagnostics: call window.__holzynFontStatus() from the console.
// Fonts are unicode-range shards (4 weights x 18 slices), so a false entry for a
// weight usually means no glyph from that slice has been used yet, not that the
// font is broken. Check the network panel for harmonyos-sc-<weight>-<slice>.woff2.
window.__holzynFontStatus = () => {
  const weights = [
    { weight: 400, file: 'harmonyos-sc-400-*.woff2' },
    { weight: 500, file: 'harmonyos-sc-500-*.woff2' },
    { weight: 700, file: 'harmonyos-sc-700-*.woff2' },
    { weight: 900, file: 'harmonyos-sc-900-*.woff2' }
  ]
  return weights.map((w) => ({
    weight: w.weight,
    file: w.file,
    loaded: document.fonts.check(`${w.weight} 16px "HarmonyOS Sans SC"`, '中文字体')
  }))
}
