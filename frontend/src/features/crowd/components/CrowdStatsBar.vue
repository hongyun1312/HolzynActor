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

  CrowdStatsBar：普通型人群统计条（features/crowd/components）。
  纯提取自 CrowdView.vue 的「统计条（按主/次分类字段分布 + 归属分布）」：
  结构、class 名、文案与拆分前逐字一致；「字段码 → 中文」的映射是本组件的展示细节，
  收在这里计算，不再由父级传函数或传标签。
-->
<template>
  <div class="stats-row">
    <div class="stat-total">
      <span class="stat-total-label">居民总数</span>
      <span class="stat-total-value">{{ stats.total || 0 }}</span>
    </div>
    <span class="stat-sep"></span>
    <div class="stats-block">
      <span class="stats-label">{{ primaryFieldLabel }}分布</span>
      <span v-for="[v, cnt] in primaryEntries" :key="'p-' + v" class="stat-chip">
        {{ v }}<b>{{ cnt }}</b>
      </span>
      <span v-if="!primaryEntries.length" class="muted">未配置主分类字段</span>
    </div>
    <div class="stats-block">
      <span class="stats-label">{{ secondaryFieldLabel }}分布</span>
      <span v-for="[v, cnt] in secondaryEntries" :key="'s-' + v" class="stat-chip">
        {{ v }}<b>{{ cnt }}</b>
      </span>
      <span v-if="!secondaryEntries.length" class="muted">未配置次分类字段</span>
    </div>
    <!-- 「归属分布」：主分类字段就是「归属」时不重复展示（上面那块已经列过）；
         主分类是职业/种族的世界里它才补上「人住在哪个势力」。 -->
    <div v-if="showAffiliation" class="stats-block">
      <span class="stats-label">归属分布</span>
      <span v-for="[v, cnt] in affiliationEntries" :key="'a-' + v" class="stat-chip">
        {{ v }}<b>{{ cnt }}</b>
      </span>
    </div>
  </div>
</template>

<script setup>
/**
 * 统计条：居民总数 + 主/次分类字段分布 + 归属分布 Top 5。
 * <p>纯展示：不发请求、不持有业务状态；props.stats 与 topAffiliations 均由页面 composable 提供。</p>
 */
import { computed } from 'vue'
import { fieldLabel } from '../crowdMeta'

const props = defineProps({
  /** 统计 VO：{ total, byPrimary, bySecondary, byAffiliation, primaryField, secondaryField } */
  stats: { type: Object, default: () => ({}) },
  /** 归属分布 Top 5（[名称, 数量] 对）——主分类字段不是「归属」时，用它补一块归属分布 */
  topAffiliations: { type: Array, default: () => [] }
})

/** 主分类字段中文标签（字段码未知时原样回显） */
const primaryFieldLabel = computed(() => fieldLabel(props.stats.primaryField))
/** 次分类字段中文标签（字段码未知时原样回显） */
const secondaryFieldLabel = computed(() => fieldLabel(props.stats.secondaryField))

/**
 * 分布条目 → [名称, 数量] 对，剔除空值。
 *
 * <p>为什么必须剔：未填归属/职业的居民会被统计成空键（服务端按字段值分组，空串和 null 各成一档），
 * 直接渲染就是几个没有文字的彩色空 chip——看起来像页面坏了，实际是「这批人没填这一栏」。</p>
 *
 * @param {object} by 值 → 数量 的分布对象
 * @return {Array<[string, number]>} 非空条目（按数量倒序）
 */
function entriesOf(by) {
  return Object.entries(by || {})
    .filter(([name, cnt]) => name != null && String(name).trim() && Number(cnt) > 0)
    .sort((a, b) => b[1] - a[1])
}

const primaryEntries = computed(() => entriesOf(props.stats.byPrimary))
const secondaryEntries = computed(() => entriesOf(props.stats.bySecondary))

/**
 * 归属分布（Top 5 优先，缺省回退全量分布）。
 *
 * <p>什么时候显示：主分类字段**不是**归属时才有增量信息。多数世界的主分类字段就是「归属」，
 * 上面那块已经列过一遍——一屏里同一句话出现两次，正是本轮要去掉的冗余；而主分类改成
 * 职业/种族的世界上，这一块仍然补上「人住在哪个势力」，所以不能直接删掉。</p>
 */
const affiliationEntries = computed(() =>
  props.topAffiliations && props.topAffiliations.length
    ? entriesOf(Object.fromEntries(props.topAffiliations))
    : entriesOf(props.stats.byAffiliation)
)
const showAffiliation = computed(
  () => props.stats.primaryField !== 'affiliation' && affiliationEntries.value.length > 0
)
</script>

<style scoped>
/* 统计条：总数 + 主/次分类分布。原先用 el-tag 呈现，在玻璃主题下标签底色与卡片同色、
   文字只剩一层浅灰，整块看起来是空的；改成自带底色的圆角 chip，只用主题令牌，
   亮/暗两套主题都不依赖 el-tag 的 light-9 色阶。 */
.stats-row {
  display: flex;
  align-items: center;
  gap: var(--space-4, 16px);
  padding: 10px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--surface-content, var(--bg-layer-1));
  flex-wrap: wrap;
}
.stat-total {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex: none;
}
.stat-total-label {
  font-size: 0.75rem;
  color: var(--text-secondary);
}
.stat-total-value {
  font-size: 1.25rem;
  font-weight: 600;
  line-height: 1.1;
  color: var(--text-primary);
}
.stat-sep {
  width: 1px;
  align-self: stretch;
  background: var(--border-l1);
  flex: none;
}
.stats-block {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  min-width: 0;
}
.stats-label {
  font-size: 0.75rem;
  color: var(--text-secondary);
}
.stat-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 8px;
  border: 1px solid var(--border-l1);
  border-radius: 999px;
  background: var(--surface-content-2, var(--bg-layer-2));
  font-size: 0.78rem;
  line-height: 1.6;
  color: var(--text-primary);
  white-space: nowrap;
}
.stat-chip b {
  font-weight: 600;
  color: var(--text-secondary);
}
.muted {
  color: var(--text-secondary);
  font-size: 0.8rem;
}
</style>
