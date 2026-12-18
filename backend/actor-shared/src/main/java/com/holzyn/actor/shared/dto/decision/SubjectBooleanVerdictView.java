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

package com.holzyn.actor.shared.dto.decision;

/**
 * 批量布尔判定里「某一主体」的结果（P116）。
 *
 * <p><b>为什么批量结果是列表而不是 {@code Map}</b>：契约禁 {@code Map}；且调用方拿到的顺序
 * 通常就是它传进去的顺序，逐条消费比按 key 回查更不容易出现「漏了一个主体却没人发现」。</p>
 *
 * @param subject 主体键（与入参 {@link DecisionSubjectView#subject()} 同值）
 *
 * @param verdict 该主体的判定结果
 */
public record SubjectBooleanVerdictView(String subject, BooleanVerdictView verdict) {
}
