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
    陪伴角色档案的导入确认。
    「覆盖」会抹掉本机同一个她的全部对话与记忆，属于不可逆操作，因此导入前必须把
    「包里是谁、有多少条记录、本机是否已有她」摆出来让用户自己选。
  -->
  <el-dialog
    :model-value="modelValue"
    title="导入角色档案"
    width="460px"
    :close-on-click-modal="!busy"
    :close-on-press-escape="!busy"
    @update:model-value="(v) => !busy && emit('update:modelValue', v)"
    @closed="reset"
  >
    <div v-if="loading" class="cai-hint">正在读档案…</div>

    <template v-else-if="preview">
      <p class="cai-name">{{ preview.name }}</p>
      <ul class="cai-meta">
        <li>对话：{{ count('messages') }} 条消息 · {{ count('threads') }} 个会话</li>
        <li>记忆 {{ count('memories') }} 条 · 日记 {{ count('diaries') }} 篇 · 笔记 {{ count('notes') }} 条</li>
        <li>她的时区：{{ preview.timezone || '—' }} · 打包时间：{{ preview.exportedAt || '—' }}</li>
      </ul>

      <el-alert
        v-if="conflict"
        type="warning"
        :closable="false"
        show-icon
        :title="`本机已经有同一个她（${preview.existingCompanionName || '同名角色'}）`"
        description="「覆盖」会用档案替换本机这个角色的全部对话、记忆与日记，无法撤销；「另存为新角色」会保留本机这一份，两个角色并存。"
      />
      <p v-else class="cai-hint">本机没有这个角色，导入后即可接着聊。</p>
    </template>

    <div v-else class="cai-hint cai-error">{{ error || '这个文件不是陪伴角色档案。' }}</div>

    <template #footer>
      <el-button :disabled="busy" @click="emit('update:modelValue', false)">取消</el-button>
      <template v-if="conflict">
        <el-button :loading="busy" @click="doImport('NEW')">另存为新角色</el-button>
        <el-button type="danger" :loading="busy" @click="doImport('OVERWRITE')">覆盖本机角色</el-button>
      </template>
      <el-button v-else-if="preview" type="primary" :loading="busy" @click="doImport('AUTO')"> 导入 </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 陪伴档案导入对话框。
 *
 * <p>为什么预览与导入是两次请求：预览只读包、不落库；导入才写库。用户在预览里看到"本机已有她"
 * 之后选的模式（覆盖 / 另存）必须作为参数重新提交——提前写库再问，等于已经替他做了不可逆的决定。</p>
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { importCompanionArchive, previewCompanionArchive } from '@/shared/api/companion'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  file: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue', 'imported'])

const loading = ref(false)
const busy = ref(false)
const preview = ref(null)
const error = ref('')

const conflict = computed(() => !!preview.value?.existingCompanionId)

watch(
  () => [props.modelValue, props.file],
  ([visible, file]) => {
    if (visible && file) void loadPreview(file)
  }
)

/**
 * 读包内摘要（失败只记在对话框里：用户点"取消"就能退回去）。
 *
 * @param {File} file 档案包
 */
async function loadPreview(file) {
  loading.value = true
  error.value = ''
  preview.value = null
  try {
    preview.value = await previewCompanionArchive(file)
  } catch (e) {
    error.value = e?.message || '读取档案失败'
  } finally {
    loading.value = false
  }
}

/**
 * 执行导入。
 *
 * @param {'AUTO'|'NEW'|'OVERWRITE'} mode 导入语义
 */
async function doImport(mode) {
  if (!props.file) return
  busy.value = true
  try {
    const result = await importCompanionArchive(props.file, mode)
    if (result?.status === 'CONFLICT') {
      // 理论上只有 AUTO 会走到这里（例如两次导入之间本机多了一个同身份角色）
      ElMessage.warning(result.detail || '本机已有同一角色，请重新选择导入方式')
      await loadPreview(props.file)
      return
    }
    emit('imported', result)
    emit('update:modelValue', false)
  } catch (e) {
    ElMessage.error('导入失败：' + (e?.message || '未知错误'))
  } finally {
    busy.value = false
  }
}

/** 从预览计数里取一项（缺失按 0 显示，不显示 undefined）。 */
function count(key) {
  return preview.value?.counts?.[key] ?? 0
}

/** 弹窗关闭后清掉上一份包的高亮与摘要，下次打开不闪旧数据。 */
function reset() {
  preview.value = null
  error.value = ''
  busy.value = false
  loading.value = false
}
</script>

<style scoped>
.cai-hint {
  font-size: 13px;
  color: var(--text-secondary);
  margin: 0;
}
.cai-error {
  color: var(--danger-color, #f56c6c);
}
.cai-name {
  margin: 0 0 8px;
  font-size: 16px;
  font-weight: 600;
}
.cai-meta {
  margin: 0 0 12px;
  padding-left: 18px;
  font-size: 13px;
  color: var(--text-secondary);
  line-height: 1.8;
}
</style>
