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

package com.holzyn.actor.shared.dto.growth;

/**
 * 能力自评词条（P= 能力簇）。
 *
 * <p><b>它是什么</b>：档案 ⑥ ability 里的 {@code self_efficacy} 一项——「角色认为自己在这件事上有多强」。
 * 与 {@link SkillEntryView} 的区别是主客观：skills 是客观熟练度（0-10），本项是主观自评（1-5）。
 * 两者常被拿来对比（自信 / 谦逊），所以必须能同时读到。</p>
 *
 * <p><b>为什么是 record 而不是 {@code Map<String,Integer>}</b>：契约层禁 {@code Map}——
 * 一旦允许，键名就成了隐式契约（调用方开始按字符串键取值），提供方再也改不了字段名。
 * 列表 + 显式字段把这个口子堵住。</p>
 *
 * @param domain 领域名（与技能键/知识域/生活领域同口径的字符串）
 *
 * @param value 自评 1-5（1=很弱 … 5=很强）
 */
public record SelfEfficacyEntryView(String domain, int value) {
}
