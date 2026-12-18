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
  <div class="wf-console">
    <!-- Console header: title plus copy and clear -->
    <div class="wf-console-head">
      <span class="wf-console-title">{{ t('gallery.console.title') }}</span>
      <span class="wf-console-sub" v-if="running">{{ t('gallery.console.live') }}</span>
      <div class="wf-console-ops">
        <el-button size="small" text @click="copyLogs">{{ t('gallery.console.copy') }}</el-button>
        <el-button size="small" text type="danger" @click="clear">{{ t('gallery.console.clear') }}</el-button>
      </div>
    </div>
    <!-- Log body: dark surface, auto scrolls to the newest line -->
    <div class="wf-console-body" ref="bodyRef">
      <div v-if="lines.length === 0" class="wf-console-empty">{{ t('gallery.console.empty') }}</div>
      <div v-for="(line, i) in lines" :key="i" class="wf-console-line">
        <span class="wf-line-time">{{ line.time || '' }}</span>
        <span class="wf-line-msg" :class="'wf-' + (line.level || 'info')">{{ line.message }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Workflow console log, shared by file parsing and world setup.
 *
 * It renders backend workflow logs as a dark terminal: SSE log events are appended line by line and
 * the view scrolls to the bottom. A line is {level, message, time}.
 */
import { ref, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'

const { t } = useI18n()
const lines = ref([])
const bodyRef = ref(null)
const running = ref(false)

/** Append one line and scroll to the bottom */
function push(line) {
  lines.value.push(line)
  autoScroll()
}

/** Append a batch and scroll to the bottom */
function pushAll(items) {
  if (items && items.length) {
    lines.value.push(...items)
    autoScroll()
  }
}

/** Toggle the running state, which drives the header hint */
function setRunning(v) {
  running.value = !!v
}

/** Drop every line */
function clear() {
  lines.value = []
}

/** Copy the whole log to the clipboard */
function copyLogs() {
  const text = lines.value.map((l) => `${l.time || ''} ${l.message}`).join('\n')
  if (!text) return ElMessage.info(t('gallery.console.nothing'))
  if (navigator.clipboard?.writeText) {
    navigator.clipboard
      .writeText(text)
      .then(() => ElMessage.success(t('gallery.console.copied')))
      .catch(() => ElMessage.error(t('gallery.console.copyFailed')))
  } else {
    ElMessage.info(t('gallery.console.noClipboard'))
  }
}

/** Scroll to the bottom on the next frame so the DOM already has the new line */
function autoScroll() {
  nextTick(() => {
    const el = bodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

defineExpose({ push, pushAll, setRunning, clear, lines })
</script>

<style scoped>
.wf-console {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--bg-layer-2);
  border: 1px solid var(--border-l2);
  border-radius: var(--radius-md);
  overflow: hidden;
}
.wf-console-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  background: var(--bg-layer-3);
  border-bottom: 1px solid var(--border-l2);
  flex-shrink: 0;
}
.wf-console-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-primary);
}
.wf-console-sub {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}
.wf-console-ops {
  margin-left: auto;
  display: flex;
}
.wf-console-ops :deep(.el-button) {
  color: var(--text-secondary);
}
.wf-console-ops :deep(.el-button:hover) {
  color: var(--text-primary);
}
.wf-console-body {
  flex: 1;
  overflow-y: auto;
  padding: 10px 14px;
  font-family: 'JetBrains Mono', 'HarmonyOS Sans SC', Consolas, monospace;
  font-size: var(--fs-meta);
  line-height: 1.7;
  color: var(--text-regular);
}
.wf-console-empty {
  color: var(--text-tertiary);
  text-align: center;
  padding: 30px 0;
  font-family: inherit;
}
.wf-console-line {
  display: flex;
  gap: 10px;
  white-space: pre-wrap;
  word-break: break-all;
}
.wf-line-time {
  color: var(--text-tertiary);
  flex-shrink: 0;
}
.wf-info {
  color: var(--text-regular);
}
.wf-warn {
  color: var(--state-warn);
}
.wf-error {
  color: var(--state-error);
}
.wf-success {
  color: var(--state-success);
}
.wf-console-body::-webkit-scrollbar {
  width: 6px;
}
.wf-console-body::-webkit-scrollbar-thumb {
  background: var(--border-l2);
  border-radius: var(--radius-xs);
}
</style>
