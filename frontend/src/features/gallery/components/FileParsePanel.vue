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
  <div class="file-parse-panel" :class="{ 'is-embedded': props.embedded }">
    <!-- The wizard owns the page header when embedded, so only the action bar shows here -->
    <PageHeader
      v-if="!props.embedded"
      size="sm"
      :title="t('gallery.fileParse.title')"
      :desc="t('gallery.fileParse.desc')"
    >
      <template #actions>
        <el-button type="primary" plain @click="fileInputRef?.click()">
          <el-icon><HIcon name="UploadFilled" /></el-icon>&nbsp;{{ t('gallery.fileParse.choose') }}
        </el-button>
        <el-button type="success" :loading="parsing" :disabled="files.length === 0" @click="doParse">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('gallery.fileParse.parse') }}
        </el-button>
      </template>
    </PageHeader>
    <div v-else class="fp-action-bar tech-card">
      <div class="fp-action-tip">{{ t('gallery.fileParse.embeddedTip') }}</div>
      <div class="fp-action-ops">
        <el-button type="primary" plain :disabled="parsing" @click="fileInputRef?.click()">
          <el-icon><HIcon name="UploadFilled" /></el-icon>&nbsp;{{ t('gallery.fileParse.choose') }}
        </el-button>
        <el-button type="success" :loading="parsing" :disabled="files.length === 0" @click="doParse">
          <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('gallery.fileParse.startParse') }}
        </el-button>
      </div>
    </div>

    <!-- Expansion switch: short sections may be expanded by the AI, off by default -->
    <div class="expand-bar tech-card">
      <el-switch v-model="autoExpand" size="small" />
      <span class="expand-label">{{ t('gallery.fileParse.expandLabel') }}</span>
      <span class="expand-tip">{{ t(`gallery.fileParse.${autoExpand ? 'expandOn' : 'expandOff'}`) }}</span>
    </div>

    <!-- Missing AI API warning -->
    <div v-if="apiReady === false" class="api-warn">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="t('gallery.fileParse.apiTitle')"
        :description="t('gallery.fileParse.apiDesc')"
      >
        <template #default>
          <div class="api-warn-ops">
            <el-button size="small" type="primary" @click="goConfigApi">{{
              t('gallery.fileParse.configure')
            }}</el-button>
            <el-button size="small" :loading="apiChecking" @click="checkApiReady">{{
              t('gallery.fileParse.recheck')
            }}</el-button>
          </div>
        </template>
      </el-alert>
    </div>

    <!-- Hidden file picker -->
    <input
      ref="fileInputRef"
      type="file"
      multiple
      accept=".txt,.md,.markdown"
      style="display: none"
      @change="onFileSelected"
    />

    <!-- Selected files: name, format and size -->
    <div v-if="files.length" class="file-info-card tech-card">
      <div class="file-info-title">{{ t('gallery.fileParse.filesTitle', { count: files.length }) }}</div>
      <div v-for="(f, i) in files" :key="i" class="file-info-row">
        <el-icon class="file-icon"><HIcon name="Document" /></el-icon>
        <span class="file-name" :title="f.name">{{ f.name }}</span>
        <el-tag size="small" effect="plain">{{ fileExt(f.name) }}</el-tag>
        <span class="file-size">{{ fileSize(f.size) }}</span>
        <el-button class="file-remove" size="small" text type="danger" @click="removeFile(i)"
          ><el-icon><HIcon name="Delete" /></el-icon
        ></el-button>
      </div>
    </div>

    <!-- Console: streams the backend parse log and workflow progress -->
    <div class="console-wrap">
      <WorkflowConsole ref="consoleRef" />
    </div>
  </div>
</template>

<script setup>
/**
 * File parsing panel.
 *
 * Uploads txt or md files into the parse workflow, whose stream splits, expands, creates the world,
 * stores knowledge and separates the cast, while the console below shows the backend log. Once it
 * finishes the user is asked whether to run the default world setup.
 */
import { onBeforeUnmount, ref, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchModelApis, parseWorkflowStream } from '@/shared/api'
import WorkflowConsole from './WorkflowConsole.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'

const { t } = useI18n()
const router = useRouter()

const fileInputRef = ref(null)
const files = ref([]) // Selected File objects
const parsing = ref(false)
const consoleRef = ref(null)
const autoExpand = ref(false) // Whether short sections are expanded by the AI, off by default

// ===== AI API preflight =====
const apiReady = ref(null)
const apiChecking = ref(false)

/** Whether a provider has a usable text model, reading models first and the older fields second */
function isChatCapableApi(a) {
  if (!a) return false
  if (Array.isArray(a.models)) {
    return a.models.some((m) => (m.role || 'text') === 'text' && m.enabled !== 0)
  }
  const p = a.purpose
  if (!p) return a.embeddingEnabled !== 1
  return p === 'chat' || p === 'both'
}

/** Preflight whether a user level chat API exists */
async function checkApiReady() {
  apiChecking.value = true
  try {
    const apis = await fetchModelApis()
    apiReady.value = (apis || []).some(isChatCapableApi)
  } catch (_) {
    apiReady.value = false
  } finally {
    apiChecking.value = false
  }
}

/** Open the settings dialog on the API tab, injected by the parent through an event */
function goConfigApi() {
  emit('open-settings', 'apis')
}

/** File picker callback, which clears the input so the same file can be picked again */
function onFileSelected(e) {
  files.value = Array.from(e.target.files || [])
  e.target.value = ''
}

/** Drop one selected file */
function removeFile(i) {
  files.value.splice(i, 1)
}

/** File extension */
function fileExt(name) {
  const dot = (name || '').lastIndexOf('.')
  return dot >= 0 ? name.slice(dot + 1).toUpperCase() : t('gallery.fileParse.unknownExt')
}

/** Human readable file size */
function fileSize(bytes) {
  if (bytes == null) return ''
  if (bytes >= 1024 * 1024) return (bytes / 1024 / 1024).toFixed(2) + ' MB'
  if (bytes >= 1024) return (bytes / 1024).toFixed(1) + ' KB'
  return bytes + ' B'
}

/** Parse failure handling, which guides the user to configure an API when that is the cause */
function handleApiError(e, fallback) {
  const msg = e && e.message ? e.message : fallback
  // The backend answers in Chinese, so a missing API is detected from its wording
  if (/未配置|没有可用的|请先.*API/.test(msg)) {
    apiReady.value = false
    ElMessageBox.confirm(
      t('gallery.fileParse.message.apiNeededBody', { message: msg }),
      t('gallery.fileParse.message.apiNeededTitle'),
      {
        confirmButtonText: t('gallery.fileParse.configure'),
        cancelButtonText: t('gallery.worldgen.message.apiLater'),
        type: 'warning'
      }
    )
      .then(() => goConfigApi())
      .catch(() => {
        /* The user declined */
      })
  } else {
    ElMessage.error(msg)
  }
}

/** Run the parse workflow, streaming its log into the console */
let pageAlive = true
onBeforeUnmount(() => {
  pageAlive = false
})

async function doParse() {
  if (!files.value.length) return ElMessage.warning(t('gallery.fileParse.message.noFiles'))
  parsing.value = true
  consoleRef.value?.clear()
  consoleRef.value?.setRunning(true)
  consoleRef.value?.push({
    level: 'info',
    time: now(),
    message: t('gallery.fileParse.message.started', {
      count: files.value.length,
      names: files.value.map((f) => f.name).join(t('common.text.listSeparator')),
      expand: t(`gallery.fileParse.message.${autoExpand.value ? 'expandOnShort' : 'expandOffShort'}`)
    })
  })
  try {
    const result = await parseWorkflowStream(files.value, autoExpand.value, {
      // The backend creates the world in this mode, so a daily-mode import stays daily
      worldMode: props.worldMode,
      onLog: (log) =>
        consoleRef.value?.push({ level: log.level || 'info', time: log.time || now(), message: log.message }),
      onStage: () => {
        /* Stages show up in the log; the progress bar belongs to the setup page */
      }
    })
    if (!pageAlive) return
    consoleRef.value?.setRunning(false)
    if (!result) throw new Error(t('gallery.fileParse.message.notReturned'))
    consoleRef.value?.push({
      level: 'success',
      time: now(),
      message: t('gallery.fileParse.message.done', {
        project: result.projectName,
        setting: result.worldName,
        cast: result.characterCount,
        docs: result.knowledgeDocCount
      })
    })
    ElMessage.success(t('gallery.fileParse.message.success', { project: result.projectName }))
    if (props.embedded) {
      // Embedded in the wizard: hand the new world back so the wizard continues with the setting
      emit('created', { projectId: result.projectId, projectName: result.projectName, worldName: result.worldName })
    } else {
      askInit(result.projectId, result.projectName)
    }
  } catch (e) {
    if (!pageAlive) return
    consoleRef.value?.setRunning(false)
    consoleRef.value?.push({
      level: 'error',
      time: now(),
      message: t('gallery.fileParse.message.failed', {
        message: e.message || t('gallery.fileParse.message.failedShort')
      })
    })
    handleApiError(e, t('gallery.fileParse.message.failedShort'))
  } finally {
    parsing.value = false
  }
}

/** Ask whether to run the default setup, then open the setup page or the project space */
function askInit(projectId, projectName) {
  ElMessageBox.confirm(
    t('gallery.fileParse.message.initBody', { project: projectName }),
    t('gallery.fileParse.message.initTitle'),
    {
      confirmButtonText: t('gallery.fileParse.message.initOk'),
      cancelButtonText: t('gallery.fileParse.message.initLater'),
      distinguishCancelAndClose: true,
      type: 'info'
    }
  )
    .then(() => {
      router.replace(`/world/${projectId}/init`)
    })
    .catch((action) => {
      if (action === 'cancel') {
        router.replace(`/world/${projectId}/sandbox`)
      }
      // Closing the dialog keeps the user on this page
    })
}

/** Current time as HH:mm:ss */
function now() {
  return new Date().toTimeString().slice(0, 8)
}

const emit = defineEmits(['open-settings', 'created'])

/** Embedded in the wizard, where a successful parse hands the world back instead of asking */
const props = defineProps({
  embedded: { type: Boolean, default: false },
  /** World mode the imported world is created with; the standalone page keeps the normal default */
  worldMode: { type: String, default: 'normal' }
})
onMounted(checkApiReady)
watch(
  () => files.value.length,
  () => {
    if (apiReady.value === null) checkApiReady()
  }
)
</script>

<style scoped>
/* Width comes from the shared grid tokens rather than a hardcoded value */
.file-parse-panel {
  width: 100%;
  max-width: var(--content-max-w, 1440px);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: 100%;
  min-height: 0;
}
/* Embedded in the wizard, which owns the width, so no max-width of its own */
.file-parse-panel.is-embedded {
  max-width: none;
  margin: 0;
}
/* Action bar of embedded mode, where the wizard provides the page header */
.fp-action-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 12px 18px;
  flex-wrap: wrap;
}
.fp-action-tip {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.6;
  flex: 1;
  min-width: 240px;
}
.fp-action-ops {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}
/* The parse button is disabled without files, and the theme's light text on pale green was hard to
   read, so the disabled state uses dark text on a light grey surface */
.fp-action-ops :deep(.el-button.is-disabled) {
  color: #7b8794 !important;
  background: #eef1f3 !important;
  border-color: #d9dee3 !important;
}
/* Page header styling comes from the shared class */
/* Expansion switch bar */
.expand-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 18px;
}
.expand-label {
  font-size: var(--fs-body);
  color: var(--text-primary);
  font-weight: 600;
}
.expand-tip {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.api-warn {
}
.api-warn-ops {
  margin-top: 10px;
  display: flex;
  gap: 8px;
}
/* Selected files card */
.file-info-card {
  padding: 14px 18px;
}
.file-info-title {
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 10px;
  font-size: var(--fs-subtitle);
}
.file-info-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 7px 6px;
  border-bottom: 1px solid var(--border-light);
}
.file-info-row:last-child {
  border-bottom: none;
}
.file-icon {
  color: var(--text-secondary);
}
.file-name {
  font-size: var(--fs-body);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}
.file-size {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  flex-shrink: 0;
}
.file-remove {
  flex-shrink: 0;
}
/* Console area: 460px baseline, taking the remaining height when the card grows */
.console-wrap {
  height: 460px;
  flex: 1 1 auto;
  min-height: 240px;
}
</style>
