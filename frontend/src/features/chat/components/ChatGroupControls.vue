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
  <!-- Group controls: speaker and per-round reply limit -->
  <div v-if="isGroup(conversation)" class="replies-ctl">
    <el-select :model-value="modelValue" size="small" clearable :placeholder="t('chat.group.speakerPlaceholder')" style="width: 130px" :title="t('chat.group.speakerTitle')" @update:model-value="$emit('update:modelValue', $event)">
      <!--
        Keep v-for and v-if apart; residents cannot be forced as speakers.
      -->
      <template v-for="r in roleList" :key="r.id">
        <!-- Exclude both historical crowd and common member types -->
        <el-option v-if="r.memberType !== 'crowd' && r.memberType !== 'common'" :label="r.name" :value="r.id" />
      </template>
    </el-select>
    <span class="replies-label">{{ t('chat.group.repliesLabel') }}</span>
    <el-input-number v-model="groupReplies" :min="1" :max="20" size="small" :controls="false" style="width: 58px" :title="t('chat.group.repliesTitle')" @change="saveGroupReplies" />
  </div>
  <!-- World event injection entry -->
  <el-button v-if="conversation" size="small" type="warning" text @click="$emit('inject-event')">
    <el-icon><HIcon name="AlarmClock" /></el-icon>&nbsp;{{ t('chat.group.worldEvent') }}
  </el-button>
</template>

<script setup>
/**
 * Group controls in the chat header: forced speaker, reply limit and the world event entry.
 * The header owns the event dialog; the speaker is a v-model passthrough.
 */
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchGroupChatConfig, saveGroupChatConfig } from '@/shared/api'
import { isGroup } from '../composables/useChatStream'

const { t } = useI18n()

defineProps({
  /** Forced speaker; empty means AI scheduling. */
  modelValue: { type: [Number, String, null], default: null },
  /** Current conversation. */
  conversation: { type: Object, default: null },
  /** Group members including memberType. */
  roleList: { type: Array, default: () => [] }
})
defineEmits(['update:modelValue', 'inject-event'])

// Reply limit per group round
const groupReplies = ref(12)

/** Load the per-round reply limit. */
async function loadGroupConfig() {
  try {
    const res = await fetchGroupChatConfig()
    groupReplies.value = res.maxReplies || 12
  } catch (_) { /* Keep the default of 12. */ }
}

/** Persist the per-round reply limit. */
async function saveGroupReplies(val) {
  try {
    const res = await saveGroupChatConfig({ maxReplies: val })
    groupReplies.value = res.maxReplies
    ElMessage.success(t('chat.group.repliesSaved', { count: res.maxReplies }))
  } catch (e) { ElMessage.error(e.message || t('chat.group.saveFailed')) }
}

onMounted(() => { loadGroupConfig() })
</script>

<style scoped>
.replies-ctl { display: inline-flex; align-items: center; gap: 4px; margin-right: 8px; }
.replies-label { font-size: var(--fs-body-sm); color: var(--text-secondary); }
</style>
