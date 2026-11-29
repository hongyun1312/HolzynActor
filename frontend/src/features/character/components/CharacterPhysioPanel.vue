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

  角色详情 · 「状态」Tab（M3 内部状态 + M4 历史曲线；R6-A4 施工图 §4.4.2 纯提取）。

  为什么自持数据：状态数据只有本 Tab 一个使用者（needs / 心情 / 主导情绪 / PAD / urgency / 曲线），
  与 CharacterMemoryPanel 同款「一个切面 = 一个自持面板」；父组件不再持有 npcState / stHistory，也就没有两份状态。
  加载时机（R6-A4 高危点 2）：pane 本身已带 lazy（AGENTS §8.3.5），本组件再用 active + character.id 两个 watch
  精确复刻拆分前的触发点——「切到本 Tab 拉一次」「停留本 Tab 期间换角色重拉」「点刷新重拉」，挂载即全量加载被彻底排除。
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState size="inline" icon="ic_public_contacts" title="从左侧选择一个角色查看详情" />
  </div>
  <template v-else>
    <div class="st-ops">
      <span class="st-hint">内部状态来自 actor_npc_state（世界引擎逐小时驱动 / 决策时写回）；需求越低越急</span>
      <el-button size="small" text type="primary" :loading="stateLoading" @click="loadNpcState">
        <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;刷新
      </el-button>
    </div>

    <!-- 空态：接口无数据（旧 jar 无端点或该角色从未驱动） -->
    <div v-if="!npcState" class="st-empty">
      <EmptyState
        v-if="!stateLoading"
        size="page"
        icon="ic_public_brightness"
        title="还没有内部状态数据"
        desc="需求、心情、情绪与疲劳由世界引擎在推进时写入。世界开始推进后回到本页即可看到。"
      />
    </div>

    <template v-else>
      <!-- urgency 紧急预警 -->
      <div v-if="npcState.urgencyLevel > 0" class="st-urgent" :class="'lv' + Math.min(3, npcState.urgencyLevel)">
        <el-icon><HIcon name="Warning" /></el-icon>
        <div class="st-urgent-body">
          <div class="st-urgent-title">紧急状态 · 等级 {{ npcState.urgencyLevel }}{{ npcState.urgencyText ? ' · ' + npcState.urgencyText : '' }}</div>
          <div class="st-urgent-sub">NPC 将优先处理该需求，可能打断当前行动</div>
        </div>
      </div>
      <div class="st-grid">
        <!-- 生理四需 + 健康 + 心情 -->
        <div class="st-card">
          <div class="st-card-title">生理需求</div>
          <div class="st-needs">
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">饥饿</span><span class="st-need-val" :class="stNeedTone(npcState.hunger)">{{ npcState.hunger ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['饥饿']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.hunger ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.hunger)" />
            </div>
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">口渴</span><span class="st-need-val" :class="stNeedTone(npcState.thirst)">{{ npcState.thirst ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['口渴']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.thirst ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.thirst)" />
            </div>
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">精力 / 疲劳</span><span class="st-need-val" :class="stNeedTone(npcState.energy)">{{ npcState.energy ?? '—' }}<i>疲劳 {{ npcState.fatigue ?? '—' }}</i></span></div>
              <el-progress :percentage="npcState.energy ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.energy)" />
            </div>
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">膀胱</span><span class="st-need-val" :class="stNeedTone(npcState.bladder)">{{ npcState.bladder ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['膀胱']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.bladder ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.bladder)" />
            </div>
          </div>
        </div>
        <!-- 扩展需求 -->
        <div class="st-card">
          <div class="st-card-title">扩展需求</div>
          <div class="st-needs">
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">健康</span><span class="st-need-val" :class="stNeedTone(npcState.health)">{{ npcState.health ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['健康']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.health ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.health)" />
            </div>
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">清洁</span><span class="st-need-val" :class="stNeedTone(npcState.hygiene)">{{ npcState.hygiene ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['清洁']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.hygiene ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.hygiene)" />
            </div>
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">社交</span><span class="st-need-val" :class="stNeedTone(npcState.social)">{{ npcState.social ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['社交']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.social ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.social)" />
            </div>
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">趣味</span><span class="st-need-val" :class="stNeedTone(npcState.fun)">{{ npcState.fun ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['趣味']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.fun ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.fun)" />
            </div>
            <div class="st-need">
              <div class="st-need-head"><span class="st-need-name">舒适</span><span class="st-need-val" :class="stNeedTone(npcState.comfort)">{{ npcState.comfort ?? '—' }}<i>{{ (npcState.needLabels && npcState.needLabels['舒适']) || '' }}</i></span></div>
              <el-progress :percentage="npcState.comfort ?? 0" :stroke-width="8" :show-text="false" :color="stNeedColor(npcState.comfort)" />
            </div>
            <div v-if="npcState.envModifier != null" class="st-envmod">
              环境心情修正：<b :class="npcState.envModifier >= 0 ? 'pos' : 'neg'">{{ npcState.envModifier >= 0 ? '+' : '' }}{{ npcState.envModifier }}</b>
            </div>
          </div>
        </div>
        <!-- 心情 + 主导情绪 -->
        <div class="st-card">
          <div class="st-card-title">心情与情绪</div>
          <div class="st-mood">
            <div class="st-need-head">
              <span class="st-need-name">心情</span>
              <span class="st-need-val">{{ npcState.mood ?? '—' }}<i>{{ stMoodText(npcState.mood) }}</i></span>
            </div>
            <el-progress :percentage="npcState.mood ?? 0" :stroke-width="8" :show-text="false" :color="stMoodColor(npcState.mood)" />
          </div>
          <div class="st-emotion">
            <div class="st-emotion-row">
              <span class="st-emotion-label">主导情绪</span>
              <el-tag size="small" :type="stEmotionTag(npcState.dominantEmotion)" effect="dark">{{ stEmotionLabel(npcState.dominantEmotion) }}</el-tag>
              <span v-if="npcState.emotionLabelExplicit === 1" class="st-explicit" title="AI 显式评估标签">AI 评估</span>
            </div>
            <div class="st-emotion-row">
              <span class="st-emotion-label">强度</span>
              <el-progress :percentage="npcState.emotionIntensity ?? 0" :stroke-width="8" :show-text="true" :color="stNeedColor(npcState.emotionIntensity)" style="flex:1" />
            </div>
          </div>
          <!-- PAD 三维 -->
          <div class="st-pad">
            <div class="st-pad-title">PAD 情绪维度</div>
            <div class="st-pad-row">
              <span class="st-pad-axis">愉悦 P</span>
              <el-progress :percentage="stPadPercent(npcState.emotionPleasure)" :stroke-width="8" :show-text="false" :color="stPadColor(npcState.emotionPleasure)" style="flex:1" />
              <span class="st-pad-val" :class="stPadColorClass(npcState.emotionPleasure)">{{ stFmtPad(npcState.emotionPleasure) }}</span>
            </div>
            <div class="st-pad-row">
              <span class="st-pad-axis">唤醒 A</span>
              <el-progress :percentage="stPadPercent(npcState.emotionArousal)" :stroke-width="8" :show-text="false" :color="stPadColor(npcState.emotionArousal)" style="flex:1" />
              <span class="st-pad-val" :class="stPadColorClass(npcState.emotionArousal)">{{ stFmtPad(npcState.emotionArousal) }}</span>
            </div>
            <div class="st-pad-row">
              <span class="st-pad-axis">支配 D</span>
              <el-progress :percentage="stPadPercent(npcState.emotionDominance)" :stroke-width="8" :show-text="false" :color="stPadColor(npcState.emotionDominance)" style="flex:1" />
              <span class="st-pad-val" :class="stPadColorClass(npcState.emotionDominance)">{{ stFmtPad(npcState.emotionDominance) }}</span>
            </div>
          </div>
        </div>
        <!-- 元信息 -->
        <div class="st-card">
          <div class="st-card-title">状态元信息</div>
          <div class="st-meta">
            <div class="st-meta-row"><span>NPC 类型</span><b>{{ npcState.npcType === 'special' ? '特殊 NPC' : '人群 NPC' }}</b></div>
            <div class="st-meta-row"><span>引用</span><b class="mono">{{ npcState.npcRef }}</b></div>
            <div class="st-meta-row"><span>游戏时刻</span><b>{{ fmtGameClock(npcState.gameSecond) }}</b></div>
            <div class="st-meta-row"><span>最近进食</span><b>{{ fmtGameClock(npcState.lastEatGameSecond) }}</b></div>
            <div class="st-meta-row"><span>最近睡眠</span><b>{{ fmtGameClock(npcState.lastSleepGameSecond) }}</b></div>
            <div class="st-meta-row"><span>更新时间</span><b>{{ npcState.updatedAt ? fmtTime(npcState.updatedAt) : '—' }}</b></div>
          </div>
        </div>
      </div>
      <!-- M4：状态历史曲线（actor_state_history 快照；引擎逐游戏小时采样） -->
      <div class="st-history-block">
        <div class="st-history-head">
          <span class="st-history-title">状态历史曲线（M4）</span>
          <el-select v-model="stCurveNeed" size="small" style="width: 120px" @change="buildStateCurve">
            <el-option v-for="n in stCurveNeeds" :key="n.value" :label="n.label" :value="n.value" />
          </el-select>
          <span class="st-hint">{{ stHistory.length }} 个采样点 · 逐游戏小时 · 保留 {{ npcStateHistoryMax }}</span>
        </div>
        <div v-if="stHistory.length" class="st-curve">
          <EChart :option="stCurveOption" height="280px" />
        </div>
        <div v-else class="st-empty">
          <EmptyState
            v-if="!stateLoading"
            size="inline"
            title="暂无历史采样——推进世界引擎后这里会画出曲线"
          />
        </div>
      </div>
    </template>
  </template>
</template>

<script setup>
/**
 * 状态 Tab（M3 需求/心情/情绪/PAD + M4 历史曲线；R6-A4 §4.4.2，从 CharacterView.vue 的「状态」pane 整页搬迁）。
 * <p>props：{@code character} / {@code projectId} / {@code active}；无 emits——刷新按钮与两次 watch 的加载都在内部。
 * 口径沿用拆分前：需求/心情越低越急、PAD 走 -1~1 双向色、曲线按游戏时刻聚合。</p>
 */
import { computed, ref, watch } from 'vue'
import { fetchNpcState, fetchNpcStateHistory } from '@/shared/api'
// 统一身份引用（G1a：special:/crowd: 已废弃，一律 npc:{id}）
import { npcRef } from '@/shared/npcRef'
import EChart from '@/shared/components/EChart.vue'
// V2.0 批次二：空态统一走 EmptyState
import EmptyState from '@/shared/components/EmptyState.vue'

const props = defineProps({
  /** 当前选中角色（null = 未选中，显示引导空态） */
  character: { type: Object, default: null },
  /** 所属项目 id（状态族接口的第一个参数） */
  projectId: { type: Number, required: true },
  /** 本 Tab 是否为当前激活切面（懒加载开关，见文件头注释） */
  active: { type: Boolean, default: false }
})

// ===== 状态（M3：NPC 内部状态——需求/心情/情绪/urgency；M4：历史曲线） =====
const npcState = ref(null)
const stateLoading = ref(false)

// M4：状态历史曲线（actor_state_history 快照；引擎逐游戏小时采样，保留上限 168）
const stHistory = ref([])
const stCurveNeed = ref('hunger')
const npcStateHistoryMax = 168
const stCurveNeeds = [
  { value: 'hunger', label: '饥饿' }, { value: 'thirst', label: '口渴' }, { value: 'energy', label: '精力' },
  { value: 'bladder', label: '膀胱' }, { value: 'health', label: '健康' }, { value: 'mood', label: '心情' },
  { value: 'social', label: '社交' }, { value: 'fun', label: '趣味' }, { value: 'hygiene', label: '清洁' }
]
const stCurveOption = computed(() => {
  const pts = stHistory.value
  const key = stCurveNeed.value
  return {
    tooltip: {
      trigger: 'axis',
      formatter: (params) => {
        const p = params[0]
        if (!p) return ''
        const raw = pts[p.dataIndex]
        const lbl = stCurveNeeds.find(n => n.value === key)?.label || key
        return `${fmtGameClock(raw?.gameSecond)}<br/>${lbl}：<b>${raw?.[key] ?? '—'}</b>`
          + (raw?.urgencyLevel ? `<br/><span style="color:#ff6b6b">紧急 Lv${raw.urgencyLevel}</span>` : '')
      }
    },
    grid: { left: 44, right: 20, top: 30, bottom: 32 },
    xAxis: { type: 'category', data: pts.map(p => fmtGameHour(p.gameSecond)), axisLabel: { fontSize: 10 } },
    yAxis: { type: 'value', min: 0, max: 100 },
    series: [{
      type: 'line', data: pts.map(p => p[key] ?? null), smooth: true, symbol: 'circle', symbolSize: 5,
      lineStyle: { width: 2 },
      areaStyle: { opacity: 0.12 },
      markLine: {
        silent: true,
        data: [
          { yAxis: 30, lineStyle: { color: '#ffb84d', type: 'dashed' }, label: { formatter: '轻度 30' } },
          { yAxis: 15, lineStyle: { color: '#ff6b6b', type: 'dashed' }, label: { formatter: '强烈 15' } }
        ]
      }
    }]
  }
})

/** M3+M4：加载当前角色内部状态 + 历史曲线（actor_npc_state 读接口 + actor_state_history 快照；失败静默保持空态） */
async function loadNpcState() {
  if (!props.character) { npcState.value = null; stHistory.value = []; return }
  stateLoading.value = true
  try {
    const ref = npcRef(props.character.id)
    npcState.value = await fetchNpcState(props.projectId, ref)
    // M4：历史曲线快照（失败不影响当前值展示——旧 jar 无历史端点时静默）
    try {
      stHistory.value = await fetchNpcStateHistory(props.projectId, ref, npcStateHistoryMax)
    } catch (_) { stHistory.value = [] }
  } catch (_) { /* 端点失败静默（旧 jar 无此端点时保持空态） */ }
  finally { stateLoading.value = false }
}

// 切到本 Tab 拉一次（immediate：lazy pane 首次激活即挂载，此时 active 已为 true）
watch(() => props.active, (active) => { if (active) loadNpcState() }, { immediate: true })
// 停留本 Tab 期间换角色 → 重拉（拆分前由 onInfoTabChange 覆盖不到，这里补上角色维度）
watch(() => props.character?.id, () => { if (props.active) loadNpcState() })

/** M3：状态展示工具——需求颜色/数值色调/心情/主导情绪/PAD */
function stNeedColor(v) {
  if (v == null) return 'var(--text-tertiary)'
  if (v < 30) return 'var(--state-error)'
  if (v < 60) return 'var(--state-warn)'
  return 'var(--state-success)'
}
function stNeedTone(v) {
  if (v == null) return ''
  if (v < 30) return 'low'
  if (v < 60) return 'mid'
  return ''
}
function stMoodColor(v) {
  if (v == null) return 'var(--text-tertiary)'
  if (v < 40) return 'var(--state-error)'
  if (v < 65) return 'var(--state-warn)'
  return 'var(--state-success)'
}
function stEmotionLabel(e) {
  return ({
    calm: '平静', happy: '高兴', angry: '愤怒', sad: '悲伤',
    fearful: '恐惧', surprised: '惊讶', disgusted: '厌恶'
  })[e] || e || '—'
}
function stPadPercent(v) {
  if (v == null) return 50
  return Math.round(((Math.max(-1, Math.min(1, v)) + 1) / 2) * 100)
}
function stPadColor(v) {
  if (v == null) return 'var(--text-tertiary)'
  return v >= 0 ? 'var(--state-success)' : 'var(--state-error)'
}
function stFmtPad(v) {
  if (v == null) return '—'
  return (v >= 0 ? '+' : '') + v.toFixed(2)
}
/** M3：心情数值文字档位（心情越低越差） */
function stMoodText(v) {
  if (v == null) return ''
  if (v < 35) return '低落'
  if (v < 60) return '一般'
  if (v < 80) return '不错'
  return '极佳'
}
/** M3：主导情绪标签色（默认情绪 → Element 色；自定义情绪走 success） */
function stEmotionTag(e) {
  return ({
    calm: 'info', happy: 'success', angry: 'danger', sad: 'warning',
    fearful: 'warning', surprised: 'primary', disgusted: 'danger'
  })[e] || 'success'
}
/** M3：PAD 数值色类（正绿负红，用于右侧数值文本） */
function stPadColorClass(v) {
  if (v == null) return ''
  return v >= 0 ? 'pos' : 'neg'
}
/** 游戏时刻秒 → HH:MM 时钟（空返回 '—'） */
function fmtGameClock(sec) {
  if (sec == null || sec < 0) return '—'
  const h = Math.floor(sec / 3600) % 24
  const m = Math.floor((sec % 3600) / 60)
  return String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0')
}
/** M4：游戏时刻秒 → 「第N日 HH时」（曲线 x 轴标签） */
function fmtGameHour(sec) {
  if (sec == null || sec < 0) return '—'
  const h = Math.floor(sec / 3600)
  return `第${Math.floor(h / 24) + 1}日 ${String(h % 24).padStart(2, '0')}时`
}
/** 时间格式化（YYYY-MM-DD HH:mm） */
function fmtTime(t) { return t ? String(t).slice(0, 16).replace('T', ' ') : '' }
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
.mono { font-family: var(--font-mono, Consolas, 'Courier New', monospace); }
/* ==================== M3 · 状态 Tab ==================== */
.st-ops { display: flex; align-items: center; justify-content: flex-end; gap: 8px; margin-bottom: 10px; flex-wrap: wrap; }
.st-hint { font-size: 0.72rem; color: var(--text-secondary); margin-right: auto; }
.st-empty { padding: 12px 0; }
.st-urgent { display: flex; align-items: flex-start; gap: 10px; padding: 10px 12px; border-radius: 8px; margin-bottom: 12px; border: 1px solid; }
.st-urgent.lv1 { background: rgba(255, 184, 77, 0.10); border-color: #ffb84d; color: #ffb84d; }
.st-urgent.lv2 { background: rgba(255, 107, 107, 0.10); border-color: #ff6b6b; color: #ff6b6b; }
.st-urgent.lv3 { background: rgba(214, 48, 48, 0.14); border-color: #d63030; color: #d63030; }
.st-urgent-body { flex: 1; min-width: 0; }
.st-urgent-title { font-weight: 700; font-size: 0.85rem; }
.st-urgent-sub { font-size: 0.72rem; opacity: 0.85; margin-top: 2px; }
.st-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 12px; }
.st-card { background: var(--bg-card, rgba(255,255,255,0.04)); border: 1px solid var(--border-light); border-radius: 10px; padding: 12px 14px; }
.st-card-title { font-weight: 700; font-size: 0.85rem; color: var(--text-primary); margin-bottom: 10px; padding-bottom: 6px; border-bottom: 1px solid var(--border-light); }
.st-needs { display: flex; flex-direction: column; gap: 10px; }
.st-need { display: flex; flex-direction: column; gap: 3px; }
.st-need-head { display: flex; align-items: baseline; justify-content: space-between; gap: 8px; }
.st-need-name { font-size: 0.8rem; font-weight: 600; color: var(--text-regular); }
.st-need-val { font-size: 0.8rem; font-weight: 700; color: var(--text-primary); display: flex; align-items: baseline; gap: 6px; }
.st-need-val i { font-style: normal; font-size: 0.7rem; font-weight: 400; color: var(--text-placeholder); }
.st-need-val.low { color: #ff6b6b; }
.st-need-val.mid { color: #ffb84d; }
.st-envmod { font-size: 0.75rem; color: var(--text-secondary); margin-top: 4px; }
.st-envmod b.pos { color: #52d68a; }
.st-envmod b.neg { color: #ff6b6b; }
.st-mood { display: flex; flex-direction: column; gap: 4px; margin-bottom: 12px; }
.st-emotion { display: flex; flex-direction: column; gap: 8px; }
.st-emotion-row { display: flex; align-items: center; gap: 10px; }
.st-emotion-label { font-size: 0.8rem; color: var(--text-regular); width: 64px; flex-shrink: 0; }
.st-explicit { font-size: 0.68rem; color: #409eff; background: rgba(64, 158, 255, 0.12); padding: 1px 6px; border-radius: 4px; }
.st-pad { margin-top: 12px; padding-top: 10px; border-top: 1px dashed var(--border-light); display: flex; flex-direction: column; gap: 6px; }
.st-pad-title { font-size: 0.75rem; font-weight: 600; color: var(--text-secondary); }
.st-pad-row { display: flex; align-items: center; gap: 10px; }
.st-pad-axis { font-size: 0.75rem; color: var(--text-regular); width: 64px; flex-shrink: 0; }
.st-pad-val { font-size: 0.75rem; font-weight: 700; width: 46px; text-align: right; font-family: var(--font-mono, monospace); }
.st-pad-val.pos { color: #52d68a; }
.st-pad-val.neg { color: #ff6b6b; }
.st-meta { display: flex; flex-direction: column; gap: 8px; }
.st-meta-row { display: flex; align-items: center; justify-content: space-between; gap: 10px; font-size: 0.78rem; }
.st-meta-row span { color: var(--text-secondary); }
.st-meta-row b { color: var(--text-primary); font-weight: 600; text-align: right; word-break: break-all; }
/* ==================== M4 · 状态历史曲线 ==================== */
.st-history-block { margin-top: 14px; border: 1px solid var(--border-light); border-radius: 10px; padding: 12px 14px; }
.st-history-head { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; flex-wrap: wrap; }
.st-history-title { font-weight: 700; font-size: 0.85rem; color: var(--text-primary); }
.st-curve { margin-top: 4px; }
</style>
