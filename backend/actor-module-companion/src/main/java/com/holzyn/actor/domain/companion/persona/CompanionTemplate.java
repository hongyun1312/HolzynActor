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

package com.holzyn.actor.domain.companion.persona;

/**
 * 一个人设模板：默认称呼、默认人设档案与一段可直接进系统提示词的自我介绍。
 *
 * <p><b>为什么模板是一组互相配合的值而不是散落的字段</b>：称呼、性格、说话习惯、作息默认值是一套
 * 东西。用户只改其中一项，就会得到「作息是 A 模板、称呼是 B 模板」的拼接怪——模板存在的意义
 * 正是让默认值成组出现。</p>
 *
 * <p><b>为什么人设档案是 JSON 文本</b>：它与世界侧角色卡共用同一套维键，把每一维展开成类型会让
 * 「档案加一维」变成一次契约变更。解析失败时回落到 {@link #intro()}，不阻断对话。</p>
 *
 * @param key 模板键（创建角色时写入主档）
 *
 * @param defaultCallSign 默认称呼（用户没填时使用）
 *
 * @param intro 人设自述（直接进系统提示词的一段话）
 *
 * @param personaJson 人设档案 JSON（默认值；用户创建时可直接覆盖）
 */
public record CompanionTemplate(String key, String defaultCallSign, String intro, String personaJson) {
}
