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

  角色详情 · 「角色档案（11 维）」Tab（R6-A4 施工图 §4.4.2 纯提取）。

  复用而非重建：11 维渲染一直由 components/PersonaArchivePanel.vue 承担（服务端 personaRenderText
  按维切分 + 「原始 JSON」折叠面板），编辑器入口固定指向 PersonaEditorDialog（G1b 已解禁）。
  本组件只补「未选中角色 / 未生成档案」两个空态与两个入口按钮，不再造第二个档案渲染器。

  状态归属：roleCard 由 useCharacterSelection 持有（版本历史对话框也要用同一份），
  本组件只收 props；生成/编辑/历史都 emit 给父组件接线。
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState size="inline" icon="ic_public_contacts" title="从左侧选择一个角色查看详情" />
  </div>
  <template v-else>
    <div v-if="!roleCard" class="main-empty">
      <EmptyState
        size="page"
        icon="ic_public_albums"
        title="该角色还没有 11 维档案"
        desc="由 AI 依据角色设定生成：身份、性格、目标、说话方式、关系态度等 11 个维度。生成后可在「记忆 / 状态」等标签页复用。"
        primary-text="AI 生成角色档案"
        :primary-icon="'MagicStick'"
        @primary="emit('generate', character)"
      />
    </div>
    <template v-else>
      <!-- 只读 11 维档案（组件：features/character/components/PersonaArchivePanel.vue） -->
      <PersonaArchivePanel :card="roleCard" :character-name="character.name" />
      <div class="persona-ops">
        <!-- G1b 解禁：档案可视化编辑器（表单为主 + JSON 兜底 + AI 补全 + 版本历史/回滚） -->
        <el-button size="small" text type="primary" @click="emit('edit-persona')">编辑角色档案（11 维）</el-button>
        <el-button size="small" text @click="emit('open-versions')">版本历史</el-button>
      </div>
    </template>
  </template>
</template>

<script setup>
/**
 * 11 维角色档案 Tab（R6-A4 §4.4.2，从 CharacterView.vue 的「角色档案（11 维）」pane 整页搬迁）。
 * <p>纯展示：不调接口、不持状态。空态 CTA 与两个按钮全部上抛，
 * 「档案版本历史」对话框留在父组件（详情头部的「版本历史」按钮与这里共用同一份 state）。</p>
 */
import PersonaArchivePanel from './PersonaArchivePanel.vue'
import EmptyState from '@/shared/components/EmptyState.vue'

defineProps({
  /** 当前选中角色（null = 未选中，显示引导空态） */
  character: { type: Object, default: null },
  /** 该角色的档案 VO（null = 尚未生成，显示生成 CTA） */
  roleCard: { type: Object, default: null }
})
const emit = defineEmits(['generate', 'edit-persona', 'open-versions'])
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
.persona-ops { margin-top: 16px; display: flex; gap: 8px; }
</style>
