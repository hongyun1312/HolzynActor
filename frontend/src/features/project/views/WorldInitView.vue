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
  <AppShell
    mode="global"
    brand-label="HolzynActor"
    :breadcrumb="breadcrumb"
    :show-sidebar="false"
    :show-back="true"
    :back-to="`/world/${projectId}/sandbox`"
    back-title="返回世界"
  >
    <template #topbar-actions>
      <el-button size="small" @click="goWorld">进入世界</el-button>
    </template>

    <div class="init-view">
      <!-- 世界不存在/无权限：给出明确出口，而不是空白页 -->
      <div v-if="notFound" class="init-missing">
        <HIcon name="Warning" class="init-missing-icon" />
        <h3>找不到这个世界</h3>
        <p>它可能已经被删除。回世界画廊看看其它世界。</p>
        <el-button type="primary" @click="router.replace('/')">返回世界画廊</el-button>
      </div>

      <!-- 初始化控制台：与新建世界的第 4 阶段是同一个组件，行为完全一致 -->
      <WorldInitConsole
        v-else
        ref="consoleRef"
        :project-id="projectId"
        :world-name="worldName"
        eyebrow="世界初始化"
        start-label="开始初始化"
        resume-label="继续初始化"
        @enter-world="goWorld"
      />
    </div>
  </AppShell>
</template>

<script setup>
/**
 * 世界初始化页（独立入口：画廊「继续初始化」、仪表盘入口、世界详情横幅都落到这里）。
 *
 * <p><b>页面职责只剩下「定位这个世界 + 渲染控制台」</b>：初始化怎么跑、怎么暂停、日志怎么显示，
 * 全部由 {@link WorldInitConsole} 与 {@code useWorldInitRun} 提供——与新建世界的收尾阶段
 * 共用同一套实现，所以两个入口的行为不会漂移（改前一版正是两处各写了一套）。</p>
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppShell from '@/shared/layout/AppShell.vue'
import WorldInitConsole from '@/features/project/init/WorldInitConsole.vue'
import { fetchProject } from '@/shared/api'

const route = useRoute()
const router = useRouter()
const projectId = Number(route.params.id)

const project = ref(null)
const notFound = ref(false)
const consoleRef = ref(null)

const worldName = computed(() => project.value?.name || '')
const breadcrumb = computed(() => (route.meta?.title || '').replace(' · HolzynActor', '') || '世界初始化')

function goWorld() {
  router.push(`/world/${projectId}/sandbox`)
}

onMounted(async () => {
  try {
    project.value = await fetchProject(projectId)
  } catch (_) {
    notFound.value = true
  }
})
</script>

<style scoped>
.init-view {
  width: 100%;
  max-width: var(--page-w-content, 1200px);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  /* 与新建世界最后一阶段同高：卡片底边贴到可用最低处，页面不出现纵向滚动 */
  height: 100%;
  min-height: 0;
}

.init-missing {
  flex: 1 1 auto;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 64px 24px;
  text-align: center;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
}
.init-missing-icon {
  width: 26px;
  height: 26px;
  color: var(--state-warn);
}
.init-missing h3 {
  margin: 0;
  font-size: 1rem;
  color: var(--text-primary);
}
.init-missing p {
  margin: 0 0 8px;
  font-size: 0.84rem;
  color: var(--text-tertiary);
}
</style>
