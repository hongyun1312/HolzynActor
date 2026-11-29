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
 * 展示文本归一（shared/narrative）。
 *
 * <p><b>为什么需要</b>：同一个「当前行动」字段在不同接口里既可能是字符串（{@code "在码头补网"}），
 * 也可能是结构化对象（{@code {kind:"move", text:"去码头"}}）——直接插进模板会渲染成
 * {@code [object Object]}，而对它调用 {@code .trim()} / {@code .toLowerCase()} 会直接抛异常把整块
 * 界面打成空白。展示层只关心「人话是什么」，归一放在这里，调用方不用各自判类型。</p>
 *
 * @param {*} value 任意后端字段值
 * @return {string} 可展示的字符串（永不返回 null/undefined）
 */
export function toDisplayText(value) {
  if (value == null) return ''
  if (typeof value === 'string') {
    const text = value.trim()
    // 有些接口把结构化对象序列化后再当字符串返回（形如 {"action":"…"}）：
    // 原样上屏就是一段 JSON，先尝试还原成人话，解析失败仍按原文展示。
    if (text.startsWith('{') && text.endsWith('}') && text.length <= 4000) {
      try {
        const parsed = JSON.parse(text)
        if (parsed && typeof parsed === 'object') return toDisplayText(parsed)
      } catch (_) {
        /* 不是合法 JSON：按原文展示 */
      }
    }
    return value
  }
  if (typeof value === 'number' || typeof value === 'boolean') return String(value)
  if (Array.isArray(value)) {
    return value
      .map((item) => toDisplayText(item))
      .filter(Boolean)
      .join(' ')
  }
  if (typeof value === 'object') {
    for (const key of ['text', 'content', 'label', 'name', 'action', 'description', 'summary']) {
      const candidate = value[key]
      if (typeof candidate === 'string' && candidate.trim()) return candidate.trim()
    }
    try {
      return JSON.stringify(value)
    } catch (_) {
      return ''
    }
  }
  return String(value)
}
