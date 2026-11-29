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
  <div class="count-stepper">
    <div class="cs-head">
      <span class="cs-label">{{ label }}</span>
      <span v-if="hint" class="cs-hint">{{ hint }}</span>
    </div>
    <div class="cs-row">
      <button
        type="button"
        class="cs-btn"
        :disabled="modelValue <= min"
        :aria-label="`减少${label}`"
        @click="stepBy(-1)"
      >
        −
      </button>
      <div class="cs-value">
        <span class="cs-num">{{ modelValue }}</span>
        <span class="cs-unit">{{ unit }}</span>
      </div>
      <button
        type="button"
        class="cs-btn"
        :disabled="modelValue >= max"
        :aria-label="`增加${label}`"
        @click="stepBy(1)"
      >
        +
      </button>
      <div v-if="presets.length" class="cs-presets">
        <button
          v-for="p in presets"
          :key="p"
          type="button"
          class="cs-preset"
          :class="{ 'is-on': modelValue === p }"
          @click="setValue(p)"
        >
          {{ p }}
        </button>
      </div>
    </div>
    <p v-if="tip" class="cs-tip">{{ tip }}</p>
  </div>
</template>

<script setup>
/**
 * 数量步进器（世界规模设置用）。
 *
 * <p><b>为什么不用 el-input-number</b>：这里要表达的是「这个世界要有多少人」这种世界观设定，
 * 而不是表单里的一个数字字段——大字号数值 + 左右圆形按钮 + 常用档位，比带上下箭头的小输入框
 * 更像一个可感知的滑块；同时保留键盘可达性（按钮可 Tab 聚焦，`aria-label` 说明增减对象）。</p>
 */
const props = defineProps({
  /** 当前值（v-model） */
  modelValue: { type: Number, default: 0 },
  /** 下限 */
  min: { type: Number, default: 1 },
  /** 上限 */
  max: { type: Number, default: 20 },
  /** 单位文案（如「位」） */
  unit: { type: String, default: '位' },
  /** 名称 */
  label: { type: String, default: '数量' },
  /** 副标题（说明这个数字影响什么） */
  hint: { type: String, default: '' },
  /** 底部提示（成本/耗时提醒） */
  tip: { type: String, default: '' },
  /** 常用档位（点击直接设定） */
  presets: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:modelValue', 'change'])

/** 加减一档（夹在区间内） */
function stepBy(delta) {
  setValue(Number(props.modelValue || 0) + delta)
}

/** 设定值（越界时夹紧，非法值回到下限） */
function setValue(next) {
  const raw = Number(next)
  if (!Number.isFinite(raw)) return
  const clamped = Math.min(props.max, Math.max(props.min, Math.round(raw)))
  if (clamped === props.modelValue) return
  emit('update:modelValue', clamped)
  emit('change', clamped)
}
</script>

<style scoped>
.count-stepper {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px 16px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md, 12px);
  background: var(--bg-layer-1);
}
.cs-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.cs-label {
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-primary);
}
.cs-hint {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

.cs-row {
  display: flex;
  align-items: center;
  gap: 12px;
}
.cs-btn {
  width: 36px;
  height: 36px;
  flex: 0 0 auto;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid var(--border-l2);
  background: var(--bg-layer-1);
  color: var(--text-primary);
  font-size: 1.1rem;
  line-height: 1;
  cursor: pointer;
  transition:
    background 0.16s ease,
    border-color 0.16s ease,
    transform 0.16s ease;
}
.cs-btn:hover:not(:disabled) {
  border-color: var(--accent-border);
  background: var(--accent-softer);
}
.cs-btn:active:not(:disabled) {
  transform: scale(0.94);
}
.cs-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.cs-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.cs-value {
  display: flex;
  align-items: baseline;
  gap: 3px;
  min-width: 64px;
}
.cs-num {
  font-size: 1.7rem;
  font-weight: 700;
  line-height: 1;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.cs-unit {
  font-size: 0.78rem;
  color: var(--text-tertiary);
}

.cs-presets {
  margin-left: auto;
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.cs-preset {
  border: 1px solid var(--border-l1);
  background: transparent;
  color: var(--text-secondary);
  font-size: 0.76rem;
  padding: 3px 10px;
  border-radius: 999px;
  cursor: pointer;
  font-variant-numeric: tabular-nums;
  transition:
    color 0.16s ease,
    border-color 0.16s ease,
    background 0.16s ease;
}
.cs-preset:hover {
  color: var(--text-primary);
  border-color: var(--border-l2);
}
.cs-preset.is-on {
  color: var(--accent-text);
  border-color: var(--accent-border);
  background: var(--accent-soft);
}
.cs-preset:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

.cs-tip {
  margin: 0;
  font-size: 0.75rem;
  line-height: 1.6;
  color: var(--text-tertiary);
}

@media (prefers-reduced-motion: reduce) {
  .cs-btn,
  .cs-preset {
    transition: none;
  }
  .cs-btn:active:not(:disabled) {
    transform: none;
  }
}
</style>
