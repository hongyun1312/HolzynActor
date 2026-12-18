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
  <el-button size="small" text type="primary" :disabled="!hasMessages" :title="hint" @click="doExport">
    <el-icon><HIcon name="ic_public_download" /></el-icon>&nbsp;{{ t('shared.export.exportButton') }}
  </el-button>
</template>

<script setup>
/**
 * One-click export of the current conversation as a txt file.
 *
 * Data in, file out: the caller hands over the very array the message flow renders, so the export
 * cannot drift from what is on screen. The button greys out on an empty conversation, because
 * saving an empty file is a worse answer than saying so.
 *
 * The enabled state reads the array length only: a streaming turn mutates one message per token,
 * and building the text there would re-scan the whole conversation on every token.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { exportDialogueText } from '@/shared/export/dialogueText'

const props = defineProps({
  /** Messages of the current conversation, the same array the flow renders. */
  messages: { type: Array, default: () => [] },
  /** Conversation title, first file name candidate. */
  title: { type: String, default: '' },
  /** Second file name candidate, usually the character or group name. */
  fallback: { type: String, default: '' },
  /** Resolver for a character display name when a message carries only a character id. */
  nameOf: { type: Function, default: null }
})
const { t } = useI18n()

const hasMessages = computed(() => props.messages.length > 0)
const hint = computed(() =>
  hasMessages.value ? t('shared.export.hintReady') : t('shared.export.hintEmpty')
)

function doExport() {
  const exported = exportDialogueText(props.messages, {
    title: props.title,
    fallback: props.fallback,
    nameOf: props.nameOf || undefined
  })
  if (exported > 0) {
    ElMessage.success(t('shared.export.exported', { count: exported }))
    return
  }
  ElMessage.warning(t('shared.export.noMessages'))
}
</script>
