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
  <el-drawer
    :model-value="modelValue"
    size="560px"
    :with-header="false"
    class="cz-drawer"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="cz-head">
      <div>
        <div class="cz-eyebrow">WORLD CAUSALITY</div>
        <h2 class="cz-title">{{ t('causality.title') }}</h2>
      </div>
      <el-button text size="small" @click="$emit('update:modelValue', false)">{{ t('causality.close') }}</el-button>
    </div>

    <div v-if="loading" class="cz-state">{{ t('causality.loading') }}</div>
    <div v-else-if="error" class="cz-state is-error">
      <div>{{ error }}</div>
      <el-button size="small" text type="primary" @click="reload">{{ t('causality.retry') }}</el-button>
    </div>

    <template v-else-if="data && data.event">
      <!-- Current event -->
      <section class="cz-current">
        <div class="cz-row">
          <el-tag size="small" effect="plain">{{ kindLabel(data.event.kind) }}</el-tag>
          <span class="cz-time">{{ eventTime(data.event) }}</span>
          <el-tag v-if="data.event.importance != null" size="small" effect="light" :type="impTag(data.event.importance)">
            {{ t('causality.importance', { value: data.event.importance }) }}
          </el-tag>
        </div>
        <h3 class="cz-current-title">{{ data.event.title || t('causality.untitled') }}</h3>
        <p v-if="data.event.content" class="cz-current-text">{{ data.event.content }}</p>
        <div class="cz-meta">
          <span v-if="data.event.locationName">{{ t('causality.location', { value: data.event.locationName }) }}</span>
          <span v-if="data.event.source">{{ t('causality.source', { value: data.event.source }) }}</span>
          <span class="cz-mono">#{{ data.event.id }}</span>
        </div>
      </section>

      <el-alert v-if="data.cycle" type="warning" :closable="false" show-icon
        :title="t('causality.cycleAlert')" class="cz-alert" />

      <!-- Ancestor chain -->
      <section class="cz-section">
        <div class="cz-section-title">
          {{ t('causality.ancestors.title') }}
          <span class="cz-dim">{{ t('causality.ancestors.count', { count: data.ancestors?.length || 0 }) }}</span>
        </div>
        <div v-if="!data.ancestors?.length" class="cz-empty">{{ t('causality.ancestors.empty') }}</div>
        <ol v-else class="cz-chain">
          <li v-for="a in data.ancestors" :key="a.id" class="cz-node" @click="openEvent(a.id)">
            <span class="cz-node-dot"></span>
            <div class="cz-node-body">
              <div class="cz-node-top">
                <el-tag size="small" effect="plain">{{ kindLabel(a.kind) }}</el-tag>
                <span class="cz-time">{{ eventTime(a) }}</span>
              </div>
              <div class="cz-node-title">{{ a.title || t('causality.untitled') }}</div>
              <div v-if="a.content" class="cz-node-text">{{ a.content }}</div>
            </div>
            <span class="cz-arrow">→</span>
          </li>
        </ol>
        <div v-if="data.truncatedUp" class="cz-note">{{ t('causality.ancestors.truncated') }}</div>
      </section>

      <!-- Direct consequences -->
      <section class="cz-section">
        <div class="cz-section-title">
          {{ t('causality.children.title') }}
          <span class="cz-dim">{{ t('causality.children.count', { count: data.children?.length || 0 }) }}</span>
        </div>
        <div v-if="!data.children?.length" class="cz-empty">{{ t('causality.children.empty') }}</div>
        <div v-else class="cz-children">
          <button v-for="c in data.children" :key="c.id" type="button" class="cz-child" @click="openEvent(c.id)">
            <span class="cz-child-main">
              <el-tag size="small" effect="plain">{{ kindLabel(c.kind) }}</el-tag>
              <span class="cz-child-title">{{ c.title || t('causality.untitled') }}</span>
            </span>
            <span class="cz-child-sub">{{ eventTime(c) }}<template v-if="c.locationName"> · {{ c.locationName }}</template></span>
          </button>
        </div>
        <div v-if="data.truncatedDown" class="cz-note">{{ t('causality.children.truncated') }}</div>
      </section>

      <div class="cz-foot">
        {{ t('causality.foot') }}
      </div>
    </template>
  </el-drawer>
</template>

<script setup>
/**
 * Read-only causality drawer. Opening an event loads it with its ancestor chain and one level of
 * direct children; clicking a node loads that event in turn. Broken links and cycles are reported
 * as returned by the backend.
 */
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { fetchEventCausality } from '@/shared/api/world'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  projectId: { type: Number, required: true },
  eventId: { type: [Number, String], default: null }
})
defineEmits(['update:modelValue'])
const { t } = useI18n()

const loading = ref(false)
const error = ref('')
const data = ref(null)
let seq = 0

watch(() => [props.modelValue, props.eventId], ([open, id]) => {
  if (open && id != null) load(Number(id))
}, { immediate: true })

function reload() {
  if (props.eventId != null) load(Number(props.eventId))
}

async function load(id) {
  const token = ++seq
  loading.value = true
  error.value = ''
  try {
    const res = await fetchEventCausality(props.projectId, id, { upDepth: 6, childLimit: 20 })
    if (token !== seq) return
    data.value = res
  } catch (e) {
    if (token !== seq) return
    data.value = null
    error.value = e?.message || t('causality.loadFailed')
  } finally {
    if (token === seq) loading.value = false
  }
}

function openEvent(id) {
  if (id != null) load(Number(id))
}

const KIND_KEYS = {
  action: 'action',
  dialog: 'dialog',
  fact: 'fact',
  world_frame: 'worldFrame',
  weather: 'weather',
  relation: 'relation',
  roleplay: 'roleplay',
  event: 'event',
  world: 'world',
  birth: 'birth',
  death: 'death',
  evolution: 'evolution',
  crowd: 'crowd',
  memory: 'memory'
}
function kindLabel(kind) {
  const key = KIND_KEYS[kind]
  return key ? t(`causality.kinds.${key}`) : kind || t('causality.kinds.fallback')
}
function impTag(i) { return i >= 4 ? 'danger' : i === 3 ? 'warning' : 'info' }
function eventTime(e) {
  if (!e) return '—'
  if (e.gameTimeText) return e.gameTimeText
  if (e.gameHour != null) {
    const day = Math.floor(Number(e.gameHour) / 24) + 1
    return `${t('common.clock.elapsedDay', { day })} ${String(Number(e.gameHour) % 24).padStart(2, '0')}:00`
  }
  return '—'
}
</script>

<style scoped>
.cz-drawer :deep(.el-drawer__body) { padding: 0; overflow-y: auto; }
.cz-head {
  display: flex; align-items: flex-start; justify-content: space-between; gap: 12px;
  padding: 20px 22px 14px; border-bottom: 1px solid var(--border-l1, #e5e7eb);
  position: sticky; top: 0; z-index: 2; background: var(--bg-layer-1, #fff);
}
.cz-eyebrow { font-size: var(--fs-caption); letter-spacing: .16em; color: var(--text-tertiary, #9ca3af); }
.cz-title { margin: 4px 0 0; font-size: var(--fs-title); font-weight: 700; color: var(--text-primary, #111827); }
.cz-state { padding: 48px 22px; text-align: center; color: var(--text-secondary, #6b7280); font-size: var(--fs-body-sm); }
.cz-state.is-error { color: var(--state-danger, #dc2626); display: flex; flex-direction: column; gap: 8px; align-items: center; }
.cz-current { margin: 18px 22px 0; padding: 14px 16px; border: 1px solid var(--border-l1, #e5e7eb); border-radius: var(--radius-md); background: var(--bg-layer-1, #fff); }
.cz-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.cz-time { font-size: var(--fs-caption); color: var(--text-tertiary, #9ca3af); font-variant-numeric: tabular-nums; }
.cz-current-title { margin: 10px 0 6px; font-size: var(--fs-subtitle); line-height: 1.45; color: var(--text-primary, #111827); }
.cz-current-text { margin: 0; font-size: var(--fs-body-sm); line-height: 1.65; color: var(--text-regular, #374151); }
.cz-meta { display: flex; gap: 12px; flex-wrap: wrap; margin-top: 8px; font-size: var(--fs-meta); color: var(--text-secondary, #6b7280); }
.cz-mono { font-family: ui-monospace, Consolas, monospace; }
.cz-alert { margin: 12px 22px 0; }
.cz-section { margin: 20px 22px 0; }
.cz-section-title { display: flex; align-items: baseline; gap: 8px; font-size: var(--fs-body-sm); font-weight: 700; color: var(--text-primary, #111827); margin-bottom: 8px; }
.cz-dim { font-size: var(--fs-caption); font-weight: 400; color: var(--text-tertiary, #9ca3af); }
.cz-empty { font-size: var(--fs-meta); color: var(--text-tertiary, #9ca3af); padding: 8px 0; }
.cz-chain { list-style: none; margin: 0; padding: 0; }
.cz-node { position: relative; display: flex; gap: 10px; padding: 8px 8px 8px 0; border-radius: var(--radius-sm); cursor: pointer; }
.cz-node:hover, .cz-child:hover { background: var(--bg-hover, #f9fafb); }
.cz-node-dot { width: 7px; height: 7px; margin-top: 7px; border-radius: var(--radius-circle); background: var(--color-primary, #2563eb); flex: none; }
.cz-node-body { flex: 1; min-width: 0; }
.cz-node-top { display: flex; align-items: center; gap: 8px; }
.cz-node-title { margin-top: 4px; font-size: var(--fs-body-sm); line-height: 1.5; color: var(--text-primary, #111827); }
.cz-node-text { margin-top: 2px; font-size: var(--fs-meta); line-height: 1.55; color: var(--text-secondary, #6b7280); }
.cz-arrow { align-self: center; color: var(--text-tertiary, #9ca3af); font-size: var(--fs-body-sm); }
.cz-note { margin-top: 8px; font-size: var(--fs-meta); line-height: 1.55; color: var(--state-warn, #d97706); }
.cz-children { display: flex; flex-direction: column; gap: 4px; }
.cz-child { display: flex; flex-direction: column; align-items: flex-start; gap: 3px; width: 100%; padding: 8px 10px; border: 0; border-radius: var(--radius-sm); background: transparent; text-align: left; cursor: pointer; }
.cz-child-main { display: flex; align-items: center; gap: 8px; max-width: 100%; }
.cz-child-title { font-size: var(--fs-body-sm); color: var(--text-primary, #111827); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cz-child-sub { font-size: var(--fs-caption); color: var(--text-tertiary, #9ca3af); }
.cz-foot { margin: 22px; padding-top: 12px; border-top: 1px dashed var(--border-l1, #e5e7eb); font-size: var(--fs-caption); line-height: 1.6; color: var(--text-tertiary, #9ca3af); }
</style>
