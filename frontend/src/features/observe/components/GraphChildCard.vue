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
  <!-- Related-object pane; data is fetched by the page and passed in through props. -->
  <div class="gc" :data-child-kind="target?.kind || ''">
    <div v-loading="loading" class="gc-body">
      <div class="gc-head">
        <span class="gc-title">{{ title }}</span>
        <el-tag v-if="typeText" size="small" effect="plain">{{ typeText }}</el-tag>
      </div>
      <div v-if="!target" class="gc-empty">{{ t('observe.child.emptyHint') }}</div>
      <template v-else>
        <div v-if="metaRows.length" class="gc-meta">
          <div v-for="m in metaRows" :key="m.label" class="gc-meta-row">
            <span class="gc-meta-label">{{ m.label }}</span>
            <span class="gc-meta-value">{{ m.value }}</span>
          </div>
        </div>

        <div class="gc-sections">
          <button
            v-for="s in sections"
            :key="s.key"
            type="button"
            class="gc-sec-btn"
            :class="{ 'is-on': section === s.key }"
            :data-section="s.key"
            @click="setSection(s.key)"
          >{{ s.label }}（{{ s.count }}）</button>
        </div>

        <div v-if="section === 'relations'" class="gc-list">
          <div v-for="(r, i) in relations.slice(0, 12)" :key="'r' + i" class="gc-row">
            <span class="gc-row-main">{{ r.targetName || r.sourceName || '—' }}</span>
            <span class="gc-row-sub">{{
              t('observe.child.relationSummary', { favor: r.favor ?? '—', trust: r.trust ?? '—' })
            }}</span>
          </div>
          <div v-if="!relations.length" class="gc-dim">{{ t('observe.child.noRelations') }}</div>
        </div>

        <div v-else-if="section === 'factions'" class="gc-list">
          <div v-for="(f, i) in factions.slice(0, 12)" :key="'f' + i" class="gc-row">
            <span class="gc-row-main">{{ f.role || t('observe.common.member') }}</span>
            <span class="gc-row-sub">{{
              f.factionId != null ? t('observe.child.factionRef', { id: f.factionId }) : ''
            }}</span>
          </div>
          <div v-if="!factions.length" class="gc-dim">{{ t('observe.child.noFactions') }}</div>
        </div>

        <div v-else class="gc-list">
          <div v-for="(e, i) in events.slice(0, 12)" :key="'e' + i" class="gc-row">
            <el-tag size="small" effect="plain">{{ kindText(e.kind) }}</el-tag>
            <span class="gc-row-main">{{ e.title }}</span>
            <span class="gc-row-sub">{{
              e.gameHour != null ? t('observe.time.dayOnly', { day: Math.floor(e.gameHour / 24) }) : ''
            }}</span>
          </div>
          <div v-if="!events.length" class="gc-dim">{{ t('observe.child.noEvents') }}</div>
        </div>

        <div class="gc-foot">
          <el-button v-if="target.kind === 'character'" size="small" text type="primary" @click="$emit('open-tab', 'characters', target.id)">
            {{ t('observe.common.openInCharacterTab') }}
          </el-button>
          <el-button v-else size="small" text type="primary" @click="$emit('open-tab', 'factions', target.id)">
            {{ t('observe.common.openInFactionTab') }}
          </el-button>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup>
/**
 * Related-object pane for the world graph page.
 *
 * The expanded section lives in the pane context so two side-by-side panes keep
 * independent selections.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { usePanelContext } from '@/shared/layout/usePanelContext'

const { t } = useI18n()

const props = defineProps({
  /** Clicked target `{ kind: 'character'|'faction', id, name }`. */
  target: { type: Object, default: null },
  /** Character view data. */
  characterView: { type: Object, default: null },
  /** Faction view data. */
  factionView: { type: Object, default: null },
  /** Loading state. */
  loading: { type: Boolean, default: false }
})
defineEmits(['open-tab'])

const panel = usePanelContext({ paneKey: 'child', initial: { section: 'relations' } })

/** Active section, kept in the pane context. */
const section = computed(() => panel.state.section || 'relations')

function setSection(key) {
  panel.set('section', key)
}

const character = computed(() => props.characterView?.character || null)
const faction = computed(() => props.factionView?.faction || null)

const title = computed(() => {
  if (!props.target) return t('observe.child.title')
  return props.target.kind === 'character'
    ? (character.value?.name || props.target.name || t('observe.common.character'))
    : (faction.value?.name || props.target.name || t('observe.common.faction'))
})

const typeText = computed(() => {
  if (!props.target) return ''
  if (props.target.kind === 'character') {
    const actorType = character.value?.actorType
    return actorType === 'special'
      ? t('observe.common.specialNpc')
      : (actorType === 'ordinary' ? t('observe.common.commonNpc') : (actorType || t('observe.common.character')))
  }
  return faction.value?.type || t('observe.common.faction')
})

const relations = computed(() => props.characterView?.relations || [])
const factions = computed(() => props.characterView?.factions || [])
const events = computed(() => props.characterView?.events || [])

const metaRows = computed(() => {
  if (!props.target) return []
  if (props.target.kind === 'character') {
    const c = character.value
    const loc = props.characterView?.location
    return [
      { label: t('observe.child.position'), value: loc?.name || '—' },
      { label: t('observe.child.importance'), value: c?.importance ?? '—' },
      { label: t('observe.child.relationCount'), value: relations.value.length },
      { label: t('observe.child.organizations'), value: factions.value.length }
    ]
  }
  const f = faction.value
  return [
    { label: t('observe.common.type'), value: f?.type || '—' },
    { label: t('observe.child.memberCount'), value: props.factionView?.members?.length ?? 0 },
    { label: t('observe.child.orgRelations'), value: props.factionView?.relations?.length ?? 0 }
  ]
})

const sections = computed(() => {
  if (!props.target) return []
  if (props.target.kind === 'character') {
    return [
      { key: 'relations', label: t('observe.child.sections.relations'), count: relations.value.length },
      { key: 'factions', label: t('observe.child.sections.factions'), count: factions.value.length },
      { key: 'events', label: t('observe.child.sections.events'), count: events.value.length }
    ]
  }
  return []
})

/** Event kind label shared with the graph page; unknown kinds stay raw. */
function kindText(kind) {
  const map = {
    relation: 'observe.filterKinds.relation',
    roleplay: 'observe.filterKinds.roleplay',
    action: 'observe.filterKinds.action',
    event: 'observe.filterKinds.event',
    world: 'observe.filterKinds.world'
  }
  return map[kind] ? t(map[kind]) : (kind || t('observe.kinds.fallback'))
}
</script>

<style scoped>
.gc {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
}
.gc-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 0;
}
.gc-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.gc-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.gc-empty {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.7;
}
.gc-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  background: var(--bg-layer-1);
}
.gc-meta-row {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  font-size: var(--fs-meta);
}
.gc-meta-label {
  color: var(--text-secondary);
}
.gc-meta-value {
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.gc-sections {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.gc-sec-btn {
  border: 1px solid var(--border-l1);
  background: transparent;
  color: var(--text-regular);
  border-radius: var(--radius-xs);
  padding: 3px 8px;
  font-size: var(--fs-meta);
  cursor: pointer;
  font-family: inherit;
}
.gc-sec-btn:hover {
  background: var(--bg-hover);
}
.gc-sec-btn.is-on {
  border-color: var(--color-primary, var(--el-color-primary));
  color: var(--color-primary, var(--el-color-primary));
}
.gc-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: min(420px, 46vh);
  overflow-y: auto;
}
.gc-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-meta);
  padding: 3px 0;
  border-bottom: 1px dashed var(--border-l1);
}
.gc-row-main {
  flex: 1;
  min-width: 0;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gc-row-sub {
  color: var(--text-secondary);
  flex: none;
  font-variant-numeric: tabular-nums;
}
.gc-dim {
  font-size: var(--fs-meta);
  color: var(--text-secondary);
}
.gc-foot {
  padding-top: 4px;
  border-top: 1px solid var(--border-l1);
}
</style>
