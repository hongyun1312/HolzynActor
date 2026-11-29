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

  RelationDetailPanel：右侧详情栏（从 RelationTopology.vue 的「右侧详情栏」区块整体提取）。

  为什么是一层薄壳而不是第二份详情栏：详情栏本体（档案 / 关系清单 / 影响力排行）已经由
  ../topology/components/RelationDetailDock.vue 承载，全局拓扑页与角色页共用同一份实现。
  这里只做两件事：
    ① 把工作台的 props/emits 一对一转给 Dock（受控组件，不改数据）；
    ② 承载 Dock 的 #notice 插槽内容——「还没有任何已登记的关系」这段解释与 AI 生成入口，
       它需要读工作台的边数/圈子数并触发生成，属于本页面的语义，不塞进通用 Dock。
-->
<template>
  <RelationDetailDock
    :node="node"
    :cluster="cluster"
    :source-label="sourceLabel"
    :rows="rows"
    :ranking="ranking"
    :selected-edge-id="selectedEdgeId"
    :refining-id="refiningId"
    :collapsed="collapsed"
    :relation-count="relationCount"
    @toggle="(v) => emit('toggle', v)"
    @locate="(id) => emit('locate', id)"
    @supplement="(name) => emit('supplement', name)"
    @add-relation="(fromKey) => emit('add-relation', fromKey)"
    @edit="(row) => emit('edit', row)"
    @remove="(row) => emit('remove', row)"
    @refine="(row) => emit('refine', row)"
    @pick-relation="(row) => emit('pick-relation', row)"
    @hover-relation="(edgeId) => emit('hover-relation', edgeId)"
    @pick-node="(id) => emit('pick-node', id)"
  >
    <template #notice>
      <div v-if="edgeCount === 0 && !hintDismissed" class="dock-notice">
        <div class="notice-title">还没有任何已登记的关系</div>
        <div class="notice-text">
          图上按世界内核的真实归属（组织 / 血缘 / 职业）分成了 <b>{{ clusterCount }}</b> 个圈子——
          先看「分成哪几拨人」，再补关系。关系一旦产生，连线会自动按互动强度与新鲜度画出来。
        </div>
        <div class="notice-ops">
          <el-button size="small" type="primary" @click="emit('generate', variant === 'tab' ? 'character' : 'project')">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;让 AI 依据世界观识别关系
          </el-button>
          <el-button size="small" link @click="emit('dismiss-hint')">知道了</el-button>
        </div>
      </div>
    </template>
  </RelationDetailDock>
</template>

<script setup>
/**
 * 详情栏外壳：只转发，不加工。
 *
 * <p>数据（选中的人、关系行、排行）由工作台算好传入；操作意图（定位/新增/编辑/删除/精修）
 * 原样上抛。`#notice` 里的「让 AI 依据世界观识别关系」按变体给出 scope（tab=character，
 * page=project），与拆分前逐字一致。</p>
 */
import RelationDetailDock from '../topology/components/RelationDetailDock.vue'

defineProps({
  /** 选中角色（normalizeGraph 形状；null=未选中） */
  node: { type: Object, default: null },
  /** 该角色所属圈子 */
  cluster: { type: Object, default: null },
  /** 圈子判定依据文案 */
  sourceLabel: { type: String, default: '' },
  /** 关系行（relationRowsOf 输出） */
  rows: { type: Array, default: () => [] },
  /** 影响力排行 */
  ranking: { type: Array, default: () => [] },
  /** 当前选中的边 ID */
  selectedEdgeId: { type: String, default: '' },
  /** AI 精修中的关系 id */
  refiningId: { type: [Number, String], default: null },
  /** 是否收起 */
  collapsed: { type: Boolean, default: false },
  /** 关系总数（头部「N 条关系」） */
  relationCount: { type: Number, default: 0 },
  /** 已登记的边数（notice 判定：0 条才解释图为什么长这样） */
  edgeCount: { type: Number, default: 0 },
  /** 圈子个数（notice 文案） */
  clusterCount: { type: Number, default: 0 },
  /** notice 是否已被用户关掉 */
  hintDismissed: { type: Boolean, default: false },
  /** 变体：tab（生成当前角色关系）/ page（生成全项目关系） */
  variant: { type: String, default: 'tab' }
})

const emit = defineEmits([
  'toggle', 'locate', 'supplement', 'add-relation', 'edit', 'remove', 'refine',
  'pick-relation', 'hover-relation', 'pick-node', 'generate', 'dismiss-hint'
])
</script>

<style scoped>
/* 详情栏里的「还没有任何关系」说明（放在侧栏而不是浮在画布上：浮层会盖住节点） */
.dock-notice {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid color-mix(in srgb, var(--accent) 26%, transparent);
  background: color-mix(in srgb, var(--accent) 7%, var(--bg-layer-1));
}
.notice-title { font-size: 0.8rem; font-weight: 700; color: var(--text-primary); }
.notice-text { font-size: 0.74rem; line-height: 1.7; color: var(--text-secondary); }
.notice-ops { display: flex; align-items: center; gap: 6px; margin-top: 2px; }
</style>
