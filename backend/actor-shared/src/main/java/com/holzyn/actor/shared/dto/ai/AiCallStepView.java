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

package com.holzyn.actor.shared.dto.ai;

import java.time.LocalDateTime;

/**
 * 一条「非 AI 决策环节」的只读摘要（P131 {@code AiCallObservationPort#recentSteps} 的返回元素）。
 *
 * <p><b>为什么需要它</b>：主动记忆检索的冷却判定要回查「上一次 need=true 的探针是什么时候写的」。
 * 探针行落在调用追踪表里（{@code step_type=proactive_retrieval}），而进程内冷却表在重启后是空的，
 * 只能靠这条持久化回查。调用方要的是「正文 + 写入时刻」，不是整行追踪模型。</p>
 *
 * @param stepType 环节类型（{@code proactive_retrieval} 等）
 *
 * @param content 环节摘要（可空）
 *
 * @param createdAt 写入时刻（可空＝实现未提供）
 */
public record AiCallStepView(String stepType, String content, LocalDateTime createdAt) {
}
