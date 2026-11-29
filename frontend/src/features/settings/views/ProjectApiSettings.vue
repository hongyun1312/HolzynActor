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
  <div class="settings-stack">
    <!-- 统一页头（项目/全局两态说明不同） -->
    <PageHeader
      title="API 配置"
      :desc="projectId ? '按供应商填地址与 Key，再给每个供应商添加模型。' : '用户级默认接口，所有项目共用。'"
    />
    <!-- 归属与生效范围：只讲会影响到用户操作的两件事（谁生效、Key 怎么存） -->
    <el-alert
      v-if="projectId"
      type="info"
      :closable="false"
      show-icon
      title="项目级优先，未配置时回退到用户级。"
      description="标记「用户级」的供应商对所有项目生效。Key 加密存储，只显示尾 4 位。"
    />
    <el-alert
      v-else
      type="info"
      :closable="false"
      show-icon
      title="这里是所有项目的默认接口。"
      description="项目内可单独覆盖。Key 加密存储，只显示尾 4 位。"
    />
    <!-- 复用现有模型 API 配置组件（compact：本页自带页头与说明，隐藏组件内标题） -->
    <ModelApiSettings :project-id="projectId" compact />
  </div>
</template>

<script setup>
/**
 * 设置-API 配置。
 * <p>职责：项目/全局双模式 AI 模型 API 配置页——列表/新增/编辑/删除/设为默认/连通性测试。
 * 项目模式：归属当前项目（projectId），项目级优先、用户级回退，随 .holzyn 包导入导出；
 * 全局模式（首页顶栏「设置」→ API 配置）：projectId=null，即「用户级默认」（所有项目共享回退）。</p>
 * <p>数据来源：/api/model-apis?projectId=xxx 系列接口（不传=用户级）。</p>
 */
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import PageHeader from '@/shared/layout/PageHeader.vue'
import ModelApiSettings from '@/features/settings/views/ModelApiSettings.vue'

const route = useRoute()
// 当前项目 ID：项目空间内存在；全局设置（首页 /settings）为 null（= 用户级默认）
const projectId = computed(() => (route.params.id ? Number(route.params.id) : null))
</script>

<style scoped>
/* V2.1：布局节奏由全局 .settings-stack 承载，此处无需额外样式 */
</style>
