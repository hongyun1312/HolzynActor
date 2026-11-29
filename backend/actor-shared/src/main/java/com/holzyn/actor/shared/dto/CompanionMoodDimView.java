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

package com.holzyn.actor.shared.dto;

/**
 * 一条瞬态情绪。
 *
 * <p><b>为什么带中文标签</b>：情绪键是程序标识（{@code happy} / {@code miss}），界面要的是中文词。
 * 让前端维护一张「键 → 中文」映射，等于把词表的第二份拷贝放进前端；而这份词表是会长的
 * （今天的十一种里，明天可能多一种"感动"），两边不同步就会出现界面上一个空格子。
 * 提供方本来就持有词表，顺手把标签带出来是零成本的。</p>
 *
 * @param key 情绪键（程序标识，稳定不变）
 *
 * @param label 中文标签（展示用）
 *
 * @param value 当前强度 0–100（只返回仍有值的条目）
 */
public record CompanionMoodDimView(String key, String label, int value) {
}
