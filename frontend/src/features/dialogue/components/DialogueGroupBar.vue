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
  <div class="dlg-group-bar" data-role="group-bar">
    <div class="dgb-scene">
      <span class="dgb-label">📍</span>
      <span class="dgb-loc" :title="t('dialogue.group.locationIdTitle', { id: session?.locationId ?? '—' })">
        {{ session?.locationName || t('dialogue.group.noLocation') }}
      </span>
      <el-button size="small" text type="primary" @click="openChangeLoc">{{ t('dialogue.group.changeScene') }}</el-button>
    </div>

    <div class="dgb-members">
      <span v-if="!members.length" class="dgb-empty">{{ t('dialogue.group.emptyMembers') }}</span>
      <span v-for="m in members" :key="m.characterRef" class="dgb-member" :class="m.source">
        {{ m.characterName || m.characterRef }}
        <span
          class="dgb-src"
          :title="
            m.source === 'manual'
              ? t('dialogue.group.manualSourceTitle')
              : t('dialogue.group.presentSourceTitle')
          "
        >
          {{
            m.source === 'manual'
              ? t('dialogue.group.manualSourceShort')
              : t('dialogue.group.presentSourceShort')
          }}
        </span>
        <button type="button" class="dgb-x" :title="t('dialogue.group.removeMember')" @click="remove(m)">×</button>
      </span>
      <el-button size="small" text type="primary" @click="openInvite">{{ t('dialogue.group.invite') }}</el-button>
    </div>

    <!-- Change scene: recompute present members from the new location -->
    <el-dialog v-model="changeLoc.visible" :title="t('dialogue.group.changeSceneTitle')" width="420px" append-to-body>
      <p class="dgb-tip">{{ t('dialogue.group.changeSceneHint') }}</p>
      <el-select
        v-model="changeLoc.locationId"
        filterable
        :placeholder="t('dialogue.group.changeScenePlaceholder')"
        style="width: 100%"
      >
        <el-option :value="null" :label="t('dialogue.create.locationAuto')" />
        <el-option v-for="l in locations" :key="l.locationId" :label="l.locationName" :value="l.locationId" />
      </el-select>
      <template #footer>
        <el-button @click="changeLoc.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="busy" @click="doChangeLoc">{{ t('dialogue.group.confirmSceneChange') }}</el-button>
      </template>
    </el-dialog>

    <!-- Invite: characters and residents are separate groups; player avatar never appears -->
    <el-dialog v-model="invite.visible" :title="t('dialogue.group.inviteTitle')" width="420px" append-to-body>
      <el-select
        v-model="invite.characterRef"
        filterable
        :placeholder="t('dialogue.group.invitePlaceholder')"
        style="width: 100%"
      >
        <el-option-group v-if="inviteGroups.characters.length" :label="t('dialogue.group.characterGroup')">
          <el-option v-for="c in inviteGroups.characters" :key="'npc:' + c.id" :label="c.name" :value="'npc:' + c.id" />
        </el-option-group>
        <el-option-group v-if="inviteGroups.residents.length" :label="t('dialogue.group.residentGroup')">
          <el-option v-for="c in inviteGroups.residents" :key="'npc:' + c.id" :label="c.name" :value="'npc:' + c.id" />
        </el-option-group>
      </el-select>
      <template #footer>
        <el-button @click="invite.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :disabled="!invite.characterRef" :loading="busy" @click="doInvite">{{
          t('dialogue.group.inviteAction')
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * Group chat scene bar.
 *
 * Owns the visible scene, the member strip (present / invited badges) and the two dialogs for
 * changing scene and inviting. Data and API calls stay in DialogueView; this component only renders
 * and forwards events.
 */
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { dialogueGroupRoster } from '../roster'

const props = defineProps({
  /** Current group session (locationName/locationId) */
  session: { type: Object, default: null },
  /** Group members (DialogueGroupMemberVO[]) */
  members: { type: Array, default: () => [] },
  /** Selectable locations [{locationId, locationName}] */
  locations: { type: Array, default: () => [] },
  /** Project characters (invite candidates) */
  characters: { type: Array, default: () => [] }
})
const emit = defineEmits(['change-location', 'invite', 'remove', 'refresh'])
const { t } = useI18n()

const busy = ref(false)
const changeLoc = reactive({ visible: false, locationId: null })
const invite = reactive({ visible: false, characterRef: null })

/** Invite candidates split by kind, excluding members already in the group. */
const inviteGroups = computed(() => {
  const inGroup = new Set(props.members.map((m) => m.characterRef))
  const roster = dialogueGroupRoster(props.characters)
  const keep = (c) => !inGroup.has('npc:' + c.id)
  return {
    characters: roster.characters.filter(keep),
    residents: roster.residents.filter(keep)
  }
})

function openChangeLoc() {
  changeLoc.locationId = props.session?.locationId ?? null
  changeLoc.visible = true
}

async function doChangeLoc() {
  busy.value = true
  try {
    await emit('change-location', changeLoc.locationId)
    changeLoc.visible = false
    ElMessage.success(t('dialogue.group.toast.sceneChanged'))
  } catch (e) {
    ElMessage.error(e.message || t('dialogue.group.toast.sceneFailed'))
  } finally {
    busy.value = false
  }
}

function openInvite() {
  invite.characterRef = null
  invite.visible = true
}

async function doInvite() {
  busy.value = true
  try {
    await emit('invite', invite.characterRef)
    invite.visible = false
    ElMessage.success(t('dialogue.group.toast.invited'))
  } catch (e) {
    ElMessage.error(e.message || t('dialogue.group.toast.inviteFailed'))
  } finally {
    busy.value = false
  }
}

async function remove(m) {
  try {
    await emit('remove', m.characterRef)
  } catch (e) {
    ElMessage.error(e.message || t('dialogue.group.toast.removeFailed'))
  }
}
</script>

<style scoped>
.dlg-group-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 6px 16px;
  border-bottom: 1px solid var(--border-light);
  background: var(--bg-layer-1);
  flex-wrap: wrap;
}
.dgb-scene,
.dgb-members {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.dgb-label {
  font-size: var(--fs-body);
}
.dgb-loc {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.dgb-empty {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.dgb-member {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 6px 2px 8px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-body-sm);
  color: var(--text-primary);
  border: 1px solid var(--border-l2);
  background: var(--bg-layer-2);
}
.dgb-member.manual {
  border-color: color-mix(in srgb, var(--state-primary) 40%, transparent);
}
.dgb-src {
  font-size: var(--fs-caption);
  opacity: 0.75;
}
.dgb-x {
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--text-tertiary);
  font-size: var(--fs-subtitle);
  line-height: 1;
  padding: 0 2px;
  border-radius: var(--radius-xs);
}
.dgb-x:hover {
  color: #f56c6c;
}
.dgb-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin: 0 0 8px;
}
</style>
