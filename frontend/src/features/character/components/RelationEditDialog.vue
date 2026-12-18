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

  RelationEditDialog: create or edit a relationship.
  The dialog owns its form: each open receives a fresh seed, and save emits the whole form.
-->
<template>
  <el-dialog
    :model-value="visible"
    :title="mode === 'edit' ? t('character.topology.edit.titleEdit') : t('character.topology.edit.titleCreate')"
    width="540px"
    top="8vh"
    @update:model-value="(v) => emit('update:visible', v)"
  >
    <el-form label-width="76px" size="default">
      <el-form-item :label="t('character.topology.edit.from')">
        <el-select v-model="form.fromKey" filterable :placeholder="t('character.topology.edit.fromPlaceholder')">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
      </el-form-item>
      <el-form-item :label="t('character.topology.edit.to')">
        <el-select v-model="form.toKey" filterable :placeholder="t('character.topology.edit.toPlaceholder')">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
      </el-form-item>
      <el-form-item :label="t('character.topology.edit.relationType')">
        <el-input v-model="form.relationType" :placeholder="t('character.topology.edit.relationTypePlaceholder')" maxlength="50" />
      </el-form-item>
      <el-form-item :label="t('character.topology.edit.description')">
        <el-input v-model="form.description" type="textarea" :rows="2" :placeholder="t('character.topology.edit.descriptionPlaceholder')" maxlength="255" />
      </el-form-item>
      <el-form-item :label="t('character.topology.edit.affinity')">
        <el-input-number v-model="form.affinity" :min="-100" :max="100" :step="1" controls-position="right" />
        <span class="rel-form-hint">{{ t('character.topology.edit.affinityHint') }}</span>
      </el-form-item>
      <el-form-item :label="t('character.topology.edit.trust')">
        <el-input-number v-model="form.trust" :min="0" :max="100" :step="1" controls-position="right" />
        <span class="rel-form-hint">0~100</span>
      </el-form-item>
      <el-form-item :label="t('character.topology.edit.state')">
        <el-select v-model="form.relationState" :placeholder="t('character.topology.edit.statePlaceholder')">
          <el-option :label="t('character.topology.edit.stateAuto')" value="auto" />
          <el-option :label="t('character.topology.relationState.stranger')" value="stranger" />
          <el-option :label="t('character.topology.relationState.acquaintance')" value="acquaintance" />
          <el-option :label="t('character.topology.relationState.friend')" value="friend" />
          <el-option :label="t('character.topology.relationState.intimate')" value="intimate" />
          <el-option :label="t('character.topology.relationState.rival')" value="rival" />
          <el-option :label="t('character.topology.relationState.hostile')" value="hostile" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:visible', false)">{{ t('common.action.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" :disabled="!form.fromKey || !form.toKey" @click="save">{{ t('character.topology.edit.save') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Relationship create/edit dialog. It only collects form values; the workbench
 * assembles the payload and maps the automatic state to null.
 */
import { reactive, watch } from 'vue'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Whether the dialog is open. */
  visible: { type: Boolean, default: false },
  /** create or edit; only changes the title. */
  mode: { type: String, default: 'create' },
  /** Prefill values; a new object per open. */
  seed: { type: Object, default: null },
  /** Selectable nodes (npc, crowd, ghost). */
  nodes: { type: Array, default: () => [] },
  /** Whether saving is in progress. */
  saving: { type: Boolean, default: false }
})

const emit = defineEmits(['update:visible', 'save'])

/** Local form state. */
const form = reactive({
  fromKey: '', toKey: '',
  relationType: '', description: '',
  affinity: 0, trust: 0, relationState: 'auto'
})

/** Overwrite the local form whenever the dialog opens with a new seed. */
watch([() => props.visible, () => props.seed], ([vis, seed]) => {
  if (!vis || !seed) return
  Object.assign(form, seed)
})

/** Dropdown label for a node. */
function nodeLabel(n) {
  const tag =
    n.kind === 'crowd'
      ? t('character.topology.edit.nodeResident')
      : n.kind === 'ghost'
        ? t('character.topology.edit.nodeGhost')
        : n.type === 'common'
          ? t('character.topology.edit.nodeNpc')
          : t('character.topology.edit.nodeSpecial')
  return t('character.topology.edit.nodeLabel', { name: n.name, tag })
}

/** Emit the complete form; the composable builds the payload. */
function save() {
  if (!form.fromKey || !form.toKey) return
  emit('save', { ...form })
}
</script>

<style scoped>
.rel-form-hint { margin-left: 8px; font-size: var(--fs-meta); color: var(--text-tertiary); }
</style>
