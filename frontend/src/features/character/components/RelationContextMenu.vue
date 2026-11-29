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

  RelationContextMenu：右键菜单（从 RelationTopology.vue 的「右键菜单」区块整体提取）。

  三种形态共用同一个浮层：edge=对这条关系（编辑/精修/删除）；node=以某人为起点（新增关系+以他为中心）；
  canvas=空白处（只有新增关系）。坐标由工作台算好（stage 的 getBoundingClientRect + 鼠标点，
  并夹在视口内），本组件只负责显示与上抛动作，不碰 DOM 坐标。
-->
<template>
  <div v-if="visible" class="rel-ctxmenu" :style="{ left: x + 'px', top: y + 'px' }" @contextmenu.prevent>
    <template v-if="type === 'edge'">
      <div class="rel-ctx-title">{{ edgeLabel }}</div>
      <div class="rel-ctx-item" @click="emit('edit')"><el-icon><HIcon name="Edit" /></el-icon>&nbsp;编辑关系</div>
      <div class="rel-ctx-item" @click="emit('refine')"><el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;AI 精修关系</div>
      <div class="rel-ctx-item danger" @click="emit('remove')"><el-icon><HIcon name="Delete" /></el-icon>&nbsp;删除关系</div>
    </template>
    <template v-else>
      <div class="rel-ctx-item" @click="emit('add-relation')">
        <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ type === 'node' ? `以「${nodeName}」为起点新增关系` : '新增关系' }}
      </div>
      <div v-if="type === 'node'" class="rel-ctx-item" @click="emit('focus-node')">
        <el-icon><HIcon name="DataAnalysis" /></el-icon>&nbsp;以「{{ nodeName }}」为中心查看
      </div>
    </template>
  </div>
</template>

<script setup>
/**
 * 右键菜单浮层。
 *
 * <p>定位契约：`position: fixed` + 视口坐标（与拆分前同一个元素、同一套坐标）；
 * 点击穿透与「点空白自动关闭」由工作台挂的 document click/scroll 监听负责，本组件不自己加监听。</p>
 */
defineProps({
  /** 是否显示 */
  visible: { type: Boolean, default: false },
  /** 视口 X（px） */
  x: { type: Number, default: 0 },
  /** 视口 Y（px） */
  y: { type: Number, default: 0 },
  /** 形态：canvas / node / edge */
  type: { type: String, default: 'canvas' },
  /** edge 形态的标题（「A → B（关系）」） */
  edgeLabel: { type: String, default: '' },
  /** node 形态的角色名 */
  nodeName: { type: String, default: '' }
})

const emit = defineEmits(['edit', 'refine', 'remove', 'add-relation', 'focus-node'])
</script>

<style scoped>
/* 右键菜单 */
.rel-ctxmenu {
  position: fixed;
  z-index: 3000;
  min-width: 190px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l2);
  border-radius: 10px;
  box-shadow: var(--shadow-lv3);
  padding: 5px;
  font-size: 0.8rem;
  color: var(--text-primary);
}
.rel-ctx-title {
  padding: 5px 10px;
  font-size: 0.72rem;
  color: var(--text-tertiary);
  border-bottom: 1px solid var(--border-light);
  margin-bottom: 4px;
  white-space: nowrap;
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rel-ctx-item {
  display: flex;
  align-items: center;
  padding: 7px 10px;
  border-radius: 6px;
  cursor: pointer;
  color: var(--text-regular);
  white-space: nowrap;
}
.rel-ctx-item:hover { background: var(--bg-layer-2); }
.rel-ctx-item.danger { color: #ef4444; }
.rel-ctx-item.danger:hover { background: color-mix(in srgb, #ef4444 10%, var(--bg-layer-1)); }
</style>
