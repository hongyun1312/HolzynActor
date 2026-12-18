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
  <!--
    Global update banner: when a new version appears, a light prompt at the top of the window.
    It never interrupts dialogue or the sandbox; View opens the update settings page and Later hides
    it for this session only.
  -->
  <transition name="uv-banner">
    <div v-if="visible" class="uv-banner">
      <div class="uv-banner-inner">
        <span class="uv-banner-pulse" />
        <span class="uv-banner-text">
          <template v-if="store.portable">{{
            t('shell.updateBanner.portable', { version: store.newVersion })
          }}</template>
          <template v-else-if="store.downloaded">{{
            t('shell.updateBanner.ready', { version: store.newVersion })
          }}</template>
          <template v-else>{{ t('shell.updateBanner.available', { version: store.newVersion }) }}</template>
        </span>
        <el-button size="small" type="primary" @click="goUpdateSettings">{{ t('common.action.view') }}</el-button>
        <el-button size="small" text @click="dismiss">{{ t('shell.updateBanner.later') }}</el-button>
      </div>
    </div>
  </transition>
</template>

<script setup>
/**
 * Global update banner: subscribes to the updater store and shows at the top of the window once a new
 * version is available, downloading or downloaded. Later hides it for the current session only, so it
 * returns after a reload or restart.
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUpdaterStore } from '@/shared/store/updater'
import { t } from '@/i18n'

const store = useUpdaterStore()
const route = useRoute()
const router = useRouter()
const dismissed = ref(false)

const visible = computed(() => store.ready && store.hasUpdate && !dismissed.value && !store.isDev)

onMounted(() => store.init())

function dismiss() {
  dismissed.value = true
}

function goUpdateSettings() {
  dismissed.value = true
  const projectId = route.params?.id
  const target = projectId ? `/world/${projectId}/settings/update` : '/settings/update'
  router.push(target)
}
</script>

<style scoped>
.uv-banner {
  position: fixed;
  top: 10px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 2600;
  max-width: min(640px, calc(100vw - 24px));
  background: var(--bg-nav, rgba(15, 23, 42, 0.92));
  border: 1px solid var(--border-l1, #22304a);
  border-radius: var(--radius-pill);
  box-shadow: var(--shadow-lv2, 0 10px 30px rgba(0, 0, 0, 0.35));
  backdrop-filter: blur(12px);
  padding: 6px 10px 6px 14px;
}
.uv-banner-inner {
  display: flex;
  align-items: center;
  gap: 10px;
  white-space: nowrap;
}
.uv-banner-pulse {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  background: var(--accent, #4f7cff);
  box-shadow: 0 0 0 0 rgba(79, 124, 255, 0.6);
  animation: uv-pulse var(--anim-breathe) infinite;
  flex-shrink: 0;
}
.uv-banner-text {
  font-size: var(--fs-body-sm);
  color: var(--text-primary, #e6ebf5);
  overflow: hidden;
  text-overflow: ellipsis;
}
@keyframes uv-pulse {
  0% {
    box-shadow: 0 0 0 0 rgba(79, 124, 255, 0.6);
  }
  70% {
    box-shadow: 0 0 0 8px rgba(79, 124, 255, 0);
  }
  100% {
    box-shadow: 0 0 0 0 rgba(79, 124, 255, 0);
  }
}
.uv-banner-enter-active,
.uv-banner-leave-active {
  transition: all var(--duration-panel) var(--ease-standard);
}
.uv-banner-enter-from,
.uv-banner-leave-to {
  opacity: 0;
  transform: translate(-50%, -8px);
}
</style>
