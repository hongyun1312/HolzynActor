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
 * 网关并发闸观测数据（P145）。
 *
 * <p><b>谁读它</b>：评估台的「并发限流冒烟」端点（{@code POST /test/ai/gateway-concurrency-smoke}）
 * 在扇出 N 路调用后，回读闸门的实际表现——判据是「排队而非超时」：
 * {@code maxInFlight ≤ 上限}、{@code totalWaits > 0}、{@code waitTimeouts = 0} 即 PASS。</p>
 *
 * <p><b>为什么是 record 而不是 JSON 文本</b>：这六个字段就是判据本身，而且是<b>数值</b>——
 * 前端要拿它们和上限比较。转成 JSON 文本只会让调用方再解析一次，还给不出字段名约束。</p>
 *
 * @param maxConcurrent 配置的并发上限
 *
 * @param enabled       闸门是否启用
 *
 * @param inFlight      回读瞬间在飞请求数
 *
 * @param maxInFlight   进程启动以来的在飞峰值
 *
 * @param totalWaits    累计排队次数（&gt;0 说明闸门真的拦过）
 *
 * @param waitTimeouts  累计排队超时次数（应为 0）
 */
public record GatewayLimiterStats(int maxConcurrent, boolean enabled, int inFlight,
                                  int maxInFlight, long totalWaits, long waitTimeouts) {
}
