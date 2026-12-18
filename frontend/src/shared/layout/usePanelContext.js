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

import { inject, provide, reactive, computed, unref } from 'vue'

/**
 * Panel context, the isolation unit of a side-by-side workspace.
 *
 * The problem it solves: when the same kind of content appears twice, such as a location list with a
 * location detail next to a character detail, sharing page-level refs for the selected id or the
 * filters means one click changes both panes. A multi-pane workspace has to extract panel context
 * first for that reason.
 *
 * Shape:
 * - providePanelContext is called once in the pane root and provides an isolated reactive bucket.
 * - usePanelContext is called by any descendant and gets this pane's bucket, with state, get and set.
 * - Without a provider it returns an independent temporary bucket instead of throwing, so a pane
 *   component works both inside WorkspaceSplit and standalone, degrading to page-level behaviour.
 *
 * Rule: state holds transient UI state only, such as selection, filters and collapse. Business data
 * stays with the page and arrives through props, so no two panes fetch the same data.
 */

/** Injection key; a Symbol cannot be shadowed by a prop or attribute of the same name */
const PANEL_CTX_KEY = Symbol('holzyn.panelContext')

/**
 * Create a panel context without providing it, for hosts that also read and write the bucket.
 *
 * Use it instead of providePanelContext when the page must drive the pane as well, for example when
 * the list selection triggers page-level loading, because page and pane have to share one bucket: the
 * page creates it and hands it to the pane through WorkspaceSplit's pane.context.
 */
export function createPanelContext(paneKey, initial = {}) {
  const state = reactive({ ...initial })
  return {
    /** Pane key */
    paneKey,
    /** This pane's reactive state bucket */
    state,
    /** Read one key */
    get: (k, fallback = undefined) => (k in state ? state[k] : fallback),
    /** Write one key */
    set: (k, v) => {
      state[k] = v
    },
    /** Merge several keys in one write */
    patch: (obj) => {
      Object.assign(state, obj)
    },
    /** Reset this pane's state */
    reset: () => {
      for (const k of Object.keys(state)) delete state[k]
      Object.assign(state, initial)
    },
    /** Selected object id of this pane, by the activeId convention, or null */
    activeId: computed(() => state.activeId ?? null),
    /** Whether anything is selected */
    hasActive: computed(() => state.activeId != null)
  }
}

/**
 * Provide an already created context to the subtree, paired with createPanelContext.
 *
 * Returns the same context object.
 */
export function provideExistingPanelContext(ctx) {
  provide(PANEL_CTX_KEY, ctx)
  return ctx
}

/**
 * Create and provide a panel context.
 *
 * paneKey identifies the pane for debugging and persistence; initial is the starting state.
 * Returns the context object.
 */
export function providePanelContext(paneKey, initial = {}) {
  return provideExistingPanelContext(createPanelContext(paneKey, initial))
}

/**
 * Read the current panel context.
 *
 * Options carry a fallback paneKey and initial state for the case with no provider.
 * Returns the provided context when there is one, otherwise an independent temporary bucket.
 */
export function usePanelContext(options = {}) {
  const injected = inject(PANEL_CTX_KEY, null)
  if (injected) return injected
  // No provider: hand back an independent bucket rather than throwing, so the component stays reusable
  return providePanelContext(options.paneKey || 'standalone', options.initial || {})
}

/**
 * Convenience accessor that returns only the state bucket.
 */
export function usePanelState(options = {}) {
  return usePanelContext(options).state
}

/**
 * Read a value out of a panel context, for read-only cross-pane observation such as the right pane
 * showing who the left pane selected.
 *
 * Reading across panes is correct because list to detail is a data flow; writing across panes is not,
 * because it reintroduces the one click changes two panes problem.
 */
export function readPanelValue(value) {
  return unref(value)
}
