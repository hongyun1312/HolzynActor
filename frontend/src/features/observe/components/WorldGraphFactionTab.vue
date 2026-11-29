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
  <WorkspaceSplit
    storage-key="wg.factions"
    :panes="panes"
    @close-pane="onClosePane"
  >
    <template #pane-list>
      <div
        v-for="f in factions"
        :key="f.id"
        class="wg-list-item"
        :class="{ 'is-active': activeFactionId === f.id }"
        @click="onOpenFaction(f.id)"
        @contextmenu.prevent="onNodeMenu($event, f)"
      >
        <span class="wg-list-name">{{ f.name }}</span>
        <span class="wg-list-tag">{{ f.memberCount ?? 0 }} 人</span>
      </div>
      <div v-if="!factions.length && !loadingList" class="wg-empty">暂无势力</div>
    </template>

    <template #pane-detail>
      <div v-loading="loadingDetail" class="wg-main">
        <div v-if="!factionView" class="wg-empty">左侧选一个势力，查看「成员 / 组织间关系」。</div>
        <template v-else>
          <div class="wg-detail-head">
            <div class="wg-detail-title">{{ factionView.faction?.name }}</div>
            <div class="wg-detail-tags">
              <el-tag size="small" effect="plain">{{ factionView.faction?.type || '—' }}</el-tag>
              <el-tag size="small" effect="plain" :type="factionView.faction?.status === 'active' ? 'success' : 'info'">
                {{ factionView.faction?.status || '—' }}
              </el-tag>
              <el-tag size="small" effect="plain" type="warning">影响力 {{ fmtNum(factionView.faction?.influence) }}</el-tag>
            </div>
          </div>

          <div class="wg-section-title">成员（{{ factionView.members?.length || 0 }}）</div>
          <el-table v-if="factionView.members?.length" :data="factionView.members" size="small" class="wg-table">
            <el-table-column label="成员" min-width="120">
              <template #default="{ row }">
                <span
                  class="wg-link"
                  title="点开：在右侧并置查看该角色（不影响当前势力）"
                  @click="onOpenChild('character', row.actorId, row.actorName, 'factions')"
                >{{ row.actorName }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="actorRef" label="标识" width="120" />
            <el-table-column prop="role" label="角色" width="120" />
            <el-table-column prop="influence" label="影响力" width="100" />
            <el-table-column prop="status" label="状态" width="100" />
          </el-table>
          <div v-else class="wg-dim">无</div>

          <div class="wg-section-title">组织间关系分</div>
          <div v-if="factionRelationRows.length" class="wg-chips">
            <el-tag v-for="r in factionRelationRows" :key="r.key" size="small" effect="plain" class="wg-chip is-static">
              {{ r.key }} · {{ r.value }}
            </el-tag>
          </div>
          <div v-else class="wg-dim">无</div>
        </template>
      </div>
    </template>

    <template #pane-child>
      <GraphChildCard
        :target="childTarget"
        :character-view="childCharView"
        :faction-view="childFactionView"
        :loading="childLoading"
        @open-tab="onOpenTab"
      />
    </template>
  </WorkspaceSplit>
</template>

<script setup>
/**
 * 世界图谱 · 势力切面（列表 + 详情 + 并置的关联对象栏）。
 *
 * <p>R6-A4 纯提取：WorkspaceSplit 的面板键、插槽名、class 名与文案与拆分前逐字一致；
 * 成员行点开角色仍走页面的并置逻辑（不在本组件复制一份取数）。</p>
 */
import WorkspaceSplit from '@/shared/layout/WorkspaceSplit.vue'
import GraphChildCard from '@/features/observe/components/GraphChildCard.vue'

const props = defineProps({
  /** WorkspaceSplit 面板描述（含并置栏） */
  panes: { type: Array, default: () => [] },
  /** 势力列表 */
  factions: { type: Array, default: () => [] },
  /** 当前选中势力 id */
  activeFactionId: { type: [Number, String], default: null },
  /** 势力视角聚合 */
  factionView: { type: Object, default: null },
  /** 组织间关系分（Map → 列表） */
  factionRelationRows: { type: Array, default: () => [] },
  /** 列表加载态 */
  loadingList: { type: Boolean, default: false },
  /** 详情加载态 */
  loadingDetail: { type: Boolean, default: false },
  /** 并置栏目标 */
  childTarget: { type: Object, default: null },
  /** 并置栏角色视角数据 */
  childCharView: { type: Object, default: null },
  /** 并置栏势力视角数据 */
  childFactionView: { type: Object, default: null },
  /** 并置栏加载态 */
  childLoading: { type: Boolean, default: false },
  /** 数字格式化（保留 2 位，空值显示 —） */
  fmtNum: { type: Function, required: true },
  /** 列表项右键菜单（共享交互，实现仍在 composable） */
  openNodeMenu: { type: Function, required: true }
})

const emit = defineEmits(['close-pane', 'open-faction', 'open-child', 'open-tab'])

/** 关闭并置栏（载荷沿用 WorkspaceSplit 的面板键） */
function onClosePane(key) {
  emit('close-pane', key)
}

/** 打开势力详情 */
function onOpenFaction(id) {
  emit('open-faction', id)
}

/** 右键菜单：打开详情复用点击行为 */
function onNodeMenu(ev, node) {
  props.openNodeMenu(ev, '势力', node, () => emit('open-faction', node.id))
}

/** 成员行 → 页面并置第三栏 */
function onOpenChild(kind, id, name, owner) {
  emit('open-child', kind, id, name, owner)
}

/** 并置栏跳转到完整切面 */
function onOpenTab(tabKey, id) {
  emit('open-tab', tabKey, id)
}
</script>

<style scoped>
/* ===== 左列表 + 右详情（页内双栏，宽度走全局令牌） ===== */
/* 双栏/三栏几何已交给 WorkspaceSplit（并置 / 拖宽 / 折叠 / 记忆），页面不再自写 grid。
   上一版这里是 `grid-template-columns: 260px 1fr`——宽度不可调、不可折叠、刷新即回默认。 */
.wg-main {
  /* 内边距已由 WorkspaceSplit 的面板体提供（统一 10px），这里只保留最小高度与收缩约束 */
  min-width: 0;
  min-height: 200px;
}
.wg-list-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 7px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s;
}
.wg-list-item:hover {
  background: var(--bg-hover);
}
.wg-list-item.is-active {
  background: var(--el-color-primary-light-9);
  box-shadow: inset 2px 0 0 var(--el-color-primary);
}
.wg-list-name {
  font-size: 13px;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wg-list-tag {
  font-size: 12.5px;
  color: var(--text-secondary);
  white-space: nowrap;
}

/* ===== 详情 ===== */
.wg-detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.wg-detail-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
  display: flex;
  align-items: center;
  gap: 6px;
}
.wg-detail-tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.wg-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 14px 0 8px;
  padding-left: 8px;
  border-left: 3px solid var(--el-color-primary);
}
.wg-table {
  width: 100%;
}
.wg-chips {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.wg-chip {
  cursor: pointer;
}
.wg-chip.is-static {
  cursor: default;
}
/* 表格里的可点实体名（点开「并置」面板；不改变表格语义，故用链接样式而非按钮） */
.wg-link {
  color: var(--color-primary, var(--el-color-primary));
  cursor: pointer;
}
.wg-link:hover {
  text-decoration: underline;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: 12px;
}
.wg-empty {
  padding: 22px 0;
  text-align: center;
  color: var(--text-secondary);
  font-size: 13px;
}
</style>
