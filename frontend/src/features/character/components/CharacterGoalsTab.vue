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

  角色详情 · 「目标/计划」Tab（R6-A4 施工图 §4.4.2 纯提取）。

  为什么自持数据（与 CharacterMemoryPanel 同款）：目标 CRUD + 当日计划时间线 + 新增/编辑对话框
  是一整块闭环，接口只有 goal-plan 一族、状态没有第二个使用者。数据留在面板内，
  拆分后父组件不必持有 goals/todayPlan 再倒传。
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState size="inline" icon="ic_public_contacts" title="从左侧选择一个角色查看详情" />
  </div>
  <template v-else>
    <div class="gp-ops">
      <span class="gp-hint">目标注入感知【当前目标】（active 前 2 条）；当日计划驱动行动有方向性（世界引擎跨日/决策时自动生成）</span>
      <el-button size="small" text type="primary" :loading="generatingGoals" @click="doGenerateGoals">
        <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;AI 生成目标
      </el-button>
      <el-button size="small" type="primary" plain @click="openGoalDialog()">
        <el-icon><HIcon name="Plus" /></el-icon>&nbsp;新增目标
      </el-button>
    </div>
    <!-- 目标列表 -->
    <div class="gp-goals">
      <div v-if="goals.length === 0" class="side-empty">暂无目标，点击「AI 生成目标」或「新增目标」</div>
      <div v-for="g in goals" :key="g.id" class="gp-goal" :class="g.status">
        <div class="gp-goal-head">
          <el-tag size="small" :type="goalStatusTag(g.status)" effect="plain">{{ goalStatusLabel(g.status) }}</el-tag>
          <el-rate :model-value="g.priority" disabled size="small" />
          <span class="gp-goal-title">{{ g.title }}</span>
          <div class="gp-goal-ops" @click.stop>
            <el-button size="small" text type="primary" @click="openGoalDialog(g)">编辑</el-button>
            <el-button v-if="g.status === 'active'" size="small" text type="success" @click="doUpdateGoalStatus(g, 'done')">完成</el-button>
            <el-button v-if="g.status === 'active'" size="small" text type="warning" @click="doUpdateGoalStatus(g, 'abandoned')">放弃</el-button>
            <el-button size="small" text type="danger" @click="doDeleteGoal(g)">删除</el-button>
          </div>
        </div>
        <div v-if="g.description" class="gp-goal-desc">{{ g.description }}</div>
        <div class="gp-goal-meta">
          优先级 {{ g.priority }} · 创建 {{ fmtTime(g.createdAt) }}
          <span v-if="g.finishedAt"> · 结束 {{ fmtTime(g.finishedAt) }}</span>
        </div>
      </div>
    </div>
    <!-- 当日计划时间线 -->
    <div class="gp-plan">
      <div class="gp-plan-title">今日计划<span v-if="todayPlanSummary" class="gp-plan-summary">{{ todayPlanSummary }}</span></div>
      <div v-if="todayPlanItems.length === 0" class="side-empty">
        当日尚无计划。世界引擎跨日或角色决策时会自动生成（机制化/AI 生成，存记忆流 kind=plan）。
      </div>
      <div v-else class="gp-plan-timeline">
        <div v-for="(it, i) in todayPlanItems" :key="i" class="gp-plan-item">
          <div class="gp-plan-hour">{{ String(it.hour).padStart(2, '0') }}:00</div>
          <div class="gp-plan-dot"></div>
          <div class="gp-plan-body">
            <div class="gp-plan-action">{{ it.action || '日常活动' }}</div>
            <div class="gp-plan-sub">
              <el-tag v-if="it.state" size="small" effect="plain">{{ planStateLabel(it.state) }}</el-tag>
              <span v-if="it.target" class="gp-plan-target">→ {{ it.target }}</span>
              <span v-if="it.location" class="gp-plan-loc">@ {{ it.location }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  </template>

  <!-- 目标新增/编辑对话框（D2 F7：标题/描述/优先级） -->
  <el-dialog v-model="goalDialog.visible" :title="goalDialog.editId ? '编辑目标' : '新增目标'" width="520px" top="8vh">
    <el-form :model="goalDialog.form" label-width="80px">
      <el-form-item label="目标标题" required>
        <el-input v-model="goalDialog.form.title" maxlength="200" show-word-limit placeholder="一句话：如 修复与旧友的关系（必填）" />
      </el-form-item>
      <el-form-item label="目标描述">
        <el-input v-model="goalDialog.form.description" type="textarea" :rows="3" maxlength="500" show-word-limit
          placeholder="背景/动机/成功标准（选填，40-80 字为宜）" />
      </el-form-item>
      <el-form-item label="优先级">
        <el-rate v-model="goalDialog.form.priority" :max="5" />
        <span class="gp-hint">高优先级目标优先注入感知【当前目标】</span>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="goalDialog.visible = false">取消</el-button>
      <el-button type="primary" :loading="savingGoal" @click="saveGoal">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 目标/计划 Tab（R6-A4 §4.4.2，从 CharacterView.vue 的「目标/计划」pane + 目标对话框整页搬迁）。
 *
 * <p><b>按需加载（R6-A4 高危点 2）</b>：本 pane 非 lazy，若挂载即加载就会在打开角色页时
 * 多打一次 goal-plan 接口——拆分前只在「切到本 Tab」与「停留本 Tab 时换角色」两种时机拉取，
 * 这里用 {@code active} + {@code character.id} 两个 watch 一一对应，不提前也不遗漏。</p>
 *
 * <p>props 显式：{@code character} / {@code projectId} / {@code active}（父组件用 infoTab === 'goalplan' 算）。
 * 本组件不发任何跨组件事件——目标 CRUD 的刷新闭环都在内部。</p>
 */
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchGoalPlan, createGoal, updateGoal, deleteGoal, generateGoals } from '@/shared/api'
import EmptyState from '@/shared/components/EmptyState.vue'

const props = defineProps({
  /** 当前选中角色（null = 未选中，显示引导空态） */
  character: { type: Object, default: null },
  /** 所属项目 id（goal-plan 族接口的第一个参数） */
  projectId: { type: Number, required: true },
  /** 本 Tab 是否为当前激活切面（懒加载开关，见文件头注释） */
  active: { type: Boolean, default: false }
})

const goals = ref([])
const todayPlan = ref(null)
const todayPlanSummary = ref('')
const generatingGoals = ref(false)
const savingGoal = ref(false)
const goalDialog = reactive({ visible: false, editId: null, form: { title: '', description: '', priority: 3 } })

/** 当日计划解析后的条目（planToday JSON → items[]，非法/空返回 []） */
const todayPlanItems = computed(() => {
  if (!todayPlan.value) return []
  try {
    const p = typeof todayPlan.value === 'string' ? JSON.parse(todayPlan.value) : todayPlan.value
    return Array.isArray(p?.items) ? p.items.slice().sort((a, b) => (a.hour || 0) - (b.hour || 0)) : []
  } catch (_) { return [] }
})

/** 加载当前角色目标列表 + 当日计划（goal-plan 聚合端点） */
async function loadGoalPlan() {
  if (!props.character) { goals.value = []; todayPlan.value = null; todayPlanSummary.value = ''; return }
  try {
    const data = await fetchGoalPlan(props.projectId, props.character.id)
    goals.value = data.goals || []
    todayPlan.value = data.planToday || null
    todayPlanSummary.value = data.planSummary || ''
  } catch (_) { /* 端点失败静默（旧 jar 无此端点时保持空态） */ }
}

// 切到本 Tab 即拉取（immediate：pane 若以 active=true 挂载也能拉到）
watch(() => props.active, (active) => { if (active) loadGoalPlan() }, { immediate: true })
// 停留本 Tab 期间点选别的角色 → 换角色重拉（拆分前由 selectChar 的 if (infoTab==='goalplan') 承担）
watch(() => props.character?.id, () => { if (props.active) loadGoalPlan() })

/** AI 生成目标（goal_gen：无 active 目标时生成 1~3 个，失败静默） */
async function doGenerateGoals() {
  if (!props.character) return
  generatingGoals.value = true
  try {
    const created = await generateGoals(props.projectId, props.character.id)
    if (created > 0) {
      ElMessage.success(`已生成 ${created} 个目标`)
      await loadGoalPlan()
    } else {
      ElMessage.info('未生成新目标（可能已有进行中目标，或 AI 预算不可用）')
      await loadGoalPlan()
    }
  } catch (e) { ElMessage.error(e.message || '生成目标失败') }
  finally { generatingGoals.value = false }
}

/** 打开目标新增/编辑对话框 */
function openGoalDialog(row) {
  if (row) {
    goalDialog.editId = row.id
    Object.assign(goalDialog.form, { title: row.title, description: row.description || '', priority: row.priority || 3 })
  } else {
    goalDialog.editId = null
    Object.assign(goalDialog.form, { title: '', description: '', priority: 3 })
  }
  goalDialog.visible = true
}

/** 保存目标（新增/编辑） */
async function saveGoal() {
  const f = goalDialog.form
  if (!f.title || !f.title.trim()) return ElMessage.warning('请填写目标标题')
  savingGoal.value = true
  try {
    if (goalDialog.editId) {
      await updateGoal(goalDialog.editId, { title: f.title.trim(), description: f.description || null, priority: f.priority })
    } else {
      await createGoal(props.projectId, props.character.id, { title: f.title.trim(), description: f.description || null, priority: f.priority })
    }
    ElMessage.success('目标已保存')
    goalDialog.visible = false
    await loadGoalPlan()
  } catch (e) { ElMessage.error(e.message || '保存失败') }
  finally { savingGoal.value = false }
}

/** 更新目标状态（done/abandoned，手动通道；反思 AI 判断为自动通道） */
async function doUpdateGoalStatus(g, status) {
  try {
    await updateGoal(g.id, { status })
    ElMessage.success(`目标已标记为「${goalStatusLabel(status)}」`)
    await loadGoalPlan()
  } catch (e) { ElMessage.error(e.message || '更新失败') }
}

/** 删除目标（软删） */
async function doDeleteGoal(g) {
  try {
    await ElMessageBox.confirm(`确认删除目标「${g.title}」？`, '删除确认', { type: 'warning' })
    await deleteGoal(g.id)
    ElMessage.success('目标已删除')
    await loadGoalPlan()
  } catch (_) { /* 用户取消 */ }
}

/** 目标状态中文标签 */
function goalStatusLabel(s) { return ({ active: '进行中', done: '已完成', abandoned: '已放弃' })[s] || s || '—' }
/** 目标状态标签色 */
function goalStatusTag(s) { return ({ active: 'primary', done: 'success', abandoned: 'info' })[s] || 'info' }
/** 计划条目状态中文标签 */
function planStateLabel(s) { return ({ walk: '赶路', stop: '驻足/劳作', talk: '社交', rest: '休息', idle: '空闲' })[s] || s || '' }
/** 时间格式化（YYYY-MM-DD HH:mm） */
function fmtTime(t) { return t ? String(t).slice(0, 16).replace('T', ' ') : '' }
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
.side-empty { color: var(--text-secondary); font-size: 0.82rem; padding: 12px 4px; }
/* 目标/计划 Tab（D2 F7） */
.gp-ops { display: flex; align-items: center; justify-content: flex-end; gap: 8px; margin-bottom: 10px; flex-wrap: wrap; }
.gp-hint { font-size: 0.72rem; color: var(--text-secondary); margin-right: auto; }
.gp-goals { display: flex; flex-direction: column; gap: 8px; margin-bottom: 18px; max-height: 40vh; overflow-y: auto; }
.gp-goal { border: 1px solid var(--border-light); border-radius: 8px; padding: 8px 12px; }
.gp-goal.done { opacity: 0.75; }
.gp-goal.done .gp-goal-title { text-decoration: line-through; color: var(--text-secondary); }
.gp-goal.abandoned { opacity: 0.6; }
.gp-goal.abandoned .gp-goal-title { color: var(--text-secondary); }
.gp-goal-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.gp-goal-title { font-size: 0.9rem; font-weight: 600; color: var(--text-primary); min-width: 0; }
.gp-goal-ops { margin-left: auto; display: flex; gap: 2px; opacity: 0; transition: opacity .15s; }
.gp-goal:hover .gp-goal-ops { opacity: 1; }
.gp-goal-desc { font-size: 0.8rem; color: var(--text-regular); margin-top: 6px; line-height: 1.5; white-space: pre-wrap; word-break: break-word; }
.gp-goal-meta { font-size: 0.72rem; color: var(--text-placeholder); margin-top: 6px; }
.gp-plan-title { font-weight: 700; color: var(--text-primary); font-size: 0.95rem; margin-bottom: 8px; padding-bottom: 6px; border-bottom: 1px solid var(--border-light); display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.gp-plan-summary { font-weight: 400; font-size: 0.78rem; color: var(--text-secondary); }
.gp-plan-timeline { display: flex; flex-direction: column; gap: 4px; max-height: 40vh; overflow-y: auto; }
.gp-plan-item { display: flex; gap: 10px; align-items: flex-start; padding: 4px 0; }
.gp-plan-hour { width: 44px; flex-shrink: 0; font-size: 0.8rem; font-weight: 600; color: var(--text-primary); text-align: right; padding-top: 2px; }
.gp-plan-dot { width: 10px; height: 10px; border-radius: 999px; margin-top: 6px; flex-shrink: 0; background: var(--brand-gradient, var(--accent, #409eff)); }
.gp-plan-body { flex: 1; min-width: 0; }
.gp-plan-action { font-size: 0.85rem; color: var(--text-primary); line-height: 1.5; }
.gp-plan-sub { display: flex; align-items: center; gap: 8px; margin-top: 2px; flex-wrap: wrap; }
.gp-plan-target { font-size: 0.75rem; color: var(--text-secondary); }
.gp-plan-loc { font-size: 0.75rem; color: var(--text-secondary); }
</style>
