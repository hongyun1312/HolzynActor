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
  <WorkspaceSplit storage-key="wg.locations" :panes="panes" @close-pane="onClosePane">
    <template #pane-list>
      <div
        v-for="l in locations"
        :key="l.id"
        class="wg-list-item"
        :class="{ 'is-active': activeLocationId === l.id }"
        @click="onOpenLocation(l.id)"
        @contextmenu.prevent="onNodeMenu($event, l)"
      >
        <span class="wg-list-name">{{ l.name }}</span>
        <span class="wg-list-tag">{{ l.type || '—' }}</span>
      </div>
      <div v-if="!locations.length && !loadingList" class="wg-empty">暂无地点</div>
    </template>

    <template #pane-detail>
      <div v-loading="loadingDetail" class="wg-main">
        <div v-if="!locationView" class="wg-empty">左侧选一个地点，查看「在场角色 / 近期事件 / 关联实体」。</div>
        <template v-else>
          <div class="wg-detail-head">
            <div class="wg-detail-title">{{ locationView.location?.name }}</div>
            <div class="wg-detail-tags">
              <el-tag size="small" effect="plain">{{ locationView.location?.type || '—' }}</el-tag>
              <el-tag size="small" effect="plain" type="info">重要度 {{ locationView.location?.importance ?? '—' }}</el-tag>
            </div>
          </div>
          <div v-if="locationView.location?.intro" class="wg-detail-desc">{{ locationView.location.intro }}</div>

          <div class="wg-section-title">在场角色（{{ locationView.characters?.length || 0 }}）</div>
          <div class="wg-chips">
            <el-tag
              v-for="c in locationView.characters || []"
              :key="c.id"
              size="small"
              effect="light"
              class="wg-chip"
              title="点开：在右侧并置查看该角色（不影响当前地点）"
              @click="onOpenCharacter(c)"
            >{{ c.name }}</el-tag>
            <span v-if="!locationView.characters?.length" class="wg-dim">无</span>
          </div>

          <div class="wg-section-title">近期事件（{{ locationView.events?.length || 0 }}）</div>
          <div v-if="!locationView.events?.length" class="wg-dim">无</div>
          <div v-for="e in locationView.events || []" :key="e.id" class="wg-row">
            <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
            <span class="wg-row-main">{{ e.title }}</span>
            <span class="wg-row-sub">{{ fmtHour(e.gameHour) }}</span>
          </div>

          <div class="wg-section-title">关联实体状态（{{ locationView.entities?.length || 0 }}）</div>
          <el-table v-if="locationView.entities?.length" :data="locationView.entities" size="small" class="wg-table">
            <el-table-column prop="name" label="实体" min-width="120" />
            <el-table-column prop="entityType" label="类型" width="110" />
            <el-table-column prop="currentState" label="当前状态" min-width="160" show-overflow-tooltip />
            <el-table-column prop="recentChange" label="近期变化" min-width="160" show-overflow-tooltip />
          </el-table>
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
 * 世界图谱 · 地点切面（列表 + 详情 + 并置的关联对象栏）。
 *
 * <p>R6-A4 纯提取：WorkspaceSplit 的面板键、插槽名、class 名、事件与文案与拆分前逐字一致；
 * 取数与并置数据仍由页面 composable 提供，本组件只渲染并上报动作。</p>
 */
import WorkspaceSplit from '@/shared/layout/WorkspaceSplit.vue'
import GraphChildCard from '@/features/observe/components/GraphChildCard.vue'

const props = defineProps({
  /** WorkspaceSplit 面板描述（含并置栏） */
  panes: { type: Array, default: () => [] },
  /** 地点列表 */
  locations: { type: Array, default: () => [] },
  /** 当前选中地点 id */
  activeLocationId: { type: [Number, String], default: null },
  /** 地点视角聚合 */
  locationView: { type: Object, default: null },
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
  /** 事件类型中文名 */
  kindLabel: { type: Function, required: true },
  /** 游戏小时格式化 */
  fmtHour: { type: Function, required: true },
  /** 列表项右键菜单（共享交互，实现仍在 composable） */
  openNodeMenu: { type: Function, required: true }
})

const emit = defineEmits(['close-pane', 'open-location', 'open-character', 'open-tab'])

/** 关闭并置栏（载荷沿用 WorkspaceSplit 的面板键） */
function onClosePane(key) {
  emit('close-pane', key)
}

/** 打开地点详情 */
function onOpenLocation(id) {
  emit('open-location', id)
}

/** 右键菜单：打开详情复用点击行为 */
function onNodeMenu(ev, node) {
  props.openNodeMenu(ev, '地点', node, () => emit('open-location', node.id))
}

/** 在场角色 → 页面并置第三栏 */
function onOpenCharacter(c) {
  emit('open-character', c)
}

/** 并置栏跳转到完整切面 */
function onOpenTab(tabKey, id) {
  emit('open-tab', tabKey, id)
}
</script>

<style scoped>
/* 为满足拆分后单文件 ≤300 行，本文件的样式表按规则紧凑排版：选择器与声明与拆分前一致，仅换行方式不同。 */
/* ===== 左列表 + 右详情（页内双栏，宽度走全局令牌） ===== */
/* 双栏/三栏几何已交给 WorkspaceSplit（并置 / 拖宽 / 折叠 / 记忆），页面不再自写 grid。
   上一版这里是 `grid-template-columns: 260px 1fr`——宽度不可调、不可折叠、刷新即回默认。 */
.wg-main {
  /* 内边距已由 WorkspaceSplit 的面板体提供（统一 10px），这里只保留最小高度与收缩约束 */
  min-width: 0; min-height: 200px;
}
.wg-list-item {
  display: flex; align-items: center; justify-content: space-between;
  gap: 8px; padding: 7px 10px; border-radius: 8px; cursor: pointer; transition: background 0.15s;
}
.wg-list-item:hover { background: var(--bg-hover); }
.wg-list-item.is-active { background: var(--el-color-primary-light-9); box-shadow: inset 2px 0 0 var(--el-color-primary); }
.wg-list-name { font-size: 13px; color: var(--text-primary); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.wg-list-tag { font-size: 12.5px; color: var(--text-secondary); white-space: nowrap; }

/* ===== 详情 ===== */
.wg-detail-head {
  display: flex; align-items: center; justify-content: space-between;
  gap: 12px; flex-wrap: wrap; margin-bottom: 10px;
}
.wg-detail-title {
  font-size: 16px; font-weight: 600; color: var(--text-primary);
  display: flex; align-items: center; gap: 6px;
}
.wg-detail-tags { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-detail-desc {
  font-size: 13px; line-height: 1.75; color: var(--text-regular);
  margin-bottom: 10px; white-space: pre-wrap;
}
.wg-section-title {
  font-size: 13px; font-weight: 600; color: var(--text-primary);
  margin: 14px 0 8px; padding-left: 8px; border-left: 3px solid var(--el-color-primary);
}
.wg-chips { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-chip { cursor: pointer; }
.wg-table { width: 100%; }

/* ===== 列表行 ===== */
.wg-row {
  display: flex; align-items: center; gap: 10px; padding: 6px 0;
  border-bottom: 1px dashed var(--border-color); min-width: 0;
}
.wg-row:last-child { border-bottom: none; }
.wg-row-main {
  flex: 1; min-width: 0; font-size: 13px; color: var(--text-primary);
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.wg-row-sub { font-size: 12px; color: var(--text-secondary); white-space: nowrap; }
.wg-kind { flex: none; }
.wg-dim { color: var(--text-secondary); font-size: 12px; }
.wg-empty { padding: 22px 0; text-align: center; color: var(--text-secondary); font-size: 13px; }
</style>
