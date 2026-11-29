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

// 陪伴生活面的展示词表与时间格式化。
//
// 为什么单独一层：心情档位、惦记类别、笔记来源这三套词表要同时出现在抽屉、
// 曲线、列表和提示里；散在各组件里就会"曲线说还可以、列表说一般"。
// 这里只做「值 → 中文」的映射，不碰请求、不碰状态。

/** 心情档位（区间左闭右开，最后一档含 100）。 */
const MOOD_BANDS = [
  { max: 20, label: '很低落', tone: 'low' },
  { max: 40, label: '有点低落', tone: 'low' },
  { max: 60, label: '平静', tone: 'calm' },
  { max: 80, label: '心情不错', tone: 'good' },
  { max: 101, label: '很开心', tone: 'good' }
]

/**
 * 基调数值 → 档位文案。
 *
 * @param {number} mood 基调（0–100）
 * @returns {string} 档位文案
 */
export function moodLabel(mood) {
  const value = Number(mood)
  if (!Number.isFinite(value)) return '未知'
  return (MOOD_BANDS.find((band) => value < band.max) || MOOD_BANDS[MOOD_BANDS.length - 1]).label
}

/**
 * 基调数值 → 色调（供样式挂钩）。
 *
 * @param {number} mood 基调（0–100）
 * @returns {string} low / calm / good
 */
export function moodTone(mood) {
  const value = Number(mood)
  if (!Number.isFinite(value)) return 'calm'
  return (MOOD_BANDS.find((band) => value < band.max) || MOOD_BANDS[MOOD_BANDS.length - 1]).tone
}

/** 惦记类别 → 中文（owner=她答应过你的事，care=她惦记着要问你的）。 */
const COMMITMENT_KIND = {
  owner: '答应你的',
  care: '惦记着问你'
}

/**
 * 惦记类别 → 中文。
 *
 * @param {string} kind owner / care
 * @returns {string} 中文类别
 */
export function commitmentKindLabel(kind) {
  return COMMITMENT_KIND[kind] || '惦记'
}

/** 惦记状态 → 中文。 */
const COMMITMENT_STATUS = {
  pending: '等着说',
  done: '已经说了',
  cancelled: '不说了'
}

/**
 * 惦记状态 → 中文。
 *
 * @param {string} status pending / done / cancelled
 * @returns {string} 中文状态
 */
export function commitmentStatusLabel(status) {
  return COMMITMENT_STATUS[status] || status || '—'
}

/** 笔记来源 → 中文。 */
const NOTE_SOURCE = {
  knowledge: '看来的',
  interest: '她喜欢的',
  memory: '想起的',
  monologue: '没说出口的'
}

/**
 * 笔记来源 → 中文。
 *
 * @param {string} source knowledge / interest / memory / monologue
 * @returns {string} 中文来源
 */
export function noteSourceLabel(source) {
  return NOTE_SOURCE[source] || '随手写的'
}

const pad = (value) => String(value).padStart(2, '0')

/**
 * Unix 毫秒 → `MM-DD HH:mm`（0 或空返回占位符）。
 *
 * @param {number} epochMilli Unix 毫秒
 * @param {string} [fallback] 空值占位符
 * @returns {string} 展示文本
 */
export function formatTime(epochMilli, fallback = '—') {
  if (!epochMilli) return fallback
  const date = new Date(epochMilli)
  if (Number.isNaN(date.getTime())) return fallback
  return `${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/**
 * Unix 毫秒 → `YYYY年M月D日`（用于日记标题）。
 *
 * @param {number} epochMilli Unix 毫秒
 * @returns {string} 展示文本
 */
export function formatDay(epochMilli) {
  if (!epochMilli) return ''
  const date = new Date(epochMilli)
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

/**
 * `YYYY-MM-DD` → `M月D日`（日记的本地日由后端给出，前端按日期文本渲染）。
 *
 * @param {string} localDate 本地日
 * @returns {string} 展示文本
 */
export function formatLocalDate(localDate) {
  if (!localDate) return ''
  const parts = String(localDate).split('-')
  if (parts.length !== 3) return localDate
  return `${Number(parts[1])}月${Number(parts[2])}日`
}
