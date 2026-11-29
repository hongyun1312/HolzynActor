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
 * 普通型人群页的共享静态口径（features/crowd）。
 *
 * <p>拆分注：这些是「选项数据」与「字段码 → 中文」的纯展示常量，原先散在 CrowdView.vue 顶层。
 * 统计条、筛选栏、居民弹窗与字段字典弹窗都要用同一份，放在这里共享，
 * 避免在 props 里传函数、或各写一份同义映射（两处口径漂移就是统计与下拉不一致的开始）。</p>
 */

/** 性别候选（筛选栏与居民编辑弹窗共用；下拉允许自由输入，故这里只是常用值） */
export const GENDER_OPTIONS = ['男', '女', '无性', '自定义']

/** 主/次分类字段候选（字段字典弹窗的一主一次选择） */
export const CLASSIFY_FIELD_OPTIONS = [
  { value: 'race', label: '种族' },
  { value: 'affiliation', label: '归属' },
  { value: 'occupation', label: '职业' }
]

/** 字段树分组（字段字典弹窗；顺序即渲染顺序，race 组多一列次级种族） */
export const DICT_GROUPS = [
  { field: 'race', title: '种族（含次级种族）' },
  { field: 'affiliation', title: '归属' },
  { field: 'occupation', title: '职业' }
]

/**
 * 字段码 → 中文标签。
 *
 * @param {string} f 字段码（race / affiliation / occupation）
 * @returns {string} 中文标签；未知字段码原样返回，空值返回空串
 */
export function fieldLabel(f) {
  return CLASSIFY_FIELD_OPTIONS.find((o) => o.value === f)?.label || f || ''
}

/**
 * 去重保序（顺带过滤 null / undefined / 空白串）。
 *
 * <p>拆分前是 CrowdView 里的一个局部函数，筛选栏、居民弹窗与所在地候选都要用，故随共享口径一起上提到这里。</p>
 *
 * @param {Array} arr 原数组
 * @returns {Array} 去重后的新数组
 */
export function unique(arr) {
  return [...new Set(arr.filter((v) => v !== null && v !== undefined && String(v).trim() !== ''))]
}
