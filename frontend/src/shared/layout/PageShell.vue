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

  PageShell: the shared page skeleton.

  The content column has exactly one width for the whole app, --content-max-w in variables.css.
  Pages used to pick a tier here (720 / 1200 / 1440 / none) and that is what made the right edge
  jump between pages, so the tiers are gone: every value now resolves to the same column. The
  `width` prop is still accepted because existing callers pass it, and `fullbleed` still means
  "draw edge to edge" for canvas pages, which are the only documented exception.

  Horizontal padding comes from the shell's .shell-content (--content-pad-x, 18/24/28 by density),
  so this component only handles width, centring and vertical rhythm, and there is never a second
  source of padding.

  Usage:
  <PageShell width="content" title="World detail" desc="Read-only full text" icon="ic_public_file">
    <template #actions><el-button>Edit</el-button></template>
    ...page content...
  </PageShell>

  For width only with a hand-written header (the page already uses PageHeader), omit title and the
  header slot will not render. For a full-height non-scrolling page, use fill on its own.
-->
<template>
  <div class="page-shell" :class="[`is-${width}`, { 'is-fill': fill }]" :data-page-width="width">
    <!-- Header renders only when a title is passed or the #header slot is used, so it never duplicates a page's own PageHeader -->
    <template v-if="hasHeader">
      <slot name="header">
        <PageHeader :title="title" :desc="desc" :icon="icon">
          <template v-if="$slots.actions" #actions><slot name="actions"></slot></template>
        </PageHeader>
      </slot>
    </template>

    <!-- Page body: the single content column carrying width and vertical rhythm -->
    <div class="ps-body">
      <slot></slot>
    </div>
  </div>
</template>

<script setup>
/**
 * Shared page skeleton.
 *
 * Does three things: centres the single content column, gives it the one shared width, and
 * provides an unbroken full-height chain so pages can drop their calc(100vh - Npx) heights.
 *
 * See docs/设计文档/HolzynActor_前端界面体验重构_设计文档_V1.0.md §4.2
 */
import { computed, useSlots } from 'vue'
import PageHeader from './PageHeader.vue'

const props = defineProps({
  /** Legacy tier name; every value except fullbleed resolves to the one content width */
  width: { type: String, default: 'content' },
  /** Header title; without one no header renders */
  title: { type: String, default: '' },
  /** Header description */
  desc: { type: String, default: '' },
  /** Header leading icon */
  icon: { type: String, default: '' },
  /**
   * Make the skeleton a full-height non-scrolling container, for pages that scroll or draw inside
   * themselves. Independent of width, so it can be used on its own.
   */
  fill: { type: Boolean, default: false }
})

const slots = useSlots()
const hasHeader = computed(() => !!props.title || !!slots.header)
</script>

<style scoped>
/* Skeleton: full-height column with a centred content column */
.page-shell {
  display: flex;
  flex-direction: column;
  gap: var(--content-gap, 16px);
  width: 100%;
  min-width: 0;
}

/* Width and centring: --content-max-w is the only output, which keeps older pages working */
.page-shell > .ps-body,
.page-shell > :deep(.page-header) {
  width: 100%;
  max-width: var(--content-max-w, var(--page-w-wide, 1440px));
  margin: 0 auto;
  min-width: 0;
}

/* The body carries the vertical rhythm, so a page never writes its own gap */
.page-shell > .ps-body {
  display: flex;
  flex-direction: column;
  gap: var(--content-gap, 16px);
  min-height: 0;
}

/* Only full bleed escapes the column; the is-form / is-content / is-wide classes stay on the root
   element so existing selectors and tests keep matching, but they no longer change the width. */
.is-fullbleed {
  --content-max-w: none;
}

/* Full-height mode gives inner content a definite height, replacing calc(100vh - Npx) */
.page-shell.is-fill {
  height: 100%;
  min-height: 0;
}
.page-shell.is-fill > .ps-body {
  flex: 1;
}

/* A full-bleed page is usually full height as well */
.is-fullbleed {
  height: 100%;
  min-height: 0;
}
.is-fullbleed > .ps-body {
  flex: 1;
}
</style>
