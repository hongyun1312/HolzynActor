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
        <span class="lp-name">{{ t('init.log.panel.title') }}</span>
        <span v-if="running" class="lp-live">{{ t('init.log.panel.live') }}</span>
        <span class="lp-meta"
          >{{ t('init.log.panel.lines', { count: logs.length })
          }}<template v-if="running && elapsed"> · {{ t('init.log.panel.elapsed', { elapsed }) }}</template></span
        >
      </div>

      <div class="lp-ops">
        <div class="lp-filter" role="group" :aria-label="t('init.log.panel.levelAria')">
          <button
            v-for="f in FILTERS"
            :key="f.key"
            type="button"
            class="lp-filter-btn"
            :class="{ 'is-on': levelFilter === f.key }"
            @click="levelFilter = f.key"
          >
            {{ t(`init.log.panel.levels.${f.key}`) }}
          </button>
        </div>
        <button
          type="button"
          class="lp-icon-btn"
          :title="autoFollow ? t('init.log.panel.followOn') : t('init.log.panel.followOff')"
          :aria-pressed="autoFollow"
          @click="toggleFollow"
        >
          <HIcon :name="autoFollow ? 'Check' : 'VideoPause'" />
        </button>
        <button type="button" class="lp-icon-btn" :title="t('init.log.panel.copyAll')" @click="copyAll">
          <HIcon name="CopyDocument" />
        </button>
        <button type="button" class="lp-icon-btn" :title="t('init.log.panel.clear')" @click="emit('clear')">
          <HIcon name="Delete" />
        </button>
        <button
          type="button"
          class="lp-icon-btn"
          :title="collapsed ? t('init.log.panel.expand') : t('init.log.panel.collapse')"
          @click="collapsed = !collapsed"
        >
          <HIcon :name="collapsed ? 'Expand' : 'Fold'" />
        </button>
      </div>
    </header>

    <div v-show="!collapsed" ref="bodyRef" class="lp-body" @scroll="onScroll">
      <div v-if="!filtered.length" class="lp-empty">
        <HIcon name="Document" class="lp-empty-icon" />
        <p>{{ logs.length ? t('init.log.panel.emptyFiltered') : t('init.log.panel.emptyIdle') }}</p>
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
      {{ t('init.log.panel.jump') }}
    </button>
  </section>
</template>

<script setup>
/**
 * Run log panel of the world initialisation.
 *
 * A plain terminal cannot answer "was that line a warning", "which step was skipped", or "is it still
 * running", and initialisation emits hundreds of lines over a quarter of an hour. The panel colours by
 * level, inserts a divider per stage, highlights the `[module]` prefix, and offers a level filter,
 * auto-follow, copy and clear.
 *
 * Scrolling: it follows new lines while the body sits at the bottom; once the user scrolls up the
 * follow stops, so reading history is not yanked back, and a "back to latest" button restores it.
 */
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = defineProps({
  /** Log lines: [{ id, time, level, message, kind, stepCode }] */
  logs: { type: Array, default: () => [] },
  /** Whether the run is live, which drives the live badge and the breathing dot */
  running: { type: Boolean, default: false },
  /** Elapsed time label of the current round */
  elapsed: { type: String, default: '' },
  /** Whether the body starts collapsed */
  defaultCollapsed: { type: Boolean, default: false }
})

const emit = defineEmits(['clear'])

/** Level filter; the default is "all" because mixed info and warnings need their context */
const FILTERS = [{ key: 'all' }, { key: 'warn' }, { key: 'error' }]

const levelFilter = ref('all')
const autoFollow = ref(true)
const collapsed = ref(props.defaultCollapsed)
const bodyRef = ref(null)

/** Filter by level; the warn view keeps errors too, or a run with problems would look empty */
const filtered = computed(() => {
  if (levelFilter.value === 'all') return props.logs
  if (levelFilter.value === 'warn') {
    return props.logs.filter((l) => l.level === 'warn' || l.level === 'error')
  }
  return props.logs.filter((l) => l.level === 'error')
})

/** Scroll to the bottom */
function scrollToBottom() {
  nextTick(() => {
    const el = bodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

/**
 * On a new line, keep following; fewer lines means a new round started and the previous round was
 * cleared, so the filter and the follow state return to their defaults. Otherwise a "errors only"
 * selection from the last round would make the fresh round look like it never printed anything.
 */
watch(
  () => props.logs.length,
  (len, prev) => {
    if (len < prev) {
      levelFilter.value = 'all'
      autoFollow.value = true
      scrollToBottom()
      return
    }
    if (autoFollow.value) scrollToBottom()
  }
)

/** Switching the filter jumps back to the latest line */
watch(levelFilter, () => {
  if (autoFollow.value) scrollToBottom()
})

/** Expanding the body realigns it to the bottom */
watch(collapsed, (v) => {
  if (!v && autoFollow.value) scrollToBottom()
})

/** User scroll: near the bottom resumes following, otherwise it pauses */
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

/** Copy every line with its timestamp, so it can be pasted elsewhere for diagnosis */
async function copyAll() {
  const text = props.logs.map((l) => `${l.time || ''} ${l.message}`).join('\n')
  if (!text) {
    ElMessage.info(t('init.log.panel.copyEmpty'))
    return
  }
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(t('init.log.panel.copied'))
  } catch (_) {
    ElMessage.error(t('init.log.panel.copyFailed'))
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
  border-radius: var(--radius-md);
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
  border-radius: var(--radius-circle);
  background: var(--text-tertiary);
  flex: 0 0 auto;
}
.lp-dot.is-live {
  background: var(--state-success);
  box-shadow: 0 0 0 0 color-mix(in srgb, var(--state-success) 60%, transparent);
  animation: lp-breathe var(--anim-breathe) var(--ease-enter) infinite;
}
.lp-name {
  font-size: var(--fs-body);
  font-weight: 700;
  color: var(--text-primary);
}
.lp-live {
  font-size: var(--fs-meta);
  font-weight: 600;
  color: var(--state-success);
  background: var(--state-success-bg);
  border-radius: var(--radius-pill);
  padding: 1px 7px;
}
.lp-meta {
  font-size: var(--fs-meta);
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
  border-radius: var(--radius-pill);
  background: var(--bg-layer-3);
}
.lp-filter-btn {
  border: 0;
  background: transparent;
  cursor: pointer;
  font-size: var(--fs-meta);
  color: var(--text-secondary);
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  transition:
    background var(--duration-control) var(--ease-standard),
    color var(--duration-control) var(--ease-standard);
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
  border-radius: var(--radius-sm);
  border: 1px solid transparent;
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    background var(--duration-control) var(--ease-standard),
    color var(--duration-control) var(--ease-standard);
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

/* 日志正文：等宽字体 + 紧凑行距，长行自动换行不横向滚动。
   高度交给外层卡（.ic-log 是 flex:1）：这里再写 max-height 46vh 等于给自己封顶，
   720 高窗口下正文只剩两行——而这块正是本页信息密度最高、最需要看清的地方。 */
.lp-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 8px 12px 12px;
  font-family: 'JetBrains Mono', 'HarmonyOS Sans SC', Consolas, monospace;
  font-size: var(--fs-body-sm);
  line-height: 1.8;
  overscroll-behavior: contain;
}
.lp-body::-webkit-scrollbar {
  width: 8px;
}
.lp-body::-webkit-scrollbar-thumb {
  background: var(--border-l2);
  border-radius: var(--radius-xs);
}

.lp-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 24px 20px;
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
  font-size: var(--fs-body);
  line-height: 1.7;
  max-width: 46ch;
  font-family: var(--font-sans, inherit);
}

.lp-line {
  display: grid;
  grid-template-columns: 68px 10px minmax(0, 1fr);
  align-items: start;
  gap: 8px;
  padding: 1px 0;
  animation: lp-in var(--duration-panel) var(--ease-enter);
}
.lp-time {
  color: var(--text-tertiary);
  font-size: var(--fs-meta);
  font-variant-numeric: tabular-nums;
}
.lp-mark {
  width: 5px;
  height: 5px;
  margin-top: 8px;
  border-radius: var(--radius-circle);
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
  font-size: var(--fs-body-sm);
  padding: 5px 12px;
  border-radius: var(--radius-pill);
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
