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

import java.time.LocalDateTime;

/**
 * 人格档案的一个历史版本（{@link com.holzyn.actor.shared.port.growth.PersonaPort#revisionsOf}）。
 *
 * <p><b>为什么档案内容以 JSON 文本跨界</b>：与 ADR-0005 对裁决结果的裁定同源——{@code shared}
 * 装不下 growth 的 {@code PersonaProfile}（它带 Jackson 注解与可变 setter），而版本回滚只需要
 * 「原文 + 版本号 + 来源」。文本过界、解析发生在提供方，消费方拿到的是<b>可回填的原文</b>。</p>
 *
 * @param version 档案版本号
 *
 * @param personaJson 该版本的 11 维档案 JSON 原文
 *
 * @param source 快照来源（{@code ai_bootstrap} / {@code edited} / {@code restored} …）
 *
 * @param generatedBy 生成来源（可空；展示优先于 {@code source}）
 *
 * @param createdAt 快照时间
 */
public record PersonaRevisionView(
        Integer version,
        String personaJson,
        String source,
        String generatedBy,
        LocalDateTime createdAt) {
}
