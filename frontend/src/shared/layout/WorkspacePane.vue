<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <!--
    Panel context boundary. It does one thing: provide an isolated context to this pane's slot
    content so side-by-side panes cannot pollute each other's selection or filters, as described in
    usePanelContext.js. It renders no DOM of its own, a fragment root, so it adds no box and does not
    affect the layout inside the pane.
  -->
  <slot></slot>
</template>

<script setup>
/**
 * Panel context provider, wrapped once around each pane of WorkspaceSplit.
 *
 * Why the layer is needed: slot content is written in the page, but the component instance hierarchy
 * follows the container subtree that renders it, so a context provided here is injectable by the
 * components inside the pane slot, and one instance per pane makes the isolation automatic.
 *
 * Two ways to get a bucket: pass context to share the page's bucket, which suits a selection that
 * drives page loading, or omit it and let the pane build its own from paneKey, which suits a
 * self-contained panel.
 */
import { provideExistingPanelContext, providePanelContext } from './usePanelContext'

const props = defineProps({
  /** Pane key, the context identity */
  paneKey: { type: String, required: true },
  /** Context bucket created by the page; shared when given, otherwise the pane builds its own */
  context: { type: Object, default: null },
  /** Initial UI state for a self-built bucket, such as selection and filters */
  initial: { type: Object, default: () => ({}) }
})

if (props.context) provideExistingPanelContext(props.context)
else providePanelContext(props.paneKey, props.initial)
</script>
