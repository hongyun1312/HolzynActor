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
  <!-- 右上工具：缩放 / 视角 / 图层 / 重生成（R6-A4 从 WorldMapPixi 拆出；显隐条件仍由父组件判） -->
  <div class="wm-tools">
    <button type="button" class="wm-tool" title="放大" @click="emit('zoom', 1.35)">＋</button>
    <button type="button" class="wm-tool" title="缩小" @click="emit('zoom', 1 / 1.35)">－</button>
    <button type="button" class="wm-tool" title="对准聚落（双击地图同效）" @click="emit('fit-settlement')">⛶</button>
    <button type="button" class="wm-tool" title="看全图" @click="emit('fit-map')">▣</button>
    <button
      type="button" class="wm-tool" :class="{ on: layers.base }"
      title="写实底图（后端烘的 4096² 分层底图）" @click="emit('toggle', 'base')"
    >底</button>
    <button
      type="button" class="wm-tool" :class="{ on: layers.roads }"
      title="道路" @click="emit('toggle', 'roads')"
    >路</button>
    <button
      type="button" class="wm-tool" :class="{ on: layers.features }"
      title="建筑与地类" @click="emit('toggle', 'features')"
    >房</button>
    <button
      type="button" class="wm-tool" :class="{ on: layers.characters }"
      title="角色" @click="emit('toggle', 'characters')"
    >人</button>
    <button
      type="button" class="wm-tool" title="换一个种子重生成" :disabled="starting"
      @click="emit('regenerate')"
    >⟳</button>
    <button
      type="button" class="wm-tool" :class="{ on: editOn }"
      title="布局编辑：点建筑选中，拖动改位置，按钮旋转改朝向" @click="emit('toggle-edit')"
    >改</button>
  </div>
</template>

<script setup>
/**
 * 地图工具条（缩放 / 视角 / 图层 / 重生成 / 布局编辑开关）。
 *
 * <p>纯展示 + 发事件：所有动作都回给父组件（父组件再转给渲染器），
 * 这样「谁创建 Pixi 谁销毁」的归属不被拆散。</p>
 */
defineProps({
  /** 图层开关状态（base / roads / features / characters） */
  layers: { type: Object, required: true },
  /** 正在提交生成任务（重生成按钮禁用） */
  starting: { type: Boolean, default: false },
  /** 布局编辑态（「改」按钮高亮） */
  editOn: { type: Boolean, default: false }
})

const emit = defineEmits(['zoom', 'fit-settlement', 'fit-map', 'toggle', 'regenerate', 'toggle-edit'])
</script>

<style scoped>
/* 工具条 */
.wm-tools {
  position: absolute;
  right: 10px;
  top: 10px;
  display: flex;
  flex-direction: column;
  gap: 5px;
  z-index: 3;
}
.wm-tool {
  width: 28px;
  height: 28px;
  border-radius: 7px;
  border: 1px solid rgba(140, 175, 255, 0.3);
  background: rgba(9, 16, 28, 0.66);
  color: #d8e6ff;
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
  backdrop-filter: blur(8px);
  transition: background 0.15s, color 0.15s, border-color 0.15s;
}
.wm-tool:hover { background: rgba(30, 48, 76, 0.9); color: #fff; }
.wm-tool.on { border-color: rgba(255, 212, 92, 0.65); color: #ffe9a8; }
.wm-tool:disabled { opacity: 0.45; cursor: not-allowed; }
</style>
