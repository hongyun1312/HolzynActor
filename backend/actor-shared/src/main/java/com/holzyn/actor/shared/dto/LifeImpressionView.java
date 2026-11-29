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
 * 有向印象视图：{@code subject} 对 {@code target} 的记忆。
 *
 * <p><b>为什么有向</b>：同一件事对双方的意义不同；A 记得"他救了我"，B 记得"我欠他一次"。
 * 把印象做成无向关系会把这两种记忆压成一条。</p>
 *
 * <p><b>字段语义</b>：{@code event} 是对方做了什么（可观察），{@code outcome} 是本方 visibly
 * 做了什么；{@code carried} 只有"会背一辈子"的事才有值。</p>
 *
 * @param subjectRef 记忆的持有者
 *
 * @param targetRef 被记住的人
 *
 * @param mood 情绪基调（tender/companionable/triumphant/humbling/hostile/fraught/grave/logistical）
 *
 * @param impact 分量（passing/remembered/formative/carried）
 *
 * @param eventText 对方做了什么
 *
 * @param outcomeText 本方做了什么
 *
 * @param carriedText 背着什么（可空）
 *
 * @param certainty 确信度 0~100
 */
public record LifeImpressionView(
        String subjectRef,
        String targetRef,
        String mood,
        String impact,
        String eventText,
        String outcomeText,
        String carriedText,
        int certainty) {
}
