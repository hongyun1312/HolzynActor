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

/**
 * 单条 AI 调用日志的只读摘要（P131 {@code AiCallObservationPort#logsOf} 的返回元素）。
 *
 * <p>只保留助手窗口统计真正会读的六列：场景、状态、输入/输出 token、耗时、错误信息。
 * 模型名、供应商、prompt 全文都不进——它们对「按场景聚合」是噪声，带进来只会诱使消费方
 * 把日志表当成业务表用。</p>
 *
 * @param scene 场景码（可空）
 *
 * @param status 状态（success/failed/degraded；可空）
 *
 * @param tokenIn 输入 token（可空=0）
 *
 * @param tokenOut 输出 token（可空=0）
 *
 * @param durationMs 耗时毫秒（可空=0）
 *
 * @param errorMessage 错误信息（成功调用为 {@code null}）
 */
public record AiCallLogBrief(String scene, String status, Integer tokenIn, Integer tokenOut,
                             Integer durationMs, String errorMessage) {
}
