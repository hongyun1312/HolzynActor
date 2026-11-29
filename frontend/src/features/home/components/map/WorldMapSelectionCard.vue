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
  <!-- 选中要素卡（点地图上的房子/田地/码头）。R6-A4 从 WorldMapPixi 拆出，显隐条件仍由父组件判 -->
  <div class="wm-pick">
    <div class="wm-pick-head">
      <span class="wm-pick-name">{{ picked.name || picked.code }}</span>
      <el-tag size="small" effect="plain">{{ kindLabel(picked) }}</el-tag>
      <button type="button" class="wm-pick-close" @click="emit('close')">✕</button>
    </div>
    <div class="wm-pick-body">
      <span v-if="picked.category">{{ picked.category }}</span>
      <span v-if="picked.floors">{{ picked.floors }} 层</span>
      <span v-if="picked.w && picked.d">{{ Math.round(picked.w) }}×{{ Math.round(picked.d) }} 米</span>
      <span v-if="picked.locationCode">属 {{ picked.locationCode }}</span>
    </div>
  </div>
</template>

<script setup>
/**
 * 选中要素信息卡（名称 / 类型 / 面积 / 所属地点）。
 *
 * <p>只管展示：点的关闭按钮发 `close`，清高亮由父组件转给渲染器。</p>
 */
import { ElTag } from 'element-plus'

defineProps({
  /** 当前选中的要素（舞台拾取结果） */
  picked: { type: Object, required: true }
})

const emit = defineEmits(['close'])

/** 要素类型 → 中文（用户看到的是"渔家石屋"而不是 "building"） */
const kindLabel = (f) => {
  const map = {
    building: '建筑', field: '农田', forest: '林地', plaza: '广场',
    pier: '码头', bridge: '桥', wall: '院墙'
  }
  return map[f?.kind] || f?.kind || '要素'
}
</script>

<style scoped>
/* 选中卡 */
.wm-pick {
  position: absolute;
  right: 10px;
  bottom: 10px;
  min-width: 180px;
  max-width: 260px;
  padding: 8px 10px;
  border-radius: 9px;
  background: rgba(9, 16, 28, 0.86);
  border: 1px solid rgba(140, 175, 255, 0.3);
  backdrop-filter: blur(10px);
  z-index: 3;
}
.wm-pick-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.wm-pick-name {
  font-size: 13px;
  font-weight: 600;
  color: #f2f7ff;
}
.wm-pick-close {
  margin-left: auto;
  border: none;
  background: transparent;
  color: #8fa8cc;
  cursor: pointer;
  font-size: 12px;
}
.wm-pick-body {
  margin-top: 5px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12.5px;
  color: #a8bcda;
}
</style>
