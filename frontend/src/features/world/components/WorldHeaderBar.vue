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

  WorldHeaderBar：世界详情页页头（features/world/components）。
  纯提取自 WorldDetailView：世界名 + 版本标签 + worldgen 来源标记 + 三个操作按钮。
  数据全部由父级传入，动作以事件上报——本组件不发请求、不持有页面状态。
-->
<template>
  <PageHeader desc="只读全文；修改走编辑页，保存为覆盖更新。">
    <template #default>
      {{ world?.name || '世界详情' }}
      <el-tag v-if="world" size="small" effect="plain" class="version-tag">v{{ world.version || 1 }}</el-tag>
      <!-- worldgen 生成来源标记（可点击弹只读预览回看） -->
      <el-tag
        v-if="world?.worldgenTaskId"
        size="small"
        type="success"
        effect="light"
        class="source-tag"
        @click="emit('preview-worldgen')"
        title="点击回看生成产物预览"
      >
        worldgen 生成 · 回看
      </el-tag>
    </template>
    <template #actions>
      <!-- 两个 AI 生成动作低频且各属其它页的职责（角色 / 故事规划），收进「生成」菜单；
           页头常驻只留一个主操作「修改」，避免三个等权按钮抢焦点（规范 §4 工具条预算）。 -->
      <el-dropdown trigger="click" @command="onGenerate">
        <el-button :loading="charGenStarting || storyGenStarting">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;生成
        </el-button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="character" :disabled="!world">
              <el-icon><HIcon name="User" /></el-icon>生成角色
            </el-dropdown-item>
            <el-dropdown-item command="story" :disabled="!world">
              <el-icon><HIcon name="Document" /></el-icon>生成故事规划
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
      <el-button type="primary" @click="emit('edit')">
        <el-icon><HIcon name="Edit" /></el-icon>&nbsp;修改
      </el-button>
    </template>
  </PageHeader>
</template>

<script setup>
/**
 * 世界详情页页头。
 * <p>props：world（世界观 VO，null = 未加载/不存在）、charGenStarting / storyGenStarting（两个生成按钮的 loading）。
 * emits：preview-worldgen（点来源标记回看生成产物）、generate-character、generate-story、edit（跳修改页）。</p>
 * <p>`HIcon` 由 `main.js` 全局注册（与全站其它视图一致），此处不再重复 import。</p>
 */
import PageHeader from '@/shared/layout/PageHeader.vue'

defineProps({
  /** 世界观 VO（null = 尚未加载/不存在） */
  world: { type: Object, default: null },
  /** 「生成角色」按钮 loading（任务启动中） */
  charGenStarting: { type: Boolean, default: false },
  /** 「生成故事规划」按钮 loading（任务启动中） */
  storyGenStarting: { type: Boolean, default: false }
})

const emit = defineEmits(['preview-worldgen', 'generate-character', 'generate-story', 'edit'])

/**
 * 「生成」菜单分发：character = 按世界观生成核心角色；story = 生成故事规划。
 *
 * @param {'character'|'story'} command 菜单命令
 */
function onGenerate(command) {
  if (command === 'character') emit('generate-character')
  else if (command === 'story') emit('generate-story')
}
</script>

<style scoped>
.version-tag {
  margin-left: 8px;
  vertical-align: middle;
}
.source-tag {
  margin-left: 8px;
  vertical-align: middle;
  cursor: pointer;
}
.source-tag:hover {
  filter: brightness(1.08);
}
</style>
