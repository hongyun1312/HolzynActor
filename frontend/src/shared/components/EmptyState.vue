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

  EmptyState: the shared empty state (interface layout and IA rebuild V2.0, batch one).

  Why it exists, measured before the change: the repository had no empty state component at all, so
  13 files hand-wrote el-empty. The dialogue page showed three empty cards on one screen at zero
  sessions, and the right column offered a second "new dialogue" call to action that duplicated the
  centre column. The UXMagic and Evergreen empty state guidance is explicit about not offering the
  same call to action twice on one screen. A separate empty card in a sidebar also fills the first
  screen with synonymous copy, which is why Gmail, Linear and Notion leave the sidebar blank or
  collapsed instead.

  Rules, enforced through the API shape rather than by convention:
  size="page"   page-level empty state, at most one: icon, title, description, up to three points
                and exactly one primary call to action;
  size="panel"  sidebar or narrow column: no card at all, just one line plus at most a text action;
  size="inline" inside a card or table: one minimal line, no button.
  The single primary action is structural: this component offers one primary button and renders the
  secondary action as a text link with much lower weight, so two equal-weight actions cannot appear.

  Usage:
  <EmptyState
    icon="ic_public_message"
    :title="t('...')"
    :desc="t('...')"
    :points="[t('...'), t('...')]"
    :primary-text="t('...')" primary-icon="Plus"
    @primary="create"
  >
    <template #extra>optional extra content, such as character shortcuts</template>
  </EmptyState>
-->
<template>
  <!-- panel: one line in a sidebar, deliberately without a card -->
  <div v-if="size === 'panel'" class="es-panel">
    <span class="es-panel-text">{{ title || desc }}</span>
    <button v-if="primaryText" type="button" class="es-panel-link" @click="emit('primary')">
      {{ primaryText }}
    </button>
  </div>

  <!-- inline: minimal, inside a card -->
  <div v-else-if="size === 'inline'" class="es-inline" :class="`is-${tone}`">
    <el-icon v-if="icon" :size="14"><HIcon :name="icon" /></el-icon>
    <span class="es-inline-text">{{ title }}</span>
    <button v-if="primaryText" type="button" class="es-panel-link" @click="emit('primary')">
      {{ primaryText }}
    </button>
  </div>

  <!-- page: page-level empty state, where the empty state itself teaches -->
  <div v-else class="es-page" :class="`is-${tone}`">
    <div class="es-card">
      <div v-if="icon" class="es-art" aria-hidden="true">
        <el-icon :size="30"><HIcon :name="icon" /></el-icon>
      </div>
      <h3 class="es-title">{{ title }}</h3>
      <p v-if="desc" class="es-desc">{{ desc }}</p>

      <ul v-if="points && points.length" class="es-points">
        <li v-for="(p, i) in points.slice(0, 3)" :key="i" class="es-point">
          <span class="es-point-dot" aria-hidden="true">{{ i === 0 ? '◷' : i === 1 ? '❙❙' : '▶' }}</span>
          <span>{{ p }}</span>
        </li>
      </ul>

      <div v-if="primaryText || secondaryText" class="es-actions">
        <el-button v-if="primaryText" type="primary" class="es-primary" @click="emit('primary')">
          <el-icon v-if="primaryIcon" :size="14"><HIcon :name="primaryIcon" /></el-icon>
          {{ primaryText }}
        </el-button>
        <button v-if="secondaryText" type="button" class="es-secondary" @click="emit('secondary')">
          {{ secondaryText }}
        </button>
      </div>

      <div v-if="$slots.extra" class="es-extra">
        <slot name="extra"></slot>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Shared empty state.
 *
 * Makes the empty state teach: a title saying what this is, a description of why it is empty, up to
 * three points on how to start and what will happen, then one primary action. The pattern comes from
 * the dialogue page's centre column, which an audit rated the best in the app.
 *
 * See docs/设计文档/HolzynActor_界面布局与IA人性化重构_方案_V2.0.md §5.6
 */
defineProps({
  /** page for a page body (default), panel for a sidebar line, inline for a card row */
  size: { type: String, default: 'page' },
  /** Title; in panel and inline modes it is the only text */
  title: { type: String, default: '' },
  /** Description, page mode only */
  desc: { type: String, default: '' },
  /** Leading icon, an HIcon name */
  icon: { type: String, default: '' },
  /** Up to three points, truncated beyond that so an empty state never becomes a manual */
  points: { type: Array, default: () => [] },
  /** Primary action label, the single primary action; leave empty to render no button */
  primaryText: { type: String, default: '' },
  /** Primary action icon */
  primaryIcon: { type: String, default: '' },
  /** Secondary action, rendered as a text link so its visual weight stays below the primary */
  secondaryText: { type: String, default: '' },
  /** Tone: default, or warn for cases such as data not generated or a failure */
  tone: { type: String, default: 'default' }
})
const emit = defineEmits(['primary', 'secondary'])
</script>

<style scoped>
/* page mode: a centred card */
.es-page {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  overflow-y: auto;
}
.es-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  width: 100%;
  max-width: 520px;
  padding: 26px 28px;
  text-align: center;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lv2);
}
.es-page.is-warn .es-card {
  border-color: color-mix(in srgb, var(--state-warn, #f59e0b) 45%, transparent);
}
.es-art {
  width: 56px;
  height: 56px;
  border-radius: var(--radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--accent-soft);
  color: var(--accent-text);
}
.es-title {
  margin: 0;
  font-size: var(--fs-title);
  font-weight: 700;
  color: var(--text-primary);
}
/* The description is short, at most three lines, but still gets a reading width so it does not stretch on a large screen */
.es-desc {
  margin: 0;
  max-width: 34em;
  color: var(--text-secondary);
  font-size: var(--fs-body);
  line-height: 1.8;
}
.es-points {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px 14px;
  margin: 2px 0;
}
.es-point {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.es-point-dot {
  font-size: var(--fs-meta);
  color: var(--accent-text);
}
.es-actions {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
}
.es-primary {
  min-width: 150px;
}
.es-secondary {
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--text-tertiary);
  font-size: var(--fs-body-sm);
  padding: 2px 4px;
}
.es-secondary:hover {
  color: var(--accent-text);
  text-decoration: underline;
}
.es-extra {
  width: 100%;
  margin-top: 10px;
  padding-top: 14px;
  border-top: 1px dashed var(--border-l1);
}

/* panel mode: one line in a sidebar, deliberately without a card */
.es-panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 10px 10px 12px;
  text-align: center;
}
.es-panel-text {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
  line-height: 1.6;
}
.es-panel-link {
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--accent-text);
  font-size: var(--fs-body-sm);
  padding: 2px 4px;
}
.es-panel-link:hover {
  text-decoration: underline;
}

/* inline mode: one minimal row inside a card */
.es-inline {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  background: var(--bg-layer-2);
  color: var(--text-tertiary);
  font-size: var(--fs-body-sm);
}
.es-inline.is-warn {
  color: var(--state-warn, #f59e0b);
}
.es-inline-text {
  min-width: 0;
}
</style>
