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
<!--
  网格方块「生成爆点」层（`z-index: var(--z-fx)`，25）。

  <p>只做三件事：铺满视口的透明宿主、挂载时把宿主登记给单例 `gridFx`、卸载时注销。
  方块本身由 `gridTileFx.js`（`mode:'overlay'`）生成，样式复用 `global.css` 的 `.gtb-tile`。</p>

  <p><b>与背景选择解耦</b>：本层在 AppShell 里常驻，纯色 / 云间列车 / 网格方块三种背景下都挂——
  它是"阶段完成的反馈"，不是背景装饰，所以不跟随「界面背景」开关（设计文档 §0.4）。</p>

  <p>层级语义：25 位于页面内容（1）之上、侧栏（30）/抽屉（40）/顶栏（50）之下——
  方块从面板、进度条上亮起来，但不会盖住导航 chrome；`pointer-events: none` 保证这一层
  永远不抢点击。</p>
-->
<template>
  <div ref="hostEl" class="gfx" aria-hidden="true" />
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { gridFx } from './gridFx'

const hostEl = ref(null)

onMounted(() => gridFx.mountOverlay(hostEl.value))

onBeforeUnmount(() => gridFx.unmount())
</script>

<style scoped>
/* 固定铺满视口：爆点位置用视口坐标（元素外接矩形中心）直接换算，不受容器滚动影响 */
.gfx {
  position: fixed;
  inset: 0;
  z-index: var(--z-fx, 25);
  overflow: hidden;
  pointer-events: none;
  /* 把方块的布局/绘制影响限制在本层：200+ 个节点插入不会触发整页重排 */
  contain: layout style paint;
}
</style>
