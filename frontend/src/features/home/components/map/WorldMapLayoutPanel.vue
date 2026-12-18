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
  <!-- Layout editing panel; the parent controls visibility. -->
  <div class="wm-edit">
    <div class="wm-edit-head">
      <span class="wm-edit-title">{{ t('home.map.layout.title') }}</span>
      <span class="wm-edit-count">{{
        t('home.map.layout.changes', { count: drafts.length })
      }}</span>
    </div>
    <div v-if="selected" class="wm-edit-sel">
      <span class="wm-edit-name" :title="selected.code">{{ selected.name }}</span>
      <button
        type="button"
        class="wm-tool"
        :title="t('home.map.layout.rotateCcw')"
        @click="emit('rotate', -15)"
      >
        ⟲
      </button>
      <button
        type="button"
        class="wm-tool"
        :title="t('home.map.layout.rotateCw')"
        @click="emit('rotate', 15)"
      >
        ⟳
      </button>
      <button
        type="button"
        class="wm-tool"
        :title="t('home.map.layout.reset')"
        @click="emit('reset')"
      >
        ↺
      </button>
    </div>
    <div v-else class="wm-edit-hint">{{ t('home.map.layout.hint') }}</div>
    <div class="wm-edit-actions">
      <el-button
        size="small" type="primary" :loading="busy"
        :disabled="!drafts.length || busy" @click="emit('save')"
      >{{
        drafts.length
          ? t('home.map.layout.saveWithCount', { count: drafts.length })
          : t('home.map.layout.save')
      }}</el-button>
      <el-button size="small" :disabled="busy" @click="emit('discard')">{{
        t('home.map.layout.cancel')
      }}</el-button>
    </div>
    <div v-if="message" class="wm-edit-msg">{{ message }}</div>
    <ul v-if="errors.length" class="wm-edit-errs">
      <li v-for="(e, i) in errors" :key="i">{{
        t('home.map.layout.errorLine', { code: e.code, reason: e.reason })
      }}</li>
    </ul>
    <div class="wm-edit-tip">{{ t('home.map.layout.tip') }}</div>
  </div>
</template>

<script setup>
/** Layout editing panel; all mutations are emitted to the parent. */
import { ElButton } from 'element-plus'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

defineProps({
  /** Draft changes */
  drafts: { type: Array, default: () => [] },
  /** Selected draft, or null */
  selected: { type: Object, default: null },
  /** Save in flight */
  busy: { type: Boolean, default: false },
  /** Save result message */
  message: { type: String, default: '' },
  /** Per-item rejection reasons */
  errors: { type: Array, default: () => [] }
})

const emit = defineEmits(['rotate', 'reset', 'save', 'discard'])
</script>

<style scoped>
/* 布局编辑面板：层级走 --z-content 令牌（不自定义 z-index，见 AGENTS 8.3） */
.wm-edit {
  position: absolute;
  left: 10px;
  top: 10px;
  width: 232px;
  padding: 9px 10px;
  border-radius: var(--radius-sm);
  background: rgba(9, 16, 28, 0.78);
  border: 1px solid rgba(255, 212, 92, 0.35);
  backdrop-filter: blur(8px);
  display: flex;
  flex-direction: column;
  gap: 7px;
  z-index: var(--z-content);
}
.wm-edit-head { display: flex; align-items: baseline; justify-content: space-between; }
.wm-edit-title { font-size: var(--fs-meta); color: #ffe9a8; letter-spacing: 0.5px; }
.wm-edit-count { font-size: var(--fs-body-sm); color: #9fb2d0; }
.wm-edit-sel { display: flex; align-items: center; gap: 5px; }
.wm-edit-name {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-meta);
  color: #e6eeff;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wm-edit-hint { font-size: var(--fs-body-sm); color: #9fb2d0; line-height: 1.5; }
.wm-edit-actions { display: flex; gap: 6px; }
.wm-edit-msg { font-size: var(--fs-body-sm); color: #ffd97a; line-height: 1.5; }
.wm-edit-errs {
  margin: 0;
  padding-left: 16px;
  font-size: var(--fs-body-sm);
  color: #ff9c9c;
  line-height: 1.6;
  max-height: 120px;
  overflow: auto;
}
.wm-edit-tip { font-size: var(--fs-meta); color: #7f92ae; line-height: 1.5; }

/* 旋转/复位按钮复用工具条样式（.wm-tool 在拆分前是父组件全局共享的类，
   这里补齐等价作用域，否则 scoped 之后按钮会掉样式） */
.wm-tool {
  width: 28px;
  height: 28px;
  border-radius: var(--radius-sm);
  border: 1px solid rgba(140, 175, 255, 0.3);
  background: rgba(9, 16, 28, 0.66);
  color: #d8e6ff;
  font-size: var(--fs-body-sm);
  line-height: 1;
  cursor: pointer;
  backdrop-filter: blur(8px);
  transition: background var(--duration-hover) var(--ease-standard), color var(--duration-hover) var(--ease-standard), border-color var(--duration-hover) var(--ease-standard);
}
.wm-tool:hover { background: rgba(30, 48, 76, 0.9); color: #fff; }
.wm-tool:disabled { opacity: 0.45; cursor: not-allowed; }
</style>
