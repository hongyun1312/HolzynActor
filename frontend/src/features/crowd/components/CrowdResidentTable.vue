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

  CrowdResidentTable：普通型居民表格 + 分页（features/crowd/components）。
  纯提取自 CrowdView.vue 的「居民表格 + 分页」：列顺序/宽度/min-width/固定列、可排序标记、
  空态文案与分页 layout/页长选项全部逐字保留。
  只展示与发事件：勾选、排序、行内查看/生成关系、编辑、删除、翻页全部由父级处理。
-->
<template>
  <!-- 包一层纵向 flex：表格吃掉剩余高度、分页固定在底部（原来是「表格 + 分页」两个根节点，
       整页只能靠页面滚动，滚动到 960 以下就看不到分页） -->
  <div class="crt">
    <el-table
      v-loading="loading"
      :data="list"
      height="100%"
      size="default"
      border
      stripe
      @selection-change="(sel) => emit('selection-change', sel)"
      @sort-change="(payload) => emit('sort-change', payload)"
      empty-text="暂无普通型 NPC，点击右上角「AI 生成居民」开始"
    >
      <el-table-column type="selection" width="44" />
      <el-table-column prop="name" label="名称" width="92" sortable="custom" show-overflow-tooltip />
      <el-table-column prop="gender" label="性别" width="68" sortable="custom" />
      <!-- 种族 + 次级种族合并成一列（「妖族 · 风狸」）：两列分列时要吃掉 160px，
         11 列挤在一屏内后「角色详情」只剩五六个字；合并后次级种族仍可查（筛选栏保留）。
         116 → 130：1280/1440 下「人族 · 云梯民」这类六字组合会吃到省略号，宽度从归属/职业各让 8px。 -->
      <el-table-column prop="race" label="种族" width="130" sortable="custom" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.race || '—' }}</span>
          <span v-if="row.subRace" class="cell-sub"> · {{ row.subRace }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="age" label="年龄" width="68" sortable="custom" />
      <el-table-column prop="affiliation" label="归属" width="100" sortable="custom" show-overflow-tooltip />
      <el-table-column prop="occupation" label="职业" width="96" sortable="custom" show-overflow-tooltip />
      <el-table-column label="所在地" width="108" sortable="custom" prop="location" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.location">{{ row.location }}</span>
          <span v-else>—</span>
          <!-- 归一状态改成一个勾（原先是一枚「已归一」标签，108px 里和地名抢成两行）；
               文案沿用远端改名后的「已落位」，放进 title 而不是再占一格宽度 -->
          <span v-if="row.locationId" class="loc-ok" title="已落位（匹配世界观地点表）">✓</span>
        </template>
      </el-table-column>
      <!-- 角色详情：改前 min-width 100 + 单行省略，实际只显示「石老栓在沉岛…」六个字；
         改成两行折行（61 字上限），行高 44→56 仍在规范区间，悬停看全文。 -->
      <el-table-column label="角色详情" min-width="176">
        <template #default="{ row }">
          <span v-if="row.detail" class="cell-detail" :title="row.detail">{{ row.detail }}</span>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="72">
        <template #default="{ row }">
          <el-tag size="small" :type="stateType(row.state)" effect="plain">{{ stateText(row.state) }}</el-tag>
        </template>
      </el-table-column>
      <!-- 操作：改前是「关系(110) + 操作(80)」两列固定右侧，两个按钮在 110px 里换行、
         行高被撑到两行；合并成一列，行内两个高频动作（关系/生成）+ 溢出菜单（编辑/删除），
         一行放下且不遮挡右侧滚动区域。 -->
      <el-table-column label="操作" width="144" fixed="right">
        <template #default="{ row }">
          <div class="row-ops">
            <el-button size="small" text type="primary" @click="emit('relation-view', row)">关系</el-button>
            <el-button
              size="small"
              text
              type="warning"
              :loading="row._relLoading"
              @click="emit('relation-generate', row)"
            >
              生成
            </el-button>
            <el-dropdown trigger="click" placement="bottom-end" class="row-more" @command="(c) => onRowCommand(c, row)">
              <el-button size="small" text class="row-more-btn" title="更多操作">⋯</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="edit">编辑档案</el-dropdown-item>
                  <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <!-- 分页 -->
    <div class="pager">
      <el-pagination
        layout="total, sizes, prev, pager, next"
        :total="total"
        :page-size="size"
        :current-page="page"
        :page-sizes="[10, 20, 50, 100]"
        background
        @size-change="(s) => emit('size-change', s)"
        @current-change="(p) => emit('page-change', p)"
      />
    </div>
  </div>
</template>

<script setup>
/**
 * 居民表格 + 分页。
 * <p>纯展示：列表数据、加载态与分页游标都是 props；动作（编辑/删除/关系/排序/翻页/勾选）只发事件。
 * 状态码 → 文案/徽标的映射是本组件的展示细节（原实现即在视图内），收在这里，不跨组件传函数。</p>
 */
defineProps({
  /** 当前页居民列表 */
  list: { type: Array, default: () => [] },
  /** 表格 loading */
  loading: { type: Boolean, default: false },
  /** 总条数（分页 total） */
  total: { type: Number, default: 0 },
  /** 当前页（分页 current-page） */
  page: { type: Number, default: 1 },
  /** 每页条数（分页 page-size） */
  size: { type: Number, default: 20 }
})

const emit = defineEmits([
  'selection-change',
  'sort-change',
  'edit',
  'delete',
  'relation-view',
  'relation-generate',
  'size-change',
  'page-change'
])

/**
 * 居民状态文案。
 *
 * <p>状态码来自 {@code actor_state.activity_state}，历史数据里还混着 {@code work}/{@code eat}/{@code sleep}
 * 这类旧码；未收录的码原样显示会让同一列出现中英混杂，因此这里给出常用码的中文，其余回退到
 * 「空闲」而不是空标签——空标签在表格里就是一条没有文字的色块，看起来像渲染失败。</p>
 *
 * <p>合并来源：远端 188/189 次补全的旧码映射（work/walking/sleeping 等），跨 rebase 保留。</p>
 */
function stateText(s) {
  const map = {
    idle: '空闲',
    walk: '行走',
    walking: '行走',
    stop: '驻足',
    talk: '交谈',
    rest: '休息',
    sleeping: '睡觉',
    sleep: '睡觉',
    work: '劳作',
    working: '劳作',
    eat: '进食',
    eatting: '进食',
    move: '移动'
  }
  const text = map[s]
  if (text) return text
  return typeof s === 'string' && s.trim() ? s : '空闲'
}

/** 溢出菜单 → 已有事件（编辑/删除），不新增行为。 */
function onRowCommand(command, row) {
  if (command === 'edit') emit('edit', row)
  else if (command === 'delete') emit('delete', row)
}

/** 居民状态徽标 type。 */
function stateType(s) {
  return { idle: 'info', walk: 'primary', stop: 'success', talk: 'warning', rest: 'info' }[s] || 'info'
}
</script>

<style scoped>
.crt {
  display: flex;
  flex-direction: column;
  gap: var(--space-2, 8px);
  min-height: 0;
  flex: 1 1 auto;
}
.crt :deep(.el-table) {
  flex: 1 1 auto;
  min-height: 0;
}
/* 行内操作：一行放下，按钮之间不留 el-button 默认间距 */
.row-ops {
  display: flex;
  align-items: center;
  gap: 2px;
  white-space: nowrap;
}
.row-ops :deep(.el-button + .el-button) {
  margin-left: 0;
}
.row-ops :deep(.el-button.is-text) {
  padding: 0 4px;
}
.cell-sub {
  color: var(--text-secondary);
}
.loc-ok {
  margin-left: 4px;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--el-color-success, #67c23a);
  cursor: help;
}
.cell-detail {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 0.8rem;
  line-height: 1.5;
  color: var(--text-secondary);
}
.row-more {
  margin-left: 2px;
}
.row-more-btn {
  padding: 0 4px !important;
  font-weight: 700;
  letter-spacing: 1px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  flex: none;
}
</style>
