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
  <WorkspaceSplit storage-key="wg.characters" :panes="panes" @close-pane="onClosePane">
    <template #pane-list>
      <el-segmented v-model="typeModel" :options="charTypeOptions" size="small" class="wg-seg" @change="reloadCharacters" />
      <el-select
        v-model="locationModel"
        size="small"
        clearable
        placeholder="按所在地点筛选"
        class="wg-select"
        @change="reloadCharacters"
      >
        <el-option v-for="l in locations" :key="l.id" :label="l.name" :value="l.id" />
      </el-select>
      <div class="wg-scroll">
        <div
          v-for="c in characters"
          :key="c.id"
          class="wg-list-item"
          :class="{ 'is-active': activeCharacterId === c.id }"
          @click="onOpenCharacter(c.id)"
          @contextmenu.prevent="onNodeMenu($event, c)"
        >
          <span class="wg-list-name">{{ c.name }}</span>
          <span class="wg-list-tag">{{ charTypeLabel(c.type) }}</span>
          <el-tag v-if="c.controller === 'player'" size="small" type="success" effect="light">玩家</el-tag>
        </div>
        <div v-if="!characters.length && !loadingList" class="wg-empty">无匹配角色</div>
      </div>
    </template>

    <template #pane-detail>
      <div v-loading="loadingDetail" class="wg-main">
        <div v-if="!characterView" class="wg-empty">左侧选一个角色，查看「档案 / 所在位置 / 关系 / 所属组织 / 参与事件」。</div>
        <template v-else>
          <div class="wg-detail-head">
            <div class="wg-detail-title">
              {{ characterView.character?.name }}
              <el-tag v-if="characterView.character?.controller === 'player'" size="small" type="success" effect="light" class="wg-mini">玩家</el-tag>
              <el-tag v-if="characterView.character?.isProtagonist" size="small" type="danger" effect="light" class="wg-mini">主角</el-tag>
              <el-tag v-if="characterView.character?.stage" size="small" type="warning" effect="plain" class="wg-mini">{{ characterView.character.stage }}</el-tag>
            </div>
            <div class="wg-detail-tags">
              <el-tag size="small" effect="plain">{{ characterView.character?.ref }}</el-tag>
              <el-tag size="small" effect="plain" type="info">{{ charTypeLabel(characterView.character?.type) }}</el-tag>
            </div>
          </div>

          <div class="wg-kv">
            <div class="wg-kv-item"><span class="wg-kv-label">头衔</span><span>{{ characterView.character?.title || '—' }}</span></div>
            <div class="wg-kv-item"><span class="wg-kv-label">职业</span><span>{{ characterView.character?.occupation || '—' }}</span></div>
            <div class="wg-kv-item"><span class="wg-kv-label">归属</span><span>{{ characterView.character?.affiliation || '—' }}</span></div>
            <div class="wg-kv-item"><span class="wg-kv-label">位置</span><span>{{ characterView.location?.name || characterView.character?.location || '未知' }}</span></div>
          </div>

          <div class="wg-section-title">关系（{{ characterView.relations?.length || 0 }}）</div>
          <el-table v-if="characterView.relations?.length" :data="characterView.relations" size="small" class="wg-table">
            <el-table-column label="对方" min-width="110">
              <template #default="{ row }">
                {{ row.fromRef === characterView.character?.ref ? row.toName : row.fromName }}
              </template>
            </el-table-column>
            <el-table-column prop="relationType" label="关系" width="110" />
            <el-table-column prop="affinity" label="好感" width="80" />
            <el-table-column prop="trust" label="信任" width="80" />
            <el-table-column prop="relationState" label="状态" min-width="100" show-overflow-tooltip />
            <el-table-column prop="description" label="说明" min-width="180" show-overflow-tooltip />
          </el-table>
          <div v-else class="wg-dim">无</div>

          <div class="wg-section-title">所属组织（{{ characterView.factions?.length || 0 }}）</div>
          <div class="wg-chips">
            <el-tag
              v-for="f in characterView.factions || []" :key="f.id" size="small" effect="light" class="wg-chip"
              title="点开：在右侧并置查看该势力（不影响当前角色）" @click="onOpenChild('faction', f.id, f.name, 'characters')"
            >{{ f.name }}<template v-if="f.memberCount != null"> · {{ f.memberCount }} 人</template></el-tag>
            <span v-if="!characterView.factions?.length" class="wg-dim">无</span>
          </div>

          <div class="wg-section-title">参与事件（{{ characterView.events?.length || 0 }}）</div>
          <div v-if="!characterView.events?.length" class="wg-dim">无</div>
          <div v-for="e in characterView.events || []" :key="e.id" class="wg-row">
            <el-tag size="small" effect="plain" class="wg-kind">{{ kindLabel(e.kind) }}</el-tag>
            <span class="wg-row-main">{{ e.title }}</span>
            <span class="wg-row-sub">{{ fmtHour(e.gameHour) }}</span>
          </div>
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
 * 世界图谱 · 角色切面（筛选 + 列表 + 详情 + 并置的关联对象栏）。
 *
 * <p>R6-A4 纯提取：WorkspaceSplit 的面板键、插槽名、筛选控件、class 名与文案与拆分前逐字一致；
 * 筛选态（charType / charLocationId）仍由页面 composable 持有，本组件通过 v-model 契约读写，
 * 变更时上报 `reload-characters`（与原来的 `@change="loadCharacters"` 同一时机）。</p>
 */
import { computed } from 'vue'
import WorkspaceSplit from '@/shared/layout/WorkspaceSplit.vue'
import GraphChildCard from '@/features/observe/components/GraphChildCard.vue'

const props = defineProps({
  /** WorkspaceSplit 面板描述（含并置栏） */
  panes: { type: Array, default: () => [] },
  /** 全量地点（地点筛选下拉） */
  locations: { type: Array, default: () => [] },
  /** 角色列表（已按筛选取回） */
  characters: { type: Array, default: () => [] },
  /** 当前选中角色 id */
  activeCharacterId: { type: [Number, String], default: null },
  /** 角色视角聚合 */
  characterView: { type: Object, default: null },
  /** 列表加载态 */
  loadingList: { type: Boolean, default: false },
  /** 详情加载态 */
  loadingDetail: { type: Boolean, default: false },
  /** 角色类型筛选（v-model:char-type） */
  charType: { type: String, default: '' },
  /** 角色地点筛选（v-model:char-location-id） */
  charLocationId: { type: [Number, String], default: null },
  /** 角色类型筛选项 */
  charTypeOptions: { type: Array, default: () => [] },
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
  /** 角色类型中文名 */
  charTypeLabel: { type: Function, required: true },
  /** 游戏小时格式化 */
  fmtHour: { type: Function, required: true },
  /** 列表项右键菜单（共享交互，实现仍在 composable） */
  openNodeMenu: { type: Function, required: true }
})

const emit = defineEmits([
  'close-pane', 'update:charType', 'update:charLocationId', 'reload-characters', 'open-character', 'open-child', 'open-tab'
])

/** 角色类型筛选（读写页面状态，不复制一份本地 ref） */
const typeModel = computed({
  get: () => props.charType,
  set: (v) => emit('update:charType', v)
})
/** 角色地点筛选 */
const locationModel = computed({
  get: () => props.charLocationId,
  set: (v) => emit('update:charLocationId', v)
})

/** 关闭并置栏（载荷沿用 WorkspaceSplit 的面板键） */
function onClosePane(key) {
  emit('close-pane', key)
}

/** 筛选变化 → 重新取角色列表（与原来的 @change 同一时机） */
function reloadCharacters() {
  emit('reload-characters')
}

/** 打开角色详情 */
function onOpenCharacter(id) {
  emit('open-character', id)
}

/** 右键菜单：打开详情复用点击行为 */
function onNodeMenu(ev, node) {
  props.openNodeMenu(ev, '角色', node, () => emit('open-character', node.id))
}

/** 所属组织 → 页面并置第三栏 */
function onOpenChild(kind, id, name, owner) {
  emit('open-child', kind, id, name, owner)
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
.wg-seg { margin-bottom: 8px; }
.wg-select { width: 100%; }
/* 自包含滚动盒：地图谱页是查询台，长列表（20+ 地点 / 100+ 普通角色）不应把整页撑到几屏高。
   注意这里**不是**被禁的 `calc(100vh − N)` 魔法高度——不依赖外壳任何高度，只是给列表一个上限。 */
.wg-scroll { max-height: min(560px, 60vh); overflow-y: auto; }
.wg-list-item {
  display: flex; align-items: center; justify-content: space-between;
  gap: 8px; padding: 7px 10px; border-radius: 8px; cursor: pointer; transition: background 0.15s;
}
.wg-list-item:hover { background: var(--bg-hover); }
.wg-list-item.is-active { background: var(--el-color-primary-light-9); box-shadow: inset 2px 0 0 var(--el-color-primary); }
.wg-list-name { font-size: 13px; color: var(--text-primary); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.wg-list-tag { font-size: 12.5px; color: var(--text-secondary); white-space: nowrap; }
.wg-main {
  /* 内边距已由 WorkspaceSplit 的面板体提供（统一 10px），这里只保留最小高度与收缩约束 */
  min-width: 0; min-height: 200px;
}

/* ===== 详情 ===== */
.wg-detail-head {
  display: flex; align-items: center; justify-content: space-between;
  gap: 12px; flex-wrap: wrap; margin-bottom: 10px;
}
.wg-detail-title {
  font-size: 16px; font-weight: 600; color: var(--text-primary);
  display: flex; align-items: center; gap: 6px;
}
.wg-mini { transform: scale(0.9); }
.wg-detail-tags { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-section-title {
  font-size: 13px; font-weight: 600; color: var(--text-primary);
  margin: 14px 0 8px; padding-left: 8px; border-left: 3px solid var(--el-color-primary);
}
.wg-chips { display: flex; gap: 6px; flex-wrap: wrap; }
.wg-chip { cursor: pointer; }
.wg-kv { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px 18px; }
.wg-kv-item { display: flex; gap: 8px; font-size: 13px; color: var(--text-primary); min-width: 0; }
.wg-kv-label { color: var(--text-secondary); flex: none; min-width: 56px; }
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
