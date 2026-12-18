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
 * 人格档案的两列元数据（{@link com.holzyn.actor.shared.port.growth.PersonaPort#metaOf}）。
 *
 * <p><b>为什么只给两列</b>：角色卡 VO 需要「版本号」与「来源」两个展示字段，而它们是档案 JSON 的
 * 顶层键（{@code persona_version} / {@code generated_by}）。让每个消费方自己解析 JSON，等于把
 * 档案 schema 复制到每个模块；给整份档案视图又会把 11 维结构变成跨模块公共类型。</p>
 *
 * @param version 档案版本号（JSON 缺失时为 {@code null}）
 *
 * @param generatedBy 生成来源（{@code ai_bootstrap} / {@code manual} …；缺失时为 {@code null}）
 */
public record PersonaMetaView(
        Integer version,
        String generatedBy) {
}
