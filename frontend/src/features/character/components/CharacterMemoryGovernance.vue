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

  Character detail · memory panel / governance layer.

  Read-only diagnostics: archive totals, version chains and tier distribution on one side, the
  foresight, conflict and state-delta logs on the other. Nothing here writes, so it lives apart
  from the editing surface and the memory panel keeps to four layers.
-->
<template>
  <div>
    <div class="memory-card">
      <div class="memory-card-title">{{ t('character.memory.governance.title') }}</div>
      <div v-loading="healthLoading" class="health-grid">
        <div class="health-item">
          <div class="health-label">{{ t('character.memory.governance.archiveTotal') }}</div>
          <div class="health-value mono">{{ health?.archive?.total ?? 0 }}</div>
          <div class="health-sub">{{ t('character.memory.governance.archiveSub', { reasons: reasonSummary(health?.archive?.byReason), restored: health?.archive?.restored ?? 0 }) }}</div>
        </div>
        <div class="health-item">
          <div class="health-label">{{ t('character.memory.governance.versionChains') }}</div>
          <div class="health-value mono">{{ health?.versionChain?.totalVersionChainCount ?? 0 }}</div>
          <div class="health-sub">L2 {{ health?.versionChain?.l2VersionChainCount ?? 0 }} · L3 {{ health?.versionChain?.l3CoreBlockChainCount ?? 0 }}</div>
        </div>
        <div class="health-item">
          <div class="health-label">{{ t('character.memory.governance.tier') }}</div>
          <div class="health-value mono">{{ health?.tier?.l1?.activeCount ?? 0 }} / {{ health?.tier?.l2?.total ?? 0 }} / {{ health?.tier?.l3CoreBlocks ?? 0 }}</div>
          <div class="health-sub">{{ t('character.memory.governance.tierSub', { semantic: health?.tier?.l2?.semantic ?? 0, episodic: health?.tier?.l2?.episodic ?? 0, reflection: health?.tier?.l2?.reflection ?? 0, plan: health?.tier?.l2?.plan ?? 0, summary: health?.tier?.l2?.summary ?? 0 }) }}</div>
        </div>
      </div>
    </div>

    <div class="memory-card">
      <div class="memory-card-title">{{ t('character.memory.governance.decisionTitle') }}</div>
      <div v-loading="dcLoading" class="dc-wrap">
        <div v-if="!foresight.length && !conflicts.length && !deltas.length" class="dc-empty">
          {{ t('character.memory.governance.empty') }}
        </div>
        <!-- Foresight (P1-1) -->
        <div v-if="foresight.length" class="dc-sec">
          <div class="dc-sec-title">{{ t('character.memory.governance.foresight') }}</div>
          <div v-for="f in foresight" :key="f.id" class="dc-item">
            <div class="row-head">
              <el-tag size="small" :type="f.success ? 'success' : 'warning'" effect="plain">{{ f.success ? t('character.memory.governance.hasCandidates') : t('character.memory.governance.noCandidates') }}</el-tag>
              <span class="dc-reason">{{ f.triggerReason }}</span>
              <span class="row-time mono">{{ gameSecondText(f.gameSecond) }}</span>
            </div>
            <div class="row-content">{{ f.finalAction }}</div>
            <div v-if="f.candidatesJson && f.candidatesJson !== '[]'" class="dc-cands">{{ prettyCandidates(f.candidatesJson) }}</div>
          </div>
        </div>
        <!-- Conflict negotiation (P1-3) -->
        <div v-if="conflicts.length" class="dc-sec">
          <div class="dc-sec-title">{{ t('character.memory.governance.conflict') }}</div>
          <div v-for="c in conflicts" :key="c.id" class="dc-item">
            <div class="row-head">
              <el-tag size="small" :type="resolutionTag(c.resolution)" effect="plain">{{ resolutionLabel(c.resolution) }}</el-tag>
              <el-tag size="small" effect="plain" type="info">{{ c.conflictType }}</el-tag>
              <span class="dc-reason">{{ t('character.memory.governance.contesting', { resource: c.resourceName, opponent: c.opponentName }) }}</span>
              <span class="row-time mono">{{ gameSecondText(c.gameSecond) }}</span>
            </div>
            <div class="row-content">{{ c.actionAfter }}</div>
          </div>
        </div>
        <!-- State deltas (P1-2) -->
        <div v-if="deltas.length" class="dc-sec">
          <div class="dc-sec-title">{{ t('character.memory.governance.stateDelta') }}</div>
          <div v-for="d in deltas" :key="d.id" class="dc-item">
            <div class="row-head">
              <span class="dc-reason">plan #{{ d.decisionId }}</span>
              <el-tag v-for="f in (d.changedFields || [])" :key="f" size="small" effect="plain" type="info">{{ f }}</el-tag>
              <span class="row-time mono">{{ gameSecondText(d.gameSecond) }}</span>
            </div>
            <div class="row-content">{{ actionOf(d.changesJson) }}</div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Memory governance layer: three health figures plus the decision-coordination logs.
 *
 * Read-only, so it owns its own loading and exposes `refresh` and `busy` for the panel header.
 * `reloadKey` changes when the parent reloads everything, which is the only way this layer learns
 * about a character switch it did not initiate.
 */
import { computed, ref, watch, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  fetchMemoryHealth, fetchForesightRecords, fetchStateDeltas, fetchConflictRecords
} from '@/shared/api'
import { npcRef } from '@/shared/npcRef'

const { t } = useI18n()

const props = defineProps({
  /** Selected character; null shows nothing */
  character: { type: Object, default: null },
  /** Owning project id */
  projectId: { type: Number, required: true },
  /** Bumped by the parent to force a reload without changing the character */
  reloadKey: { type: Number, default: 0 }
})

const health = ref(null)
const healthLoading = ref(false)
const foresight = ref([])
const conflicts = ref([])
const deltas = ref([])
const dcLoading = ref(false)

/** Header spinner source */
const busy = computed(() => healthLoading.value || dcLoading.value)

async function refresh() {
  await loadHealth()
  await loadDecisionCoord()
}

defineExpose({ refresh, busy })

/** Load archive totals, version chains and tier distribution */
async function loadHealth() {
  if (!props.character) { health.value = null; return }
  healthLoading.value = true
  try {
    const r = await fetchMemoryHealth(props.projectId, { characterRef: npcRef(props.character.id) })
    // The response interceptor unwraps {code,data,message} on success, so r is already the payload.
    // Reading r.data only would leave all three figures at zero even on a 200 response.
    health.value = (r && (r.archive || r.versionChain || r.tier)) ? r : (r?.data || null)
  } catch (_) { health.value = null }
  finally { healthLoading.value = false }
}

/** Load foresight, conflict and state-delta records for the current character */
async function loadDecisionCoord() {
  if (!props.character) { foresight.value = []; conflicts.value = []; deltas.value = []; return }
  dcLoading.value = true
  const ref = npcRef(props.character.id)
  try {
    const [f, c, d] = await Promise.all([
      fetchForesightRecords(props.projectId, { npcRef: ref, limit: 20 }),
      fetchConflictRecords(props.projectId, { npcRef: ref, limit: 20 }),
      fetchStateDeltas(props.projectId, { npcRef: ref, limit: 20 })
    ])
    foresight.value = Array.isArray(f) ? f : (f?.data || [])
    conflicts.value = Array.isArray(c) ? c : (c?.data || [])
    deltas.value = Array.isArray(d) ? d : (d?.data || [])
  } catch (_) { foresight.value = []; conflicts.value = []; deltas.value = [] }
  finally { dcLoading.value = false }
}

/** Archive reason breakdown (age / superseded / downgraded / evicted / manual) */
function reasonSummary(byReason) {
  if (!byReason || Object.keys(byReason).length === 0) return '-'
  return Object.entries(byReason).map(([k, v]) => `${k}:${v}`).join(' · ')
}

/** Localized conflict resolution label. */
function resolutionLabel(r) {
  const key = { takeover: 'resolutionTakeover', negotiated: 'resolutionNegotiated', fallback_wait: 'resolutionWait' }[r]
  return key ? t(`character.memory.governance.${key}`) : r || '—'
}

/** Conflict resolution code to tag colour */
function resolutionTag(r) {
  return { takeover: 'danger', negotiated: 'warning', fallback_wait: 'info' }[r] || 'info'
}

/** Foresight candidate JSON to numbered "action → consequence" lines */
function prettyCandidates(json) {
  try {
    const arr = JSON.parse(json || '[]')
    if (!Array.isArray(arr)) return ''
    return arr.map((c, i) => `${i + 1}. ${c.action || ''}${c.consequence ? ' → ' + c.consequence : ''}`).join('\n')
  } catch (_) { return '' }
}

/** State delta JSON to a one-line summary; object values render as `from → to` */
function actionOf(changesJson) {
  try {
    const obj = JSON.parse(changesJson || '{}')
    const parts = []
    for (const [k, v] of Object.entries(obj)) {
      if (v && typeof v === 'object') {
        const from = v.from, to = v.to
        parts.push(`${k}: ${from === undefined ? '∅' : JSON.stringify(from)} → ${to === undefined ? '∅' : JSON.stringify(to)}`)
      } else {
        parts.push(`${k}: ${JSON.stringify(v)}`)
      }
    }
    return parts.join(t('character.memory.governance.separator')) || t('character.memory.governance.noChange')
  } catch (_) { return changesJson || t('character.memory.governance.noChange') }
}

/** Game second to `D<day> HH:00` */
function gameSecondText(gs) {
  if (gs == null || gs === '') return '—'
  const day = Math.floor(gs / 86400)
  const hour = Math.floor((gs % 86400) / 3600)
  return `D${day} ${String(hour).padStart(2, '0')}:00`
}

watch(() => props.character?.id, () => { refresh() })
watch(() => props.reloadKey, () => { refresh() })
onMounted(() => { if (props.character) refresh() })
</script>

<style scoped>
.mono { font-family: var(--font-mono, Consolas, 'Courier New', monospace); }

.memory-card {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
}
.memory-card + .memory-card { margin-top: 12px; }
.memory-card-title { font-size: var(--fs-body-sm); font-weight: 600; color: var(--text-secondary); }

/* Three figures on one row, split by hairlines: they were three separate cards before */
.health-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 0; }
.health-item { padding: 0 12px; border-left: 1px solid var(--border-l1); min-width: 0; }
.health-item:first-child { padding-left: 0; border-left: 0; }
.health-label { font-size: var(--fs-meta); color: var(--text-secondary); margin-bottom: 4px; }
.health-value { font-size: var(--fs-title); font-weight: 700; color: var(--text-primary); margin-bottom: 4px; }
.health-sub { font-size: var(--fs-meta); color: var(--text-secondary); line-height: 1.6; }
@media (max-width: 1024px) {
  .health-grid { grid-template-columns: 1fr; }
  .health-item { border-left: 0; padding: 6px 0; }
}

.row-head { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.row-time { font-size: var(--fs-meta); color: var(--text-placeholder); margin-left: auto; }
.row-content { font-size: var(--fs-body-sm); color: var(--text-primary); margin-top: 5px; line-height: 1.5; white-space: pre-wrap; word-break: break-word; }

.dc-wrap { display: flex; flex-direction: column; gap: 10px; }
.dc-empty { color: var(--text-secondary); font-size: var(--fs-body); padding: 8px 2px; line-height: 1.6; }
.dc-sec { display: flex; flex-direction: column; gap: var(--space-2, 8px); }
.dc-sec-title { font-size: var(--fs-body-sm); font-weight: 600; color: var(--text-secondary); }
.dc-item { border: 1px dashed var(--border-l1); border-radius: var(--radius-sm); padding: 8px 10px; background: color-mix(in srgb, var(--state-primary) 4%, transparent); }
/* Trigger reason, contested item and plan id sit one step below body text but above the timestamp */
.dc-reason { font-size: var(--fs-body-sm); color: var(--text-secondary); min-width: 0; word-break: break-word; }
.dc-cands { margin-top: 5px; font-size: var(--fs-meta); line-height: 1.6; color: var(--text-secondary); white-space: pre-wrap; word-break: break-word; font-family: var(--font-mono, Consolas, 'Courier New', monospace); }
</style>
