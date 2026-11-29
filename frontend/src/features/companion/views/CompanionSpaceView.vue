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
    陪伴空间：不依赖任何世界的角色列表。
    列表第一屏回答三件事——她是谁、最近说了什么、现在醒着没有；
    点进去就是对话，不再经过中间页（这里没有"选中项目"这一步）。
  -->
  <div class="cspace">
    <header class="cspace-head">
      <div class="cspace-title">
        <h1>陪伴空间</h1>
        <p>不依赖任何世界 · 她按真实时间生活</p>
      </div>
      <div class="cspace-actions">
        <el-button text @click="goGallery">返回世界画廊</el-button>
        <el-button plain :disabled="importing" :loading="importing" @click="pickArchive">导入档案</el-button>
        <el-button type="primary" @click="createVisible = true">新建陪伴角色</el-button>
        <input
          ref="fileInputRef"
          type="file"
          accept=".holzyn,.zip"
          class="cspace-file-input"
          @change="onArchivePicked"
        />
      </div>
    </header>

    <div v-if="loading" class="cspace-hint">正在找她…</div>

    <div v-else-if="!items.length" class="cspace-empty">
      <p class="cspace-empty-title">还没有人住在这里</p>
      <p class="cspace-empty-desc">建一个角色，她会按自己的作息和心情生活，不需要打开任何世界。</p>
      <el-button type="primary" @click="createVisible = true">创建第一个陪伴角色</el-button>
    </div>

    <div v-else class="cspace-grid">
      <div
        v-for="item in items"
        :key="item.companionId"
        class="ccard"
        role="button"
        tabindex="0"
        @click="open(item)"
        @keydown.enter="open(item)"
      >
        <span class="ccard-avatar">{{ initialOf(item.name) }}</span>
        <span class="ccard-main">
          <span class="ccard-line">
            <span class="ccard-name">{{ item.name }}</span>
            <el-tag v-if="duplicatedNames.has(item.name)" size="small" type="warning" effect="plain">同名</el-tag>
            <em v-if="item.unreadCount" class="ccard-unread">{{ item.unreadCount }}</em>
          </span>
          <span class="ccard-preview">{{ item.lastMessagePreview || '还没聊过，去说句话吧' }}</span>
          <span class="ccard-meta">
            <span class="ccard-dot" :class="`is-${item.phaseToken || 'awake'}`"></span>
            {{ phaseText(item.phaseToken) }} · {{ timeText(item.lastMessageAtEpochMilli) }}
          </span>
        </span>
        <span class="ccard-tools">
          <el-button text size="small" :loading="exportingId === item.companionId" @click.stop="onExport(item)"
            >导出档案</el-button
          >
          <el-button text size="small" type="danger" @click.stop="onRemove(item)">删除</el-button>
        </span>
      </div>
    </div>

    <CompanionFormDialog v-model="createVisible" @saved="onCreated" />
    <CompanionArchiveImportDialog v-model="importVisible" :file="archiveFile" @imported="onImported" />
  </div>
</template>

<script setup>
/**
 * 陪伴空间（`/companion`）。
 *
 * <p>为什么它是顶层路由而不是项目子页：陪伴角色可以不属于任何世界。放进 `/world/:id/**`，
 * 就等于宣称"必须先打开一个世界才能陪她说话"——那恰好是这个功能要打破的前提。</p>
 */
import { onMounted, ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import CompanionFormDialog from '../components/CompanionFormDialog.vue'
import CompanionArchiveImportDialog from '../components/CompanionArchiveImportDialog.vue'
import { deleteCompanion, downloadCompanionArchive, listCompanions } from '@/shared/api/companion'
import { importArchive } from '@/shared/api'

const router = useRouter()
const items = ref([])
const loading = ref(true)
const createVisible = ref(false)

/**
 * 重名的名字集合（历史上允许同名，库里可能已经有两张一样的卡）。
 *
 * <p>为什么不直接删掉多余的那个：那是用户的角色，可能已经有聊天记录与记忆。
 * 这里只做两件事——卡片上标出「同名」让人一眼看出是两个人，并给出删除入口。</p>
 */
const duplicatedNames = computed(() => {
  const seen = new Map()
  for (const item of items.value) {
    const name = (item.name || '').trim()
    if (!name) continue
    seen.set(name, (seen.get(name) || 0) + 1)
  }
  return new Set([...seen.entries()].filter(([, count]) => count > 1).map(([name]) => name))
})

/** 正在导出的角色 ID（只让这一张卡片转圈，避免整页禁用） */
const exportingId = ref(0)
/** 正在导入的档案包（选完文件后交给确认弹窗） */
const archiveFile = ref(null)
const importVisible = ref(false)
const importing = ref(false)
const fileInputRef = ref(null)

/** 相位 → 中文（列表上只是一个状态点，不必展开）。 */
const PHASE_TEXT = {
  asleep: '睡着',
  waking: '刚醒',
  awake: '醒着',
  sleepy: '快睡了'
}

onMounted(load)

async function load() {
  loading.value = true
  try {
    items.value = await listCompanions()
  } catch (e) {
    ElMessage.error('读取陪伴角色失败：' + (e?.message || '请稍后重试'))
  } finally {
    loading.value = false
  }
}

function phaseText(phase) {
  return PHASE_TEXT[phase] || '醒着'
}

function initialOf(name) {
  return (name || '她').trim().slice(0, 1)
}

/**
 * 最近一次说话的时刻（当天只显示时间，更早显示日期）。
 *
 * @param {number} epochMilli Unix 毫秒（0=从未说话）
 * @returns {string} 展示文本
 */
function timeText(epochMilli) {
  if (!epochMilli) return '还没有消息'
  const date = new Date(epochMilli)
  const now = new Date()
  const sameDay = date.toDateString() === now.toDateString()
  const hh = String(date.getHours()).padStart(2, '0')
  const mm = String(date.getMinutes()).padStart(2, '0')
  if (sameDay) return `${hh}:${mm}`
  return `${date.getMonth() + 1}月${date.getDate()}日 ${hh}:${mm}`
}

function open(item) {
  router.push(`/companion/${item.companionId}`)
}

function onCreated(companion) {
  createVisible.value = false
  if (companion?.companionId) router.push(`/companion/${companion.companionId}`)
  else load()
}

function goGallery() {
  router.push('/')
}

/** 唤起文件选择框（导入档案） */
function pickArchive() {
  fileInputRef.value?.click()
}

/**
 * 选完档案包 → 走通用导入端点（按包内清单识别世界 / 陪伴档案）。
 *
 * <p>为什么这里也用 {@code /api/archives/import} 而不是陪伴专用端点：用户拿到的就是同一个
 * `.holzyn`，页面不该要求他先知道"这是哪一种包"。识别到世界时提示去画廊；识别到角色且本机已有她
 * 时，才打开确认弹窗让用户选「覆盖 / 另存为新角色」。</p>
 *
 * @param {Event} ev change 事件
 */
async function onArchivePicked(ev) {
  const file = ev?.target?.files?.[0]
  if (ev?.target) ev.target.value = '' // 允许再次选同一个文件
  if (!file) return
  importing.value = true
  const tip = ElMessage({ message: `正在读取「${file.name}」…`, duration: 0, type: 'info' })
  try {
    const outcome = await importArchive(file)
    tip.close()
    if (outcome?.kind === 'world') {
      ElMessage.success(`已导入世界「${outcome.world?.name || '未命名'}」，可在世界画廊打开`)
      return
    }
    const report = (outcome?.reports || [])[0]
    if (report?.status === 'CONFLICT') {
      archiveFile.value = file
      importVisible.value = true
      return
    }
    if (report?.status === 'IMPORTED') {
      ElMessage.success(`已导入「${report.label || '她'}」`)
      await load()
      return
    }
    ElMessage.warning(report?.detail || `包里没有能导入的内容（${outcome?.kind || '未知'}）`)
  } catch (e) {
    tip.close()
    ElMessage.error('导入失败：' + (e?.message || '未知错误'))
  } finally {
    importing.value = false
  }
}

/**
 * 导入完成：刷新列表，并把刚导入的她提到可见位置。
 *
 * @param {{name?:string, companionId?:number}} result 导入结果
 */
async function onImported(result) {
  importVisible.value = false
  archiveFile.value = null
  ElMessage.success(`已导入「${result?.name || '她'}」`)
  await load()
}

/**
 * 导出角色档案（浏览器直接下载 .holzyn）。
 *
 * @param {{companionId:number, name:string}} item 列表项
 */
async function onExport(item) {
  if (exportingId.value) return
  exportingId.value = item.companionId
  try {
    const fileName = await downloadCompanionArchive(item.companionId)
    ElMessage.success(`已导出 ${fileName}`)
  } catch (e) {
    ElMessage.error('导出失败：' + (e?.message || '未知错误'))
  } finally {
    exportingId.value = 0
  }
}

/**
 * 删除一个陪伴角色（重名卡片清理入口）。
 *
 * <p>二次确认里点名「删除后聊天记录和记忆都会消失」，因为这一步不可撤销；
 * 想留档的人先「导出档案」再删。</p>
 *
 * @param {{companionId:number, name:string}} item 列表项
 */
async function onRemove(item) {
  try {
    await ElMessageBox.confirm(`删除「${item.name}」后，和她的聊天记录、记忆都会一并清掉，无法恢复。`, '确定要删除吗', {
      confirmButtonText: '删除',
      cancelButtonText: '再想想',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await deleteCompanion(item.companionId)
    items.value = items.value.filter((it) => it.companionId !== item.companionId)
    ElMessage.success(`已删除「${item.name}」`)
  } catch (e) {
    ElMessage.error('删除失败：' + (e?.message || '未知错误'))
  }
}
</script>

<style scoped>
.cspace {
  min-height: 100vh;
  padding: 32px clamp(20px, 5vw, 64px) 48px;
  background: var(--bg-base);
  color: var(--text-primary);
  box-sizing: border-box;
}
.cspace-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 24px;
}
.cspace-title h1 {
  margin: 0 0 6px;
  font-size: 22px;
  font-weight: 600;
}
.cspace-title p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 13px;
}
.cspace-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
/* 导入档案用的隐藏文件选择框（靠 .click() 唤起；隐藏 input 本身不妨碍程序化点击） */
.cspace-file-input {
  display: none;
}
.cspace-hint {
  padding: 40px 0;
  color: var(--text-secondary);
  font-size: 13px;
}
.cspace-empty {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: 40px 32px;
  border: 1px dashed var(--border-l2);
  border-radius: var(--radius-lg);
  background: var(--bg-layer-1);
}
.cspace-empty-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}
.cspace-empty-desc {
  margin: 0 0 8px;
  color: var(--text-secondary);
  font-size: 13px;
  max-width: 460px;
}
.cspace-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 12px;
}
.ccard {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  padding: 14px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-1);
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    transform 0.15s ease;
}
.ccard:hover {
  border-color: var(--brand-primary);
  transform: translateY(-1px);
}
.ccard-avatar {
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--brand-gradient-soft);
  color: var(--brand-primary);
  font-size: 17px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.ccard-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  flex: 1;
}
/* 卡片右侧操作区：「导出档案」不该触发整张卡片的打开 */
.ccard-tools {
  flex: none;
  display: flex;
  align-items: flex-start;
}
.ccard-line {
  display: flex;
  align-items: center;
  gap: 6px;
}
.ccard-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}
.ccard-unread {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  background: var(--brand-primary);
  color: var(--text-inverse);
  font-size: 11px;
  font-style: normal;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.ccard-preview {
  font-size: 13px;
  color: var(--text-secondary);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.ccard-meta {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-tertiary);
}
.ccard-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--text-tertiary);
}
.ccard-dot.is-awake {
  background: #3fbf7f;
}
.ccard-dot.is-waking {
  background: #e6a23c;
}
.ccard-dot.is-sleepy {
  background: #b48ee0;
}
.ccard-dot.is-asleep {
  background: #9aa0a8;
}
</style>
