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

  Character detail · Goals and plans tab.

  Goal CRUD, today's plan and the edit dialog are one closed loop, so the data stays here.
-->
<template>
  <div v-if="!character" class="main-empty">
    <EmptyState
      size="inline"
      icon="ic_public_contacts"
      :title="t('character.goals.selectCharacter')"
    />
  </div>
  <template v-else>
    <div class="gp-ops">
      <span class="gp-hint">{{ t('character.goals.hint') }}</span>
      <el-button size="small" text type="primary" :loading="generatingGoals" @click="doGenerateGoals">
        <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('character.goals.generate') }}
      </el-button>
      <el-button size="small" type="primary" plain @click="openGoalDialog()">
        <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('character.goals.create') }}
      </el-button>
    </div>
    <!-- Goal list -->
    <div class="gp-goals">
      <div v-if="goals.length === 0" class="side-empty">{{ t('character.goals.empty') }}</div>
      <div v-for="g in goals" :key="g.id" class="gp-goal" :class="g.status">
        <div class="gp-goal-head">
          <el-tag size="small" :type="goalStatusTag(g.status)" effect="plain">{{ goalStatusLabel(g.status) }}</el-tag>
          <el-rate :model-value="g.priority" disabled size="small" />
          <span class="gp-goal-title">{{ g.title }}</span>
          <div class="gp-goal-ops" @click.stop>
            <el-button size="small" text type="primary" @click="openGoalDialog(g)">{{
              t('character.goals.edit')
            }}</el-button>
            <el-button
              v-if="g.status === 'active'"
              size="small"
              text
              type="success"
              @click="doUpdateGoalStatus(g, 'done')"
              >{{ t('character.goals.complete') }}</el-button
            >
            <el-button
              v-if="g.status === 'active'"
              size="small"
              text
              type="warning"
              @click="doUpdateGoalStatus(g, 'abandoned')"
              >{{ t('character.goals.abandon') }}</el-button
            >
            <el-button size="small" text type="danger" @click="doDeleteGoal(g)">{{
              t('character.goals.delete')
            }}</el-button>
          </div>
        </div>
        <div v-if="g.description" class="gp-goal-desc">{{ g.description }}</div>
        <div class="gp-goal-meta">
          {{
            g.finishedAt
              ? t('character.goals.ended', {
                  priority: g.priority,
                  created: fmtTime(g.createdAt),
                  finished: fmtTime(g.finishedAt)
                })
              : t('character.goals.meta', {
                  priority: g.priority,
                  created: fmtTime(g.createdAt)
                })
          }}
        </div>
      </div>
    </div>
    <!-- Today's plan timeline -->
    <div class="gp-plan">
      <div class="gp-plan-title">
        {{ t('character.goals.planTitle')
        }}<span v-if="todayPlanSummary" class="gp-plan-summary">{{ todayPlanSummary }}</span>
      </div>
      <div v-if="todayPlanItems.length === 0" class="side-empty">
        {{ t('character.goals.planEmpty') }}
      </div>
      <div v-else class="gp-plan-timeline">
        <div v-for="(it, i) in todayPlanItems" :key="i" class="gp-plan-item">
          <div class="gp-plan-hour">{{ String(it.hour).padStart(2, '0') }}:00</div>
          <div class="gp-plan-dot"></div>
          <div class="gp-plan-body">
            <div class="gp-plan-action">{{ it.action || t('character.goals.dailyActivity') }}</div>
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

  <!-- Goal create/edit dialog -->
  <el-dialog
    v-model="goalDialog.visible"
    :title="
      goalDialog.editId
        ? t('character.goals.dialog.editTitle')
        : t('character.goals.dialog.createTitle')
    "
    width="520px"
    top="8vh"
  >
    <el-form :model="goalDialog.form" label-width="80px">
      <el-form-item :label="t('character.goals.dialog.title')" required>
        <el-input
          v-model="goalDialog.form.title"
          maxlength="200"
          show-word-limit
          :placeholder="t('character.goals.dialog.titlePlaceholder')"
        />
      </el-form-item>
      <el-form-item :label="t('character.goals.dialog.description')">
        <el-input v-model="goalDialog.form.description" type="textarea" :rows="3" maxlength="500" show-word-limit
          :placeholder="t('character.goals.dialog.descriptionPlaceholder')" />
      </el-form-item>
      <el-form-item :label="t('character.goals.dialog.priority')">
        <el-rate v-model="goalDialog.form.priority" :max="5" />
        <span class="gp-hint">{{ t('character.goals.dialog.priorityHint') }}</span>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="goalDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
      <el-button type="primary" :loading="savingGoal" @click="saveGoal">{{
        t('character.goals.dialog.save')
      }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/** Goals and plans tab; data loads only while this tab is active. */
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchGoalPlan, createGoal, updateGoal, deleteGoal, generateGoals } from '@/shared/api'
import EmptyState from '@/shared/components/EmptyState.vue'

const { t } = useI18n()

const props = defineProps({
  /** Selected character; null shows the guide empty state */
  character: { type: Object, default: null },
  /** Project id */
  projectId: { type: Number, required: true },
  /** Whether this tab is active */
  active: { type: Boolean, default: false }
})

const goals = ref([])
const todayPlan = ref(null)
const todayPlanSummary = ref('')
const generatingGoals = ref(false)
const savingGoal = ref(false)
const goalDialog = reactive({ visible: false, editId: null, form: { title: '', description: '', priority: 3 } })

/** Parsed today-plan items; invalid or empty input returns an empty array. */
const todayPlanItems = computed(() => {
  if (!todayPlan.value) return []
  try {
    const p = typeof todayPlan.value === 'string' ? JSON.parse(todayPlan.value) : todayPlan.value
    return Array.isArray(p?.items) ? p.items.slice().sort((a, b) => (a.hour || 0) - (b.hour || 0)) : []
  } catch (_) { return [] }
})

/** Load the selected character's goals and today plan. */
async function loadGoalPlan() {
  if (!props.character) { goals.value = []; todayPlan.value = null; todayPlanSummary.value = ''; return }
  try {
    const data = await fetchGoalPlan(props.projectId, props.character.id)
    goals.value = data.goals || []
    todayPlan.value = data.planToday || null
    todayPlanSummary.value = data.planSummary || ''
  } catch (_) { /* Keep the empty state when the endpoint fails. */ }
}

// Load when the tab becomes active.
watch(() => props.active, (active) => { if (active) loadGoalPlan() }, { immediate: true })
// Reload when the character changes while this tab stays active.
watch(() => props.character?.id, () => { if (props.active) loadGoalPlan() })

/** Generate goals; the backend creates one to three when no goal is active. */
async function doGenerateGoals() {
  if (!props.character) return
  generatingGoals.value = true
  try {
    const created = await generateGoals(props.projectId, props.character.id)
    if (created > 0) {
      ElMessage.success(t('character.goals.messages.generated', { count: created }))
      await loadGoalPlan()
    } else {
      ElMessage.info(t('character.goals.messages.generatedNone'))
      await loadGoalPlan()
    }
  } catch (e) { ElMessage.error(e.message || t('character.goals.messages.generateFailed')) }
  finally { generatingGoals.value = false }
}

/** Open the goal dialog. */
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

/** Save a new or edited goal. */
async function saveGoal() {
  const f = goalDialog.form
  if (!f.title || !f.title.trim()) {
    return ElMessage.warning(t('character.goals.messages.titleRequired'))
  }
  savingGoal.value = true
  try {
    if (goalDialog.editId) {
      await updateGoal(goalDialog.editId, { title: f.title.trim(), description: f.description || null, priority: f.priority })
    } else {
      await createGoal(props.projectId, props.character.id, { title: f.title.trim(), description: f.description || null, priority: f.priority })
    }
    ElMessage.success(t('character.goals.messages.saved'))
    goalDialog.visible = false
    await loadGoalPlan()
  } catch (e) { ElMessage.error(e.message || t('character.goals.messages.saveFailed')) }
  finally { savingGoal.value = false }
}

/** Update goal status manually. */
async function doUpdateGoalStatus(g, status) {
  try {
    await updateGoal(g.id, { status })
    ElMessage.success(
      t('character.goals.messages.statusUpdated', { status: goalStatusLabel(status) })
    )
    await loadGoalPlan()
  } catch (e) { ElMessage.error(e.message || t('character.goals.messages.updateFailed')) }
}

/** Soft-delete a goal after confirmation. */
async function doDeleteGoal(g) {
  try {
    await ElMessageBox.confirm(
      t('character.goals.messages.deleteConfirm', { title: g.title }),
      t('character.goals.messages.deleteTitle'),
      { type: 'warning' }
    )
    await deleteGoal(g.id)
    ElMessage.success(t('character.goals.messages.deleted'))
    await loadGoalPlan()
  } catch (_) { /* User cancelled. */ }
}

/** Localized goal status. */
function goalStatusLabel(s) {
  return ['active', 'done', 'abandoned'].includes(s)
    ? t(`character.goals.status.${s}`)
    : s || '—'
}
/** Tag color for a goal status. */
function goalStatusTag(s) { return ({ active: 'primary', done: 'success', abandoned: 'info' })[s] || 'info' }
/** Localized plan item state. */
function planStateLabel(s) {
  return ['walk', 'stop', 'talk', 'rest', 'idle'].includes(s)
    ? t(`character.goals.planState.${s}`)
    : s || ''
}
/** Format a timestamp as YYYY-MM-DD HH:mm. */
function fmtTime(value) { return value ? String(value).slice(0, 16).replace('T', ' ') : '' }
</script>

<style scoped>
.main-empty { border: none; box-shadow: none; display: flex; align-items: center; justify-content: center; height: 100%; }
.side-empty { color: var(--text-secondary); font-size: var(--fs-body); padding: 12px 4px; }
/* Goals and plans tab */
.gp-ops { display: flex; align-items: center; justify-content: flex-end; gap: 8px; margin-bottom: 10px; flex-wrap: wrap; }
.gp-hint { font-size: var(--fs-meta); color: var(--text-secondary); margin-right: auto; }
.gp-goals { display: flex; flex-direction: column; gap: 8px; margin-bottom: 18px; max-height: 40vh; overflow-y: auto; }
.gp-goal { border: 1px solid var(--border-light); border-radius: var(--radius-sm); padding: 8px 12px; }
.gp-goal.done { opacity: 0.75; }
.gp-goal.done .gp-goal-title { text-decoration: line-through; color: var(--text-secondary); }
.gp-goal.abandoned { opacity: 0.6; }
.gp-goal.abandoned .gp-goal-title { color: var(--text-secondary); }
.gp-goal-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.gp-goal-title { font-size: var(--fs-subtitle); font-weight: 600; color: var(--text-primary); min-width: 0; }
.gp-goal-ops { margin-left: auto; display: flex; gap: 2px; opacity: 0; transition: opacity var(--duration-hover) var(--ease-standard); }
.gp-goal:hover .gp-goal-ops { opacity: 1; }
.gp-goal-desc { font-size: var(--fs-body); color: var(--text-regular); margin-top: 6px; line-height: 1.5; white-space: pre-wrap; word-break: break-word; }
.gp-goal-meta { font-size: var(--fs-meta); color: var(--text-placeholder); margin-top: 6px; }
.gp-plan-title { font-weight: 700; color: var(--text-primary); font-size: var(--fs-subtitle); margin-bottom: 8px; padding-bottom: 6px; border-bottom: 1px solid var(--border-light); display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.gp-plan-summary { font-weight: 400; font-size: var(--fs-body-sm); color: var(--text-secondary); }
.gp-plan-timeline { display: flex; flex-direction: column; gap: 4px; max-height: 40vh; overflow-y: auto; }
.gp-plan-item { display: flex; gap: 10px; align-items: flex-start; padding: 4px 0; }
.gp-plan-hour { width: 44px; flex-shrink: 0; font-size: var(--fs-body); font-weight: 600; color: var(--text-primary); text-align: right; padding-top: 2px; }
.gp-plan-dot { width: 10px; height: 10px; border-radius: var(--radius-pill); margin-top: 6px; flex-shrink: 0; background: var(--brand-gradient, var(--accent, #409eff)); }
.gp-plan-body { flex: 1; min-width: 0; }
.gp-plan-action { font-size: var(--fs-body); color: var(--text-primary); line-height: 1.5; }
.gp-plan-sub { display: flex; align-items: center; gap: 8px; margin-top: 2px; flex-wrap: wrap; }
.gp-plan-target { font-size: var(--fs-body-sm); color: var(--text-secondary); }
.gp-plan-loc { font-size: var(--fs-body-sm); color: var(--text-secondary); }
</style>
