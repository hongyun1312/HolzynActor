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
  <header class="dlg-chat-header">
    <button v-if="veryNarrow" type="button" class="dlg-head-toggle" title="会话列表" @click="$emit('toggle-list')">
      <el-icon :size="15"><HIcon name="ic_public_view_list" /></el-icon>
    </button>
    <el-avatar class="dlg-chat-avatar" :size="32">{{ (session.characterName || '群').charAt(0) }}</el-avatar>
    <div class="dlg-chat-head-main">
      <div class="dlg-chat-title">{{ session.title || '未命名对话' }}</div>
      <div class="dlg-chat-sub">
        <span v-if="session.type === 'group'">群聊 · {{ session.locationName || '未选地点' }}</span>
        <span v-else-if="session.characterName">与 {{ session.characterName }}</span>
        <span class="dlg-sub-dim">共 {{ messageCount }} 条</span>
        <span
          v-if="session.frozenTimeText"
          class="dlg-frozen"
          :title="'冻结游戏秒：' + (session.frozenGameSecond ?? '—')"
        >
          <el-icon :size="11"><HIcon name="AlarmClock" /></el-icon>
          世界已静止于 {{ session.frozenTimeText }}
        </span>
      </div>
    </div>
    <div class="dlg-chat-ops">
      <el-button
        v-if="messageCount === 0"
        size="small"
        text
        type="primary"
        :loading="greetingLoading"
        @click="$emit('request-greeting')"
      >
        <el-icon><HIcon name="ChatDotRound" /></el-icon>&nbsp;{{ session.type === 'group' ? '群聊开场' : '开场白' }}
      </el-button>
      <el-button
        size="small"
        text
        type="primary"
        title="沉淀：把本次对话写成关系与角色记忆（先出确认卡片）"
        :disabled="messageCount < 2 || streaming"
        :loading="consolidating"
        @click="$emit('open-consolidate')"
      >
        <el-icon><HIcon name="Highlight" /></el-icon>&nbsp;沉淀
      </el-button>
      <el-button size="small" text @click="$emit('rename')">
        <el-icon><HIcon name="Edit" /></el-icon>&nbsp;重命名
      </el-button>
      <!-- data-tour：窄屏下右侧「对谈详情」收成这个按钮，新手引导指向它（宽屏时该按钮不渲染，引导改指面板本身） -->
      <button
        v-if="narrow"
        type="button"
        class="dlg-head-toggle is-panel"
        data-tour="dlg-context"
        title="对谈详情（角色档案 / 关系 / 世界书）"
        @click="$emit('toggle-context')"
      >
        <el-icon :size="15"><HIcon name="ic_public_file" /></el-icon>
        <span>详情</span>
      </button>
    </div>
  </header>
</template>

<script setup>
/**
 * 对谈会话头部（R6-A4 从 DialogueView 原样抽出）。
 * <p>职责：当前会话的标题/副信息（类型、地点、条数、冻结时刻）与操作
 * （开场白、沉淀、重命名、窄屏「详情」开关、极窄屏「会话列表」开关）。</p>
 * <p>纯展示组件：数据由父组件传入，动作只 emit 事件，不直接调接口也不持有业务状态。</p>
 */
defineProps({
  /** 当前会话（标题/类型/角色名/地点/冻结时刻） */
  session: { type: Object, required: true },
  /** 当前消息条数（「共 N 条」/ 空会话才给开场白按钮 / 沉淀需 ≥2 条） */
  messageCount: { type: Number, default: 0 },
  /** 内容区窄（1024~1279px）：显示右侧「详情」开关 */
  narrow: { type: Boolean, default: false },
  /** 极窄（外壳 overlay，<960px）：显示「会话列表」开关 */
  veryNarrow: { type: Boolean, default: false },
  /** 开场白生成中 */
  greetingLoading: { type: Boolean, default: false },
  /** 沉淀预览请求中 */
  consolidating: { type: Boolean, default: false },
  /** 正在流式生成（沉淀按钮禁用依据） */
  streaming: { type: Boolean, default: false }
})
defineEmits(['toggle-list', 'request-greeting', 'open-consolidate', 'rename', 'toggle-context'])
</script>

<style scoped>
/* ===== 会话头部 ===== */
.dlg-chat-header {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--border-l1);
}
.dlg-chat-avatar {
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: 0.82rem;
  font-weight: 600;
  flex-shrink: 0;
}
.dlg-chat-head-main {
  flex: 1;
  min-width: 0;
}
.dlg-chat-title {
  font-weight: 700;
  color: var(--text-primary);
  font-size: 0.94rem;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.dlg-chat-sub {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 2px;
  font-size: 0.73rem;
  color: var(--text-secondary);
  flex-wrap: wrap;
}
.dlg-sub-dim {
  color: var(--text-tertiary);
}
.dlg-frozen {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--state-warn);
}
.dlg-chat-ops {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}

/* 窄屏覆盖式抽屉的开关（会话列表 / 详情） */
.dlg-head-toggle {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: 1px solid var(--border-l1);
  background: var(--bg-layer-1);
  color: var(--text-secondary);
  cursor: pointer;
  height: 28px;
  padding: 0 8px;
  border-radius: 8px;
  font-size: 0.76rem;
  flex-shrink: 0;
}
.dlg-head-toggle:hover {
  color: var(--accent-text);
  border-color: var(--accent-border);
  background: var(--accent-softer);
}

/* 极窄屏：头部信息与操作挤在一行会互相顶，允许换行
   V2.0：断点值归并到档位 1024（原 1023 是野值，与外壳 BREAKPOINT_SMALL=1024 不一致） */
@media (max-width: 1024px) {
  .dlg-chat-header {
    flex-wrap: wrap;
  }
  .dlg-chat-head-main {
    order: 1;
  }
  .dlg-chat-ops {
    order: 2;
    width: 100%;
    justify-content: flex-end;
  }
}
</style>
