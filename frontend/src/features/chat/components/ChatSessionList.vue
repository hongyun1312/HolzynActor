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
  <!-- 左栏：会话 + 角色 -->
  <div class="chat-side">
    <div class="side-header">
      <span>会话</span>
      <el-button size="small" type="primary" text @click="openCreateConv"
        ><el-icon><HIcon name="Plus" /></el-icon>新建</el-button
      >
    </div>
    <div v-if="conversations.length === 0" class="side-empty">暂无会话</div>
    <template v-else>
      <!-- 会话一多，NPC 自发群聊会把玩家自己的会话挤出视线：先搜索，再按类型分组 -->
      <el-input v-model="keyword" size="small" class="conv-search" placeholder="搜索会话或地点" clearable />
      <div v-if="!myConvs.length && !npcConvs.length" class="side-empty">没有匹配的会话</div>

      <div v-if="myConvs.length" class="conv-group">
        <div class="conv-group-head">
          <span>我的会话</span>
          <span class="conv-group-count">{{ myConvs.length }}</span>
        </div>
        <div class="conv-list">
          <div
            v-for="c in myConvs"
            :key="c.id"
            class="conv-item"
            :class="{ active: c.id === currentConvId }"
            @click="$emit('select', c)"
          >
            <div class="conv-text">
              <div class="conv-title">
                {{ c.title || '未命名会话' }}
                <el-tag v-if="isGroup(c)" size="small" type="warning" effect="plain" class="conv-mode-tag">群聊</el-tag>
                <el-tag v-if="isArchived(c)" size="small" type="info" effect="plain" class="conv-mode-tag"
                  >已归档</el-tag
                >
              </div>
              <div class="conv-sub">📍 {{ c.location || '远程通讯' }} · {{ convTime(c.updatedAt) }}</div>
            </div>
            <el-button
              class="conv-del"
              size="small"
              text
              type="danger"
              @click.stop="$emit('delete', c)"
              title="删除会话"
            >
              <el-icon><HIcon name="Delete" /></el-icon>
            </el-button>
          </div>
        </div>
      </div>

      <div v-if="npcConvs.length" class="conv-group">
        <button type="button" class="conv-group-head is-toggle" :aria-expanded="npcOpen" @click="toggleNpcOpen">
          <span>NPC 内群</span>
          <span class="conv-group-count">{{ npcConvs.length }}</span>
          <span v-if="activeNpcConvs.length" class="conv-live-count">{{ activeNpcConvs.length }} 进行中</span>
          <span class="conv-caret">{{ npcOpen ? '▾' : '▸' }}</span>
        </button>
        <div v-show="npcOpen" class="conv-list">
          <div
            v-for="c in npcConvs"
            :key="c.id"
            class="conv-item"
            :class="{ active: c.id === currentConvId }"
            @click="$emit('select', c)"
          >
            <div class="conv-text">
              <div class="conv-title">
                {{ c.title || '未命名会话' }}
                <el-tag v-if="!isArchived(c)" size="small" type="success" effect="plain" class="conv-mode-tag"
                  >进行中</el-tag
                >
                <el-tag v-if="isArchived(c)" size="small" type="info" effect="plain" class="conv-mode-tag"
                  >已归档</el-tag
                >
              </div>
              <div class="conv-sub">
                📍 {{ npcGroupLocation(c) || c.location || '远程通讯' }} · {{ convTime(c.updatedAt) }}
              </div>
            </div>
            <el-button
              class="conv-del"
              size="small"
              text
              type="danger"
              @click.stop="$emit('delete', c)"
              title="删除会话"
            >
              <el-icon><HIcon name="Delete" /></el-icon>
            </el-button>
          </div>
        </div>
      </div>
    </template>
    <el-divider />
    <div class="side-header"><span>项目角色</span></div>
    <div v-if="characters.length === 0" class="side-empty">暂无角色</div>
    <div v-else class="conv-list">
      <div v-for="ch in characters" :key="ch.id" class="conv-item" @click="$emit('quick-chat', ch)">
        <el-avatar :size="24" class="char-avatar">{{ ch.name?.charAt(0) }}</el-avatar>
        <span class="conv-title">{{ ch.name }}</span>
      </div>
    </div>
  </div>

  <!-- 新建会话对话框：单聊 / 群聊（恢复群聊 UI） -->
  <el-dialog
    v-model="createDialog.visible"
    :title="createDialog.mode === 'group' ? '新建群聊会话' : '新建单聊会话'"
    width="560px"
  >
    <el-form label-width="82px">
      <el-form-item label="会话类型">
        <el-radio-group v-model="createDialog.mode" @change="onModeChange">
          <el-radio value="single">单聊（1 个角色）</el-radio>
          <el-radio value="group">群聊（多角色）</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item :label="createDialog.mode === 'group' ? '参与成员' : '成员'" required>
        <!-- B5（普通 NPC 参与通道）：单聊/群聊均支持特殊 NPC 与普通居民并列选择（memberRef 双轨） -->
        <el-select
          v-if="createDialog.mode === 'single'"
          v-model="createDialog.memberRef"
          filterable
          placeholder="选择要对话的角色 / 普通居民"
          style="width: 100%"
          @change="applyRuleTitle"
        >
          <el-option-group v-for="g in memberOptions" :key="g.label" :label="g.label">
            <el-option
              v-for="opt in g.options"
              :key="opt.ref"
              :label="opt.name + (opt.sub ? ' · ' + opt.sub : '')"
              :value="opt.ref"
            >
              <span>{{ opt.name }}</span>
              <el-tag
                v-if="opt.type === 'crowd' || opt.type === 'common'"
                size="small"
                type="warning"
                effect="plain"
                style="margin-left: 6px"
                >居民</el-tag
              >
            </el-option>
          </el-option-group>
        </el-select>
        <!-- 群聊：多选成员（≥2，可混搭特殊+普通） -->
        <el-select
          v-else
          v-model="createDialog.memberRefs"
          multiple
          filterable
          collapse-tags
          collapse-tags-tooltip
          placeholder="选择参与群聊的成员（至少 2 个）"
          style="width: 100%"
          @change="applyRuleTitle"
        >
          <el-option-group v-for="g in memberOptions" :key="g.label" :label="g.label">
            <el-option
              v-for="opt in g.options"
              :key="opt.ref"
              :label="opt.name + (opt.sub ? ' · ' + opt.sub : '')"
              :value="opt.ref"
            >
              <span>{{ opt.name }}</span>
              <el-tag
                v-if="opt.type === 'crowd' || opt.type === 'common'"
                size="small"
                type="warning"
                effect="plain"
                style="margin-left: 6px"
                >居民</el-tag
              >
            </el-option>
          </el-option-group>
        </el-select>
      </el-form-item>
      <el-form-item label="对话所在地">
        <el-select
          v-model="createDialog.location"
          filterable
          allow-create
          clearable
          default-first-option
          placeholder="选择或输入地点（如：王都酒馆、学院图书馆）"
          style="width: 100%"
          @change="applyRuleTitle"
        >
          <el-option v-for="loc in locationOptions" :key="loc" :label="loc" :value="loc" />
        </el-select>
        <div class="scene-tip">留空 = 默认通过手机等远程通讯软件进行对话（非面对面），直接影响 NPC 的回答</div>
      </el-form-item>
      <el-form-item label="当前时间">
        <div class="time-row">
          <el-input :model-value="createDialog.gameTimeText || '加载中…'" readonly placeholder="调用世界时间">
            <template #append>
              <el-button :loading="timeLoading" @click="refreshSceneTime">刷新</el-button>
            </template>
          </el-input>
        </div>
        <div class="scene-tip">调用世界时间（世界时钟），创建时快照保存，随对话注入 NPC 回答</div>
      </el-form-item>
      <el-form-item label="标题">
        <el-input
          v-model="createDialog.title"
          placeholder="自动生成专属标题，可手动修改"
          maxlength="100"
          @input="createDialog.titleTouched = true"
        >
          <template #append>
            <el-button
              :disabled="createDialog.mode === 'group'"
              :loading="createDialog.aiTitleLoading"
              @click="doAiRewriteTitle"
              >AI 重写</el-button
            >
          </template>
        </el-input>
        <div class="scene-tip">根据 角色 + 所在地 + 世界时间 自动生成；群聊不支持单角色 AI 标题，可直接手改</div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="createDialog.visible = false">取消</el-button>
      <el-button type="primary" :loading="creating" @click="doCreateConv">创建并开始对话</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * 对话页左栏：会话/群聊列表侧栏 + 新建会话对话框（R6-A4 施工图 §4.4.2，从 ChatView.vue 纯提取）。
 * <p>职责：会话列表（NPC 内群/群聊/归档标签、地点、时间）、项目角色快捷入口、新建单聊/群聊
 * （成员双轨、所在地、世界时间、规则标题/AI 标题）。数据由父组件经 useChatStream 持有，
 * 本组件只做展示 + 创建表单，创建成功后 emit('created', conv) 交给父组件刷新并切换。</p>
 */
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { createConversation, generateConversationTitle } from '@/shared/api'
import { npcRef, npcIdOf } from '@/shared/npcRef'
import { convTime, isArchived, isGroup, isNpcGroup, npcGroupLocation } from '../composables/useChatStream'

const props = defineProps({
  /** 项目 ID（创建会话/生成标题用） */
  projectId: { type: Number, required: true },
  /** 会话列表 */
  conversations: { type: Array, default: () => [] },
  /** 项目角色列表 */
  characters: { type: Array, default: () => [] },
  /** 普通居民列表（B5 成员选项） */
  npcs: { type: Array, default: () => [] },
  /** 当前选中会话 ID */
  currentConvId: { type: [Number, String, null], default: null },
  /** 对话所在地候选（父组件共享：与编辑场景弹窗同一份） */
  locationOptions: { type: Array, default: () => [] },
  /** 加载对话所在地候选（父组件实现，避免地点候选出现第二份实现） */
  loadLocationOptions: { type: Function, default: null },
  /** 读取世界时钟并回填父组件缓存（父组件实现，避免世界时钟出现第二个读口径） */
  loadWorldClock: { type: Function, default: null }
})
const emit = defineEmits(['select', 'delete', 'quick-chat', 'created'])

// B5：创建弹窗成员选择——memberRef 单选（统一身份引用 npc:3）/ memberRefs 多选
const createDialog = reactive({
  visible: false,
  mode: 'single',
  memberRef: null,
  memberRefs: [],
  title: '',
  titleTouched: false,
  location: '',
  gameTimeText: '',
  aiTitleLoading: false
})
const creating = ref(false)
// 世界时间刷新 loading（创建弹窗）
const timeLoading = ref(false)

/** 会话搜索关键词（按标题与地点过滤） */
const keyword = ref('')
/** NPC 内群是否展开（存在进行中的线程时自动展开，玩家手动点过后以手动选择为准） */
const npcOpen = ref(false)
/** 玩家是否手动折叠/展开过 NPC 内群 */
const npcOpenTouched = ref(false)

/** 关键词过滤后的会话 */
const filteredConvs = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return props.conversations || []
  return (props.conversations || []).filter((c) => `${c.title || ''} ${c.location || ''}`.toLowerCase().includes(kw))
})

/** 玩家自己的会话（单聊 / 自建群聊） */
const myConvs = computed(() => filteredConvs.value.filter((c) => !isNpcGroup(c)))
/** NPC 自发群聊 */
const npcConvs = computed(() => filteredConvs.value.filter((c) => isNpcGroup(c)))
/** NPC 自发群聊里「正在发生」的线程（未归档） */
const activeNpcConvs = computed(() => npcConvs.value.filter((c) => !isArchived(c)))

/**
 * 折叠态切换。
 * <p>手动点过之后就不再自动展开，否则玩家刚收起、下一次会话列表刷新又会弹开。</p>
 */
function toggleNpcOpen() {
  npcOpen.value = !npcOpen.value
  npcOpenTouched.value = true
}

// 世界里正在发生的群聊不该藏在折叠面板里：只要有进行中的线程就自动展开一次
watch(
  () => activeNpcConvs.value.length,
  (n) => {
    if (!npcOpenTouched.value && n > 0) npcOpen.value = true
  },
  { immediate: true }
)

// B5 成员选项：特殊角色组 + 普通居民组
const memberOptions = computed(() => {
  const specials = (props.characters || []).map((ch) => ({
    ref: npcRef(ch.id),
    name: ch.name,
    type: 'special',
    sub: ch.title || 'NPC 角色'
  }))
  const crowds = (props.npcs || []).map((n) => ({
    ref: npcRef(n.id),
    name: n.name,
    type: 'common',
    sub: n.occupation || n.affiliation || '普通居民'
  }))
  return [
    { label: 'NPC 角色', options: specials },
    { label: '普通居民', options: crowds }
  ]
})

/** 按统一身份引用解析成员显示名（npc:{id} 在单主表下同一 id 空间：先查 NPC 角色，再查普通居民列表兜底） */
function memberNameOf(ref) {
  const id = npcIdOf(ref)
  if (id == null) return null
  const ch = props.characters.find((x) => x.id === id)
  if (ch) return ch.name
  const n = props.npcs.find((x) => x.id === id)
  return n ? n.name : null
}

/** 世界时间精简显示：'世界历 0025年03月12日 14时30分' → '03月12日 14时30分'（标题用） */
function shortGameTime(t) {
  if (!t) return ''
  const m = String(t).match(/(\d{2})月(\d{2})日\s*(\d{2})时(\d{2})分/)
  return m ? `${m[1]}月${m[2]}日 ${m[3]}时${m[4]}分` : String(t)
}

/** 规则模板生成专属标题：成员（群聊=多成员名）· 所在地（或远程通讯） · 世界时间（B5 支持普通居民） */
function buildRuleTitle() {
  let name
  if (createDialog.mode === 'group') {
    name = (createDialog.memberRefs || [])
      .map((r) => memberNameOf(r))
      .filter(Boolean)
      .join('、')
  } else {
    name = createDialog.memberRef ? memberNameOf(createDialog.memberRef) : null
  }
  const loc = createDialog.location?.trim() || '远程通讯'
  const time = shortGameTime(createDialog.gameTimeText)
  return [name, loc, time].filter(Boolean).join(' · ')
}

/** 应用规则标题（仅当用户未手动修改标题时，避免覆盖用户输入） */
function applyRuleTitle() {
  if (createDialog.titleTouched) return
  createDialog.title = buildRuleTitle()
}

/** 刷新世界时间（创建弹窗）：调用世界时钟，联动规则标题 */
async function refreshSceneTime() {
  timeLoading.value = true
  try {
    const clock = props.loadWorldClock ? await props.loadWorldClock() : null
    createDialog.gameTimeText = clock?.gameTimeText || ''
  } catch (_) {
    /* 世界时钟不可用时保持原值 */
  } finally {
    timeLoading.value = false
  }
  applyRuleTitle()
}

/** 打开新建会话对话框（初始化场景字段：所在地/世界时间/规则标题；默认单聊；B5 支持普通居民） */
function openCreateConv() {
  if (props.characters.length === 0 && props.npcs.length === 0)
    return ElMessage.warning('请先在项目设置中添加角色或普通居民')
  createDialog.mode = 'single'
  createDialog.memberRef = null
  createDialog.memberRefs = []
  createDialog.title = ''
  createDialog.titleTouched = false
  createDialog.location = ''
  createDialog.gameTimeText = ''
  createDialog.visible = true
  // 并行初始化：世界观地点候选 + 世界时间（世界时钟）
  if (props.loadLocationOptions) props.loadLocationOptions()
  refreshSceneTime()
}

/** 点击左侧角色：快捷创建单聊会话（预选角色并生成规则标题；currentConv 置空由父组件负责） */
function quickChat(ch) {
  openCreateConv()
  createDialog.mode = 'single'
  createDialog.memberRef = npcRef(ch.id)
  applyRuleTitle()
}

/** 会话类型切换（单聊/群聊）：重置另一字段并联动规则标题 */
function onModeChange() {
  if (createDialog.mode === 'single') {
    createDialog.memberRefs = []
  } else {
    createDialog.memberRef = null
  }
  applyRuleTitle()
}

/** 创建会话（单聊/群聊；携带对话场景：所在地 + 世界时间快照；B5 提交 memberRefs） */
async function doCreateConv() {
  const isGrp = createDialog.mode === 'group'
  const refs = isGrp ? createDialog.memberRefs || [] : createDialog.memberRef ? [createDialog.memberRef] : []
  if (!refs.length) return ElMessage.warning(isGrp ? '请选择参与群聊的成员' : '请选择成员')
  if (isGrp && refs.length < 2) return ElMessage.warning('群聊至少选择 2 个成员')
  creating.value = true
  try {
    const conv = await createConversation(props.projectId, {
      mode: createDialog.mode,
      title: createDialog.title || null,
      memberRefs: refs,
      location: createDialog.location?.trim() || null,
      gameTimeText: createDialog.gameTimeText?.trim() || null
    })
    ElMessage.success(isGrp ? '群聊已创建' : '会话已创建')
    createDialog.visible = false
    // 刷新列表并进入新会话（原 loadAll + switchConv）由父组件接线
    emit('created', conv)
  } catch (e) {
    ElMessage.error(e.message || '创建失败')
  } finally {
    creating.value = false
  }
}

/** AI 重写标题：调用后端 AI 生成，失败回退规则标题（群聊/普通居民不支持，按钮已禁用） */
async function doAiRewriteTitle() {
  if (createDialog.mode === 'group') return ElMessage.info('群聊暂不支持单角色 AI 标题，可直接手动修改')
  // ：npc:{id} 不再编码类型，故"是否特殊型"改为查成员选项里的 type（意图 B：行为分支只对特殊型生效）
  const opt = memberOptions.value.flatMap((g) => g.options).find((o) => o.ref === createDialog.memberRef)
  if (!opt || opt.type !== 'special') {
    return ElMessage.warning('请先选择特殊 NPC 角色（普通居民暂不支持 AI 标题，可手改）')
  }
  createDialog.aiTitleLoading = true
  try {
    // B5：AI 标题基于特殊角色档案生成；普通居民不支持（可手改标题）
    const characterId = npcIdOf(createDialog.memberRef)
    const res = await generateConversationTitle(props.projectId, {
      characterId,
      location: createDialog.location?.trim() || undefined,
      gameTimeText: createDialog.gameTimeText?.trim() || undefined
    })
    createDialog.title = res.title
    createDialog.titleTouched = true // AI 结果视为已确认，后续字段变化不再覆盖
    ElMessage.success('AI 标题已生成')
  } catch (e) {
    ElMessage.error(e.message || 'AI 标题生成失败，已保留当前标题')
  } finally {
    createDialog.aiTitleLoading = false
  }
}

defineExpose({ openCreateConv, quickChat })
</script>

<style scoped>
/* ===== 左栏：会话 + 角色（宽度统一取页内双栏令牌）===== */
.chat-side {
  width: var(--page-aside-w, 260px);
  background: var(--bg-layer-1);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-l1);
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
  box-shadow: var(--shadow-lv1);
  flex-shrink: 0;
}
.side-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
  color: var(--text-primary);
  padding: 4px 2px 8px;
}
.side-empty {
  color: var(--text-secondary);
  font-size: 0.82rem;
  padding: 12px 4px;
}
.conv-search {
  margin-bottom: 8px;
}
.conv-group + .conv-group {
  margin-top: 10px;
}
.conv-group-head {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 2px 4px 6px;
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  font-family: inherit;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.06em;
  text-align: left;
}
.conv-group-head.is-toggle {
  cursor: pointer;
}
.conv-group-head.is-toggle:hover {
  color: var(--text-primary);
}
.conv-group-head:focus-visible {
  outline: none;
  box-shadow: var(--focus-ring-inset);
}
.conv-group-count {
  color: var(--text-faint, var(--text-tertiary));
  font-weight: 400;
}
.conv-live-count {
  color: var(--el-color-success);
  font-weight: 600;
  letter-spacing: 0;
}
.conv-caret {
  margin-left: auto;
}
.conv-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.conv-item {
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
}
.conv-text {
  flex: 1;
  min-width: 0;
}
.conv-del {
  flex-shrink: 0;
  opacity: 0;
  transition: opacity 0.15s;
}
.conv-item:hover .conv-del {
  opacity: 1;
}
.conv-item:hover {
  background: var(--bg-hover);
}
.conv-item.active {
  background: var(--accent-soft);
}
.conv-title {
  font-size: 0.85rem;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.conv-mode-tag {
  margin-left: 4px;
  transform: translateY(-1px);
}
.conv-sub {
  font-size: 0.75rem;
  color: var(--text-secondary);
}
.char-avatar {
  flex-shrink: 0;
}

/* 创建场景弹窗辅助样式 */
.scene-tip {
  font-size: 0.72rem;
  color: var(--text-tertiary);
  line-height: 1.5;
  margin-top: 4px;
  width: 100%;
}
.time-row {
  width: 100%;
}

/* ===== 窄屏自适应：收缩左右固定列，避免把中栏对话流压成细竖条 =====
   V2.0 批次二：断点收敛到全站三档（1024 / 1440）。原先 1320 / 1160 两个野值
   分别并入 1440 / 1024 —— 在采集覆盖的 1280 与 1024 两档行为完全一致。 */
@media (max-width: 1440px) {
  .chat-side {
    width: calc(var(--page-aside-w, 260px) - 40px);
  }
}
@media (max-width: 1024px) {
  .chat-side {
    width: calc(var(--page-aside-w, 260px) - 60px);
  }
}
</style>
