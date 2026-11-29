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
  <div class="model-api-view" :class="{ embedded, compact }">
    <!-- 嵌入设置弹窗（embedded）或作为子页内容（compact）时标题区隐藏，由弹窗标题/页头承担，
         但保留右侧「新增供应商」操作区。 -->
    <PageHeader :class="{ 'is-embedded-ops': embedded || compact }" title="模型供应商" :desc="embedded ? '' : pageDesc">
      <template #actions>
        <el-button type="primary" @click="openProviderDialog()">
          <el-icon><HIcon name="Plus" /></el-icon>&nbsp;新增供应商
        </el-button>
      </template>
    </PageHeader>

    <!-- 三类模型一眼清：文本 / 向量 / 决策（点一下就地过滤，大供应商里不必翻找某一类）。
         决策模型与文本模型不是同一种调用——它输出概率分布而不是长文本，混在一起最容易填错位置。 -->
    <div class="role-bar">
      <button
        v-for="opt in roleFilterOptions"
        :key="opt.value || 'all'"
        type="button"
        class="role-chip"
        :class="[{ 'is-active': roleFilter === opt.value }, `is-${opt.value || 'all'}`]"
        :title="opt.hint"
        @click="roleFilter = roleFilter === opt.value ? '' : opt.value"
      >
        <span class="role-chip-name">{{ opt.label }}</span>
        <b class="role-chip-count">{{ opt.count }}</b>
      </button>
      <span class="role-bar-hint">{{ roleBarHint }}</span>
    </div>

    <!-- 供应商卡片列表：一个供应商一张卡，卡头是供应商，卡内紧跟它自己的模型（每个一行）。
         旧版是「左侧供应商导航 + 右侧详情表」，弹窗 900px 宽时模型表被压到操作列下重叠（实测截图），
         改成一列卡片后供应商与其模型天然贴在一起，也不再需要"先点左边再找右边"。 -->
    <div class="provider-list" v-loading="loading">
      <ModelProviderSection
        v-for="p in providers"
        :key="providerKey(p)"
        :provider="p"
        :provider-key="providerKey(p)"
        :project-mode="projectMode"
        :role-filter="roleFilter"
        :collapsed="isCollapsed(p)"
        :remote="remoteState(p)"
        :remote-rows="remoteRows(p)"
        :pending-count="remotePending(p)"
        :checked-count="remoteChecked(p)"
        :all-checked="allChecked(p)"
        :testing="testing === providerKey(p)"
        :fetching="fetching === providerKey(p)"
        :importing="importing === providerKey(p)"
        :busy-key="rowBusy"
        :drafts="ctxDrafts"
        @collapse-toggle="toggleCollapsed(p)"
        @test="handleTestProvider(p)"
        @edit="openProviderDialog(p)"
        @provider-command="(cmd) => handleProviderCommand(cmd, p)"
        @fetch="handleFetchRemote(p)"
        @close-remote="closeRemote(p)"
        @toggle-all="toggleAll(p)"
        @import="handleImport(p)"
        @add-model="openModelDialog(null, p)"
        @role-change="(m, role) => handleRoleChange(p, m, role)"
        @ctx-input="(key, text) => setCtxDraft(key, text)"
        @ctx-change="(m, text) => handleCtxChange(p, m, text)"
        @model-toggle="(m, enabled) => handleToggleModel(p, m, enabled)"
        @model-command="(cmd, m) => onModelCommand(cmd, p, m)"
      />

      <div v-if="!providers.length && !loading" class="pv-empty">
        <p class="emp-title">还没有供应商</p>
        <p class="muted">供应商是配置单位：一个供应商填一次 Base URL 与 API Key，其下再挂文本 / 向量 / 决策模型。</p>
        <el-button type="primary" @click="openProviderDialog()">添加第一个供应商</el-button>
      </div>
    </div>

    <!-- 供应商新增/编辑。append-to-body：本组件内嵌在 GlobalSettingsDialog 的 overflow 正文里，
         不逃出去会被裁掉下半截（历史事故）。 -->
    <el-dialog
      v-model="providerDialog.visible"
      :title="providerDialog.form.id ? '编辑供应商' : '新增供应商'"
      width="900px"
      align-center
      append-to-body
      class="h-dialog h-dialog-fit"
      :close-on-click-modal="false"
    >
      <el-form ref="providerFormRef" :model="providerDialog.form" :rules="providerRules" label-width="96px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="providerDialog.form.name" placeholder="如：DeepSeek / 智谱 / 本地网关" maxlength="50" />
        </el-form-item>
        <el-form-item label="Base URL" prop="baseUrl">
          <el-input
            v-model="providerDialog.form.baseUrl"
            placeholder="OpenAI 兼容地址，如 https://api.deepseek.com/v1"
            maxlength="255"
          />
          <div class="form-hint muted">同一供应商下的所有模型共用这个地址与 Key；末尾会自动去掉多余斜杠。</div>
        </el-form-item>
        <el-form-item label="API Key" prop="apiKey">
          <el-input
            v-model="providerDialog.form.apiKey"
            type="password"
            show-password
            :placeholder="providerDialog.form.id ? '留空表示保持原 Key 不变' : '填写该供应商的 API Key'"
            maxlength="512"
          />
        </el-form-item>
        <el-form-item label="流式支持">
          <el-switch v-model="providerDialog.form.supportsStream" />
          <span class="form-hint muted">该供应商是否支持 SSE 流式输出（对话页使用）</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="providerDialog.form.remark" placeholder="用途 / 计费说明（选填）" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="providerDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="providerDialog.saving" @click="handleSaveProvider">保存</el-button>
      </template>
    </el-dialog>

    <!-- 模型新增/编辑（名称、类别、上下文容量、默认、启用、备注） -->
    <ModelEditDialog
      v-model:visible="modelDialog.visible"
      :form="modelDialog.form"
      :saving="modelDialog.saving"
      :fetching="dialogFetching"
      :name-options="selectableDialogModels"
      @update-field="(key, value) => (modelDialog.form[key] = value)"
      @fetch-models="handleFetchInDialog"
      @save="handleSaveModel"
    />
  </div>
</template>

<script setup>
/**
 * 模型供应商设置页（供应商 → 多模型 → 类别）。
 *
 * <p>职责：用户级/项目级 AI 供应商的列表 / 新增 / 编辑 / 删除 / 设为默认 / 连通性测试，
 * 以及供应商下模型的增删改、类别分配（文本 / 向量 / 决策）、上下文容量标注、默认模型、启停、
 * 从接口拉取全部模型（拉完就地勾选导入，不再弹「添加模型」窗）。</p>
 *
 * <p>归属：projectId 传入=项目级（随 .holzyn 包导入导出），不传=用户级默认；项目空间合并展示
 * 项目级 + 用户级（来源用 _scope 标记，用户级默认仍由全局设置管理）。运行时规则「项目级优先、用户级回退」。</p>
 *
 * <p><b>布局（2026-10 重构）</b>：一列供应商卡片，卡头是供应商（名称 / 默认·用户级标记 / 主机 ·
 * Key 尾 4 位 · 模型数 / 测试·编辑·更多），卡内紧跟它自己的模型行（模型 · 类别 · 上下文 · 启用 · ⋯），
 * 模型行右侧只留一个「⋯」菜单。旧版左右分栏 + 表格 fixed-right 操作列，在 900px 设置弹窗里
 * 操作列会压到类别/备注上（用户实测反馈"模型信息和操作重合"），故废掉表格与分栏。</p>
 *
 * <p><b>上下文容量</b>只是元数据（见 ProviderModelVO#contextWindow）：不参与运行时裁剪，
 * 因为 OpenAI 兼容的 {@code GET /models} 不返回该字段，只能人工填。</p>
 *
 * <p><b>文件拆分（2026-11）</b>：纯提取，无行为改动——取数与动作在 composables/useModelApiSettings.js
 * 与 useModelEditDialog.js，供应商卡片在 components/ModelProviderSection.vue，模型表在
 * components/ModelTable.vue，模型弹窗在 components/ModelEditDialog.vue；本文件只留页面装配、
 * 类别过滤条与供应商新增/编辑弹窗（它建完供应商要接着打开模型弹窗，属于页面级编排）。</p>
 */
import { ref, reactive, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { createModelApi, updateModelApi } from '@/shared/api'
import PageHeader from '@/shared/layout/PageHeader.vue'
import ModelProviderSection from '../components/ModelProviderSection.vue'
import ModelEditDialog from '../components/ModelEditDialog.vue'
import { useModelApiSettings } from '../composables/useModelApiSettings'
import { useModelEditDialog } from '../composables/useModelEditDialog'

const props = defineProps({
  projectId: { type: [String, Number], default: null },
  embedded: { type: Boolean, default: false },
  compact: { type: Boolean, default: false }
})

/**
 * 列表重载后通知外层（changed）。
 *
 * <p>为什么需要：首启引导把本组件整页内嵌进「连接模型」步，外层要据此刷新
 * 「已配置 N 个供应商」与「AI 补充生成」的可用状态；不加这个事件，用户刚设好供应商
 * 外层还显示「未配置」，会以为没保存成功。</p>
 */
const emit = defineEmits(['changed'])

const {
  list,
  providers,
  loading,
  projectMode,
  rowProjectId,
  providerKey,
  roleFilter,
  roleFilterOptions,
  roleBarHint,
  rowBusy,
  ctxDrafts,
  setCtxDraft,
  isCollapsed,
  toggleCollapsed,
  remoteState,
  remoteRows,
  remotePending,
  remoteChecked,
  allChecked,
  toggleAll,
  closeRemote,
  testing,
  fetching,
  importing,
  handleTestProvider,
  handleProviderCommand,
  handleFetchRemote,
  handleImport,
  handleRoleChange,
  handleCtxChange,
  handleToggleModel,
  handleModelCommand,
  loadList
} = useModelApiSettings(props, emit)

const { modelDialog, dialogFetching, selectableDialogModels, openModelDialog, handleFetchInDialog, handleSaveModel } =
  useModelEditDialog({ rowProjectId, onSaved: loadList })

/** 页面描述（嵌入弹窗时不展示） */
const pageDesc = computed(() =>
  projectMode.value
    ? '供应商是配置单位：一个供应商填一次 Base URL 与 Key，其下可添加多个模型并分配类别。本项目空间合并展示「项目级」（优先）与「用户级」（回退，来源已标记）；API Key 加密存储，仅显示末 4 位。'
    : '供应商是配置单位：一个供应商填一次 Base URL 与 Key，其下可添加文本 / 向量 / 决策模型并标注上下文容量。API Key 加密存储，仅显示末 4 位。'
)

/** 模型「⋯」菜单命令：编辑要开弹窗，其余（测试 / 设默认 / 删除）交给 composable */
function onModelCommand(cmd, p, m) {
  if (cmd === 'edit') openModelDialog(m, p)
  else handleModelCommand(cmd, p, m)
}

// ==================== 供应商弹窗 ====================
const providerFormRef = ref(null)
const providerDialog = reactive({
  visible: false,
  saving: false,
  form: { id: null, name: '', baseUrl: '', apiKey: '', supportsStream: true, remark: '' }
})
let providerScope = props.projectId ?? null

const providerRules = {
  name: [{ required: true, message: '请输入供应商名称', trigger: 'blur' }],
  baseUrl: [{ required: true, message: '请输入 Base URL', trigger: 'blur' }]
}

/** 打开新增（无参）或编辑（传供应商）弹窗 */
function openProviderDialog(row) {
  Object.assign(
    providerDialog.form,
    row
      ? {
          id: row.id,
          name: row.name,
          baseUrl: row.baseUrl,
          apiKey: '',
          supportsStream: row.supportsStream === 1,
          remark: row.remark || ''
        }
      : { id: null, name: '', baseUrl: '', apiKey: '', supportsStream: true, remark: '' }
  )
  providerScope = row ? rowProjectId(row) : (props.projectId ?? null)
  providerDialog.visible = true
}

/** 保存供应商（Key 留空=保持原值） */
async function handleSaveProvider() {
  await providerFormRef.value.validate()
  if (!providerDialog.form.id && !providerDialog.form.apiKey.trim()) {
    ElMessage.warning('请填写 API Key')
    return
  }
  providerDialog.saving = true
  try {
    const payload = {
      name: providerDialog.form.name,
      baseUrl: providerDialog.form.baseUrl,
      apiKey: providerDialog.form.apiKey,
      supportsStream: providerDialog.form.supportsStream,
      remark: providerDialog.form.remark
    }
    if (providerDialog.form.id) {
      await updateModelApi(providerDialog.form.id, payload, providerScope)
      ElMessage.success('保存成功')
      providerDialog.visible = false
      await loadList()
      return
    }
    const created = await createModelApi(payload, providerScope)
    ElMessage.success('供应商已创建，接着添加模型')
    providerDialog.visible = false
    await loadList()
    const fresh =
      list.value.find((x) => x._scope === (providerScope == null ? 'user' : 'project') && x.id === created?.id) ||
      list.value.find((x) => x.id === created?.id)
    if (fresh) openModelDialog(null, fresh)
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    providerDialog.saving = false
  }
}
</script>

<style scoped>
.model-api-view {
  width: 100%;
  max-width: var(--page-w-content, 1200px);
  margin: 0 auto;
}
.model-api-view.embedded,
.model-api-view.compact {
  max-width: none;
}
.model-api-view.embedded .page-header,
.model-api-view.compact .page-header {
  margin-bottom: 0;
}
.model-api-view.embedded .page-header.is-embedded-ops :deep(.ph-main),
.model-api-view.compact .page-header.is-embedded-ops :deep(.ph-main) {
  display: none;
}
.model-api-view.embedded .page-header.is-embedded-ops,
.model-api-view.compact .page-header.is-embedded-ops {
  justify-content: flex-end;
}

/* ===== 供应商卡片 ===== */
.provider-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 12px;
  min-height: 120px;
}

/* ===== 空态 ===== */
.pv-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 40px 16px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
}
.emp-title {
  margin: 0;
  font-weight: 600;
  color: var(--text-primary);
}

/* ===== 三类模型过滤条 ===== */
.role-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin: 2px 0 10px;
}
.role-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  font-size: var(--density-font-sm, 0.82rem);
  color: var(--text-secondary);
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: 999px;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    color 0.15s ease,
    background 0.15s ease;
}
.role-chip:hover {
  border-color: var(--border-l2, var(--border-l1));
  color: var(--text-primary);
}
.role-chip.is-active {
  color: var(--brand-primary, var(--text-primary));
  border-color: var(--brand-primary, var(--border-l2));
  background: var(--bg-layer-2, var(--bg-layer-1));
}
.role-chip-count {
  min-width: 1.2em;
  text-align: center;
  font-weight: 600;
  color: var(--text-primary);
}
.role-chip.is-active .role-chip-count {
  color: var(--brand-primary, var(--text-primary));
}
/* 过滤条右侧的说明：贴在壁纸背景上时纯文字几乎看不见，给它一个浅底胶囊 */
.role-bar-hint {
  margin-left: auto;
  padding: 3px 10px;
  color: var(--text-secondary);
  background: var(--bg-layer-1);
  border: 1px dashed var(--border-l1);
  border-radius: 999px;
  font-size: var(--density-font-sm, 0.82rem);
}

/* ===== 弹窗内小件（供应商弹窗用；模型弹窗的同名样式跟着组件走） ===== */
/* 表单说明必须独占一行：.el-form-item__content 是 flex 容器，行内 hint 会挤在控件右侧，
   实测「决策模型」radio 与类别说明、上下文输入与其说明会重叠成一条。 */
.form-hint {
  flex: 1 0 100%;
  width: 100%;
  margin-top: 4px;
  line-height: 1.6;
}
.muted {
  color: var(--text-placeholder);
  font-size: var(--density-font-sm, 0.82rem);
}
</style>
