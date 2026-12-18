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

import { ref, shallowRef } from 'vue'

/**
 * Module-level singleton holding the right-side context drawer state.
 *
 * A module-level ref rather than a Pinia store because the drawer content is a component instance
 * plus props: not serialisable and never worth persisting, so putting it in Pinia would pollute
 * persistence and devtools. It still has to be globally unique, since only one object's detail is
 * shown at a time, which is exactly what a module-level shallowRef gives.
 */
const contextOpen = ref(false)
const contextMeta = ref({ title: '', subtitle: '', icon: 'ic_public_file' })
const contextView = shallowRef(null)
const contextProps = ref({})

/**
 * Context drawer, the right-hand detail panel.
 *
 * A page in a list plus detail situation no longer builds its own side panel: call
 * openWith(component, props, { title, subtitle, icon }) and the detail appears on the right, with
 * the reference cleared on close so no destroyed component is retained.
 *
 * Different from the domain sidebar, which answers which page to go to: the context drawer shows the
 * detail of the selected object. The two coexist without interfering.
 *
 * Usage:
 * const ctx = useContextDrawer()
 * function showDetail(row) {
 *   ctx.openWith(CharacterDetailPanel, { characterId: row.id }, { title: row.name, icon: 'ic_public_contacts' })
 * }
 */
export function useContextDrawer() {
  /** Open the drawer with the given component mounted */
  function openWith(component, props = {}, meta = {}) {
    contextView.value = component || null
    contextProps.value = props || {}
    contextMeta.value = {
      title: meta.title || '',
      subtitle: meta.subtitle || '',
      icon: meta.icon || 'ic_public_file'
    }
    contextOpen.value = true
  }

  /** Update metadata such as the title while the content stays mounted */
  function updateMeta(meta = {}) {
    contextMeta.value = { ...contextMeta.value, ...meta }
  }

  /** Close and release the component reference, otherwise reactive deps of an unmounted component are retained */
  function close() {
    contextOpen.value = false
    contextView.value = null
    contextProps.value = {}
  }

  return { contextOpen, contextMeta, contextView, contextProps, openWith, updateMeta, close }
}
