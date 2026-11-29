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
  <div class="character-view project-col">
    <!-- 左栏：角色列表（R6-A4 §4.4.2 拆出 components/CharacterListPanel.vue；筛选/选中态仍在 composable） -->
    <CharacterListPanel
      v-model:type-filter="typeFilter"
      :characters="characters"
      :filtered-chars="filteredChars"
      :current-char="currentChar"
      :generating-all="generatingAll"
      @select-character="selectChar"
      @open-char-dialog="openCharDialog"
      @remove-character="removeCharacter"
      @generate-all="generateAll"
      @open-cast="openAiCast"
    />

    <!-- 右栏：角色详情，分 Tab（「关系拓扑」无需选中角色即可查看全角色网络图，其余 Tab 需选中角色） -->
    <div class="char-main">
      <!-- 顶部操作条：仅选中角色时显示（一页一头：详情头留在父组件，不随 Tab 容器下沉） -->
      <div v-if="currentChar" class="detail-header">
        <div class="detail-name">
          {{ currentChar.name }}
          <el-tag v-if="currentChar.isProtagonist === 1" size="small" type="danger">主角</el-tag>
          <el-tag v-if="currentChar.type === 'common'" size="small" type="info">普通型</el-tag>
        </div>
        <div class="detail-ops">
          <el-tag v-if="roleCard" size="small" effect="plain" class="card-version">v{{ roleCard.version }}</el-tag>
          <el-button size="small" :loading="generatingMap[currentChar.id]" @click="generateOne(currentChar)">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ roleCard ? '重新生成' : '生成角色档案' }}
          </el-button>
          <el-button size="small" plain @click="openVersions">
            <el-icon><HIcon name="Clock" /></el-icon>&nbsp;版本历史
          </el-button>
        </div>
      </div>

      <!-- Tab 容器（R6-A4 §4.4.2 拆出 components/CharacterDetailTabs.vue）：
             概览 / 角色档案 / 记忆 / 目标·计划 / 状态 / 关系拓扑 / 人格与面具。
             infoTab 是跨栏共享状态（拓扑 :active、selectChar 重置都读它），所以留在本组件。 -->
      <CharacterDetailTabs
        v-model:tab="infoTab"
        :character="currentChar"
        :project-id="projectId"
        :role-card="roleCard"
        :char-refresh-key="charRefreshKey"
        :growth-of="growthOf"
        @edit-character="openCharDialog"
        @generate-card="generateOne"
        @edit-persona="openPersonaEditor"
        @open-versions="openVersions"
        @select-character="selectCharFromTopology"
        @clear-selection="clearSelectionFromTopology"
      />
    </div>

    <!-- 角色新增/编辑对话框：只需输入 名字 + 详细信息 + 重要度 + 是否主角，保存后可直接生成角色卡 -->
    <el-dialog
      v-model="charDialog.visible"
      :title="charDialog.editId ? '编辑角色' : '新增角色'"
      width="640px"
      top="6vh"
    >
      <el-form :model="charDialog.form" label-width="80px">
        <el-form-item label="姓名" required>
          <el-input v-model="charDialog.form.name" maxlength="50" placeholder="角色名字（必填）" />
        </el-form-item>
        <el-form-item label="详细信息" required>
          <el-input
            v-model="charDialog.form.detail"
            type="textarea"
            :rows="12"
            maxlength="20000"
            show-word-limit
            placeholder="填写角色的完整详细信息：背景经历、性格特质、能力体系、社会关系、语言风格、语录、目标、心结等。AI 将【严格遵循、只可多不可少】地据此生成 11 维角色档案（杜绝 OOC）。"
          />
        </el-form-item>
        <el-form-item label="重要度">
          <el-rate v-model="charDialog.form.importance" :max="5" />
        </el-form-item>
        <el-form-item label="主角">
          <el-switch v-model="charDialog.form.isProtagonist" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-collapse class="char-adv-collapse">
          <el-collapse-item title="高级选项（头衔 / 类型 / 位置，可留空）" name="adv">
            <el-form-item label="头衔"
              ><el-input v-model="charDialog.form.title" maxlength="50" placeholder="如：帝国首席法师"
            /></el-form-item>
            <el-form-item label="类型">
              <el-radio-group v-model="charDialog.form.type">
                <el-radio value="special">特殊型</el-radio>
                <el-radio value="common">普通型</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="位置">
              <el-select
                v-model="charDialog.form.location"
                clearable
                filterable
                allow-create
                default-first-option
                style="width: 100%"
                placeholder="地点表候选或自由输入（保存时自动归一到地点表）"
              >
                <el-option v-for="loc in locationOptions" :key="loc" :label="loc" :value="loc" />
              </el-select>
            </el-form-item>
          </el-collapse-item>
        </el-collapse>
        <el-form-item label="生成角色档案">
          <el-switch v-model="charDialog.autoGen" />
          <span class="char-auto-hint">保存后立即按世界观 + 详细信息生成 11 维角色档案</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="charDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="savingChar" @click="saveChar">
          保存{{ charDialog.autoGen ? '并生成角色档案' : '' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 角色档案编辑器（personaJson 手动编辑；入口已在「角色档案（11 维）」Tab 置灰——编辑器属 G1b） -->
    <el-dialog v-model="cardDialog.visible" :title="`编辑角色档案 · ${currentChar?.name}`" width="760px" top="6vh">
      <el-alert
        type="warning"
        :closable="false"
        class="card-edit-hint"
        title="编辑器属 G1b，尚未开放"
        description="本对话框为 G1b 的预留入口（当前入口按钮已置灰）。档案存储为 11 维 v2 契约（schema_version=2 + dims{...}），提交后由后端按分维来源分派落库。"
      />
      <el-input v-model="cardDialog.persona" type="textarea" :rows="18" class="code-input" spellcheck="false" />
      <template #footer>
        <el-button @click="cardDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="cardDialog.saving" @click="saveCard">保存为新版本</el-button>
      </template>
    </el-dialog>

    <!-- 角色档案版本历史对话框（G1b：actor_profile_revision 落地，真历史 + 可回滚） -->
    <el-dialog v-model="versionDialog" :title="`角色档案版本历史 · ${currentChar?.name}`" width="760px">
      <div class="version-hint">
        版本表（actor_profile_revision）已落地（G1b）：每次保存（AI 建档/AI 补全/手动编辑/回滚）都会追加一版快照；回滚 =
        以旧版内容保存为新版本（版本号继续自增）。
      </div>
      <div v-loading="versionLoading" class="version-list">
        <div v-if="versions.length === 0" class="side-empty">暂无版本记录</div>
        <div
          v-for="v in [...versions].reverse()"
          :key="v.version"
          class="version-item"
          :class="{ current: v.version === roleCard?.version }"
        >
          <div class="version-head">
            <el-tag size="small" :type="v.version === roleCard?.version ? 'success' : 'info'" effect="plain">
              v{{ v.version }} {{ v.version === roleCard?.version ? '· 当前' : '' }}
            </el-tag>
            <span class="version-source">{{ sourceLabel(v.source) }}</span>
            <span class="version-time">{{ (v.updatedAt || '').slice(0, 16).replace('T', ' ') }}</span>
            <el-button size="small" text type="primary" @click="viewVersion(v)">查看</el-button>
            <el-button
              v-if="v.version !== roleCard?.version"
              size="small"
              text
              type="warning"
              :loading="restoringVersion === v.version"
              @click="restoreFromVersion(v.version)"
              >回滚到此版</el-button
            >
          </div>
          <div v-if="versionDetail?.version === v.version" class="version-detail">
            <!-- 历史版本的 11 维只读展示（与主视图同源组件；含该版本的原始 JSON 折叠面板） -->
            <PersonaArchivePanel
              :key="'vd-' + versionDetail.version"
              :card="versionDetail"
              compact
              :character-name="currentChar?.name"
            />
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="versionDialog = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 角色档案可视化编辑器（G1b：表单为主 + JSON 兜底 + AI 补全缺失维 + 重新生成 + 版本历史/回滚） -->
    <PersonaEditorDialog
      v-model:visible="editorVisible"
      :card="editorCard"
      :character-name="currentChar?.name"
      @saved="onEditorSaved"
    />

    <!-- AI 生成角色（按世界观造人，复用 worldgen_character_v1；不覆盖已有同名角色） -->
    <el-dialog
      v-model="castDialog"
      title="AI 生成角色"
      width="520px"
      :close-on-click-modal="false"
      :close-on-press-escape="!castTaskRunning"
    >
      <div class="cast-body">
        <p class="cast-desc">
          AI 读取本项目世界观设定，决定「这个世界应该有哪些人」，为其生成姓名/身份/势力/职业与逐角色深度档案，
          再写入角色列表。角色必须落在既有世界观与地点之内；已存在的同名角色会自动跳过，不会覆盖你手工建的人。
        </p>
        <div class="cast-progress">
          <div class="cast-phase">{{ castCurrentLabel }}</div>
          <el-progress
            :percentage="castPercent"
            :status="
              castTaskStatus === 'failed' || castTaskStatus === 'canceled'
                ? 'exception'
                : castTaskStatus === 'succeeded'
                  ? 'success'
                  : undefined
            "
            :stroke-width="8"
          />
          <div class="cast-meta">{{ castDoneCount }}/{{ castTotalCount }} 个阶段 · {{ castStatusText }}</div>
        </div>
        <el-alert
          v-if="castTaskStatus === 'failed' || castTaskStatus === 'canceled'"
          type="error"
          :closable="false"
          show-icon
          title="生成未完成"
          :description="castErrorText || '可关闭本窗口后重试；已生成的角色会保留。'"
        />
      </div>
      <template #footer>
        <el-button :disabled="castTaskRunning" @click="castDialog = false">关闭</el-button>
        <el-button type="primary" :loading="castTaskRunning" :disabled="castTaskRunning" @click="startAiCast">
          {{ castTaskRunning ? '生成中…' : castTaskStatus === 'succeeded' ? '再生成一批' : '开始生成' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * NPC 角色页（前端布局重构 V1.0，设计文档 §3.5.1；O6 G1a 起角色卡→角色档案（11 维，只读））。
 * <p>R6-A4 施工图 §4.4.2：本视图 1,632 行拆为「父组件只做接线」+ 6 个切面/面板组件：
 * 左栏 {@code CharacterListPanel}、Tab 容器 {@code CharacterDetailTabs}（内含
 * {@code CharacterProfileTab} 11 维档案、{@code CharacterGoalsTab} 目标/计划、
 * {@code CharacterPhysioPanel} 状态，记忆复用既有 {@code CharacterMemoryPanel}），
 * 选中态与列表加载收在 {@code useCharacterSelection}。DOM 层级/class/文案/lazy 一律未改。</p>
 * <p>本组件保留的职责：详情头部（名字/版本/生成/版本历史）、角色新增编辑对话框、
 * 档案 JSON 编辑器（G1b 预留）、版本历史对话框、AI 捏人进度对话框，以及这些内容的接线。</p>
 * <p>数据来源：/api/worlds/{id}/characters、/api/characters/{id}/card(versions)、
 * /api/debug/growth/*（状态/记忆族接口见各自面板）。</p>
 */
import { nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  createCharacter,
  updateCharacter,
  editCharacterCard,
  fetchCharacterCardVersions,
  restoreCharacterCard
} from '@/shared/api'
import PersonaArchivePanel from '../components/PersonaArchivePanel.vue'
// G1b：11 维档案可视化编辑器（表单为主 + JSON 兜底 + AI 补全缺失维 + 版本历史/回滚）
import PersonaEditorDialog from '../components/PersonaEditorDialog.vue'
// 档案来源中文名（与 PersonaArchivePanel 同源，避免两处映射漂移）
import { sourceLabel } from '../personaArchive'
// V2.0 §13.4 / R6-A4 §4.4.2：左栏与右栏 Tab 容器整页搬迁为独立组件
import CharacterListPanel from '../components/CharacterListPanel.vue'
import CharacterDetailTabs from '../components/CharacterDetailTabs.vue'
// 选中态 + 列表加载编排 + AI 捏人轮询（唯一一份跨栏共享状态）
import { useCharacterSelection } from '../composables/useCharacterSelection'

const route = useRoute()
const router = useRouter()
const projectId = Number(route.params.id)

// 全局拓扑页「补充」跳转参数：?from=topology&name=角色名 → 自动打开新增弹窗并预填角色名，保存后回跳拓扑页
const fromTopology = route.query.from === 'topology'
const supplementName = route.query.name ? String(route.query.name) : ''

const {
  characters,
  currentChar,
  typeFilter,
  filteredChars,
  generatingMap,
  generatingAll,
  infoTab,
  roleCard,
  growthOf,
  charRefreshKey,
  loadChars,
  loadRoleCard,
  selectChar,
  selectCharFromTopology,
  clearSelectionFromTopology,
  generateOne,
  generateOneById,
  generateAll,
  removeCharacter,
  locationOptions,
  loadLocationOptions,
  castDialog,
  castTaskStatus,
  castTaskRunning,
  castPercent,
  castDoneCount,
  castTotalCount,
  castCurrentLabel,
  castStatusText,
  castErrorText,
  openAiCast,
  startAiCast
} = useCharacterSelection(projectId)

/**
 * 状态 Tab 需求清单（9 项：生理四需 + 健康 + 清洁/社交/趣味 + 舒适）。
 *
 * <p><b>刻意留在父组件（R6-A4 拆分说明）</b>：该常量在拆分前就是「定义但未使用」的绑定
 * （模板里的需求行是逐行硬编码的）。若它随状态切面搬进 CharacterPhysioPanel.vue，
 * 就会把一条被抑制的存量告警变成新文件里的真实 no-unused-vars 违规、把抑制台账撑大。
 * 台账清理（删除常量或改由面板消费）留给主代理的专门批次，本批只搬模板不动它。</p>
 */
const NEEDS = [
  { key: 'hunger', label: '饥饿' },
  { key: 'thirst', label: '口渴' },
  { key: 'energy', label: '精力' },
  { key: 'bladder', label: '膀胱' },
  { key: 'health', label: '健康' },
  { key: 'hygiene', label: '清洁' },
  { key: 'social', label: '社交' },
  { key: 'fun', label: '趣味' },
  { key: 'comfort', label: '舒适' }
]

// ===== 对话框 =====
const charDialog = reactive({
  visible: false,
  editId: null,
  saving: false,
  autoGen: true,
  form: { name: '', title: '', detail: '', type: 'special', importance: 3, isProtagonist: 0, location: '' }
})
// 档案编辑器（G1b 预留）：只保留 personaJson——systemPrompt 字段随 G1a 废弃（已从入参/表单移除）
const cardDialog = reactive({ visible: false, persona: '', saving: false })
const versionDialog = ref(false)
const versionLoading = ref(false)
const versions = ref([])
const versionDetail = ref(null)

/** 打开角色新增/编辑对话框（新增默认开启「保存后自动生成角色卡」） */
function openCharDialog(row) {
  if (row) {
    charDialog.editId = row.id
    Object.assign(charDialog.form, {
      name: row.name,
      title: row.title,
      detail: row.detail,
      type: row.type,
      importance: row.importance,
      isProtagonist: row.isProtagonist,
      location: row.location || ''
    })
    charDialog.autoGen = true
  } else {
    charDialog.editId = null
    Object.assign(charDialog.form, {
      name: '',
      title: '',
      detail: '',
      type: 'special',
      importance: 3,
      isProtagonist: 0,
      location: ''
    })
    charDialog.autoGen = true
  }
  charDialog.visible = true
}

/** 全局拓扑页「补充」入口：自动打开新增弹窗并预填角色名（保存后回跳拓扑页） */
function openSupplement(name) {
  charDialog.editId = null
  Object.assign(charDialog.form, {
    name: name || '',
    title: '',
    detail: '',
    type: 'special',
    importance: 3,
    isProtagonist: 0,
    location: ''
  })
  charDialog.autoGen = true
  charDialog.visible = true
}

/**
 * 保存角色（重构后的新增逻辑）：只需输入 姓名 + 详细信息 + 重要度 + 是否主角。
 * 保存后若勾选「自动生成角色档案」，立即严格按 世界观 + 详细信息 生成 11 维角色档案，
 * 并自动选中该角色展示到「角色档案（11 维）」Tab。
 */
async function saveChar() {
  const f = charDialog.form
  if (!f.name.trim()) return ElMessage.warning('请填写角色姓名')
  if (!f.detail.trim())
    return ElMessage.warning('请填写角色详细信息（AI 将严格依据它生成 11 维角色档案，只可多不可少）')
  charDialog.saving = true
  try {
    const payload = {
      name: f.name.trim(),
      title: f.title || null,
      detail: f.detail || null,
      type: f.type,
      importance: f.importance,
      isProtagonist: f.isProtagonist,
      location: (f.location || '').trim() || null
    }
    let id = charDialog.editId
    if (id) {
      await updateCharacter(id, payload)
    } else {
      const created = await createCharacter(projectId, payload)
      id = created.id
    }
    charDialog.visible = false
    await loadChars()
    // 自动生成角色档案：严格按世界观 + 详细信息生成 11 维档案（只可多不可少）
    if (charDialog.autoGen && f.detail.trim()) {
      await generateOneById(id, `「${f.name.trim()}」`)
      if (currentChar.value?.id === id) {
        await loadRoleCard()
        infoTab.value = 'card'
      }
    }
    ElMessage.success('角色已保存')
    // 全局拓扑页「补充」流程：保存成功后回到拓扑页（自动按名称全表扫描关联由后端完成）
    if (fromTopology) {
      router.replace(`/world/${projectId}/topology`)
      return
    }
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    charDialog.saving = false
  }
}

/**
 * 打开角色档案 JSON 编辑对话框。
 *
 * <p><b>G1b 预留（当前不可达）</b>：「角色档案（11 维）」Tab 的编辑入口按钮已置灰，
 * 故本函数与上方 {@code cardDialog} 对话框现阶段不会被触发——保留原样是为了让 G1b 的档案编辑器
 * 只做"解禁入口 + 补校验"，不必重建 UI 与保存链路。R6-A4 拆分时同样原样留在父组件，
 * 以免把这条被抑制的存量告警变成新文件里的真实违规。</p>
 */
function openCardEdit() {
  if (!roleCard.value) return
  cardDialog.persona = prettyJson(roleCard.value.personaJson)
  cardDialog.visible = true
}

/** 保存角色档案（新版本，source=manual；只提交 personaJson——systemPrompt 入参已废弃） */
async function saveCard() {
  cardDialog.saving = true
  try {
    const card = await editCharacterCard(currentChar.value.id, {
      personaJson: cardDialog.persona
    })
    roleCard.value = card
    cardDialog.visible = false
    ElMessage.success(`角色档案已保存为新版本 v${card.version}`)
    await loadChars()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    cardDialog.saving = false
  }
}

/** 打开版本历史对话框 */
async function openVersions() {
  versionDialog.value = true
  versionLoading.value = true
  versionDetail.value = null
  try {
    versions.value = await fetchCharacterCardVersions(currentChar.value.id)
  } catch (e) {
    ElMessage.error(e.message || '加载版本失败')
    versions.value = []
  } finally {
    versionLoading.value = false
  }
}

// ===== G1b：档案可视化编辑器（PersonaEditorDialog） =====
const editorVisible = ref(false)
const editorCard = ref(null)

/** 打开 11 维档案编辑器（G1b 解禁入口；角色切换/重新加载后 editorCard 跟随 roleCard） */
function openPersonaEditor() {
  if (!currentChar.value) return
  editorCard.value = roleCard.value
  editorVisible.value = true
}

/** 编辑器保存/补全/重新生成/回滚成功后：刷新主视图档案与列表标记 */
async function onEditorSaved(card) {
  roleCard.value = card || null
  if (card) {
    editorCard.value = card
    ElMessage.success(`角色档案已更新：v${card.version}`)
  }
  await loadChars()
}

/** 版本历史对话框内回滚到指定版本（保存为新版本 source=restored） */
async function restoreFromVersion(version) {
  restoringVersion.value = version
  try {
    const card = await restoreCharacterCard(currentChar.value.id, version)
    roleCard.value = card
    ElMessage.success(`已回滚到 v${version}（保存为新版本 v${card.version}）`)
    await openVersions()
    await loadChars()
  } catch (e) {
    ElMessage.error(e.response?.data?.message || e.message || '回滚失败')
  } finally {
    restoringVersion.value = null
  }
}
const restoringVersion = ref(null)

/** 查看某个历史版本详情 */
function viewVersion(v) {
  versionDetail.value = versionDetail.value?.version === v.version ? null : v
}

/** 格式化 JSON 文本（G1b 预留的档案编辑器预填用） */
function prettyJson(text) {
  if (!text) return ''
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch (_) {
    return text || ''
  }
}

onMounted(async () => {
  await loadChars()
  await loadLocationOptions()
  // 全局拓扑页「补充」跳转（?from=topology&name=角色名）：加载完列表后自动打开新增弹窗并预填角色名
  if (fromTopology && supplementName) {
    await nextTick()
    openSupplement(supplementName)
  }
})

// 离页停轮询由 useCharacterSelection 的 onBeforeUnmount 承担（轮询只有那一个所有者）
</script>

<style scoped>
/* 高度取外壳内容区 100%（替代 calc(100vh - 140px) 魔法值：顶栏/内边距/密度变化自动适应） */
.character-view {
  display: flex;
  gap: 16px;
  height: 100%;
  min-height: 0;
}

/* 左栏的 .char-side / .side-* / .char-* 样式已随模板迁到 CharacterListPanel.vue（R6-A4 §4.4.2） */

/* 右栏 */
/* 右栏：内容面用不透明表面（--surface-content）。
   改前是 --bg-layer-1（半透明），角色描述这类长文直接压在云画布上、字发灰。 */
.char-main {
  flex: 1;
  background: var(--surface-content, var(--bg-layer-1));
  border-radius: var(--radius-md, 12px);
  border: 1px solid var(--border-l1);
  padding: 14px 18px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.detail-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.detail-name {
  font-size: 1.1rem;
  font-weight: 700;
  color: var(--text-primary);
  display: flex;
  align-items: center;
  gap: 8px;
}
.detail-ops {
  display: flex;
  align-items: center;
  gap: 8px;
}
.card-version {
  margin-right: 4px;
}
/* 右栏 Tab 区（.info-tabs 及其 :deep 滚动规则）已随 el-tabs 迁到 CharacterDetailTabs.vue */

/* 概览 Tab 的 .ov-* 样式已在 CharacterOverviewPanel.vue；档案切面的 .persona-ops 在 CharacterProfileTab.vue；
   目标/计划的 .gp-* 在 CharacterGoalsTab.vue；状态的 .st-* 在 CharacterPhysioPanel.vue；
   人格与面具的 .pm-* 在 CharacterDetailTabs.vue（R6-A4 §4.4.2）。 */

/* 结构化角色卡（历史样式，当前模板无引用；R6-A4 只搬模板，不在此批清理） */
.persona-sections {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.p-section {
}
.p-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: 0.95rem;
  margin-bottom: 8px;
  padding-bottom: 6px;
  border-bottom: 1px solid var(--border-light);
}
.p-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 8px 16px;
}
.p-cell {
  display: flex;
  gap: 8px;
}
.p-cell .k {
  color: var(--text-secondary);
  font-size: 0.78rem;
  flex-shrink: 0;
}
.p-cell .v {
  color: var(--text-primary);
  font-size: 0.85rem;
}
.p-list {
}
.p-label {
  font-size: 0.75rem;
  color: var(--text-secondary);
  margin: 8px 0 4px;
}
.p-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.p-text {
  font-size: 0.88rem;
  color: var(--text-regular);
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}
.p-none {
  color: var(--text-placeholder);
  font-size: 0.82rem;
}
.p-bitem {
  margin-bottom: 2px;
}

.side-empty {
  color: var(--text-secondary);
  font-size: 0.82rem;
  padding: 12px 4px;
}

/* 版本历史 */
.version-hint {
  font-size: 0.75rem;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border: 1px dashed var(--border-light);
  border-radius: 6px;
  padding: 6px 10px;
  margin-bottom: 10px;
  line-height: 1.6;
}
.version-list {
  max-height: 55vh;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.version-item {
  border: 1px solid var(--border-light);
  border-radius: 8px;
  padding: 10px 12px;
}
.version-item.current {
  border-color: #67c23a;
}
.version-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.version-source {
  font-size: 0.78rem;
  color: var(--text-secondary);
}
.version-time {
  font-size: 0.75rem;
  color: var(--text-placeholder);
  margin-left: auto;
}
.version-detail {
  margin-top: 10px;
}
.card-edit-hint {
  margin-bottom: 10px;
}
.vd-label {
  font-size: 0.75rem;
  color: var(--text-secondary);
  margin-bottom: 4px;
}
.vd-pre {
  margin: 0 0 10px;
  padding: 10px;
  background: var(--bg-layer-2);
  border-radius: 6px;
  font-size: 0.75rem;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 200px;
  overflow-y: auto;
}

.code-input {
  font-family: var(--font-mono, monospace);
  font-size: 0.82rem;
}

/* 角色新增/编辑对话框 */
.char-adv-collapse {
  margin-bottom: 8px;
  border: none;
}
.char-auto-hint {
  font-size: 0.78rem;
  color: var(--text-secondary);
  margin-left: 8px;
}

/* ==================== AI 生成角色 ==================== */
.cast-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.cast-desc {
  margin: 0;
  font-size: 0.84rem;
  line-height: 1.75;
  color: var(--text-regular);
}
.cast-progress {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid var(--border-light);
  border-radius: 10px;
  background: var(--bg-layer-2);
}
.cast-phase {
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-primary);
}
.cast-meta {
  font-size: 0.76rem;
  color: var(--text-secondary);
}
</style>
