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

  PageHeader: the shared page header (interface layout rebuild V1.0, batch two).

  Why it exists: .page-header, .page-title and .page-desc were each redefined in scoped styles across
  11 files with different sizes (1.3rem, 1.25rem, 1.15rem), spacing and alignment, and every new page
  copied them again. The styles now live as global classes in styles/global.css and this component
  only owns structure and slots, so pages never write header styles.

  Usage:
  <PageHeader title="World detail" desc="Read-only full text" icon="ic_public_file">
    <template #actions><el-button>Edit</el-button></template>
  </PageHeader>

  To append a tag (version or source marker) to the title, override it with the default slot:
  <PageHeader><template #default>Name <el-tag>v1</el-tag></template></PageHeader>
-->
<template>
  <header class="page-header" :class="size === 'sm' ? 'is-sm' : ''">
    <div class="ph-main">
      <h2 class="page-title">
        <el-icon v-if="icon" class="ph-icon" :size="18"><HIcon :name="icon" /></el-icon>
        <slot>{{ title }}</slot>
      </h2>
      <p v-if="desc || $slots.desc" class="page-desc">
        <slot name="desc">{{ desc }}</slot>
      </p>
    </div>
    <div v-if="$slots.actions" class="page-actions">
      <slot name="actions"></slot>
    </div>
  </header>
</template>

<script setup>
/**
 * Shared page header.
 *
 * Owns structure and slots only; every visual rule comes from the global classes .page-header,
 * .page-title, .page-desc and .page-actions, so restyling all headers touches global.css once.
 * HIcon is registered globally in main.js like everywhere else, so it is not imported here.
 */
defineProps({
  /** Title text; use the default slot when the title needs inline tags */
  title: { type: String, default: '' },
  /** Subtitle or description text */
  desc: { type: String, default: '' },
  /** Optional leading icon, a Harmony icon name or a mapped Element name */
  icon: { type: String, default: '' },
  /** md for a page-level header (default), sm for a sub-panel header inside a page */
  size: { type: String, default: 'md' }
})
</script>

<style scoped>
.ph-main {
  min-width: 0;
}
.ph-icon {
  margin-right: 6px;
  vertical-align: -2px;
  color: var(--text-secondary);
}
</style>
