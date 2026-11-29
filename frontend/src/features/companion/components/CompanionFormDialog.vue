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
  <!--
    她的设定（新建 / 编辑共用一个表单）。
    为什么新建与编辑是同一个表单：用户第一次建角色时填的那几项，正是后来最想改的那几项。
    两套表单迟早会分叉——一边加了"说话方式"，另一边没加，改设定时就会把它清空。
  -->
  <el-dialog
    :model-value="modelValue"
    :title="isEdit ? '她的设定' : '新建陪伴角色'"
    width="560px"
    align-center
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <el-form label-position="top" class="cform">
      <el-form-item label="她的名字" required>
        <el-input v-model="form.name" maxlength="24" show-word-limit placeholder="比如：小鲸" />
      </el-form-item>
      <el-form-item label="她怎么称呼你">
        <el-input v-model="form.callSign" maxlength="16" placeholder="留空则用默认称呼「主人」" />
      </el-form-item>
      <el-form-item label="她是谁">
        <el-input
          v-model="form.identity"
          type="textarea"
          :rows="2"
          maxlength="300"
          show-word-limit
          placeholder="留空用默认人设：住在你电脑里的小鲸鱼，圆滚滚的"
        />
      </el-form-item>
      <el-form-item label="性格">
        <el-input
          v-model="form.personality"
          type="textarea"
          :rows="2"
          maxlength="300"
          show-word-limit
          placeholder="比如：好奇、黏人但不烦人，嘴硬心软"
        />
      </el-form-item>
      <el-form-item label="说话方式">
        <el-input v-model="form.voice" maxlength="200" placeholder="比如：短句，一次一两句，爱用「欸」「唔」" />
      </el-form-item>
      <div class="cform-row">
        <el-form-item label="喜欢">
          <el-input v-model="form.interests" placeholder="顿号分隔：下雨天、猫、白米饭" />
        </el-form-item>
        <el-form-item label="不喜欢">
          <el-input v-model="form.dislikes" placeholder="说教、客套" />
        </el-form-item>
      </div>
      <el-form-item label="她的时区（决定作息与「今天」怎么切）">
        <el-select v-model="form.timeZone" filterable>
          <el-option v-for="zone in TIME_ZONES" :key="zone" :label="zone" :value="zone" />
        </el-select>
      </el-form-item>
      <el-form-item label="补充设定（可选，附在设定卡末尾）">
        <el-input
          v-model="form.systemPrompt"
          type="textarea"
          :rows="2"
          maxlength="1000"
          show-word-limit
          placeholder="比如：她怕打雷，打雷的时候话会变少"
        />
      </el-form-item>
      <el-collapse v-model="advancedOpen" class="cform-advanced">
        <el-collapse-item title="高级：完整人设 JSON（外形、日常、底线等都在这里）" name="json">
          <el-input
            v-model="form.personaJsonText"
            type="textarea"
            :rows="8"
            spellcheck="false"
            @input="jsonEdited = true"
          />
          <p class="cform-hint">
            直接改这里会整份生效，上面的简单字段不再参与；留空表示用内置模板。
          </p>
        </el-collapse-item>
      </el-collapse>
    </el-form>
    <template #footer>
      <el-button text @click="$emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!canSubmit" @click="submit">
        {{ isEdit ? '保存' : '创建并开始' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 陪伴角色设定表单（新建 + 编辑）。
 *
 * <p>为什么简单字段只覆盖五维：身份、性格、说话方式、喜欢、不喜欢——这五项决定"她像不像一个人"，
 * 也是用户真正说得出来的部分；外形、日常、底线由模板给足，想改的人走「高级：完整人设 JSON」。
 * 把十三维全摊成输入框，用户会一个都不填。</p>
 *
 * <p>为什么编辑时按"合并"提交而不是整份替换：档案里还有用户没在表单里看到的那几维，
 * 整份替换会把它们清空——「改了说话方式，她的外形设定没了」就是这么来的。</p>
 */
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { createCompanion, updateCompanion } from '@/shared/api/companion'

const props = defineProps({
  /** 是否显示 */
  modelValue: { type: Boolean, default: false },
  /** 要编辑的角色（为空=新建） */
  companion: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue', 'saved'])

/** 常用时区（可搜索；不追求覆盖全球，够用且不误导）。 */
const TIME_ZONES = ['Asia/Shanghai', 'Asia/Tokyo', 'Asia/Singapore', 'Europe/London', 'America/New_York']

/** 表单里的简单字段 → 人设档案键（顺序即合并顺序）。 */
const TEXT_DIMS = [
  { field: 'identity', key: 'identity' },
  { field: 'personality', key: 'personality' },
  { field: 'voice', key: 'voice' }
]

/** 列表维（顿号/逗号分隔 → 数组）。 */
const LIST_DIMS = [
  { field: 'interests', key: 'interests' },
  { field: 'dislikes', key: 'dislikes' }
]

const saving = ref(false)
const jsonEdited = ref(false)
const advancedOpen = ref([])
const form = reactive({
  name: '',
  callSign: '',
  identity: '',
  personality: '',
  voice: '',
  interests: '',
  dislikes: '',
  timeZone: 'Asia/Shanghai',
  systemPrompt: '',
  personaJsonText: ''
})

const isEdit = computed(() => Boolean(props.companion?.companionId))
const canSubmit = computed(() => form.name.trim().length > 0)

// 每次打开都按当前角色重置：关掉再打开不该还留着上一次的草稿（编辑时更不该留着别人的设定）。
watch(() => props.modelValue, (visible) => {
  if (visible) fill(props.companion)
})

/**
 * 用角色主档填充表单。
 *
 * @param {object|null} companion 角色（为空=新建，全部留空以使用默认模板）
 */
function fill(companion) {
  jsonEdited.value = false
  advancedOpen.value = []
  form.name = companion?.name || ''
  form.callSign = companion?.callSign || ''
  form.timeZone = companion?.timeZone || 'Asia/Shanghai'
  form.systemPrompt = companion?.systemPrompt || ''
  const persona = parsePersona(companion?.personaJson)
  form.identity = textOf(persona.identity)
  form.personality = textOf(persona.personality)
  form.voice = textOf(persona.voice ?? persona.speech_style)
  form.interests = listOf(persona.interests)
  form.dislikes = listOf(persona.dislikes)
  form.personaJsonText = companion?.personaJson || ''
}

/**
 * 组装要提交的人设 JSON。
 *
 * <p>新建时只交用户填了的维（其余由服务端用模板补齐）；编辑时以原档案为底，只改这五维。</p>
 *
 * @returns {{json: string|null, error: string}} json 为空表示用模板
 */
function buildPersona() {
  if (jsonEdited.value) {
    const raw = form.personaJsonText.trim()
    if (!raw) return { json: null, error: '' }
    try {
      JSON.parse(raw)
      return { json: raw, error: '' }
    } catch (e) {
      return { json: null, error: '人设 JSON 格式有误：' + (e?.message || '请检查括号与引号') }
    }
  }
  const base = isEdit.value ? parsePersona(props.companion?.personaJson) : {}
  for (const dim of TEXT_DIMS) {
    putOrRemove(base, dim.key, form[dim.field])
  }
  for (const dim of LIST_DIMS) {
    const items = splitItems(form[dim.field])
    if (items.length) base[dim.key] = items
    else delete base[dim.key]
  }
  return { json: Object.keys(base).length ? JSON.stringify(base) : null, error: '' }
}

/**
 * 提交（新建走 POST，编辑走 PATCH）。
 *
 * @returns {Promise<void>}
 */
async function submit() {
  if (!canSubmit.value || saving.value) return
  const persona = buildPersona()
  if (persona.error) {
    ElMessage.error(persona.error)
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name.trim(),
      callSign: form.callSign.trim() || null,
      personaJson: persona.json,
      systemPrompt: form.systemPrompt.trim() || null,
      timeZone: form.timeZone
    }
    const saved = isEdit.value
      ? await updateCompanion(props.companion.companionId, payload)
      : await createCompanion(payload)
    emit('saved', saved)
    emit('update:modelValue', false)
  } catch (e) {
    ElMessage.error((isEdit.value ? '保存失败：' : '创建失败：') + (e?.message || '请稍后重试'))
  } finally {
    saving.value = false
  }
}

/** JSON 文本 → 对象（空/非法一律当空对象：人设坏了也不该让表单打不开）。 */
function parsePersona(json) {
  if (!json) return {}
  try {
    const parsed = JSON.parse(json)
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? { ...parsed } : {}
  } catch {
    return {}
  }
}

/** 档案里的文本维（数组也要能显示成一行）。 */
function textOf(value) {
  if (Array.isArray(value)) return value.join('、')
  return typeof value === 'string' ? value : ''
}

/** 档案里的列表维 → 顿号分隔的一行。 */
function listOf(value) {
  if (Array.isArray(value)) return value.filter(v => typeof v === 'string' && v.trim()).join('、')
  return typeof value === 'string' ? value : ''
}

/** 一行文本 → 条目（顿号、逗号、分号、空白都算分隔）。 */
function splitItems(text) {
  return String(text || '')
    .split(/[、,，;；\s]+/)
    .map(item => item.trim())
    .filter(Boolean)
}

/** 写一维：空白表示清掉这一维（编辑时用户主动清空就是清空）。 */
function putOrRemove(target, key, value) {
  const text = String(value || '').trim()
  if (text) target[key] = text
  else delete target[key]
}
</script>

<style scoped>
.cform {
  padding-right: 4px;
}
.cform-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.cform-advanced {
  margin-top: 4px;
}
.cform-hint {
  margin: 6px 0 0;
  color: var(--text-tertiary);
  font-size: 12px;
  line-height: 1.5;
}
</style>
