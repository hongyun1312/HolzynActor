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
  <!-- 布局编辑面板（左对齐；只在编辑态出现）。R6-A4 从 WorldMapPixi 拆出，显隐条件仍由父组件判 -->
  <div class="wm-edit">
    <div class="wm-edit-head">
      <span class="wm-edit-title">布局编辑</span>
      <span class="wm-edit-count">{{ drafts.length }} 处改动</span>
    </div>
    <div v-if="selected" class="wm-edit-sel">
      <span class="wm-edit-name" :title="selected.code">{{ selected.name }}</span>
      <button type="button" class="wm-tool" title="逆时针 15°" @click="emit('rotate', -15)">⟲</button>
      <button type="button" class="wm-tool" title="顺时针 15°" @click="emit('rotate', 15)">⟳</button>
      <button type="button" class="wm-tool" title="放回原位" @click="emit('reset')">↺</button>
    </div>
    <div v-else class="wm-edit-hint">点一栋房子选中它，拖动即可改位置</div>
    <div class="wm-edit-actions">
      <el-button
        size="small" type="primary" :loading="busy"
        :disabled="!drafts.length || busy" @click="emit('save')"
      >保存{{ drafts.length ? ' ' + drafts.length + ' 项' : '' }}</el-button>
      <el-button size="small" :disabled="busy" @click="emit('discard')">取消</el-button>
    </div>
    <div v-if="message" class="wm-edit-msg">{{ message }}</div>
    <ul v-if="errors.length" class="wm-edit-errs">
      <li v-for="(e, i) in errors" :key="i">{{ e.code }}：{{ e.reason }}</li>
    </ul>
    <div class="wm-edit-tip">位置吸附 0.5 米、朝向吸附 15°；保存时服务端会复校验并整批生效。</div>
  </div>
</template>

<script setup>
/**
 * 布局编辑面板（草稿计数 / 选中建筑的旋转复位 / 保存与取消）。
 *
 * <p>组件本身不碰舞台：草稿来自 props（父组件从渲染器的编辑快照同步），
 * 旋转/复位/保存/取消一律发事件，由父组件转成渲染器调用与服务端请求。</p>
 */
import { ElButton } from 'element-plus'

defineProps({
  /** 当前草稿改动列表 */
  drafts: { type: Array, default: () => [] },
  /** 当前选中的建筑草稿（未选中为 null） */
  selected: { type: Object, default: null },
  /** 保存中 */
  busy: { type: Boolean, default: false },
  /** 保存结果文案 */
  message: { type: String, default: '' },
  /** 保存被拒绝的逐条原因 */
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
  border-radius: 9px;
  background: rgba(9, 16, 28, 0.78);
  border: 1px solid rgba(255, 212, 92, 0.35);
  backdrop-filter: blur(8px);
  display: flex;
  flex-direction: column;
  gap: 7px;
  z-index: var(--z-content);
}
.wm-edit-head { display: flex; align-items: baseline; justify-content: space-between; }
.wm-edit-title { font-size: 12px; color: #ffe9a8; letter-spacing: 0.5px; }
.wm-edit-count { font-size: 12.5px; color: #9fb2d0; }
.wm-edit-sel { display: flex; align-items: center; gap: 5px; }
.wm-edit-name {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: #e6eeff;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wm-edit-hint { font-size: 12.5px; color: #9fb2d0; line-height: 1.5; }
.wm-edit-actions { display: flex; gap: 6px; }
.wm-edit-msg { font-size: 12.5px; color: #ffd97a; line-height: 1.5; }
.wm-edit-errs {
  margin: 0;
  padding-left: 16px;
  font-size: 12.5px;
  color: #ff9c9c;
  line-height: 1.6;
  max-height: 120px;
  overflow: auto;
}
.wm-edit-tip { font-size: 12px; color: #7f92ae; line-height: 1.5; }

/* 旋转/复位按钮复用工具条样式（.wm-tool 在拆分前是父组件全局共享的类，
   这里补齐等价作用域，否则 scoped 之后按钮会掉样式） */
.wm-tool {
  width: 28px;
  height: 28px;
  border-radius: 7px;
  border: 1px solid rgba(140, 175, 255, 0.3);
  background: rgba(9, 16, 28, 0.66);
  color: #d8e6ff;
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
  backdrop-filter: blur(8px);
  transition: background 0.15s, color 0.15s, border-color 0.15s;
}
.wm-tool:hover { background: rgba(30, 48, 76, 0.9); color: #fff; }
.wm-tool:disabled { opacity: 0.45; cursor: not-allowed; }
</style>
