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

  CrowdResidentDialog：普通型居民新增/编辑弹窗（features/crowd/components）。
  纯提取自 CrowdView.vue 的「/编辑居民对话框（含次级种族，字段取自字段字典可手动补充）」：
  label-width、栅格跨度、控件顺序、placeholder 与文案逐字保留。
  表单状态在本组件内（父级只给「哪一行/哪种模式」与保存态）；校验失败仍弹「保存失败」，
  与拆分前「validate 抛错 → catch → ElMessage.error(e.message || '保存失败')」的外显一致。
-->
<template>
  <el-dialog
    :model-value="modelValue"
    :title="mode === 'create' ? '新增居民' : `编辑居民 · ${form.name}`"
    width="680px"
    :close-on-click-modal="false"
    @update:model-value="(v) => emit('update:modelValue', v)"
  >
    <el-form ref="editFormRef" :model="form" :rules="editRules" label-width="92px">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="名称" prop="name">
            <el-input v-model="form.name" maxlength="50" placeholder="严格符合世界观命名习惯" />
          </el-form-item>
        </el-col>
        <el-col :span="6">
          <el-form-item label="性别">
            <el-select v-model="form.gender" clearable filterable allow-create default-first-option style="width: 100%">
              <el-option v-for="g in genderOptions" :key="g" :label="g" :value="g" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="6">
          <el-form-item label="年龄">
            <el-input-number v-model="form.age" :min="0" :max="10000" controls-position="right" style="width: 100%" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="种族">
            <el-select
              v-model="form.race"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
              @change="onFormRaceChange"
            >
              <el-option v-for="r in raceOptions" :key="r" :label="r" :value="r" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="次级种族">
            <el-select
              v-model="form.subRace"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
              :disabled="!form.race"
            >
              <el-option v-for="s in formSubRaceOptions" :key="s" :label="s" :value="s" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="归属">
            <el-select
              v-model="form.affiliation"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
            >
              <el-option v-for="a in affiliationOptions" :key="a" :label="a" :value="a" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="职业">
            <el-select
              v-model="form.occupation"
              clearable
              filterable
              allow-create
              default-first-option
              style="width: 100%"
            >
              <el-option v-for="o in occupationOptions" :key="o" :label="o" :value="o" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="当前所在地">
        <el-select v-model="form.location" clearable filterable allow-create default-first-option style="width: 100%">
          <el-option v-for="l in locationOptions" :key="l" :label="l" :value="l" />
        </el-select>
      </el-form-item>
      <el-form-item label="角色详情">
        <el-input
          v-model="form.detail"
          type="textarea"
          :rows="4"
          maxlength="4000"
          show-word-limit
          placeholder="背景/性格/谋生方式/家庭/与世界观的联系"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 居民新增/编辑弹窗。
 * <p>props：modelValue（可见性）、mode（create/edit）、resident（编辑回显行）、saving（保存态）、
 * 以及字段字典候选（raceEntries 等）与所在地候选；emits：update:modelValue（关闭）、save（清洗后的 payload）。</p>
 * <p>为什么表单在弹窗内：父级只需知道「打开哪一行」，保存口径（空串转 undefined）跟着表单走，
 * 避免把表单对象当 props 来回改。</p>
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { GENDER_OPTIONS, unique } from '../crowdMeta'

const props = defineProps({
  /** 弹窗可见性（v-model） */
  modelValue: { type: Boolean, default: false },
  /** 模式：create=新增；edit=编辑（回显 resident） */
  mode: { type: String, default: 'create' },
  /** 编辑回显行（表格行 VO；create 时为 null） */
  resident: { type: Object, default: null },
  /** 保存中（父级请求态） */
  saving: { type: Boolean, default: false },
  /** 种族字段字典条目（派生种族/次级种族候选） */
  raceEntries: { type: Array, default: () => [] },
  /** 归属字段字典条目 */
  affiliationEntries: { type: Array, default: () => [] },
  /** 职业字段字典条目 */
  occupationEntries: { type: Array, default: () => [] },
  /** 所在地候选（世界观地点表 + 既有居民地点） */
  locationOptions: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:modelValue', 'save'])

/** 性别候选（与筛选栏共用同一份常量） */
const genderOptions = GENDER_OPTIONS

const editFormRef = ref(null)
const form = ref(blankForm())
const editRules = { name: [{ required: true, message: '请输入名称', trigger: 'blur' }] }

/** 种族候选（字段字典 level1，去重保序）。 */
const raceOptions = computed(() => unique(props.raceEntries.map((r) => r.level1)))
/** 归属候选。 */
const affiliationOptions = computed(() => unique(props.affiliationEntries.map((r) => r.level1)))
/** 职业候选。 */
const occupationOptions = computed(() => unique(props.occupationEntries.map((r) => r.level1)))

/** 编辑表单里当前种族对应的次级种族选项。 */
const formSubRaceOptions = computed(() => {
  const race = form.value.race
  if (!race) return []
  return unique(
    props.raceEntries
      .filter((r) => r.level1 === race)
      .map((r) => r.level2)
      .filter(Boolean)
  )
})

/** 打开（或换行）时初始化表单：create 给空模板，edit 从回显行取值。 */
watch(
  () => [props.modelValue, props.resident, props.mode],
  () => {
    if (props.modelValue) initForm()
  }
)

/** 新增空表单（age 保持 null，与拆分前一致）。 */
function blankForm() {
  return {
    name: '',
    gender: '',
    race: '',
    subRace: '',
    age: null,
    affiliation: '',
    location: '',
    occupation: '',
    detail: ''
  }
}

/** 初始化表单（编辑回显含次级种族）。 */
function initForm() {
  if (props.mode === 'create') {
    form.value = blankForm()
    return
  }
  const row = props.resident || {}
  form.value = {
    name: row.name || '',
    gender: row.gender || '',
    race: row.race || '',
    subRace: row.subRace || '',
    age: row.age,
    affiliation: row.affiliation || '',
    location: row.location || '',
    occupation: row.occupation || '',
    detail: row.detail || ''
  }
}

/** 编辑表单切换种族：清空次级种族。 */
function onFormRaceChange() {
  form.value.subRace = ''
}

/** 校验后把表单清洗成保存 payload（空串转 undefined，与拆分前 saveEdit 的 data 一致）。 */
async function submit() {
  try {
    await editFormRef.value.validate()
  } catch (_) {
    // 拆分前：validate 抛错 → catch → ElMessage.error(e.message || '保存失败')，这里保留同一外显
    ElMessage.error('保存失败')
    return
  }
  const f = form.value
  emit('save', {
    name: f.name,
    gender: f.gender || undefined,
    race: f.race || undefined,
    subRace: f.subRace || undefined,
    age: f.age,
    affiliation: f.affiliation || undefined,
    location: f.location || undefined,
    occupation: f.occupation || undefined,
    detail: f.detail || undefined
  })
}
</script>
