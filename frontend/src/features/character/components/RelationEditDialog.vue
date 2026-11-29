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

  RelationEditDialog：新建/编辑关系弹窗（从 RelationTopology.vue 的「关系编辑弹窗」区块整体提取）。

  表单由弹窗自己持有：工作台每次打开时给一份**新的** seed（预填值），弹窗灌进本地表单，
  保存时把整份表单值上抛。这样「打开弹窗」与「保存」都是单向数据流，弹窗不会回写父级 props。
-->
<template>
  <el-dialog
    :model-value="visible"
    :title="mode === 'edit' ? '编辑关系' : '新增关系'"
    width="540px"
    top="8vh"
    @update:model-value="(v) => emit('update:visible', v)"
  >
    <el-form label-width="76px" size="default">
      <el-form-item label="从（起点）">
        <el-select v-model="form.fromKey" filterable placeholder="选择起点角色（NPC/普通人群/待补充）">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="到（目标）">
        <el-select v-model="form.toKey" filterable placeholder="选择目标角色">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="关系类型">
        <el-input v-model="form.relationType" placeholder="如：师徒 / 挚友 / 敌对（50 字内）" maxlength="50" />
      </el-form-item>
      <el-form-item label="描述">
        <el-input v-model="form.description" type="textarea" :rows="2" placeholder="关系描述（可空）" maxlength="255" />
      </el-form-item>
      <el-form-item label="好感">
        <el-input-number v-model="form.affinity" :min="-100" :max="100" :step="1" controls-position="right" />
        <span class="rel-form-hint">-100 厌恶 ~ 100 喜爱</span>
      </el-form-item>
      <el-form-item label="信任">
        <el-input-number v-model="form.trust" :min="0" :max="100" :step="1" controls-position="right" />
        <span class="rel-form-hint">0~100</span>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="form.relationState" placeholder="自动按好感/信任计算">
          <el-option label="自动计算（按好感/信任）" value="auto" />
          <el-option label="陌生" value="stranger" />
          <el-option label="相识" value="acquaintance" />
          <el-option label="朋友" value="friend" />
          <el-option label="亲密" value="intimate" />
          <el-option label="对手" value="rival" />
          <el-option label="敌对" value="hostile" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!form.fromKey || !form.toKey" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 新建/编辑关系弹窗。
 *
 * <p>与拆分前一致：起点/终点可空判定只看两个 fromKey/toKey；状态选「自动」时载荷里传 null
 * （由后端按好感/信任推算），这段判定留在工作台的保存流程里，本组件只负责收集表单值。</p>
 */
import { reactive, watch } from 'vue'

const props = defineProps({
  /** 是否打开（v-model:visible） */
  visible: { type: Boolean, default: false },
  /** 模式：create / edit（只影响标题） */
  mode: { type: String, default: 'create' },
  /** 预填值（每次打开换新对象） */
  seed: { type: Object, default: null },
  /** 可选节点（模型节点：npc/crowd/ghost） */
  nodes: { type: Array, default: () => [] },
  /** 保存中 */
  saving: { type: Boolean, default: false }
})

const emit = defineEmits(['update:visible', 'save'])

/** 本地表单（结构逐字沿用拆分前的工作台 form） */
const form = reactive({
  fromKey: '', toKey: '',
  relationType: '', description: '',
  affinity: 0, trust: 0, relationState: 'auto'
})

/** 打开时用工作台给的初始值覆盖本地表单（同一 tick 内先换 seed 再打开，故合并成一次监听） */
watch([() => props.visible, () => props.seed], ([vis, seed]) => {
  if (!vis || !seed) return
  Object.assign(form, seed)
})

/** 节点下拉标签 */
function nodeLabel(n) {
  const tag = n.kind === 'crowd' ? '普通' : n.kind === 'ghost' ? '待补' : (n.type === 'common' ? 'NPC' : '特殊')
  return `${n.name}（${tag}）`
}

/** 保存：整份表单值上抛（载荷组装在 composable，行为与拆分前一致） */
function save() {
  if (!form.fromKey || !form.toKey) return
  emit('save', { ...form })
}
</script>

<style scoped>
.rel-form-hint { margin-left: 8px; font-size: 0.7rem; color: var(--text-tertiary); }
</style>
