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
  <!-- Shared settings entry button: plain outline, gear icon and an overridable label; the host injects the click behaviour -->
  <el-button plain>
    <el-icon><HIcon name="Setting" /></el-icon>&nbsp;{{ labelText }}
  </el-button>
</template>

<script setup>
/**
 * Shared settings entry button, used for the global settings dialog outside a project so every entry
 * looks the same.
 *
 * Previously the home action bar, empty states and the new-project page each rendered their own
 * settings button with a different size, theme and icon. This component settles on one look: plain
 * outline, gear icon, default size.
 *
 * The host supplies the click handler, usually to open GlobalSettingsDialog, so no route is involved.
 * The settings link inside the light ConsoleTopbar keeps the topbar's own style and does not use this
 * component.
 */
import { computed } from 'vue'
import { t } from '@/i18n'

const props = defineProps({
  /** Button label; empty means the localized default, and an empty state may pass a more specific one */
  label: { type: String, default: '' }
})

const labelText = computed(() => props.label || t('common.action.settings'))
</script>
