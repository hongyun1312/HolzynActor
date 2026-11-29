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
  <section class="log-panel" :class="{ 'is-collapsed': collapsed }">
    <header class="lp-head">
      <div class="lp-title">
        <span class="lp-dot" :class="{ 'is-live': running }" aria-hidden="true" />
        <span class="lp-name">运行日志</span>
        <span v-if="running" class="lp-live">实时</span>
        <span class="lp-meta"
          >{{ logs.length }} 行<template v-if="running && elapsed"> · 已用 {{ elapsed }}</template></span
        >
      </div>

      <div class="lp-ops">
        <div class="lp-filter" role="group" aria-label="日志级别">
          <button
            v-for="f in FILTERS"
            :key="f.key"
            type="button"
            class="lp-filter-btn"
            :class="{ 'is-on': levelFilter === f.key }"
            @click="levelFilter = f.key"
          >
            {{ f.label }}
          </button>
        </div>
        <button
          type="button"
          class="lp-icon-btn"
          :title="autoFollow ? '自动滚动：开' : '自动滚动：已暂停'"
          :aria-pressed="autoFollow"
          @click="toggleFollow"
        >
          <HIcon :name="autoFollow ? 'Check' : 'VideoPause'" />
        </button>
        <button type="button" class="lp-icon-btn" title="复制全部日志" @click="copyAll">
          <HIcon name="CopyDocument" />
        </button>
        <button type="button" class="lp-icon-btn" title="清空日志" @click="emit('clear')">
          <HIcon name="Delete" />
        </button>
        <button
          type="button"
          class="lp-icon-btn"
          :title="collapsed ? '展开日志' : '收起日志'"
          @click="collapsed = !collapsed"
        >
          <HIcon :name="collapsed ? 'Expand' : 'Fold'" />
        </button>
      </div>
    </header>

    <div v-show="!collapsed" ref="bodyRef" class="lp-body" @scroll="onScroll">
      <div v-if="!filtered.length" class="lp-empty">
        <HIcon name="Document" class="lp-empty-icon" />
        <p>{{ logs.length ? '当前筛选下没有日志' : '开始创建后，这里显示每一步日志' }}</p>
      </div>
      <template v-else>
        <div
          v-for="line in filtered"
          :key="line.id"
          class="lp-line"
          :class="[`is-${line.level || 'info'}`, `kind-${line.kind || 'log'}`]"
        >
          <span class="lp-time">{{ line.time }}</span>
          <span class="lp-mark" aria-hidden="true" />
          <span class="lp-msg">{{ line.message }}</span>
        </div>
      </template>
    </div>

    <button v-if="!collapsed && !autoFollow && filtered.length" type="button" class="lp-jump" @click="jumpToLatest">
      回到最新 ↓
    </button>
  </section>
</template>

<script setup>
/**
 * 初始化运行日志面板。
 *
 * <p><b>为什么不用通用控制台</b>：世界初始化要连续跑十几分钟、输出上百行（含 AI 产出明细），
 * 普通终端无法回答「刚才那行是警告还是正常」「跳过的是哪一步」「现在还在跑吗」。
 * 这里按级别着色、按阶段插入分隔线、把 `[模块]` 前缀高亮成标签，并提供级别筛选、
 * 自动滚动开关、复制与清空——用户能一边干别的、回来一眼看到重点。</p>
 *
 * <p>滚动跟随：滚到底部时自动跟随新日志；用户一旦往上翻就暂停跟随（否则读历史时会被拽回底部），
 * 同时浮出「回到最新」按钮，点一下恢复跟随。</p>
 */
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  /** 日志行：[{ id, time, level, message, kind, stepCode }] */
  logs: { type: Array, default: () => [] },
  /** 是否正在运行（决定「实时」徽标与呼吸点） */
  running: { type: Boolean, default: false },
  /** 本轮已用时间文案 */
  elapsed: { type: String, default: '' },
  /** 初始是否收起 */
  defaultCollapsed: { type: Boolean, default: false }
})

const emit = defineEmits(['clear'])

/** 级别筛选（默认「全部」，因为信息/警告混排时用户更需要上下文） */
const FILTERS = [
  { key: 'all', label: '全部' },
  { key: 'warn', label: '警告' },
  { key: 'error', label: '错误' }
]

const levelFilter = ref('all')
const autoFollow = ref(true)
const collapsed = ref(props.defaultCollapsed)
const bodyRef = ref(null)

/** 按级别过滤（warn 视图同时保留 error，否则「出现问题时」看不到真正的错误） */
const filtered = computed(() => {
  if (levelFilter.value === 'all') return props.logs
  if (levelFilter.value === 'warn') {
    return props.logs.filter((l) => l.level === 'warn' || l.level === 'error')
  }
  return props.logs.filter((l) => l.level === 'error')
})

/** 滚到底 */
function scrollToBottom() {
  nextTick(() => {
    const el = bodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

/** 新日志到达：只在跟随状态滚动 */
watch(
  () => props.logs.length,
  () => {
    if (autoFollow.value) scrollToBottom()
  }
)

/** 切换筛选后回到最新 */
watch(levelFilter, () => {
  if (autoFollow.value) scrollToBottom()
})

/** 展开后立即对齐到底部 */
watch(collapsed, (v) => {
  if (!v && autoFollow.value) scrollToBottom()
})

/** 用户滚动：离底部很近时恢复跟随，否则暂停 */
function onScroll() {
  const el = bodyRef.value
  if (!el) return
  const atBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 32
  if (autoFollow.value !== atBottom) autoFollow.value = atBottom
}

function toggleFollow() {
  autoFollow.value = !autoFollow.value
  if (autoFollow.value) scrollToBottom()
}

function jumpToLatest() {
  autoFollow.value = true
  scrollToBottom()
}

/** 复制全部日志（带时间戳，便于贴给别人排查） */
async function copyAll() {
  const text = props.logs.map((l) => `${l.time || ''} ${l.message}`).join('\n')
  if (!text) {
    ElMessage.info('暂无日志可复制')
    return
  }
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制全部日志')
  } catch (_) {
    ElMessage.error('复制失败：当前环境不支持剪贴板')
  }
}

defineExpose({ scrollToBottom })
</script>

<style scoped>
.log-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 0;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
  overflow: hidden;
}

/* 头部：标题 + 级别筛选 + 操作 */
.lp-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--border-l1);
  background: var(--bg-layer-2);
  flex-wrap: wrap;
}
.lp-title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.lp-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--text-tertiary);
  flex: 0 0 auto;
}
.lp-dot.is-live {
  background: var(--state-success);
  box-shadow: 0 0 0 0 color-mix(in srgb, var(--state-success) 60%, transparent);
  animation: lp-breathe 1.8s ease-out infinite;
}
.lp-name {
  font-size: 0.86rem;
  font-weight: 700;
  color: var(--text-primary);
}
.lp-live {
  font-size: 0.7rem;
  font-weight: 600;
  color: var(--state-success);
  background: var(--state-success-bg);
  border-radius: 999px;
  padding: 1px 7px;
}
.lp-meta {
  font-size: 0.72rem;
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.lp-ops {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 6px;
}
.lp-filter {
  display: inline-flex;
  padding: 2px;
  gap: 2px;
  border-radius: 999px;
  background: var(--bg-layer-3);
}
.lp-filter-btn {
  border: 0;
  background: transparent;
  cursor: pointer;
  font-size: 0.72rem;
  color: var(--text-secondary);
  padding: 3px 9px;
  border-radius: 999px;
  transition:
    background 0.16s ease,
    color 0.16s ease;
}
.lp-filter-btn:hover {
  color: var(--text-primary);
}
.lp-filter-btn.is-on {
  background: var(--bg-layer-1);
  color: var(--text-primary);
  box-shadow: var(--shadow-lv1);
}
.lp-filter-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

.lp-icon-btn {
  display: inline-grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 8px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    background 0.16s ease,
    color 0.16s ease;
}
.lp-icon-btn:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.lp-icon-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}
.lp-icon-btn :deep(svg) {
  width: 15px;
  height: 15px;
}

/* 日志正文：等宽字体 + 紧凑行距，长行自动换行不横向滚动 */
.lp-body {
  flex: 1;
  min-height: 160px;
  max-height: 46vh;
  overflow-y: auto;
  padding: 8px 12px 14px;
  font-family: 'JetBrains Mono', 'HarmonyOS Sans SC', Consolas, monospace;
  font-size: 12px;
  line-height: 1.75;
  overscroll-behavior: contain;
}
.lp-body::-webkit-scrollbar {
  width: 8px;
}
.lp-body::-webkit-scrollbar-thumb {
  background: var(--border-l2);
  border-radius: 4px;
}

.lp-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 36px 20px;
  color: var(--text-tertiary);
  text-align: center;
}
.lp-empty-icon {
  width: 22px;
  height: 22px;
  opacity: 0.6;
}
.lp-empty p {
  margin: 0;
  font-size: 0.8rem;
  line-height: 1.7;
  max-width: 46ch;
  font-family: var(--font-sans, inherit);
}

.lp-line {
  display: grid;
  grid-template-columns: 62px 12px minmax(0, 1fr);
  align-items: start;
  gap: 6px;
  padding: 1px 0;
  animation: lp-in 0.22s ease-out;
}
.lp-time {
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}
.lp-mark {
  width: 5px;
  height: 5px;
  margin-top: 8px;
  border-radius: 50%;
  background: var(--border-l3);
}
.lp-msg {
  color: var(--text-regular);
  white-space: pre-wrap;
  word-break: break-word;
}

/* 级别着色：仅用颜色区分「需要你处理」的行，正常进度保持低对比 */
.lp-line.is-warn .lp-msg {
  color: var(--state-warn);
}
.lp-line.is-warn .lp-mark {
  background: var(--state-warn);
}
.lp-line.is-error .lp-msg {
  color: var(--state-error);
}
.lp-line.is-error .lp-mark {
  background: var(--state-error);
}
.lp-line.is-success .lp-msg {
  color: var(--state-success);
}
.lp-line.is-success .lp-mark {
  background: var(--state-success);
}
.lp-line.is-error .lp-msg {
  font-weight: 600;
}

/* 运行结构行：阶段分隔线 / 步骤开始 / 步骤完成，给整段日志一个可扫读的骨架 */
.lp-line.kind-section {
  margin: 8px 0 4px;
  padding-top: 8px;
  border-top: 1px dashed var(--border-l1);
  animation: none;
}
.lp-line.kind-section .lp-time,
.lp-line.kind-section .lp-mark {
  visibility: hidden;
}
.lp-line.kind-section .lp-msg {
  color: var(--text-primary);
  font-weight: 700;
  letter-spacing: 0.01em;
}
.lp-line.kind-start .lp-msg,
.lp-line.kind-stage .lp-msg {
  color: var(--accent-text);
}
.lp-line.kind-start .lp-mark,
.lp-line.kind-stage .lp-mark {
  background: var(--accent);
}
.lp-line.kind-done .lp-msg {
  color: var(--text-primary);
}
.lp-line.kind-done .lp-mark {
  background: var(--state-success);
}

/* 「回到最新」浮层 */
.lp-jump {
  position: absolute;
  right: 14px;
  bottom: 12px;
  border: 1px solid var(--accent-border);
  background: var(--bg-layer-1);
  color: var(--accent-text);
  font-size: 0.74rem;
  padding: 5px 12px;
  border-radius: 999px;
  cursor: pointer;
  box-shadow: var(--shadow-lv2);
}
.lp-jump:hover {
  background: var(--accent-softer);
}
.lp-jump:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.log-panel.is-collapsed .lp-body {
  display: none;
}

@keyframes lp-in {
  from {
    opacity: 0;
    transform: translateY(3px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
@keyframes lp-breathe {
  0% {
    box-shadow: 0 0 0 0 color-mix(in srgb, var(--state-success) 55%, transparent);
  }
  70% {
    box-shadow: 0 0 0 6px color-mix(in srgb, var(--state-success) 0%, transparent);
  }
  100% {
    box-shadow: 0 0 0 0 transparent;
  }
}

@media (prefers-reduced-motion: reduce) {
  .lp-line {
    animation: none;
  }
  .lp-dot.is-live {
    animation: none;
  }
}
</style>
