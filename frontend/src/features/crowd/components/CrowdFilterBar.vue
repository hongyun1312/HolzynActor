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

  CrowdFilterBar：普通型人群筛选栏（features/crowd/components）。
  纯提取自 CrowdView.vue 的「筛选条（全部字段可筛：性别/种族/次级种族/归属/职业/所在地/年龄区间/关键词）」：
  控件顺序、宽度、placeholder、class 名与文案逐字保留。
  数据口径：filters 由父级持有（只读 props.filters，字段回写走 update:filters，不就地改 props）；
  下拉候选由外部传入的字段字典条目在本组件内派生；查询/重置/批量删除只发事件，不发请求。
-->
<template>
  <!-- 两行：第一行放「搜索 + 查询/重置」（最常用的入口，按使用习惯放最左），危险操作贴右；
       第二行放全部字段筛选。改前是十多个控件一条 flex-wrap，搜索框被挤到第七个位置、
       批量删除混在筛选里，扫视成本高。 -->
  <div class="filter-bar">
    <div class="fb-row fb-row-main">
      <el-input
        v-model="keywordModel"
        placeholder="搜索名称 / 角色详情"
        clearable
        class="fb-keyword"
        @keyup.enter="emit('search')"
        @clear="emit('search')"
      >
        <template #prefix
          ><el-icon><HIcon name="Search" /></el-icon
        ></template>
      </el-input>
      <el-button type="primary" @click="emit('search')">查询</el-button>
      <el-button @click="emit('reset')">重置</el-button>
      <span class="fb-spacer"></span>
      <el-button type="danger" plain :disabled="!selectionCount" @click="emit('batch-delete')">
        批量删除（{{ selectionCount }}）
      </el-button>
    </div>

    <div class="fb-row">
      <el-select
        v-model="genderModel"
        placeholder="性别"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 96px"
        @change="emit('search')"
      >
        <el-option v-for="g in genderOptions" :key="g" :label="g" :value="g" />
      </el-select>
      <el-select
        v-model="raceModel"
        placeholder="种族"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 104px"
        @change="emit('race-change')"
      >
        <el-option v-for="r in raceOptions" :key="r" :label="r" :value="r" />
      </el-select>
      <el-select
        v-model="subRaceModel"
        placeholder="次级种族"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 112px"
        :disabled="!filters.race"
        @change="emit('search')"
      >
        <el-option v-for="s in subRaceOptions" :key="s" :label="s" :value="s" />
      </el-select>
      <el-select
        v-model="affiliationModel"
        placeholder="归属"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 132px"
        @change="emit('search')"
      >
        <el-option v-for="a in affiliationOptions" :key="a" :label="a" :value="a" />
      </el-select>
      <el-select
        v-model="occupationModel"
        placeholder="职业"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 108px"
        @change="emit('search')"
      >
        <el-option v-for="o in occupationOptions" :key="o" :label="o" :value="o" />
      </el-select>
      <el-select
        v-model="locationModel"
        placeholder="所在地"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 112px"
        @change="emit('search')"
      >
        <el-option v-for="l in locationOptions" :key="l" :label="l" :value="l" />
      </el-select>
      <span class="fb-age">
        <span class="muted">年龄</span>
        <el-input-number
          v-model="ageMinModel"
          :min="0"
          :max="10000"
          controls-position="right"
          placeholder="不限"
          style="width: 92px"
        />
        <span class="muted">~</span>
        <el-input-number
          v-model="ageMaxModel"
          :min="0"
          :max="10000"
          controls-position="right"
          placeholder="不限"
          style="width: 92px"
        />
      </span>
    </div>
  </div>
</template>

<script setup>
/**
 * 筛选栏：性别/种族/次级种族/归属/职业/所在地/年龄区间/关键词 + 查询/重置/批量删除。
 * <p>props.filters 是父级唯一的筛选模型；本组件通过 update:filters 回写整份对象（不修改 props 成员），
 * 因此每次改动的时序与原实现一致（改完立即查询）。</p>
 */
import { computed } from 'vue'
import { GENDER_OPTIONS, unique } from '../crowdMeta'

const props = defineProps({
  /** 筛选模型（父级 reactive；字段回写走 update:filters 整份替换） */
  filters: { type: Object, required: true },
  /** 种族字段字典条目（含 level1/level2，用于派生种族与次级种族候选） */
  raceEntries: { type: Array, default: () => [] },
  /** 归属字段字典条目 */
  affiliationEntries: { type: Array, default: () => [] },
  /** 职业字段字典条目 */
  occupationEntries: { type: Array, default: () => [] },
  /** 所在地候选（世界观地点表 + 既有居民地点） */
  locationOptions: { type: Array, default: () => [] },
  /** 表格已勾选行数（批量删除按钮的计数与可用性） */
  selectionCount: { type: Number, default: 0 }
})

const emit = defineEmits(['search', 'reset', 'race-change', 'batch-delete', 'update:filters'])

/** 性别候选（与编辑弹窗共用同一份常量） */
const genderOptions = GENDER_OPTIONS

/** 筛选字段 → 可 v-model 的读写代理（读 props.filters，写回整份对象）。 */
function filterModel(key) {
  return computed({
    get: () => props.filters[key],
    set: (v) => emit('update:filters', { ...props.filters, [key]: v })
  })
}

const genderModel = filterModel('gender')
const raceModel = filterModel('race')
const subRaceModel = filterModel('subRace')
const affiliationModel = filterModel('affiliation')
const occupationModel = filterModel('occupation')
const locationModel = filterModel('location')
const ageMinModel = filterModel('ageMin')
const ageMaxModel = filterModel('ageMax')
const keywordModel = filterModel('keyword')

/** 筛选/编辑下拉选项（取自字段字典，去重保序）。 */
const raceOptions = computed(() => unique(props.raceEntries.map((r) => r.level1)))
const subRaceOptions = computed(() =>
  unique(
    props.raceEntries
      .filter((r) => !props.filters.race || r.level1 === props.filters.race)
      .map((r) => r.level2)
      .filter(Boolean)
  )
)
const affiliationOptions = computed(() => unique(props.affiliationEntries.map((r) => r.level1)))
const occupationOptions = computed(() => unique(props.occupationEntries.map((r) => r.level1)))
</script>

<style scoped>
.filter-bar {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 14px;
}
.fb-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.fb-keyword {
  width: 260px;
}
.fb-spacer {
  flex: 1 1 auto;
}
.fb-age {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.fb-row :deep(.el-button + .el-button) {
  margin-left: 0;
}
.muted {
  color: var(--text-secondary);
  font-size: 0.8rem;
}
/* 窄屏：搜索框与筛选控件各自整行，避免挤成残缺一行 */
@media (max-width: 900px) {
  .fb-keyword {
    width: 100%;
  }
}
</style>
