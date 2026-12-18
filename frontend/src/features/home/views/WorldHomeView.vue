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
    世界默认落地页（`/world/:id/sandbox`）的模式分派。

    日常与正常用的是同一个路由，渲染的是两套页面：正常=世界地图（宏观体征条 + 地图 + 世界抽屉），
    日常=今日（地图 + 今天的事）。放在路由边界上分派，而不是把两套页面的状态揉进一个组件——
    两个页面的数据源与交互重心本来就不同（那边看"世界怎么样"，这边看"今天过得怎么样"）。
  -->
  <DailyHomeView v-if="isDaily" />
  <NewHomeView v-else />
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import NewHomeView from './NewHomeView.vue'
import DailyHomeView from './DailyHomeView.vue'
import { ensureWorldMode, worldModeOf } from '@/shared/store/worldMode'

const route = useRoute()
const projectId = computed(() => Number(route.params.id))
const isDaily = computed(() => worldModeOf(projectId.value) === 'daily')

onMounted(() => ensureWorldMode(projectId.value))
</script>
