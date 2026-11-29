/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * 模型供应商设置页的共享元数据与纯函数（features/settings）。
 *
 * <p><b>为什么抽出来</b>：类别标签（文本 / 向量 / 决策）与上下文容量写法（128K / 1M ↔ tokens）
 * 在供应商卡片、模型表、模型弹窗与 composable 的提示文案里都要用；各写一份必然漂移——
 * 实测过类别文案改一处漏两处。本模块只放**纯数据与纯函数**，不含状态、不发请求。</p>
 */

/** 三种类别的展示元数据（顺序即界面顺序） */
export const ROLE_META = {
  text: { label: '文本模型', tag: 'primary', hint: '文本＝主 AI：对话 / 角色卡 / 行动 / 事件 / 群聊 / 生成' },
  embedding: { label: '向量模型', tag: 'warning', hint: '向量＝知识库 RAG 与记忆向量化（OpenAI 兼容 /embeddings）' },
  decision: { label: '决策模型', tag: 'success', hint: '决策＝实时决策 / 判定类调用；未配置时自动回退到文本模型' }
}
/** 类别顺序（类别条、下拉、单选组都按这个顺序渲染） */
export const roleOrder = ['text', 'embedding', 'decision']

/** 类别展示元数据（非法类别按文本处理） */
export function roleMeta(role) {
  return ROLE_META[role] || ROLE_META.text
}

/** 供应商下的模型数组（接口可能不返回） */
export function modelList(p) {
  return p?.models || []
}

/** 某类别下的模型数（类别条计数与卡片页脚摘要共用） */
export function countByRole(p, role) {
  return modelList(p).filter((m) => (m.role || 'text') === role).length
}

// ===== 上下文容量：展示串 ↔ tokens =====

/**
 * tokens → 展示串（128000 → 128K；1048576 → 1M；0/空 → 空串）。
 * @param {number|null} n tokens
 * @returns {string} 展示串
 */
export function formatCtx(n) {
  if (!n || n <= 0) return ''
  if (n >= 1000000) {
    const v = n / 1000000
    return `${Number.isInteger(v) ? v : v.toFixed(1)}M`
  }
  if (n >= 1000) {
    const v = n / 1000
    return `${Number.isInteger(v) ? v : v.toFixed(1)}K`
  }
  return String(n)
}

/**
 * 展示串 → tokens（支持 128K / 1M / 纯数字；空=未知）。
 * @param {string} text 输入串
 * @returns {number|null} tokens；null 表示格式非法，0 表示清空
 */
export function parseCtx(text) {
  if (text === null || text === undefined) return 0
  const raw = String(text).trim()
  if (!raw) return 0
  const m = raw.match(/^([0-9]+(?:\.[0-9]+)?)\s*([kKmM]?)$/)
  if (!m) return null
  const unit = m[2].toLowerCase()
  const mul = unit === 'k' ? 1000 : unit === 'm' ? 1000000 : 1
  const n = Math.round(Number(m[1]) * mul)
  if (!Number.isFinite(n) || n < 0) return null
  return n
}
