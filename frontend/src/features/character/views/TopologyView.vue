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
  <PageShell width="wide" fill class="topology-page">
    <!-- Standard page header; the canvas uses the shared content column. -->
    <PageHeader :title="t('nav.item.topology.name')" :desc="t('nav.item.topology.desc')">
      <template #actions>
        <!-- Page-level AI action lives in the header; the toolbar keeps view controls only. -->
        <el-button type="primary" :loading="topo?.generating" @click="topo?.runGenerate()">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ topo?.generateText || t('character.topology.page.allProject') }}
        </el-button>
      </template>
    </PageHeader>

    <!-- Project-wide relationship graph; ghost nodes can navigate to character creation. -->
    <div class="topology-view">
      <RelationTopology
        ref="topoRef"
        :project-id="projectId"
        :active="true"
        variant="page"
        hide-generate
        @navigate-supplement="goSupplement"
      />
    </div>
  </PageShell>
</template>

<script setup>
/**
 * Project-wide relationship graph. Rendering and data come from RelationTopology in
 * page mode; ghost nodes navigate to the character page with a prefilled name.
 */
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import PageShell from '@/shared/layout/PageShell.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'
import HIcon from '@/shared/components/HIcon.vue'
import RelationTopology from '../components/RelationTopology.vue'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const projectId = Number(route.params.id)
/** Canvas reference used by the header AI action. */
const topoRef = ref(null)
const topo = computed(() => topoRef.value || null)

/** Navigate to the character page with a prefilled ghost name. */
function goSupplement(name) {
  router.push({ path: `/world/${projectId}/characters`, query: { from: 'topology', name: name || '' } })
}
</script>

<style scoped>
/* Canvas container fills the remaining height below the header. */
.topology-view {
  flex: 1 1 auto;
  height: auto;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
</style>
