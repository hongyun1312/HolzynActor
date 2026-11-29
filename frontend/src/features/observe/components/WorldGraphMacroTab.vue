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
  <div v-loading="loading" class="wg-pane">
    <div class="wg-counts">
      <div v-for="m in macroCells" :key="m.label" class="wg-count tech-card">
        <div class="wg-count-num">{{ m.value }}</div>
        <div class="wg-count-label">{{ m.label }}</div>
      </div>
    </div>
    <div class="wg-card tech-card">
      <div class="wg-card-title">物资与民心</div>
      <div class="wg-kv is-two">
        <div class="wg-kv-item"><span class="wg-kv-label">人口</span><span>{{ macro?.population ?? '—' }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">粮价</span><span>{{ fmtNum(macro?.grainPrice) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">粮库存</span><span>{{ fmtNum(macro?.grainStock) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">粮食产出</span><span>{{ fmtNum(macro?.grainProduction) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">市场活跃度</span><span>{{ fmtNum(macro?.marketActivity) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">钱庄存款</span><span>{{ fmtNum(macro?.bankDeposit) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">货币存量</span><span>{{ fmtNum(macro?.currencySupply) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">民怨</span><span>{{ fmtNum(macro?.grievance) }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">季节</span><span>{{ macro?.season || '—' }}</span></div>
        <div class="wg-kv-item"><span class="wg-kv-label">收成系数</span><span>{{ fmtNum(macro?.harvestFactor) }}</span></div>
      </div>
      <div v-if="macro?.summary" class="wg-summary">{{ macro.summary }}</div>
      <div class="wg-macro-top">
        <span v-if="macro?.topFaction">最强势力：<b>{{ macro.topFaction }}</b></span>
        <span v-if="macro?.topIssue">当前议题：<b>{{ macro.topIssue }}</b></span>
      </div>
    </div>
    <div class="wg-dim wg-note">
      说明：宏观节点是「世界级快照」，由引擎按当前游戏时刻投影；数值口径以世界设定（世界详情）与演化控制台为准，图谱只做只读展示。
    </div>
  </div>
</template>

<script setup>
/**
 * 世界图谱 · 宏观切面（宏观指标卡 + 物资与民心 + 口径说明）。
 *
 * <p>R6-A4 纯提取：指标卡、键值表、class 名与说明文案与拆分前逐字一致；指标值仍由页面
 * composable 派生（宏观切面数据优先，缺省回退总览里的宏观摘要）。</p>
 */
defineProps({
  /** 宏观节点加载态 */
  loading: { type: Boolean, default: false },
  /** 宏观节点 */
  macro: { type: Object, default: null },
  /** 宏观指标卡 */
  macroCells: { type: Array, default: () => [] },
  /** 数字格式化（保留 2 位，空值显示 —） */
  fmtNum: { type: Function, required: true }
})
</script>

<style scoped>
.wg-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}

/* ===== 指标卡 ===== */
.wg-counts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  gap: 12px;
}
.wg-count {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.wg-count-num {
  font-size: 22px;
  font-weight: 600;
  color: var(--text-primary);
}
.wg-count-label {
  font-size: 12px;
  color: var(--text-secondary);
}

/* ===== 通用卡片 ===== */
.wg-card {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}
.wg-card-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

/* ===== 宏观 ===== */
.wg-summary {
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-regular);
  background: var(--bg-hover);
  border-radius: 8px;
  padding: 10px 12px;
}
.wg-macro-top {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--text-regular);
}
.wg-kv {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 18px;
}
.wg-kv.is-two {
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
}
.wg-kv-item {
  display: flex;
  gap: 8px;
  font-size: 13px;
  color: var(--text-primary);
  min-width: 0;
}
.wg-kv-label {
  color: var(--text-secondary);
  flex: none;
  min-width: 56px;
}
.wg-dim {
  color: var(--text-secondary);
  font-size: 12px;
}
.wg-note {
  line-height: 1.7;
}
</style>
