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

  ModelProviderSection：一个供应商一张卡（features/settings/components）。
  纯提取自 ModelApiSettings 的供应商卡片：卡头（名称 / 默认·用户级标记 / 主机 · Key 尾 4 位 · 模型数 /
  测试·编辑·更多）+ 卡内待导入区 + 模型表（ModelTable）+ 页脚（获取接口模型 / 添加模型 / 类别摘要）。
  本组件不发请求：连通性测试、拉取接口模型、批量导入、编辑 / 删除供应商一律 emit 给页面。
-->
<template>
  <section class="pv-card">
    <header class="pv-head">
      <button
        type="button"
        class="pv-chev-btn"
        :title="collapsed ? '展开模型' : '收起模型'"
        @click="emit('collapse-toggle')"
      >
        <span class="pv-chev" :class="{ open: !collapsed }"></span>
      </button>
      <div class="pv-id">
        <span class="pv-name">{{ provider.name }}</span>
        <el-tag v-if="provider.isDefault === 1" size="small" type="primary" effect="light">默认</el-tag>
        <el-tag v-if="isUserScope && projectMode" size="small" type="info" effect="plain">用户级</el-tag>
        <el-tag v-if="provider.enabled !== 1" size="small" type="warning" effect="plain">已停用</el-tag>
      </div>
      <div class="pv-meta">
        <span class="mono">{{ hostOf(provider.baseUrl) }}</span>
        <span class="sep">·</span>
        <span>API Key {{ provider.apiKeyMasked || '未设置' }}</span>
        <span class="sep">·</span>
        <span>{{ models.length }} 个模型</span>
      </div>
      <div class="pv-actions">
        <el-button size="small" :loading="testing" @click="emit('test')">
          <el-icon><HIcon name="Connection" /></el-icon>&nbsp;测试连接
        </el-button>
        <el-button size="small" @click="emit('edit')">编辑</el-button>
        <el-dropdown trigger="click" @command="(cmd) => emit('provider-command', cmd)">
          <button type="button" class="icon-btn" title="更多操作">
            <el-icon><HIcon name="MoreFilled" /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-if="canSetDefault" command="default">设为默认供应商</el-dropdown-item>
              <el-dropdown-item command="delete" divided>删除供应商</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>

    <div v-show="!collapsed" class="pv-body">
      <!-- 待导入区：「获取接口模型」成功后在这里展开，不再弹"添加模型"窗。
           每行可选类别（默认按名字猜文本/向量）与上下文容量，勾选后批量添加。 -->
      <div v-if="remote" class="imp">
        <div class="imp-head">
          <span class="imp-title">
            接口返回 <b>{{ remote.ids.length }}</b> 个模型<template v-if="pendingCount"
              >，待添加 {{ pendingCount }}</template
            >
          </span>
          <span class="imp-hint muted">· 上下文容量可填 128K / 1M，留空表示未知</span>
          <div class="imp-actions">
            <el-button link size="small" @click="emit('toggle-all')">{{ allChecked ? '取消全选' : '全选' }}</el-button>
            <el-button size="small" @click="emit('close-remote')">收起</el-button>
            <el-button
              size="small"
              type="primary"
              :loading="importing"
              :disabled="!checkedCount"
              @click="emit('import')"
            >
              添加所选<template v-if="checkedCount"> {{ checkedCount }}</template>
            </el-button>
          </div>
        </div>
        <div class="imp-rows">
          <div v-for="r in remoteRows" :key="r.name" class="imp-row">
            <el-checkbox v-model="r.checked" />
            <span class="imp-name mono" :title="r.name">{{ r.name }}</span>
            <el-select v-model="r.role" size="small" class="imp-role">
              <el-option v-for="role in roleOrder" :key="role" :label="ROLE_META[role].label" :value="role" />
            </el-select>
            <el-input v-model="r.ctx" size="small" class="imp-ctx" placeholder="上下文，如 128K" />
          </div>
          <div v-if="!pendingCount" class="imp-none muted">接口返回的模型都已在下面了。</div>
        </div>
      </div>

      <!-- 单行模型表：模型 / 类别 / 上下文 / 启用 / 操作（操作收进 ⋯ 菜单，避免与信息重叠） -->
      <ModelTable
        :provider-key="providerKey"
        :models="models"
        :role-filter="roleFilter"
        :drafts="drafts"
        :busy-key="busyKey"
        @role-change="(m, role) => emit('role-change', m, role)"
        @ctx-input="(key, text) => emit('ctx-input', key, text)"
        @ctx-change="(m, text) => emit('ctx-change', m, text)"
        @model-toggle="(m, enabled) => emit('model-toggle', m, enabled)"
        @model-command="(cmd, m) => emit('model-command', cmd, m)"
      />

      <footer class="pv-foot">
        <el-button size="small" :loading="fetching" @click="emit('fetch')">
          <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;获取接口模型
        </el-button>
        <el-button size="small" type="primary" @click="emit('add-model')">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;添加模型
        </el-button>
        <span class="pv-foot-hint muted">{{ roleSummary }}</span>
      </footer>
    </div>
  </section>
</template>

<script setup>
/**
 * 供应商卡片区块（一个供应商一张卡）。
 *
 * <p>props 全部只读：供应商本体、待导入面板状态、各类 loading 标记与上下文草稿都由页面传入；
 * 卡片内的折叠、类别计数摘要、主机名解析、用户级判定是纯展示映射，留在本组件内。
 * emits 见 defineEmits：请求一律由页面/composable 发出，本组件不 import 任何 api。</p>
 */
import { computed } from 'vue'
import { ROLE_META, roleOrder, modelList, countByRole } from '../modelApiMeta'
import ModelTable from './ModelTable.vue'

const props = defineProps({
  /** 供应商（列表行，含 _scope / _projectId / models） */
  provider: { type: Object, required: true },
  /** 供应商稳定 key（`user:1` / `project:3`，拼草稿 key、比较 loading 用） */
  providerKey: { type: String, default: '' },
  /** 项目空间模式（用户级行的默认由全局设置管理） */
  projectMode: { type: Boolean, default: false },
  /** 当前类别过滤（''=全部），透传给模型表 */
  roleFilter: { type: String, default: '' },
  /** 模型区是否收起 */
  collapsed: { type: Boolean, default: false },
  /** 待导入面板状态（null=收起） */
  remote: { type: Object, default: null },
  /** 待导入行（已排除该供应商下已有的同名模型） */
  remoteRows: { type: Array, default: () => [] },
  /** 待导入行数 */
  pendingCount: { type: Number, default: 0 },
  /** 已勾选的待导入行数 */
  checkedCount: { type: Number, default: 0 },
  /** 待导入行是否全选 */
  allChecked: { type: Boolean, default: false },
  /** 「测试连接」进行中 */
  testing: { type: Boolean, default: false },
  /** 「获取接口模型」进行中 */
  fetching: { type: Boolean, default: false },
  /** 批量导入进行中 */
  importing: { type: Boolean, default: false },
  /** 正在行内保存的行 key */
  busyKey: { type: String, default: '' },
  /** 上下文容量草稿：`供应商key:模型id` -> 展示串 */
  drafts: { type: Object, default: () => ({}) }
})

const emit = defineEmits([
  'collapse-toggle',
  'test',
  'edit',
  'provider-command',
  'fetch',
  'close-remote',
  'toggle-all',
  'import',
  'add-model',
  'role-change',
  'ctx-input',
  'ctx-change',
  'model-toggle',
  'model-command'
])

/** 供应商下的模型数组（接口可能不返回） */
const models = computed(() => modelList(props.provider))

/** 行作用域：user / project */
function scopeOfRow(row) {
  return row._scope === 'user' ? 'user' : 'project'
}

/** 该行是否用户级（用户级行不设默认，标题上打「用户级」标记） */
const isUserScope = computed(() => scopeOfRow(props.provider) === 'user')

/** Base URL 的主机名（卡片摘要用，解析失败退回原文） */
function hostOf(baseUrl) {
  if (!baseUrl) return '—'
  try {
    return new URL(baseUrl).host
  } catch (_) {
    return baseUrl
  }
}

/** 「设为默认」仅非默认、且项目模式下用户级行不可（用户级默认由全局设置管理） */
const canSetDefault = computed(() => props.provider.isDefault !== 1 && !(props.projectMode && isUserScope.value))

/** 页脚一行摘要："文本 2 · 向量 1 · 决策 0" */
const roleSummary = computed(() =>
  roleOrder.map((r) => `${ROLE_META[r].label.replace('模型', '')} ${countByRole(props.provider, r)}`).join(' · ')
)
</script>

<style scoped>
/* ===== 供应商卡片 ===== */
.pv-card {
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  overflow: hidden;
}
.pv-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 12px;
  flex-wrap: wrap;
}
.pv-chev-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: pointer;
  color: var(--text-secondary);
}
/* 折叠箭头用 CSS 雪佛龙：HIcon 的 ArrowDown/ArrowUp 被映射成抽屉图标（AGENTS §8.3.9） */
.pv-chev {
  display: inline-block;
  width: 7px;
  height: 7px;
  border-right: 1.6px solid currentColor;
  border-bottom: 1.6px solid currentColor;
  transform: rotate(-45deg);
  transition: transform 0.15s ease;
  margin-bottom: 2px;
}
.pv-chev.open {
  transform: rotate(45deg);
  margin-bottom: -2px;
}
.pv-id {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.pv-name {
  font-weight: 600;
  color: var(--text-primary);
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pv-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex: 1 1 220px;
  font-size: var(--density-font-sm, 0.82rem);
  color: var(--text-secondary);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.pv-meta .sep {
  opacity: 0.5;
}
.pv-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: auto;
  flex-shrink: 0;
}
.pv-body {
  padding: 0 12px 12px;
}
.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  padding: 0;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 8px);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  line-height: 1;
}
.icon-btn:hover {
  color: var(--brand-primary, #165dff);
  border-color: var(--brand-primary, #165dff);
}
.icon-btn .dots {
  font-size: 0.95rem;
  letter-spacing: 1px;
}

/* ===== 待导入列表 ===== */
/* 待导入区：用比卡片更实的面（--bg-layer-1）+ 品牌色虚线框，避免在浅色玻璃背景上
   一行行输入框和文字被背后的场景图吃掉对比度。 */
.imp {
  margin: 2px 0 10px;
  padding: 8px 10px 6px;
  border: 1px dashed var(--brand-primary, #165dff);
  border-radius: var(--radius-md, 8px);
  background: var(--bg-layer-1);
}
.imp-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.imp-title {
  font-size: var(--density-font-sm, 0.86rem);
  color: var(--text-primary);
}
.imp-hint {
  flex: 1 1 200px;
}
.imp-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: auto;
}
.imp-rows {
  max-height: 232px;
  overflow: auto;
  margin-top: 6px;
}
.imp-row {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr) 108px 132px;
  align-items: center;
  gap: 8px;
  padding: 2px 0;
}
.imp-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 0.84rem;
}
.imp-none {
  padding: 4px 0 2px;
}

/* ===== 页脚 ===== */
.pv-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--border-l1);
  flex-wrap: wrap;
}
.pv-foot-hint {
  margin-left: auto;
  color: var(--text-secondary);
}

.muted {
  color: var(--text-placeholder);
  font-size: var(--density-font-sm, 0.82rem);
}
.mono {
  font-family: var(--font-mono, ui-monospace, SFMono-Regular, Consolas, monospace);
}
</style>
