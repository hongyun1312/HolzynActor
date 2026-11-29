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

  角色页 · 左栏（类型筛选 + 角色列表 + AI 捏人入口）。
  R6-A4 施工图 §4.4.2 纯提取：DOM 层级 / class 名 / 元素顺序与拆分前逐字一致。

  状态归属（为什么这里是纯展示）：
    · filteredChars / typeFilter 整体留在 useCharacterSelection（父组件），本组件只收 props——
      筛选状态若在这里再存一份，父组件用筛选结果时就会出现两份真相（R6-A4 高危点 4）；
    · 选中态同样在 composable（左栏、右栏 Tab、关系拓扑三处共享），本组件只 emit select-character；
    · 「新增/编辑」「删除」「一键生成」都只是把意图上报，弹窗与 AI 调用留在父组件。
-->
<template>
  <div class="char-side">
    <div class="side-header">
      <span>NPC 角色（{{ characters.length }}）</span>
      <div class="side-header-actions">
        <el-button size="small" type="primary" plain @click="emit('open-cast')">
          <el-icon><HIcon name="MagicStick" /></el-icon>AI 生成
        </el-button>
        <el-button size="small" type="primary" text @click="emit('open-char-dialog')"><el-icon><HIcon name="Plus" /></el-icon>新增</el-button>
      </div>
    </div>
    <div class="side-filter">
      <el-select v-model="typeFilter" size="small" clearable placeholder="类型筛选" style="width: 100%">
        <el-option label="特殊型 NPC" value="special" />
        <el-option label="普通型" value="common" />
      </el-select>
    </div>
    <div v-if="filteredChars.length === 0" class="side-empty">暂无角色，点击「新增」添加</div>
    <div v-else class="char-list">
      <div
        v-for="ch in filteredChars"
        :key="ch.id"
        class="char-item"
        :class="{ active: currentChar?.id === ch.id }"
        @click="emit('select-character', ch)"
      >
        <el-avatar :size="34" class="char-avatar">{{ ch.name?.charAt(0) }}</el-avatar>
        <div class="char-meta">
          <div class="char-name">
            {{ ch.name }}
            <el-tag v-if="ch.isProtagonist === 1" size="small" type="danger">主角</el-tag>
          </div>
          <div class="char-title">
            {{ ch.title || '—' }}
            <el-tag v-if="ch.type === 'common'" size="small" type="info">普通型</el-tag>
          </div>
        </div>
        <div class="char-ops" @click.stop>
          <el-button size="small" text type="primary" @click="emit('open-char-dialog', ch)">编辑</el-button>
          <el-button size="small" text type="danger" @click="emit('remove-character', ch)">删除</el-button>
        </div>
      </div>
    </div>
    <div class="side-foot">
      <el-button type="primary" :loading="generatingAll" :disabled="characters.length === 0" size="small" style="width: 100%" @click="emit('generate-all')">
        <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;一键生成全部角色档案
      </el-button>
    </div>
  </div>
</template>

<script setup>
/**
 * 左栏角色列表（R6-A4 §4.4.2，从 CharacterView.vue 模板「左栏：角色列表」区块整页搬迁）。
 * <p>输入：筛选后的列表 + 当前选中 + 筛选词 + 批量生成中态；输出：五个意图事件。
 * 本组件不发任何接口请求，也不持有任何筛选/选中状态（见文件头注释）。</p>
 */
import { computed } from 'vue'

const props = defineProps({
  /** 全部角色（只用于「NPC 角色（N）」计数与一键生成按钮的禁用态） */
  characters: { type: Array, default: () => [] },
  /** 类型筛选后的角色列表（筛选在 useCharacterSelection，只有一份） */
  filteredChars: { type: Array, default: () => [] },
  /** 当前选中角色（高亮 .active） */
  currentChar: { type: Object, default: null },
  /** 类型筛选值（v-model:type-filter 透传，状态在父组件） */
  typeFilter: { type: String, default: null },
  /** 一键生成全部角色档案进行中 */
  generatingAll: { type: Boolean, default: false }
})
const emit = defineEmits([
  'update:typeFilter', 'select-character', 'open-char-dialog', 'remove-character', 'generate-all', 'open-cast'
])

/** 筛选值双向绑定代理（状态仍由父组件/composable 持有，避免第二份） */
const typeFilter = computed({
  get: () => props.typeFilter,
  set: (v) => emit('update:typeFilter', v)
})
</script>

<style scoped>
/* 左栏 */
/* 左栏宽度统一取页内双栏令牌（原写死 300px；需特例时在页面内覆盖并注明原因） */
.char-side { width: var(--page-aside-w, 260px); background: var(--bg-layer-1); border-radius: var(--radius-lg); border: 1px solid var(--border-light); padding: 12px; display: flex; flex-direction: column; overflow-y: auto; flex-shrink: 0; }
.side-header { display: flex; align-items: center; justify-content: space-between; font-weight: 600; color: var(--text-primary); padding: 4px 2px 8px; }
.side-filter { margin-bottom: 8px; }
.side-empty { color: var(--text-secondary); font-size: 0.82rem; padding: 12px 4px; }
.char-list { flex: 1; display: flex; flex-direction: column; gap: 4px; overflow-y: auto; }
.char-item { padding: 8px 10px; border-radius: var(--radius-sm); cursor: pointer; display: flex; align-items: center; gap: 10px; transition: background 0.15s; }
.char-item:hover { background: var(--bg-hover, var(--bg-layer-2)); }
.char-item.active { background: var(--primary-bg, #ecf5ff); }
.char-avatar { flex-shrink: 0; background: var(--brand-gradient); color: #fff; }
.char-meta { flex: 1; min-width: 0; }
.char-name { font-size: 0.88rem; font-weight: 600; display: flex; align-items: center; gap: 4px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.char-title { font-size: 0.75rem; color: var(--text-secondary); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.char-ops { display: flex; gap: 2px; opacity: 0; transition: opacity .15s; flex-shrink: 0; }
.char-item:hover .char-ops { opacity: 1; }
.side-foot { border-top: 1px solid var(--border-light); padding-top: 10px; }
/* ==================== AI 生成角色（入口按钮所在行） ==================== */
.side-header-actions { display: flex; align-items: center; gap: 4px; }
</style>
