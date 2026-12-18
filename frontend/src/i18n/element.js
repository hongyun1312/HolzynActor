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
 * Element Plus locale bridge.
 *
 * Two channels are needed. Components inside `el-config-provider` follow the
 * provided value reactively, but imperative helpers such as ElMessageBox read a
 * module level snapshot that is only written when `provideGlobalConfig` runs.
 * Re-running it on every switch is what keeps dialog buttons in the new language.
 */

import { computed } from 'vue'
import { provideGlobalConfig } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import en from 'element-plus/es/locale/lang/en'
import { currentLocale, onLocaleChange } from './index'

/** Element Plus packs, keyed by our locale codes. */
const ELEMENT_LOCALES = {
  'zh-CN': zhCn,
  'en-US': en
}

/** Reactive pack for the root `el-config-provider`. */
export const elementLocale = computed(() => ELEMENT_LOCALES[currentLocale()] || zhCn)

/**
 * Install the imperative channel.
 *
 * `global = true` forces the snapshot refresh; without it the first locale would
 * stick for ElMessageBox even though the visible tree switched correctly.
 */
export function installElementLocale(app) {
  const apply = () => provideGlobalConfig({ locale: elementLocale.value }, app, true)
  apply()
  return onLocaleChange(apply)
}
