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
    新首页「地点详情卡」（M4 建；从 NewHomeView.vue 纯提取）。
    职责：地图点选要素 / 区域 / 住所后弹出的一张小卡——名称、类别、简介、统计（在场/住所/摆放）
    与在场 NPC 名单。**纯展示**：详情由父组件按 detail 传入，关闭与「点人选中」只 emit，
    本组件不发任何请求；状态→文案（在场 N 人 / 住所 N 间 / 摆放 N 处）的映射留在本组件内部。
    样式随动迁：绝对定位以 `.hm-col`（position: relative）为参照，DOM 位置与拆分前完全一致。
  -->
  <div class="hm-loc-card">
    <div class="hm-loc-head">
      <span class="hm-loc-name">{{ detail.name }}</span>
      <el-tag v-if="detail.type" size="small" effect="plain">{{ detail.type }}</el-tag>
      <el-button text size="small" class="hm-loc-close" @click="emit('close')">✕</el-button>
    </div>
    <div v-if="detail.intro" class="hm-loc-intro">{{ detail.intro }}</div>
    <div class="hm-loc-stats">
      <span class="hm-loc-stat">在场 {{ detail.nearby?.length ?? 0 }} 人</span>
      <span class="hm-loc-stat">住所 {{ (detail.homes || []).length }} 间</span>
      <span class="hm-loc-stat">摆放 {{ (detail.placements || []).length }} 处</span>
    </div>
    <div v-if="detail.nearby?.length" class="hm-loc-nearby">
      <div class="hm-loc-sub">在场 NPC</div>
      <div v-for="n in detail.nearby" :key="n" class="hm-loc-npc" @click="emit('select-npc', n)">
        <i class="hm-loc-dot" />{{ n }}
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 地点详情卡（M4，features/home/components）。
 *
 * <p>从 NewHomeView.vue 纯提取的模板块（原来直接写在 `<main class="hm-col-center">` 里）：
 * 结构与 class 名逐字保留，`v-if="locationDetail"` 上移到父级的组件标签上，
 * 因此渲染条件、DOM 位置、绝对定位参照物均与拆分前一致。</p>
 */
defineProps({
  /** 地点详情：{ name, type, intro, nearby, homes, placements } */
  detail: { type: Object, required: true }
})
const emit = defineEmits(['close', 'select-npc'])
</script>

<style scoped>
.hm-loc-card {
  position: absolute;
  left: 12px;
  top: 12px;
  z-index: 4;
  width: 280px;
  max-height: 62%;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: var(--hm-panel-strong);
  backdrop-filter: blur(8px);
  border: 1px solid var(--hm-border);
  border-radius: 12px;
  padding: 12px 14px;
  color: var(--hm-text);
  box-shadow: var(--shadow-lv2);
}
.hm-loc-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.hm-loc-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--hm-text);
}
.hm-loc-close {
  margin-left: 0;
  color: var(--hm-text-faint);
}
.hm-loc-intro {
  font-size: 13px;
  color: var(--hm-text-soft);
  line-height: 1.7;
}
.hm-loc-stats {
  display: flex;
  gap: 10px;
  font-size: 12.5px;
  color: var(--hm-text-dim);
}
.hm-loc-stat {
  font-variant-numeric: tabular-nums;
}
.hm-loc-nearby {
  border-top: 1px solid var(--hm-border-soft);
  padding-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.hm-loc-sub {
  font-size: 12.5px;
  font-weight: 700;
  color: var(--hm-text-dim);
}
.hm-loc-npc {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  color: var(--hm-text-soft);
  padding: 3px 6px;
  border-radius: 6px;
  cursor: pointer;
}
.hm-loc-npc:hover {
  background: var(--accent-soft);
}
.hm-loc-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--hm-blue);
  flex-shrink: 0;
}
.hm-loc-card::-webkit-scrollbar {
  width: 5px;
}
.hm-loc-card::-webkit-scrollbar-thumb {
  background: var(--hm-border);
  border-radius: 3px;
}
</style>
