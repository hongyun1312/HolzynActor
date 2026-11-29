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

  ModelTable：单行模型表（features/settings/components）。
  纯提取自 ModelApiSettings 的「模型 / 类别 / 上下文 / 启用 / 操作」区：表头 + 行 + 空态。
  本组件不发请求：改类别 / 改上下文 / 启停 / ⋯ 菜单一律 emit 给页面，由 composable 落库。
  类别过滤与「某类别下没有模型」的文案留在本组件内（纯展示映射）。
-->
<template>
  <div class="pm-legend">
    <span>模型</span>
    <span>类别</span>
    <span>上下文</span>
    <span class="pm-enable">启用</span>
    <span></span>
  </div>
  <div class="pm-rows">
    <div v-for="m in visibleModels" :key="m.id" class="pm-row">
      <span class="pm-name-cell">
        <span class="pm-name mono" :title="m.remark ? m.name + '（' + m.remark + '）' : m.name">{{ m.name }}</span>
        <el-tag v-if="m.isDefault === 1" size="small" type="primary" effect="light" class="pm-def">默认</el-tag>
        <span v-if="isBusy(m)" class="pm-saving">保存中…</span>
      </span>
      <el-select
        :model-value="m.role || 'text'"
        size="small"
        class="pm-role"
        :disabled="!!isBusy(m)"
        @change="(role) => emit('role-change', m, role)"
      >
        <el-option v-for="role in roleOrder" :key="role" :label="ROLE_META[role].label" :value="role" />
      </el-select>
      <el-input
        :model-value="drafts[modelKey(m)]"
        size="small"
        class="pm-ctx"
        placeholder="如 128K"
        :disabled="!!isBusy(m)"
        @update:model-value="(text) => emit('ctx-input', modelKey(m), text)"
        @change="(text) => emit('ctx-change', m, text)"
      />
      <el-switch
        :model-value="m.enabled === 1"
        size="small"
        :disabled="!!isBusy(m)"
        @change="(val) => emit('model-toggle', m, val)"
      />
      <el-dropdown trigger="click" @command="(cmd) => emit('model-command', cmd, m)">
        <button type="button" class="icon-btn" title="更多操作"><span class="dots">···</span></button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="test">测试连接</el-dropdown-item>
            <el-dropdown-item v-if="m.isDefault !== 1" command="default">设为该类别默认</el-dropdown-item>
            <el-dropdown-item command="edit" divided>编辑名称 / 备注</el-dropdown-item>
            <el-dropdown-item command="delete" divided>删除模型</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
    <div v-if="!models.length" class="pm-empty muted">
      还没有模型：点下方「获取接口模型」一次导入，或「添加模型」手动填。
    </div>
    <div v-else-if="!visibleModels.length" class="pm-empty muted">
      该供应商下没有「{{ roleMeta(roleFilter).label }}」，点上方「全部」查看其它类别。
    </div>
  </div>
</template>

<script setup>
/**
 * 单行模型表（模型 · 类别 · 上下文 · 启用 · ⋯）。
 *
 * <p>props 全部只读；改类别 / 改上下文 / 启停 / 「⋯」命令都通过 emit 上报。
 * 上下文输入框的草稿值由页面持有（重载后要统一重置），这里只负责显示与回写。</p>
 */
import { computed } from 'vue'
import { ROLE_META, roleOrder, roleMeta } from '../modelApiMeta'

const props = defineProps({
  /** 供应商稳定 key（拼草稿 key / 行保存标记用） */
  providerKey: { type: String, default: '' },
  /** 该供应商下的全部模型（过滤前的原始数组） */
  models: { type: Array, default: () => [] },
  /** 当前类别过滤：''=全部；roleFilter 为空时展示全部行 */
  roleFilter: { type: String, default: '' },
  /** 上下文容量草稿：`${供应商key}:${模型id}` -> 展示串 */
  drafts: { type: Object, default: () => ({}) },
  /** 正在行内保存的行 key；仅当与本行 key 相同才算忙碌 */
  busyKey: { type: String, default: '' }
})

const emit = defineEmits(['role-change', 'ctx-input', 'ctx-change', 'model-toggle', 'model-command'])

/** 当前应展示的模型行（受类别过滤影响） */
const visibleModels = computed(() => {
  if (!props.roleFilter) return props.models
  return props.models.filter((m) => (m.role || 'text') === props.roleFilter)
})

/** 某模型行的草稿 key（与页面 ctxKey 同口径） */
function modelKey(m) {
  return `${props.providerKey}:${m?.id}`
}

/** 该行是否正在保存 */
function isBusy(m) {
  return !!props.busyKey && props.busyKey === modelKey(m)
}
</script>

<style scoped>
/* ===== 模型单行表 ===== */
.pm-legend,
.pm-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 104px 112px 46px 30px;
  align-items: center;
  gap: 8px;
}
.pm-legend {
  padding: 6px 6px 4px;
  font-size: 0.76rem;
  color: var(--text-secondary);
  border-bottom: 1px solid var(--border-l1);
}
.pm-enable {
  text-align: center;
}
.pm-rows {
  display: flex;
  flex-direction: column;
}
.pm-row {
  padding: 4px 6px;
  border-radius: var(--radius-md, 8px);
  min-height: 38px;
}
.pm-row:hover {
  background: var(--bg-layer-2, rgba(0, 0, 0, 0.03));
}
.pm-name-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.pm-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 0.86rem;
  color: var(--text-primary);
}
.pm-def {
  flex-shrink: 0;
}
.pm-saving {
  flex-shrink: 0;
  font-size: 0.72rem;
  color: var(--text-placeholder);
}
.pm-role,
.pm-ctx {
  width: 100%;
}
.pm-empty {
  padding: 10px 6px 6px;
}

/* 「⋯」按钮：与供应商卡片头的 icon-btn 同款（scoped 样式无法跨组件继承，故在此重复声明） */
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

.muted {
  color: var(--text-placeholder);
  font-size: var(--density-font-sm, 0.82rem);
}
.mono {
  font-family: var(--font-mono, ui-monospace, SFMono-Regular, Consolas, monospace);
}
</style>
