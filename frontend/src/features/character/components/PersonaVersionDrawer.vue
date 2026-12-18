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

  Character archive · version history drawer.

  The archive is append-only, so this drawer is the only way back: it lists every snapshot and can
  restore one, which writes a new version instead of overwriting. It owns its fetch because the
  editor only needs to open it.
-->
<template>
  <el-drawer v-model="open" :title="t('character.view.versions.drawerTitle')" size="420px" append-to-body @open="load" @closed="reset">
    <div v-if="!versions.length" class="pvd-empty">
      <EmptyState size="inline" :title="t('character.view.versions.drawerEmpty')" />
    </div>
    <el-timeline v-else>
      <el-timeline-item
        v-for="v in [...versions].reverse()"
        :key="v.version"
        :timestamp="fmtTime(v.updatedAt) + ' · ' + sourceLabel(v.source)"
        placement="top"
        :type="v.version === currentVersion ? 'primary' : ''"
      >
        <div class="pvd-row">
          <span class="pvd-no">v{{ v.version }}</span>
          <el-button
            v-if="v.version !== currentVersion"
            size="small"
            text
            type="warning"
            :loading="restoring === v.version"
            @click="restore(v.version)"
          >{{ t('character.view.versions.rollback') }}</el-button>
          <el-tag v-else size="small" type="success" effect="plain">{{ t('character.view.versions.currentTag') }}</el-tag>
        </div>
        <pre class="pvd-json">{{ pretty(v.personaJson) }}</pre>
      </el-timeline-item>
    </el-timeline>
  </el-drawer>
</template>

<script setup>
/**
 * Version history drawer for one character archive.
 *
 * Restoring does not rewrite history: the backend saves the old snapshot as a new version with
 * source=restored, so the list only ever grows.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchCharacterCardVersions, restoreCharacterCard } from '@/shared/api/character'
import { fmtDateTime, sourceLabel } from '../personaArchive'
import EmptyState from '@/shared/components/EmptyState.vue'

const { t } = useI18n()

const props = defineProps({
  /** Drawer visibility (v-model:visible) */
  visible: { type: Boolean, default: false },
  /** Character whose archive is being inspected */
  characterId: { type: [Number, String], default: null },
  /** Version currently on screen. */
  currentVersion: { type: Number, default: null }
})
const emit = defineEmits(['update:visible', 'restored'])

const versions = ref([])
const restoring = ref(null)

const open = computed({
  get: () => props.visible,
  set: (v) => emit('update:visible', v)
})

/** Load the snapshot list; opening the drawer is the only trigger */
async function load() {
  if (!props.characterId) return
  try {
    versions.value = (await fetchCharacterCardVersions(props.characterId)) || []
  } catch (e) {
    ElMessage.error(String(e?.message || t('character.view.versions.loadFailed')))
  }
}

/** Clear on close so the next open never flashes the previous character's history */
function reset() {
  versions.value = []
}

/** Restore one snapshot; the backend stores it as a new version and the caller reloads the card */
async function restore(version) {
  restoring.value = version
  try {
    const card = await restoreCharacterCard(props.characterId, version)
    ElMessage.success(
      t('character.view.versions.rollbackDone', { version, newVersion: card?.version ?? '' })
    )
    emit('restored', card)
    open.value = false
  } catch (e) {
    ElMessage.error(String(e?.response?.data?.message || e?.message || t('character.view.versions.rollbackFailed')))
  } finally {
    restoring.value = null
  }
}

function fmtTime(t) {
  return fmtDateTime(t)
}

function pretty(obj) {
  try { return JSON.stringify(obj, null, 2) } catch (_) { return String(obj) }
}
</script>

<style scoped>
.pvd-empty { padding: 20px 0; }
.pvd-row { display: flex; align-items: center; gap: 10px; }
.pvd-no { font-weight: 700; font-size: var(--fs-body-sm); }
.pvd-json {
  margin: 6px 0 0;
  padding: 8px 10px;
  background: var(--bg-layer-2);
  border: 1px dashed var(--border-l1);
  border-radius: var(--radius-xs);
  font-family: var(--font-mono, monospace);
  font-size: var(--fs-body-sm);
  line-height: 1.5;
  color: var(--text-regular);
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 180px;
  overflow: auto;
}
</style>
