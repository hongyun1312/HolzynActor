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

package com.holzyn.actor.shared.dto.platform;

import java.time.LocalDateTime;

/**
 * 单条用量明细的只读摘要（P133 {@code UsageQueryPort#logsBetween} 的返回元素）。
 *
 * <p>只保留调试用量图真正会聚合的列：时间、场景、项目、token 进/出、缓存命中/未命中、耗时。
 * 模型名与供应商不进——它们属于「按模型拆账」，那是设置页的另一个视图。</p>
 *
 * @param createdAt 发生时刻（可空）
 *
 * @param scene 场景码（可空）
 *
 * @param projectId 项目 ID（可空）
 *
 * @param tokenIn 输入 token（可空=0）
 *
 * @param tokenOut 输出 token（可空=0）
 *
 * @param cacheHitTokens 命中缓存的输入 token（可空=0）
 *
 * @param cacheMissTokens 未命中缓存的输入 token（可空=0）
 *
 * @param durationMs 耗时毫秒（可空=0）
 */
public record UsageLogBrief(LocalDateTime createdAt, String scene, Long projectId, Integer tokenIn,
                            Integer tokenOut, Integer cacheHitTokens, Integer cacheMissTokens,
                            Integer durationMs) {
}
